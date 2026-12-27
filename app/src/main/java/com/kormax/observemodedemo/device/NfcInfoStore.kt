package com.kormax.observemodedemo.device

import android.content.Context
import android.nfc.NfcAdapter
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Holds [NfcInfo] and remembers the capabilities for when they cannot be queried. */
class NfcInfoStore private constructor(private val context: Context) {
    private val preferences = context.getSharedPreferences("nfc_info", Context.MODE_PRIVATE)
    private val refreshMutex = Mutex()

    /** Holds remembered capabilities until the first [refresh]. */
    var info by mutableStateOf(loadInfo())
        private set

    suspend fun refresh(): NfcInfo =
        withContext(Dispatchers.IO) {
            refreshMutex.withLock {
                val remembered = loadInfo()
                val adapter = NfcAdapter.getDefaultAdapter(context)
                val refreshed =
                    remembered.copy(
                        isNfcEnabled = queryNfcAdapter(adapter) { isEnabled } == true,
                        isObserveModeSupported =
                            querySupport(adapter) { isObserveModeSupported }
                                ?: remembered.isObserveModeSupported,
                        isExitFramesSupported =
                            querySupport(adapter) {
                                if (hasBaklava1Apis) isExitFramesSupported else null
                            } ?: remembered.isExitFramesSupported,
                        isReaderModeAnnotationSupported =
                            querySupport(adapter) {
                                if (hasCinnamonBunApis) isReaderModeAnnotationSupported else null
                            } ?: remembered.isReaderModeAnnotationSupported,
                        isPowerSavingModeSupported =
                            querySupport(adapter) {
                                if (hasBaklava1Apis) isPowerSavingModeSupported else null
                            } ?: remembered.isPowerSavingModeSupported,
                    )
                saveCapabilities(refreshed)
                info = refreshed
                refreshed
            }
        }

    /** Returns null while NFC is off, when most support checks return false. */
    private fun querySupport(adapter: NfcAdapter?, query: NfcAdapter.() -> Boolean?): Boolean? =
        // NFC may be turned off during the query.
        queryNfcAdapter(adapter) { query().takeIf { isEnabled } }

    private fun loadInfo(): NfcInfo {
        val module = findNfcModuleInfo(context)
        val isCurrent = preferences.getString(SOFTWARE_VERSION, null) == softwareVersion(module)
        fun loadFlag(key: String) =
            if (isCurrent && preferences.contains(key)) preferences.getBoolean(key, false) else null

        return NfcInfo(
            isNfcEnabled = null,
            isObserveModeSupported = loadFlag(OBSERVE_MODE_SUPPORTED),
            isExitFramesSupported =
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) {
                    false
                } else {
                    loadFlag(EXIT_FRAMES_SUPPORTED)
                },
            isReaderModeAnnotationSupported = loadFlag(ANNOTATIONS_SUPPORTED),
            isPowerSavingModeSupported = loadFlag(POWER_SAVING_MODE_SUPPORTED),
            module = module,
        )
    }

    private fun saveCapabilities(info: NfcInfo) = preferences.edit {
        clear()
        putString(SOFTWARE_VERSION, softwareVersion(info.module))
        info.isObserveModeSupported?.let { putBoolean(OBSERVE_MODE_SUPPORTED, it) }
        info.isExitFramesSupported?.let { putBoolean(EXIT_FRAMES_SUPPORTED, it) }
        info.isReaderModeAnnotationSupported?.let { putBoolean(ANNOTATIONS_SUPPORTED, it) }
        info.isPowerSavingModeSupported?.let { putBoolean(POWER_SAVING_MODE_SUPPORTED, it) }
    }

    companion object {
        private const val SOFTWARE_VERSION = "software_version"
        private const val OBSERVE_MODE_SUPPORTED = "observe_mode_supported"
        private const val EXIT_FRAMES_SUPPORTED = "exit_frames_supported"
        private const val ANNOTATIONS_SUPPORTED = "annotations_supported"
        private const val POWER_SAVING_MODE_SUPPORTED = "power_saving_mode_supported"

        private var instance: NfcInfoStore? = null

        @Synchronized
        fun getInstance(context: Context): NfcInfoStore =
            instance ?: NfcInfoStore(context.applicationContext).also { instance = it }
    }
}

private val hasBaklava1Apis
    get() =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA &&
            Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1

private val hasCinnamonBunApis
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN

/** Identifies the software that determines the NFC capabilities. */
private fun softwareVersion(module: NfcModuleInfo?) = "${Build.FINGERPRINT} ${module?.versionCode}"
