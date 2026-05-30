package com.timat.repartfin.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun AuthGate(
    activity: FragmentActivity,
    biometricSecurity: BiometricSecurity,
    content: @Composable () -> Unit,
) {
    val authViewModel: AuthViewModel = viewModel()

    authViewModel.initialize(
        biometricSecurity.availabilityError(activity)
            ?.let(AuthState::Blocked)
            ?: AuthState.Pending,
    )

    val authState = authViewModel.authState
    if (authState == AuthState.Pending) {
        LaunchedEffect(authViewModel.authAttempt) {
            biometricSecurity.authenticate(
                activity = activity,
                onSuccess = authViewModel::authenticate,
                onError = authViewModel::block,
            )
        }
    }

    when (val state = authState) {
        AuthState.Authenticated -> content()
        AuthState.Pending -> LockScreen(
            message = "Authentification requise.",
            retryLabel = "Réessayer l'authentification",
            onRetry = authViewModel::retryAuthentication,
        )
        is AuthState.Blocked -> LockScreen(
            message = "Accès bloqué. Code erreur : ${state.errorCode.name}",
            retryLabel = if (state.errorCode == AuthErrorCode.AUTH_FAILED) "Réessayer" else null,
            onRetry = authViewModel::retryAuthentication,
        )
    }
}

internal class AuthViewModel : ViewModel() {
    var authState by mutableStateOf<AuthState>(AuthState.Pending)
        private set

    var authAttempt by mutableStateOf(0)
        private set

    private var isInitialized = false

    fun initialize(initialState: AuthState) {
        if (!isInitialized) {
            authState = initialState
            isInitialized = true
        }
    }

    fun retryAuthentication() {
        authState = AuthState.Pending
        authAttempt++
    }

    fun authenticate() {
        authState = AuthState.Authenticated
    }

    fun block(errorCode: AuthErrorCode) {
        authState = AuthState.Blocked(errorCode)
    }
}

internal sealed interface AuthState {
    data object Pending : AuthState
    data object Authenticated : AuthState
    data class Blocked(val errorCode: AuthErrorCode) : AuthState
}

@Composable
private fun LockScreen(
    message: String,
    retryLabel: String? = null,
    onRetry: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = message,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp),
        )
        if (retryLabel != null && onRetry != null) {
            Button(
                onClick = onRetry,
                modifier = Modifier.padding(top = 20.dp),
            ) {
                Text(retryLabel)
            }
        }
    }
}
