package com.timat.repartfin.data

import com.timat.repartfin.data.local.FinancialProductEntity
import com.timat.repartfin.data.local.MonthlyPurchaseEntity
import java.math.BigDecimal
import java.math.RoundingMode

object RealCsvImporter {
    fun preview(
        csv: String,
        month: String,
        products: List<FinancialProductEntity>,
    ): RealCsvImportPreview {
        val parsed = parseCsv(csv)
        if (parsed.rows.isEmpty()) {
            return RealCsvImportPreview(
                month = month,
                purchases = emptyList(),
                ignoredRows = listOf(RealCsvIgnoredRow(0, "Fichier CSV vide.")),
            )
        }
        val missingHeaders = RequiredHeaders.filter { it !in parsed.headers }
        if (missingHeaders.isNotEmpty()) {
            return RealCsvImportPreview(
                month = month,
                purchases = emptyList(),
                ignoredRows = listOf(
                    RealCsvIgnoredRow(
                        1,
                        "Colonnes manquantes : ${missingHeaders.joinToString()}",
                    ),
                ),
            )
        }

        val productsByKey = products
            .filter { it.isActive }
            .associateBy { ProductKey(it.isin.trim().uppercase(), it.accountType) }
        val aggregates = linkedMapOf<Long, ImportAggregate>()
        val holdingAggregates = linkedMapOf<Long, HoldingAggregate>()
        val ignoredRows = mutableListOf<RealCsvIgnoredRow>()
        val importableMonths = linkedSetOf<String>()
        var importedRows = 0

        parsed.rows.forEach { row ->
            val values = row.values
            val line = row.lineNumber
            compatibleHolding(values, productsByKey)?.let { holding ->
                val aggregate = holdingAggregates.getOrPut(holding.product.id) {
                    HoldingAggregate(product = holding.product)
                }
                aggregate.quantity += holding.quantityDelta
            }
            if (values.getValue("date").take(7) != month) {
                compatibleImportMonth(values, productsByKey)?.let(importableMonths::add)
                ignoredRows += RealCsvIgnoredRow(line, "Mois différent.")
                return@forEach
            }
            if (values.getValue("category") != "TRADING" || values.getValue("type") != "BUY") {
                ignoredRows += RealCsvIgnoredRow(line, "Ligne non achat.")
                return@forEach
            }
            if (values.getValue("currency") != "EUR") {
                ignoredRows += RealCsvIgnoredRow(line, "Devise non EUR.")
                return@forEach
            }
            val accountType = when (values.getValue("account_type")) {
                "PEA" -> "PEA"
                "DEFAULT" -> "CTO"
                else -> null
            }
            if (accountType == null) {
                ignoredRows += RealCsvIgnoredRow(line, "Compte non suivi.")
                return@forEach
            }
            val isin = values.getValue("symbol").trim().uppercase()
            val product = productsByKey[ProductKey(isin, accountType)]
            if (product == null) {
                ignoredRows += RealCsvIgnoredRow(line, "Produit absent ou compte incompatible : $isin.")
                return@forEach
            }
            val shares = values.getValue("shares").toBigDecimalOrNull()
            val amount = values.getValue("amount").toBigDecimalOrNull()
            if (shares == null || shares <= BigDecimal.ZERO || amount == null || amount >= BigDecimal.ZERO) {
                ignoredRows += RealCsvIgnoredRow(line, "Quantité ou montant invalide.")
                return@forEach
            }

            val investedAmountCents = amount.abs().toCents()
            val aggregate = aggregates.getOrPut(product.id) {
                ImportAggregate(product = product)
            }
            aggregate.quantity += shares
            aggregate.investedAmountCents += investedAmountCents
            importedRows++
        }

        val purchases = aggregates.values.map { aggregate ->
            val priceCents = aggregate.averagePriceCents()
            RealCsvImportPurchasePreview(
                productId = aggregate.product.id,
                name = aggregate.product.name,
                isin = aggregate.product.isin,
                accountType = aggregate.product.accountType,
                quantity = aggregate.quantity,
                priceCents = priceCents,
                investedAmountCents = aggregate.investedAmountCents,
            )
        }
        val holdings = if (holdingAggregates.isEmpty()) {
            emptyList()
        } else {
            products
                .filter { it.isActive }
                .map { product ->
                    val quantity = holdingAggregates[product.id]
                        ?.quantity
                        ?.coerceAtLeast(BigDecimal.ZERO)
                        ?: BigDecimal.ZERO
                    RealCsvImportHoldingPreview(
                        productId = product.id,
                        name = product.name,
                        isin = product.isin,
                        accountType = product.accountType,
                        quantity = quantity,
                    )
                }
        }

        return RealCsvImportPreview(
            month = month,
            holdings = holdings,
            purchases = purchases,
            ignoredRows = ignoredRows,
            importedRows = importedRows,
            importableMonths = importableMonths.sortedDescending(),
        )
    }

    private fun parseCsv(csv: String): ParsedCsv {
        val records = csv
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lineSequence()
            .filter { it.isNotBlank() }
            .mapIndexed { index, line -> ParsedLine(index + 1, parseCsvLine(line)) }
            .toList()
        val header = records.firstOrNull() ?: return ParsedCsv(emptyList(), emptyList())
        val headers = header.values.map { it.trim() }
        val rows = records.drop(1).mapNotNull { record ->
            if (record.values.size != headers.size) {
                null
            } else {
                ParsedCsvRow(
                    lineNumber = record.lineNumber,
                    values = headers.zip(record.values).associate { (key, value) -> key to value.trim() },
                )
            }
        }
        return ParsedCsv(headers, rows)
    }

