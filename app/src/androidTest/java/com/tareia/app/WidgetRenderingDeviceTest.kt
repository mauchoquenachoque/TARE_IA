package com.tareia.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class WidgetRenderingDeviceTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private fun sample() = AppSnapshot(profile=UserProfile(name="Perfil de prueba"), tasks=listOf(
        TaskItem(id="a",title="Preparar exposición",course="Matemática",dueDate="2030-01-02"),
        TaskItem(id="b",title="Revisar capítulo",course="Física",dueDate="2030-01-03"),
        TaskItem(id="c",title="Resolver ejercicios",course="Programación",dueDate="2030-01-04",status="Completada")),
        sessions=listOf(StudySession(taskId="a",title="Preparar exposición",date="2030-01-01",startMinute=1080)))
    private fun render(kind: WidgetKind, details: Boolean=true, data: AppSnapshot?=sample(), night: Boolean=false, scale: Float=1f, widthDp: Int=300, heightDp: Int?=null): View {
        var result: View? = null
        instrumentation.runOnMainSync {
            val config=Configuration(context.resources.configuration).apply { uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or if(night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO; fontScale=scale }
            val themed=ContextThemeWrapper(context.createConfigurationContext(config),android.R.style.Theme_Material_Light_NoActionBar)
            val availableHeight=heightDp ?: when(kind) { WidgetKind.PENDING -> 360; WidgetKind.CAPTURE -> 350; else -> 300 }
            val view=WidgetUpdater.views(themed,91006,kind,details,data,heightDp=availableHeight).apply(themed,null)
            val width=(widthDp*themed.resources.displayMetrics.density).toInt()
            val height=(availableHeight*themed.resources.displayMetrics.density).toInt()
            view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY))
            view.layout(0,0,width,view.measuredHeight)
            fun checkBounds(child: View, top: Int=0) {
                if (child.visibility != View.VISIBLE) return
                assertTrue("${kind.name}: control fuera del widget", top+child.bottom <= height)
                if (child is android.view.ViewGroup) for(i in 0 until child.childCount) checkBounds(child.getChildAt(i),top+child.top)
            }
            checkBounds(view)
            val bitmap=Bitmap.createBitmap(width,view.measuredHeight,Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val dir=File(context.getExternalFilesDir(null),"widget-previews").apply { mkdirs() }
            File(dir,"${kind.name}_${night}_${scale}_${widthDp}_${availableHeight}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
            result=view
        }
        return result!!
    }
    @Test fun compactProgressAndPendingExposeCurrentDesign() {
        assertTrue(render(WidgetKind.PROGRESS,widthDp=120,heightDp=110).findViewById<View>(R.id.widget_mascot).visibility==View.VISIBLE)
        val pending=render(WidgetKind.PENDING,widthDp=180,heightDp=120)
        assertEquals(View.VISIBLE,pending.findViewById<View>(R.id.widget_complete1).visibility)
        assertEquals(View.GONE,render(WidgetKind.PENDING,details=false,widthDp=180,heightDp=120).findViewById<View>(R.id.widget_complete1).visibility)
    }
    @Test fun completionRejectsChangedCompletedAndCancelledTasks() {
        val task=TaskItem(id="test",title="Estudiar",dueDate="2030-01-01")
        val revision=WidgetCompletion.revision(task)
        assertTrue(WidgetCompletion.eligible(task,revision))
        assertFalse(WidgetCompletion.eligible(task.copy(status="Completada"),revision))
        assertFalse(WidgetCompletion.eligible(task.copy(title="Otra"),revision))
        assertFalse(WidgetCompletion.eligible(task.copy(status="Cancelada"),revision))
        assertFalse(WidgetCompletion.eligible(null,revision))
        assertFalse(WidgetCompletion.complete(context,-1,task.id,revision,"unknown"))
    }
    @Test fun pendingShowsCourseAndDueDateAndHidesCompleted() {
        val view=render(WidgetKind.PENDING)
        assertTrue(view.findViewById<TextView>(R.id.widget_row1).text.contains("Preparar exposición"))
        assertTrue(view.findViewById<TextView>(R.id.widget_summary).text.contains("2 pendientes"))
    }
    @Test fun privacyMasksTitlesAndSignedOutHidesCounts() {
        val masked=render(WidgetKind.PENDING,details=false)
        assertTrue(masked.findViewById<TextView>(R.id.widget_row1).text.contains("Títulos ocultos"))
        val locked=render(WidgetKind.PROGRESS,data=null)
        assertEquals("Entrar",locked.findViewById<TextView>(R.id.widget_summary).text)
        assertEquals(View.GONE,locked.findViewById<View>(R.id.widget_progress).visibility)
    }
    @Test fun captureOffersAllThreeMethodsWithTouchTargets() {
        val view=render(WidgetKind.CAPTURE)
        listOf(R.id.widget_action1,R.id.widget_action2,R.id.widget_action3).forEach { assertEquals(View.VISIBLE,view.findViewById<View>(it).visibility);assertTrue(view.findViewById<View>(it).height>=48*context.resources.displayMetrics.density) }
    }
    @Test fun nextAndProgressRenderWithRealDataCalculations() {
        assertTrue(render(WidgetKind.NEXT).findViewById<TextView>(R.id.widget_summary).text.contains("18:00"))
        assertTrue(render(WidgetKind.PROGRESS).findViewById<TextView>(R.id.widget_summary).text.contains("33%"))
    }
    @Test fun darkModeAndLargeTextInflateForAllFourWidgets() { WidgetKind.entries.forEach { assertTrue(render(it,night=true,scale=1.3f).height>0) } }
    @Test fun providerMetadataRegistersFourConfigurableWidgets() {
        val providers=AppWidgetManager.getInstance(context).installedProviders.filter { it.provider.packageName==context.packageName }
        WidgetUpdater.providers.forEach { provider -> val info=providers.single { it.provider.className==provider.name };assertNotNull(info.configure);assertTrue(info.previewImage!=0);assertEquals(1800000,info.updatePeriodMillis);assertTrue(info.minResizeHeight < 180*context.resources.displayMetrics.density) }
    }
    @Test fun intentsRejectUnknownActionsAndKeepButtonsDistinct() {
        assertNull(WidgetIntents.parse(Intent().setAction("bad")))
        assertNull(WidgetIntents.parse(Intent().setAction(WidgetIntents.ACTION).putExtra("widget_route","delete")))
        assertNotEquals(WidgetIntents.pending(context,91006,"manual"),WidgetIntents.pending(context,91006,"audio"))
        assertNotEquals(WidgetIntents.pending(context,91006,"manual"),WidgetIntents.pending(context,91007,"manual"))
    }
    @Test fun widgetBindingsAreEncryptedAndIndependentPerInstance() {
        val name="audit_widget_bindings_"+System.nanoTime()
        val isolated=object : android.content.ContextWrapper(context) {
            override fun getSharedPreferences(file: String, mode: Int): android.content.SharedPreferences = context.getSharedPreferences(name+file,mode)
        }
        try {
            WidgetBindings.save(isolated,10001,WidgetBinding("a@example.invalid",false))
            WidgetBindings.save(isolated,10002,WidgetBinding("b@example.invalid",true))
            assertEquals("a@example.invalid",WidgetBindings.load(isolated,10001)?.owner)
            assertEquals("b@example.invalid",WidgetBindings.load(isolated,10002)?.owner)
            val stored=isolated.getSharedPreferences("tareia_widgets",0).all.values.joinToString()
            assertFalse(stored.contains("example.invalid"))
            WidgetBindings.delete(isolated,10001)
            assertNull(WidgetBindings.load(isolated,10001))
            assertNotNull(WidgetBindings.load(isolated,10002))
        } finally { isolated.getSharedPreferences("tareia_widgets",0).edit().clear().commit() }
    }
    @Test fun compactWidgetsFitSmallScreensAndLargeFonts() {
        WidgetKind.entries.forEach { kind ->
            listOf(160,180,240).forEach { width ->
                listOf(1f,1.3f).forEach { scale ->
                    val view=render(kind,scale=scale,widthDp=width,heightDp=120)
                    if(kind!=WidgetKind.PROGRESS) assertEquals(View.GONE,view.findViewById<View>(R.id.widget_profile).visibility)
                    if(kind==WidgetKind.CAPTURE) assertEquals(View.VISIBLE,view.findViewById<View>(R.id.widget_actions).visibility)
                }
            }
        }
    }
}

