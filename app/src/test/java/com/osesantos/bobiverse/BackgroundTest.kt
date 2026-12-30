package com.osesantos.bobiverse

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.osesantos.bobiverse.data.Alert
import com.osesantos.bobiverse.data.AlertKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The switch schedules or cancels the check, and alerts become notifications that open the right station. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class BackgroundTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(ctx, Configuration.Builder().setExecutor(SynchronousExecutor()).build())
    }

    private fun state() = WorkManager.getInstance(ctx).getWorkInfosForUniqueWork(BackgroundChecks.WORK_NAME).get().singleOrNull()?.state

    @Test
    fun theSwitchSchedulesAndCancelsTheCheck() {
        assertTrue("on by default", BackgroundChecks.enabled(ctx))
        BackgroundChecks.apply(ctx)
        assertEquals(WorkInfo.State.ENQUEUED, state())
        BackgroundChecks.set(ctx, false)
        assertEquals("off: nothing runs while closed", WorkInfo.State.CANCELLED, state())
        BackgroundChecks.set(ctx, true)
        assertEquals(WorkInfo.State.ENQUEUED, state())
    }

    @Test
    fun atMostFiveNotificationsThenASummaryEachOpeningItsStation() {
        shadowOf(ctx as android.app.Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val alerts = (1..7).map { Alert(if (it == 1) AlertKind.MESSAGE else AlertKind.ARRIVED, "alert $it", "e$it") }
        Notify.post(ctx, alerts)
        val nm = shadowOf(ctx.getSystemService(NotificationManager::class.java))
        assertEquals(6, nm.allNotifications.size)
        val first = nm.allNotifications.first { it.extras.getString("android.text") == "alert 1" }
        val intent = shadowOf(first.contentIntent).savedIntent
        assertEquals("a message opens COMMS", "COMMS", intent.getStringExtra(Notify.EXTRA_STATION))
        assertTrue(nm.allNotifications.any { it.extras.getString("android.text") == "2 more alerts" })
    }

    @Test
    fun withoutPermissionNothingIsPosted() {
        Notify.post(ctx, listOf(Alert(AlertKind.IMPACT, "impact", "e1")))
        assertEquals(0, shadowOf(ctx.getSystemService(NotificationManager::class.java)).allNotifications.size)
    }
}
