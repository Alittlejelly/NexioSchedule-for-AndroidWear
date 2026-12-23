package com.haooz.chedule.notify

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import com.haooz.chedule.data.ScheduleStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/**
 * 「主动通知」的闹钟排程闭环：
 * 打开开关 → 定在下节课前 preClassMinutes 分钟的闹钟；改提前量 → 重排；
 * 闹钟到点 → 发系统通知并继续排下一条；关闭开关 → 取消闹钟。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ClassNotifierTest {

    private fun payloadJson(courseName: String, date: LocalDate): String = """
        {
          "protocol": "nexio.schedule",
          "version": 4,
          "schedule_name": "通知测试",
          "settings": {
            "class_start_time": "${LocalDate.now()}",
            "current_week": 1,
            "total_weeks": 20,
            "morning_sections": 6,
            "afternoon_sections": 6,
            "evening_sections": 4,
            "pre_class_reminder_minutes": 15
          },
          "times": {"morning": {}, "afternoon": {}, "evening": {}},
          "courses": [
            {
              "id": "c1", "name": "$courseName", "dayOfWeek": ${date.dayOfWeek.value},
              "startSection": 0, "endSection": 0, "startWeek": 1, "endWeek": 20, "weekType": 0,
              "isCustomTime": true, "customStartTime": "08:00", "customEndTime": "08:45",
              "location": "A10-201", "teacher": "张老师"
            }
          ],
          "holidays": [],
          "overrides": []
        }
    """.trimIndent()

    @Test
    fun enable_schedules_alarm_and_alarm_posts_class_notification() {
        val app = RuntimeEnvironment.getApplication()
        val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarm = shadowOf(alarmManager)
        val zone = ZoneId.systemDefault()
        val tomorrow = LocalDate.now().plusDays(1)

        ScheduleStore.init(app)
        assertTrue(ScheduleStore.onPayloadReceived(payloadJson("通知测试课", tomorrow), "test"))

        ClassNotifier.setEnabled(app, false)
        assertTrue(shadowAlarm.scheduledAlarms.isEmpty())

        // ---- 打开开关：闹钟定在明天 08:00 课前 15 分钟（07:45）----
        ClassNotifier.setEnabled(app, true)
        assertTrue(ClassNotifier.isEnabled(app))
        val first = shadowAlarm.peekNextScheduledAlarm()
        assertNotNull(first)
        first!!
        val expectedFirst = tomorrow.atTime(7, 45).atZone(zone).toInstant().toEpochMilli()
        assertEquals(expectedFirst, first.triggerAtMs)
        assertTrue(first.allowWhileIdle)
        val savedIntent = shadowOf(first.operation).savedIntent
        assertEquals(ClassNotifier.ACTION_REMIND, savedIntent.action)
        assertEquals("通知测试课", savedIntent.getStringExtra(ClassNotifier.EXTRA_COURSE))
        assertEquals(15, ClassNotifier.getLeadMinutes(app))

        // ---- 「设置提醒时间」改成提前 30 分钟：立即重排到 07:30 ----
        ClassNotifier.setLeadMinutes(app, 30)
        assertEquals(30, ClassNotifier.getLeadMinutes(app))
        val rescheduled = shadowAlarm.peekNextScheduledAlarm()
        assertNotNull(rescheduled)
        assertEquals(
            tomorrow.atTime(7, 30).atZone(zone).toInstant().toEpochMilli(),
            rescheduled!!.triggerAtMs,
        )

        // ---- 闹钟到点：发出系统通知（标题带课程名，正文带开始时间与地点）----
        shadowOf(app as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = nm.getNotificationChannel(ClassNotifier.CHANNEL_ID)
        assertNotNull(channel)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)

        ClassNotifier.onAlarm(app, savedIntent)
        val posted = shadowOf(nm).allNotifications
        assertEquals(1, posted.size)
        val notification = posted[0]
        assertEquals(
            "快上课了 · 通知测试课",
            notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString(),
        )
        val text = notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        assertTrue(text, text.contains("08:00 开始"))
        assertTrue(text, text.contains("A10-201"))
        // 发完通知后已为下一节重新排好闹钟
        assertNotNull(shadowAlarm.peekNextScheduledAlarm())

        // ---- 关闭开关：取消闹钟 ----
        ClassNotifier.setEnabled(app, false)
        assertFalse(ClassNotifier.isEnabled(app))
        assertNull(shadowAlarm.peekNextScheduledAlarm())
    }
}
