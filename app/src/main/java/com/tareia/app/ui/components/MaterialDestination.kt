package com.tareia.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tareia.app.*

@Composable
internal fun MaterialDestination(data: AppSnapshot, courseId: String, folderId: String, onChange: (String, String) -> Unit) {
    var courseMenu by remember { mutableStateOf(false) }; var folderMenu by remember { mutableStateOf(false) }
    val folders = MaterialRules.folders(data).filter { MaterialRules.scope(it.courseId, data) == courseId }
    Box {
        OutlinedButton({ courseMenu = true }, Modifier.fillMaxWidth()) { Text("Curso: ${data.courses.firstOrNull { it.id == courseId }?.name ?: "Sin clasificar"}") }
        DropdownMenu(courseMenu, { courseMenu = false }, Modifier.heightIn(max = 320.dp)) {
            DropdownMenuItem(text = { Text("Sin clasificar") }, onClick = { courseMenu = false; onChange("", "") })
            data.courses.forEach { course -> DropdownMenuItem(text = { Text(course.name) }, onClick = { courseMenu = false; onChange(course.id, "") }) }
        }
    }
    Box {
        OutlinedButton({ folderMenu = true }, Modifier.fillMaxWidth()) { Text("Carpeta: ${folders.firstOrNull { it.id == folderId }?.name ?: "Sin carpeta"}") }
        DropdownMenu(folderMenu, { folderMenu = false }, Modifier.heightIn(max = 320.dp)) {
            DropdownMenuItem(text = { Text("Sin carpeta") }, onClick = { folderMenu = false; onChange(courseId, "") })
            folders.forEach { folder -> DropdownMenuItem(text = { Text(folder.name) }, onClick = { folderMenu = false; onChange(courseId, folder.id) }) }
        }
    }
}
