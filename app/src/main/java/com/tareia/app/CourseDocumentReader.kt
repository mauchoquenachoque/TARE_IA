package com.tareia.app

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

internal object CourseDocumentReader {
    const val MAX_BYTES = 20_000_000
    fun extract(context: Context, uri: Uri): String {
        val mime = context.contentResolver.getType(uri).orEmpty()
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0).orEmpty() else ""
        }.orEmpty()
        val suffix = when {
            mime == "application/pdf" || name.endsWith(".pdf", true) -> ".pdf"
            mime == "application/vnd.openxmlformats-officedocument.wordprocessingml.document" || name.endsWith(".docx", true) -> ".docx"
            mime in setOf("text/plain", "text/csv", "application/csv") || name.endsWith(".txt", true) || name.endsWith(".csv", true) -> ".txt"
            mime.startsWith("image/") -> ".image"
            else -> throw IllegalArgumentException("Elige una imagen, PDF, Word .docx, TXT o CSV. Los archivos .doc deben guardarse como .docx o PDF.")
        }
        val file = File.createTempFile("course_read_", suffix, context.cacheDir)
        try {
            val input = context.contentResolver.openInputStream(uri) ?: error("Archivo no disponible")
            input.use { source -> file.outputStream().use { target ->
                val buffer = ByteArray(8192); var total = 0
                while (true) {
                    val count = source.read(buffer); if (count < 0) break
                    total += count; require(total <= MAX_BYTES) { "El archivo supera 20 MB. Usa un documento más pequeño." }
                    target.write(buffer, 0, count)
                }
            } }
            return when (suffix) {
                ".docx" -> file.inputStream().use(::readDocx)
                ".txt" -> file.inputStream().bufferedReader(Charsets.UTF_8).use { reader ->
                    val output = StringBuilder(); val buffer = CharArray(4096)
                    while (true) {
                        val count = reader.read(buffer); if (count < 0) break
                        output.append(buffer, 0, count)
                        require(output.length <= 120_000) { "El texto supera 120 000 caracteres. Divide la lista de cursos." }
                    }
                    output.toString().removePrefix("\uFEFF")
                }
                else -> DocumentProcessor.extractText(context, Uri.fromFile(file)).take(120_000)
            }
        } finally { file.delete() }
    }

    internal fun readDocx(input: InputStream): String {
        ZipInputStream(input).use { zip ->
            var expanded = 0L
            while (true) {
                val entry = zip.nextEntry ?: break
                val bytes = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = zip.read(buffer); if (count < 0) break
                    expanded += count
                    require(expanded <= 8_000_000) { "El Word contiene demasiados datos. Exporta solo la lista de cursos a PDF o TXT." }
                    if (entry.name == "word/document.xml") bytes.write(buffer, 0, count)
                }
                if (entry.name == "word/document.xml") {
                    val xml = bytes.toString("UTF-8")
                    require(!xml.contains("<!DOCTYPE", true) && !xml.contains("<!ENTITY", true)) { "El Word no es compatible." }
                    val parser = Xml.newPullParser()
                    parser.setInput(xml.reader())
                    val output = StringBuilder(); var inText = false
                    while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                        when (parser.eventType) {
                            XmlPullParser.START_TAG -> when (parser.name.substringAfter(':')) {
                                "t" -> inText = true
                                "tab" -> output.append('\t')
                                "br" -> output.append('\n')
                            }
                            XmlPullParser.TEXT -> if (inText) output.append(parser.text)
                            XmlPullParser.END_TAG -> when (parser.name.substringAfter(':')) {
                                "t" -> inText = false
                                "p", "tr" -> output.append('\n')
                                "tc" -> output.append('\t')
                            }
                        }
                        require(output.length <= 120_000) { "El documento tiene demasiado texto. Divide la lista de cursos." }
                        parser.next()
                    }
                    return output.toString()
                }
            }
        }
        throw IllegalArgumentException("El archivo no contiene un documento Word válido.")
    }
}
