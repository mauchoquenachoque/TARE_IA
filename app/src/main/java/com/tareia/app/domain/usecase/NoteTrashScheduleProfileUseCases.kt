package com.tareia.app.domain.usecase

import com.tareia.app.*
import com.tareia.app.data.repository.AcademicRepository
import com.tareia.app.data.repository.ReminderGateway

internal class SaveNoteUseCase(private val repository: AcademicRepository) {
    operator fun invoke(note: AcademicNote): AppSnapshot =
        repository.update { it.copy(notes = listOf(note) + it.notes.filterNot { n -> n.id == note.id }) }
}

/**
 * Codec de serialización de elementos en papelera para desacoplar el dominio de org.json en JVM.
 */
interface TrashPayloadCodec {
    fun encodeTask(task: TaskItem): String
    fun decodeTask(payload: String): TaskItem
    fun encodeCourse(course: CourseItem): String
    fun decodeCourse(payload: String): CourseItem
    fun encodeNote(note: AcademicNote): String
    fun decodeNote(payload: String): AcademicNote
}

internal object DefaultTrashPayloadCodec : TrashPayloadCodec {
    override fun encodeTask(task: TaskItem): String = AppStore.encodeTask(task)
    override fun decodeTask(payload: String): TaskItem = AppStore.decodeTask(payload)
    override fun encodeCourse(course: CourseItem): String = AppStore.encodeCourse(course)
    override fun decodeCourse(payload: String): CourseItem = AppStore.decodeCourse(payload)
    override fun encodeNote(note: AcademicNote): String = AppStore.encodeNote(note)
    override fun decodeNote(payload: String): AcademicNote = AppStore.decodeNote(payload)
}

internal class DeleteNoteUseCase(
    private val repository: AcademicRepository,
    private val codec: TrashPayloadCodec = DefaultTrashPayloadCodec
) {
    operator fun invoke(base: AppSnapshot, note: AcademicNote): AppSnapshot {
        val trash = TrashEntry(type = "note", label = note.title, payload = codec.encodeNote(note))
        return repository.applyLocalChanges(
            base,
            base.copy(
                notes = base.notes.filterNot { it.id == note.id },
                trash = listOf(trash) + base.trash
            )
        )
    }
}

internal class CreateMaterialFolderUseCase(private val repository: AcademicRepository) {
    operator fun invoke(name: String, courseId: String): Result<AppSnapshot> = runCatching {
        repository.update { MaterialRules.addFolder(it, name, courseId) }
    }
}

internal class EnsureTaskFolderUseCase(private val repository: AcademicRepository) {
    operator fun invoke(taskId: String): AppSnapshot =
        repository.update { MaterialRules.taskFolder(it, taskId) }
}

/**
 * Restaura elementos de la papelera previniendo duplicados de cursos y tareas (RF-11 / RF-14 / RF-21).
 */
internal class RestoreTrashItemUseCase(
    private val repository: AcademicRepository,
    private val reminders: ReminderGateway,
    private val codec: TrashPayloadCodec = DefaultTrashPayloadCodec
) {
    operator fun invoke(base: AppSnapshot, item: TrashEntry): Result<AppSnapshot> = runCatching {
        val remaining = base.trash.filterNot { it.id == item.id }
        when (item.type) {
            "task" -> {
                val task = codec.decodeTask(item.payload)
                require(!isDuplicateTask(base.tasks, task)) {
                    "Ya existe una actividad activa con el mismo título, curso y fecha."
                }
                reminders.suppressAulaTask(task, false)
                val next = repository.applyLocalChanges(
                    base,
                    base.copy(tasks = listOf(task) + base.tasks, trash = remaining)
                )
                reminders.schedule(task)
                next
            }
            "course" -> {
                val course = codec.decodeCourse(item.payload)
                val conflict = CourseExtractor.validation(course, base.courses)
                require(conflict == null) { conflict ?: "Ya existe un curso equivalente." }
                repository.applyLocalChanges(
                    base,
                    base.copy(courses = listOf(course) + base.courses, trash = remaining)
                )
            }
            "note" -> {
                val note = codec.decodeNote(item.payload)
                val nextNotes = if (base.notes.any { it.id == note.id }) base.notes else listOf(note) + base.notes
                repository.applyLocalChanges(base, base.copy(notes = nextNotes, trash = remaining))
            }
            else -> base
        }
    }
}

internal class PurgeTrashItemUseCase(private val repository: AcademicRepository) {
    operator fun invoke(base: AppSnapshot, item: TrashEntry): AppSnapshot =
        repository.applyLocalChanges(base, base.copy(trash = base.trash.filterNot { it.id == item.id }))
}

internal class AddStudyBlockUseCase(private val repository: AcademicRepository) {
    operator fun invoke(base: AppSnapshot, block: StudyBlock): AppSnapshot? {
        val overlap = base.schedule.any {
            it.dayOfWeek == block.dayOfWeek && block.startMinute < it.endMinute && it.startMinute < block.endMinute
        }
        if (overlap) return null
        return repository.applyLocalChanges(base, base.copy(schedule = base.schedule + block))
    }
}

internal class DeleteStudyBlockUseCase(private val repository: AcademicRepository) {
    operator fun invoke(base: AppSnapshot, block: StudyBlock): AppSnapshot =
        repository.applyLocalChanges(base, base.copy(schedule = base.schedule.filterNot { it.id == block.id }))
}

internal class SaveProfileUseCase(
    private val repository: AcademicRepository,
    private val onRegisterProfile: (UserProfile) -> Unit
) {
    operator fun invoke(base: AppSnapshot, profile: UserProfile): AppSnapshot {
        val next = repository.applyLocalChanges(base, base.copy(profile = profile))
        onRegisterProfile(profile)
        return next
    }
}

internal class ChangePinUseCase(
    private val repository: AcademicRepository,
    private val ownerProvider: () -> String,
    private val onRegisterProfile: (UserProfile) -> Unit
) {
    operator fun invoke(
        googleEmail: String?,
        currentPin: String,
        replacementPin: String?
    ): String? {
        val profile = repository.load().profile
        val owner = ownerProvider()
        if (replacementPin == null && googleEmail?.let(::canonicalAccount) != owner) {
            return "Para desactivar el PIN, entra con Google en esta misma cuenta. Los perfiles exclusivamente locales necesitan conservar su PIN."
        }
        if (profile.configured && !LocalAuth.verify(profile, currentPin)) {
            return "PIN actual incorrecto."
        }
        return runCatching {
            val next = if (replacementPin == null) {
                profile.copy(pinSalt = "", pinHash = "", configured = false)
            } else {
                LocalAuth.withPin(profile, replacementPin)
            }
            repository.update { it.copy(profile = next) }
            check(repository.flush()) { "No se pudo guardar el cambio de PIN." }
            onRegisterProfile(next)
        }.exceptionOrNull()?.message
    }
}
