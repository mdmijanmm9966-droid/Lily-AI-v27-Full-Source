package com.lily.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * মাইক চালু হলে ব্লুটুথ হেডফোন/এয়ারপড যেন কেটে না যায়, সেজন্য।
 *
 * ব্যবহার:
 *   মাইক শুনতে শুরু করার আগে:  BluetoothAudioRoute.start(context)
 *   মাইক বন্ধ করার পর:         BluetoothAudioRoute.stop(context)
 *
 * Android 12+ এ BLUETOOTH_CONNECT পারমিশন রানটাইমে চাইতে হবে।
 * neededPermissions() সেই তালিকা দেয়, মাইকের পারমিশনের সাথে একসাথে চান।
 */
object BluetoothAudioRoute {

    private var prevMode = AudioManager.MODE_NORMAL
    private var active = false

    /** মাইকের পারমিশনের সাথে এগুলোও চান */
    fun neededPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.BLUETOOTH_CONNECT)
        else
            arrayOf(Manifest.permission.RECORD_AUDIO)

    private fun hasBtPermission(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun start(ctx: Context) {
        if (active) return
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        prevMode = am.mode
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        if (hasBtPermission(ctx)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val bt = am.availableCommunicationDevices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                }
                if (bt != null) am.setCommunicationDevice(bt)
            } else if (am.isBluetoothScoAvailableOffCall) {
                am.startBluetoothSco()
                am.isBluetoothScoOn = true
            }
        }
        active = true
    }

    @Suppress("DEPRECATION")
    fun stop(ctx: Context) {
        if (!active) return
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            am.clearCommunicationDevice()
        } else {
            am.stopBluetoothSco()
            am.isBluetoothScoOn = false
        }
        am.mode = prevMode
        active = false
    }
}
