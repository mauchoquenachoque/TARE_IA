package com.tareia.app

import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import org.json.JSONObject
import java.util.concurrent.Executors

internal enum class WidgetKind(val title: String) {
    PENDING("Tareas pendientes"), CAPTURE("Registrar tarea"), NEXT("Próxima sesión de estudio"), PROGRESS("Progreso de tareas")
}
internal data class WidgetBinding(val owner: String, val details: Boolean)
internal object WidgetBindings {
    private const val PREF = "tareia_widgets"
    fun load(context: Context, id: Int): WidgetBinding? = runCatching {
        val obj = JSONObject(SecureTokenStore.readProtected(context, PREF, id.toString()))
        WidgetBinding(obj.getString("owner"), obj.optBoolean("details"))
    }.getOrNull()
    fun save(context: Context, id: Int, binding: WidgetBinding) {
        SecureTokenStore.writeProtected(context, PREF, id.toString(), JSONObject().put("owner", binding.owner).put("details", binding.details).toString())
        check(context.getSharedPreferences(PREF, 0).edit().commit())
    }
    fun delete(context: Context, id: Int) { context.getSharedPreferences(PREF, 0).edit().remove(id.toString()).apply() }
}
internal data class WidgetRequest(val id: Int, val route: String, val token: String)
internal object WidgetIntents {
    const val ACTION = "com.tareia.app.OPEN_WIDGET"
    val routes = setOf("tasks", "manual", "audio", "import", "plan")
    fun parse(intent: Intent?): WidgetRequest? {
        if (intent?.action != ACTION) return null
        val route = intent.getStringExtra("widget_route") ?: return null
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1)
        return if (id > 0 && route in routes) WidgetRequest(id, route, java.util.UUID.randomUUID().toString()) else null
    }
    fun pending(context: Context, id: Int, route: String): PendingIntent = PendingIntent.getActivity(context, "$id:$route".hashCode(),
        Intent(context, MainActivity::class.java).setAction(ACTION)
            .setData(Uri.parse("tareia-widget://open/$id/$route"))
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra("widget_route", route)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}
internal object WidgetUpdater {
    private val executor = Executors.newSingleThreadExecutor()
    val providers = listOf(PendingTasksWidget::class.java, RegisterTaskWidget::class.java, NextSessionWidget::class.java, TaskProgressWidget::class.java)
    fun kind(context: Context, id: Int): WidgetKind? {
        val name = AppWidgetManager.getInstance(context).getAppWidgetInfo(id)?.provider?.className
        return when (name) {
            PendingTasksWidget::class.java.name -> WidgetKind.PENDING
            RegisterTaskWidget::class.java.name -> WidgetKind.CAPTURE
            NextSessionWidget::class.java.name -> WidgetKind.NEXT
            TaskProgressWidget::class.java.name -> WidgetKind.PROGRESS
            else -> null
        }
    }
    fun request(context: Context) {
        val app = context.applicationContext
        executor.execute { runCatching { updateAll(app) } }
    }
    fun updateAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        WidgetPreviews.publish(context,manager)
        providers.flatMap { manager.getAppWidgetIds(ComponentName(context, it)).toList() }.forEach { id ->
            val kind = kind(context, id) ?: return@forEach
            val binding = WidgetBindings.load(context, id)
            val allowed = binding != null && WidgetSummary.mayShow(binding.owner, AccountStorage.active(context), AccountStorage.notificationsAllowed(AccountStorage.bound(context, binding.owner)))
            val data = if (allowed) AppStore.load(AccountStorage.bound(context, binding.owner)) else null
            val height = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 360)
            val mode=context.getSharedPreferences("tareia_appearance",0).getString("mode","system")
            val config=android.content.res.Configuration(context.resources.configuration)
            if(mode!="system") config.uiMode=(config.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK.inv()) or if(mode=="dark") android.content.res.Configuration.UI_MODE_NIGHT_YES else android.content.res.Configuration.UI_MODE_NIGHT_NO
            manager.updateAppWidget(id, views(context.createConfigurationContext(config), id, kind, binding?.details == true, data, height))
        }
    }
    fun views(context: Context, id: Int, kind: WidgetKind, details: Boolean, data: AppSnapshot?, heightDp: Int = 420): RemoteViews {
        if(kind == WidgetKind.PROGRESS) return ProgressWidget.views(context,id,data)
        val views = RemoteViews(context.packageName, R.layout.tareia_widget)
        val scale = context.resources.configuration.fontScale.coerceAtLeast(1f)
        val expanded = heightDp >= 210 * scale
        val title = if (expanded) kind.title else when(kind) {
            WidgetKind.PENDING -> "Pendientes"
            WidgetKind.CAPTURE -> "Nueva tarea"
            WidgetKind.NEXT -> "Próxima sesión"
            WidgetKind.PROGRESS -> "Progreso"
        }
        views.setTextViewText(R.id.widget_title, title)
        views.setViewVisibility(R.id.widget_profile, if (expanded) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widget_actions, View.GONE)
        views.setOnClickPendingIntent(R.id.widget_root, WidgetIntents.pending(context, id, if (kind == WidgetKind.NEXT) "plan" else "tasks"))
        views.setTextViewText(R.id.widget_profile, if (data == null) "Perfil no disponible" else "TARE·IA · ${data.profile.name.ifBlank { "Mi perfil" }.take(30)}")
        val dark=context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        views.setInt(R.id.widget_root,"setBackgroundResource",if(dark) R.drawable.widget_background_dark else R.drawable.widget_background_light)
        listOf(R.id.widget_title,R.id.widget_summary,R.id.widget_row1,R.id.widget_row2,R.id.widget_row3,R.id.widget_action1_label,R.id.widget_action2_label,R.id.widget_action3_label).forEach {views.setTextColor(it,context.getColor(R.color.widget_ink))}
        listOf(R.id.widget_profile,R.id.widget_configure).forEach {views.setTextColor(it,context.getColor(R.color.widget_secondary))}
        listOf(R.id.widget_action1,R.id.widget_action2,R.id.widget_action3).forEach {views.setInt(it,"setBackgroundResource",if(dark) R.drawable.widget_button_dark else R.drawable.widget_button_light)}
        fun iconBitmap(resource: Int): android.graphics.Bitmap {
            val drawable=androidx.core.content.ContextCompat.getDrawable(context,resource)!!.mutate()
            drawable.setTint(context.getColor(R.color.widget_ink))
            val bitmap=android.graphics.Bitmap.createBitmap(72,72,android.graphics.Bitmap.Config.ARGB_8888)
            drawable.setBounds(0,0,72,72);drawable.draw(android.graphics.Canvas(bitmap));return bitmap
        }
        listOf(R.id.widget_action1_icon to R.drawable.widget_ic_edit,R.id.widget_action2_icon to R.drawable.widget_ic_mic,R.id.widget_action3_icon to R.drawable.widget_ic_scan).forEach {(id,resource)->views.setImageViewBitmap(id,iconBitmap(resource))}
        views.setViewVisibility(R.id.widget_progress, View.GONE)
        views.setViewVisibility(R.id.widget_ring, View.GONE)
        views.setImageViewBitmap(R.id.widget_emblem,iconBitmap(when(kind) {WidgetKind.PENDING -> R.drawable.widget_ic_tasks;WidgetKind.CAPTURE -> R.drawable.widget_ic_edit;WidgetKind.NEXT -> R.drawable.widget_ic_calendar;WidgetKind.PROGRESS -> R.drawable.widget_ic_progress}))
        val rows = listOf(R.id.widget_row1, R.id.widget_row2, R.id.widget_row3)
        val items = listOf(R.id.widget_item1,R.id.widget_item2,R.id.widget_item3)
        val completes = listOf(R.id.widget_complete1,R.id.widget_complete2,R.id.widget_complete3)
        val buttons = listOf(R.id.widget_action1, R.id.widget_action2, R.id.widget_action3)
        (rows + items + completes + buttons).forEach { views.setViewVisibility(it, View.GONE) }
        fun row(index: Int, text: String, route: String) {
            views.setViewVisibility(items[index], View.VISIBLE)
            views.setViewVisibility(rows[index], View.VISIBLE)
            views.setTextViewText(rows[index], text)
            views.setOnClickPendingIntent(rows[index], WidgetIntents.pending(context, id, route))
        }
        fun button(index: Int, text: String, route: String) {
            views.setViewVisibility(R.id.widget_actions, View.VISIBLE)
            views.setViewVisibility(buttons[index], View.VISIBLE)
            views.setTextViewText(listOf(R.id.widget_action1_label,R.id.widget_action2_label,R.id.widget_action3_label)[index], text)
            views.setOnClickPendingIntent(buttons[index], WidgetIntents.pending(context, id, route))
        }
        views.setOnClickPendingIntent(R.id.widget_title, WidgetIntents.pending(context, id, if (kind == WidgetKind.NEXT) "plan" else "tasks"))
        val config = Intent(context, WidgetConfigureActivity::class.java).setData(Uri.parse("tareia-widget://configure/$id"))
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        views.setOnClickPendingIntent(R.id.widget_configure, PendingIntent.getActivity(context, id, config, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        if (data == null) {
            views.setTextViewText(R.id.widget_summary, "Abre el perfil vinculado en TARE·IA.")

            return views
        }
        when (kind) {
            WidgetKind.PENDING -> {
                val pending = WidgetSummary.pending(data)
                views.setTextViewText(R.id.widget_summary, if (pending.isEmpty()) "No tienes tareas pendientes" else if (expanded) "${pending.size} pendientes · por vencimiento" else "${pending.size} tareas pendientes")
                val compact = heightDp < 180 * scale
                if(details && pending.isNotEmpty() && compact) views.setViewVisibility(R.id.widget_summary_group,View.GONE)
                val count = if(compact && details) 1 else ((heightDp - (if (expanded) 130 else 110) * scale) / (54 * scale)).toInt().coerceIn(0,3)
                if(details) pending.take(count).forEachIndexed {index,task ->
                    row(index,"${task.title}\n${task.dueDate.ifBlank { "Sin fecha" }}","tasks")
                    views.setViewVisibility(completes[index],View.VISIBLE)
                    views.setContentDescription(completes[index],"Completar ${task.title}")
                    views.setOnClickPendingIntent(completes[index],WidgetCompletion.pending(context,id,task))
                } else if(pending.isNotEmpty() && count>0) row(0,"Títulos ocultos · abre la app para verlos","tasks")

            }
            WidgetKind.CAPTURE -> {
                views.setTextViewText(R.id.widget_summary, "Elige cómo registrar tu actividad")
                views.setViewVisibility(R.id.widget_summary_group, if (expanded) View.VISIBLE else View.GONE)
                button(0, "Manual", "manual"); button(1, "Audio", "audio"); button(2, "Importar", "import")
            }
            WidgetKind.NEXT -> {
                val next = WidgetSummary.next(data)
                views.setTextViewText(R.id.widget_summary, if (next == null) "No hay sesiones próximas" else "${next.date} · ${"%02d:%02d".format(next.startMinute / 60, next.startMinute % 60)} · ${next.durationMinutes} min")
                if (next != null && heightDp >= 180 * scale) row(0, if (details) next.title else "Sesión de estudio · título oculto", "plan")

            }
            WidgetKind.PROGRESS -> {
                val progress = WidgetSummary.progress(data)
                views.setTextViewText(R.id.widget_summary, if (progress.total == 0) "Sin tareas para calcular el progreso" else "${progress.percent}% · ${progress.completed} de ${progress.total} completadas")
                views.setViewVisibility(R.id.widget_ring, View.VISIBLE)
                val bitmap=android.graphics.Bitmap.createBitmap(120,120,android.graphics.Bitmap.Config.ARGB_8888)
                val canvas=android.graphics.Canvas(bitmap)
                val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {style=android.graphics.Paint.Style.STROKE;strokeWidth=13f;strokeCap=android.graphics.Paint.Cap.ROUND}
                paint.color=context.getColor(R.color.widget_line);canvas.drawCircle(60f,60f,49f,paint)
                paint.color=context.getColor(R.color.widget_ink);canvas.drawArc(11f,11f,109f,109f,-90f,progress.percent*3.6f,false,paint)
                views.setImageViewBitmap(R.id.widget_ring,bitmap)
                if (expanded) row(0, "Total registrado · sin canceladas ni papelera", "tasks")

            }
        }
        return views
    }
}
abstract class TareiaWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) { refresh(context) }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) { refresh(context) }
    override fun onDeleted(context: Context, ids: IntArray) { ids.forEach { WidgetBindings.delete(context, it) } }
    private fun refresh(context: Context) {
        val pending = goAsync()
        Thread { try { WidgetUpdater.updateAll(context.applicationContext) } finally { pending.finish() } }.start()
    }
}
class PendingTasksWidget : TareiaWidgetProvider()
class RegisterTaskWidget : TareiaWidgetProvider()
class NextSessionWidget : TareiaWidgetProvider()
class TaskProgressWidget : TareiaWidgetProvider()
class WidgetClockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_DATE_CHANGED, Intent.ACTION_BOOT_COMPLETED)) return
        val pending = goAsync()
        Thread { try { runCatching { WidgetUpdater.updateAll(context.applicationContext) } } finally { pending.finish() } }.start()
    }
}
