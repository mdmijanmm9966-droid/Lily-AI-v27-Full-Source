package com.lily.ai.power

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager

/**
 * লিলি AI অ্যাপের ব্যাটারি খরচ কমানোর জন্য স্মার্ট পাওয়ার ম্যানেজার।
 */
object LilyBatterySaver {

    /**
     * ফোনের বর্তমান ব্যাটারি কত শতাংশ আছে তা বের করে।
     */
    fun getBatteryPercentage(context: Context): Int {
        return try {
            val ifilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val batteryStatus: Intent? = context.registerReceiver(null, ifilter)
            val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0) (level * 100 / scale) else 100
        } catch (_: Exception) {
            100
        }
    }

    /**
     * ফোন চার্জে লাগানো আছে কি না তা চেক করে।
     */
    fun isCharging(context: Context): Boolean {
        return try {
            val ifilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val batteryStatus: Intent? = context.registerReceiver(null, ifilter)
            val status = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        } catch (_: Exception) {
            false
        }
    }

    /**
     * ফোনের স্ক্রিন এখন চালু আছে কি না তা দেখে।
     */
    fun isScreenOn(context: Context): Boolean {
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.isInteractive
        } catch (_: Exception) {
            true
        }
    }

    /**
     * ব্যাকগ্রাউন্ডে নিউজ ফেচ বা ভারী কাজ চালানো উচিত কি না তা সিদ্ধান্ত নেয়।
     * স্ক্রিন অফ থাকলে বা চার্জ ২০%-এর নিচে থাকলে (চার্জে না থাকলে) কাজ স্থগিত রাখবে।
     */
    fun shouldRunBackgroundTask(context: Context, isPlayingAudio: Boolean = false): Boolean {
        if (isPlayingAudio) return true // ব্যাকগ্রাউন্ডে গান/নিউজ চললে বন্ধ করবে না
        if (!isScreenOn(context)) return false
        val battery = getBatteryPercentage(context)
        if (battery <= 20 && !isCharging(context)) return false
        return true
    }
}
