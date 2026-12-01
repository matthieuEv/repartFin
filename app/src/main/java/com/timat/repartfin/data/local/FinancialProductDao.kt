package com.timat.repartfin.data.local

import androidx.room.Dao
import androidx.room.Upsert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FinancialProductDao {
    @Query("SELECT * FROM financial_products ORDER BY isActive DESC, name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<FinancialProductEntity>>

    @Query("SELECT * FROM financial_products ORDER BY isActive DESC, name COLLATE NOCASE ASC")
    suspend fun getAll(): List<FinancialProductEntity>

    @Query("SELECT * FROM financial_products WHERE isActive = 1 ORDER BY name COLLATE NOCASE ASC")
    fun observeActive(): Flow<List<FinancialProductEntity>>

    @Query("SELECT * FROM financial_products WHERE isActive = 1 ORDER BY name COLLATE NOCASE ASC")
    suspend fun getActive(): List<FinancialProductEntity>

    @Query("SELECT * FROM financial_products WHERE isActive = 1 AND (lastPriceCents IS NULL OR lastPriceCurrency != 'EUR') ORDER BY name COLLATE NOCASE ASC")
    suspend fun getActiveWithoutEuroPrice(): List<FinancialProductEntity>

    @Query("SELECT COUNT(*) FROM financial_products")
    suspend fun countAll(): Int

    @Query("SELECT * FROM financial_products WHERE id = :id")
    suspend fun getById(id: Long): FinancialProductEntity?

    @Query("SELECT * FROM financial_products WHERE isin = :isin LIMIT 1")
    suspend fun getByIsin(isin: String): FinancialProductEntity?

    /**
     * Real INSERT-or-UPDATE. Never use OnConflictStrategy.REPLACE here: it deletes the
     * row first, which cascades to monthly_purchases and wipes the product history.
     */
    @Upsert
    suspend fun upsert(product: FinancialProductEntity): Long

    @Query("UPDATE financial_products SET isActive = 1 WHERE id = :id")
    suspend fun reactivate(id: Long)

    @Query("UPDATE financial_products SET isActive = 0 WHERE id = :id")
    suspend fun deactivate(id: Long)

    @Query("DELETE FROM financial_products WHERE id = :id")
    suspend fun delete(id: Long)

    @Query(
        """
        UPDATE financial_products
        SET yahooSymbol = :symbol,
            lastPriceCents = :priceCents,
            lastPriceCurrency = :currency,
            lastPriceFetchedAtMillis = :fetchedAtMillis
        WHERE id = :id
        """,
    )
    suspend fun updatePrice(
        id: Long,
        symbol: String?,
        priceCents: Long?,
        currency: String?,
        fetchedAtMillis: Long?,
    )

    @Query("UPDATE financial_products SET accountType = :accountType WHERE id = :id")
    suspend fun updateAccountType(id: Long, accountType: String)

    @Query("UPDATE financial_products SET currentQuantity = :quantity WHERE id = :id")
    suspend fun updateCurrentQuantity(id: Long, quantity: java.math.BigDecimal)
}
