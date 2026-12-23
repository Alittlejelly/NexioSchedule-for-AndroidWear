package com.haooz.chedule.notify

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.haooz.chedule.MainActivity
import com.haooz.chedule.R
import com.haooz.chedule.data.ScheduleStore
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 「主动通知」：课前提醒。
 *
 * 开关状态持久化在 SharedPreferences。打开后每次排程用 [ReminderPlanner]
 * 算出下一条提醒（下节课开始前 preClassMinutes 分钟），交给 AlarmManager 定闹钟；
 * 到点由 [ClassReminderReceiver] 发系统通知并立刻排下一条。
 *
 * 排程时机：打开开关、收到 / 清空课表、App 回到前台、
 * 开机 / 改时间 / 改时区 / 应用升级（[ReminderRescheduleReceiver]）。
 * 关闭开关会取消已定的闹钟。
 */
object ClassNotifier {

    const val CHANNEL_ID = "class_reminder"
    const val ACTION_REMIND = "com.haooz.chedule.action.CLASS_REMIND"
    private const val REQUEST_CODE = 4101
    private const val NOTIFICATION_ID = 4101

    const val EXTRA_COURSE = "course"
    const val EXTRA_START_AT = "start_at"
    const val EXTRA_START_TEXT = "start_text"
    const val EXTRA_LOCATION = "location"

    private const val PREFS = "class_notify"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LEAD = "lead_minutes"

    /** 「设置提醒时间」里可选的提前量（分钟） */
    val LEAD_OPTIONS = listOf(5, 10, 15, 20, 30, 60)
    const val DEFAULT_LEAD_MINUTES = 15

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)

    /**
     * 当前生效的提前量：用户在手表上设置过就用设置值，
     * 否则沿用课表下发的 pre_class_reminder_minutes（缺省 15 分钟）。
     */
    fun getLeadMinutes(context: Context): Int {
        val saved = prefs(context).getInt(KEY_LEAD, 0)
        if (saved > 0) return saved.coerceIn(1, ReminderPlanner.MAX_LEAD_MINUTES)
        val fromSchedule = ScheduleStore.state.value.payload?.settings?.preClassMinutes
            ?: DEFAULT_LEAD_MINUTES
        return fromSchedule.coerceIn(1, ReminderPlanner.MAX_LEAD_MINUTES)
    }

    /** 「设置提醒时间」：保存提前量，开着主动通知时立刻按新提前量重排 */
    fun setLeadMinutes(context: Context, minutes: Int) {
        val app = context.applicationContext
        prefs(app).edit().putInt(KEY_LEAD, minutes.coerceIn(1, ReminderPlanner.MAX_LEAD_MINUTES)).apply()
        if (isEnabled(app)) scheduleNext(app)
    }

    /** 开关切换：写偏好 + 立即排程或取消 */
    fun setEnabled(context: Context, enabled: Boolean) {
        val app = context.applicationContext
        prefs(app).edit().putBoolean(KEY_ENABLED, enabled).apply()
        if (enabled) {
            ensureChannel(app)
            scheduleNext(app)
        } else {
            cancelAlarm(app)
        }
    }

    /** 同步时机（回到前台 / 课表更新 / 系统时间变化）重排；开关没开就确保没有残留闹钟 */
    fun sync(context: Context) {
        val app = context.applicationContext
        if (isEnabled(app)) scheduleNext(app) else cancelAlarm(app)
    }

    /**
     * 算出下一条提醒并交给 AlarmManager；没有课表 / 没有后续课程时取消现有闹钟。
     * @param now 仅测试用，默认当前时间
     */
    fun scheduleNext(context: Context, now: LocalDateTime = LocalDateTime.now()) {
        val app = context.applicationContext
        if (!isEnabled(app)) return
        ScheduleStore.init(app)
        val payload = ScheduleStore.state.value.payload
        val next = payload?.let { ReminderPlanner.nextReminder(it, now, getLeadMinutes(app)) }
        if (next == null) {
            cancelAlarm(app)
            return
        }
        val am = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val zone = ZoneId.systemDefault()
        val triggerAt = next.triggerAt.atZone(zone).toInstant().toEpochMilli()
        val startAt = next.startAt.atZone(zone).toInstant().toEpochMilli()
        val pi = pendingIntent(
            app,
            Intent(app, ClassReminderReceiver::class.java).setAction(ACTION_REMIND).apply {
                putExtra(EXTRA_COURSE, next.slot.course.name)
                putExtra(EXTRA_START_AT, startAt)
                putExtra(EXTRA_START_TEXT, next.slot.startText)
                putExtra(EXTRA_LOCATION, next.slot.course.location)
            },
        )
        if (canScheduleExact(am)) {
            runCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi) }
                .onFailure { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi) }
        } else {
            // 没有精确闹钟权限时退化为「允许休眠时触发」的不精确闹钟，可能会晚几分钟
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
    }

    /** 取消已定的课前提醒闹钟 */
    fun cancelAlarm(context: Context) {
        val app = context.applicationContext
        val am = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = pendingIntent(app, Intent(app, ClassReminderReceiver::class.java).setAction(ACTION_REMIND))
        am.cancel(pi)
        pi.cancel()
    }

    private fun pendingIntent(context: Context, intent: Intent): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun canScheduleExact(am: AlarmManager): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()

    /** 系统是否允许本应用发通知（API 33+ 还要运行时 POST_NOTIFICATIONS） */
    fun canPostNotifications(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED)

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "课前提醒",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "上课前提醒即将开始的课程"
            enableVibration(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(channel)
    }

    /**
     * 闹钟到点：发通知并排下一条。
     * 若设备睡过了点（醒来时已经开课）就不发过时通知，只重排。
     */
    fun onAlarm(context: Context, intent: Intent) {
        val app = context.applicationContext
        if (!isEnabled(app)) return
        val startAt = intent.getLongExtra(EXTRA_START_AT, 0L)
        val now = System.currentTimeMillis()
        if (startAt > 0 && now < startAt) {
            val minutes = ((startAt - now + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
            notifyCourseStart(
                app = app,
                course = intent.getStringExtra(EXTRA_COURSE).orEmpty(),
                startText = intent.getStringExtra(EXTRA_START_TEXT).orEmpty(),
                location = intent.getStringExtra(EXTRA_LOCATION).orEmpty(),
                minutes = minutes,
                startAt = startAt,
            )
        }
        scheduleNext(app)
    }

    private fun notifyCourseStart(
        app: Context,
        course: String,
        startText: String,
        location: String,
        minutes: Int,
        startAt: Long,
    ) {
        ensureChannel(app)
        if (!canPostNotifications(app)) return
        val title = if (course.isBlank()) "快上课了" else "快上课了 · $course"
        val text = buildString {
            append("还有 $minutes 分钟")
            if (startText.isNotBlank()) append(" · $startText 开始")
            if (location.isNotBlank()) append(" · $location")
        }
        val launch = app.packageManager.getLaunchIntentForPackage(app.packageName)
            ?: Intent(app, MainActivity::class.java)
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val contentIntent = PendingIntent.getActivity(
            app,
            0,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(contentIntent)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setShowWhen(false)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(app).notify(NOTIFICATION_ID, notification) }
    }
}
