package com.haooz.chedule.data

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/** 手动导入的一份课表：解析成手表内部模型 + 规整后的手表协议 JSON + 格式名（用于界面提示） */
data class ImportedSchedule(
    val payload: SchedulePayload,
    val payloadJson: String,
    val formatName: String,
)

/**
 * 手动导入课表 JSON（不走蓝牙 / 文件选择器都行，只要有文本）。
 *
 * 支持两种来源：
 * 1. **手表协议**：`protocol: "nexio.schedule"`、`version >= 4` —— 与手机 BLE 推送的整表完全一致
 *    （手机端 [WatchPayload.buildFullJson] 的产物）；
 * 2. **手机「导出 / 分享」课表 JSON**：`schedule_name + settings + times + courses`（没有 protocol），
 *    字段名 classroom / 自定义时间缺节次等差异在这里转成手表协议后再交给 [SchedulePayload.parse]。
 *    另外也接受服务端分享响应里的 `{ schedule_name, schedule_data: {...} }` 外壳。
 *
 * 手机分享格式里的 `routines`（多套作息）与教学周重组规则手表端没有对应模型：
 * 作息取分享时的 `times`，其余字段忽略；`holiday` 里的假期条目尽量转换，补班调休不导入。
 */
object ScheduleImporter {

    /** 单个 JSON 文件上限：正常整表 30~40KB，2MB 足够容纳格式美化后的文件 */
    const val MAX_BYTES = 2 * 1024 * 1024

    private fun fail(message: String): Result<ImportedSchedule> =
        Result.failure(IllegalArgumentException(message))

    /** 从文本导入（剪贴板 / 文件读出的字符串都走这里） */
    fun importText(raw: String): Result<ImportedSchedule> {
        val text = raw.removePrefix("\uFEFF").trim()
        if (text.isEmpty()) return fail("内容为空")
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return fail("不是有效的 JSON 文件")

        // 分享服务端响应外壳：{ schedule_name, schedule_data: { ...分享课表... } }
        val obj = if (!root.has("protocol") && root.optJSONObject("schedule_data") != null) {
            root.optJSONObject("schedule_data")!!
        } else {
            root
        }
        return when {
            obj.has("protocol") -> fromWatchPayload(obj)
            obj.has("courses") -> fromSharePayload(obj)
            else -> fail("不是 Nexio 课表 JSON（缺少 protocol 或 courses）")
        }
    }

