package com.lily.ai.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Calendar
import java.util.regex.Pattern

/**
 * লিলির ভয়েস/টেক্সট কমান্ড অ্যালার্ম শিডিউলার।
 * উদাহরণ: "মিজান আটটা বাজে দোকানে যাওয়ার টাইম হইছে" বা "8:30 এ ওষুধ খাওয়ার এলার্ম দাও"
 * -> নির্ধারিত সময়ে LilyAlarmReceiver-কে ট্রিগার করবে এবং সেই exact মেসেজটিই TTS দিয়ে বাজিয়ে শোনাবে।
 */
class LilyAlarmScheduler(private val context: Context) {

    data class ParsedAlarm(
        val hour24: Int,
        val minute: Int,
        val spokenMessage: String
    )

    fun scheduleAlarm(hour24: Int, minute: Int, message: String): Long {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour24)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        val requestCode = (hour24 * 100 + minute)
        val intent = Intent(context, LilyAlarmReceiver::class.java).apply {
            putExtra(LilyAlarmReceiver.EXTRA_MESSAGE, message)
            putExtra(LilyAlarmReceiver.EXTRA_ALARM_ID, requestCode)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    calendar.timeInMillis,
                    pendingIntent
                )
            } else {
                alarmManager.setExact(
                    AlarmManager.RTC_WAKEUP,
                    calendar.timeInMillis,
                    pendingIntent
                )
            }
        } catch (_: SecurityException) {
            alarmManager.set(AlarmManager.RTC_WAKEUP, calendar.timeInMillis, pendingIntent)
        }

        return calendar.timeInMillis
    }

    /**
     * বাংলা বা ইংরেজি টেক্সট/ভয়েস কমান্ড থেকে সময় এবং মেসেজ আলাদা করে।
     */
    fun parseAlarmCommand(rawCommand: String): ParsedAlarm? {
        val normalized = normalizeBengaliDigits(rawCommand)

        // ১. সংখ্যায় সময় খোঁজা (যেমন: 8:30, 8টা, 10টা, 20:00)
        val timePattern = Pattern.compile("(\\d{1,2})(?::(\\d{2}))?\\s*(টা|বাজে|am|pm|এ|টার)?")
        val matcher = timePattern.matcher(normalized.lowercase())
        if (matcher.find()) {
            var hour = matcher.group(1)?.toIntOrNull() ?: return null
            val minute = matcher.group(2)?.toIntOrNull() ?: 0
            val amPm = matcher.group(3) ?: ""

            if (amPm.contains("pm") && hour < 12) hour += 12
            if (amPm.contains("am") && hour == 12) hour = 0
            if (hour !in 0..23 || minute !in 0..59) return null

            return ParsedAlarm(hour, minute, rawCommand.trim())
        }

        // ২. বাংলা কথায় ঘণ্টার নাম থাকলে তা ধরা
        val wordHours = mapOf(
            "একটা" to 1, "দুইটা" to 2, "তিনটা" to 3, "চারটা" to 4,
            "পাঁচটা" to 5, "ছয়টা" to 6, "সাতটা" to 7, "আটটা" to 8,
            "নয়টা" to 9, "দশটা" to 10, "এগারোটা" to 11, "বারোটা" to 12
        )
        for ((word, h) in wordHours) {
            if (rawCommand.contains(word)) {
                return ParsedAlarm(h, 0, rawCommand.trim())
            }
        }

        return null
    }

    private fun normalizeBengaliDigits(input: String): String {
        val bn = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')
        val en = charArrayOf('0', '1', '2', '3', '4', '5', '6', '7', '8', '9')
        var out = input
        for (i in bn.indices) {
            out = out.replace(bn[i], en[i])
        }
        return out
    }
}
