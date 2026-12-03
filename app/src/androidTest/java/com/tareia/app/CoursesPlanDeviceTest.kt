package com.tareia.app

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class CoursesPlanDeviceTest {
    private val base get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val files = mutableListOf<File>()
    private val names = mutableSetOf<String>()
    private val isolated get() = object : ContextWrapper(base) {
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
            val key = "audit_courses_plan_$name"; names += key
            return base.getSharedPreferences(key, mode)
        }
    }
    private fun file(extension: String): File = File.createTempFile("fixture_", extension, File(base.cacheDir, "course_photos").apply { mkdirs() }).also { files += it }
    private fun uri(file: File) = FileProvider.getUriForFile(base, "${base.packageName}.coursephotos", file)
    private fun zipXml(xml: String): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip -> zip.putNextEntry(ZipEntry("word/document.xml")); zip.write(xml.toByteArray()); zip.closeEntry() }
        return output.toByteArray()
    }
    @After fun cleanup() {
        files.forEach { it.delete() }
        names.forEach { base.getSharedPreferences(it, 0).edit().clear().commit() }
    }
    @Test fun realImageOcrFindsTwoCourseNames() {
        val bitmap = Bitmap.createBitmap(1600, 900, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap); canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 70f }
        canvas.drawText("CURSOS", 80f, 140f, paint)
        canvas.drawText("Calculo Diferencial", 80f, 300f, paint)
        canvas.drawText("Programacion II", 80f, 460f, paint)
        val image = file(".png")
        image.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
        val text = CourseDocumentReader.extract(base, uri(image))
        val names = CourseExtractor.extract(text, emptyList()).map(::courseKey)
        File(base.getExternalFilesDir(null), "fixture_course_ocr.txt").writeText(text + "\nCandidatos: " + names.joinToString(" | "))
        assertTrue("El OCR debe reconocer el primer curso de la imagen ficticia", names.any { it.contains("calculo diferencial") })
        assertTrue("El OCR debe reconocer el nombre base del segundo curso; el numeral se revisa en el formulario", names.any { it.startsWith("programacion") })
        assertEquals("La foto ficticia contiene dos cursos, no un único nombre combinado", 2, names.size)
    }
    @Test fun realPdfOcrAndWordTextProduceCourseCandidates() {
        val pdf = file(".pdf")
        val document = PdfDocument()
        try {
            val page = document.startPage(PdfDocument.PageInfo.Builder(800, 600, 1).create())
            page.canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 34f }
            page.canvas.drawText("CURSOS", 40f, 80f, paint)
            page.canvas.drawText("Fisica General", 40f, 160f, paint)
            document.finishPage(page); pdf.outputStream().use(document::writeTo)
        } finally { document.close() }
        assertTrue(CourseExtractor.extract(CourseDocumentReader.extract(base, uri(pdf)), emptyList()).any { courseKey(it).contains("fisica general") })
        val word = file(".docx")
        word.writeBytes(zipXml("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body><w:p><w:r><w:t>Cálculo </w:t></w:r><w:r><w:t>Integral</w:t></w:r></w:p><w:p><w:r><w:t>Programación II</w:t></w:r></w:p></w:body></w:document>"""))
        assertEquals(listOf("Cálculo Integral", "Programación II"), CourseExtractor.extract(CourseDocumentReader.extract(base, uri(word)), emptyList()))
    }
    @Test fun txtCsvAreBoundedAndDamagedWordIsRejected() {
        val csv = file(".csv").apply { writeText("Curso;Créditos\nMatemática;3\nFísica General;4") }
        assertEquals(2, CourseExtractor.extract(CourseDocumentReader.extract(base, uri(csv)), emptyList()).size)
        val large = file(".txt").apply { writeText("x".repeat(120_001)) }
        assertThrows(IllegalArgumentException::class.java) { CourseDocumentReader.extract(base, uri(large)) }
        assertThrows(IllegalArgumentException::class.java) { CourseDocumentReader.readDocx(ByteArrayInputStream("dañado".toByteArray())) }
        val entity = """<!DOCTYPE x [<!ENTITY secret SYSTEM "file:///unavailable">]><x>&secret;</x>"""
        assertThrows(IllegalArgumentException::class.java) { CourseDocumentReader.readDocx(ByteArrayInputStream(zipXml(entity))) }
    }
    @Test fun courseReviewDraftIsEncryptedRestoredAndBoundToOwner() {
        val context = isolated
        val state = CourseImportState(text = "fixture-private-text", candidates = listOf("Cálculo", "Física"), index = 1, created = 1, reviewing = true,
            draft = CourseItem(name = "Física corregida", abbreviation = "FC", priority = 5, difficulty = 2))
        CourseImportStore.save(context, "fixture@example.invalid", state)
        assertEquals(state, CourseImportStore.load(context, "fixture@example.invalid"))
        assertTrue(CourseImportStore.load(context, "other@example.invalid").candidates.isEmpty())
        val raw = context.getSharedPreferences("tareia_course_import", 0).all.values.joinToString()
        assertFalse(raw.contains("fixture-private-text")); assertFalse(raw.contains("Cálculo"))
    }
    @Test fun planPreviewRoundTripKeepsDraftIdentityAndExactDeadline() {
        val task = TaskItem(title = "Fixture", dueDate = "2030-01-01", dueAtMillis = 1893492000000, dueHasTime = true)
        val preview = PlanPreview(task, listOf(StudySession(taskId = task.id, title = task.title, date = "2030-01-01", startMinute = 600)), true, false)
        assertEquals(preview, PlanPreviewCodec.decode(PlanPreviewCodec.encode(preview)))
    }
    @Test fun failedPlanConfirmationDoesNotPersistAnOrphanAudioTask() {
        val context = isolated
        val original = AppSnapshot(tasks = listOf(TaskItem(title = "Existente", dueDate = "2030-01-01")))
        AppStore.save(context, original)
        val preview = PlanPreview(TaskItem(title = "Audio", dueDate = "2030-01-01"), emptyList(), true, true)
        assertThrows(IllegalArgumentException::class.java) { AppStore.update(context) { PlanRules.confirm(it, preview) } }
        assertEquals(original, AppStore.load(context))
    }
}
