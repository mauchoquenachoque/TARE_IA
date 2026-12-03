package com.tareia.app

import java.util.UUID

data class MaterialFolder(val id: String = UUID.randomUUID().toString(), val name: String,
    val courseId: String = "", val taskId: String = "")

internal object MaterialRules {
    private fun legacyId(courseId: String, name: String) = "legacy:${aulaDigest("$courseId|$name") }"
    fun folders(snapshot: AppSnapshot): List<MaterialFolder> {
        val legacy = snapshot.folders.filter { it.isNotBlank() && it != "Sin clasificar" && snapshot.courses.none { c -> c.name == it } }
            .map { MaterialFolder(legacyId("", it), it) } + snapshot.notes.filter { note ->
                note.folderId.isBlank() && note.folder.isNotBlank() && note.folder != "Sin clasificar" && snapshot.courses.none { it.id == note.courseId && it.name == note.folder }
            }.map { MaterialFolder(legacyId(it.courseId, it.folder), it.folder, it.courseId) }
        return (snapshot.materialFolders + legacy).distinctBy { it.id }
    }
    fun folderId(note: AcademicNote, snapshot: AppSnapshot): String = folders(snapshot).firstOrNull { it.id == note.folderId }?.id
        ?: folders(snapshot).firstOrNull { it.courseId == note.courseId && it.name == note.folder }?.id.orEmpty()
    fun scope(courseId: String, snapshot: AppSnapshot) = courseId.takeIf { id -> snapshot.courses.any { it.id == id } }.orEmpty()
    fun noteCourse(note: AcademicNote, snapshot: AppSnapshot): String = scope(note.courseId, snapshot).ifBlank {
        scope(folders(snapshot).firstOrNull { it.id == folderId(note, snapshot) }?.courseId.orEmpty(), snapshot)
    }
    fun addFolder(snapshot: AppSnapshot, name: String, courseId: String): AppSnapshot {
        require(name.trim().length in 1..120) { "Escribe un nombre de carpeta de hasta 120 caracteres." }
        require(courseId.isBlank() || snapshot.courses.any { it.id == courseId }) { "El curso ya no está disponible." }
        require(folders(snapshot).none { it.courseId == courseId && courseKey(it.name) == courseKey(name) }) { "Ya existe una carpeta con ese nombre en este curso." }
        return snapshot.copy(materialFolders = snapshot.materialFolders + MaterialFolder(name = name.trim(), courseId = courseId))
    }
    fun taskFolder(snapshot: AppSnapshot, taskId: String): AppSnapshot {
        val task = snapshot.tasks.firstOrNull { it.id == taskId } ?: error("La actividad ya no existe.")
        if (folders(snapshot).any { it.id == task.materialFolderId }) return snapshot
        val courseId = snapshot.courses.firstOrNull { it.name == task.course }?.id.orEmpty()
        val existing = folders(snapshot).filter { it.courseId == courseId }.map { courseKey(it.name) }.toSet()
        var name = task.title.take(120); var counter = 2
        while (courseKey(name) in existing) { name = "${task.title.take(90)} · ${task.dueDate} (${counter++})" }
        val folder = MaterialFolder(name = name, courseId = courseId, taskId = task.id)
        return snapshot.copy(materialFolders = snapshot.materialFolders + folder,
            tasks = snapshot.tasks.map { if (it.id == taskId) it.copy(materialFolderId = folder.id) else it })
    }
    fun associated(note: AcademicNote, task: TaskItem, snapshot: AppSnapshot) = note.id == task.sourceNoteId || task.id in note.linkedTaskIds ||
        (task.materialFolderId.isNotBlank() && folderId(note, snapshot) == task.materialFolderId)
}
