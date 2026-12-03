package com.tareia.app

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException

/** Nunca atribuir una cancelación técnica a una acción voluntaria del usuario. */
internal fun googleSignInMessage(error: Exception): String = when (error) {
    is GetCredentialCancellationException ->
        "No se completó el inicio de sesión con Google. Puedes intentarlo de nuevo. Si vuelve a ocurrir después de elegir una cuenta, contacta al administrador de TARE·IA."
    is NoCredentialException ->
        "Google no pudo ofrecer una cuenta para esta app. Comprueba que tengas una cuenta Google disponible en el dispositivo."
    is GetCredentialProviderConfigurationException ->
        "El acceso con Google no está disponible en este dispositivo. Comprueba que Google Play Services esté actualizado."
    is FirebaseNetworkException ->
        "No se pudo conectar con Google. Comprueba tu conexión a Internet e inténtalo de nuevo."
    is FirebaseAuthException -> when (error.errorCode) {
        "ERROR_OPERATION_NOT_ALLOWED", "ERROR_INVALID_CREDENTIAL", "ERROR_APP_NOT_AUTHORIZED", "ERROR_INVALID_API_KEY" ->
            "No se pudo autorizar el acceso con Google para esta app. Contacta al administrador de TARE·IA."
        else -> "No se pudo iniciar sesión con Google. Inténtalo de nuevo o contacta al administrador si el problema continúa."
    }
    else -> "No se pudo iniciar sesión con Google. Inténtalo de nuevo o contacta al administrador si el problema continúa."
}

/** El perfil del espacio abierto debe coincidir con la identidad Google autenticada. */
internal fun googleAccountMatchesProfile(profileEmail: String, googleEmail: String?): Boolean =
    profileEmail.isNotBlank() && !googleEmail.isNullOrBlank() &&
        profileEmail.equals(googleEmail, ignoreCase = true)
