package com.haooz.chedule

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.haooz.chedule.ui.NotifyCard
import com.haooz.chedule.ui.Tokens
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 「主动通知」卡片：点文字/开关都能切换，点「设置提醒时间」只回调打开时间设置 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w240dp-h240dp-xxhdpi")
class NotifyCardTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun click_notify_row_toggles_switch() {
        val enabled = mutableStateOf(false)
        var timeClicks = 0
        rule.setContent {
            Box(modifier = Modifier.fillMaxSize().background(Tokens.Bg)) {
                NotifyCard(
                    enabled = enabled.value,
                    onToggle = { enabled.value = it },
                    onTimeSettingClick = { timeClicks++ },
                )
            }
        }

        rule.onNodeWithText("主动通知").performClick()
        rule.waitForIdle()
        assertEquals(true, enabled.value)

        rule.onNodeWithText("主动通知").performClick()
        rule.waitForIdle()
        assertEquals(false, enabled.value)
        assertEquals(0, timeClicks)
    }

    @Test
    fun click_time_setting_opens_time_setting() {
        val enabled = mutableStateOf(true)
        var timeClicks = 0
        rule.setContent {
            Box(modifier = Modifier.fillMaxSize().background(Tokens.Bg)) {
                NotifyCard(
                    enabled = enabled.value,
                    onToggle = { enabled.value = it },
                    onTimeSettingClick = { timeClicks++ },
                )
            }
        }

        rule.onNodeWithText("设置提醒时间").performClick()
        rule.waitForIdle()
        assertEquals(1, timeClicks)
        assertEquals(true, enabled.value)
    }
}
