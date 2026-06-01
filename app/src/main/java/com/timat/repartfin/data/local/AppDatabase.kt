package com.timat.repartfin.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        FinancialProductEntity::class,
        MonthlyPlanEntity::class,
        MonthlyPurchaseEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
@TypeConverters(BigDecimalConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun financialProductDao(): FinancialProductDao
    abstract fun monthlyPlanDao(): MonthlyPlanDao
    abstract fun monthlyPurchaseDao(): MonthlyPurchaseDao
}
