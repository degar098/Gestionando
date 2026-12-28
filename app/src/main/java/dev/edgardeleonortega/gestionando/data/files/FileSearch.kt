package dev.edgardeleonortega.gestionando.data.files

import java.io.File
import java.text.Normalizer
import java.util.Locale

/** Search by name: ignores case and accents, and the words can go in any order. */
object FileSearch {

    const val MAX_RESULTS = 500
    private const val REPORT_EVERY_MS = 200
    private val COMBINING_MARKS = Regex("\\p{Mn}+")
    private val WHITESPACE = Regex("\\s+")

    /** "Crónica de una Muerte" -> "cronica de una muerte" (ñ becomes n). */
    fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(COMBINING_MARKS, "").lowercase(Locale.ROOT)

    fun words(query: String): List<String> = normalize(query).split(WHITESPACE).filter { it.isNotEmpty() }

    fun matches(name: String, words: List<String>): Boolean {
        val normalized = normalize(name)
        return words.all { it in normalized }
    }

    /** Calls [onResults] as matches appear, with the full list so far. */
    suspend fun search(
        roots: List<File>,
        query: String,
        category: FileCategory?,
        showHidden: Boolean,
        exclude: Set<String>,
        onResults: (List<FileItem>) -> Unit,
    ): List<FileItem> {
        val words = words(query)
        val results = mutableListOf<FileItem>()
        var lastReport = 0L
        fun visible(file: File) = file.absolutePath !in exclude && (showHidden || !file.name.startsWith("."))
        for (root in roots) {
            FileOps.walk(root, enter = { (it == root || visible(it)) && results.size < MAX_RESULTS }) { file ->
                if (file == root || results.size >= MAX_RESULTS || !visible(file) || !matches(file.name, words)) return@walk
                if (category != null) {
                    val isFolder = file.isDirectory
                    if (isFolder != (category == FileCategory.FOLDER)) return@walk
                    if (!isFolder && FileCategory.of(file.name) != category) return@walk
                }
                results += FileItem.of(file)
                val now = System.currentTimeMillis()
                if (now - lastReport > REPORT_EVERY_MS) {
                    lastReport = now
                    onResults(results.toList())
                }
            }
        }
        return results
    }
}
