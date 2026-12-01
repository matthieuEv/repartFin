package com.timat.repartfin

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.timat.repartfin.data.FinanceRepository
import com.timat.repartfin.data.local.AppDatabase
import com.timat.repartfin.data.price.YahooFinanceApi
import com.timat.repartfin.data.price.YahooPriceProvider
import com.timat.repartfin.data.update.AppUpdateChecker
import com.timat.repartfin.data.update.GitHubReleaseApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class AppContainer(context: Context) {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val database = Room.databaseBuilder(
        context.applicationContext,
        AppDatabase::class.java,
        "repartfin.db",
    ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).build()

    private val okHttpClient = OkHttpClient.Builder()
        .addInterceptor(
            HttpLoggingInterceptor().apply {
                level = if (BuildConfig.DEBUG) {
                    HttpLoggingInterceptor.Level.BASIC
                } else {
                    HttpLoggingInterceptor.Level.NONE
                }
            },
        )
        .build()

    private val yahooApi = Retrofit.Builder()
        .baseUrl("https://query1.finance.yahoo.com/")
        .client(okHttpClient)
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(YahooFinanceApi::class.java)

    private val githubReleaseApi = Retrofit.Builder()
        .baseUrl("https://api.github.com/")
        .client(okHttpClient)
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(GitHubReleaseApi::class.java)

    private val productDao = database.financialProductDao()

    val preferences = AppPreferences(context.applicationContext)

    val repository = FinanceRepository(
        database = database,
        productDao = productDao,
        planDao = database.monthlyPlanDao(),
        purchaseDao = database.monthlyPurchaseDao(),
        priceProvider = YahooPriceProvider(yahooApi, productDao),
    )

    val updateChecker = AppUpdateChecker(githubReleaseApi)

    init {
        if (BuildConfig.DEBUG) {
            applicationScope.launch {
                repository.seedDebugProductsIfEmpty()
            }
        }
    }

    companion object {
        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE monthly_plans ADD COLUMN cashRemainingCents INTEGER NOT NULL DEFAULT 0")
            }
        }

        internal val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE financial_products_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        accountType TEXT NOT NULL,
                        isin TEXT NOT NULL,
                        targetAllocationBps INTEGER NOT NULL,
                        initialQuantity TEXT NOT NULL,
                        yahooSymbol TEXT,
                        lastPriceCents INTEGER,
                        lastPriceCurrency TEXT,
                        lastPriceFetchedAtMillis INTEGER,
                        isActive INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO financial_products_new (
                        id, name, accountType, isin, targetAllocationBps, initialQuantity,
                        yahooSymbol, lastPriceCents, lastPriceCurrency, lastPriceFetchedAtMillis, isActive
                    )
                    SELECT
                        id, name, accountType, isin, targetAllocationBps, CAST(initialQuantity AS TEXT),
                        yahooSymbol, lastPriceCents, lastPriceCurrency, lastPriceFetchedAtMillis, isActive
                    FROM financial_products
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE monthly_purchases_tmp (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        month TEXT NOT NULL,
                        productId INTEGER NOT NULL,
                        quantity TEXT NOT NULL,
                        priceCents INTEGER NOT NULL,
                        investedAmountCents INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO monthly_purchases_tmp (
                        id, month, productId, quantity, priceCents, investedAmountCents
                    )
                    SELECT id, month, productId, CAST(quantity AS TEXT), priceCents, investedAmountCents
                    FROM monthly_purchases
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE monthly_purchases")
                db.execSQL("DROP TABLE financial_products")
                db.execSQL("ALTER TABLE financial_products_new RENAME TO financial_products")
                db.execSQL("CREATE UNIQUE INDEX index_financial_products_isin ON financial_products(isin)")

                db.execSQL(
                    """
                    CREATE TABLE monthly_purchases_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        month TEXT NOT NULL,
                        productId INTEGER NOT NULL,
                        quantity TEXT NOT NULL,
                        priceCents INTEGER NOT NULL,
                        investedAmountCents INTEGER NOT NULL,
                        FOREIGN KEY(productId) REFERENCES financial_products(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO monthly_purchases_new (
                        id, month, productId, quantity, priceCents, investedAmountCents
                    )
                    SELECT id, month, productId, quantity, priceCents, investedAmountCents
                    FROM monthly_purchases_tmp
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE monthly_purchases_tmp")
                db.execSQL("ALTER TABLE monthly_purchases_new RENAME TO monthly_purchases")
                db.execSQL("CREATE INDEX index_monthly_purchases_month ON monthly_purchases(month)")
                db.execSQL("CREATE INDEX index_monthly_purchases_productId ON monthly_purchases(productId)")
            }
        }

        internal val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE financial_products_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        accountType TEXT NOT NULL,
                        isin TEXT NOT NULL,
                        targetAllocationBps INTEGER NOT NULL,
                        currentQuantity TEXT NOT NULL,
                        yahooSymbol TEXT,
                        lastPriceCents INTEGER,
                        lastPriceCurrency TEXT,
                        lastPriceFetchedAtMillis INTEGER,
                        isActive INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO financial_products_new (
                        id, name, accountType, isin, targetAllocationBps, currentQuantity,
                        yahooSymbol, lastPriceCents, lastPriceCurrency, lastPriceFetchedAtMillis, isActive
                    )
                    SELECT
                        product.id,
                        product.name,
                        product.accountType,
                        product.isin,
                        product.targetAllocationBps,
                        CAST(
                            CAST(product.initialQuantity AS REAL) +
                            COALESCE((
                                SELECT SUM(CAST(purchase.quantity AS REAL))
                                FROM monthly_purchases purchase
                                WHERE purchase.productId = product.id
                            ), 0)
                            AS TEXT
                        ),
                        product.yahooSymbol,
                        product.lastPriceCents,
                        product.lastPriceCurrency,
                        product.lastPriceFetchedAtMillis,
                        product.isActive
                    FROM financial_products product
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE monthly_purchases_tmp (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        month TEXT NOT NULL,
                        productId INTEGER NOT NULL,
                        quantity TEXT NOT NULL,
                        priceCents INTEGER NOT NULL,
                        investedAmountCents INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO monthly_purchases_tmp (
                        id, month, productId, quantity, priceCents, investedAmountCents
                    )
                    SELECT id, month, productId, quantity, priceCents, investedAmountCents
                    FROM monthly_purchases
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE monthly_purchases")
                db.execSQL("DROP TABLE financial_products")
                db.execSQL("ALTER TABLE financial_products_new RENAME TO financial_products")
                db.execSQL("CREATE UNIQUE INDEX index_financial_products_isin ON financial_products(isin)")

                db.execSQL(
                    """
                    CREATE TABLE monthly_purchases_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        month TEXT NOT NULL,
                        productId INTEGER NOT NULL,
                        quantity TEXT NOT NULL,
                        priceCents INTEGER NOT NULL,
                        investedAmountCents INTEGER NOT NULL,
                        FOREIGN KEY(productId) REFERENCES financial_products(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO monthly_purchases_new (
                        id, month, productId, quantity, priceCents, investedAmountCents
                    )
                    SELECT id, month, productId, quantity, priceCents, investedAmountCents
                    FROM monthly_purchases_tmp
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE monthly_purchases_tmp")
                db.execSQL("ALTER TABLE monthly_purchases_new RENAME TO monthly_purchases")
                db.execSQL("CREATE INDEX index_monthly_purchases_month ON monthly_purchases(month)")
                db.execSQL("CREATE INDEX index_monthly_purchases_productId ON monthly_purchases(productId)")
            }
        }

        /** V2: adds validation timestamp and the proposed limit price. Non destructive. */
        internal val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE monthly_plans ADD COLUMN validatedAtMillis INTEGER")
                db.execSQL("ALTER TABLE monthly_purchases ADD COLUMN limitPriceCents INTEGER")
            }
        }
    }
}
