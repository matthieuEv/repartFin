package com.timat.repartfin.ui.portfolio

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.timat.repartfin.data.local.FinancialProductEntity
import com.timat.repartfin.domain.AccountType
import com.timat.repartfin.domain.MoneyFormatter
import com.timat.repartfin.ui.common.AccountBadge
import com.timat.repartfin.ui.common.AllocationBar
import com.timat.repartfin.ui.month.EmptyState
import com.timat.repartfin.ui.month.NoticeCard
import com.timat.repartfin.ui.month.NoticeKind
import com.timat.repartfin.ui.theme.LocalStatusColors
import com.timat.repartfin.ui.theme.tabular

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PortfolioScreen(
    viewModel: PortfolioViewModel,
    onOpenSettings: () -> Unit,
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var menuOpen by remember { mutableStateOf(false) }
    var showArchived by rememberSaveable { mutableStateOf(false) }
    var archiveCandidate by remember { mutableStateOf<FinancialProductEntity?>(null) }

    val csvPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val csv = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
        if (csv.isNullOrBlank()) viewModel.csvFailed("Fichier CSV vide ou illisible.") else viewModel.previewCsv(csv)
    }

    LaunchedEffect(state.snackbar) {
        val snackbar = state.snackbar ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = snackbar.message,
            actionLabel = if (snackbar.undoRestoreProductId != null) "Annuler" else null,
            duration = SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed) snackbar.undoRestoreProductId?.let(viewModel::restore)
        viewModel.snackbarShown()
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Portefeuille") },
                actions = {
                    IconButton(onClick = viewModel::refreshAll, enabled = !state.isRefreshing) {
                        if (state.isRefreshing) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Actualiser les cours")
                        }
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "Plus d'options")
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Synchroniser depuis un CSV courtier") },
                                leadingIcon = { Icon(Icons.Outlined.UploadFile, null) },
                                onClick = {
                                    menuOpen = false
                                    csvPicker.launch(CsvMimeTypes)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Réglages") },
                                leadingIcon = { Icon(Icons.Outlined.Settings, null) },
                                onClick = {
                                    menuOpen = false
                                    onOpenSettings()
                                },
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = viewModel::startAdd,
                icon = { Icon(Icons.Outlined.Add, null) },
                text = { Text("Ajouter") },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "header") { PortfolioHeader(state) }
            if (state.targetSumBps != 10_000 && state.rows.isNotEmpty()) {
                item(key = "targets") {
                    val diff = 10_000 - state.targetSumBps
                    NoticeCard(
                        if (diff > 0) {
                            "Il reste ${MoneyFormatter.formatBps(diff)} à attribuer : la somme des cibles doit faire 100 %."
                        } else {
                            "Les cibles dépassent 100 % de ${MoneyFormatter.formatBps(-diff)}."
                        },
                        NoticeKind.Warning,
                    )
                }
            }
            if (state.rows.isEmpty() && !state.isLoading) {
                item(key = "empty") {
                    EmptyState(
                        text = "Ajoutez les ETF ou actions que vous suivez, avec leur compte (PEA/CTO) et leur part cible.",
                        actionLabel = "Ajouter une ligne",
                        onAction = viewModel::startAdd,
                    )
                }
            }
            items(state.rows, key = { it.product.id }) { row ->
                HoldingRow(row, onClick = { viewModel.startEdit(row.product) })
            }
            if (state.archived.isNotEmpty()) {
                item(key = "archivedToggle") {
                    TextButton(onClick = { showArchived = !showArchived }) {
                        Icon(if (showArchived) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
                        Spacer(Modifier.width(6.dp))
                        Text("${state.archived.size} ligne(s) archivée(s)")
                    }
                }
                if (showArchived) {
                    items(state.archived, key = { "a${it.id}" }) { product ->
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(product.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${product.accountType} · ${product.isin}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                TextButton(onClick = { viewModel.restore(product.id) }) { Text("Restaurer") }
                            }
                        }
                    }
                }
            }
        }
    }

    state.editor?.let { editor ->
        ProductEditorSheet(
            editor = editor,
            onChange = viewModel::updateEditor,
            onDismiss = viewModel::dismissEditor,
            onSave = viewModel::saveEditor,
            onArchive = {
                archiveCandidate = state.rows.firstOrNull { it.product.id == editor.productId }?.product
            },
        )
    }

    archiveCandidate?.let { product ->
        AlertDialog(
            onDismissRequest = { archiveCandidate = null },
            title = { Text("Archiver ${product.name} ?") },
            text = {
                Text(
                    "La ligne ne sera plus proposée à l'achat. Son historique est conservé. " +
                        "Pensez à redistribuer sa cible (${MoneyFormatter.formatBps(product.targetAllocationBps)}) sur les autres lignes.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.archive(product)
                    archiveCandidate = null
                }) { Text("Archiver") }
            },
            dismissButton = { TextButton(onClick = { archiveCandidate = null }) { Text("Annuler") } },
        )
    }

    state.csvPreview?.let { preview ->
        CsvSyncDialog(preview = preview, onDismiss = viewModel::dismissCsv, onConfirm = viewModel::applyCsv)
    }
}

