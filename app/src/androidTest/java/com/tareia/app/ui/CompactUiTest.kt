package com.tareia.app.ui

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tareia.app.*
import com.tareia.app.ui.components.*
import com.tareia.app.ui.screens.*
import com.tareia.app.ui.theme.TareiaTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class CompactUiTest {
    @get:Rule val rule=createAndroidComposeRule<ComponentActivity>()
    private fun show(content: @Composable () -> Unit) {
        rule.runOnUiThread {rule.activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);rule.activity.setTurnScreenOn(true)}
        rule.setContent {TareiaTheme(false) {Surface {Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {content()}}}}
    }
    private fun button(text: String)=rule.onNode(hasText(text) and hasClickAction())
    private val course=CourseItem(id="c",name="Matemática",abbreviation="MAT")
    @Test fun taskShowsTitleDeadlineAndSingleBadgeWithoutCourseParagraph() {
        show {TaskCard(TaskItem(title="Derivadas parciales",course=course.name,dueDate=LocalDate.now().toString()),listOf(course))}
        rule.onNodeWithText(course.name).assertDoesNotExist()
        rule.onNodeWithText("Hoy").assertExists()
        rule.onNodeWithText("Vence hoy").assertExists()
        rule.onNodeWithText("Derivadas parciales").assertExists()
    }
    @Test fun dashboardAlwaysShowsPanoramaWithoutUpcomingTaskList() {
        show {DashboardScreen(AppSnapshot(courses=listOf(course)))}
        rule.onNodeWithText("Panorama académico").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Tus cursos").assertExists()
        rule.onNodeWithText("Ver panorama académico").assertDoesNotExist()
        rule.onNodeWithText("Próximos vencimientos").assertDoesNotExist()
    }
    @Test fun importingCoursesOpensOnlyPhotoAndDocumentChoices() {
        show {CoursesScreen(listOf(course),{true},{},CourseImportState(),false,{},{},{})}
        button("Tomar foto").assertDoesNotExist()
        button("Importar cursos").performClick()
        button("Tomar foto").assertExists()
        button("Elegir documento o imagen").assertExists()
        rule.onNodeWithText("Lectura local",substring=true).assertDoesNotExist()
    }
    @Test fun courseTileOpensDetailsAndAllowsEditing() {
        var courses by mutableStateOf(listOf(course))
        show {CoursesScreen(courses,{next->courses=listOf(next);true},{},CourseImportState(),false,{},{},{})}
        rule.onNodeWithText("Prioridad: 3/5").assertDoesNotExist()
        rule.onNodeWithContentDescription("Curso 1, Matemática, 0 pendientes").performScrollTo().performClick()
        rule.onNodeWithText("Prioridad: 3/5").assertExists()
        button("Editar").performClick()
        rule.onNode(hasSetTextAction() and hasText("Nombre del curso")).performTextReplacement("Álgebra")
        button("Guardar").performClick()
        rule.runOnIdle {assertEquals("Álgebra",courses.single().name)}
    }
}
