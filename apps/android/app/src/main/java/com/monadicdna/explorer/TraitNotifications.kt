package com.monadicdna.explorer

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.time.ZonedDateTime
import java.lang.Math.floorMod

/** The small notification queue intentionally contains only study IDs and trait names. */
class TraitNotifications(private val context: Context) {
    private val prefs = context.getSharedPreferences("trait-notifications", Context.MODE_PRIVATE)
    private val alarms = context.getSystemService(AlarmManager::class.java)

    val enabled: Boolean get() = prefs.getBoolean(ENABLED, true)
    fun canNotify(): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    var weeklyEnabled: Boolean
        get() = prefs.getBoolean("weeklyDigest",true)
        set(value) {
            prefs.edit().putBoolean("weeklyDigest",value).apply()
            schedule()
        }

    fun setEnabled(on: Boolean) {
        prefs.edit().putBoolean(ENABLED, on).apply()
        if (!on) clear()
        schedule()
    }

    fun scheduledStudy(day: Long): Int? {
        if (!enabled) return null
        val queue = runCatching { JSONArray(prefs.getString(QUEUE, "[]")) }.getOrNull() ?: return null
        if (queue.length() == 0) return null
        return queue.optJSONObject(floorMod(day, queue.length().toLong()).toInt())?.optInt("studyId")
    }

    fun replaceQueue(candidates: JSONArray) {
        if (!enabled) return
        prefs.edit().putString(QUEUE, candidates.toString()).apply()
        schedule()
    }

    fun schedule() {
        cancelAlarms(includeTest=false)
        if (!canNotify()) return
        val queue = runCatching { JSONArray(prefs.getString(QUEUE, "[]")) }.getOrDefault(JSONArray())
        val daily = enabled && queue.length() > 0
        val weekly = weeklyEnabled && (!enabled || daily)
        ensureChannel()
        val firstDay = nextDelivery(ZonedDateTime.now())
        val ids = mutableListOf<Int>()
        if(prefs.getString(ALARM_IDS,"").orEmpty().split(',').contains(TEST_REQUEST_CODE.toString()))ids.add(TEST_REQUEST_CODE)
        repeat(30) { index ->
            val trigger = firstDay.plusDays(index.toLong())
            if (!shouldSchedule(trigger,daily,weekly)) return@repeat
            val requestCode = floorMod(trigger.toLocalDate().toEpochDay(), 100_000L).toInt()
            ids.add(requestCode)
            val delivery = if (deliversDigest(trigger,weekly))
                Intent(context,TraitNotificationReceiver::class.java)
                    .putExtra(EXTRA_WEEKLY,true).putExtra(EXTRA_NOTIFICATION_ID,requestCode)
            else alarmIntent(queue.getJSONObject(floorMod(trigger.toLocalDate().toEpochDay(),queue.length().toLong()).toInt()),requestCode)
            val alarm = PendingIntent.getBroadcast(context, requestCode, delivery, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger.toInstant().toEpochMilli(), alarm)
        }
        prefs.edit().putString(ALARM_IDS, ids.joinToString(",")).apply()
    }

    fun scheduleTest(): Boolean {
        if (!enabled || !canNotify()) return false
        val queue=runCatching { JSONArray(prefs.getString(QUEUE,"[]")) }.getOrNull() ?: return false
        if(queue.length()==0)return false
        val firstPosition=floorMod(ZonedDateTime.now().plusDays(1).toLocalDate().toEpochDay(),queue.length()).toInt()
        val position=floorMod(prefs.getInt(TEST_POSITION,firstPosition),queue.length())
        val candidate=queue.optJSONObject(position) ?: return false
        ensureChannel()
        val alarm=PendingIntent.getBroadcast(context,TEST_REQUEST_CODE,alarmIntent(candidate,TEST_REQUEST_CODE),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,System.currentTimeMillis()+15_000,alarm)
        prefs.edit().putInt(TEST_POSITION,floorMod(position+1,queue.length())).apply()
        val ids=prefs.getString(ALARM_IDS,"").orEmpty().split(',').toMutableSet();ids.add(TEST_REQUEST_CODE.toString())
        prefs.edit().putString(ALARM_IDS,ids.filter{it.isNotBlank()}.joinToString(",")).apply()
        return true
    }

