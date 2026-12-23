package com.haooz.chedule.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 手动导入课表 JSON：手表协议整表 / 手机分享格式 / 各种坏输入（Robolectric 提供真实 org.json） */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScheduleImporterTest {

    private fun watchJson(): String = JSONObject()
        .put("protocol", "nexio.schedule")
        .put("version", 4)
        .put("schedule_name", "大二下")
        .put("sentAt", 0L)
        .put(
            "settings",
            JSONObject()
                .put("class_start_time", "2026/09/01")
                .put("current_week", 3)
                .put("total_weeks", 20)
                .put("morning_sections", 6)
                .put("afternoon_sections", 6)
                .put("evening_sections", 4)
                .put("pre_class_reminder_minutes", 15),
        )
        .put("times", JSONObject().put("morning", JSONObject().put("1", "08:00-08:45")))
        .put(
            "courses",
            JSONArray()
                .put(
                    JSONObject()
                        .put("id", "c1")
                        .put("name", "高等数学")
                        .put("dayOfWeek", 1)
                        .put("startSection", 1)
                        .put("endSection", 2)
                        .put("startWeek", 1)
                        .put("endWeek", 20)
                        .put("weekType", 0)
                        .put("selectedWeeks", JSONArray())
                        .put("isCustomTime", true)
                        .put("customStartTime", "08:00")
                        .put("customEndTime", "09:40")
                        .put("location", "A10-201")
                        .put("teacher", "张老师"),
                ),
        )
        .put("holidays", JSONArray())
        .put("overrides", JSONArray())
        .toString()

    private fun shareJson(): String = JSONObject()
        .put("schedule_name", "手机分享的课表")
        .put(
            "settings",
            JSONObject()
                .put("class_start_time", "2026/09/01")
                .put("total_weeks", 18)
                .put("morning_sections", 4)
                .put("afternoon_sections", 4)
                .put("evening_sections", 4),
        )
        .put(
            "times",
            JSONObject()
                .put("morning", JSONObject().put("1", "08:00-08:45"))
                .put("afternoon", JSONObject().put("1", "14:00-14:45"))
                .put("evening", JSONObject()),
        )
        .put(
            "courses",
            JSONArray()
                // 自定义时间课：不带节次，教室字段叫 classroom
                .put(
                    JSONObject()
                        .put("name", "数字信号处理")
                        .put("classroom", "B2-105")
                        .put("teacher", "李老师")
                        .put("dayOfWeek", 2)
                        .put("isCustomTime", true)
                        .put("customStartTime", "10:00")
                        .put("customEndTime", "11:40")
                        .put("startWeek", 1)
                        .put("endWeek", 16)
                        .put("weekType", 2)
                        .put("selectedWeeks", JSONArray()),
                ),
        )
        .put("routines", JSONArray())
        .put(
            "holiday",
            JSONObject().put(
                "holiday_entries",
                JSONObject().put(
                    "entries_2026",
                    JSONArray()
                        .put(
                            JSONObject()
                                .put("date", "2026-10-01")
                                .put("endDate", "2026-10-07")
                                .put("name", "国庆节")
                                .put("type", 0)
                                .put("followDate", ""),
                        )
                        .put(JSONObject().put("date", "2026-09-20").put("name", "国庆补班").put("type", 1))
                        .toString(),
                ),
            ),
        )
        .toString()

    @Test
    fun imports_watch_protocol_payload() {
        val r = ScheduleImporter.importText(watchJson()).getOrThrow()
        assertEquals("Nexio 手表课表", r.formatName)
        assertEquals("大二下", r.payload.scheduleName)
        assertEquals(1, r.payload.courses.size)
        assertEquals("高等数学", r.payload.courses[0].name)
        assertEquals("A10-201", r.payload.courses[0].location)
        assertEquals("张老师", r.payload.courses[0].teacher)
        assertEquals(3, r.payload.settings.currentWeek)
        // 规整后的 JSON 能被手表同步链路直接接受
        assertNotNull(SchedulePayload.parse(r.payloadJson))
    }

    @Test
    fun imports_phone_share_format() {
        val r = ScheduleImporter.importText(shareJson()).getOrThrow()
        assertEquals("手机分享课表", r.formatName)
        assertEquals("手机分享的课表", r.payload.scheduleName)
        val c = r.payload.courses.single()
        assertEquals("数字信号处理", c.name)
        assertEquals("B2-105", c.location)
        assertEquals("李老师", c.teacher)
        assertEquals(2, c.dayOfWeek)
        assertTrue(c.hasCustomTime)
        assertEquals("10:00", c.customStartTime)
        assertEquals("11:40", c.customEndTime)
        assertEquals(16, c.endWeek)
        assertEquals(Course.WEEK_TYPE_EVEN, c.weekType)
        // 分享包不带 current_week → 0，手表自行按开学日推算
        assertEquals(0, r.payload.settings.currentWeek)
        assertEquals(18, r.payload.settings.totalWeeks)
        // 节次时间保留：上午 1 节 = 08:00-08:45
        assertEquals("08:00-08:45", r.payload.sectionTimes[1])
        // 只导入放假条目，补班调休不进 holidays
        assertEquals(1, r.payload.holidays.size)
        assertEquals("国庆节", r.payload.holidays[0].name)
        assertEquals("2026-10-07", r.payload.holidays[0].endDate)
        // 导入后能被引擎按星期解析出这门课
        val day = ScheduleEngine.resolve(java.time.LocalDate.of(2026, 9, 8), r.payload, 0)
        assertEquals(listOf("数字信号处理"), day.slots.map { it.course.name })
    }

    @Test
    fun accepts_share_server_envelope() {
        val envelope = JSONObject()
            .put("schedule_name", "分享口令")
            .put("schedule_data", JSONObject(shareJson()))
            .toString()
        val r = ScheduleImporter.importText(envelope).getOrThrow()
        assertEquals("手机分享课表", r.formatName)
        assertEquals("手机分享的课表", r.payload.scheduleName)
    }

    @Test
    fun rejects_non_json() {
        val r = ScheduleImporter.importText("这不是 JSON")
        assertTrue(r.isFailure)
        assertTrue(r.exceptionOrNull()!!.message!!.contains("不是有效的 JSON"))
    }

    @Test
    fun rejects_empty_and_blank() {
        assertTrue(ScheduleImporter.importText("").isFailure)
        assertTrue(ScheduleImporter.importText("   \n ").isFailure)
    }

    @Test
    fun rejects_unknown_json() {
        val r = ScheduleImporter.importText("""{"hello":"world"}""")
        assertTrue(r.isFailure)
        assertTrue(r.exceptionOrNull()!!.message!!.contains("缺少 protocol 或 courses"))
    }

    @Test
    fun rejects_too_old_protocol() {
        val old = JSONObject(watchJson()).put("version", 3).toString()
        val r = ScheduleImporter.importText(old)
        assertTrue(r.isFailure)
        assertTrue(r.exceptionOrNull()!!.message!!.contains("版本过低"))
    }

    @Test
    fun rejects_empty_course_list() {
        val empty = JSONObject(watchJson()).put("courses", JSONArray()).toString()
        assertTrue(ScheduleImporter.importText(empty).isFailure)
    }

    @Test
    fun rejects_oversized_bytes() {
        val big = ByteArray(ScheduleImporter.MAX_BYTES + 1) { ' '.code.toByte() }
        assertTrue(ScheduleImporter.importBytes(big).isFailure)
    }

    @Test
    fun trims_bom_and_whitespace() {
        val r = ScheduleImporter.importText("\uFEFF  " + watchJson() + "\n")
        assertEquals("大二下", r.getOrThrow().payload.scheduleName)
    }
}
