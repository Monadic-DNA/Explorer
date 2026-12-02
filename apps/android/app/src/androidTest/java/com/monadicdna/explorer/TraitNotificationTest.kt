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
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val monitor = instrumentation.addMonitor(MainActivity::class.java.name, null, false)
        open.send()
        val activity = instrumentation.waitForMonitorWithTimeout(monitor, 5000) as? MainActivity
        instrumentation.removeMonitor(monitor)
        assertTrue(activity != null)
        assertEquals(219640, activity!!.intent.getIntExtra(TraitNotifications.EXTRA_STUDY_ID, -1))
        activity.finish()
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

    @Test fun staleAlarmIdsAreClearedWhenTheirPendingIntentsAreMissing() {
        val prefs=context.getSharedPreferences("trait-notifications",android.content.Context.MODE_PRIVATE)
        prefs.edit().putString("alarmIds","198765,198766").commit()
        TraitNotifications(context).setEnabled(false)
        assertTrue(!prefs.contains("alarmIds"))
    }
}
