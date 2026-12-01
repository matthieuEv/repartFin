package com.timat.repartfin.ui.update

import android.content.Intent
import android.net.Uri
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.timat.repartfin.data.update.AppUpdateChecker
import com.timat.repartfin.data.update.AppUpdateResult

@Composable
fun UpdateGate(
    updateChecker: AppUpdateChecker,
    currentVersionName: String,
    content: @Composable () -> Unit,
) {
    val viewModel: UpdateViewModel = viewModel(
        factory = UpdateViewModel.Factory(
            updateChecker = updateChecker,
            currentVersionName = currentVersionName,
        ),
    )
    val context = LocalContext.current
    val state = viewModel.updateState

    LaunchedEffect(Unit) {
        // Local debug builds are always "v0.0.0-dev": do not nag about releases.
        if (!com.timat.repartfin.BuildConfig.DEBUG) viewModel.checkOnce()
    }

    content()

    if (state is UpdateState.UpdateAvailable) {
        AlertDialog(
            onDismissRequest = viewModel::dismissUpdate,
            title = { Text("Mise à jour disponible") },
            text = {
                Text("La version ${state.latestVersionName} de repartFin est disponible.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(state.releaseUrl)),
                            )
                        }
                        viewModel.dismissUpdate()
                    },
                ) {
                    Text("Voir la version")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissUpdate) {
                    Text("Plus tard")
                }
            },
        )
    }
}

class UpdateViewModel(
    private val updateChecker: AppUpdateChecker,
    private val currentVersionName: String,
) : ViewModel() {
    var updateState by mutableStateOf<UpdateState>(UpdateState.Idle)
        private set

    private var hasChecked = false

    suspend fun checkOnce() {
        if (hasChecked) return
        hasChecked = true
        updateState = UpdateState.Checking
        updateState = when (val result = updateChecker.checkForUpdate(currentVersionName)) {
            is AppUpdateResult.UpdateAvailable -> UpdateState.UpdateAvailable(
                latestVersionName = result.latestVersionName,
                releaseUrl = result.releaseUrl,
            )
            AppUpdateResult.UpToDate -> UpdateState.UpToDate
            AppUpdateResult.Unavailable -> UpdateState.Unavailable
        }
    }

    fun dismissUpdate() {
        updateState = UpdateState.UpToDate
    }

    class Factory(
        private val updateChecker: AppUpdateChecker,
        private val currentVersionName: String,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return UpdateViewModel(
                updateChecker = updateChecker,
                currentVersionName = currentVersionName,
            ) as T
        }
    }
}

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data object Unavailable : UpdateState
    data class UpdateAvailable(
        val latestVersionName: String,
        val releaseUrl: String,
    ) : UpdateState
}
