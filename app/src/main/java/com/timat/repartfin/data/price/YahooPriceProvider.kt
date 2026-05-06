package com.timat.repartfin.data.price

import com.timat.repartfin.data.local.FinancialProductDao
import com.timat.repartfin.domain.PriceProvider
import com.timat.repartfin.domain.PriceQuote
import com.timat.repartfin.domain.PriceState
import kotlin.math.roundToLong

class YahooPriceProvider(
    private val api: YahooFinanceApi,
    private val productDao: FinancialProductDao,
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
) : PriceProvider {
    override suspend fun getLatestPrice(isin: String): PriceQuote {
        val normalizedIsin = isin.trim().uppercase()
        val cachedProduct = productDao.getByIsin(normalizedIsin)
        return runCatching {
            val symbol = cachedProduct?.yahooSymbol ?: resolveSymbol(normalizedIsin)
            val meta = api.chart(symbol).chart.result
                ?.firstOrNull()
                ?.meta
            val price = meta?.regularMarketPrice ?: meta?.previousClose
            val currency = meta?.currency
            if (price == null || currency.isNullOrBlank()) {
                cachedProduct.toCachedOrUnavailable()
            } else {
                PriceQuote(
                    priceCents = (price * 100).roundToLong(),
                    currency = currency,
                    symbol = meta.symbol ?: symbol,
                    fetchedAtMillis = (meta.regularMarketTime?.times(1000L)) ?: clockMillis(),
                    state = PriceState.Fresh,
                )
            }
        }.getOrElse {
            cachedProduct.toCachedOrUnavailable()
        }
    }

    private suspend fun resolveSymbol(isin: String): String {
        return api.search(isin).quotes
            .firstOrNull { !it.symbol.isNullOrBlank() }
            ?.symbol
            ?: error("No Yahoo symbol found for $isin")
    }

    private fun com.timat.repartfin.data.local.FinancialProductEntity?.toCachedOrUnavailable(): PriceQuote {
        if (this?.lastPriceCents != null && !lastPriceCurrency.isNullOrBlank()) {
            return PriceQuote(
                priceCents = lastPriceCents,
                currency = lastPriceCurrency,
                symbol = yahooSymbol,
                fetchedAtMillis = lastPriceFetchedAtMillis,
                state = PriceState.Cached,
            )
        }
        return PriceQuote(
            priceCents = null,
            currency = "EUR",
            symbol = this?.yahooSymbol,
            fetchedAtMillis = null,
            state = PriceState.Unavailable,
        )
    }
}
