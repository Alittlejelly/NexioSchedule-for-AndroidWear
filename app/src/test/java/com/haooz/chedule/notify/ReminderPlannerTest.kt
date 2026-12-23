package com.haooz.chedule.notify

import com.haooz.chedule.data.Course
import com.haooz.chedule.data.HolidayEntry
import com.haooz.chedule.data.SchedulePayload
import com.haooz.chedule.data.ScheduleSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/** 课前提醒规划（纯逻辑）：下一节、提前量、跳过窗口内课程、跨天/跨假期 */
class ReminderPlannerTest {

    private fun custom(
        name: String,
        weekday: Int,
        start: String,
        end: String,
    ) = Course(
        id = name,
        name = name,
        dayOfWeek = weekday,
        startWeek = 1,
        endWeek = 20,
        weekType = Course.WEEK_TYPE_ALL,
        isCustomTime = true,
        customStartTime = start,
        customEndTime = end,
        location = "A10-201",
    )

    /** 2026-09-01 是周二；2026-09-07 是周一 */
    private val monday = LocalDate.of(2026, 9, 7)

    private fun payload(
        courses: List<Course>,
        preClassMinutes: Int = 15,
        holidays: List<HolidayEntry> = emptyList(),
    ) = SchedulePayload(
        version = SchedulePayload.VERSION,
        scheduleName = "测试课表",
        settings = ScheduleSettings(
            classStartTime = "2026/09/01",
            currentWeek = 1,
            totalWeeks = 20,
            preClassMinutes = preClassMinutes,
        ),
        courses = courses,
        holidays = holidays,
    )

    private fun mondayCourses() = listOf(
        custom("高等数学", 1, "08:00", "08:45"),
        custom("大学英语", 1, "10:00", "10:45"),
        custom("周二课程", 2, "09:00", "09:45"),
    )

    @Test
    fun picks_next_class_with_schedule_lead_minutes() {
        val r = ReminderPlanner.nextReminder(payload(mondayCourses()), monday.atTime(7, 0))!!
        assertEquals(LocalDateTime.of(2026, 9, 7, 7, 45), r.triggerAt)
        assertEquals(LocalDateTime.of(2026, 9, 7, 8, 0), r.startAt)
        assertEquals("高等数学", r.slot.course.name)
        assertEquals(15, r.minutesBefore)
        assertEquals("08:00", r.slot.startText)
    }

    @Test
    fun uses_custom_lead_minutes() {
        val r = ReminderPlanner.nextReminder(
            payload(mondayCourses()),
            monday.atTime(7, 0),
            leadMinutes = 30,
        )!!
        assertEquals(LocalDateTime.of(2026, 9, 7, 7, 30), r.triggerAt)
        assertEquals(LocalDateTime.of(2026, 9, 7, 8, 0), r.startAt)
        assertEquals(30, r.minutesBefore)
    }

    @Test
    fun skips_class_whose_reminder_time_has_passed() {
        // 07:50 时 08:00 的课已经进入提前量窗口（提醒时刻 07:45 已过）→ 不补发，排下一节
        val r = ReminderPlanner.nextReminder(payload(mondayCourses()), monday.atTime(7, 50))!!
        assertEquals(LocalDateTime.of(2026, 9, 7, 9, 45), r.triggerAt)
        assertEquals("大学英语", r.slot.course.name)
    }

    @Test
    fun rolls_to_next_day_after_todays_classes() {
        val r = ReminderPlanner.nextReminder(payload(mondayCourses()), monday.atTime(10, 30))!!
        assertEquals(LocalDateTime.of(2026, 9, 8, 8, 45), r.triggerAt)
        assertEquals(LocalDateTime.of(2026, 9, 8, 9, 0), r.startAt)
        assertEquals("周二课程", r.slot.course.name)
    }

    @Test
    fun holiday_is_skipped() {
        val p = payload(
            listOf(custom("周一课程", 1, "08:00", "08:45")),
            holidays = listOf(HolidayEntry(date = "2026-09-07", endDate = "2026-09-07", name = "测试假")),
        )
        val r = ReminderPlanner.nextReminder(p, monday.atTime(7, 0))!!
        assertEquals(LocalDateTime.of(2026, 9, 14, 7, 45), r.triggerAt)
    }

    @Test
    fun empty_schedule_returns_null() {
        assertNull(ReminderPlanner.nextReminder(payload(emptyList()), monday.atTime(7, 0)))
    }

    @Test
    fun lead_is_clamped_to_at_least_one_minute() {
        val r = ReminderPlanner.nextReminder(
            payload(mondayCourses(), preClassMinutes = 0),
            monday.atTime(7, 0),
        )!!
        assertEquals(LocalDateTime.of(2026, 9, 7, 7, 59), r.triggerAt)
        assertEquals(1, r.minutesBefore)
    }
}
