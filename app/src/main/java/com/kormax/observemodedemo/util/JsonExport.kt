package com.kormax.observemodedemo.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import kotlin.time.Duration.Companion.hours
import org.json.JSONObject

private val sharedFileLifetime = 1.hours

/** Writes [content] to a temporary file that can be shared with other apps. */
fun writeSharedFile(context: Context, fileName: String, content: String): Uri {
    val directory = File(context.cacheDir, "exports").apply { mkdirs() }
    val oldestAllowed = System.currentTimeMillis() - sharedFileLifetime.inWholeMilliseconds
    // Receiving apps may still be reading recently shared files.
    directory.listFiles()?.filter { it.lastModified() < oldestAllowed }?.forEach { it.delete() }

    val file = directory.resolve(fileName)
    file.writeText(content)
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

/** Returns a share sheet for JSON [files]. */
fun createJsonFileChooser(title: String, files: List<Uri>): Intent {
    val intent =
        if (files.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, files.single())
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE)
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(files))
        }
    return Intent.createChooser(
        intent.apply {
            type = "application/json"
            // Share sheet reads the files through ClipData.
            clipData =
                ClipData.newRawUri(null, files.first()).apply {
                    files.drop(1).forEach { addItem(ClipData.Item(it)) }
                }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TITLE, title)
        },
        title,
    )
}

fun Any?.orJsonNull(): Any = this ?: JSONObject.NULL
