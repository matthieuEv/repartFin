package com.timat.repartfin.data

import com.timat.repartfin.data.local.FinancialProductEntity
import com.timat.repartfin.data.local.MonthlyPlanEntity
import com.timat.repartfin.data.local.MonthlyPurchaseEntity

object CsvExporter {
    fun export(
        products: List<FinancialProductEntity>,
        plans: List<MonthlyPlanEntity>,
        purchases: List<MonthlyPurchaseEntity>,
    ): String {
        return buildString {
            appendLine(
                csvLine(
                    "section",
                    "id",
                    "month",
                    "productId",
                    "name",
                    "accountType",
                    "isin",
                    "targetAllocationBps",
                    "currentQuantity",
                    "yahooSymbol",
                    "lastPriceCents",
                    "lastPriceCurrency",
                    "lastPriceFetchedAtMillis",
                    "isActive",
                    "dcaAmountCents",
                    "cashRemainingCents",
                    "isValidated",
                    "quantity",
                    "priceCents",
                    "investedAmountCents",
                ),
            )
            products.forEach { product ->
                appendLine(
                    csvLine(
                        "product",
                        product.id,
                        "",
                        "",
                        product.name,
                        product.accountType,
                        product.isin,
                        product.targetAllocationBps,
                        product.currentQuantity,
                        product.yahooSymbol.orEmpty(),
                        product.lastPriceCents ?: "",
                        product.lastPriceCurrency.orEmpty(),
                        product.lastPriceFetchedAtMillis ?: "",
                        product.isActive,
                        "",
                        "",
                        "",
                        "",
                        "",
                        "",
                    ),
                )
            }
            plans.forEach { plan ->
                appendLine(
                    csvLine(
                        "monthly_plan",
                        "",
                        plan.month,
                        "",
                        "",
                        "",
                        "",
                        "",
                        "",
                        "",
                        "",
                        "",
                        "",
                        "",
                        plan.dcaAmountCents,
                        plan.cashRemainingCents,
                        plan.isValidated,
                        "",
                        "",
                        "",
                    ),
                )
            }
            purchases.forEach { purchase ->
                appendLine(
                    csvLine(
                        "monthly_purchase",
                        purchase.id,
                        purchase.month,
                        purchase.productId,
                        "",
                        "",
                        "",
                        "",
                        "",
                        "",
                        "",
                        "",
                        "",
                        "",
                        "",
                        "",
                        "",
                        purchase.quantity,
                        purchase.priceCents,
                        purchase.investedAmountCents,
                    ),
                )
            }
        }
    }

    private fun csvLine(vararg values: Any): String {
        return values.joinToString(separator = ";") { value ->
            val raw = value.toString()
            if (raw.any { it == ';' || it == '\n' || it == '\r' || it == '"' }) {
                "\"${raw.replace("\"", "\"\"")}\""
            } else {
                raw
            }
        }
    }
}
