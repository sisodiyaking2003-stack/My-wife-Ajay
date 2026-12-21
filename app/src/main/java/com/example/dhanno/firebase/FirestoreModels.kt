package com.example.dhanno.firebase

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

/**
 * Firestore DTOs matching `firestore.rules` and `firebase-blueprint.json` 1:1.
 * All properties have default values, `@Keep`, and `@IgnoreExtraProperties`.
 * Never include `"id"` in raw write maps when `@DocumentId` is present.
 * Boolean uses `privateEntry` (never `isPrivate`) to avoid CustomClassMapper `is`-prefix stripping.
 */
@Keep
@IgnoreExtraProperties
data class CloudMemory(
    @DocumentId val id: String = "",
    val userId: String = "",
    val type: String = "LONG_TERM",
    val memoryKey: String = "",
    val content: String = "",
    val importance: Int = 5,
    val privateEntry: Boolean = false,
    val version: Int = 1,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CloudTradeEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val symbol: String = "",
    val side: String = "BUY",
    val quantity: Int = 1,
    val entryPrice: Double = 0.0,
    val stopLoss: Double = 0.0,
    val targetPrice: Double = 0.0,
    val mode: String = "PAPER",
    val status: String = "OPEN",
    val exitPrice: Double? = null,
    val pnl: Double = 0.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CloudAuditLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val action: String = "",
    val resource: String = "",
    val outcome: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)
