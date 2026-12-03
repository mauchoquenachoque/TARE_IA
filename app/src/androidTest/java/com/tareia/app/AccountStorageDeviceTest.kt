package com.tareia.app

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Todas las preferencias se redirigen a audit_accounts_; no cambia la cuenta Firebase real. */
@RunWith(AndroidJUnit4::class)
class AccountStorageDeviceTest {
    private val names = mutableSetOf<String>()
    private val base get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val isolated get() = object : ContextWrapper(base) {
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
            val file = "audit_accounts_$name"; names += file
            return base.getSharedPreferences(file, mode)
        }
    }
    private val a = "account-a@example.invalid"
    private val b = "account-b@example.invalid"
    private fun snapshot(email: String, title: String) = AppSnapshot(profile = UserProfile(name = title, email = email),
        tasks = listOf(TaskItem(id = "shared-task-id", title = title, dueDate = "2030-01-01")),
        courses = listOf(CourseItem(id = "shared-course-id", name = title, abbreviation = "CUR")),
        notes = listOf(AcademicNote(title = title, content = "private-$title")),
        sessions = listOf(StudySession(taskId = "shared-task-id", title = title, date = "2030-01-01", startMinute = 900)))
    private fun switch(context: Context, email: String) = AccountStorage.prepare(context, email, manageRuntime = false)
    @After fun cleanup() { names.forEach { base.getSharedPreferences(it, 0).edit().clear().commit() } }

    @Test fun migratesAllLegacyFilesAndRetainsOriginalBackup() {
        val context = isolated; val raw = AccountStorage.bound(context, "")
        val original = snapshot(a, "Original")
        AppStore.save(raw, original)
        SecureTokenStore.write(raw, "fixture-moodle-token")
        raw.getSharedPreferences("tareia_moodle", 0).edit().putString("url", "https://example.test").commit()
        CourseImportStore.save(raw, a, CourseImportState(text = "fixture-course-text", candidates = listOf("Pendiente"), reviewing = true))
        AccountStorage.migrateLegacy(context)
        val scoped = AccountStorage.bound(context, a)
        assertEquals(original, AppStore.load(scoped)); assertEquals(original, AppStore.load(raw))
        assertEquals("fixture-moodle-token", SecureTokenStore.read(scoped))
        assertEquals("fixture-course-text", CourseImportStore.load(scoped, a).text)
        AccountStorage.files.forEach { file -> assertEquals(raw.getSharedPreferences(file, 0).all, scoped.getSharedPreferences(file, 0).all) }
    }
    @Test fun secondAccountIsEmptyAndReturningRestoresOriginalData() {
        val context = isolated; AppStore.save(AccountStorage.bound(context, ""), snapshot(a, "A"))
        switch(context, a); switch(context, b)
        val fresh = AppStore.load(context)
        assertEquals(b, fresh.profile.email); assertTrue(fresh.tasks.isEmpty()); assertTrue(fresh.courses.isEmpty()); assertTrue(fresh.notes.isEmpty())
        AppStore.save(context, snapshot(b, "B"))
        switch(context, a)
        assertEquals("A", AppStore.load(context).tasks.single().title)
        switch(context, b)
        assertEquals("B", AppStore.load(context).tasks.single().title)
    }
    @Test fun privateTokensSubscriptionsAndDraftsDoNotCrossAccounts() {
        val context = isolated; switch(context, a)
        val ctxA = AccountStorage.bound(context, a)
        SecureTokenStore.write(ctxA, "fixture-secret-A")
        AulaSubscriptionStore.save(ctxA, AulaSubscription("fixture", AulaSubscriptionStore.owner(a), "https://example.test/calendar?authtoken=fixture"))
        CourseImportStore.save(ctxA, a, CourseImportState(text = "draft-A"))
        ImportWorkspaceStore.save(ctxA, a, ImportWorkspace(extractedText = "note-A"))
        switch(context, b)
        assertEquals("", SecureTokenStore.read(context)); assertNull(AulaSubscriptionStore.load(context))
        assertEquals("", CourseImportStore.load(context, b).text)
        assertEquals("", ImportWorkspaceStore.load(context, b).extractedText)
        switch(context, a)
        assertEquals("fixture-secret-A", SecureTokenStore.read(context))
        assertNotNull(AulaSubscriptionStore.load(context)); assertEquals("draft-A", CourseImportStore.load(context, a).text)
    }
    @Test fun boundOldCallbackWritesOnlyItsOriginalAccount() {
        val context = isolated; switch(context, a); val ctxA = AccountStorage.bound(context, a)
        AppStore.save(ctxA, snapshot(a, "A")); switch(context, b)
        AppStore.save(context, snapshot(b, "B"))
        AppStore.update(ContextWrapper(ctxA)) { it.copy(notes = it.notes + AcademicNote(title = "Late", content = "late-A")) }
        assertEquals(1, AppStore.load(context).notes.size)
        assertEquals(2, AppStore.load(ctxA).notes.size)
        assertFalse(AccountStorage.isCurrent(ctxA))
    }
    @Test fun wrongProfileCannotBeWrittenIntoAnotherAccountSpace() {
        val context = isolated; switch(context, a)
        assertThrows(IllegalArgumentException::class.java) { AppStore.save(context, snapshot(b, "Wrong")) }
        assertEquals(a, AppStore.load(context).profile.email)
    }
    @Test fun migrationResumesPartialCopyWithoutDroppingLegacyData() {
        val context = isolated; val raw = AccountStorage.bound(context, "")
        AppStore.save(raw, snapshot(a, "Complete"))
        val target = AccountStorage.bound(context, a)
        AppStore.save(target, snapshot(a, "Partial"))
        AccountStorage.preferences(context).edit().putString("migration_pending", accountKey(a)).commit()
        AccountStorage.migrateLegacy(context)
        assertEquals("Complete", AppStore.load(target).tasks.single().title)
        assertEquals("Complete", AppStore.load(raw).tasks.single().title)
    }
    @Test fun existingAccountIsNotOverwrittenByLegacyBackupOnRepeatedMigration() {
        val context = isolated; val raw = AccountStorage.bound(context, "")
        AppStore.save(raw, snapshot(a, "Old")); switch(context, a)
        AppStore.save(context, snapshot(a, "Edited")); AccountStorage.migrateLegacy(context)
        assertEquals("Edited", AppStore.load(context).tasks.single().title)
        assertEquals("Old", AppStore.load(raw).tasks.single().title)
    }
    @Test fun inactiveAccountCannotPostNotificationEvenWithSameTaskId() {
        val context = isolated; switch(context, a); val ctxA = AccountStorage.bound(context, a)
        switch(context, b); var posted = false
        assertFalse(AccountStorage.notifyIfCurrent(ctxA) { posted = true; true }); assertFalse(posted)
    }
    @Test fun activeEmailIsEncryptedAndNamespaceDoesNotRevealAddress() {
        val context = isolated; switch(context, a)
        val values = AccountStorage.preferences(context).all.values.joinToString()
        assertFalse(values.contains(a))
        assertTrue(names.any { it.contains(accountKey(a)) }); assertFalse(names.any { it.contains("@") })
    }
    @Test fun googleProfileCanAddPinWithoutReplacingItsData() {
        val context = isolated; switch(context, a)
        val original = snapshot(a, "Preserved")
        val updated = original.copy(profile = LocalAuth.withPin(original.profile, "fixture-pin-a"))
        AppStore.save(context, updated); LocalProfileCatalog.register(context, a, updated.profile)
        assertEquals(original.tasks, AppStore.load(context).tasks)
        assertEquals(original.courses, AppStore.load(context).courses)
        assertTrue(LocalProfileCatalog.list(context).single().pinEnabled)
        assertTrue(LocalAuth.verify(AppStore.load(context).profile, "fixture-pin-a"))
        assertFalse(AccountStorage.preferences(context).all.values.joinToString().contains("fixture-pin-a"))
    }
    @Test fun oldLocalPinIsRecoveredIntoSelectorWithoutOverwritingItsCurrentData() {
        val context = isolated; val raw = AccountStorage.bound(context, "")
        val legacy = snapshot(a, "Legacy").let { it.copy(profile = LocalAuth.withPin(it.profile, "fixture-legacy")) }
        AppStore.save(raw, legacy); AccountStorage.migrateLegacy(context)
        AppStore.update(AccountStorage.bound(context, a)) { it.copy(notes = it.notes + AcademicNote(title = "New", content = "Preserved")) }
        LocalProfileCatalog.recoverLegacy(context)
        assertTrue(LocalProfileCatalog.list(context).single().pinEnabled)
        assertTrue(LocalProfileCatalog.unlock(context, a, "fixture-legacy", manageRuntime = false))
        assertEquals(2, AppStore.load(context).notes.size)
    }
    @Test fun differentPinsUnlockOnlySelectedProfileAndFailureDoesNotSwitch() {
        val context = isolated
        for ((owner, pin) in listOf(a to "fixture-pin-a", b to "fixture-pin-b")) {
            switch(context, owner); val s = snapshot(owner, owner)
            val p = LocalAuth.withPin(s.profile, pin)
            AppStore.save(context, s.copy(profile = p)); LocalProfileCatalog.register(context, owner, p)
        }
        assertFalse(LocalProfileCatalog.unlock(context, a, "fixture-pin-b", manageRuntime = false))
        assertEquals(b, AccountStorage.active(context))
        assertTrue(LocalProfileCatalog.unlock(context, a, "fixture-pin-a", manageRuntime = false))
        assertEquals(a, AccountStorage.active(context)); assertEquals("pin", AccountStorage.preferences(context).getString("session", ""))
        assertTrue(LocalProfileCatalog.unlock(context, b, "fixture-pin-b", manageRuntime = false))
        assertEquals(b, AccountStorage.active(context))
    }
    @Test fun standaloneProfileCannotClaimGoogleNamespaceEvenWithSameEmail() {
        val context = isolated; switch(context, a); AppStore.save(context, snapshot(a, "Google data"))
        val local = LocalProfileCatalog.create(context, LocalAuth.create("Local", a, "", "", "fixture-local"))
        assertTrue(local.startsWith("local:")); assertNotEquals(a, local)
        assertTrue(LocalProfileCatalog.unlock(context, local, "fixture-local", manageRuntime = false))
        assertTrue(AppStore.load(context).tasks.isEmpty())
        assertEquals("Google data", AppStore.load(AccountStorage.bound(context, a)).tasks.single().title)
    }
    @Test fun changingPinKeepsProfileAndInvalidatesOldPin() {
        val original = LocalAuth.withPin(snapshot(a, "A").profile, "fixture-old")
        val changed = LocalAuth.withPin(original, "fixture-new")
        assertEquals(original.name, changed.name); assertEquals(original.email, changed.email)
        assertFalse(LocalAuth.verify(changed, "fixture-old")); assertTrue(LocalAuth.verify(changed, "fixture-new"))
        assertThrows(IllegalArgumentException::class.java) { LocalAuth.withPin(changed, "short") }
    }
    @Test fun courseMetadataAndMappingRemainEncryptedAndAccountScoped() {
        val context = isolated; switch(context, a)
        val course = CourseItem(id = "c", name = "Curso", abbreviation = "CUR")
        val t = TaskItem(title = "Entrega", dueDate = "2030-01-01", aulaFeedId = "f", aulaCourseCategories = listOf("Curso remoto"))
        val s = AppSnapshot(profile = UserProfile(email = a), tasks = listOf(t), courses = listOf(course))
        val mapped = AulaCourseResolver.apply(s, AulaCourseResolver.groups(s.tasks).single(), course)
        AppStore.save(context, mapped); assertEquals(mapped, AppStore.load(context))
        switch(context, b); assertTrue(AppStore.load(context).aulaCourseMappings.isEmpty())
        switch(context, a); assertEquals(mapped.aulaCourseMappings, AppStore.load(context).aulaCourseMappings)
    }
    @Test fun signOutKeepsDataAndClosesAccountSession() {
        val context = isolated; switch(context, a); AppStore.save(context, snapshot(a, "Saved"))
        AccountStorage.close(context, manageRuntime = false)
        assertEquals("closed", AccountStorage.preferences(context).getString("session", ""))
        assertEquals("Saved", AppStore.load(context).tasks.single().title)
        switch(context, a); assertEquals("Saved", AppStore.load(context).tasks.single().title)
    }
    @Test fun materialFoldersAndSharedImportLinksPersistAndStayAccountScoped() {
        val context = isolated; switch(context, a)
        val course = CourseItem(id = "c", name = "Curso", abbreviation = "CUR")
        val task = TaskItem(id = "t", title = "Trabajo", dueDate = "2030-01-01", course = course.name)
        val baseSnapshot = MaterialRules.taskFolder(AppSnapshot(profile = UserProfile(name = "Perfil A", email = a), courses = listOf(course), tasks = listOf(task)), task.id)
        val folder = baseSnapshot.materialFolders.single()
        val workspace = ImportWorkspace(extractedText = "Apunte de clase", documentTitle = "Clase", saveMode = "both", noteCourseId = course.id, noteFolderId = folder.id,
            drafts = listOf(TaskDraft("Otra tarea", course.name, "2030-01-02", "Documento")))
        val saved = AppStore.update(context) { ImportRules.commit(baseSnapshot, workspace).snapshot }
        assertTrue(AppStore.flush(context)); assertEquals(saved, AppStore.load(context))
        switch(context, b); assertTrue(AppStore.load(context).materialFolders.isEmpty()); assertTrue(AppStore.load(context).notes.isEmpty())
        switch(context, a); assertEquals(saved, AppStore.load(context)); assertEquals(folder.id, AppStore.load(context).notes.single().folderId)
    }
    @Test fun sharedWorkspaceKeepsModeBatchAndDestinationAcrossReload() {
        val context = isolated; switch(context, a)
        val workspace = ImportWorkspace(extractedText = "Sin volver a leer", saveMode = "both", noteCourseId = "course", noteFolderId = "folder")
        ImportWorkspaceStore.save(context, a, workspace)
        assertEquals(workspace, ImportWorkspaceStore.load(context, a))
        switch(context, b); assertTrue(ImportWorkspaceStore.load(context, b).extractedText.isBlank())
        switch(context, a); assertEquals(workspace.batchId, ImportWorkspaceStore.load(context, a).batchId)
    }
    @Test fun invalidCombinedImportCannotPartiallyPersistNote() {
        val context = isolated; switch(context, a); val before = AppStore.load(context)
        val bad = ImportWorkspace(extractedText = "Texto", saveMode = "both", drafts = listOf(TaskDraft("Sin fecha", "", "", "")))
        assertThrows(IllegalArgumentException::class.java) { AppStore.update(context) { ImportRules.commit(it, bad).snapshot } }
        assertEquals(before, AppStore.load(context))
    }
}
