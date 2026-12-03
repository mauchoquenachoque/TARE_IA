package com.tareia.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.*
import android.graphics.*
import android.net.Uri
import android.os.Build
import android.widget.RemoteViews

internal object ProgressWidget {
    fun mood(progress: WidgetProgress): Int = if(progress.total==0) 0 else when {progress.percent<40 -> -1;progress.percent<70 -> 0;progress.percent<100 -> 1;else -> 2}
    fun mascot(progress: WidgetProgress): Bitmap {
        val b=Bitmap.createBitmap(120,120,Bitmap.Config.ARGB_8888);val c=Canvas(b);val p=Paint(Paint.ANTI_ALIAS_FLAG)
        p.color=Color.rgb(205,225,248);c.drawRoundRect(12f,10f,108f,110f,21f,21f,p)
        p.color=Color.rgb(73,111,159);c.drawRoundRect(12f,10f,30f,110f,8f,8f,p)
        p.color=Color.rgb(255,209,98);c.drawRoundRect(83f,10f,96f,39f,3f,3f,p)
        p.color=Color.rgb(29,45,69);c.drawCircle(49f,57f,5f,p);c.drawCircle(82f,57f,5f,p)
        p.style=Paint.Style.STROKE;p.strokeWidth=5f;p.strokeCap=Paint.Cap.ROUND
        when(mood(progress)) {
            -1 -> {c.drawArc(52f,77f,80f,98f,205f,130f,false,p);c.drawLine(41f,46f,52f,41f,p);c.drawLine(79f,41f,90f,46f,p)}
            0 -> c.drawLine(56f,82f,76f,82f,p)
            else -> c.drawArc(49f,65f,84f,90f,10f,160f,false,p)
        }
        if(mood(progress)==2) {p.style=Paint.Style.FILL;p.color=Color.rgb(255,192,48);c.drawCircle(9f,9f,5f,p);c.drawCircle(113f,34f,5f,p);c.drawCircle(111f,102f,4f,p)}
        return b
    }
    fun views(context: Context,id: Int,data: AppSnapshot?): RemoteViews {
        val v=RemoteViews(context.packageName,R.layout.widget_progress_compact)
        val progress=data?.let {WidgetSummary.progress(it)} ?: WidgetProgress(0,0)
        val dark=context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        v.setInt(R.id.widget_root,"setBackgroundResource",if(dark) R.drawable.widget_background_dark else R.drawable.widget_background_light)
        listOf(R.id.widget_title,R.id.widget_summary).forEach {v.setTextColor(it,context.getColor(R.color.widget_ink))}
        listOf(R.id.widget_fraction,R.id.widget_configure).forEach {v.setTextColor(it,context.getColor(R.color.widget_secondary))}
        v.setTextViewText(R.id.widget_summary,if(data==null) "Entrar" else "${progress.percent}%")
        v.setTextViewText(R.id.widget_fraction,if(data==null) "Perfil vinculado" else "${progress.completed}/${progress.total} tareas")
        v.setContentDescription(R.id.widget_summary,if(data==null) "Abre el perfil vinculado" else "${progress.percent}% de tareas completadas")
        v.setImageViewBitmap(R.id.widget_mascot,mascot(progress))
        v.setContentDescription(R.id.widget_mascot,when(mood(progress)) {-1 -> "Un paso a la vez";0 -> "Seguimos avanzando";1 -> "¡Buen avance!";else -> "¡Todo completado!"})
        v.setOnClickPendingIntent(R.id.widget_root,WidgetIntents.pending(context,id,"tasks"))
        val config=Intent(context,WidgetConfigureActivity::class.java).setData(Uri.parse("tareia-widget://configure/$id")).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id)
        v.setOnClickPendingIntent(R.id.widget_configure,PendingIntent.getActivity(context,id,config,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        return v
    }
}
internal object WidgetPreviews {
    fun sample()=AppSnapshot(tasks=listOf(TaskItem(id="preview-pending",title="Preparar exposición",dueDate="2030-01-02"),TaskItem(id="preview-done",title="Leer capítulo",dueDate="2030-01-01",status="Completada")),sessions=listOf(StudySession(taskId="preview-pending",title="Preparar exposición",date="2030-01-01",startMinute=1080)))
    fun publish(context: Context,manager: AppWidgetManager) {
        if(Build.VERSION.SDK_INT<35) return
        val prefs=context.getSharedPreferences("tareia_widget_previews",0)
        WidgetUpdater.providers.zip(WidgetKind.entries).forEach {(provider,kind) ->
            val key="v12_${kind.name}"
            if(!prefs.getBoolean(key,false)) runCatching {
                if(manager.setWidgetPreview(ComponentName(context,provider),android.appwidget.AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN,WidgetUpdater.views(context,0,kind,true,sample(),if(kind==WidgetKind.PROGRESS) 110 else 220))) prefs.edit().putBoolean(key,true).apply()
            }
        }
    }
}

