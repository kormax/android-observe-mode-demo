package com.kormax.observemodedemo.settings

import android.content.Context
import android.nfc.NfcAdapter.FLAG_LISTEN_NFC_PASSIVE_A
import android.nfc.NfcAdapter.FLAG_LISTEN_NFC_PASSIVE_B
import android.nfc.NfcAdapter.FLAG_LISTEN_NFC_PASSIVE_F
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.kormax.observemodedemo.DisplayMode
import com.kormax.observemodedemo.nfc.PollingProfile
import org.json.JSONArray
import org.json.JSONObject

/** User settings persisted across app restarts. */
class AppSettings(context: Context) {
    private val preferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private var listenTechnologiesState by
        mutableIntStateOf(preferences.getInt(LISTEN_TECHNOLOGIES, DEFAULT_LISTEN_TECHNOLOGIES))
    private var barcodePollingState by
        mutableStateOf(preferences.getBoolean(BARCODE_POLLING, false))
    private var discoveryTechnologiesApplyState by
        mutableStateOf(
            DiscoveryTechnologiesApply.entries.find {
                it.name == preferences.getString(DISCOVERY_TECHNOLOGIES_APPLY, null)
            } ?: DiscoveryTechnologiesApply.ALWAYS,
        )
    private var observeModeOnStartState by
        mutableStateOf(preferences.getBoolean(OBSERVE_MODE_ON_START, true))

    private var defaultDisplayModeState by
        mutableStateOf(
            DisplayMode.entries.find {
                it.name == preferences.getString(DEFAULT_DISPLAY_MODE, null)
            } ?: DisplayMode.LOOP,
        )

    private var scanTimeoutState by
        mutableStateOf(
            ScanTimeout.entries.find { it.name == preferences.getString(SCAN_TIMEOUT, null) }
                ?: ScanTimeout.SECONDS_10,
        )

    private var saveInBackgroundState by
        mutableStateOf(preferences.getBoolean(SAVE_IN_BACKGROUND, false))
    private var exitProfilesState by
        mutableStateOf(
            preferences.getStringSet(EXIT_PROFILES, null).orEmpty().let { names ->
                PollingProfile.entries.filter { it.name in names }.toSet()
            },
        )
    private var exitTimeoutState by
        mutableStateOf(
            ExitTimeout.entries.find { it.name == preferences.getString(EXIT_TIMEOUT, null) }
                ?: ExitTimeout.NEVER,
        )
    private var exitAppState by
        mutableStateOf(
            ExitApp.entries.find { it.name == preferences.getString(EXIT_APP, null) }
                ?: ExitApp.NONE,
        )
    private var notifyInBackgroundState by
        mutableStateOf(preferences.getBoolean(NOTIFY_IN_BACKGROUND, false))

    /** Combination of `NfcAdapter.FLAG_LISTEN_NFC_PASSIVE_*` flags. */
    var listenTechnologies: Int
        get() = listenTechnologiesState
        set(value) {
            listenTechnologiesState = value
            preferences.edit { putInt(LISTEN_TECHNOLOGIES, value) }
        }

    var barcodePolling: Boolean
        get() = barcodePollingState
        set(value) {
            barcodePollingState = value
            preferences.edit { putBoolean(BARCODE_POLLING, value) }
        }

    var discoveryTechnologiesApply: DiscoveryTechnologiesApply
        get() = discoveryTechnologiesApplyState
        set(value) {
            discoveryTechnologiesApplyState = value
            preferences.edit { putString(DISCOVERY_TECHNOLOGIES_APPLY, value.name) }
        }

    var observeModeOnStart: Boolean
        get() = observeModeOnStartState
        set(value) {
            observeModeOnStartState = value
            preferences.edit { putBoolean(OBSERVE_MODE_ON_START, value) }
        }

    var defaultDisplayMode: DisplayMode
        get() = defaultDisplayModeState
        set(value) {
            defaultDisplayModeState = value
            preferences.edit { putString(DEFAULT_DISPLAY_MODE, value.name) }
        }

