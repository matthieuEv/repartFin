package com.timat.repartfin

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

class MainActivity : FragmentActivity() {
    private val container by lazy { AppContainer(this) }
    private val biometricSecurity = AndroidBiometricSecurity()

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
                        AppNavigation(container)
                    }
                }
            }
        }
    }
}
