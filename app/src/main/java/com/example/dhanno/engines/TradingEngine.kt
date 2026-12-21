package com.example.dhanno.engines

import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainResult
import com.example.dhanno.core.DhannoConfig
import com.example.dhanno.core.ServiceStatus
import com.example.dhanno.memory.TradeJournalDao
import com.example.dhanno.memory.TradeJournalEntity
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

data class TechnicalSnapshot(
    val symbol: String,
    val lastPrice: Double,
    val sma5: Double,
    val sma20: Double,
    val ema12: Double,
    val ema26: Double,
    val macd: Double,
    val rsi14: Double,
    val bollingerUpper: Double,
    val bollingerLower: Double,
    val support: Double,
    val resistance: Double,
    val signal: String, // BULLISH | BEARISH | NEUTRAL
)

data class FundamentalSnapshot(
    val peRatio: Double,
    val roePct: Double,
    val debtToEquity: Double,
    val intrinsicValueEstimate: Double,
    val marketPrice: Double,
    val marginOfSafetyPct: Double,
    val rating: String,
)

data class PositionSizingPlan(
    val recommendedQty: Int,
    val riskAmount: Double,
    val rewardPerShare: Double,
    val riskRewardRatio: Double,
    val capitalRequired: Double,
)

data class TradingAnalytics(
    val totalTrades: Int,
    val openTrades: Int,
    val closedTrades: Int,
    val winningTrades: Int,
    val losingTrades: Int,
    val winRatePct: Double,
    val totalPnl: Double,
    val profitFactor: Double,
    val maxDrawdown: Double,
)

/**
 * Broker integration interface. Live execution MUST stay locked until separately configured
 * and explicitly authorized by Ajay Sisodiya.
 */
interface BrokerAdapter {
    val brokerName: String
    val liveTradingEnabled: Boolean
    suspend fun placeLiveOrder(symbol: String, side: String, quantity: Int, price: Double): BrainResult<String>
}

class LockedBrokerAdapter : BrokerAdapter {
    override val brokerName: String = "UnconfiguredBroker (Safety Locked)"
    override val liveTradingEnabled: Boolean = DhannoConfig.REAL_MONEY_TRADING_ENABLED // always false

    override suspend fun placeLiveOrder(symbol: String, side: String, quantity: Int, price: Double): BrainResult<String> =
        BrainResult.Failure(
            code = BrainErrorCode.SAFETY_LOCKED,
            message = "REAL-MONEY TRADING IS DISABLED BY SAFETY POLICY. Order blocked ($side $quantity $symbol @ $price). Configure broker credentials & offline owner authorization to enable.",
            recoverable = false,
        )
}

/**
 * Real quantitative Trading Engine supporting technical/fundamental math, position sizing,
 * paper-trading execution, stop-loss/target checks, Room-persisted journal, and analytics.
 */