    private fun parseCsvLine(line: String): List<String> {
        val values = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var index = 0
        while (index < line.length) {
            val char = line[index]
            when {
                char == '"' && inQuotes && index + 1 < line.length && line[index + 1] == '"' -> {
                    current.append('"')
                    index++
                }
                char == '"' -> inQuotes = !inQuotes
                char == ',' && !inQuotes -> {
                    values += current.toString()
                    current.clear()
                }
                else -> current.append(char)
            }
            index++
        }
        values += current.toString()
        return values
    }

    private fun compatibleHolding(
        values: Map<String, String>,
        productsByKey: Map<ProductKey, FinancialProductEntity>,
    ): HoldingDelta? {
        if (values.getValue("category") != "TRADING") return null
        val type = values.getValue("type")
        if (type != "BUY" && type != "SELL") return null
        val accountType = when (values.getValue("account_type")) {
            "PEA" -> "PEA"
            "DEFAULT" -> "CTO"
            else -> return null
        }
        val isin = values.getValue("symbol").trim().uppercase()
        val product = productsByKey[ProductKey(isin, accountType)] ?: return null
        val shares = values.getValue("shares").toBigDecimalOrNull() ?: return null
        if (shares == BigDecimal.ZERO) return null
        val quantityDelta = when (type) {
            "BUY" -> shares.abs()
            "SELL" -> shares.abs().negate()
            else -> return null
        }
        return HoldingDelta(product = product, quantityDelta = quantityDelta)
    }

    private fun compatibleImportMonth(
        values: Map<String, String>,
        productsByKey: Map<ProductKey, FinancialProductEntity>,
    ): String? {
        val rowMonth = values.getValue("date").take(7)
        if (rowMonth.length != 7) return null
        if (values.getValue("category") != "TRADING" || values.getValue("type") != "BUY") return null
        if (values.getValue("currency") != "EUR") return null
        val accountType = when (values.getValue("account_type")) {
            "PEA" -> "PEA"
            "DEFAULT" -> "CTO"
            else -> return null
        }
        val isin = values.getValue("symbol").trim().uppercase()
        if (productsByKey[ProductKey(isin, accountType)] == null) return null
        val shares = values.getValue("shares").toBigDecimalOrNull()
        val amount = values.getValue("amount").toBigDecimalOrNull()
        if (shares == null || shares <= BigDecimal.ZERO || amount == null || amount >= BigDecimal.ZERO) {
            return null
        }
        return rowMonth
    }

    private fun BigDecimal.toCents(): Long {
        return movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong()
    }

    private data class ProductKey(
        val isin: String,
        val accountType: String,
    )

    private data class HoldingDelta(
        val product: FinancialProductEntity,
        val quantityDelta: BigDecimal,
    )

    private data class HoldingAggregate(
        val product: FinancialProductEntity,
        var quantity: BigDecimal = BigDecimal.ZERO,
    )

    private data class ImportAggregate(
        val product: FinancialProductEntity,
        var quantity: BigDecimal = BigDecimal.ZERO,
        var investedAmountCents: Long = 0L,
    ) {
        fun averagePriceCents(): Long {
            if (quantity <= BigDecimal.ZERO) return 0L
            return investedAmountCents.toBigDecimal()
                .divide(quantity, 0, RoundingMode.HALF_UP)
                .toLong()
        }
    }

    private data class ParsedCsv(
        val headers: List<String>,
        val rows: List<ParsedCsvRow>,
    )

    private data class ParsedCsvRow(
        val lineNumber: Int,
        val values: Map<String, String>,
    )

    private data class ParsedLine(
        val lineNumber: Int,
        val values: List<String>,
    )

    private val RequiredHeaders = setOf(
        "date",
        "account_type",
        "category",
        "type",
        "symbol",
        "shares",
        "amount",
        "currency",
    )
}

data class RealCsvImportPreview(
    val month: String,
    val holdings: List<RealCsvImportHoldingPreview> = emptyList(),
    val purchases: List<RealCsvImportPurchasePreview>,
    val ignoredRows: List<RealCsvIgnoredRow>,
    val importedRows: Int = purchases.size,
    val importableMonths: List<String> = emptyList(),
) {
    val importedCount: Int
        get() = importedRows

    val ignoredCount: Int
        get() = ignoredRows.size

    fun toMonthlyPurchases(): List<MonthlyPurchaseEntity> {
        return purchases.map { purchase ->
            MonthlyPurchaseEntity(
                month = month,
                productId = purchase.productId,
                quantity = purchase.quantity,
                priceCents = purchase.priceCents,
                investedAmountCents = purchase.investedAmountCents,
            )
        }
    }

    fun toCurrentQuantities(): Map<Long, BigDecimal> {
        return holdings.associate { holding -> holding.productId to holding.quantity }
    }
}

data class RealCsvImportHoldingPreview(
    val productId: Long,
    val name: String,
    val isin: String,
    val accountType: String,
    val quantity: BigDecimal,
)

data class RealCsvImportPurchasePreview(
    val productId: Long,
    val name: String,
    val isin: String,
    val accountType: String,
    val quantity: BigDecimal,
    val priceCents: Long,
    val investedAmountCents: Long,
)

data class RealCsvIgnoredRow(
    val lineNumber: Int,
    val reason: String,
)
