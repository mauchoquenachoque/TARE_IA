package com.tareia.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tareia.app.*
import com.tareia.app.ui.components.*
import com.tareia.app.ui.screens.*
import com.tareia.app.ui.theme.TareiaTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PinAulaUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private fun show(scroll: Boolean = true, content: @Composable () -> Unit) = rule.setContent { TareiaTheme {
        Column(Modifier.fillMaxSize().safeDrawingPadding().then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)) { content() }
    } }
    private fun button(text: String) = rule.onNode(hasText(text) and hasClickAction())
    @Test fun loginOffersPinAndSelectsItsOwnProfile() {
        var selected = ""
        show(scroll = false) { AuthScreen(UserProfile(), {}, { false }, {}, false, "", profiles = listOf(
            LocalProfileEntry("a", "Perfil A", "a@example.invalid", true), LocalProfileEntry("b", "Perfil B", "b@example.invalid", true)),
            onProfileLogin = { owner, _ -> selected = owner; true }) }
        button("Acceder con PIN").performScrollTo().performClick()
        button("Perfil B · b@example.invalid").performScrollTo().performClick()
        rule.onNodeWithText("PIN del perfil seleccionado").performScrollTo().performTextInput("fixture-pin")
        button("Desbloquear perfil").performScrollTo().performClick()
        rule.runOnIdle { assertEquals("b", selected) }
    }
    @Test fun mismatchedPinCannotBeSavedAndCancelDoesNotWrite() {
        var saves = 0; var dismissed = false
        show { LocalPinDialog(false, "fixture@example.invalid", { dismissed = true }, { _, _ -> saves++; null }) }
        rule.onNodeWithText("Nuevo PIN (mínimo 6 caracteres)").performTextInput("fixture-one")
        rule.onNodeWithText("Confirmar PIN").performTextInput("fixture-two")
        button("Guardar PIN").performClick()
        rule.onNodeWithText("Los PIN no coinciden.").assertIsDisplayed()
        button("Cancelar").performClick()
        rule.runOnIdle { assertEquals(0, saves); assertTrue(dismissed) }
    }
    @Test fun profileShowsPinSetupAndPreservesEmailIdentity() {
        var saved = false
        show { ProfileScreen(UserProfile(name = "Fixture", email = "fixture@example.invalid"), { saved = true }, lockEmail = true) }
        button("Configurar PIN").performScrollTo().performClick()
        rule.onNodeWithText("Configurar PIN local").assertIsDisplayed()
        button("Cancelar").performClick()
        rule.runOnIdle { assertFalse(saved) }
    }
    @Test fun aulaReviewLinksAnExistingCourseWithoutDuplicatingTasks() {
        val course = CourseItem(id = "c", name = "Física General", abbreviation = "FIS")
        var state by mutableStateOf(AppSnapshot(courses = listOf(course), tasks = listOf(TaskItem(id = "t", title = "Entrega", dueDate = "2030-01-01", aulaFeedId = "f", aulaCourseCategories = listOf("Nombre remoto")))))
        show { AulaCourseReviewDialog(state.tasks, state.courses, {}, { group, c -> state = AulaCourseResolver.apply(state, group, c); null }) }
        button("Nombre remoto · 1 actividad(es)").performScrollTo().performClick()
        button("Vincular a Física General (FIS)").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(1, state.tasks.size); assertEquals(1, state.courses.size); assertEquals(course.name, state.tasks.single().course) }
    }
}
