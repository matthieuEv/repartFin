package com.timat.repartfin.domain

import com.timat.repartfin.BuildConfig
import kotlin.math.roundToInt

class AllocationCalculator {
    fun calculate(
        products: List<AllocationProduct>,
        validatedPurchases: List<ValidatedPurchase>,
        monthlyDcaCents: Long,
        quantityOverrides: Map<Long, Long> = emptyMap(),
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
        if (products.any { it.priceCents <= 0L }) {
            return AllocationCalculationResult.Error(
                AllocationError.InvalidPrice,
                "Tous les produits doivent avoir un prix EUR disponible.",
            )
        }
        if (monthlyDcaCents < 0L || quantityOverrides.values.any { it < 0L }) {
            return AllocationCalculationResult.Error(
                AllocationError.InvalidOverride,
                "Les montants et quantités doivent être positifs.",
            )
        }

        val productsById = products.associateBy { it.id }
        if (quantityOverrides.keys.any { it !in productsById }) {
            return AllocationCalculationResult.Error(
                AllocationError.InvalidOverride,
                "Un ajustement manuel cible un produit inconnu.",
            )
        }

        val previousQuantities = validatedPurchases
            .groupBy { it.productId }
            .mapValues { (_, purchases) -> purchases.sumOf { it.quantity } }
        val proposedQuantities = products.associate { product ->
            product.id to (quantityOverrides[product.id] ?: 0L)
        }.toMutableMap()
        var cashRemaining = monthlyDcaCents - products.sumOf { product ->
            proposedQuantities.getValue(product.id) * product.priceCents
        }

        if (cashRemaining < 0L) {
            return AllocationCalculationResult.Error(
                AllocationError.OverrideExceedsBudget,
                "Les ajustements manuels dépassent le DCA disponible.",
            )
        }

        val lockedProductIds = quantityOverrides.keys
        val targetTotalValue = totalPortfolioValue(products, previousQuantities, proposedQuantities) + cashRemaining
        while (true) {
            val currentObjective = targetValueObjective(
                products,
                previousQuantities,
                proposedQuantities,
                targetTotalValue,
            )
            val candidates = products
                .asSequence()
                .filter { it.id !in lockedProductIds }
                .filter { it.priceCents <= cashRemaining }
                .map { product ->
                    proposedQuantities[product.id] = proposedQuantities.getValue(product.id) + 1L
                    val candidateObjective = targetValueObjective(
                        products,
                        previousQuantities,
                        proposedQuantities,
                        targetTotalValue,
                    )
                    proposedQuantities[product.id] = proposedQuantities.getValue(product.id) - 1L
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
                proposedQuantities.getValue(bestCandidate.product.id) + 1L
            cashRemaining -= bestCandidate.product.priceCents
            debug("buy product=${bestCandidate.product.name} cash=$cashRemaining quantities=${proposedQuantities.debugQuantities()}")
        }

        val totalValue = totalPortfolioValue(products, previousQuantities, proposedQuantities)
        val lines = products.map { product ->
            val proposedQuantity = proposedQuantities.getValue(product.id)
            val estimatedBps = allocationBps(
                product,
                totalValue,
                previousQuantities,
                proposedQuantities,
            )
            AllocationLine(
                productId = product.id,
                proposedQuantity = proposedQuantity,
                proposedAmountCents = proposedQuantity * product.priceCents,
                estimatedAllocationBps = estimatedBps,
                targetAllocationBps = product.targetAllocationBps,
                driftBps = estimatedBps - product.targetAllocationBps,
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
        )
    }


    private fun targetValueObjective(
        products: List<AllocationProduct>,
        previousQuantities: Map<Long, Long>,
        proposedQuantities: Map<Long, Long>,
        targetTotalValue: Long,
    ): Double {
        if (targetTotalValue <= 0L) return 0.0
        return products.sumOf { product ->
            val targetValue = targetValueCents(product, targetTotalValue)
            val drift = productValue(product, previousQuantities, proposedQuantities) - targetValue
            drift * drift
        }
    }

    private fun targetDeficitCents(
        product: AllocationProduct,
        previousQuantities: Map<Long, Long>,
        proposedQuantities: Map<Long, Long>,
        targetTotalValue: Long,
    ): Double {
        return targetValueCents(product, targetTotalValue) -
            productValue(product, previousQuantities, proposedQuantities)
    }

    private fun targetValueCents(product: AllocationProduct, targetTotalValue: Long): Double {
        return targetTotalValue * product.targetAllocationBps.toDouble() / FULL_ALLOCATION_BPS
    }

    private fun allocationBps(
        product: AllocationProduct,
        totalValue: Long,
        previousQuantities: Map<Long, Long>,
        proposedQuantities: Map<Long, Long>,
    ): Int {
        if (totalValue <= 0L) return 0
        return (productValue(product, previousQuantities, proposedQuantities) *
            FULL_ALLOCATION_BPS.toDouble() / totalValue).roundToInt()
    }

    private fun totalPortfolioValue(
        products: List<AllocationProduct>,
        previousQuantities: Map<Long, Long>,
        proposedQuantities: Map<Long, Long>,
    ): Long = products.sumOf { product ->
        productValue(product, previousQuantities, proposedQuantities)
    }

    private fun productValue(
        product: AllocationProduct,
        previousQuantities: Map<Long, Long>,
        proposedQuantities: Map<Long, Long>,
    ): Long {
        val quantity = product.initialQuantity +
            (previousQuantities[product.id] ?: 0L) +
            (proposedQuantities[product.id] ?: 0L)
        return quantity * product.priceCents
    }


    private fun AllocationProduct.debugSummary(): String {
        return "$id:$name target=$targetAllocationBps initial=$initialQuantity price=$priceCents"
    }

    private fun Map<Long, Long>.debugQuantities(): String {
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
    }
}

private const val TAG = "AllocationCalculator"
