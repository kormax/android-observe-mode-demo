package com.kormax.observemodedemo

import android.nfc.cardemulation.HostApduService
import android.nfc.cardemulation.PollingFrame
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import com.kormax.observemodedemo.nfc.EmulationManager
import com.kormax.observemodedemo.scan.ScanCollector

private const val TAG = "ObserveModeHostApduService"

class ObserveModeHostApduService : HostApduService() {
    private val scanCollector by lazy { ScanCollector.getInstance(this) }
    private val emulationManager by lazy { EmulationManager.getInstance(this) }

    override fun onCreate() {
        super.onCreate()
        emulationManager.onServiceCreated()
    }

    override fun processCommandApdu(commandApdu: ByteArray, extras: Bundle?): ByteArray {
        Log.i(TAG, "processCommandApdu(${commandApdu.toHexString()}, ${extras})")
        return ByteArray(0)
    }

    override fun processPollingFrames(frames: List<PollingFrame>) {
        Log.i(TAG, "processPollingFrames received ${frames.size} frames")
        val at = SystemClock.elapsedRealtimeNanos()
        val delivery = frames.map { PollingLoopEvent(it, at) }
        scanCollector.add(delivery)
        emulationManager.onFramesReceived(delivery)
    }

    override fun onDeactivated(reason: Int) {
        Log.i(TAG, "onDeactivated(${reason})")
    }

    override fun onDestroy() {
        scanCollector.saveCurrentScan()
        super.onDestroy()
    }
}
