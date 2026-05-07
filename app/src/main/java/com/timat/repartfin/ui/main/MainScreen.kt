package com.timat.repartfin.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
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
) {
    val state by viewModel.uiState.collectAsState()
    MainScreenContent(
        state = state,
        onOpenSettings = onOpenSettings,
        onPreviousMonth = viewModel::previousMonth,
        onNextMonth = viewModel::nextMonth,
        onDcaChange = viewModel::setDcaText,
        onRefreshPrices = viewModel::refreshPrices,
        onValidate = viewModel::validateMonth,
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
    onRefreshPrices: () -> Unit,
    onValidate: () -> Unit,
    onSnackbarShown: () -> Unit,
) {
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.snackbarMessage) {
        val message = state.snackbarMessage
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            onSnackbarShown()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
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
                ProductAllocationCard(row = row)
            }
            item {
                SummaryActions(
                    state = state,
                    onValidate = {
                        onValidate()
                        coroutineScope.launch { listState.animateScrollToItem(0) }
                    },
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
private fun ProductAllocationCard(row: MainProductRow) {
    Card {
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

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Montant à investir", style = MaterialTheme.typography.labelMedium)
                    Text(
                        text = MoneyFormatter.formatCents(row.proposedAmountCents),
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
                    Text("${row.proposedQuantity} part(s)", style = MaterialTheme.typography.bodyMedium)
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

@Composable
private fun SummaryActions(
    state: MainUiState,
    onValidate: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Investi : ${MoneyFormatter.formatCents(state.totalInvestedCents)}")
        Text("Cash reporté au mois suivant : ${MoneyFormatter.formatCents(state.cashRemainingCents)}")
        Button(
            onClick = onValidate,
            enabled = state.rows.isNotEmpty() && state.calculationError == null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Valider le mois")
        }
    }
}


private fun priceText(row: MainProductRow): String {
    return row.priceCents?.let { MoneyFormatter.formatPrice(it, row.priceCurrency) } ?: "Prix indisponible"
}
