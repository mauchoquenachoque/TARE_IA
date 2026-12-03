package com.tareia.app

import java.text.Normalizer
import java.util.Locale

data class AulaCourseMapping(val feedId: String, val remoteKey: String, val courseId: String)
internal data class AulaCourseGroup(val feedId: String, val key: String, val categories: List<String>, val count: Int)

internal object AulaCourseResolver {
    fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
    fun key(categories: List<String>) = categories.map(::normalize).filter { it.isNotBlank() }.distinct().sorted().joinToString("\u001f")
    fun groups(tasks: List<TaskItem>): List<AulaCourseGroup> = tasks.filter { it.aulaFeedId.isNotBlank() && key(it.aulaCourseCategories).isNotBlank() }
        .groupBy { it.aulaFeedId to key(it.aulaCourseCategories) }.map { (identity, items) ->
            AulaCourseGroup(identity.first, identity.second, items.first().aulaCourseCategories, items.size)
        }
    fun assign(task: TaskItem, courses: List<CourseItem>, mappings: List<AulaCourseMapping>): TaskItem {
        if (task.aulaFeedId.isBlank() || task.aulaCourseAssignment == "manual" ||
            (task.course.isNotBlank() && task.aulaCourseAssignment != "auto")) return task
        val remote = key(task.aulaCourseCategories)
        if (remote.isBlank()) return task
        val mapping = mappings.firstOrNull { it.feedId == task.aulaFeedId && it.remoteKey == remote }
        if (mapping != null && mapping.courseId.isBlank()) return task.copy(course = "", aulaCourseId = "", aulaCourseAssignment = "none")
        val candidates = if (mapping != null) courses.filter { it.id == mapping.courseId }
            else if (task.aulaCourseAssignment == "none") return task
            else courses.filter { course -> task.aulaCourseCategories.any {
                normalize(it) == normalize(course.name) || (course.abbreviation.isNotBlank() && normalize(it) == normalize(course.abbreviation))
            } }
        val match = candidates.singleOrNull()
        return if (match != null) task.copy(course = match.name, aulaCourseId = match.id, aulaCourseAssignment = "auto")
            else if (task.aulaCourseAssignment == "auto") task.copy(course = "", aulaCourseId = "", aulaCourseAssignment = "") else task
    }
    fun apply(snapshot: AppSnapshot, group: AulaCourseGroup, course: CourseItem?): AppSnapshot {
        require(groups(snapshot.tasks).any { it.feedId == group.feedId && it.key == group.key }) { "El grupo cambió. Vuelve a revisar los cursos." }
        val existing = course?.let { candidate -> snapshot.courses.firstOrNull { it.id == candidate.id } }
        if (course != null && existing == null) require(CourseExtractor.validation(course, snapshot.courses) == null) { "Revisa el nombre y la abreviatura; no se puede duplicar un curso." }
        val courses = if (course != null && existing == null) snapshot.courses + course else snapshot.courses
        val mappings = snapshot.aulaCourseMappings.filterNot { it.feedId == group.feedId && it.remoteKey == group.key } + AulaCourseMapping(group.feedId, group.key, course?.id.orEmpty())
        return snapshot.copy(courses = courses, aulaCourseMappings = mappings,
            tasks = snapshot.tasks.map { assign(it, courses, mappings) })
    }
}