    fun clear() {
        cancelAlarms()
        NotificationManagerCompat.from(context).cancelAll()
        prefs.edit().remove(QUEUE).remove(TEST_POSITION).apply()
    }

    private fun cancelAlarms(includeTest:Boolean=true) {
        val ids = prefs.getString(ALARM_IDS, "").orEmpty().split(',').mapNotNull { it.toIntOrNull() }
        for (id in ids) {
            if(!includeTest&&id==TEST_REQUEST_CODE)continue
            PendingIntent.getBroadcast(context, id, Intent(context, TraitNotificationReceiver::class.java), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)?.let{alarms.cancel(it);it.cancel()}
        }
        val remaining=ids.filter{!includeTest&&it==TEST_REQUEST_CODE}.joinToString(",")
        val editor=prefs.edit();if(remaining.isEmpty())editor.remove(ALARM_IDS) else editor.putString(ALARM_IDS,remaining);editor.apply()
    }

    private fun alarmIntent(candidate: JSONObject, requestCode: Int) = Intent(context, TraitNotificationReceiver::class.java)
        .putExtra(EXTRA_STUDY_ID, candidate.getInt("studyId"))
        .putExtra(EXTRA_TRAIT, candidate.getString("traitName"))
        .putExtra(EXTRA_NOTIFICATION_ID, requestCode)

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "Daily DNA insights", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "A daily look at one of your matched traits"
            }
            NotificationManagerCompat.from(context).createNotificationChannel(channel)
        }
    }

    companion object {
        internal fun nextDelivery(now:ZonedDateTime):ZonedDateTime {
            val nine = now.withHour(9).withMinute(0).withSecond(0).withNano(0)
            return if(now.isBefore(nine)) nine else nine.plusDays(1)
        }

        internal fun shouldSchedule(trigger:ZonedDateTime, daily:Boolean, weekly:Boolean) =
            daily || deliversDigest(trigger,weekly)

        internal fun deliversDigest(trigger:ZonedDateTime, weekly:Boolean) =
            weekly && trigger.dayOfWeek == java.time.DayOfWeek.SUNDAY


        const val EXTRA_WEEKLY = "com.monadicdna.explorer.notification.WEEKLY"
        const val EXTRA_STUDY_ID = "com.monadicdna.explorer.notification.STUDY_ID"
        internal const val TEST_REQUEST_CODE = 990_001
        internal const val TEST_POSITION = "testPosition"
        private const val EXTRA_TRAIT = "trait"
        private const val EXTRA_NOTIFICATION_ID = "notificationId"
        private const val CHANNEL_ID = "daily-dna-insights"
        private const val ENABLED = "enabled"
        private const val QUEUE = "queue"
        private const val ALARM_IDS = "alarmIds"
    }
}

class TraitNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val notifications = TraitNotifications(context)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            notifications.schedule()
            return
        }
        if (!notifications.canNotify()) return
        val studyId = intent.getIntExtra(TraitNotifications.EXTRA_STUDY_ID, -1)
        val weekly = intent.getBooleanExtra(TraitNotifications.EXTRA_WEEKLY,false)
        if (weekly && !notifications.weeklyEnabled || !weekly && (!notifications.enabled || studyId < 0)) return
        val open = PendingIntent.getActivity(context, if(weekly) -2 else studyId,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                if(weekly) putExtra(TraitNotifications.EXTRA_WEEKLY,true)
                else putExtra(TraitNotifications.EXTRA_STUDY_ID, studyId)
            }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val trait = intent.getStringExtra("trait").orEmpty()
        val notification = NotificationCompat.Builder(context, "daily-dna-insights")
            .setSmallIcon(R.drawable.vault_star)
            .setContentTitle(if(weekly) "Your Sunday digest is here" else trait)
            .setContentText(if(weekly) "Open your weekly digest to explore this week’s discoveries." else "Tap to explore this DNA match.")
            .apply { if(!weekly) setStyle(NotificationCompat.BigTextStyle().bigText("Explore your matched $trait finding in Explorer.")) }
            .setContentIntent(open)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .build()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        NotificationManagerCompat.from(context).notify(intent.getIntExtra("notificationId", studyId), notification)
    }
}
