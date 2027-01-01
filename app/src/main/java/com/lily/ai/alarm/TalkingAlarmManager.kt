package com.lily.ai.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

data class TalkingAlarm(
    val id: Int,
    val hour: Int,
    val minute: Int,
    val dayOfWeek: Int, // 0 = প্রতিদিন, নতুবা Calendar.SUNDAY..SATURDAY
    val message: String,
    val isEnabled: Boolean = true
)

/**
 * সময়, দিন ও বার্তাসহ কথা বলা অ্যালার্ম সেট, স্নুজ, বদলানো ও মুছে ফেলার ম্যানেজার।
 */
class TalkingAlarmManager(private val context: Context) {

    private val prefs = context.getSharedPreferences("lily_talking_alarms", Context.MODE_PRIVATE)
    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val KEY_ALARMS = "alarms_json"

    fun getAllAlarms(): MutableList<TalkingAlarm> {
        val raw = prefs.getString(KEY_ALARMS, null) ?: return mutableListOf()
        val list = mutableListOf<TalkingAlarm>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    TalkingAlarm(
                        id = o.getInt("id"),
                        hour = o.getInt("hour"),
                        minute = o.getInt("minute"),
                        dayOfWeek = o.optInt("dayOfWeek", 0),
                        message = o.getString("message"),
                        isEnabled = o.optBoolean("isEnabled", true)
                    )
                )
            }
        } catch (_: Exception) {}
        return list
    }

    fun saveOrUpdateAlarm(alarm: TalkingAlarm) {
        val list = getAllAlarms().filterNot { it.id == alarm.id }.toMutableList()
        list.add(alarm)
        saveList(list)
        if (alarm.isEnabled) {
            scheduleAlarm(alarm)
        } else {
            cancelSystemAlarm(alarm.id)
        }
    }

    fun deleteAlarm(id: Int) {
        cancelSystemAlarm(id)
        val list = getAllAlarms().filterNot { it.id == id }
        saveList(list)
    }

    fun snoozeAlarm(alarm: TalkingAlarm, minutes: Int = 5) {
        val triggerTime = System.currentTimeMillis() + minutes * 60 * 1000L
        val pi = createPendingIntent(alarm)
        setExactWakeUp(triggerTime, pi)
    }

    private fun scheduleAlarm(alarm: TalkingAlarm) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, alarm.hour)
            set(Calendar.MINUTE, alarm.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (alarm.dayOfWeek in Calendar.SUNDAY..Calendar.SATURDAY) {
                set(Calendar.DAY_OF_WEEK, alarm.dayOfWeek)
            }
            if (timeInMillis <= System.currentTimeMillis()) {
                add(if (alarm.dayOfWeek == 0) Calendar.DAY_OF_YEAR else Calendar.WEEK_OF_YEAR, 1)
            }
        }
        val pi = createPendingIntent(alarm)
        setExactWakeUp(cal.timeInMillis, pi)
    }

    private fun setExactWakeUp(triggerAtMillis: Long, pi: PendingIntent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        } else {
            alarmManager.setExact(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        }
    }

    private fun cancelSystemAlarm(id: Int) {
        val intent = Intent(context, LilyAlarmReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(pi)
    }

    private fun createPendingIntent(alarm: TalkingAlarm): PendingIntent {
        val intent = Intent(context, LilyAlarmReceiver::class.java).apply {
            putExtra("alarm_id", alarm.id)
            putExtra("alarm_message", alarm.message)
        }
        return PendingIntent.getBroadcast(
            context,
            alarm.id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun saveList(list: List<TalkingAlarm>) {
        val arr = JSONArray()
        for (a in list) {
            arr.put(JSONObject().apply {
                put("id", a.id)
                put("hour", a.hour)
                put("minute", a.minute)
                put("dayOfWeek", a.dayOfWeek)
                put("message", a.message)
                put("isEnabled", a.isEnabled)
            })
        }
        prefs.edit().putString(KEY_ALARMS, arr.toString()).apply()
    }
}
