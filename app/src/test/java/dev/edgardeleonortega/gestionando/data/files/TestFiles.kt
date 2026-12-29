package dev.edgardeleonortega.gestionando.data.files

import java.io.File

/** Creates a file inside this folder, with its parents if needed. */
fun File.file(path: String, content: String = ""): File =
    File(this, path).apply {
        parentFile?.mkdirs()
        writeText(content)
    }

fun File.names(): List<String> = list().orEmpty().sorted()
