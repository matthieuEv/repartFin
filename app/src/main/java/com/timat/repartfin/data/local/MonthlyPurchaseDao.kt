package com.timat.repartfin.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

@Dao
interface MonthlyPurchaseDao {
    @Query("SELECT * FROM monthly_purchases WHERE month < :month")
    suspend fun getBeforeMonth(month: String): List<MonthlyPurchaseEntity>

    @Query("SELECT * FROM monthly_purchases ORDER BY month ASC, productId ASC")
    suspend fun getAll(): List<MonthlyPurchaseEntity>

    @Query("SELECT * FROM monthly_purchases WHERE month = :month")
    suspend fun getForMonth(month: String): List<MonthlyPurchaseEntity>

    @Query("SELECT COUNT(*) FROM monthly_purchases WHERE productId = :productId")
    suspend fun countForProduct(productId: Long): Int

    @Query("DELETE FROM monthly_purchases WHERE month = :month")
    suspend fun deleteForMonth(month: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(purchases: List<MonthlyPurchaseEntity>)

    @Transaction
    suspend fun replaceForMonth(month: String, purchases: List<MonthlyPurchaseEntity>) {
        deleteForMonth(month)
        insertAll(purchases)
    }
}
