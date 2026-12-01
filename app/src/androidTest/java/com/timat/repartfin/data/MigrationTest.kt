package com.timat.repartfin.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.timat.repartfin.AppContainer
import com.timat.repartfin.data.local.AppDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** V1 (schema 4) data must survive the V2 upgrade untouched. */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
    )

    @Test
    fun migrate4To5KeepsProductsPlansAndPurchases() {
        helper.createDatabase(DB_NAME, 4).apply {
            execSQL(
                """
                INSERT INTO financial_products (id, name, accountType, isin, targetAllocationBps, currentQuantity,
                    yahooSymbol, lastPriceCents, lastPriceCurrency, lastPriceFetchedAtMillis, isActive)
                VALUES (1, 'World', 'PEA', 'FR001400U5Q4', 10000, '12.5', 'DCAM.PA', 624, 'EUR', 1, 1)
                """.trimIndent(),
            )
            execSQL("INSERT INTO monthly_plans (month, dcaAmountCents, cashRemainingCents, isValidated) VALUES ('2026-10', 50000, 3700, 1)")
            execSQL(
                "INSERT INTO monthly_purchases (id, month, productId, quantity, priceCents, investedAmountCents) " +
                    "VALUES (1, '2026-10', 1, '43', 700, 30100)",
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(DB_NAME, 5, true, AppContainer.MIGRATION_4_5)

        db.query("SELECT currentQuantity, targetAllocationBps FROM financial_products WHERE id = 1").use {
            assertTrue(it.moveToFirst())
            assertEquals("12.5", it.getString(0))
            assertEquals(10000, it.getInt(1))
        }
        db.query("SELECT cashRemainingCents, isValidated, validatedAtMillis FROM monthly_plans WHERE month = '2026-10'").use {
            assertTrue(it.moveToFirst())
            assertEquals(3700, it.getInt(0))
            assertEquals(1, it.getInt(1))
            assertTrue(it.isNull(2))
        }
        db.query("SELECT quantity, investedAmountCents, limitPriceCents FROM monthly_purchases WHERE id = 1").use {
            assertTrue(it.moveToFirst())
            assertEquals("43", it.getString(0))
            assertEquals(30100, it.getInt(1))
            assertTrue(it.isNull(2))
        }
    }

    private companion object {
        const val DB_NAME = "migration-test"
    }
}
