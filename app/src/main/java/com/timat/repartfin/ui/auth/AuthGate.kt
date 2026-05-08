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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity

@Composable
fun AuthGate(
    activity: FragmentActivity,
    biometricSecurity: BiometricSecurity,
    content: @Composable () -> Unit,
) {
    var authState by remember {
        mutableStateOf<AuthState>(
            biometricSecurity.availabilityError(activity)
                ?.let(AuthState::Blocked)
                ?: AuthState.Pending,
        )
    }
    var authAttempt by remember { mutableStateOf(0) }

    fun retryAuthentication() {
        authState = AuthState.Pending
        authAttempt++
    }

    if (authState == AuthState.Pending) {
        LaunchedEffect(authAttempt) {
            biometricSecurity.authenticate(
                activity = activity,
                onSuccess = { authState = AuthState.Authenticated },
                onError = { authState = AuthState.Blocked(it) },
            )
        }
    }

    when (val state = authState) {
        AuthState.Authenticated -> content()
        AuthState.Pending -> LockScreen(
            message = "Authentification requise.",
            retryLabel = "Réessayer l'authentification",
            onRetry = ::retryAuthentication,
        )
        is AuthState.Blocked -> LockScreen(
            message = "Accès bloqué. Code erreur : ${state.errorCode.name}",
            retryLabel = if (state.errorCode == AuthErrorCode.AUTH_FAILED) "Réessayer" else null,
            onRetry = ::retryAuthentication,
        )
    }
}

private sealed interface AuthState {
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
