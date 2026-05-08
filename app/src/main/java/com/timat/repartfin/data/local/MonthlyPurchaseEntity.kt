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
    val priceCents: Long,
    val investedAmountCents: Long,
)
