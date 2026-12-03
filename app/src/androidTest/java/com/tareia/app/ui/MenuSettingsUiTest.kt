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
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tareia.app.*
import com.tareia.app.ui.navigation.Destino
import com.tareia.app.ui.screens.*
import com.tareia.app.ui.theme.TareiaTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MenuSettingsUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private fun show(content: @Composable () -> Unit) {
        rule.runOnUiThread { rule.activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); rule.activity.setTurnScreenOn(true) }
        rule.setContent { TareiaTheme { Surface { Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())) { content() } } } }
    }
    private fun button(text: String) = rule.onNode(hasText(text) and hasClickAction())
    @Test fun moreKeepsQuickAccessAndReportWithoutTechnicalDuplicates() {
        var selected: Destino? = null
        show { MoreScreen { selected = it } }
        rule.onNodeWithText("Sin clasificar").assertExists(); rule.onNodeWithText("Reporte").assertExists()
        listOf("IA", "Google Calendar", "Perfil", "Permisos").forEach { rule.onNodeWithText(it).assertDoesNotExist() }
        button("Ajustes").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(Destino.Ajustes, selected) }
    }
    @Test fun settingsOpensProfileAndPermissionsAsSeparateChildren() {
        var selected: Destino? = null
        show { SettingsScreen { selected = it } }
        button("Perfil").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(Destino.Perfil, selected) }
        button("Permisos").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(Destino.Permisos, selected) }
    }
    @Test fun availabilityIsOpenedFromMoreTools() {
        var selected: Destino? = null
        show { MoreScreen { selected = it } }
        button("Disponibilidad de estudio").performScrollTo().assertIsDisplayed().performClick()
        rule.runOnIdle { assertEquals(Destino.Horario, selected) }
    }
    @Test fun planDoesNotDuplicateAvailabilityAccess() {
        show { PlannerScreen(AppSnapshot(), "") { null } }
        rule.onNodeWithText("Disponibilidad de estudio").assertDoesNotExist()
    }
    @Test fun renamedAvailabilityKeepsAddingAndRemovingBlocks() {
        var blocks by mutableStateOf(emptyList<StudyBlock>())
        show { ScheduleScreen(blocks, { blocks = blocks + it; true }, { block -> blocks = blocks.filterNot { it.id == block.id } }) }
        rule.onNodeWithText("Disponibilidad de estudio").assertExists()
        button("Agregar bloque disponible").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(1, blocks.size) }
        button("Eliminar").performScrollTo().performClick()
        rule.runOnIdle { assertTrue(blocks.isEmpty()) }
    }
    @Test fun widgetManualEntryOpensTaskEditor() {
        show { TasksScreen(AppSnapshot(), "", { true }, { _, _, _ -> true }, {}, {}, {}, {}, initialMode="manual", entryToken="manual-test") }
        rule.onNodeWithText("Título").assertExists()
    }
    @Test fun widgetAudioEntryOpensReviewableVoiceForm() {
        show { TasksScreen(AppSnapshot(), "", { true }, { _, _, _ -> true }, {}, {}, {}, {}, initialMode="audio", entryToken="audio-test") }
        rule.onNodeWithText("Texto dictado o escrito").assertExists()
    }
}
