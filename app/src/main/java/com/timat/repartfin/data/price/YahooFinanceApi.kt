package com.timat.repartfin.data.price

import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface YahooFinanceApi {
    @GET("v1/finance/search")
    suspend fun search(
        @Query("q") query: String,
        @Query("quotesCount") quotesCount: Int = 5,
        @Query("newsCount") newsCount: Int = 0,
    ): YahooSearchResponse

    @GET("v8/finance/chart/{symbol}")
    suspend fun chart(
        @Path("symbol") symbol: String,
        @Query("range") range: String = "1d",
        @Query("interval") interval: String = "1d",
    ): YahooChartResponse
}

data class YahooSearchResponse(
    val quotes: List<YahooSearchQuote> = emptyList(),
)

data class YahooSearchQuote(
    val symbol: String? = null,
    val shortname: String? = null,
    val longname: String? = null,
)

data class YahooChartResponse(
    val chart: YahooChartResult = YahooChartResult(),
)

data class YahooChartResult(
    val result: List<YahooChartItem>? = null,
)

data class YahooChartItem(
    val meta: YahooChartMeta? = null,
)

data class YahooChartMeta(
    val regularMarketPrice: Double? = null,
    val previousClose: Double? = null,
    val currency: String? = null,
    val symbol: String? = null,
    val regularMarketTime: Long? = null,
)
