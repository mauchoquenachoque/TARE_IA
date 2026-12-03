package com.tareia.app.ui
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.tareia.app.ReminderOptions
import com.tareia.app.ui.components.ReminderControls
import com.tareia.app.ui.theme.TareiaTheme
import org.junit.*
import org.junit.Assert.*
class ReminderControlsUiTest {
 @get:Rule val rule=createAndroidComposeRule<ComponentActivity>()
 @Test fun validatesClockAndSavesSelectedReminderTime() {
  var saved: ReminderOptions?=null
  rule.setContent {TareiaTheme(false) {Surface {Column(Modifier.fillMaxSize()) {ReminderControls(ReminderOptions(),false) {saved=it}}}}}
  rule.onNodeWithText("Hora del aviso (HH:mm)").performTextReplacement("25:00")
  rule.onNodeWithText("Guardar avisos").performClick()
  rule.onNodeWithText("Usa HH:mm, por ejemplo 09:00.").assertExists()
  rule.runOnIdle {assertNull(saved)}
  rule.onNodeWithText("Hora del aviso (HH:mm)").performTextReplacement("08:15")
  rule.onNodeWithText("Guardar avisos").performClick()
  rule.runOnIdle {assertEquals(ReminderOptions(true,495,true),saved)}
 }
}
