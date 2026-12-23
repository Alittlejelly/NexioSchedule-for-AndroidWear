package com.haooz.chedule

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.haooz.chedule.ui.Tokens
import com.haooz.chedule.ui.UpdateCardContent
import com.haooz.chedule.ui.UpdateUi
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 更新卡片点击行为：整张卡片都能进更新页，只有「检查更新」按钮只触发检查。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w240dp-h240dp-xxhdpi")
class UpdateCardTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var opened = 0
    private var checked = 0

    private fun showCard(ui: UpdateUi = UpdateUi.UpToDate) {
        rule.setContent {
            Box(modifier = Modifier.fillMaxSize().background(Tokens.Bg)) {
                UpdateCardContent(
                    currentVersionName = "1.0.3 Wear",
                    ui = ui,
                    onOpenDetail = { opened++ },
                    onCheck = { checked++ },
                )
            }
        }
    }

    @Test
    fun click_version_text_opens_detail() {
        showCard()
        rule.onNodeWithText("当前版本").performClick()
        rule.waitForIdle()
        assertEquals(1, opened)
        assertEquals(0, checked)
    }

    @Test
    fun click_status_text_opens_detail() {
        showCard()
        rule.onNodeWithText("已是最新版本").performClick()
        rule.waitForIdle()
        assertEquals(1, opened)
        assertEquals(0, checked)
    }

    @Test
    fun click_update_button_only_checks() {
        showCard()
        rule.onNodeWithText("检查更新").performClick()
        rule.waitForIdle()
        assertEquals(0, opened)
        assertEquals(1, checked)
    }
}
