package com.tareia.app.ui.viewmodel

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.tareia.app.GoogleAuthManager
import com.tareia.app.LocalProfileEntry
import com.tareia.app.UserProfile
import com.tareia.app.di.AppContainer
import com.tareia.app.googleSignInMessage
import com.tareia.app.ui.state.SessionUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ViewModel de sesión e identidad (RF-01): coordina Firebase Auth, Google Sign-In y perfiles PIN,
 * conservando siempre los datos cifrados de la cuenta aunque se cierre la sesión o se reinicie la app.
 */
internal class SessionViewModel(
    private val appContext: Context,
    private val container: AppContainer,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
    private val storage = container.sessionStorage
    private var prepareJob: Job? = null
    private var retryCounter = 0

    private val _uiState = MutableStateFlow(
        SessionUiState(
            firebaseUser = auth.currentUser,
            activeOwner = storage.activeOwner(appContext),
            pinOwner = savedStateHandle[KEY_PIN_OWNER]
        )
    )
    val uiState: StateFlow<SessionUiState> = _uiState.asStateFlow()

    private val authListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        val current = firebaseAuth.currentUser
        val previousUid = _uiState.value.firebaseUser?.uid
        _uiState.update { it.copy(authReady = true, firebaseUser = current) }
        if (current?.uid != previousUid || _uiState.value.preparedOwner == null) {
            prepareActiveSpace()
        }
    }

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        _uiState.update { it.copy(activeOwner = storage.activeOwner(appContext)) }
    }

    init {
        auth.addAuthStateListener(authListener)
        storage.metaPreferences(appContext).registerOnSharedPreferenceChangeListener(prefsListener)
    }

    override fun onCleared() {
        auth.removeAuthStateListener(authListener)
        storage.metaPreferences(appContext).unregisterOnSharedPreferenceChangeListener(prefsListener)
        super.onCleared()
    }

    fun listProfiles(context: Context): List<LocalProfileEntry> = storage.listProfiles(context)

    fun authorizePinOwner(owner: String) {
        savedStateHandle[KEY_PIN_OWNER] = owner
        _uiState.update {
            it.copy(
                pinOwner = owner,
                activeOwner = storage.activeOwner(appContext),
                preparedOwner = owner,
                preparationError = ""
            )
        }
    }

    fun unlockProfileWithPin(context: Context, owner: String, pin: String): Boolean {
        val unlocked = storage.unlockProfile(context, owner, pin)
        if (unlocked) authorizePinOwner(owner)
        return unlocked
    }

    fun createLocalProfile(context: Context, profile: UserProfile): String {
        val owner = storage.createLocalProfile(context, profile)
        storage.openPin(storage.boundContext(context, owner))
        authorizePinOwner(owner)
        return owner
    }

    fun signInWithGoogle(googleAuth: GoogleAuthManager) {
        if (_uiState.value.googleLoginBusy) return
        _uiState.update { it.copy(googleLoginBusy = true, googleLoginMessage = "") }
        viewModelScope.launch {
            try {
                val googleUser = googleAuth.signIn()
                val email = googleUser.email.orEmpty()
                if (email.isBlank()) {
                    auth.signOut()
                    _uiState.update { it.copy(googleLoginMessage = "Google no devolvió un correo válido.") }
                } else {
                    savedStateHandle[KEY_PIN_OWNER] = null
                    _uiState.update { it.copy(pinOwner = null) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = googleSignInMessage(e)
                val code = when (e) {
                    is androidx.credentials.exceptions.GetCredentialException -> e.type
                    is FirebaseAuthException -> e.errorCode
                    else -> e.javaClass.simpleName
                }
                Log.w("TareiaGoogleAuth", "Inicio Google no completado: $code")
                _uiState.update { it.copy(googleLoginMessage = msg) }
            } finally {
                _uiState.update { it.copy(googleLoginBusy = false) }
            }
        }
    }

    fun signOut(googleAuth: GoogleAuthManager) {
        savedStateHandle[KEY_PIN_OWNER] = null
        _uiState.update { it.copy(pinOwner = null, googleLoginMessage = "") }
        // Confirmar escrituras pendientes antes de cerrar la sesión para no perder datos recientes.
        val currentOwner = _uiState.value.activeOwner
        if (currentOwner.isNotBlank()) {
            runCatching { container.flushAccount(appContext, currentOwner) }
        }
        runCatching { storage.close(appContext) }
        auth.signOut()
        viewModelScope.launch { runCatching { googleAuth.clearCredentialState() } }
    }

    fun retrySpacePreparation() {
        retryCounter++
        prepareActiveSpace()
    }

    fun fallbackToSignIn() {
        savedStateHandle[KEY_PIN_OWNER] = null
        _uiState.update { it.copy(pinOwner = null) }
        auth.signOut()
        prepareActiveSpace()
    }

    private fun prepareActiveSpace() {
        val state = _uiState.value
        if (!state.authReady) return
        val identity = state.firebaseUser
        val pin = state.pinOwner
        prepareJob?.cancel()
        prepareJob = viewModelScope.launch {
            _uiState.update { it.copy(preparedOwner = null, preparationError = "") }
            try {
                val owner = withContext(Dispatchers.IO) {
                    when {
                        pin != null -> pin
                        identity != null -> storage.prepareGoogle(appContext, identity)
                        else -> storage.prepareSignedOut(appContext)
                    }
                }
                _uiState.update { it.copy(activeOwner = owner, preparedOwner = owner, preparationError = "") }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        preparationError = "No se pudo abrir el espacio de esta cuenta. Los datos anteriores se conservan. Inténtalo de nuevo."
                    )
                }
            }
        }
    }

    private companion object {
        const val KEY_PIN_OWNER = "pin_owner"
    }
}
