package com.timat.repartfin.ui.settings

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.timat.repartfin.BuildConfig
import com.timat.repartfin.data.local.FinancialProductEntity
import com.timat.repartfin.domain.AccountType
import com.timat.repartfin.domain.MoneyFormatter
import java.io.File

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(state.csvExportContent) {
        val csv = state.csvExportContent ?: return@LaunchedEffect
        try {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, "repartfin-export.csv")
            file.writeText(csv)
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_SUBJECT, "Export repartFin")
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Partager l'export CSV"))
            viewModel.exportShared()
        } catch (_: Exception) {
            viewModel.exportFailed("Impossible de partager l'export CSV.")
        }
    }

    SettingsScreenContent(
        state = state,
        onBack = onBack,
        onNameChange = viewModel::updateName,
        onAccountChange = viewModel::updateAccountType,
        onIsinChange = viewModel::updateIsin,
        onTargetChange = viewModel::updateTargetPercent,
        onInitialQuantityChange = viewModel::updateInitialQuantity,
        onSave = viewModel::save,
        onCancel = viewModel::clearForm,
        onEdit = viewModel::edit,
        onRemove = viewModel::remove,
        onRefreshPrice = viewModel::refreshPrice,
        onExportCsv = viewModel::exportCsv,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreenContent(
    state: SettingsUiState,
    onBack: () -> Unit,
    onNameChange: (String) -> Unit,
    onAccountChange: (AccountType) -> Unit,
    onIsinChange: (String) -> Unit,
    onTargetChange: (String) -> Unit,
    onInitialQuantityChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onEdit: (FinancialProductEntity) -> Unit,
    onRemove: (FinancialProductEntity) -> Unit,
    onRefreshPrice: (FinancialProductEntity) -> Unit,
    onExportCsv: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Paramètres")
                        Text(
                            text = "Version ${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Retour")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                ProductForm(
                    state = state,
                    onNameChange = onNameChange,
                    onAccountChange = onAccountChange,
                    onIsinChange = onIsinChange,
                    onTargetChange = onTargetChange,
                    onInitialQuantityChange = onInitialQuantityChange,
                    onSave = onSave,
                    onCancel = onCancel,
                )
            }
            item {
                val totalOk = state.allocationTotalBps == 10_000
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Total cible : ${MoneyFormatter.formatBps(state.allocationTotalBps)}",
                        color = if (totalOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    OutlinedButton(
                        onClick = onExportCsv,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = null)
                        Text("Exporter CSV")
                    }
                }
            }
            if (state.error != null) {
                item {
                    Text(state.error, color = MaterialTheme.colorScheme.error)
                }
            }
            items(state.products, key = { it.id }) { product ->
                ProductSettingsCard(
                    product = product,
                    onEdit = { onEdit(product) },
                    onRemove = { onRemove(product) },
                    onRefreshPrice = { onRefreshPrice(product) },
                )
            }
        }
    }
}

@Composable
private fun ProductForm(
    state: SettingsUiState,
    onNameChange: (String) -> Unit,
    onAccountChange: (AccountType) -> Unit,
    onIsinChange: (String) -> Unit,
    onTargetChange: (String) -> Unit,
    onInitialQuantityChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    val form = state.form
    Card {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (form.editingProductId == null) "Nouveau produit" else "Modifier le produit",
                style = MaterialTheme.typography.titleMedium,
            )
            OutlinedTextField(
                value = form.name,
                onValueChange = onNameChange,
                label = { Text("Nom") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = form.accountType == AccountType.PEA,
                    onClick = { onAccountChange(AccountType.PEA) },
                    label = { Text("PEA") },
                )
                FilterChip(
                    selected = form.accountType == AccountType.CTO,
                    onClick = { onAccountChange(AccountType.CTO) },
                    label = { Text("CTO") },
                )
            }
            OutlinedTextField(
                value = form.isin,
                onValueChange = onIsinChange,
                label = { Text("ISIN") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = form.targetPercent,
                    onValueChange = onTargetChange,
                    label = { Text("Cible") },
                    suffix = { Text("%") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = form.initialQuantity,
                    onValueChange = onInitialQuantityChange,
                    label = { Text("Parts initiales") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Annuler")
                }
                Button(
                    onClick = onSave,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Enregistrer")
                }
            }
        }
    }
}

@Composable
private fun ProductSettingsCard(
    product: FinancialProductEntity,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    onRefreshPrice: () -> Unit,
) {
    Card {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(product.name, style = MaterialTheme.typography.titleMedium)
                    Text("${product.accountType} · ${product.isin}", style = MaterialTheme.typography.bodySmall)
                }
                AssistChip(
                    onClick = {},
                    label = { Text(if (product.isActive) "Actif" else "Archivé") },
                )
            }
            Text("Cible ${MoneyFormatter.formatBps(product.targetAllocationBps)} · Initial ${MoneyFormatter.formatQuantity(product.initialQuantity)} parts")
            Text(
                "Prix ${product.lastPriceCents?.let { MoneyFormatter.formatPrice(it, product.lastPriceCurrency) } ?: "indisponible"} · ${product.yahooSymbol ?: "symbole non résolu"}",
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = onRefreshPrice) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Rafraîchir")
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Outlined.Edit, contentDescription = "Modifier")
                }
                IconButton(onClick = onRemove) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Supprimer")
                }
            }
        }
    }
}
