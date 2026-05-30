package com.timat.repartfin

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import com.timat.repartfin.ui.AppNavigation
import com.timat.repartfin.ui.auth.AndroidBiometricSecurity
import com.timat.repartfin.ui.auth.AuthGate
import com.timat.repartfin.ui.theme.ReportFinTheme
import com.timat.repartfin.ui.update.UpdateGate

class MainActivity : FragmentActivity() {
    private val container by lazy { AppContainer(this) }
    private val biometricSecurity = AndroidBiometricSecurity()
    private var csvImportCallbacks: CsvImportCallbacks? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ReportFinTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    AuthGate(
                        activity = this,
                        biometricSecurity = biometricSecurity,
                    ) {
                        UpdateGate(
                            updateChecker = container.updateChecker,
                            currentVersionName = BuildConfig.VERSION_NAME,
                        ) {
                            AppNavigation(
                                container = container,
                                onOpenCsvDocument = ::openCsvDocument,
                            )
                        }
                    }
                }
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_IMPORT_CSV) return

        val callbacks = csvImportCallbacks ?: return
        csvImportCallbacks = null
        if (resultCode != Activity.RESULT_OK) return

        val uri = data?.data
        if (uri == null) {
            callbacks.onError("Fichier CSV introuvable.")
            return
        }
        try {
            val csv = contentResolver.openInputStream(uri)
                ?.bufferedReader()
                ?.use { it.readText() }
            if (csv.isNullOrBlank()) {
                callbacks.onError("Fichier CSV vide ou illisible.")
            } else {
                callbacks.onCsv(csv)
            }
        } catch (_: Exception) {
            callbacks.onError("Impossible de lire le fichier CSV.")
        }
    }

    private fun openCsvDocument(
        onCsv: (String) -> Unit,
        onError: (String) -> Unit,
    ) {
        csvImportCallbacks = CsvImportCallbacks(onCsv = onCsv, onError = onError)
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/*"
        }
        try {
            startActivityForResult(intent, REQUEST_IMPORT_CSV)
        } catch (_: Exception) {
            csvImportCallbacks = null
            onError("Impossible d'ouvrir le sélecteur de fichier.")
        }
    }

    private data class CsvImportCallbacks(
        val onCsv: (String) -> Unit,
        val onError: (String) -> Unit,
    )

    private companion object {
        const val REQUEST_IMPORT_CSV = 42
    }
}
