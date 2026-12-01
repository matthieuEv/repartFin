package com.timat.repartfin.domain

import com.timat.repartfin.BuildConfig
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.roundToInt

class AllocationCalculator {
    fun calculate(
        products: List<AllocationProduct>,
        validatedPurchases: List<ValidatedPurchase>,
        monthlyDcaCents: Long,
        quantityOverrides: Map<Long, BigDecimal> = emptyMap(),
        safetyMarginBps: Int = 0,
    ): AllocationCalculationResult {
        debug("start dca=$monthlyDcaCents products=${products.joinToString { it.debugSummary() }} validated=${validatedPurchases.joinToString()}")
        if (products.isEmpty()) {
            return AllocationCalculationResult.Error(
                AllocationError.NoActiveProduct,
                "Aucun produit actif.",
            )
        }
        if (products.sumOf { it.targetAllocationBps } != FULL_ALLOCATION_BPS) {
            return AllocationCalculationResult.Error(
                AllocationError.InvalidTargetSum,
                "La somme des allocations cible doit être égale à 100 %.",
            )
        }
        if (safetyMarginBps !in 0..FULL_ALLOCATION_BPS) {
            return AllocationCalculationResult.Error(
                AllocationError.InvalidSafetyMargin,
                "La marge de sécurité doit être comprise entre 0 et 100 %.",
            )
        }
        val marketPriceById = products.associate { it.id to it.priceCents }
        val calculationProducts = products.map { product ->
            product.copy(priceCents = product.priceCentsForCalculation(safetyMarginBps))
        }

        if (calculationProducts.any { it.priceCents <= 0L }) {
            return AllocationCalculationResult.Error(
                AllocationError.InvalidPrice,
                "Tous les produits doivent avoir un prix EUR disponible.",
            )
        }
        if (monthlyDcaCents < 0L || quantityOverrides.values.any { it < BigDecimal.ZERO }) {
            return AllocationCalculationResult.Error(
                AllocationError.InvalidOverride,
                "Les montants et quantités doivent être positifs.",
            )
        }

        val productsById = calculationProducts.associateBy { it.id }
        if (quantityOverrides.keys.any { it !in productsById }) {
            return AllocationCalculationResult.Error(
                AllocationError.InvalidOverride,
                "Un ajustement manuel cible un produit inconnu.",
            )
        }

        val previousQuantities = validatedPurchases
            .groupBy { it.productId }
            .mapValues { (_, purchases) -> purchases.sumOfBigDecimal { it.quantity } }
        val proposedQuantities = calculationProducts.associate { product ->
            product.id to (quantityOverrides[product.id] ?: BigDecimal.ZERO)
        }.toMutableMap()
        var cashRemaining = monthlyDcaCents - calculationProducts.sumOfLong { product ->
            proposedQuantities.getValue(product.id).amountCents(product.priceCents)
        }

        if (cashRemaining < 0L) {
            return AllocationCalculationResult.Error(
                AllocationError.OverrideExceedsBudget,
                "Les ajustements manuels dépassent le DCA disponible.",
            )
        }

        val lockedProductIds = quantityOverrides.keys
        val targetTotalValue = totalPortfolioValue(
            calculationProducts,
            previousQuantities,
            proposedQuantities,
        ).toDouble() + cashRemaining
        var iterations = 0
        while (iterations++ < MAX_ITERATIONS) {
            val currentObjective = targetValueObjective(
                calculationProducts,
                previousQuantities,
                proposedQuantities,
                targetTotalValue,
            )
            val candidates = calculationProducts
                .asSequence()
                .filter { it.id !in lockedProductIds }
                .filter { it.priceCents <= cashRemaining }
                .map { product ->
                    proposedQuantities[product.id] = proposedQuantities.getValue(product.id) + BigDecimal.ONE
                    val candidateObjective = targetValueObjective(
                        calculationProducts,
                        previousQuantities,
                        proposedQuantities,
                        targetTotalValue,
                    )
                    proposedQuantities[product.id] = proposedQuantities.getValue(product.id) - BigDecimal.ONE
                    AllocationCandidate(
                        product = product,
                        objective = candidateObjective,
                        deficitCents = targetDeficitCents(
                            product,
                            previousQuantities,
                            proposedQuantities,
                            targetTotalValue,
                        ),
                    )
                }
                .sortedWith(
                    compareBy<AllocationCandidate> { it.objective }
                        .thenByDescending { it.deficitCents }
                        .thenBy { it.product.priceCents }
                        .thenBy { it.product.id },
                )
                .toList()

            val bestCandidate = candidates.firstOrNull() ?: break.also {
                debug("stop no affordable candidate cash=$cashRemaining quantities=${proposedQuantities.debugQuantities()}")
            }
            debug(
                "candidate product=${bestCandidate.product.name} price=${bestCandidate.product.priceCents} " +
                    "cash=$cashRemaining targetTotal=$targetTotalValue currentObjective=$currentObjective " +
                    "candidateObjective=${bestCandidate.objective} deficitCents=${bestCandidate.deficitCents} " +
                    "improves=${bestCandidate.objective < currentObjective} " +
                    "quantities=${proposedQuantities.debugQuantities()}",
            )
            if (bestCandidate.objective >= currentObjective) {
                debug("stop no target improvement cash=$cashRemaining quantities=${proposedQuantities.debugQuantities()}")
                break
            }

            proposedQuantities[bestCandidate.product.id] =
                proposedQuantities.getValue(bestCandidate.product.id) + BigDecimal.ONE
            cashRemaining -= bestCandidate.product.priceCents
            debug("buy product=${bestCandidate.product.name} cash=$cashRemaining quantities=${proposedQuantities.debugQuantities()}")
        }

        // Allocation percentages are reported at market prices, not at limit prices.
        val marketProducts = calculationProducts.map { it.copy(priceCents = marketPriceById.getValue(it.id)) }
        val noPurchase = calculationProducts.associate { it.id to BigDecimal.ZERO }
        val totalValueAfter = totalPortfolioValue(marketProducts, previousQuantities, proposedQuantities)
        val totalValueBefore = totalPortfolioValue(marketProducts, previousQuantities, noPurchase)
        val lines = calculationProducts.map { product ->
            val marketProduct = product.copy(priceCents = marketPriceById.getValue(product.id))
            val proposedQuantity = proposedQuantities.getValue(product.id)
            val estimatedBps = allocationBps(
                marketProduct,
                totalValueAfter,
                previousQuantities,
                proposedQuantities,
            )
            AllocationLine(
                productId = product.id,
                proposedQuantity = proposedQuantity,
                priceCents = product.priceCents,
                proposedAmountCents = proposedQuantity.amountCents(product.priceCents),
                estimatedAllocationBps = estimatedBps,
                targetAllocationBps = product.targetAllocationBps,
                driftBps = estimatedBps - product.targetAllocationBps,
                marketPriceCents = marketProduct.priceCents,
                estimatedCostCents = proposedQuantity.amountCents(marketProduct.priceCents),
                currentAllocationBps = allocationBps(
                    marketProduct,
                    totalValueBefore,
                    previousQuantities,
                    noPurchase,
                ),
            )
        }

        debug(
            "result invested=${monthlyDcaCents - cashRemaining} cash=$cashRemaining " +
                "lines=${lines.joinToString { line -> "${line.productId}:${line.proposedQuantity}:${line.proposedAmountCents}:${line.estimatedAllocationBps}:${line.driftBps}" }}",
        )
        return AllocationCalculationResult.Success(
            lines = lines,
            cashRemainingCents = cashRemaining,
            totalInvestedCents = monthlyDcaCents - cashRemaining,
            totalEstimatedCostCents = lines.sumOfLong { it.estimatedCostCents },
        )
    }


