package com.timat.repartfin.data.price

import android.util.Log
import com.timat.repartfin.BuildConfig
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
        debug("resolve isin=$normalizedIsin cachedSymbol=${cachedProduct?.yahooSymbol} cachedCurrency=${cachedProduct?.lastPriceCurrency}")
        return runCatching {
            val cachedQuote = cachedProduct?.yahooSymbol
                ?.let { symbol ->
                    runCatching { fetchQuote(symbol) }
                        .onSuccess { quote -> debug("cached symbol quote ${quote.debugSummary()}") }
                        .onFailure { error -> debug("cached symbol failed symbol=$symbol error=${error.message}") }
                        .getOrNull()
                }

            if (cachedQuote?.currency == "EUR" && cachedQuote.priceCents != null) {
                debug("selected cached EUR quote ${cachedQuote.debugSummary()}")
                cachedQuote
            } else {
                resolveBestQuote(normalizedIsin, cachedQuote)
            }
        }.getOrElse { error ->
            if (error is kotlin.coroutines.cancellation.CancellationException) throw error
            debug("resolve failed isin=$normalizedIsin fallback cache error=${error.message}")
            cachedProduct.toCachedOrUnavailable()
        }
    }

    private suspend fun resolveBestQuote(
        isin: String,
        fallbackQuote: PriceQuote?,
    ): PriceQuote {
        val searchSymbols = api.search(isin, quotesCount = 20).quotes
            .mapNotNull { it.symbol?.trim()?.takeIf(String::isNotBlank) }
            .distinct()
        val symbols = expandEuropeanCandidates(searchSymbols)
        debug("search isin=$isin candidates=${searchSymbols.joinToString()}")
        debug("expanded isin=$isin candidates=${symbols.joinToString()}")
        if (symbols.isEmpty()) return fallbackQuote ?: error("No Yahoo symbol found for $isin")

        var firstAvailableQuote = fallbackQuote?.takeIf { it.priceCents != null }
        symbols.forEach { symbol ->
            val quote = runCatching { fetchQuote(symbol) }
                .onSuccess { quote -> debug("candidate quote ${quote.debugSummary()}") }
                .onFailure { error -> debug("candidate failed symbol=$symbol error=${error.message}") }
                .getOrNull()
                ?: return@forEach
            if (quote.priceCents != null && firstAvailableQuote == null) {
                firstAvailableQuote = quote
            }
            if (quote.priceCents != null && quote.currency == "EUR") {
                debug("selected EUR candidate ${quote.debugSummary()}")
                return quote
            }
        }
        val fallback = firstAvailableQuote ?: error("No Yahoo price found for $isin")
        debug("no EUR candidate found, selected fallback ${fallback.debugSummary()}")
        return fallback
    }

    private fun expandEuropeanCandidates(symbols: List<String>): List<String> {
        // Direct search hits (mapped to the ISIN by Yahoo) are always tried before
        // guessed listings of the same ticker on other EUR exchanges.
        val expanded = linkedSetOf<String>()
        expanded += symbols
        symbols.forEach { symbol ->
            val baseTicker = symbol.substringBefore('.').takeIf(String::isNotBlank) ?: return@forEach
            eurYahooSuffixes.forEach { suffix -> expanded += "$baseTicker$suffix" }
        }
        return expanded.toList()
    }

    private suspend fun fetchQuote(symbol: String): PriceQuote {
        val meta = api.chart(symbol).chart.result
            ?.firstOrNull()
            ?.meta
        val price = meta?.regularMarketPrice ?: meta?.previousClose
        val currency = meta?.currency
        if (price == null || currency.isNullOrBlank()) {
            error("No Yahoo price found for $symbol")
        }
        return PriceQuote(
            priceCents = (price * 100).roundToLong(),
            currency = currency,
            symbol = meta.symbol ?: symbol,
            fetchedAtMillis = (meta.regularMarketTime?.times(1000L)) ?: clockMillis(),
            state = PriceState.Fresh,
        )
    }

    private fun PriceQuote.debugSummary(): String {
        return "symbol=$symbol currency=$currency priceCents=$priceCents state=$state fetchedAt=$fetchedAtMillis"
    }

    private fun debug(message: String) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, message)
        }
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
            currency = "",
            symbol = this?.yahooSymbol,
            fetchedAtMillis = null,
            state = PriceState.Unavailable,
        )
    }
}

private const val TAG = "YahooPriceProvider"

private val eurYahooSuffixes = listOf(
    ".PA", // Euronext Paris
    ".DE", // Xetra
    ".F", // Frankfurt
    ".AS", // Euronext Amsterdam
    ".MI", // Borsa Italiana
    ".MC", // Bolsa Madrid
    ".BR", // Euronext Brussels
    ".VI", // Vienna
)
