package com.haooz.chedule.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.haooz.chedule.data.SampleSchedule
import com.haooz.chedule.data.SchedulePayload
import com.haooz.chedule.data.ScheduleStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 「手动导入课表」页交互：
 * - 空剪贴板点「粘贴 JSON 文本」→ 显示错误提示，不改动现有课表；
 * - 剪贴板是手表协议 JSON → 导入成功、落盘（来源「手动导入」）、主页仓库收到新课表；
 * - 返回箭头回调关闭页面。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w240dp-h240dp-xxhdpi")
class ImportJsonScreenTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun watchJson(name: String): String {
        val sample = SampleSchedule.build()
        val obj = JSONObject()
            .put("protocol", SchedulePayload.PROTOCOL)
            .put("version", SchedulePayload.VERSION)
            .put("schedule_name", name)
            .put("settings", JSONObject().put("class_start_time", "2026/09/01").put("total_weeks", 20))
            .put("times", JSONObject())
            .put(
                "courses",
                JSONArray().put(
                    JSONObject()
                        .put("id", "c1")
                        .put("name", "导入的课程")
                        .put("dayOfWeek", 1)
                        .put("isCustomTime", true)
                        .put("customStartTime", "08:00")
                        .put("customEndTime", "09:40")
                        .put("location", "A10-201")
                        .put("teacher", "张老师"),
                ),
            )
            .put("holidays", JSONArray())
            .put("overrides", JSONArray())
        assertTrue(sample.courses.isNotEmpty())
        return obj.toString()
    }

    private fun setClipboard(text: String) {
        val ctx = rule.activity
        val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
            as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("test", text))
    }

    @Test
    fun paste_and_back_flow() {
        val app = RuntimeEnvironment.getApplication()
        ScheduleStore.init(app)
        ScheduleStore.clear()
        var backCalls = 0
        rule.setContent {
            Box(modifier = Modifier.fillMaxSize().background(Tokens.Bg)) {
                ImportJsonScreen(onBack = { backCalls++ })
            }
        }

        // 空剪贴板 → 明确错误，不误报成功
        setClipboard("")
        rule.onNodeWithText("粘贴 JSON 文本").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("导入失败：剪贴板是空的，请先复制课表 JSON 文本").assertExists()

        // 重新导入 → 回到初始态
        rule.onNodeWithText("重新导入").performClick()
        rule.waitForIdle()

        // 剪贴板放入一份手表协议整表 → 导入成功并进入仓库
        setClipboard(watchJson("手动导入测试"))
        rule.onNodeWithText("粘贴 JSON 文本").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("完成，返回课表").assertExists()
        rule.onNodeWithText("再导入一份").assertExists()

        val snap = ScheduleStore.state.value
        assertEquals("手动导入测试", snap.payload?.scheduleName)
        assertEquals("导入的课程", snap.payload?.courses?.single()?.name)
        assertEquals("手动导入", snap.meta.lastSource)
        assertEquals("", snap.meta.lastError)

        // 返回箭头
        rule.onNodeWithContentDescription("返回").performClick()
        rule.waitForIdle()
        assertEquals(1, backCalls)
    }

    @Test
    fun invalid_clipboard_json_shows_error() {
        rule.setContent {
            Box(modifier = Modifier.fillMaxSize().background(Tokens.Bg)) {
                ImportJsonScreen(onBack = {})
            }
        }
        setClipboard("{\"hello\":\"world\"}")
        rule.onNodeWithText("粘贴 JSON 文本").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("导入失败：不是 Nexio 课表 JSON（缺少 protocol 或 courses）").assertExists()
        rule.onNodeWithText("重新导入").assertExists()
    }
}
