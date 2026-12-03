package com.tareia.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tareia.app.AulaCalendarUiState
import com.tareia.app.ui.screens.AulaCalendarCard
import com.tareia.app.ui.theme.TareiaTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AulaCalendarUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val fixture = "https://example.test/calendar/export_execute.php?userid=1&authtoken=fixture"
    private fun field() = rule.onNode(hasSetTextAction() and hasText("URL privada del calendario HTTPS"))
    private fun button(label: String) = rule.onNode(hasText(label) and hasClickAction())
    @Test fun invalidUrlDoesNotConnect() {
        var calls = 0
        rule.setContent { TareiaTheme { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { AulaCalendarCard(AulaCalendarUiState(), false, "", { _, _ -> calls++ }, {}, {}) } } }
        field().performTextInput("http://example.test/incorrecto")
        button("Conectar calendario del aula").performScrollTo().performClick()
        rule.onNodeWithText("Pega un enlace", substring = true).assertExists()
        assertEquals(0, calls)
    }
    @Test fun cancellationDoesNotStartSubscriptionAndConfirmationDoes() {
        var calls = 0
        rule.setContent { TareiaTheme { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { AulaCalendarCard(AulaCalendarUiState(), false, "", { url, done -> assertEquals(fixture, url); calls++; done() }, {}, {}) } } }
        field().performTextInput(fixture)
        button("Conectar calendario del aula").performScrollTo().performClick()
        button("Cancelar").performClick(); assertEquals(0, calls)
        button("Conectar calendario del aula").performScrollTo().performClick()
        button("Conectar e importar").performClick(); assertEquals(1, calls)
        field().assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
    }
    @Test fun disconnectRequiresConfirmation() {
        var calls = 0
        rule.setContent { TareiaTheme { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { AulaCalendarCard(AulaCalendarUiState(true, "example.test"), false, "", { _, _ -> }, {}, { calls++ }) } } }
        button("Desconectar calendario del aula").performScrollTo().performClick()
        button("Cancelar").performClick(); assertEquals(0, calls)
        button("Desconectar calendario del aula").performScrollTo().performClick()
        button("Desconectar").performClick(); assertEquals(1, calls)
    }
    @Test fun connectRemainsReachableWithLargeTextOnCompactViewport() {
        rule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 2f)) {
                TareiaTheme { Column(Modifier.requiredSize(320.dp, 568.dp).verticalScroll(rememberScrollState())) { AulaCalendarCard(AulaCalendarUiState(), false, "", { _, _ -> }, {}, {}) } }
            }
        }
        field().performScrollTo().performTextInput(fixture)
        button("Conectar calendario del aula").performScrollTo().assertIsDisplayed()
    }
}