    /** 从文件 Uri 读取文本并导入（ContentResolver 统一支持 SAF 返回的 content:// / file://） */
    fun importUri(context: Context, uri: Uri): Result<ImportedSchedule> = try {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > MAX_BYTES) return fail("文件太大（最多 2MB）")
                out.write(buf, 0, n)
            }
            out.toByteArray()
        } ?: return fail("无法读取所选文件")
        importBytes(bytes)
    } catch (e: Exception) {
        fail("读取文件失败：${e.message ?: "未知错误"}")
    }

    fun importBytes(bytes: ByteArray): Result<ImportedSchedule> {
        if (bytes.isEmpty()) return fail("文件是空的")
        if (bytes.size > MAX_BYTES) return fail("文件太大（最多 2MB）")
        // 用 UTF-8 解码替换非法字节而不是抛异常（UTF-16 / GBK 等非 UTF-8 文件也能进入格式校验）
        return importText(String(bytes, Charsets.UTF_8))
    }

    // ===== 1) 手表协议：和 BLE 推送的整表一样 =====
    private fun fromWatchPayload(obj: JSONObject): Result<ImportedSchedule> {
        if (obj.optString("protocol") != SchedulePayload.PROTOCOL) {
            return fail("不是 Nexio 手表课表 JSON（protocol 应为 ${SchedulePayload.PROTOCOL}）")
        }
        if (obj.optDouble("version", 0.0) < SchedulePayload.VERSION) {
            return fail("课表协议版本过低（需要 version ≥ ${SchedulePayload.VERSION}）")
        }
        val json = obj.toString()
        val payload = SchedulePayload.parse(json) ?: return fail("课表 JSON 解析失败（结构损坏）")
        if (payload.courses.isEmpty()) return fail("课表里没有课程")
        return Result.success(ImportedSchedule(payload, json, "Nexio 手表课表"))
    }

    // ===== 2) 手机「导出 / 分享」课表 JSON → 手表协议 =====
    private fun fromSharePayload(obj: JSONObject): Result<ImportedSchedule> {
        val settings = obj.optJSONObject("settings") ?: return fail("课表 JSON 缺少 settings")
        val source = obj.optJSONArray("courses") ?: return fail("课表 JSON 缺少 courses")
        if (source.length() == 0) return fail("课表里没有课程")

        val totalWeeks = settings.optInt("total_weeks", 0).coerceAtLeast(0)
        val outSettings = JSONObject()
            .put("class_start_time", settings.optString("class_start_time", ""))
            // 分享包不带 current_week：填 0，手表按 class_start_time 自己推算周次
            .put("current_week", settings.optInt("current_week", 0))
            .put("total_weeks", totalWeeks)
            .put("morning_sections", settings.optInt("morning_sections", 6))
            .put("afternoon_sections", settings.optInt("afternoon_sections", 6))
            .put("evening_sections", settings.optInt("evening_sections", 4))
            .put("pre_class_reminder_minutes", settings.optInt("pre_class_reminder_minutes", 15))

        val outCourses = JSONArray()
        for (i in 0 until source.length()) {
            val c = source.optJSONObject(i) ?: continue
            val name = c.optString("name").trim()
            if (name.isEmpty()) return fail("第 ${i + 1} 门课缺少课程名")
            val day = c.optInt("dayOfWeek", 0)
            if (day !in 1..7) return fail("「$name」的星期无效（应为 1~7）")

            val startWeek = if (c.has("startWeek")) c.optInt("startWeek", 1) else 1
            val endWeekDefault = if (totalWeeks > 0) totalWeeks else 20
            val endWeek = if (c.has("endWeek")) c.optInt("endWeek", endWeekDefault) else endWeekDefault

            outCourses.put(
                JSONObject()
                    .put("id", c.optString("id").ifBlank { "import-$i" })
                    .put("name", name)
                    .put("dayOfWeek", day)
                    // 自定义时间的课程在分享包不带节次；给 0，后面按 customStartTime/EndTime 算
                    .put("startSection", c.optInt("startSection", 0))
                    .put("endSection", c.optInt("endSection", 0))
                    .put("startWeek", startWeek)
                    .put("endWeek", endWeek)
                    .put("weekType", c.optInt("weekType", 0))
                    .put("selectedWeeks", c.optJSONArray("selectedWeeks") ?: JSONArray())
                    .put("isCustomTime", c.optBoolean("isCustomTime", false))
                    .put("customStartTime", c.optString("customStartTime", ""))
                    .put("customEndTime", c.optString("customEndTime", ""))
                    // 手机分享包叫 classroom，手表协议叫 location
                    .put(
                        "location",
                        c.optString("location").ifBlank { c.optString("classroom", "") },
                    )
                    .put("teacher", c.optString("teacher", "")),
            )
        }

        val out = JSONObject()
            .put("protocol", SchedulePayload.PROTOCOL)
            .put("version", SchedulePayload.VERSION)
            .put("action", "replace")
            .put("sentAt", System.currentTimeMillis())
            .put("schedule_name", obj.optString("schedule_name").ifBlank { "导入的课表" })
            .put("settings", outSettings)
            .put("times", obj.optJSONObject("times") ?: JSONObject())
            .put("courses", outCourses)
            .put("holidays", shareHolidays(obj))
            .put("overrides", JSONArray())

        val json = out.toString()
        val payload = SchedulePayload.parse(json) ?: return fail("课表 JSON 转换失败（结构损坏）")
        if (payload.courses.isEmpty()) return fail("课表里没有课程")
        return Result.success(ImportedSchedule(payload, json, "手机分享课表"))
    }

    /**
     * 手机分享包里的 holiday（HolidayManager.exportBackupDataFor 的产物）→ 手表 holidays 数组。
     * 结构：holiday.holiday_entries["entries_2026"] = 该年条目 JSON 数组的字符串。
     * 只导 type=0 的假期条目；补班调休（type=1）在手表协议里靠 overrides 表达，这里没有 overrides 就跳过，
     * 否则会被手表当成放假。解析失败的年份整体跳过，不影响课程导入。
     */
    private fun shareHolidays(obj: JSONObject): JSONArray {
        val out = JSONArray()
        val entries = obj.optJSONObject("holiday")?.optJSONObject("holiday_entries") ?: return out
        val keys = entries.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (!key.startsWith("entries_")) continue
            val arr = runCatching { JSONArray(entries.optString(key)) }.getOrNull() ?: continue
            for (i in 0 until arr.length()) {
                val e = arr.optJSONObject(i) ?: continue
                if (e.optInt("type", 0) != 0) continue
                val date = e.optString("date").trim()
                if (date.isEmpty()) continue
                out.put(
                    JSONObject()
                        .put("date", date)
                        .put("endDate", e.optString("endDate", ""))
                        .put("name", e.optString("name", ""))
                        .put("type", 0)
                        .put("followDate", ""),
                )
            }
        }
        return out
    }
}
