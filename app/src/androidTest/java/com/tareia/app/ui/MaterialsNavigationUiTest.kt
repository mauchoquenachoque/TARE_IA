package com.tareia.app.ui

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tareia.app.*
import com.tareia.app.ui.navigation.Destino
import com.tareia.app.ui.screens.*
import com.tareia.app.ui.theme.TareiaTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.After
import org.junit.rules.TestName
import androidx.test.platform.app.InstrumentationRegistry
import android.app.KeyguardManager
import android.os.PowerManager
import android.content.Context
import java.io.File
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MaterialsNavigationUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val testName = TestName()
    private var shown = false
    private fun show(content: @Composable () -> Unit) {
        rule.runOnUiThread { rule.activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); rule.activity.setTurnScreenOn(true) }
        rule.setContent { TareiaTheme { Surface(Modifier.fillMaxSize()) { Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())) { content() } } } }
        shown = true
    }
    @After fun captureSyntheticScreen() {
        if (!shown) return
        rule.waitForIdle(); android.os.SystemClock.sleep(600)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        if ((context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked || !(context.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive) return
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File(context.getExternalFilesDir(null), "reorg_ui_${testName.methodName}.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
    private fun button(text: String) = rule.onNode(hasText(text) and hasClickAction())
    private val course = CourseItem(id = "c", name = "Matemática", abbreviation = "MAT")
    private fun pending(mode: String) = ImportWorkspace(extractedText = "Texto reconocido una sola vez", documentTitle = "Clase", saveMode = mode,
        drafts = listOf(TaskDraft("Informe", course.name, "2030-01-01", "Documento")))
    @Test fun navigationReplacesImportTabWithMaterialsAndNamesAula() {
        assertTrue(Destino.Apuntes in Destino.principales); assertFalse(Destino.Importar in Destino.principales)
        assertFalse(Destino.Importar in Destino.herramientas); assertEquals("Materiales", Destino.Apuntes.etiqueta)
        assertEquals("Aula Virtual UPT", Destino.Integraciones.etiqueta)
    }
    @Test fun planOnlyOffersExistingTasksAndStudySessions() {
        show { PlannerScreen(AppSnapshot(), "") { null } }
        rule.onNodeWithText("2. Plan por audio").assertDoesNotExist()
        rule.onNodeWithText("Próximas sesiones guardadas").assertExists()
        button("Generar propuesta").assertIsNotEnabled()
    }
    @Test fun courseSpacesExistWithoutManuallyCreatingFolders() {
        var target = ""
        show { NotesScreen(AppSnapshot(courses = listOf(course)), false, {}, {}, {}, onImport = { c, _ -> target = c }) }
        button("Matemática").performScrollTo().performClick()
        button("Importar apunte").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(course.id, target) }
        button("Crear carpeta opcional").assertExists()
    }
    @Test fun sharedImportSwitchesDestinationWithoutLosingTextAndSavesBothTogether() {
        var workspace by mutableStateOf(pending("note")); var state by mutableStateOf(AppSnapshot(courses = listOf(course)))
        var reads = 0
        show { ImportScreen(state, workspace, false, { workspace = it }, { reads++ }, {}, {}, {
            val saved = ImportRules.commit(state, workspace); state = saved.snapshot; workspace = workspace.copy(savedNoteId = saved.noteId, drafts = emptyList())
        }, {}, {}, {}) }
        button("Apunte y tareas").performScrollTo().performClick()
        button("Confirmar y guardar apunte y tareas").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(0, reads); assertEquals("Texto reconocido una sola vez", workspace.extractedText); assertEquals(1, state.notes.size); assertEquals(1, state.tasks.size); assertEquals(state.notes.single().id, state.tasks.single().sourceNoteId); assertTrue(state.sessions.isEmpty()) }
    }
    @Test fun noteOnlyCanSaveWhenTaskSuggestionsAreInvalid() {
        var workspace by mutableStateOf(pending("note").copy(drafts = listOf(TaskDraft("", "", "", ""))))
        var saved = AppSnapshot()
        show { ImportScreen(AppSnapshot(), workspace, false, { workspace = it }, {}, {}, {}, {}, { saved = ImportRules.commit(saved, workspace).snapshot }, {}, {}) }
        button("Confirmar y guardar apunte").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(1, saved.notes.size); assertTrue(saved.tasks.isEmpty()) }
    }
    @Test fun taskFolderIsOptionalAndCreatedOnlyAfterChoosingAction() {
        var state by mutableStateOf(AppSnapshot(tasks = listOf(TaskItem(id = "t", title = "Informe", dueDate = "2030-01-01"))))
        show { TasksScreen(state, "", { true }, { _, _, _ -> true }, {}, {}, {}, {}, onTaskFolder = { state = MaterialRules.taskFolder(state, it.id) }) }
        rule.runOnIdle { assertTrue(state.materialFolders.isEmpty()) }
        rule.onNodeWithContentDescription("Más opciones de Informe").performScrollTo().performClick()
        rule.onNodeWithText("Crear carpeta").performClick()
        rule.runOnIdle { assertEquals(1, state.materialFolders.size) }
        rule.onNodeWithContentDescription("Más opciones de Informe").performScrollTo().performClick()
        rule.onNodeWithText("Ver materiales").assertExists().performClick()
    }
    @Test fun aulaScreenDoesNotExposeUnverifiedMoodleTokenOrGoogleRestForms() {
        show { IntegrationsScreen(AppSnapshot(), AulaCalendarUiState(), false, "", { _, _ -> }, {}, {}) }
        rule.onNodeWithText("Aula Virtual UPT").assertExists()
        rule.onNodeWithText("Moodle por token", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Conectar Google Calendar").assertDoesNotExist()
        rule.onNodeWithText("Google Calendar · API REST").assertDoesNotExist()
    }
    @Test fun previousFoldersStillContainTheirNotes() {
        val note = AcademicNote(title = "Apunte anterior", content = "Contenido conservado", folder = "Archivo anterior")
        show { NotesScreen(AppSnapshot(notes = listOf(note), folders = listOf("Archivo anterior")), false, {}, {}, {}) }
        button("Sin clasificar").performScrollTo().performClick()
        button("Carpeta: Archivo anterior").performScrollTo().performClick()
        rule.onNodeWithText("Apunte anterior").assertExists()
    }
}
