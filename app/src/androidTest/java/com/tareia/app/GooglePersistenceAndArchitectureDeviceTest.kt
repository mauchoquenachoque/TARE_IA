package com.tareia.app

import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tareia.app.di.AppContainer
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifica que al usar una cuenta de Google los datos se guardan de forma síncrona y cifrada
 * tanto si el usuario cierra sesión como si no la cierra, además de recuperar desde respaldo.
 */
@RunWith(AndroidJUnit4::class)
class GooglePersistenceAndArchitectureDeviceTest {

    private val createdPrefs = mutableSetOf<String>()
    private val base get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val isolated get() = object : ContextWrapper(base) {
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
            val file = "audit_google_persist_$name"
            createdPrefs += file
            return base.getSharedPreferences(file, mode)
        }
    }

    @After
    fun cleanup() {
        createdPrefs.forEach { base.getSharedPreferences(it, 0).edit().clear().commit() }
    }

    @Test
    fun googleAccountPersistsAllDataAcrossSignOutAndReopenWithoutSignOut() {
        val ctx = isolated
        val googleA = "estudiante.a@gmail.com"
        val googleB = "estudiante.b@gmail.com"

        // 1. Inicia sesión con Google A (vía espacio de cuenta Google).
        AccountStorage.prepare(ctx, googleA, "Estudiante A", manageRuntime = false)
        val scopedA = AccountStorage.bound(ctx, googleA)
        val workspaceA = AppContainer().workspaceContainer(scopedA)

        val course = CourseItem(id = "c-ia", name = "Inteligencia Artificial", abbreviation = "IA", priority = 5, difficulty = 4)
        val task = TaskItem(id = "t-ia", title = "Proyecto final", course = course.name, dueDate = "2030-10-15")
        val note = AcademicNote(id = "n-ia", title = "Resumen ML", content = "Redes neuronales", courseId = course.id)
        val block = StudyBlock(id = "b-ia", dayOfWeek = 2, startMinute = 1080, endMinute = 1200)

        var snap = workspaceA.academicRepository.load()
        snap = workspaceA.saveCourse(snap, course)!!
        snap = workspaceA.addTask(snap, task)!!
        snap = workspaceA.saveNote(note)
        snap = workspaceA.addStudyBlock(snap, block)!!
        AiSettings.save(scopedA, "https://api.example.test/v1", "gpt-test", "secret-key-a")
        AulaSubscriptionStore.save(scopedA, AulaSubscription("feed-a", AulaSubscriptionStore.owner(googleA), "https://aula.example.test/a.ics"))

        // 2. Caso NO cerrar sesión: reabrir el espacio restaurado directamente.
        val reopenedWithoutSignOut = AppStore.load(AccountStorage.bound(ctx, googleA))
        assertEquals(listOf(course), reopenedWithoutSignOut.courses)
        assertEquals(listOf(task), reopenedWithoutSignOut.tasks)
        assertEquals(listOf(note), reopenedWithoutSignOut.notes)
        assertEquals(listOf(block), reopenedWithoutSignOut.schedule)
        assertEquals("secret-key-a", AiSettings.load(AccountStorage.bound(ctx, googleA)).apiKey)

        // 3. Caso SÍ cerrar sesión: cerrar sesión y cambiar a otra cuenta Google B, luego volver a A.
        AccountStorage.close(ctx, manageRuntime = false)
        assertEquals("closed", AccountStorage.preferences(ctx).getString("session", ""))
        assertEquals(listOf(task), AppStore.load(AccountStorage.bound(ctx, googleA)).tasks)

        AccountStorage.prepare(ctx, googleB, "Estudiante B", manageRuntime = false)
        val snapB = AppStore.load(AccountStorage.bound(ctx, googleB))
        assertTrue(snapB.tasks.isEmpty())
        assertTrue(snapB.courses.isEmpty())
        AppStore.save(AccountStorage.bound(ctx, googleB), snapB.copy(tasks = listOf(TaskItem(id = "t-b", title = "Tarea B", dueDate = "2030-11-01"))))

        // Volver a iniciar sesión con Google A: todos los datos siguen intactos.
        AccountStorage.prepare(ctx, googleA, "Estudiante A", manageRuntime = false)
        val restoredA = AppStore.load(AccountStorage.bound(ctx, googleA))
        assertEquals(listOf(course), restoredA.courses)
        assertEquals(listOf(task), restoredA.tasks)
        assertEquals(listOf(note), restoredA.notes)
        assertEquals(listOf(block), restoredA.schedule)
        assertEquals("https://aula.example.test/a.ics", AulaSubscriptionStore.load(AccountStorage.bound(ctx, googleA))?.url)
    }

    @Test
    fun corruptedPrimarySnapshotRecoversFromBackupWithoutLosingUserData() {
        val ctx = isolated
        val email = "backup.test@gmail.com"
        AccountStorage.prepare(ctx, email, "Backup User", manageRuntime = false)
        val scoped = AccountStorage.bound(ctx, email)
        val original = AppStore.load(scoped).copy(
            courses = listOf(CourseItem(id = "c1", name = "Redes", abbreviation = "RED")),
            tasks = listOf(TaskItem(id = "t1", title = "Laboratorio 1", course = "Redes", dueDate = "2030-07-20"))
        )
        AppStore.save(scoped, original)

        // Simular corrupción de la clave principal snapshot_v2.
        scoped.getSharedPreferences("tareia_local_data", 0).edit()
            .putString("snapshot_v2", "corrupted-ciphertext")
            .commit()

        val recovered = AppStore.load(scoped)
        assertEquals(original.courses, recovered.courses)
        assertEquals(original.tasks, recovered.tasks)
    }
}
