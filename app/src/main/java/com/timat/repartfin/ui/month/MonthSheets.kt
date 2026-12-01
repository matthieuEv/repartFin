package com.timat.repartfin.ui.month

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import android.widget.Toast
import com.timat.repartfin.domain.MoneyFormatter
import com.timat.repartfin.ui.common.AccountBadge
import com.timat.repartfin.ui.common.AllocationBar
import com.timat.repartfin.ui.common.copyToClipboard
import com.timat.repartfin.ui.theme.tabular
import java.math.BigDecimal

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProductDetailSheet(
    row: MonthRow,
    onDismiss: () -> Unit,
    onOverride: (BigDecimal?) -> Unit,
    onAmountOverride: (Long?) -> Unit = {},
) {
    val context = LocalContext.current
    fun copy(label: String, value: String) {
        copyToClipboard(context, label, value)
        Toast.makeText(context, "$label copié : $value", Toast.LENGTH_SHORT).show()
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                AccountBadge(row.accountType)
                Text(row.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            }
            Text(
                "${row.isin} · cours ${row.marketPriceCents?.let(MoneyFormatter::formatCents) ?: "—"}" +
                    (row.priceFetchedAtMillis?.let { " (${formatDateTime(it)})" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Order to place
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Ordre à passer", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (row.isAmountOrder) {
                    AmountOrderEditor(row = row, onAmountOverride = onAmountOverride)
                } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalIconButton(
                        onClick = { onOverride((row.quantity - BigDecimal.ONE).coerceAtLeast(BigDecimal.ZERO)) },
                        enabled = row.quantity > BigDecimal.ZERO,
                    ) { Icon(Icons.Outlined.Remove, contentDescription = "Une part de moins") }
                    Text(
                        "${MoneyFormatter.formatQuantity(row.quantity)} part(s)",
                        style = MaterialTheme.typography.headlineSmall.tabular(),
                        fontWeight = FontWeight.SemiBold,
                    )
                    FilledTonalIconButton(onClick = { onOverride(row.quantity + BigDecimal.ONE) }) {
                        Icon(Icons.Outlined.Add, contentDescription = "Une part de plus")
                    }
                }
                if (!row.isAmountOrder) Text(
                    "Limite ${row.limitPriceCents?.let(MoneyFormatter::formatCents) ?: "—"} · coût estimé ${MoneyFormatter.formatCents(row.estimatedCostCents)}" +
                        " · réservé ${MoneyFormatter.formatCents(row.reservedCents)}",
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                )
                if (row.isOverridden) {
                    TextButton(
                        onClick = { if (row.isAmountOrder) onAmountOverride(null) else onOverride(null) },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                    ) {
                        Text(if (row.isAmountOrder) "Revenir au montant calculé" else "Revenir à la quantité calculée")
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CopyChip("ISIN") { copy("ISIN", row.isin) }
                if (row.isAmountOrder) {
                    CopyChip("Montant") { copy("Montant", MoneyFormatter.formatForBroker(row.reservedCents)) }
                } else {
                    CopyChip("Quantité") { copy("Quantité", MoneyFormatter.formatQuantity(row.quantity)) }
                }
                row.limitPriceCents?.let { limit ->
                    CopyChip("Prix limite") { copy("Prix limite", MoneyFormatter.formatForBroker(limit)) }
                }
            }

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Répartition", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Avant ${MoneyFormatter.formatBps(row.currentAllocationBps)}", style = MaterialTheme.typography.bodyMedium.tabular())
                    Text("Après ${MoneyFormatter.formatBps(row.afterAllocationBps)}", style = MaterialTheme.typography.bodyMedium.tabular(), fontWeight = FontWeight.SemiBold)
                    Text("Cible ${MoneyFormatter.formatBps(row.targetAllocationBps)}", style = MaterialTheme.typography.bodyMedium.tabular())
                }
                AllocationBar(valueBps = row.afterAllocationBps, targetBps = row.targetAllocationBps)
                Text(
                    "La barre montre la part après achat ; le trait vertical, la cible.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** CTO order: an amount in EUR, adjusted by 10 EUR steps; the share count is only an estimate. */
@Composable
private fun AmountOrderEditor(row: MonthRow, onAmountOverride: (Long?) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FilledTonalIconButton(
            onClick = { onAmountOverride((row.reservedCents - AMOUNT_STEP_CENTS).coerceAtLeast(0L)) },
            enabled = row.reservedCents > 0L,
        ) { Icon(Icons.Outlined.Remove, contentDescription = "10 € de moins") }
        Text(
            MoneyFormatter.formatCents(row.reservedCents),
            style = MaterialTheme.typography.headlineSmall.tabular(),
            fontWeight = FontWeight.SemiBold,
        )
        FilledTonalIconButton(onClick = { onAmountOverride(row.reservedCents + AMOUNT_STEP_CENTS) }) {
            Icon(Icons.Outlined.Add, contentDescription = "10 € de plus")
        }
    }
    Text(
        "Ordre en montant, parts fractionnées : ≈ ${MoneyFormatter.formatQuantity(row.quantity.setScale(4, java.math.RoundingMode.DOWN))} part(s) au cours actuel. " +
            "Pas de marge de sécurité : l'ordre passe même si le cours bouge.",
        style = MaterialTheme.typography.bodyMedium,
    )
}

private const val AMOUNT_STEP_CENTS = 1_000L

@Composable
private fun CopyChip(label: String, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ValidationSheet(
    draft: ValidationDraft,
    isSaving: Boolean,
    onLineChange: (Long, String?, String?) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                if (draft.isCorrection) "Corriger les achats" else "Ce que j'ai acheté",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "Vérifiez les quantités exécutées et le montant réellement payé (frais compris). " +
                    "Mettez 0 pour un ordre non exécuté. Le cash restant sera reporté au mois suivant.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (draft.lines.isEmpty()) {
                    Text("Aucun achat ce mois-ci : tout le budget sera reporté.")
                }
                draft.lines.forEach { line ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(line.name, style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = line.quantityText,
                                onValueChange = { onLineChange(line.productId, it, null) },
                                label = { Text(if (line.isAmountOrder) "Parts reçues" else "Parts") },
                                singleLine = true,
                                isError = line.quantity == null,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(0.4f),
                            )
                            OutlinedTextField(
                                value = line.amountText,
                                onValueChange = { onLineChange(line.productId, null, it) },
                                label = { Text("Montant payé") },
                                suffix = { Text("€") },
                                singleLine = true,
                                isError = line.amountCents == null,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(0.6f),
                            )
                        }
                    }
                }
            }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Total payé", style = MaterialTheme.typography.bodyMedium)
                Text(MoneyFormatter.formatCents(draft.totalCents), style = MaterialTheme.typography.bodyMedium.tabular())
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Reporté au mois suivant", style = MaterialTheme.typography.titleSmall)
                Text(
                    MoneyFormatter.formatCents(draft.cashRemainingCents),
                    style = MaterialTheme.typography.titleSmall.tabular(),
                    fontWeight = FontWeight.SemiBold,
                )
            }
            draft.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Button(
                onClick = onConfirm,
                enabled = draft.error == null && !isSaving,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (draft.isCorrection) "Enregistrer la correction" else "Valider le mois")
            }
        }
    }
}
