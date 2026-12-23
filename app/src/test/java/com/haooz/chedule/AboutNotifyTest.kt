package com.haooz.chedule

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.haooz.chedule.data.SyncMeta
import com.haooz.chedule.ui.AboutScreen
import com.haooz.chedule.ui.Tokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 关于页：「主动通知」卡片放在「版本更新」卡片下面，
 * 「设置提醒时间」只是回调去打开独立页面，不再在关于页里展开选项。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w240dp-h620dp-xxhdpi")
class AboutNotifyTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun notify_card_sits_below_update_card_and_opens_reminder_time_page() {
        var openedTimePage = 0
        rule.setContent {
            Box(modifier = Modifier.fillMaxSize().background(Tokens.Bg)) {
                AboutScreen(
                    meta = SyncMeta(),
                    versionName = "1.0.3 Wear",
                    onBack = {},
                    onOpenReminderTime = { openedTimePage++ },
                )
            }
        }

        // 测试用高一些的画布，让「版本更新」与下面的「主动通知」同时参与布局，便于比较上下顺序
        rule.onNodeWithText("版本更新").assertExists()
        rule.onNodeWithText("主动通知").assertExists()
        rule.onNodeWithText("设置提醒时间").assertExists()

        val updateTop = rule.onNodeWithText("版本更新").fetchSemanticsNode().boundsInRoot.top
        val notifyTop = rule.onNodeWithText("主动通知").fetchSemanticsNode().boundsInRoot.top
        assertTrue("主动通知应在版本更新下面", notifyTop > updateTop)

        // 点「设置提醒时间」→ 只打开独立页面（回调一次），关于页里不展开任何选项
        rule.onNodeWithText("设置提醒时间").performClick()
        rule.waitForIdle()
        assertEquals(1, openedTimePage)
        rule.onNodeWithText("提前 5 分钟").assertDoesNotExist()
        rule.onNodeWithText("提前多久提醒").assertDoesNotExist()
    }
}