    private fun targetValueObjective(
        products: List<AllocationProduct>,
        previousQuantities: Map<Long, BigDecimal>,
        proposedQuantities: Map<Long, BigDecimal>,
        targetTotalValue: Double,
    ): Double {
        if (targetTotalValue <= 0.0) return 0.0
        return products.sumOf { product ->
            val targetValue = targetValueCents(product, targetTotalValue)
            val drift = productValue(product, previousQuantities, proposedQuantities).toDouble() - targetValue
            drift * drift
        }
    }

    private fun targetDeficitCents(
        product: AllocationProduct,
        previousQuantities: Map<Long, BigDecimal>,
        proposedQuantities: Map<Long, BigDecimal>,
        targetTotalValue: Double,
    ): Double {
        return targetValueCents(product, targetTotalValue) -
            productValue(product, previousQuantities, proposedQuantities).toDouble()
    }

    private fun targetValueCents(product: AllocationProduct, targetTotalValue: Double): Double {
        return targetTotalValue * product.targetAllocationBps.toDouble() / FULL_ALLOCATION_BPS
    }

    private fun allocationBps(
        product: AllocationProduct,
        totalValue: BigDecimal,
        previousQuantities: Map<Long, BigDecimal>,
        proposedQuantities: Map<Long, BigDecimal>,
    ): Int {
        if (totalValue <= BigDecimal.ZERO) return 0
        return (productValue(product, previousQuantities, proposedQuantities) *
            FULL_ALLOCATION_BPS.toBigDecimal()).divide(totalValue, 8, java.math.RoundingMode.HALF_UP).toDouble().roundToInt()
    }

