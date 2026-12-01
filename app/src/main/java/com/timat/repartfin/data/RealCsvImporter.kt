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
        val holdingsByKey = linkedMapOf<ProductKey, BigDecimal>()
        val ignoredRows = parsed.malformedLines
            .map { RealCsvIgnoredRow(it, "Nombre de colonnes incorrect.") }
            .toMutableList()
        val importableMonths = linkedSetOf<String>()
        var importedRows = 0

        parsed.rows.forEach { row ->
            val values = row.values
            val line = row.lineNumber
            holdingDelta(values)?.let { (key, delta) ->
                holdingsByKey[key] = (holdingsByKey[key] ?: BigDecimal.ZERO) + delta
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
        val holdings = products
            .filter { it.isActive }
            .map { product -> holdingFor(product, holdingsByKey) }
            // Nothing recognised at all: probably the wrong file, never reset everything to 0.
            .takeIf { list -> list.any { it.foundInFile } }
            .orEmpty()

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
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lineSequence()
            .mapIndexed { index, line -> index + 1 to line }
            .filter { (_, line) -> line.isNotBlank() }
            .map { (lineNumber, line) -> ParsedLine(lineNumber, parseCsvLine(line)) }
            .toList()
        val header = records.firstOrNull() ?: return ParsedCsv(emptyList(), emptyList())
        val headers = header.values.map { it.trim().removePrefix("\uFEFF") }
        val malformedLines = mutableListOf<Int>()
        val rows = records.drop(1).mapNotNull { record ->
            if (record.values.size != headers.size) {
                malformedLines += record.lineNumber
                null
            } else {
                ParsedCsvRow(
                    lineNumber = record.lineNumber,
                    values = headers.zip(record.values).associate { (key, value) -> key to value.trim() },
                )
            }
        }
        return ParsedCsv(headers, rows, malformedLines)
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

    /**
     * Net share movement of a row for its (ISIN, account): trades plus security transfers
     * (DELIVERY rows such as FREE_RECEIPT / FREE_DELIVERY carry signed quantities).
     */
    private fun holdingDelta(values: Map<String, String>): Pair<ProductKey, BigDecimal>? {
        val accountType = accountTypeOf(values.getValue("account_type")) ?: return null
        val isin = values.getValue("symbol").trim().uppercase()
        if (isin.isEmpty()) return null
        val shares = values.getValue("shares").toBigDecimalOrNull() ?: return null
        if (shares.signum() == 0) return null
        val delta = when (values.getValue("category")) {
            "TRADING" -> when (values.getValue("type")) {
                "BUY" -> shares.abs()
                "SELL" -> shares.abs().negate()
                else -> return null
            }
            "DELIVERY" -> shares
            else -> return null
        }
        return ProductKey(isin, accountType) to delta
    }

    /**
     * Holding of [product] in the file. Falls back to the same ISIN in another account when the
     * configured account has no movement at all, and reports that account so it can be fixed.
     */
    private fun holdingFor(
        product: FinancialProductEntity,
        holdingsByKey: Map<ProductKey, BigDecimal>,
    ): RealCsvImportHoldingPreview {
        val isin = product.isin.trim().uppercase()
        val exact = holdingsByKey[ProductKey(isin, product.accountType)]
        val otherAccounts = holdingsByKey.filterKeys { it.isin == isin && it.accountType != product.accountType }
        val fileAccountType = if (exact == null && otherAccounts.size == 1) otherAccounts.keys.single().accountType else null
        val quantity = exact ?: fileAccountType?.let { otherAccounts.values.single() } ?: BigDecimal.ZERO
        return RealCsvImportHoldingPreview(
            productId = product.id,
            name = product.name,
            isin = product.isin,
            accountType = product.accountType,
            quantity = quantity.coerceAtLeast(BigDecimal.ZERO),
            foundInFile = exact != null || fileAccountType != null,
            fileAccountType = fileAccountType,
        )
    }

    private fun accountTypeOf(value: String): String? = when (value) {
        "PEA" -> "PEA"
        "DEFAULT" -> "CTO"
        else -> null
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
        val malformedLines: List<Int> = emptyList(),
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

    fun toAccountTypeFixes(): Map<Long, String> {
        return holdings.mapNotNull { holding -> holding.fileAccountType?.let { holding.productId to it } }.toMap()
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
    /** False when the ISIN never appears in the file: the holding will be reset to 0. */
    val foundInFile: Boolean = true,
    /** Account the ISIN was found in, when it differs from the product's configured account. */
    val fileAccountType: String? = null,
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
