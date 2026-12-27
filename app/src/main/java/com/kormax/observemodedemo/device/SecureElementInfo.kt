package com.kormax.observemodedemo.device

import android.content.Context
import android.se.omapi.Reader
import android.se.omapi.SEService
import android.util.Log
import com.kormax.observemodedemo.util.orJsonNull
import java.io.IOException
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

private const val TAG = "SecureElementInfo"
private val connectionTimeout = 3.seconds

/** A secure element slot. [atr] is null if the secure element does not provide it. */
class SecureElementInfo(
    val name: String,
    val isPresent: Boolean,
    val atr: ByteArray?,
)

/**
 * Returns null if the secure element service is unavailable. Must not be called on the main thread.
 */
suspend fun findSecureElementInfo(context: Context): List<SecureElementInfo>? {
    val connected = CompletableDeferred<Unit>()
    val service = SEService(context, Runnable::run) { connected.complete(Unit) }
    return try {
        withTimeoutOrNull(connectionTimeout) { connected.await() }
            ?.let { service.readers.map(::readSecureElementInfo) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: RuntimeException) {
        Log.e(TAG, "Secure element service disconnected", e)
        null
    } finally {
        service.shutdown()
    }
}

private fun readSecureElementInfo(reader: Reader): SecureElementInfo {
    val isPresent = reader.isSecureElementPresent
    return SecureElementInfo(
        name = reader.name,
        isPresent = isPresent,
        atr = if (isPresent) readAtr(reader) else null,
    )
}

private fun readAtr(reader: Reader): ByteArray? =
    try {
        val session = reader.openSession()
        try {
            session.atr
        } finally {
            session.close()
        }
    } catch (e: IOException) {
        Log.e(TAG, "Unable to open a session with ${reader.name}", e)
        null
    }

fun SecureElementInfo.toJson(): JSONObject =
    JSONObject()
        .put("name", name)
        .put("present", isPresent)
        .put("atr", atr?.toHexString().orJsonNull())
