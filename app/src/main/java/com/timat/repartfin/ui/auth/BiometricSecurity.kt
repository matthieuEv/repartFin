package com.timat.repartfin.ui.auth

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

enum class AuthErrorCode {
    NO_HARDWARE,
    HW_UNAVAILABLE,
    NONE_ENROLLED,
    SECURITY_UPDATE_REQUIRED,
    UNSUPPORTED,
    UNKNOWN,
    AUTH_FAILED,
}

interface BiometricSecurity {
    fun availabilityError(activity: FragmentActivity): AuthErrorCode?

    fun authenticate(
        activity: FragmentActivity,
        onSuccess: () -> Unit,
        onError: (AuthErrorCode) -> Unit,
    )
}

class AndroidBiometricSecurity : BiometricSecurity {
    override fun availabilityError(activity: FragmentActivity): AuthErrorCode? {
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG
        return when (BiometricManager.from(activity).canAuthenticate(authenticators)) {
            BiometricManager.BIOMETRIC_SUCCESS -> null
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> AuthErrorCode.NO_HARDWARE
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> AuthErrorCode.HW_UNAVAILABLE
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> AuthErrorCode.NONE_ENROLLED
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> AuthErrorCode.SECURITY_UPDATE_REQUIRED
            BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED -> AuthErrorCode.UNSUPPORTED
            else -> AuthErrorCode.UNKNOWN
        }
    }

    override fun authenticate(
        activity: FragmentActivity,
        onSuccess: () -> Unit,
        onError: (AuthErrorCode) -> Unit,
    ) {
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Accès sécurisé")
            .setSubtitle("Authentifiez-vous avec une biométrie forte")
            .setNegativeButtonText("Annuler")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onError(mapPromptError(errorCode))
                }

                override fun onAuthenticationFailed() {
                    onError(AuthErrorCode.AUTH_FAILED)
                }
            },
        )
        prompt.authenticate(promptInfo)
    }

    private fun mapPromptError(errorCode: Int): AuthErrorCode {
        return when (errorCode) {
            BiometricPrompt.ERROR_HW_UNAVAILABLE -> AuthErrorCode.HW_UNAVAILABLE
            BiometricPrompt.ERROR_NO_BIOMETRICS -> AuthErrorCode.NONE_ENROLLED
            BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL -> AuthErrorCode.UNSUPPORTED
            BiometricPrompt.ERROR_NO_SPACE,
            BiometricPrompt.ERROR_HW_NOT_PRESENT,
            -> AuthErrorCode.NO_HARDWARE
            BiometricPrompt.ERROR_SECURITY_UPDATE_REQUIRED -> AuthErrorCode.SECURITY_UPDATE_REQUIRED
            else -> AuthErrorCode.AUTH_FAILED
        }
    }
}
