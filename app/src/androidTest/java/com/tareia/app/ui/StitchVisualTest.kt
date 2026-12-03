package com.tareia.app.ui

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tareia.app.*
import com.tareia.app.ui.components.*
import com.tareia.app.ui.navigation.Destino
import com.tareia.app.ui.screens.*
import com.tareia.app.ui.theme.TareiaTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class StitchVisualTest {
    @get:Rule val rule=createAndroidComposeRule<ComponentActivity>()
    private fun sample(): AppSnapshot {
        val courses=listOf(CourseItem(id="c1",name="Cálculo II",abbreviation="CAL"),CourseItem(id="c2",name="Algoritmos",abbreviation="ALG"),CourseItem(id="c3",name="Física II",abbreviation="FIS"),CourseItem(id="c4",name="Arquitectura",abbreviation="ARQ"))
        val tasks=(0..9).map {TaskItem(id="t$it",title=listOf("Derivadas parciales","Laboratorio de grafos","Informe de ondas","Lectura de memoria caché")[it%4],course=courses[it%4].name,dueDate=LocalDate.now().plusDays(it.toLong()).toString(),status=if(it>=4) "Completada" else if(it==1) "Pendiente de validar" else "Pendiente")}
        return AppSnapshot(profile=UserProfile(name="Valeria Mendoza",email="valeria@example.invalid"),courses=courses,tasks=tasks,
            sessions=listOf(StudySession(taskId="t0",title="Derivadas parciales",date=LocalDate.now().plusDays(1).toString(),startMinute=1020,durationMinutes=75)),
            notes=listOf(AcademicNote(title="Formulario de integrales",content="Apunte de demostración",courseId="c1",source="PDF"),AcademicNote(title="Resumen de grafos",content="Contenido de demostración",courseId="c2",source="Texto")),schedule=listOf(StudyBlock(dayOfWeek=2,startMinute=1080,endMinute=1200)))
    }
    private fun show(content: @Composable () -> Unit) {
        rule.runOnUiThread {rule.activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);rule.activity.setTurnScreenOn(true)}
        rule.setContent {TareiaTheme(false) {Surface {Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp)) {content()}}}}
    }
    private fun captures(dark: Boolean) {
        var page by mutableStateOf("inicio")
        val data=sample()
        rule.runOnUiThread {rule.activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);rule.activity.setTurnScreenOn(true)}
        rule.setContent {
            val density=LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density,if(dark) 1.3f else 1f)) {
                TareiaTheme(dark) {
                    Surface(Modifier.fillMaxSize()) {
                        Column(Modifier.fillMaxSize().safeDrawingPadding(),horizontalAlignment=Alignment.CenterHorizontally) {
                            Column(Modifier.widthIn(max=if(dark)320.dp else 412.dp).weight(1f)) {
                                Text("T·  TARE·IA",Modifier.padding(16.dp),style=MaterialTheme.typography.titleLarge)
                                key(page) {
                                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                                        when(page) {
                                            "inicio" -> DashboardScreen(data)
                                            "tareas" -> TasksScreen(data,"",{true},{_,_,_->true},{},{},{},{})
                                            "materiales" -> NotesScreen(data,false,{},{},{})
                                            "plan" -> PlannerScreen(data,"") {null}
                                            "mas" -> MoreScreen {}
                                            "cursos" -> CoursesScreen(data.courses,{true},{},CourseImportState(),false,{},{},{})
                                            "disponibilidad" -> ScheduleScreen(data.schedule,{true},{})
                                            "ajustes" -> SettingsScreen {}
                                            "perfil" -> ProfileScreen(data.profile,{})
                                            "reporte" -> ReportScreen(data.tasks)
                                            "papelera" -> TrashScreen(emptyList(),{},{})
                                            "aula" -> IntegrationsScreen(data,AulaCalendarUiState(),false,"",{_,_->},{},{})
                                            "audio" -> VoiceTaskCard {}
                                            "importar" -> ImportScreen(data,ImportWorkspace(),false,{},{},{},{},{},{},{},{})
                                        }
                                    }
                                }
                            }
                            NavigationBar {
                                Destino.principales.forEach {destination->NavigationBarItem(selected=page==destination.name.lowercase(),onClick={},icon={Icon(destination.icono,null)},label=if(dark) null else ({Text(destination.etiqueta,style=MaterialTheme.typography.labelSmall,maxLines=1)}))}
                            }
                        }
                    }
                }
            }
        }
        val dir=File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null),"stitch-previews").apply {mkdirs()}
        listOf("inicio","tareas","materiales","plan","mas","cursos","disponibilidad","ajustes","perfil","reporte","papelera","aula","audio","importar").forEach {name->
            rule.runOnIdle {page=name};rule.waitForIdle()
            val bitmap=rule.onRoot().captureToImage().asAndroidBitmap()
            File(dir,"${name}_${if(dark) "oscuro_130" else "claro"}.png").outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
            assertTrue(bitmap.width>0)
        }
    }
    @Test fun captureFourteenScreensInLightTheme() {captures(false)}
    @Test fun captureFourteenScreensNarrowDarkWithLargeText() {captures(true)}
    @Test fun dashboardCaptureActionsUseExistingRoutes() {
        var manual=0;var audio=0;var imported=0
        show {DashboardScreen(sample(),onManual={manual++},onAudio={audio++},onImport={imported++})}
        rule.onNode(hasText("Manual") and hasClickAction()).performScrollTo().performClick()
        rule.onNode(hasText("Audio") and hasClickAction()).performClick()
        rule.onNode(hasText("Importar") and hasClickAction()).performClick()
        rule.runOnIdle {assertEquals(1,manual);assertEquals(1,audio);assertEquals(1,imported)}
    }
    @Test fun taskMenuKeepsAllSecondaryActions() {
        var edited=0;var deleted=0;var synced=0;var planned=0
        show {TaskCard(sample().tasks.first(),onEdit={edited++},onDelete={deleted++},onSync={synced++},onPlan={planned++})}
        listOf("Editar","Planificar","Calendario","Eliminar").forEach {label->
            rule.onNodeWithContentDescription("Más opciones de Derivadas parciales").performClick()
            rule.onNodeWithText(label).performClick()
        }
        rule.runOnIdle {assertEquals(1,edited);assertEquals(1,deleted);assertEquals(1,synced);assertEquals(1,planned)}
    }
    @Test fun materialsRecentNoteOpensEditableContent() {
        show {NotesScreen(sample(),false,{},{},{})}
        rule.onNode(hasText("Formulario de integrales") and hasClickAction()).performScrollTo().performClick()
        rule.onNodeWithText("Apunte").assertExists()
        rule.onNode(hasText("Apunte de demostración") and hasSetTextAction()).assertExists()
    }
    @Test fun themePreferencePersistsAndChangesTheComposition() {
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        val prefix="audit_stitch_theme_"+System.nanoTime()
        val isolated=object : android.content.ContextWrapper(base) {
            override fun getSharedPreferences(name: String, mode: Int): android.content.SharedPreferences = base.getSharedPreferences(prefix+name,mode)
        }
        try {
            com.tareia.app.ui.theme.changeAppearance(isolated,true)
            assertEquals("dark",isolated.getSharedPreferences("tareia_appearance",0).getString("mode",""))
            rule.runOnUiThread {rule.activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)}
            rule.setContent {CompositionLocalProvider(LocalContext provides isolated) {TareiaTheme {Text(if(MaterialTheme.colorScheme.background.luminance()<.5f) "Oscuro" else "Claro")}}}
            rule.onNodeWithText("Oscuro").assertExists()
            rule.runOnIdle {com.tareia.app.ui.theme.changeAppearance(isolated,false)}
            rule.onNodeWithText("Claro").assertExists()
        } finally {isolated.getSharedPreferences("tareia_appearance",0).edit().clear().commit()}
    }
}
