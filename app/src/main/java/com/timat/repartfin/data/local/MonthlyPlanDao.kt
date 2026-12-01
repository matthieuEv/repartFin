package com.timat.repartfin.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface MonthlyPlanDao {
    @Query("SELECT * FROM monthly_plans WHERE month = :month")
    suspend fun get(month: String): MonthlyPlanEntity?

    @Query("SELECT * FROM monthly_plans ORDER BY month ASC")
    suspend fun getAll(): List<MonthlyPlanEntity>

    @Query("SELECT * FROM monthly_plans WHERE month < :month AND isValidated = 1 ORDER BY month DESC LIMIT 1")
    suspend fun getLastValidatedBefore(month: String): MonthlyPlanEntity?

    @Query("SELECT * FROM monthly_plans WHERE isValidated = 1 ORDER BY month DESC LIMIT 1")
    suspend fun getLastValidated(): MonthlyPlanEntity?

    @Query("SELECT * FROM monthly_plans WHERE isValidated = 1 ORDER BY month DESC")
    fun observeValidated(): kotlinx.coroutines.flow.Flow<List<MonthlyPlanEntity>>

    @Query("SELECT * FROM monthly_plans WHERE month < :month ORDER BY month DESC LIMIT 1")
    suspend fun getLastBefore(month: String): MonthlyPlanEntity?

    @Query("DELETE FROM monthly_plans WHERE month = :month")
    suspend fun delete(month: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(plan: MonthlyPlanEntity)
}
