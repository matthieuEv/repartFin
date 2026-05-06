package com.timat.repartfin.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        FinancialProductEntity::class,
        MonthlyPlanEntity::class,
        MonthlyPurchaseEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun financialProductDao(): FinancialProductDao
    abstract fun monthlyPlanDao(): MonthlyPlanDao
    abstract fun monthlyPurchaseDao(): MonthlyPurchaseDao
}
