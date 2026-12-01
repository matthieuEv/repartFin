package com.timat.repartfin.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.math.BigDecimal

@Entity(
    tableName = "monthly_purchases",
    foreignKeys = [
        ForeignKey(
            entity = FinancialProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("month"),
        Index("productId"),
    ],
)
data class MonthlyPurchaseEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val month: String,
    val productId: Long,
    val quantity: BigDecimal,
    /** Real executed unit price (V2). Older rows may hold the buffered calculation price. */
    val priceCents: Long,
    /** Real amount paid for the line, fees included. */
    val investedAmountCents: Long,
    /** Limit price proposed by the app when the order was prepared (V2+, null before). */
    val limitPriceCents: Long? = null,
)
