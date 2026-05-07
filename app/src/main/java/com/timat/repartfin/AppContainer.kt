package com.timat.repartfin

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.timat.repartfin.data.FinanceRepository
import com.timat.repartfin.data.local.AppDatabase
import com.timat.repartfin.data.price.YahooFinanceApi
import com.timat.repartfin.data.price.YahooPriceProvider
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
    ).addMigrations(MIGRATION_1_2).build()

    private val okHttpClient = OkHttpClient.Builder()
        .addInterceptor(
            HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
            },
        )
        .build()

    private val yahooApi = Retrofit.Builder()
        .baseUrl("https://query1.finance.yahoo.com/")
        .client(okHttpClient)
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(YahooFinanceApi::class.java)

    private val productDao = database.financialProductDao()

    val repository = FinanceRepository(
        productDao = productDao,
        planDao = database.monthlyPlanDao(),
        purchaseDao = database.monthlyPurchaseDao(),
        priceProvider = YahooPriceProvider(yahooApi, productDao),
    )

    init {
        if (BuildConfig.DEBUG) {
            applicationScope.launch {
                repository.seedDebugProductsIfEmpty()
            }
        }
    }

    private companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE monthly_plans ADD COLUMN cashRemainingCents INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
