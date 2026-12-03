package com.tareia.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tareia.app.ReminderOptions
import java.time.LocalTime

@Composable
internal fun ReminderControls(initial: ReminderOptions,busy: Boolean,onSave: (ReminderOptions)->Unit) {
    var day by remember(initial) {mutableStateOf(initial.dayBefore)}
    var thirty by remember(initial) {mutableStateOf(initial.thirtyMinutes)}
    var time by remember(initial) {mutableStateOf("%02d:%02d".format(initial.dayMinute/60,initial.dayMinute%60))}
    var error by remember {mutableStateOf("")}
    Row {Checkbox(day,{day=it},enabled=!busy);Text("Un día antes",Modifier.padding(top=12.dp))}
    if(day) OutlinedTextField(time,{time=it;error=""},label={Text("Hora del aviso (HH:mm)")},singleLine=true,enabled=!busy,modifier=Modifier.fillMaxWidth())
    Row {Checkbox(thirty,{thirty=it},enabled=!busy);Text("30 minutos antes",Modifier.padding(top=12.dp))}
    Text("Sin hora de vencimiento: se toma 23:59. Android puede retrasar los avisos.",style=MaterialTheme.typography.bodySmall)
    if(error.isNotBlank()) Text(error,color=MaterialTheme.colorScheme.error)
    AppButton("Guardar avisos",{
        val parsed=runCatching {LocalTime.parse(time)}.getOrNull()
        if(day && (parsed==null || !Regex("[0-9]{2}:[0-9]{2}").matches(time))) error="Usa HH:mm, por ejemplo 09:00."
        else onSave(ReminderOptions(day,parsed?.let {it.hour*60+it.minute} ?: initial.dayMinute,thirty))
    },enabled=!busy)
}