class TradingEngine(
    private val journalDao: TradeJournalDao,
    private val brokerAdapter: BrokerAdapter = LockedBrokerAdapter(),
) {
    val journal: Flow<List<TradeJournalEntity>> = journalDao.observeAll()

    fun analyzePriceSeries(symbol: String, closes: List<Double>): TechnicalSnapshot {
        require(closes.isNotEmpty()) { "Price series must not be empty." }
        val last = closes.last()
        val sma5 = sma(closes, 5)
        val sma20 = sma(closes, 20.coerceAtMost(closes.size))
        val ema12 = ema(closes, 12.coerceAtMost(closes.size))
        val ema26 = ema(closes, 26.coerceAtMost(closes.size))
        val macd = ema12 - ema26
        val rsi14 = rsi(closes, 14)
        val window = closes.takeLast(20.coerceAtMost(closes.size))
        val mean = window.average()
        val stdDev = sqrt(window.map { (it - mean).pow(2) }.average())
        val upper = mean + 2.0 * stdDev
        val lower = mean - 2.0 * stdDev
        val support = window.minOrNull() ?: last
        val resistance = window.maxOrNull() ?: last

        val signal = when {
            macd > 0 && rsi14 in 45.0..70.0 && last >= sma5 -> "BULLISH"
            macd < 0 && rsi14 < 45.0 && last < sma5 -> "BEARISH"
            else -> "NEUTRAL"
        }
        return TechnicalSnapshot(
            symbol = symbol.uppercase(),
            lastPrice = last,
            sma5 = sma5,
            sma20 = sma20,
            ema12 = ema12,
            ema26 = ema26,
            macd = macd,
            rsi14 = rsi14,
            bollingerUpper = upper,
            bollingerLower = lower,
            support = support,
            resistance = resistance,
            signal = signal,
        )
    }

    fun evaluateFundamentals(
        marketPrice: Double,
        eps: Double,
        bookValuePerShare: Double,
        netIncome: Double,
        equity: Double,
        totalDebt: Double,
    ): FundamentalSnapshot {
        val pe = if (eps > 0) marketPrice / eps else 0.0
        val roe = if (equity > 0) (netIncome / equity) * 100.0 else 0.0
        val de = if (equity > 0) totalDebt / equity else Double.POSITIVE_INFINITY
        // Conservative Graham-inspired intrinsic approximation
        val intrinsic = if (eps > 0 && bookValuePerShare > 0) sqrt(22.5 * eps * bookValuePerShare) else 0.0
        val mos = if (intrinsic > 0) ((intrinsic - marketPrice) / intrinsic) * 100.0 else -100.0
        val rating = when {
            mos >= 20 && roe >= 15 && de <= 0.8 -> "STRONG_QUALITY"
            mos >= 0 && roe >= 10 && de <= 1.5 -> "REASONABLE"
            else -> "CAUTION_HIGH_RISK"
        }
        return FundamentalSnapshot(pe, roe, de, intrinsic, marketPrice, mos, rating)
    }

    fun calculatePositionSize(
        capital: Double,
        riskPercent: Double,
        entryPrice: Double,
        stopLoss: Double,
        targetPrice: Double,
    ): BrainResult<PositionSizingPlan> {
        if (capital <= 0 || riskPercent <= 0 || riskPercent > 10.0 || entryPrice <= 0) {
            return BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Capital/entry must be positive and risk% should be <= 10%.")
        }
        val riskPerShare = abs(entryPrice - stopLoss)
        if (riskPerShare <= 0.0001) {
            return BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Stop-loss must differ from entry price.")
        }
        val riskBudget = capital * (riskPercent / 100.0)
        val rawQty = (riskBudget / riskPerShare).toInt()
        val maxAffordableQty = (capital / entryPrice).toInt()
        val qty = rawQty.coerceAtMost(maxAffordableQty).coerceAtLeast(0)
        val rewardPerShare = abs(targetPrice - entryPrice)
        val rr = rewardPerShare / riskPerShare
        return BrainResult.Success(
            PositionSizingPlan(
                recommendedQty = qty,
                riskAmount = qty * riskPerShare,
                rewardPerShare = rewardPerShare,
                riskRewardRatio = rr,
                capitalRequired = qty * entryPrice,
            ),
        )
    }

    suspend fun openPaperTrade(
        symbol: String,
        side: String,
        quantity: Int,
        entryPrice: Double,
        stopLoss: Double,
        targetPrice: Double,
        rationale: String,
    ): BrainResult<TradeJournalEntity> {
        if (symbol.isBlank() || quantity <= 0 || entryPrice <= 0) {
            return BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Valid symbol, positive quantity, and entry price required.")
        }
        val cleanSide = side.uppercase()
        if (cleanSide != "BUY" && cleanSide != "SELL") {
            return BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Side must be BUY or SELL.")
        }
        val entry = TradeJournalEntity(
            id = UUID.randomUUID().toString(),
            symbol = symbol.uppercase().trim(),
            side = cleanSide,
            quantity = quantity,
            entryPrice = entryPrice,
            stopLoss = stopLoss,
            targetPrice = targetPrice,
            exitPrice = null,
            pnl = 0.0,
            mode = "PAPER",
            rationale = rationale.ifBlank { "Paper trade logged by Ajay ji" },
            status = "OPEN",
            createdAtMs = System.currentTimeMillis(),
            closedAtMs = null,
        )
        journalDao.upsert(entry)
        return BrainResult.Success(entry, ServiceStatus.OPERATIONAL, "Logged as PAPER trade (real-money trading is locked).")
    }

    suspend fun closePaperTrade(tradeId: String, exitPrice: Double, reason: String = "CLOSED"): BrainResult<TradeJournalEntity> {
        val trade = journalDao.getAll().firstOrNull { it.id == tradeId }
            ?: return BrainResult.Failure(BrainErrorCode.NOT_FOUND, "Trade $tradeId not found.")
        val pnl = if (trade.side == "BUY") {
            (exitPrice - trade.entryPrice) * trade.quantity
        } else {
            (trade.entryPrice - exitPrice) * trade.quantity
        }
        val updated = trade.copy(
            exitPrice = exitPrice,
            pnl = pnl,
            status = reason,
            closedAtMs = System.currentTimeMillis(),
        )
        journalDao.upsert(updated)
        return BrainResult.Success(updated)
    }

    suspend fun attemptLiveTrade(symbol: String, side: String, quantity: Int, price: Double): BrainResult<String> {
        if (!DhannoConfig.REAL_MONEY_TRADING_ENABLED || !brokerAdapter.liveTradingEnabled) {
            return brokerAdapter.placeLiveOrder(symbol, side, quantity, price)
        }
        return brokerAdapter.placeLiveOrder(symbol, side, quantity, price)
    }

    suspend fun computeAnalytics(): TradingAnalytics {
        val all = journalDao.getAll()
        val closed = all.filter { it.status != "OPEN" }
        val openCount = all.size - closed.size
        val wins = closed.filter { it.pnl > 0 }
        val losses = closed.filter { it.pnl < 0 }
        val grossWin = wins.sumOf { it.pnl }
        val grossLoss = abs(losses.sumOf { it.pnl })
        val profitFactor = when {
            grossLoss > 0 -> grossWin / grossLoss
            grossWin > 0 -> Double.POSITIVE_INFINITY
            else -> 0.0
        }
        // Max drawdown across cumulative PnL ordered chronologically
        var peak = 0.0
        var cumulative = 0.0
        var maxDd = 0.0
        closed.sortedBy { it.closedAtMs ?: it.createdAtMs }.forEach { t ->
            cumulative += t.pnl
            if (cumulative > peak) peak = cumulative
            val dd = peak - cumulative
            if (dd > maxDd) maxDd = dd
        }
        return TradingAnalytics(
            totalTrades = all.size,
            openTrades = openCount,
            closedTrades = closed.size,
            winningTrades = wins.size,
            losingTrades = losses.size,
            winRatePct = if (closed.isNotEmpty()) (wins.size.toDouble() / closed.size) * 100.0 else 0.0,
            totalPnl = closed.sumOf { it.pnl },
            profitFactor = profitFactor,
            maxDrawdown = maxDd,
        )
    }

    private fun sma(values: List<Double>, period: Int): Double =
        values.takeLast(period.coerceAtLeast(1)).average()

    private fun ema(values: List<Double>, period: Int): Double {
        if (values.size == 1) return values.first()
        val k = 2.0 / (period + 1)
        var emaVal = values.first()
        for (i in 1 until values.size) {
            emaVal = values[i] * k + emaVal * (1.0 - k)
        }
        return emaVal
    }

    private fun rsi(values: List<Double>, period: Int): Double {
        if (values.size < 2) return 50.0
        val effectivePeriod = period.coerceAtMost(values.size - 1)
        var gains = 0.0
        var losses = 0.0
        for (i in (values.size - effectivePeriod) until values.size) {
            val diff = values[i] - values[i - 1]
            if (diff >= 0) gains += diff else losses += abs(diff)
        }
        val avgGain = gains / effectivePeriod
        val avgLoss = losses / effectivePeriod
        if (avgLoss == 0.0) return 100.0
        val rs = avgGain / avgLoss
        return 100.0 - (100.0 / (1.0 + rs))
    }
}
