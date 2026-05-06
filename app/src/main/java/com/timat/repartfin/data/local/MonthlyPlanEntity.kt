package com.timat.repartfin.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "monthly_plans")
data class MonthlyPlanEntity(
    @PrimaryKey
    val month: String,
    val dcaAmountCents: Long,
    val isValidated: Boolean,
)
