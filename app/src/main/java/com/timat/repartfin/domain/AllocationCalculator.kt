package com.timat.repartfin.domain

import kotlin.math.roundToInt

class AllocationCalculator {
    fun calculate(
        products: List<AllocationProduct>,
        validatedPurchases: List<ValidatedPurchase>,
        monthlyDcaCents: Long,
        quantityOverrides: Map<Long, Long> = emptyMap(),
    ): AllocationCalculationResult {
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
        while (true) {
            val currentObjective = objective(products, previousQuantities, proposedQuantities)
            val totalBeforeCandidate = totalPortfolioValue(products, previousQuantities, proposedQuantities)
            val candidates = products
                .asSequence()
                .filter { it.id !in lockedProductIds }
                .filter { it.priceCents <= cashRemaining }
                .map { product ->
                    proposedQuantities[product.id] = proposedQuantities.getValue(product.id) + 1L
                    val candidateObjective = objective(products, previousQuantities, proposedQuantities)
                    proposedQuantities[product.id] = proposedQuantities.getValue(product.id) - 1L
                    AllocationCandidate(
                        product = product,
                        objective = candidateObjective,
                        deficitBps = targetDeficitBps(
                            product,
                            products,
                            previousQuantities,
                            proposedQuantities,
                        ),
                    )
                }
                .sortedWith(
                    compareBy<AllocationCandidate> { it.objective }
                        .thenByDescending { it.deficitBps }
                        .thenBy { it.product.priceCents }
                        .thenBy { it.product.id },
                )
                .toList()

            val bestCandidate = candidates.firstOrNull() ?: break
            val improvesAllocation = totalBeforeCandidate == 0L ||
                bestCandidate.objective <= currentObjective + OBJECTIVE_EPSILON
            if (!improvesAllocation) break

            proposedQuantities[bestCandidate.product.id] =
                proposedQuantities.getValue(bestCandidate.product.id) + 1L
            cashRemaining -= bestCandidate.product.priceCents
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

        return AllocationCalculationResult.Success(
            lines = lines,
            cashRemainingCents = cashRemaining,
            totalInvestedCents = monthlyDcaCents - cashRemaining,
        )
    }

    private fun objective(
        products: List<AllocationProduct>,
        previousQuantities: Map<Long, Long>,
        proposedQuantities: Map<Long, Long>,
    ): Double {
        val totalValue = totalPortfolioValue(products, previousQuantities, proposedQuantities)
        if (totalValue == 0L) {
            return products.sumOf {
                val target = it.targetAllocationBps.toDouble()
                target * target
            }
        }
        return products.sumOf { product ->
            val actual = productValue(product, previousQuantities, proposedQuantities) *
                FULL_ALLOCATION_BPS.toDouble() / totalValue
            val drift = actual - product.targetAllocationBps
            drift * drift
        }
    }

    private fun targetDeficitBps(
        product: AllocationProduct,
        products: List<AllocationProduct>,
        previousQuantities: Map<Long, Long>,
        proposedQuantities: Map<Long, Long>,
    ): Int {
        val totalValue = totalPortfolioValue(products, previousQuantities, proposedQuantities)
        return product.targetAllocationBps -
            allocationBps(product, totalValue, previousQuantities, proposedQuantities)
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

    private data class AllocationCandidate(
        val product: AllocationProduct,
        val objective: Double,
        val deficitBps: Int,
    )

    private companion object {
        const val FULL_ALLOCATION_BPS = 10_000
        const val OBJECTIVE_EPSILON = 0.000001
    }
}
