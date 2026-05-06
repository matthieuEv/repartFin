package com.timat.repartfin.domain

interface PriceProvider {
    suspend fun getLatestPrice(isin: String): PriceQuote
}
