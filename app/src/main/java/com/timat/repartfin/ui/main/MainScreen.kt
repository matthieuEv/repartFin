package com.timat.repartfin.ui.main

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Button
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.timat.repartfin.domain.MoneyFormatter
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.util.Locale

private val MonthFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.FRANCE)

@Composable
fun MainScreen(
    viewModel: MainViewModel,
    onOpenSettings: () -> Unit,
    onOpenCsvDocument: ((String) -> Unit, (String) -> Unit) -> Unit,
) {
    val state by viewModel.uiState.collectAsState()
    MainScreenContent(
        state = state,
        onOpenSettings = onOpenSettings,
        onPreviousMonth = viewModel::previousMonth,
        onNextMonth = viewModel::nextMonth,
        onDcaChange = viewModel::setDcaText,
        onSafetyMarginChange = viewModel::setSafetyMarginText,
        onRefreshPrices = viewModel::refreshPrices,
        onValidate = viewModel::validateMonth,
        onPreviewRealCsvImport = viewModel::previewRealCsvImport,
        onRealCsvImportFailed = viewModel::realCsvImportFailed,
        onCancelRealCsvImport = viewModel::cancelRealCsvImport,
        onApplyRealCsvImport = viewModel::applyRealCsvImport,
        onOpenCsvDocument = onOpenCsvDocument,
        onSnackbarShown = viewModel::snackbarShown,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScreenContent(
    state: MainUiState,
    onOpenSettings: () -> Unit,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onDcaChange: (String) -> Unit,
    onSafetyMarginChange: (String) -> Unit,
    onRefreshPrices: () -> Unit,
    onValidate: () -> Unit,
    onPreviewRealCsvImport: (String) -> Unit,
    onRealCsvImportFailed: (String) -> Unit,
    onCancelRealCsvImport: () -> Unit,
    onApplyRealCsvImport: () -> Unit,
    onOpenCsvDocument: ((String) -> Unit, (String) -> Unit) -> Unit,
    onSnackbarShown: () -> Unit,
) {
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var selectedCopyRow by remember { mutableStateOf<MainProductRow?>(null) }

    LaunchedEffect(state.snackbarMessage) {
        val message = state.snackbarMessage
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            onSnackbarShown()
        }
    }

    fun copyToClipboard(label: String, value: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
        selectedCopyRow = null
        coroutineScope.launch {
            snackbarHostState.showSnackbar("$label copié")
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Répartition financière") },
                actions = {
                    IconButton(onClick = onRefreshPrices, enabled = !state.isRefreshingPrices) {
                        if (state.isRefreshingPrices) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Rafraîchir les prix")
                        }
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Outlined.Settings, contentDescription = "Paramètres")
                    }
                },
            )
        },
    ) { padding ->

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        ) {
            item {
                MonthAndBudgetCard(
                    state = state,
                    onPreviousMonth = onPreviousMonth,
                    onNextMonth = onNextMonth,
                    onDcaChange = onDcaChange,
                    onSafetyMarginChange = onSafetyMarginChange,
                )
            }
            if (state.error != null) {
                item {
                    Text(
                        text = state.error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            if (state.rows.isEmpty() && !state.isLoading) {
                item {
                    Text("Ajoutez vos produits depuis les paramètres.")
                }
            }
            items(state.rows, key = { it.productId }) { row ->
                ProductAllocationCard(
                    row = row,
                    onClick = { selectedCopyRow = row },
                )
            }
            item {
                SummaryActions(
                    state = state,
                    onValidate = {
                        onValidate()
                        coroutineScope.launch { listState.animateScrollToItem(0) }
                    },
                    onImportRealCsv = {
                        onOpenCsvDocument(onPreviewRealCsvImport, onRealCsvImportFailed)
                    },
                )
            }
        }
    }

    if (state.realCsvImportPreview != null) {
        RealCsvImportDialog(
            state = state,
            onDismiss = onCancelRealCsvImport,
            onConfirm = onApplyRealCsvImport,
        )
    }

    selectedCopyRow?.let { row ->
        CopyOptionsBottomSheet(
            row = row,
            onDismiss = { selectedCopyRow = null },
            onCopy = ::copyToClipboard,
        )
    }
}

@Composable
private fun MonthAndBudgetCard(
    state: MainUiState,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onDcaChange: (String) -> Unit,
    onSafetyMarginChange: (String) -> Unit,
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(onClick = onPreviousMonth) {
                    Icon(Icons.Outlined.ChevronLeft, contentDescription = "Mois précédent")
                }
                Text(
                    text = state.month.format(MonthFormatter).replaceFirstChar { it.titlecase(Locale.FRANCE) },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                IconButton(onClick = onNextMonth) {
                    Icon(Icons.Outlined.ChevronRight, contentDescription = "Mois suivant")
                }
            }
            OutlinedTextField(
                value = state.dcaText,
                onValueChange = onDcaChange,
                label = { Text("DCA mensuel") },
                suffix = { Text("€") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.safetyMarginText,
                onValueChange = onSafetyMarginChange,
                label = { Text("Marge de sécurité sur les prix") },
                suffix = { Text("%") },
                supportingText = { Text("Réserve une hausse de prix avant l'achat.") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = "Cash restant : ${MoneyFormatter.formatCents(state.previousCashCents)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Budget disponible : ${MoneyFormatter.formatCents(state.availableBudgetCents)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ProductAllocationCard(
    row: MainProductRow,
    onClick: () -> Unit,
) {
    val isPea = row.accountType == "PEA"
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(row.name, style = MaterialTheme.typography.titleMedium)
                    Text("${row.accountType} · ${row.isin}", style = MaterialTheme.typography.bodySmall)
                }
                Text(priceText(row), style = MaterialTheme.typography.bodySmall)
            }

            if (row.calculationPriceCents != null && row.calculationPriceCents != row.priceCents) {
                Text(
                    "Prix retenu avec marge : ${MoneyFormatter.formatPrice(row.calculationPriceCents, row.priceCurrency)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (isPea) "Prix à saisir" else "Montant à investir",
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text(
                        text = if (isPea) {
                            MoneyFormatter.formatWholeEuros(row.proposedAmountCents)
                        } else {
                            MoneyFormatter.formatCents(row.proposedAmountCents)
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (row.proposedAmountCents > 0L) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("${MoneyFormatter.formatQuantity(row.proposedQuantity)} part(s)", style = MaterialTheme.typography.bodyMedium)
                    Text("Objectif ${MoneyFormatter.formatBps(row.targetAllocationBps)}", style = MaterialTheme.typography.bodySmall)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Après achat ${MoneyFormatter.formatBps(row.estimatedAllocationBps)}")
                Text("Écart ${MoneyFormatter.formatBps(row.driftBps)}")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CopyOptionsBottomSheet(
    row: MainProductRow,
    onDismiss: () -> Unit,
    onCopy: (String, String) -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = row.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Copier",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            CopyOptionButton(
                label = "ISIN",
                value = row.isin,
                onCopy = onCopy,
            )
            CopyOptionButton(
                label = "Nom",
                value = row.name,
                onCopy = onCopy,
            )
            CopyOptionButton(
                label = "Prix à saisir",
                value = amountToCopy(row),
                onCopy = onCopy,
            )
        }
    }
}

@Composable
private fun CopyOptionButton(
    label: String,
    value: String,
    onCopy: (String, String) -> Unit,
) {
    TextButton(
        onClick = { onCopy(label, value) },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.ContentCopy, contentDescription = null)
            Column {
                Text(label, fontWeight = FontWeight.SemiBold)
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SummaryActions(
    state: MainUiState,
    onValidate: () -> Unit,
    onImportRealCsv: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Investi : ${MoneyFormatter.formatCents(state.totalInvestedCents)}")
        Text("Cash reporté au mois suivant : ${MoneyFormatter.formatCents(state.cashRemainingCents)}")
        OutlinedButton(
            onClick = onImportRealCsv,
            enabled = state.rows.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Outlined.UploadFile, contentDescription = null)
            Text("Importer CSV réel")
        }
        Button(
            onClick = onValidate,
            enabled = state.rows.isNotEmpty() &&
                state.calculationError == null &&
                state.error == null &&
                !state.isRefreshingPrices,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Valider le mois")
        }
    }
}

@Composable
private fun RealCsvImportDialog(
    state: MainUiState,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val preview = state.realCsvImportPreview ?: return
    val canConfirm = preview.holdings.isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Importer le CSV réel") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Positions reconnues : ${preview.holdings.size}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                preview.holdings.forEach { holding ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(holding.name, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${MoneyFormatter.formatQuantity(holding.quantity)} action(s) · ${holding.accountType}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Text(
                    "Mois affiché : ${state.month.format(MonthFormatter)}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "Achats du mois : ${preview.importedCount} · lignes ignorées : ${preview.ignoredCount}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (preview.importedCount == 0 && preview.importableMonths.isNotEmpty()) {
                    Text(
                        "Achats compatibles trouvés pour : ${preview.importableMonths.displayMonths()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                preview.purchases.forEach { purchase ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(purchase.name, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${MoneyFormatter.formatQuantity(purchase.quantity)} part(s) · " +
                                MoneyFormatter.formatCents(purchase.investedAmountCents),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                if (preview.ignoredRows.isNotEmpty()) {
                    HorizontalDivider()
                    Text("Ignorées", style = MaterialTheme.typography.labelMedium)
                    preview.ignoredRows.take(5).forEach { ignored ->
                        Text(
                            "Ligne ${ignored.lineNumber} : ${ignored.reason}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (preview.ignoredRows.size > 5) {
                        Text(
                            "+ ${preview.ignoredRows.size - 5} autre(s)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onConfirm, enabled = canConfirm) {
                Text("Synchroniser")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annuler")
            }
        },
    )
}

private fun priceText(row: MainProductRow): String {
    return row.priceCents?.let { MoneyFormatter.formatPrice(it, row.priceCurrency) } ?: "Prix indisponible"
}

private fun List<String>.displayMonths(): String {
    val visibleMonths = take(4).joinToString()
    val remainingCount = size - 4
    return if (remainingCount > 0) {
        "$visibleMonths, + $remainingCount autre(s)"
    } else {
        visibleMonths
    }
}

private fun amountToCopy(row: MainProductRow): String {
    return if (row.accountType == "PEA") {
        MoneyFormatter.formatWholeEuros(row.proposedAmountCents)
    } else {
        MoneyFormatter.formatCents(row.proposedAmountCents)
    }
}
