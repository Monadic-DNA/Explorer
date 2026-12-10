package com.monadicdna.explorer

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TraitNotificationTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val manager = context.getSystemService(NotificationManager::class.java)

    @Before fun grantNotifications() {
        if(android.os.Build.VERSION.SDK_INT>=26)manager.createNotificationChannel(android.app.NotificationChannel("daily-dna-insights", "Daily DNA insights", NotificationManager.IMPORTANCE_DEFAULT))
        if(android.os.Build.VERSION.SDK_INT>=33) {
            val output=InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
            java.io.FileInputStream(output.fileDescriptor).bufferedReader().use{it.readText()}.also{println("pm grant: $it")}
            output.close();Thread.sleep(500)
        }
    }
    @After fun cleanUp() { manager.cancel(20789) }

    @Test fun testNotificationSurvivesDailyRefreshAndCanBeCancelled() {
        val notifications=TraitNotifications(context)
        notifications.replaceQueue(org.json.JSONArray().put(json("studyId" to 219640,"traitName" to "Eye color")))
        assertTrue(notifications.scheduleTest())
        notifications.schedule()
        val pending=android.app.PendingIntent.getBroadcast(context,TraitNotifications.TEST_REQUEST_CODE,Intent(context,TraitNotificationReceiver::class.java),android.app.PendingIntent.FLAG_NO_CREATE or android.app.PendingIntent.FLAG_IMMUTABLE)
        assertTrue("Refresh cancelled the test alarm",pending!=null)
        notifications.clear()
        val cancelled=android.app.PendingIntent.getBroadcast(context,TraitNotifications.TEST_REQUEST_CODE,Intent(context,TraitNotificationReceiver::class.java),android.app.PendingIntent.FLAG_NO_CREATE or android.app.PendingIntent.FLAG_IMMUTABLE)
        assertTrue("Opt-out left the test alarm pending",cancelled==null)
    }

    @Test fun deliveryNamesTheTraitAndCarriesItsStudyId() {
        assertTrue("notification manager ${androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()}, permission ${androidx.core.content.ContextCompat.checkSelfPermission(context,android.Manifest.permission.POST_NOTIFICATIONS)}", TraitNotifications(context).canNotify())
        TraitNotifications(context).setEnabled(true)
        TraitNotificationReceiver().onReceive(context, Intent(context, TraitNotificationReceiver::class.java).apply {
            putExtra(TraitNotifications.EXTRA_STUDY_ID, 219640)
            putExtra("trait", "Eye color")
            putExtra("notificationId", 20789)
        })
        var delivered = manager.activeNotifications.firstOrNull { it.notification.extras.getString(Notification.EXTRA_TITLE) == "Eye color" }
        repeat(20) {
            if(delivered != null)return@repeat
            Thread.sleep(500)
            delivered = manager.activeNotifications.firstOrNull { it.notification.extras.getString(Notification.EXTRA_TITLE) == "Eye color" }
        }
        assertTrue("Delivered titles: ${manager.activeNotifications.map{it.notification.extras.getString(Notification.EXTRA_TITLE)}}", delivered != null)
        val open = delivered!!.notification.contentIntent
        assertTrue(open != null)
        val expected=android.app.PendingIntent.getActivity(context,219640,Intent(context,MainActivity::class.java).apply {
            flags=Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        },android.app.PendingIntent.FLAG_NO_CREATE or android.app.PendingIntent.FLAG_IMMUTABLE)
        assertEquals(expected,open)
    }

    @Test fun optOutCancelsDeliveredInsights() {
        val notifications = TraitNotifications(context)
        notifications.setEnabled(true)
        TraitNotificationReceiver().onReceive(context, Intent(context, TraitNotificationReceiver::class.java).apply {
            putExtra(TraitNotifications.EXTRA_STUDY_ID, 219640)
            putExtra("trait", "Eye color")
            putExtra("notificationId", 20789)
        })
        Thread.sleep(500)
        notifications.setEnabled(false)
        repeat(20) {
            if(manager.activeNotifications.none{it.id == 20789})return@repeat
            Thread.sleep(100)
        }
        assertTrue(manager.activeNotifications.none{it.id == 20789})
        assertTrue(!notifications.enabled)
    }

    @Test fun repeatedTestNotificationsAdvanceToDifferentTraits() {
        val notifications=TraitNotifications(context)
        notifications.clear()
        notifications.replaceQueue(org.json.JSONArray().put(json("studyId" to 101,"traitName" to "Eye color")).put(json("studyId" to 202,"traitName" to "Hair color")))
        val titles=mutableListOf<String>()
        repeat(2){
            assertTrue(notifications.scheduleTest())
            val pending=android.app.PendingIntent.getBroadcast(context,TraitNotifications.TEST_REQUEST_CODE,Intent(context,TraitNotificationReceiver::class.java),android.app.PendingIntent.FLAG_NO_CREATE or android.app.PendingIntent.FLAG_IMMUTABLE)
            assertTrue(pending!=null);pending!!.send()
            var title:String?=null
            repeat(20){
                title=manager.activeNotifications.firstOrNull{it.id==TraitNotifications.TEST_REQUEST_CODE}?.notification?.extras?.getString(Notification.EXTRA_TITLE)
                if(title!=null&&title!=titles.lastOrNull())return@repeat
                Thread.sleep(100)
            }
            titles.add(title.orEmpty())
        }
        assertTrue("Delivered titles: $titles",titles.size==2&&titles.all{it.isNotBlank()})
        assertEquals(setOf("Eye color","Hair color"),titles.toSet())
        notifications.clear()
    }

    @Test fun staleAlarmIdsAreClearedWhenTheirPendingIntentsAreMissing() {
        val prefs=context.getSharedPreferences("trait-notifications",android.content.Context.MODE_PRIVATE)
        prefs.edit().putString("alarmIds","198765,198766").commit()
        TraitNotifications(context).setEnabled(false)
        assertTrue(!prefs.contains("alarmIds"))
    }
}
