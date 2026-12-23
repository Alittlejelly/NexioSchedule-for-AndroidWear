package com.haooz.chedule.notify

import com.haooz.chedule.data.CourseSlot
import com.haooz.chedule.data.ScheduleEngine
import com.haooz.chedule.data.SchedulePayload
import java.time.LocalDateTime

/** 一条课前提醒：何时提醒、课程几点开始、对应的课表槽位 */
data class ClassReminder(
    val triggerAt: LocalDateTime,
    val startAt: LocalDateTime,
    val slot: CourseSlot,
) {
    /** 提前多少分钟提醒（取自课表的 pre_class_reminder_minutes） */
    val minutesBefore: Int
        get() = java.time.Duration.between(triggerAt, startAt).toMinutes().toInt()
}

/**
 * 纯逻辑的课前提醒规划（不碰 Android API，方便单测）。
 *
 * 提前量沿用课表设置里的 preClassMinutes（手机端下发的「快上课了」提前量，
 * 缺省 15 分钟）；与首页主卡「快上课了」的阈值保持同一个值。
 */
object ReminderPlanner {

    /** 提前量的合法范围（分钟） */
    const val MAX_LEAD_MINUTES = 240

    /** 最多向后找多少天：覆盖周末 + 小长假 */
    private const val LOOKAHEAD_DAYS = 14

    /**
     * 从 [now] 之后最近的一条提醒；没课表 / 后续没有课返回 null。
     * 只返回提醒时间还在未来的课程——已经进入提前量窗口（甚至已开课）的课不补发。
     */
    fun nextReminder(
        payload: SchedulePayload,
        now: LocalDateTime,
        leadMinutes: Int = payload.settings.preClassMinutes,
    ): ClassReminder? {
        val lead = leadMinutes.coerceIn(1, MAX_LEAD_MINUTES)
        val today = now.toLocalDate()
        val offset = ScheduleEngine.weekOffset(payload, today)
        for (dayOffset in 0..LOOKAHEAD_DAYS) {
            val date = today.plusDays(dayOffset.toLong())
            val day = ScheduleEngine.resolve(date, payload, offset)
            for (slot in day.slots) {
                val startAt = date.atTime(slot.startMinute / 60, slot.startMinute % 60)
                val triggerAt = startAt.minusMinutes(lead.toLong())
                if (triggerAt.isAfter(now)) return ClassReminder(triggerAt, startAt, slot)
            }
        }
        return null
    }
}
