package com.timat.repartfin.ui.month

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.timat.repartfin.domain.MoneyFormatter
import com.timat.repartfin.ui.common.AccountBadge
import com.timat.repartfin.ui.common.displayName
import com.timat.repartfin.ui.theme.LocalStatusColors
import com.timat.repartfin.ui.theme.tabular
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MonthScreen(
    viewModel: MonthViewModel,
    onOpenSettings: () -> Unit,
    onOpenPortfolio: () -> Unit,
) {
    val state by viewModel.uiState.collectAsState()
    MonthScreenContent(
        state = state,
        actions = MonthActions(
            onPreviousMonth = viewModel::previousMonth,
            onNextMonth = viewModel::nextMonth,
            onDcaChange = viewModel::setDcaText,
            onMarginChange = viewModel::setSafetyMarginPercent,
            onRefresh = viewModel::refreshPrices,
            onOpenSettings = onOpenSettings,
            onOpenPortfolio = onOpenPortfolio,
            onOverride = viewModel::setQuantityOverride,
            onAmountOverride = viewModel::setAmountOverride,
            onValidate = viewModel::openValidation,
            onCorrect = viewModel::openCorrection,
            onReopen = viewModel::reopenMonth,
            onValidationLineChange = viewModel::updateValidationLine,
            onValidationDismiss = viewModel::dismissValidation,
            onValidationConfirm = viewModel::confirmValidation,
            onSnackbarShown = viewModel::snackbarShown,
        ),
    )
}

