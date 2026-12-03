package com.tareia.app.di

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import com.tareia.app.data.repository.*
import com.tareia.app.domain.ai.GeminiExtractionStrategy
import com.tareia.app.domain.ai.LocalHeuristicExtractionStrategy
import com.tareia.app.domain.ai.TaskExtractionStrategy
import com.tareia.app.domain.usecase.*
import com.tareia.app.ui.viewmodel.SessionViewModel
import com.tareia.app.ui.viewmodel.WorkspaceViewModel

/**
 * Contenedor de dependencias de alcance de cuenta (Factory Pattern + Composition Root).
 * Mantiene la capa de dominio 100 % desacoplada de android.content.Context.
 */
internal class WorkspaceContainer(
    private val scopedContext: Context,
    val sessionStorage: SessionStorageGateway,
    val academicRepository: AcademicRepository = DefaultAcademicRepository(scopedContext),
    val calendarSync: CalendarSyncGateway = DefaultCalendarSyncGateway(scopedContext),
    val reminderGateway: ReminderGateway = DefaultReminderGateway(scopedContext),
    val localExtractor: TaskExtractionStrategy = LocalHeuristicExtractionStrategy(),
    val geminiExtractor: TaskExtractionStrategy = GeminiExtractionStrategy()
) {
    val addTask = AddTaskUseCase(academicRepository, reminderGateway)
    val updateTask = UpdateTaskUseCase(academicRepository, calendarSync, reminderGateway)
    val toggleTaskStatus = ToggleTaskStatusUseCase(academicRepository, reminderGateway)
    val deleteTask = DeleteTaskUseCase(academicRepository, calendarSync, reminderGateway)
    val saveCourse = SaveCourseUseCase(academicRepository)
    val deleteCourse = DeleteCourseUseCase(academicRepository, calendarSync, reminderGateway)
    val confirmPlan = ConfirmPlanUseCase(academicRepository)
    val commitImport = CommitImportUseCase(academicRepository, reminderGateway)
    val saveNote = SaveNoteUseCase(academicRepository)
    val deleteNote = DeleteNoteUseCase(academicRepository)
    val createMaterialFolder = CreateMaterialFolderUseCase(academicRepository)
    val ensureTaskFolder = EnsureTaskFolderUseCase(academicRepository)
    val restoreTrashItem = RestoreTrashItemUseCase(academicRepository, reminderGateway)
    val purgeTrashItem = PurgeTrashItemUseCase(academicRepository)
    val addStudyBlock = AddStudyBlockUseCase(academicRepository)
    val deleteStudyBlock = DeleteStudyBlockUseCase(academicRepository)
    val saveProfile = SaveProfileUseCase(academicRepository) { profile ->
        sessionStorage.registerProfile(scopedContext, sessionStorage.ownerOf(scopedContext), profile)
    }
    val changePin = ChangePinUseCase(
        repository = academicRepository,
        ownerProvider = { sessionStorage.ownerOf(scopedContext) },
        onRegisterProfile = { profile ->
            sessionStorage.registerProfile(scopedContext, sessionStorage.ownerOf(scopedContext), profile)
        }
    )
}

/**
 * Contenedor raíz de dependencias de la aplicación (Service Locator / Factory Pattern).
 */
internal class AppContainer(
    val sessionStorage: SessionStorageGateway = DefaultSessionStorageGateway()
) {
    fun flushAccount(appContext: Context, owner: String): Boolean =
        DefaultAcademicRepository(sessionStorage.boundContext(appContext, owner)).flush()

    fun workspaceContainer(scopedContext: Context): WorkspaceContainer =
        WorkspaceContainer(scopedContext = scopedContext, sessionStorage = sessionStorage)

    fun sessionViewModelFactory(appContext: Context): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            val handle: SavedStateHandle = extras.createSavedStateHandle()
            return SessionViewModel(appContext.applicationContext, this@AppContainer, handle) as T
        }
    }

    fun workspaceViewModelFactory(scopedContext: Context): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return WorkspaceViewModel(scopedContext, workspaceContainer(scopedContext)) as T
        }
    }

    companion object {
        @Volatile
        private var instance: AppContainer? = null

        fun shared(): AppContainer = instance ?: synchronized(this) {
            instance ?: AppContainer().also { instance = it }
        }
    }
}