    private fun totalPortfolioValue(
        products: List<AllocationProduct>,
        previousQuantities: Map<Long, BigDecimal>,
        proposedQuantities: Map<Long, BigDecimal>,
    ): BigDecimal = products.sumOfBigDecimal { product ->
        productValue(product, previousQuantities, proposedQuantities)
    }

    private fun productValue(
        product: AllocationProduct,
        previousQuantities: Map<Long, BigDecimal>,
        proposedQuantities: Map<Long, BigDecimal>,
    ): BigDecimal {
        val quantity = product.currentQuantity +
            (previousQuantities[product.id] ?: BigDecimal.ZERO) +
            (proposedQuantities[product.id] ?: BigDecimal.ZERO)
        return quantity * product.priceCents.toBigDecimal()
    }


    private fun AllocationProduct.debugSummary(): String {
        return "$id:$name target=$targetAllocationBps current=$currentQuantity price=$priceCents account=$accountType"
    }

    private fun AllocationProduct.priceCentsForCalculation(safetyMarginBps: Int): Long {
        val bufferedPriceCents = priceCents.toBigDecimal()
            .multiply((FULL_ALLOCATION_BPS + safetyMarginBps).toBigDecimal())
            .divide(FULL_ALLOCATION_BPS.toBigDecimal(), 0, RoundingMode.CEILING)
            .longValueExact()
        // V1 also rounded each PEA unit price up to the whole euro, which reserved up to +16 %
        // on cheap ETFs. The safety margin alone now covers price moves before execution.
        return bufferedPriceCents
    }

    private fun Map<Long, BigDecimal>.debugQuantities(): String {
        return entries.joinToString(prefix = "[", postfix = "]") { "${it.key}=${it.value}" }
    }

    private fun debug(message: String) {
        if (BuildConfig.DEBUG) {
            println("$TAG: $message")
        }
    }

    private data class AllocationCandidate(
        val product: AllocationProduct,
        val objective: Double,
        val deficitCents: Double,
    )

    private companion object {
        const val FULL_ALLOCATION_BPS = 10_000
        const val MAX_ITERATIONS = 200_000
    }
}

private const val TAG = "AllocationCalculator"

private fun <T> Iterable<T>.sumOfBigDecimal(selector: (T) -> BigDecimal): BigDecimal {
    return fold(BigDecimal.ZERO) { total, item -> total + selector(item) }
}

private fun <T> Iterable<T>.sumOfLong(selector: (T) -> Long): Long {
    return fold(0L) { total, item -> total + selector(item) }
}

private fun BigDecimal.amountCents(priceCents: Long): Long {
    return multiply(priceCents.toBigDecimal()).setScale(0, java.math.RoundingMode.HALF_UP).toLong()
}
