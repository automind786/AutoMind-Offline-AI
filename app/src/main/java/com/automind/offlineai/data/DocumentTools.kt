package com.automind.offlineai.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipInputStream
import kotlin.math.ln

/** Reads a local document and picks the passages that answer a question (fully offline). */
object DocumentTools {
    private const val MAX_BYTES = 4_000_000
    private val wordRegex = Regex("[\\p{L}\\p{M}\\p{N}]+")

    data class LoadedDocument(val name: String, val chunks: List<String>, val characters: Int)

    fun load(context: Context, uri: Uri): LoadedDocument {
        val name = displayName(context, uri)
        val lower = name.lowercase()
        if (lower.endsWith(".pdf")) {
            throw IOException("PDF files are not supported offline yet. Save the PDF as .txt or .docx and attach that.")
        }
        val bytes = context.contentResolver.openInputStream(uri)?.use { readLimited(it) }
            ?: throw IOException("Could not open this file.")
        val text = when {
            lower.endsWith(".docx") -> docxText(bytes)
            lower.endsWith(".html") || lower.endsWith(".htm") -> stripTags(String(bytes, Charsets.UTF_8))
            else -> String(bytes, Charsets.UTF_8)
        }.replace("\r\n", "\n").trim()
        if (text.length < 5) throw IOException("No readable text found in this file.")
        return LoadedDocument(name, chunk(text), text.length)
    }

    private fun displayName(context: Context, uri: Uri): String {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) return c.getString(0) ?: "document"
            }
        }
        return uri.lastPathSegment ?: "document"
    }

    private fun readLimited(input: java.io.InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > MAX_BYTES) throw IOException("File is too large (limit 4 MB).")
        }
        return out.toByteArray()
    }

    private fun docxText(bytes: ByteArray): String {
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == "word/document.xml") {
                    val xml = String(zip.readBytes(), Charsets.UTF_8)
                    return decodeEntities(
                        xml.replace("</w:p>", "\n").replace("<w:tab/>", "\t").replace("<w:br/>", "\n")
                            .replace(Regex("<[^>]+>"), "")
                    )
                }
            }
        }
        throw IOException("This .docx file has no readable text.")
    }

    private fun stripTags(html: String): String = decodeEntities(
        html.replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ").replace(Regex("<[^>]+>"), " ")
    )

    private fun decodeEntities(s: String) = s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&apos;", "'").replace("&#39;", "'")

    /** Paragraph-aware chunks of roughly 700 characters. */
    fun chunk(text: String): List<String> {
        val out = ArrayList<String>()
        val current = StringBuilder()
        fun flush() { if (current.isNotBlank()) out.add(current.toString().trim()); current.setLength(0) }
        for (paragraph in text.split(Regex("\n\\s*\n|\n"))) {
            val p = paragraph.trim()
            if (p.isEmpty()) continue
            if (p.length > 900) {
                flush()
                var start = 0
                while (start < p.length) {
                    var end = minOf(start + 800, p.length)
                    if (end < p.length) {
                        val space = p.lastIndexOf(' ', end)
                        if (space > start + 400) end = space
                    }
                    out.add(p.substring(start, end).trim())
                    start = end
                }
            } else {
                if (current.length + p.length > 700) flush()
                current.append(p).append('\n')
            }
        }
        flush()
        return out
    }

    private fun terms(s: String): List<String> =
        wordRegex.findAll(s.lowercase()).map { it.value }.filter { it.length > 1 }.toList()

    /** Returns the prompt block with the most relevant passages for [query]. */
    fun buildContext(name: String, chunks: List<String>, query: String, maxChars: Int = 2600): String {
        if (chunks.isEmpty()) return ""
        val total = chunks.sumOf { it.length }
        val selected: List<String> = if (total <= maxChars) chunks else {
            val queryTerms = terms(query).toSet()
            val chunkTerms = chunks.map { terms(it) }
            val df = HashMap<String, Int>()
            chunkTerms.forEach { list -> list.toSet().forEach { df[it] = (df[it] ?: 0) + 1 } }
            val n = chunks.size.toDouble()
            val scored = chunks.indices.map { i ->
                val tf = chunkTerms[i].groupingBy { it }.eachCount()
                var score = 0.0
                for (t in queryTerms) {
                    val f = tf[t] ?: continue
                    score += (1 + ln(f.toDouble())) * ln(1 + n / (1 + (df[t] ?: 0)))
                }
                i to score
            }
            val picked = ArrayList<Int>()
            var used = 0
            for ((i, score) in scored.sortedByDescending { it.second }) {
                if (score <= 0.0 && picked.isNotEmpty()) break
                if (used + chunks[i].length > maxChars && picked.isNotEmpty()) continue
                picked.add(i); used += chunks[i].length
                if (used >= maxChars) break
            }
            if (picked.isEmpty()) picked.add(0)
            picked.sorted().map { chunks[it] }
        }
        return buildString {
            append("DOCUMENT \"").append(name).append("\" (excerpts). ")
            append("If the question is about this document, answer ONLY from these excerpts and quote numbers and names exactly. ")
            append("If the answer is not in them, say it is not in the document.\n---\n")
            append(selected.joinToString("\n...\n"))
            append("\n---")
        }
    }
}
