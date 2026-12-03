package com.tareia.app

import org.junit.Assert.*
import org.junit.Test

class MaterialsImportTest {
    private val course = CourseItem(id = "c", name = "Curso", abbreviation = "CUR")
    private fun workspace(mode: String = "both") = ImportWorkspace(extractedText = "Contenido de clase", documentTitle = "Apunte", saveMode = mode,
        drafts = listOf(TaskDraft("Informe", course.name, "2030-01-01", "Audio"), TaskDraft("Examen", course.name, "2030-01-02", "Documento")))
    @Test fun noteOnlyDoesNotRequireValidDraftsOrCreateTasks() {
        val result = ImportRules.commit(AppSnapshot(), workspace("note").copy(drafts = listOf(TaskDraft("", "", "", ""))))
        assertEquals(1, result.snapshot.notes.size); assertTrue(result.snapshot.tasks.isEmpty()); assertTrue(result.snapshot.sessions.isEmpty())
    }
    @Test fun audioTasksDoNotCreateNotesSessionsOrFolders() {
        val result = ImportRules.commit(AppSnapshot(), workspace("tasks"))
        assertEquals(2, result.snapshot.tasks.size); assertTrue(result.snapshot.notes.isEmpty()); assertTrue(result.snapshot.sessions.isEmpty()); assertTrue(result.snapshot.materialFolders.isEmpty())
    }
    @Test fun combinedImportCreatesOneSharedNoteAndLinksEveryTask() {
        val result = ImportRules.commit(AppSnapshot(), workspace())
        assertEquals(1, result.snapshot.notes.size); assertEquals(2, result.snapshot.tasks.size)
        assertEquals(result.taskIds.toSet(), result.snapshot.notes.single().linkedTaskIds.toSet())
        assertTrue(result.snapshot.tasks.all { it.sourceNoteId == result.noteId })
    }
    @Test fun retryKeepsTaskAndNoteIdentifiers() {
        val w = workspace(); val once = ImportRules.commit(AppSnapshot(), w); val twice = ImportRules.commit(once.snapshot, w)
        assertEquals(once.snapshot, twice.snapshot); assertTrue(twice.addedTasks.isEmpty())
    }
    @Test fun noteThenTasksReusesTheNoteWithoutReadingTheSourceAgain() {
        val w = workspace("note"); val first = ImportRules.commit(AppSnapshot(), w)
        val both = ImportRules.commit(first.snapshot, w.copy(saveMode = "both", savedNoteId = first.noteId))
        assertEquals(first.noteId, both.noteId); assertEquals(1, both.snapshot.notes.size); assertEquals(2, both.snapshot.tasks.size)
    }
    @Test fun tasksThenCombinedModeCanAddNoteAfterDraftsWereCleared() {
        val w = workspace("tasks"); val first = ImportRules.commit(AppSnapshot(), w)
        val both = ImportRules.commit(first.snapshot, w.copy(saveMode = "both", drafts = emptyList()))
        assertEquals(2, both.snapshot.tasks.size); assertEquals(1, both.snapshot.notes.size); assertTrue(both.addedTasks.isEmpty())
    }
    @Test fun duplicatesAreLinkedWithoutReplacingTheirPreviousSource() {
        val existing = TaskItem(title = "Informe", course = course.name, dueDate = "2030-01-01", sourceNoteId = "old")
        val result = ImportRules.commit(AppSnapshot(tasks = listOf(existing)), workspace())
        assertEquals(2, result.snapshot.tasks.size); assertEquals("old", result.snapshot.tasks.first { it.id == existing.id }.sourceNoteId)
        assertTrue(existing.id in result.snapshot.notes.single().linkedTaskIds)
    }
    @Test fun invalidTaskDoesNotPartiallySaveTheNote() {
        val s = AppSnapshot(); assertThrows(IllegalArgumentException::class.java) { ImportRules.commit(s, workspace().copy(drafts = listOf(TaskDraft("Sin fecha", "", "", "")))) }
        assertTrue(s.notes.isEmpty()); assertTrue(s.tasks.isEmpty())
    }
    @Test fun courseAndFolderDestinationMustAgree() {
        val folder = MaterialFolder(id = "f", name = "Unidad", courseId = course.id)
        val s = AppSnapshot(courses = listOf(course), materialFolders = listOf(folder))
        assertThrows(IllegalArgumentException::class.java) { ImportRules.commit(s, workspace("note").copy(noteFolderId = folder.id)) }
        val note = ImportRules.commit(s, workspace("note").copy(noteCourseId = course.id, noteFolderId = folder.id)).snapshot.notes.single()
        assertEquals(course.id, note.courseId); assertEquals(folder.id, note.folderId)
    }
    @Test fun noAutomaticFolderForEveryTaskAndTaskFolderIsIdempotent() {
        val task = TaskItem(id = "t", title = "Informe", course = course.name, dueDate = "2030-01-01")
        val s = AppSnapshot(tasks = listOf(task), courses = listOf(course)); assertTrue(MaterialRules.folders(s).isEmpty())
        val once = MaterialRules.taskFolder(s, task.id); assertEquals(once, MaterialRules.taskFolder(once, task.id))
        assertEquals(course.id, once.materialFolders.single().courseId); assertEquals(1, once.tasks.size)
    }
    @Test fun repeatedTaskTitlesGetDifferentFolderNames() {
        val a = TaskItem(id = "a", title = "Informe", dueDate = "2030-01-01"); val b = a.copy(id = "b", dueDate = "2030-01-02")
        val s = MaterialRules.taskFolder(MaterialRules.taskFolder(AppSnapshot(tasks = listOf(a, b)), "a"), "b")
        assertEquals(2, s.materialFolders.map { it.name }.distinct().size)
    }
    @Test fun sameFolderNameIsAllowedAcrossCoursesButNotInsideOneCourse() {
        val other = course.copy(id = "other"); val s = AppSnapshot(courses = listOf(course, other))
        val first = MaterialRules.addFolder(s, "Unidad", course.id)
        assertThrows(IllegalArgumentException::class.java) { MaterialRules.addFolder(first, "unidad", course.id) }
        assertEquals(2, MaterialRules.addFolder(first, "Unidad", other.id).materialFolders.size)
    }
    @Test fun legacyNotesAndFoldersRemainAccessibleWithoutBeingRewritten() {
        val note = AcademicNote(title = "Antiguo", content = "Texto", folder = "Carpeta anterior")
        val s = AppSnapshot(notes = listOf(note), folders = listOf("Sin clasificar", "Carpeta anterior"))
        assertEquals("Carpeta anterior", MaterialRules.folders(s).single().name)
        assertEquals(MaterialRules.folders(s).single().id, MaterialRules.folderId(note, s)); assertEquals(note, s.notes.single())
    }
    @Test fun orphanFolderAndDeletedCourseDoNotHideNotes() {
        val note = AcademicNote(title = "Apunte", content = "Texto", courseId = "deleted", folderId = "missing")
        assertEquals("", MaterialRules.noteCourse(note, AppSnapshot(notes = listOf(note)))); assertEquals("", MaterialRules.folderId(note, AppSnapshot(notes = listOf(note))))
    }
    @Test fun deletingTaskDoesNotDeleteItsMaterials() {
        val r = ImportRules.commit(AppSnapshot(), workspace()); val deleted = r.snapshot.copy(tasks = emptyList())
        assertEquals(1, deleted.notes.size); assertEquals(r.snapshot.notes, deleted.notes)
    }
    @Test fun sharedNoteCanBeAssociatedToSeveralTasksWithoutCopies() {
        val result = ImportRules.commit(AppSnapshot(), workspace()); val note = result.snapshot.notes.single()
        assertTrue(result.snapshot.tasks.all { MaterialRules.associated(note, it, result.snapshot) })
    }
    @Test fun taskEditingKeepsNewMaterialLinksFromConcurrentSave() {
        val task = TaskItem(id = "t", title = "Antes", dueDate = "2030-01-01")
        val latest = task.copy(materialFolderId = "f", sourceNoteId = "n", importBatchId = "b")
        val changed = mergeTaskEdits(listOf(task), listOf(task.copy(title = "Después")), listOf(latest)).single()
        assertEquals("f", changed.materialFolderId); assertEquals("n", changed.sourceNoteId); assertEquals("Después", changed.title)
    }
    @Test fun aulaDateUpdatesKeepMaterialLinksAndDoNotCreateExtraTasks() {
        val event = AulaCalendarEvent("remote", "Entrega", "Descripción", "", 2000000000000L, false)
        val old = TaskItem(id = event.taskId("feed"), title = "Entrega", dueDate = "2030-01-01", aulaFeedId = "feed", aulaRemoteDueAtMillis = 1900000000000L,
            materialFolderId = "folder", sourceNoteId = "note", importBatchId = "batch")
        val result = AulaCalendarMerger.merge(listOf(old), AulaCalendarFeed(listOf(event), 0), "feed", emptyList(), emptySet(), 0)
        assertEquals(1, result.tasks.size); assertTrue(result.added.isEmpty())
        assertEquals("folder", result.tasks.single().materialFolderId); assertEquals("note", result.tasks.single().sourceNoteId)
    }
}