    var scanTimeout: ScanTimeout
        get() = scanTimeoutState
        set(value) {
            scanTimeoutState = value
            preferences.edit { putString(SCAN_TIMEOUT, value.name) }
        }

    var saveInBackground: Boolean
        get() = saveInBackgroundState && IS_BACKGROUND_SCANNING_SUPPORTED
        set(value) {
            saveInBackgroundState = value
            preferences.edit { putBoolean(SAVE_IN_BACKGROUND, value) }
        }

    /** Polling profiles that stop background collection. */
    var exitProfiles: Set<PollingProfile>
        get() = exitProfilesState
        set(value) {
            exitProfilesState = value
            preferences.edit { putStringSet(EXIT_PROFILES, value.map { it.name }.toSet()) }
        }

    var exitTimeout: ExitTimeout
        get() = exitTimeoutState
        set(value) {
            exitTimeoutState = value
            preferences.edit { putString(EXIT_TIMEOUT, value.name) }
        }

    var exitApp: ExitApp
        get() = exitAppState
        set(value) {
            exitAppState = value
            preferences.edit { putString(EXIT_APP, value.name) }
        }

    var notifyInBackground: Boolean
        get() = notifyInBackgroundState
        set(value) {
            notifyInBackgroundState = value
            preferences.edit { putBoolean(NOTIFY_IN_BACKGROUND, value) }
        }

    companion object {
        /** Android 15 does not report when the reader is gone. */
        val IS_BACKGROUND_SCANNING_SUPPORTED = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA

        private const val LISTEN_TECHNOLOGIES = "listen_technologies"
        private const val BARCODE_POLLING = "barcode_polling"
        private const val DISCOVERY_TECHNOLOGIES_APPLY = "discovery_technologies_apply"
        private const val OBSERVE_MODE_ON_START = "observe_mode_on_start"
        private const val DEFAULT_DISPLAY_MODE = "default_display_mode"
        private const val SCAN_TIMEOUT = "scan_timeout"
        private const val SAVE_IN_BACKGROUND = "save_in_background"
        private const val EXIT_PROFILES = "exit_profiles"
        private const val EXIT_TIMEOUT = "exit_timeout"
        private const val EXIT_APP = "exit_app"
        private const val NOTIFY_IN_BACKGROUND = "notify_in_background"

        private val DEFAULT_LISTEN_TECHNOLOGIES =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                // Observe Mode does not silence NFC-F on Android 16 and newer.
                FLAG_LISTEN_NFC_PASSIVE_A or FLAG_LISTEN_NFC_PASSIVE_B
            } else {
                FLAG_LISTEN_NFC_PASSIVE_A or FLAG_LISTEN_NFC_PASSIVE_B or FLAG_LISTEN_NFC_PASSIVE_F
            }
    }
}

fun AppSettings.toJson(): JSONObject =
    JSONObject()
        .put("defaultDisplayMode", defaultDisplayMode.name.lowercase())
        .put("observeModeOnStart", observeModeOnStart)
        .put(
            "listenTechnologies",
            JSONArray(
                listOf(
                        FLAG_LISTEN_NFC_PASSIVE_A to "A",
                        FLAG_LISTEN_NFC_PASSIVE_B to "B",
                        FLAG_LISTEN_NFC_PASSIVE_F to "F",
                    )
                    .filter { (flag, _) -> listenTechnologies and flag != 0 }
                    .map { (_, name) -> name },
            ),
        )
        .put("barcodePolling", barcodePolling)
        .put("discoveryTechnologiesApply", discoveryTechnologiesApply.name.lowercase())
        .put("scanTimeout", scanTimeout.name.lowercase())
        .put("saveInBackground", saveInBackground)
        .put("exitProfiles", JSONArray(exitProfiles.map { it.name.lowercase() }))
        .put("exitTimeout", exitTimeout.name.lowercase())
        .put("exitApp", exitApp.name.lowercase())
        .put("notifyInBackground", notifyInBackground)