data class MonthActions(
    val onPreviousMonth: () -> Unit,
    val onNextMonth: () -> Unit,
    val onDcaChange: (String) -> Unit,
    val onMarginChange: (String) -> Unit,
    val onRefresh: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onOpenPortfolio: () -> Unit,
    val onOverride: (Long, java.math.BigDecimal?) -> Unit,
    val onAmountOverride: (Long, Long?) -> Unit = { _, _ -> },
    val onValidate: () -> Unit,
    val onCorrect: () -> Unit,
    val onReopen: () -> Unit,
    val onValidationLineChange: (Long, String?, String?) -> Unit,
    val onValidationDismiss: () -> Unit,
    val onValidationConfirm: () -> Unit,
    val onSnackbarShown: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthScreenContent(state: MonthUiState, actions: MonthActions) {
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedProductId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showMarginDialog by rememberSaveable { mutableStateOf(false) }
    var showReopenDialog by rememberSaveable { mutableStateOf(false) }
    var showIdleRows by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let {
            snackbarHostState.showSnackbar(it)
            actions.onSnackbarShown()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = actions.onPreviousMonth) {
                            Icon(Icons.Outlined.ChevronLeft, contentDescription = "Mois précédent")
                        }
                        Text(
                            state.month.displayName(),
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        IconButton(onClick = actions.onNextMonth) {
                            Icon(Icons.Outlined.ChevronRight, contentDescription = "Mois suivant")
                        }
                    }
                },
                actions = {
                    IconButton(onClick = actions.onRefresh, enabled = !state.isRefreshingPrices) {
                        if (state.isRefreshingPrices) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Actualiser les cours")
                        }
                    }
                    IconButton(onClick = actions.onOpenSettings) {
                        Icon(Icons.Outlined.Settings, contentDescription = "Réglages")
                    }
                },
            )
        },
        bottomBar = {
            if (state.status == MonthStatus.Draft && state.rows.isNotEmpty()) {
                SummaryBar(state = state, onValidate = actions.onValidate)
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when (state.status) {
                MonthStatus.Draft -> {
                    item(key = "budget") {
                        BudgetCard(state, actions.onDcaChange, onEditMargin = { showMarginDialog = true })
                    }
                    items(state.warnings, key = { "w$it" }) { NoticeCard(it, NoticeKind.Warning) }
                    state.blockingError?.let { error -> item(key = "error") { NoticeCard(error, NoticeKind.Error) } }
                    when {
                        !state.hasProducts && !state.isLoading -> item(key = "empty") {
                            EmptyState(
                                text = "Aucune ligne dans votre portefeuille.",
                                actionLabel = "Ajouter des lignes",
                                onAction = actions.onOpenPortfolio,
                            )
                        }
                        !state.hasDca && state.blockingError == null -> item(key = "hint") {
                            EmptyState(text = "Saisissez le montant à investir ce mois-ci pour obtenir votre liste d'achats.")
                        }
                        else -> {
                            val buying = state.rows.filter { it.hasPurchase }
                            val idle = state.rows.filterNot { it.hasPurchase }
                            if (buying.isNotEmpty()) {
                                item(key = "buyTitle") { SectionTitle("À acheter · ${buying.size} ordre(s)") }
                            }
                            items(buying, key = { it.productId }) { row ->
                                PurchaseRow(row, onClick = { selectedProductId = row.productId })
                            }
                            if (idle.isNotEmpty()) {
                                item(key = "idleToggle") {
                                    TextButton(onClick = { showIdleRows = !showIdleRows }) {
                                        Icon(if (showIdleRows) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
                                        Spacer(Modifier.width(6.dp))
                                        Text("${idle.size} ligne(s) sans achat ce mois")
                                    }
                                }
                                if (showIdleRows) {
                                    items(idle, key = { it.productId }) { row ->
                                        PurchaseRow(row, onClick = { selectedProductId = row.productId })
                                    }
                                }
                            }
                        }
                    }
                }

                MonthStatus.Validated -> item(key = "validated") {
                    ValidatedRecap(
                        state = state,
                        onCorrect = actions.onCorrect,
                        onReopen = { showReopenDialog = true },
                    )
                }

                MonthStatus.Locked -> item(key = "locked") {
                    NoticeCard(
                        "Ce mois n'a pas été validé et il est antérieur au dernier mois validé. " +
                            "Il n'est plus modifiable pour garder le report de cash cohérent.",
                        NoticeKind.Info,
                    )
                }
            }
        }
    }

    state.rows.firstOrNull { it.productId == selectedProductId }?.let { row ->
        ProductDetailSheet(
            row = row,
            onDismiss = { selectedProductId = null },
            onOverride = { quantity -> actions.onOverride(row.productId, quantity) },
            onAmountOverride = { amount -> actions.onAmountOverride(row.productId, amount) },
        )
    }

    state.validation?.let { draft ->
        ValidationSheet(
            draft = draft,
            isSaving = state.isSaving,
            onLineChange = actions.onValidationLineChange,
            onDismiss = actions.onValidationDismiss,
            onConfirm = actions.onValidationConfirm,
        )
    }

    if (showMarginDialog) {
        MarginDialog(
            initialBps = state.safetyMarginBps,
            onDismiss = { showMarginDialog = false },
            onConfirm = {
                actions.onMarginChange(it)
                showMarginDialog = false
            },
        )
    }

    if (showReopenDialog) {
        AlertDialog(
            onDismissRequest = { showReopenDialog = false },
            title = { Text("Rouvrir ${state.month.displayName()} ?") },
            text = {
                Text(
                    "Les achats enregistrés pour ce mois seront retirés de vos positions, et le mois redeviendra un brouillon. " +
                        "Utilisez « Corriger » si vous voulez seulement ajuster des quantités ou des montants.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showReopenDialog = false
                    actions.onReopen()
                }) { Text("Rouvrir") }
            },
            dismissButton = { TextButton(onClick = { showReopenDialog = false }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun BudgetCard(
    state: MonthUiState,
    onDcaChange: (String) -> Unit,
    onEditMargin: () -> Unit,
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = state.dcaText,
                onValueChange = onDcaChange,
                label = { Text("Montant à investir ce mois") },
                suffix = { Text("€") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                textStyle = MaterialTheme.typography.titleLarge.tabular(),
                modifier = Modifier.fillMaxWidth(),
            )
            if (state.previousCashCents != 0L) {
                AmountLine("Report du mois précédent", "+ ${MoneyFormatter.formatCents(state.previousCashCents)}")
            }
            AmountLine("Budget disponible", MoneyFormatter.formatCents(state.budgetCents), emphasize = true)
            Text(
                text = "Limite PEA = cours + ${MoneyFormatter.formatBpsInput(state.safetyMarginBps)} % de marge · Modifier",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable(onClick = onEditMargin).padding(vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun AmountLine(label: String, value: String, emphasize: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = (if (emphasize) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium).tabular(),
            fontWeight = if (emphasize) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp, start = 4.dp),
    )
}

@Composable
private fun PurchaseRow(row: MonthRow, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AccountBadge(row.accountType)
                    Text(
                        row.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = if (row.hasPurchase && row.isAmountOrder) {
                        "Investir ${MoneyFormatter.formatCents(row.reservedCents)} · ≈ ${MoneyFormatter.formatQuantity(row.quantity.setScale(2, java.math.RoundingMode.DOWN))} part" +
                            if (row.isOverridden) " · forcé" else ""
                    } else if (row.hasPurchase) {
                        "${MoneyFormatter.formatQuantity(row.quantity)} part(s) · limite ${row.limitPriceCents?.let(MoneyFormatter::formatCents) ?: "—"}" +
                            if (row.isOverridden) " · forcé" else ""
                    } else {
                        "Aucun achat · ${MoneyFormatter.formatBps(row.currentAllocationBps)} / cible ${MoneyFormatter.formatBps(row.targetAllocationBps)}"
                    },
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (row.isPriceStale) {
                Icon(
                    Icons.Outlined.WarningAmber,
                    contentDescription = "Cours ancien",
                    tint = LocalStatusColors.current.warning,
                    modifier = Modifier.padding(end = 8.dp).size(18.dp),
                )
            }
            if (row.hasPurchase) {
                Text(
                    MoneyFormatter.formatCents(row.estimatedCostCents),
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun SummaryBar(state: MonthUiState, onValidate: () -> Unit) {
    Surface(tonalElevation = 3.dp, shadowElevation = 6.dp, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Coût estimé ${MoneyFormatter.formatCents(state.totalEstimatedCents)}",
                    style = MaterialTheme.typography.titleSmall.tabular(),
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "Réservé ${MoneyFormatter.formatCents(state.totalReservedCents)} · reste ${MoneyFormatter.formatCents(state.cashAfterReserveCents)}",
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(onClick = onValidate, enabled = state.canValidate) { Text("Valider") }
        }
    }
}

@Composable
private fun ValidatedRecap(state: MonthUiState, onCorrect: () -> Unit, onReopen: () -> Unit) {
    val positive = LocalStatusColors.current.positive
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = positive)
            Text(
                state.validatedAtMillis?.let { "Validé le ${formatDate(it)}" } ?: "Mois validé",
                style = MaterialTheme.typography.titleMedium,
                color = positive,
            )
        }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AmountLine("Montant du mois", MoneyFormatter.formatCents(state.validatedDcaCents))
                if (state.previousCashCents != 0L) {
                    AmountLine("Report du mois précédent", "+ ${MoneyFormatter.formatCents(state.previousCashCents)}")
                }
                AmountLine("Investi", MoneyFormatter.formatCents(state.validatedInvestedCents))
                AmountLine("Reporté au mois suivant", MoneyFormatter.formatCents(state.validatedCashRemainingCents), emphasize = true)
            }
        }
        if (state.validatedLines.isEmpty()) {
            Text("Aucun achat enregistré ce mois-ci.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        state.validatedLines.forEach { line ->
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLowest, tonalElevation = 1.dp) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (line.accountType.isNotEmpty()) AccountBadge(line.accountType)
                            Text(line.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(
                            "${MoneyFormatter.formatQuantity(line.quantity)} part(s) à ${MoneyFormatter.formatCents(line.unitPriceCents)}",
                            style = MaterialTheme.typography.bodyMedium.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(MoneyFormatter.formatCents(line.amountCents), style = MaterialTheme.typography.titleMedium.tabular())
                }
            }
        }
        if (state.isLastValidated) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onReopen, modifier = Modifier.weight(1f), enabled = !state.isSaving) { Text("Rouvrir") }
                Button(onClick = onCorrect, modifier = Modifier.weight(1f), enabled = !state.isSaving) { Text("Corriger") }
            }
        } else {
            Text(
                "Seul le dernier mois validé peut être corrigé.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

enum class NoticeKind { Info, Warning, Error }

@Composable
fun NoticeCard(text: String, kind: NoticeKind) {
    val (container, content, icon) = when (kind) {
        NoticeKind.Info -> Triple(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer, Icons.Outlined.Lock)
        NoticeKind.Warning -> Triple(LocalStatusColors.current.warning.copy(alpha = 0.14f), MaterialTheme.colorScheme.onSurface, Icons.Outlined.WarningAmber)
        NoticeKind.Error -> Triple(MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, Icons.Outlined.Info)
    }
    Surface(color = container, contentColor = content, shape = MaterialTheme.shapes.medium) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, contentDescription = null, tint = if (kind == NoticeKind.Warning) LocalStatusColors.current.warning else Color.Unspecified)
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun EmptyState(text: String, actionLabel: String? = null, onAction: () -> Unit = {}) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 32.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        if (actionLabel != null) Button(onClick = onAction) { Text(actionLabel) }
    }
}

@Composable
private fun MarginDialog(initialBps: Int, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(MoneyFormatter.formatBpsInput(initialBps)) }
    val valid = parsePercentToBps(text)?.let { it <= 2_000 } == true
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Marge de sécurité") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Le prix limite de chaque ordre est le cours augmenté de cette marge, pour que l'ordre passe " +
                        "même si le cours monte avant l'exécution.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    suffix = { Text("%") },
                    singleLine = true,
                    isError = !valid,
                    supportingText = { if (!valid) Text("Entre 0 et 20 %.") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(text) }, enabled = valid) { Text("Enregistrer") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

internal fun formatDate(millis: Long): String =
    SimpleDateFormat("d MMM yyyy", Locale.FRANCE).format(Date(millis))

internal fun formatDateTime(millis: Long): String =
    SimpleDateFormat("d MMM 'à' HH:mm", Locale.FRANCE).format(Date(millis))
