package com.tareia.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tareia.app.*
import com.tareia.app.ui.screens.*
import com.tareia.app.ui.theme.TareiaTheme
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/** Datos sintéticos en memoria; ninguna pantalla de este test lee ni guarda el perfil real. */
@RunWith(AndroidJUnit4::class)
class CoursesPlanUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val testName = TestName()
    private fun show(largeText: Boolean = false, content: @Composable () -> Unit) {
        rule.runOnUiThread { rule.activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); rule.activity.setTurnScreenOn(true) }
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, if (largeText) 2f else 1f)) {
                TareiaTheme(darkTheme = false) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
                        Column(Modifier.width(320.dp).fillMaxHeight().padding(12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
                    }
                }
            }
        }
    }
    private fun button(text: String) = rule.onNode(hasText(text) and hasClickAction())
    private fun sample() = AppSnapshot(tasks = (1..13).map { i -> TaskItem(id = "fixture-$i", title = "Actividad %02d".format(i),
        course = if (i % 2 == 0) "Física" else "Matemática", dueDate = LocalDate.now().plusDays(5).toString()) })
    @After fun captureSyntheticScreen() {
        rule.waitForIdle()
        android.os.SystemClock.sleep(600) // Esperar también la animación de la ventana, fuera del reloj Compose.
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: return
        val file = File(instrumentation.targetContext.getExternalFilesDir(null), "ui_${testName.methodName}.png")
        file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
    }
    @Test fun confirmsOneCourseThenDiscardsTheNextWithoutCreatingIt() {
        var courses by mutableStateOf(emptyList<CourseItem>())
        var state by mutableStateOf(CourseImportState(candidates = listOf("Cálculo Integral", "Física General"), reviewing = true))
        show { CoursesScreen(courses, { courses = courses + it; true }, {}, state, false, {}, { state = it }, {}) }
        rule.onNodeWithText("Confirmar curso 1 de 2").assertIsDisplayed()
        button("Crear curso y continuar").performClick()
        rule.onNodeWithText("Confirmar curso 2 de 2").assertIsDisplayed()
        button("Descartar este curso").performClick()
        rule.runOnIdle { assertEquals(1, courses.size); assertEquals(1, state.created); assertEquals(1, state.skipped); assertFalse(state.reviewing) }
    }
    @Test fun courseReviewCanPauseAndResumeWithoutDiscardingNames() {
        var state by mutableStateOf(CourseImportState(candidates = listOf("Física General"), reviewing = true))
        show { CoursesScreen(emptyList(), { true }, {}, state, false, {}, { state = it }, {}) }
        rule.onNode(hasSetTextAction() and hasText("Nombre del curso")).performTextReplacement("Física corregida")
        button("Pausar revisión").performScrollTo().performClick()
        rule.onNodeWithText("Confirmar curso 1 de 1").assertDoesNotExist()
        button("Continuar revisión de cursos").performScrollTo().performClick()
        rule.onNodeWithText("Confirmar curso 1 de 1").assertIsDisplayed()
        rule.onNode(hasSetTextAction() and hasText("Física corregida")).assertExists()
        assertEquals(0, state.index)
    }
    @Test fun duplicateCourseNameShowsErrorAndDoesNotCloseDialog() {
        val existing = CourseItem(name = "Matemática", abbreviation = "MAT")
        var saved = 0
        show { CourseDialog(CourseItem(name = "matematica", abbreviation = "M2"), {}, {
            val error = CourseExtractor.validation(it, listOf(existing)); if (error == null) saved++; error
        }) }
        button("Guardar").performClick()
        rule.onNodeWithText("Ya existe un curso con ese nombre.").assertExists()
        assertEquals(0, saved)
    }
    @Test fun plannerPagesContainFiveFiveAndThreeActivities() {
        show { PlannerScreen(sample(), "") { null } }
        rule.onNodeWithText("Actividad 01").assertExists()
        rule.onNodeWithText("Actividad 06").assertDoesNotExist()
        button("Siguiente").performScrollTo().performClick()
        rule.onNodeWithText("Actividad 01").assertDoesNotExist()
        rule.onNodeWithText("Actividad 06").assertExists()
        rule.onNodeWithText("Actividad 11").assertDoesNotExist()
        button("Siguiente").performScrollTo().performClick()
        rule.onNodeWithText("Actividad 11").assertExists()
        rule.onNodeWithText("Actividad 13").assertExists()
        button("Siguiente").assertIsNotEnabled()
        button("Anterior").performClick()
        rule.onNodeWithText("Actividad 06").assertExists()
    }
    @Test fun changingSearchResetsPaginationAndShowsOnlyMatchingActivity() {
        show { PlannerScreen(sample(), "") { null } }
        button("Siguiente").performScrollTo().performClick()
        rule.onNode(hasSetTextAction() and hasText("Buscar actividad o curso")).performScrollTo().performTextInput("Actividad 07")
        rule.onNode(hasText("Actividad 07") and !hasSetTextAction()).assertExists()
        rule.onNodeWithText("Actividad 06").assertDoesNotExist()
        rule.onNodeWithText("1 / 1").assertExists()
    }
    @Test fun opensPageContainingTaskSelectedFromActivities() {
        show { PlannerScreen(sample(), "fixture-12") { null } }
        rule.onNodeWithText("Actividad 12").assertExists()
        rule.onNodeWithText("Actividad 01").assertDoesNotExist()
        rule.onNodeWithText("Seleccionada: Actividad 12").assertExists()
        button("Generar propuesta").performScrollTo().assertIsEnabled()
    }
    @Test fun audioEntryBelongsToTasksWithLargeText() {
        show(largeText = true) { TasksScreen(sample(), "", { true }, { _, _, _ -> true }, {}, {}, {}, {}, onImport = {}, onAudioReview = {}) }
        button("Audio").performScrollTo().assertIsDisplayed().performClick()
        rule.onNodeWithText("Crear tareas por audio").assertExists()
        button("Dictar actividad").performScrollTo().assertIsDisplayed()
    }
    @Test fun proposalIsStructuredAndNothingIsSavedUntilConfirmation() {
        var confirmed = 0
        show { PlannerScreen(sample().copy(tasks = sample().tasks.take(1)), "") { confirmed++; null } }
        rule.onNode(hasText("Actividad 01") and hasClickAction()).performScrollTo().performClick()
        button("Generar propuesta").performScrollTo().performClick()
        rule.onNodeWithText("Revisar propuesta").assertIsDisplayed()
        rule.onAllNodesWithText("Estudio · 60 minutos").onFirst().assertExists()
        assertEquals(0, confirmed)
        button("Confirmar y guardar planificación").assertIsDisplayed().performClick()
        rule.runOnIdle { assertEquals(1, confirmed) }
        rule.onNodeWithText("Revisar propuesta").assertDoesNotExist()
    }
    @Test fun cancellingProposalDoesNotSaveTaskOrSessions() {
        val task = sample().tasks.first()
        val sessions = TaskPlanner.propose(task, null, emptyList(), emptyList())
        var saved = 0; var dismissed = false
        show { PlanProposalDialog(PlanPreview(task, sessions, false, true), { dismissed = true }, {}, { saved++; null }) }
        button("Cancelar propuesta").performClick()
        assertTrue(dismissed); assertEquals(0, saved)
    }
    @Test fun writtenVoiceDraftIsReviewedFromTasksWithoutCreatingSessions() {
        var reviewed = ""
        show { TasksScreen(sample(), "", { true }, { _, _, _ -> true }, {}, {}, {}, {}, onAudioReview = { reviewed = it }) }
        button("Audio").performScrollTo().performClick()
        rule.onNode(hasSetTextAction() and hasText("Texto dictado o escrito")).performScrollTo().performTextInput("Entregar informe de Matemática el 2030-01-01")
        button("Revisar tareas dictadas").performScrollTo().performClick()
        rule.runOnIdle { assertTrue(reviewed.contains("informe")) }
    }
    @Test fun ocrRomanSymbolsCanBeCorrectedBeforeCreatingTwoDistinctCourses() {
        var courses by mutableStateOf(emptyList<CourseItem>())
        var state by mutableStateOf(CourseImportState(candidates = listOf("Programacion |", "Programacion ||"), reviewing = true))
        show { CoursesScreen(courses, { courses = courses + it; true }, {}, state, false, {}, { state = it }, {}) }
        rule.onNodeWithText("Revisa las barras", substring = true).assertExists()
        rule.onNode(hasSetTextAction() and hasText("Nombre del curso")).performTextReplacement("Programación I")
        button("Crear curso y continuar").performClick()
        rule.onNode(hasSetTextAction() and hasText("Nombre del curso")).performTextReplacement("Programación II")
        button("Crear curso y continuar").performClick()
        rule.runOnIdle { assertEquals(listOf("Programación I", "Programación II"), courses.map { it.name }); assertEquals(2, state.created) }
    }
}
