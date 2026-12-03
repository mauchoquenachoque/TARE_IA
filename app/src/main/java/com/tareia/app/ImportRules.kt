package com.tareia.app

import java.time.LocalDate

internal data class ImportCommit(val snapshot: AppSnapshot, val noteId: String, val addedTasks: List<TaskItem>, val taskIds: List<String>)

internal object ImportRules {
    fun commit(snapshot: AppSnapshot, workspace: ImportWorkspace): ImportCommit {
        require(workspace.saveMode in listOf("note", "tasks", "both")) { "Elige qué deseas guardar." }
        val saveNote = workspace.saveMode != "tasks"; val saveTasks = workspace.saveMode != "note"
        require(workspace.batchId.isNotBlank()) { "Vuelve a abrir el borrador de importación." }
        if (saveNote) require(workspace.documentTitle.isNotBlank() && workspace.extractedText.isNotBlank()) { "El apunte necesita título y contenido." }
        val previousTasks = snapshot.tasks.filter { it.importBatchId == workspace.batchId }
        if (saveTasks) {
            require(workspace.drafts.isNotEmpty() || previousTasks.isNotEmpty()) { "Genera y revisa las propuestas antes de guardar tareas." }
            require(workspace.drafts.all { it.title.isNotBlank() && runCatching { LocalDate.parse(it.dueDate) }.isSuccess }) { "Corrige o descarta las propuestas sin título o fecha válida." }
        }
        val added = mutableListOf<TaskItem>(); val selectedIds = previousTasks.map { it.id }.toMutableSet()
        if (saveTasks) workspace.drafts.forEach { draft ->
            val existing = (snapshot.tasks + added).firstOrNull { courseKey(it.title) == courseKey(draft.title) && courseKey(it.course) == courseKey(draft.course) && it.dueDate == draft.dueDate }
            val task = existing ?: TaskItem(title = draft.title.trim(), course = draft.course.trim(), dueDate = draft.dueDate,
                source = draft.source, description = draft.description, importBatchId = workspace.batchId,
                status = if (draft.course.isBlank()) "Pendiente de validar" else "Pendiente").also { added += it }
            selectedIds += task.id
        }
        val previousNote = snapshot.notes.firstOrNull { it.id == workspace.savedNoteId || it.importBatchId == workspace.batchId }
        val folder = MaterialRules.folders(snapshot).firstOrNull { it.id == workspace.noteFolderId }
        if (saveNote) {
            require(workspace.noteFolderId.isBlank() || folder != null) { "La carpeta ya no existe. Elige otro destino." }
            require(workspace.noteCourseId.isBlank() || snapshot.courses.any { it.id == workspace.noteCourseId }) { "El curso ya no está disponible." }
            require(folder == null || MaterialRules.scope(folder.courseId, snapshot) == workspace.noteCourseId) { "La carpeta pertenece a otro curso." }
        }
        val note = if (saveNote) (previousNote ?: AcademicNote(title = "", content = "")).copy(
            title = workspace.documentTitle.trim(), content = workspace.extractedText.trim(), source = workspace.source,
            courseId = workspace.noteCourseId, folderId = workspace.noteFolderId,
            folder = folder?.name ?: "Sin clasificar", importBatchId = workspace.batchId,
            linkedTaskIds = ((previousNote?.linkedTaskIds.orEmpty()) + if (saveTasks) selectedIds else emptySet()).distinct()) else previousNote
        val noteId = note?.id.orEmpty()
        val tasks = (added + snapshot.tasks).map { task ->
            if (saveTasks && noteId.isNotBlank() && task.id in selectedIds && task.sourceNoteId.isBlank()) task.copy(sourceNoteId = noteId) else task
        }
        val notes = if (saveNote && note != null) listOf(note) + snapshot.notes.filterNot { it.id == note.id } else snapshot.notes.map {
            if (it.id == noteId && saveTasks) it.copy(linkedTaskIds = (it.linkedTaskIds + selectedIds).distinct()) else it
        }
        return ImportCommit(snapshot.copy(tasks = tasks, notes = notes), noteId, added, selectedIds.toList())
    }
}
