package com.haooz.chedule.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 课前提醒闹钟到点（[ClassNotifier.scheduleNext] 定下的闹钟） */
class ClassReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ClassNotifier.ACTION_REMIND) {
            ClassNotifier.onAlarm(context, intent)
        }
    }
}

/**
 * 开机 / 改系统时间 / 改时区 / 应用升级后重排下一条课前提醒。
 * 这些情况下系统会清掉（或让时间错位）已定的 AlarmManager 闹钟，需要重新排一次。
 */
class ReminderRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            -> ClassNotifier.sync(context)
        }
    }
}
