package com.timat.repartfin.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Button
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.timat.repartfin.domain.MoneyFormatter
import com.timat.repartfin.domain.PriceState
import java.time.format.DateTimeFormatter
import java.util.Locale

private val MonthFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.FRANCE)

@Composable
fun MainScreen(
    viewModel: MainViewModel,
    onOpenSettings: () -> Unit,
) {
    val state by viewModel.uiState.collectAsState()
    MainScreenContent(
        state = state,
        onOpenSettings = onOpenSettings,
        onPreviousMonth = viewModel::previousMonth,
        onNextMonth = viewModel::nextMonth,
        onDcaChange = viewModel::setDcaText,
        onQuantityChange = viewModel::updateQuantity,
        onClearManualQuantities = viewModel::clearManualQuantities,
        onRefreshPrices = viewModel::refreshPrices,
        onValidate = viewModel::validateMonth,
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
    onQuantityChange: (Long, String) -> Unit,
    onClearManualQuantities: () -> Unit,
    onRefreshPrices: () -> Unit,
    onValidate: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Répartition financière") },
                actions = {
                    IconButton(onClick = onRefreshPrices, enabled = !state.isRefreshingPrices) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Rafraîchir les prix")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Outlined.Settings, contentDescription = "Paramètres")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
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
                    onQuantityChange = { onQuantityChange(row.productId, it) },
                )
            }
            item {
                SummaryActions(
                    state = state,
                    onClearManualQuantities = onClearManualQuantities,
                    onValidate = onValidate,
                )
            }
        }
    }
}

@Composable
private fun MonthAndBudgetCard(
    state: MainUiState,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onDcaChange: (String) -> Unit,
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
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ProductAllocationCard(
    row: MainProductRow,
    onQuantityChange: (String) -> Unit,
) {
    Card {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(row.name, style = MaterialTheme.typography.titleMedium)
                    Text("${row.accountType} · ${row.isin}", style = MaterialTheme.typography.bodySmall)
                }
                Text(priceLabel(row), style = MaterialTheme.typography.bodySmall)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = row.quantityText,
                    onValueChange = onQuantityChange,
                    label = { Text("Parts") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text("Montant", style = MaterialTheme.typography.labelMedium)
                    Text(MoneyFormatter.formatCents(row.proposedAmountCents))
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Réel ${MoneyFormatter.formatBps(row.estimatedAllocationBps)}")
                Text("Cible ${MoneyFormatter.formatBps(row.targetAllocationBps)}")
                Text("Écart ${MoneyFormatter.formatBps(row.driftBps)}")
            }
        }
    }
}

@Composable
private fun SummaryActions(
    state: MainUiState,
    onClearManualQuantities: () -> Unit,
    onValidate: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Investi : ${MoneyFormatter.formatCents(state.totalInvestedCents)}")
        Text("Cash restant : ${MoneyFormatter.formatCents(state.cashRemainingCents)}")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = onClearManualQuantities,
                modifier = Modifier.weight(1f),
            ) {
                Text("Réinitialiser")
            }
            Button(
                onClick = onValidate,
                enabled = state.rows.isNotEmpty() && state.calculationError == null,
                modifier = Modifier.weight(1f),
            ) {
                Text("Valider")
            }
        }
    }
}

private fun priceLabel(row: MainProductRow): String {
    val price = row.priceCents?.let(MoneyFormatter::formatCents) ?: "Prix indisponible"
    val state = when (row.priceState) {
        PriceState.Fresh -> "fresh"
        PriceState.Cached -> "cached"
        PriceState.Unavailable -> "unavailable"
    }
    return "$price · $state"
}
