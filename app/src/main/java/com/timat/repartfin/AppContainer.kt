package com.timat.repartfin

import android.content.Context
import androidx.room.Room
import com.timat.repartfin.data.FinanceRepository
import com.timat.repartfin.data.local.AppDatabase
import com.timat.repartfin.data.price.YahooFinanceApi
import com.timat.repartfin.data.price.YahooPriceProvider
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class AppContainer(context: Context) {
    private val database = Room.databaseBuilder(
        context.applicationContext,
        AppDatabase::class.java,
        "repartfin.db",
    ).build()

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
}
