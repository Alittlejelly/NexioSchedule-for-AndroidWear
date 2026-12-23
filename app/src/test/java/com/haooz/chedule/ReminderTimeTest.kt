package com.haooz.chedule

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import com.haooz.chedule.notify.ClassNotifier
import com.haooz.chedule.ui.ReminderTimeScreen
import com.haooz.chedule.ui.Tokens
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 「设置提醒时间」独立页：显示选项、选择后保存生效、返回箭头回调退出 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w240dp-h240dp-xxhdpi")
class ReminderTimeTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @After
    fun resetLeadMinutes() {
        ClassNotifier.setLeadMinutes(RuntimeEnvironment.getApplication(), 15)
    }

    @Test
    fun select_lead_minutes_and_back() {
        val app = RuntimeEnvironment.getApplication()
        ClassNotifier.setLeadMinutes(app, 15)
        var backCalls = 0
        rule.setContent {
            Box(modifier = Modifier.fillMaxSize().background(Tokens.Bg)) {
                ReminderTimeScreen(onBack = { backCalls++ })
            }
        }

        rule.onNodeWithText("设置提醒时间").assertExists()
        rule.onNodeWithText("提前 5 分钟").assertExists()
        rule.onNodeWithText("提前 15 分钟").assertExists()

        // 选项较多，向上滑到底让后面的选项进入可视区
        repeat(2) {
            rule.onRoot().performTouchInput { swipeUp(startY = 430f, endY = 160f, durationMillis = 300) }
            rule.waitForIdle()
        }

        rule.onNodeWithText("提前 30 分钟").performClick()
        rule.waitForIdle()
        assertEquals(30, ClassNotifier.getLeadMinutes(app))

        // 滚回顶部再点返回箭头
        repeat(2) {
            rule.onRoot().performTouchInput { swipeDown(startY = 180f, endY = 520f, durationMillis = 300) }
            rule.waitForIdle()
        }
        rule.onNodeWithContentDescription("返回").performClick()
        rule.waitForIdle()
        assertEquals(1, backCalls)
    }
}
