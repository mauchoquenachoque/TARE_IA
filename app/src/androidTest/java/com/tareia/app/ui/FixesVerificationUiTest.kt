package com.tareia.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tareia.app.*
import com.tareia.app.ui.screens.*
import com.tareia.app.ui.theme.TareiaTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class FixesVerificationUiTest {

    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun taskEditorDisplaysDuplicateErrorInsideDialog() {
        val due = LocalDate.now().plusDays(7).toString()
        val existing = TaskItem(id = "t1", title = "Informe", course = "", dueDate = due)
        val snapshot = AppSnapshot(tasks = listOf(existing))
        rule.setContent {
            TareiaTheme {
                Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())) {
                    TasksScreen(
                        data = snapshot,
                        message = "",
                        onAdd = { candidate ->
                            snapshot.tasks.none {
                                it.title.equals(candidate.title, true) && it.course.equals(candidate.course, true) && it.dueDate == candidate.dueDate
                            }
                        },
                        onEdit = { _, _, _ -> true },
                        onDelete = {},
                        onToggle = {},
                        onSync = {},
                        onPlan = {}
                    )
                }
            }
        }
        rule.onNodeWithText("Manual").performClick()
        rule.onNodeWithText("Título").performTextInput("Informe")
        rule.onNodeWithText("Guardar").performClick()
        rule.onNodeWithText("Ya existe una actividad con el mismo título, curso y fecha.").assertIsDisplayed()
    }

    @Test
    fun taskEditorShowsErrorInsideDialogWhenSaveReturnsFalse() {
        rule.setContent {
            TareiaTheme {
                TaskEditorDialog(
                    task = null,
                    courses = emptyList(),
                    onDismiss = {},
                    onSave = { _, _ -> "Ya existe una actividad con el mismo título, curso y fecha." }
                )
            }
        }
        rule.onNodeWithText("Título").performTextInput("Actividad repetida")
        rule.onNodeWithText("Guardar").performClick()
        rule.onNodeWithText("Ya existe una actividad con el mismo título, curso y fecha.").assertIsDisplayed()
    }

    @Test
    fun trashPurgeRequiresExplicitConfirmationDialog() {
        val entry = TrashEntry(id = "tr1", type = "task", label = "Tarea archivada", payload = "{}")
        var trash by mutableStateOf(listOf(entry))
        rule.setContent {
            TareiaTheme {
                Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())) {
                    TrashScreen(
                        trash = trash,
                        onRestore = {},
                        onPurge = { item -> trash = trash.filterNot { it.id == item.id } }
                    )
                }
            }
        }
        rule.onNodeWithText("Eliminar definitivamente").performClick()
        rule.onNodeWithText("¿Eliminar definitivamente?").assertIsDisplayed()
        rule.onNodeWithText("Cancelar").performClick()
        rule.runOnIdle { assertEquals(1, trash.size) }

        rule.onNodeWithText("Eliminar definitivamente").performClick()
        rule.onNodeWithText("Eliminar").performClick()
        rule.runOnIdle { assertTrue(trash.isEmpty()) }
    }

    @Test
    fun noteDialogUpdatesContentWhenSwitchingSelectedNote() {
        val note1 = AcademicNote(id = "n1", title = "Nota Uno", content = "Contenido uno")
        val note2 = AcademicNote(id = "n2", title = "Nota Dos", content = "Contenido dos")
        var active by mutableStateOf(note1)
        rule.setContent {
            TareiaTheme {
                NoteDialog(note = active, data = AppSnapshot(), onDismiss = {}, onSave = {})
            }
        }
        rule.onNodeWithText("Nota Uno").assertIsDisplayed()
        rule.runOnIdle { active = note2 }
        rule.onNodeWithText("Nota Dos").assertIsDisplayed()
        rule.onNodeWithText("Contenido dos").assertIsDisplayed()
    }
}
