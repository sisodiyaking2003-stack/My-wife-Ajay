package com.example.dhanno.engines

import com.example.dhanno.core.BrainErrorCode
import com.example.dhanno.core.BrainResult
import com.example.dhanno.memory.BusinessEntryDao
import com.example.dhanno.memory.BusinessEntryEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.util.UUID

data class FinancialSummary(
    val totalRevenue: Double,
    val totalExpenses: Double,
    val netProfit: Double,
    val entryCount: Int,
)

data class BusinessForecast(
    val monthsAhead: Int,
    val projectedRevenue: Double,
    val projectedExpenses: Double,
    val projectedProfit: Double,
    val assumptionNote: String,
)

data class InventoryItem(
    val sku: String,
    val name: String,
    val quantityOnHand: Int,
    val reorderLevel: Int,
    val unitCost: Double,
    val unitPrice: Double,
)

data class CustomerRecord(
    val id: String,
    val name: String,
    val contact: String,
    val lifetimeValue: Double,
    val notes: String,
)

/**
 * Business Intelligence Engine covering revenue/expense tracking (Room), P&L reporting,
 * break-even calculation, forecasting, inventory & CRM interfaces, and workflow document stubs.
 */
class BusinessEngine(private val entryDao: BusinessEntryDao) {
    val entries: Flow<List<BusinessEntryEntity>> = entryDao.observeAll()

    suspend fun recordEntry(
        type: String, // REVENUE | EXPENSE
        category: String,
        description: String,
        amount: Double,
        customerOrVendor: String = "",
    ): BrainResult<BusinessEntryEntity> {
        val cleanType = type.uppercase()
        if (cleanType != "REVENUE" && cleanType != "EXPENSE") {
            return BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Type must be REVENUE or EXPENSE.")
        }
        if (amount <= 0 || description.isBlank()) {
            return BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Positive amount and description are required.")
        }
        val entity = BusinessEntryEntity(
            id = UUID.randomUUID().toString(),
            entryType = cleanType,
            category = category.ifBlank { "General" },
            description = description.trim(),
            amount = amount,
            customerOrVendor = customerOrVendor.trim(),
            timestampMs = System.currentTimeMillis(),
        )
        entryDao.upsert(entity)
        return BrainResult.Success(entity)
    }

    suspend fun deleteEntry(id: String) = entryDao.deleteById(id)

    suspend fun currentFinancialSummary(): FinancialSummary {
        val list = entries.first()
        val rev = list.filter { it.entryType == "REVENUE" }.sumOf { it.amount }
        val exp = list.filter { it.entryType == "EXPENSE" }.sumOf { it.amount }
        return FinancialSummary(rev, exp, rev - exp, list.size)
    }

    fun calculateBreakEvenUnits(fixedCosts: Double, pricePerUnit: Double, variableCostPerUnit: Double): BrainResult<Double> {
        val contribution = pricePerUnit - variableCostPerUnit
        if (contribution <= 0) {
            return BrainResult.Failure(BrainErrorCode.INVALID_INPUT, "Price per unit must exceed variable cost per unit.")
        }
        return BrainResult.Success(fixedCosts / contribution)
    }

    suspend fun forecastNextMonths(months: Int, monthlyGrowthRatePct: Double = 5.0): BusinessForecast {
        val summary = currentFinancialSummary()
        val baseRev = summary.totalRevenue.coerceAtLeast(0.0)
        val baseExp = summary.totalExpenses.coerceAtLeast(0.0)
        val factor = Math.pow(1.0 + (monthlyGrowthRatePct / 100.0), months.toDouble())
        val projRev = baseRev * factor
        val projExp = baseExp * (1.0 + (monthlyGrowthRatePct / 200.0) * months)
        return BusinessForecast(
            monthsAhead = months,
            projectedRevenue = projRev,
            projectedExpenses = projExp,
            projectedProfit = projRev - projExp,
            assumptionNote = "Simple compounding forecast at ${monthlyGrowthRatePct}% growth/month based on local ledger.",
        )
    }

    suspend fun generateQuickReport(): String {
        val s = currentFinancialSummary()
        val margin = if (s.totalRevenue > 0) (s.netProfit / s.totalRevenue) * 100 else 0.0
        return "Business P&L Report (${s.entryCount} entries) | Revenue: ₹${"%.2f".format(s.totalRevenue)} | " +
            "Expenses: ₹${"%.2f".format(s.totalExpenses)} | Net Profit: ₹${"%.2f".format(s.netProfit)} | Margin: ${"%.1f".format(margin)}%"
    }

    fun checkLowStock(items: List<InventoryItem>): List<InventoryItem> =
        items.filter { it.quantityOnHand <= it.reorderLevel }
}
