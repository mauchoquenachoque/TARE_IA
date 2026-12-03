package com.tareia.app.ui.state

import com.google.firebase.auth.FirebaseUser
import com.tareia.app.*
import com.tareia.app.ui.navigation.Destino

internal data class SessionUiState(
    val authReady: Boolean = false,
    val firebaseUser: FirebaseUser? = null,
    val activeOwner: String = "",
    val preparedOwner: String? = null,
    val pinOwner: String? = null,
    val preparationError: String = "",
    val googleLoginBusy: Boolean = false,
    val googleLoginMessage: String = ""
) {
    val desiredOwner: String
        get() = pinOwner ?: firebaseUser?.email?.let(::canonicalAccount)?.takeIf { it.isNotBlank() } ?: activeOwner

    val isSpaceReady: Boolean
        get() = authReady && preparedOwner == desiredOwner

    val isPinSession: Boolean
        get() = pinOwner != null && pinOwner == desiredOwner
}

internal data class WorkspaceUiState(
    val snapshot: AppSnapshot = AppSnapshot(),
    val aulaState: AulaCalendarUiState = AulaCalendarUiState(),
    val aulaBusy: Boolean = false,
    val aulaMessage: String = "",
    val importWorkspace: ImportWorkspace = ImportWorkspace(),
    val importBusy: Boolean = false,
    val courseImport: CourseImportState = CourseImportState(),
    val courseImportBusy: Boolean = false,
    val googleCalendarConnectedEmail: String = "",
    val calendarBusy: Boolean = false,
    val syncMessage: String = ""
)

internal sealed interface TareiaUiEvent {
    data class ShowMessage(val text: String) : TareiaUiEvent
    data class NavigateTo(val destination: Destino) : TareiaUiEvent
    data class OpenWebUrl(val url: String) : TareiaUiEvent
}
