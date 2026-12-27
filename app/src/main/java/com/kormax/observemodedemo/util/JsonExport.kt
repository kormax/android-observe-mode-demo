package com.kormax.observemodedemo.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import kotlin.time.Duration.Companion.hours
import org.json.JSONObject

private val sharedFileLifetime = 1.hours

/** Returns a share sheet for [content] written to a temporary file. */
fun createJsonFileChooser(
    context: Context,
    fileName: String,
    title: String,
    content: String,
): Intent {
    val directory = File(context.cacheDir, "exports").apply { mkdirs() }
    val oldestAllowed = System.currentTimeMillis() - sharedFileLifetime.inWholeMilliseconds
    // Receiving apps may still be reading recently shared files.
    directory.listFiles()?.filter { it.lastModified() < oldestAllowed }?.forEach { it.delete() }

    val file = directory.resolve(fileName)
    file.writeText(content)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    return Intent.createChooser(
        Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TITLE, title)
        },
        title,
    )
}

fun Any?.orJsonNull(): Any = this ?: JSONObject.NULL