@Composable
private fun PortfolioHeader(state: PortfolioUiState) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Valeur estimée", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                MoneyFormatter.formatCents(state.totalValueCents),
                style = MaterialTheme.typography.headlineMedium.tabular(),
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "${state.rows.size} ligne(s) · cibles ${MoneyFormatter.formatBps(state.targetSumBps)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HoldingRow(row: PortfolioRow, onClick: () -> Unit) {
    val product = row.product
    val status = LocalStatusColors.current
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp,
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    AccountBadge(product.accountType)
                    Text(product.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    row.valueCents?.let(MoneyFormatter::formatCents) ?: "—",
                    style = MaterialTheme.typography.titleMedium.tabular(),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    "${MoneyFormatter.formatQuantity(product.currentQuantity)} part(s) × " +
                        (product.lastPriceCents?.let { MoneyFormatter.formatPrice(it, product.lastPriceCurrency) } ?: "cours indisponible"),
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = if (product.lastPriceCents == null || product.lastPriceCurrency != "EUR") {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                val drift = row.driftBps
                Text(
                    "${MoneyFormatter.formatBps(row.currentBps)} / ${MoneyFormatter.formatBps(row.targetBps)}",
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = when {
                        drift <= -200 -> status.warning
                        drift >= 200 -> MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            AllocationBar(valueBps = row.currentBps, targetBps = row.targetBps)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProductEditorSheet(
    editor: ProductEditorState,
    onChange: ((ProductEditorState.() -> ProductEditorState)) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onArchive: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                if (editor.isNew) "Nouvelle ligne" else "Modifier la ligne",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            OutlinedTextField(
                value = editor.name,
                onValueChange = { value -> onChange { copy(name = value) } },
                label = { Text("Nom") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AccountType.entries.forEach { type ->
                    FilterChip(
                        selected = editor.accountType == type,
                        onClick = { onChange { copy(accountType = type) } },
                        label = { Text(type.name) },
                    )
                }
            }
            OutlinedTextField(
                value = editor.isin,
                onValueChange = { value -> onChange { copy(isin = value.uppercase().trim()) } },
                label = { Text("ISIN") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = editor.targetPercent,
                    onValueChange = { value -> onChange { copy(targetPercent = value) } },
                    label = { Text("Cible") },
                    suffix = { Text("%") },
                    singleLine = true,
                    supportingText = { Text("Libre : ${MoneyFormatter.formatBps(editor.remainingBps)}") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = editor.quantity,
                    onValueChange = { value -> onChange { copy(quantity = value) } },
                    label = { Text("Parts détenues") },
                    singleLine = true,
                    supportingText = { Text("Mis à jour à chaque validation") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
            }
            editor.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!editor.isNew) {
                    OutlinedButton(onClick = onArchive, modifier = Modifier.weight(1f)) { Text("Archiver") }
                }
                Button(onClick = onSave, enabled = !editor.isSaving, modifier = Modifier.weight(1f)) {
                    Text(if (editor.isNew) "Ajouter" else "Enregistrer")
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun CsvSyncDialog(preview: CsvSyncPreview, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Synchroniser les positions") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Le fichier doit contenir tout l'historique du compte : les quantités ci-dessous remplacent les parts " +
                        "détenues. Une ligne absente du fichier passe à 0.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (preview.changes.isEmpty()) {
                    Text("Aucune ligne reconnue.", color = MaterialTheme.colorScheme.error)
                }
                preview.changes.forEach { change ->
                    Column {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(change.name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${MoneyFormatter.formatQuantity(change.before)} → ${MoneyFormatter.formatQuantity(change.after)}",
                                style = MaterialTheme.typography.bodyMedium.tabular(),
                                fontWeight = if (change.before.compareTo(change.after) != 0) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                        val note = when {
                            !change.foundInFile -> "Absente du fichier : passera à 0."
                            change.accountTo != null -> "Trouvée en ${change.accountTo} : compte corrigé ${change.accountFrom} → ${change.accountTo}."
                            else -> null
                        }
                        if (note != null) {
                            Text(
                                note,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (change.foundInFile) LocalStatusColors.current.warning else MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
                val ignored = preview.preview.ignoredRows.filter { it.reason != "Mois différent." && it.reason != "Ligne non achat." }
                if (ignored.isNotEmpty()) {
                    HorizontalDivider()
                    Text("${ignored.size} ligne(s) illisible(s)", style = MaterialTheme.typography.labelMedium)
                    ignored.take(5).forEach {
                        Text(
                            "Ligne ${it.lineNumber} : ${it.reason}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = { Button(onClick = onConfirm, enabled = preview.changes.isNotEmpty()) { Text("Synchroniser") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

// Brokers and file managers label CSV files inconsistently: a text-only filter greys some out.
private val CsvMimeTypes = arrayOf(
    "text/*",
    "application/csv",
    "application/x-csv",
    "application/vnd.ms-excel",
    "application/octet-stream",
)
