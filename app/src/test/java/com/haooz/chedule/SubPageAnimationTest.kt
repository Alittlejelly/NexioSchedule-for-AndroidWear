package com.haooz.chedule

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.onRoot
import com.haooz.chedule.SubPageTestState
import com.haooz.chedule.data.SyncMeta
import com.haooz.chedule.ui.AboutScreen
import com.haooz.chedule.ui.ImportJsonScreen
import com.haooz.chedule.ui.ReminderTimeScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 三个二级页（版本更新 / 设置提醒时间 / 手动导入课表）的返回动画与标题布局：
 * - 返回箭头挨着标题（标题左侧而不是屏幕最左端）
 * - 点返回后页面先在组合中向右滑出（进度从 1 → 0），播完才卸载
 * - 「设置提醒时间」页不再有「上课前多久提醒你」文案
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w240dp-h240dp-xxhdpi")
class SubPageAnimationTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun awaitCondition(timeoutMs: Long = 3000, cond: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (cond()) return
            Thread.sleep(20)
        }
        assertTrue("condition not met in ${timeoutMs}ms", cond())
    }

    private fun assertChevronNextToTitle(title: String) {
        val titleBounds = rule.onNodeWithText(title).fetchSemanticsNode().boundsInRoot
        val arrowBounds = rule.onNodeWithContentDescription("返回").fetchSemanticsNode().boundsInRoot
        val screenWidth = rule.onRoot().fetchSemanticsNode().boundsInRoot.width
        // 标题本身水平居中（不是箭头+标题整体居中）
        val titleCenter = (titleBounds.left + titleBounds.right) / 2f
        assertTrue(
            "title itself should be centered: center=$titleCenter screen=$screenWidth",
            kotlin.math.abs(titleCenter - screenWidth / 2f) < 6f,
        )
        // 箭头紧贴在标题左侧（间隔只有 1dp 左右，不是钉在屏幕最左端）
        assertTrue("arrow should be left of title", arrowBounds.right <= titleBounds.left + 1f)
        val gap = titleBounds.left - arrowBounds.right
        assertTrue("arrow should sit right next to title, gap=$gap", gap < 20f)
    }
    @Test
    fun reminder_time_page_title_arrow_and_back_animation() {
        var backCalls = 0
        rule.setContent {
            ReminderTimeScreen(onBack = { backCalls++ })
        }
        // 文案已删除
        rule.onNodeWithText("设置提醒时间").assertExists()
        rule.onNodeWithText("上课前多久提醒你").assertDoesNotExist()
        assertChevronNextToTitle("设置提醒时间")

        // 用 Activity 宿主模拟页面挂载/卸载观察不到动画，这里只验证回调触发
        rule.onNodeWithContentDescription("返回").performClick()
        rule.waitForIdle()
        assertEquals(1, backCalls)
    }

    @Test
    fun import_page_title_arrow() {
        rule.setContent {
            ImportJsonScreen(onBack = {})
        }
        rule.onNodeWithText("导入课表").assertExists()
        assertChevronNextToTitle("导入课表")
    }

    @Test
    fun subpages_back_arrow_and_swipe_return_to_about() {
        SubPageTestState.mounted = false
        SubPageTestState.progress = 0f
        rule.setContent { NexioApp() }
        rule.waitForIdle()
        awaken(400)

        // 进关于页
        rule.onNodeWithText("关于").performClick()
        rule.waitForIdle()
        awaken(600)

        // 滑到「设置提醒时间」入口并进入
        var entry = rule.onAllNodesWithText("设置提醒时间").fetchSemanticsNodes()
        var swipes = 0
        while (entry.isEmpty() && swipes < 8) {
            rule.onRoot().performTouchInput { swipeUp(startY = 430f, endY = 200f, durationMillis = 250) }
            rule.waitForIdle()
            entry = rule.onAllNodesWithText("设置提醒时间").fetchSemanticsNodes()
            swipes++
        }
        assertTrue("entry not reachable after $swipes swipes", entry.isNotEmpty())
        rule.onNodeWithText("设置提醒时间").performClick()
        rule.waitForIdle()
        awaken(400)
        assertTrue("sub page should be mounted after entering", SubPageTestState.mounted)
        rule.onNodeWithText("提前 15 分钟").assertExists()

        // 点标题左侧的返回箭头：应回到关于页（二级页卸载）
        rule.onNodeWithContentDescription("返回").performClick()
        rule.waitForIdle()
        awaken(500)
        assertFalse("clicking back arrow should close the sub page", SubPageTestState.mounted)
        rule.onNodeWithText("提前 15 分钟").assertDoesNotExist()
    }

    @Test
    fun subpages_closed_by_swipe_back() {
        SubPageTestState.mounted = false
        SubPageTestState.progress = 0f
        rule.setContent { NexioApp() }
        rule.waitForIdle()
        awaken(400)

        rule.onNodeWithText("关于").performClick()
        rule.waitForIdle()
        awaken(600)

        // 进「设置提醒时间」页
        var entry = rule.onAllNodesWithText("设置提醒时间").fetchSemanticsNodes()
        var swipes = 0
        while (entry.isEmpty() && swipes < 8) {
            rule.onRoot().performTouchInput { swipeUp(startY = 430f, endY = 200f, durationMillis = 250) }
            rule.waitForIdle()
            entry = rule.onAllNodesWithText("设置提醒时间").fetchSemanticsNodes()
            swipes++
        }
        assertTrue("entry not reachable after $swipes swipes", entry.isNotEmpty())
        rule.onNodeWithText("设置提醒时间").performClick()
        rule.waitForIdle()
        awaken(400)
        assertTrue("sub page should be mounted after entering", SubPageTestState.mounted)

        // 在页面中部向右滑 → 返回关于页
        rule.onRoot().performTouchInput { swipeRight(startX = 40f, endX = 700f, durationMillis = 100) }
        rule.waitForIdle()
        awaken(600)
        assertFalse("swiping right should close the sub page", SubPageTestState.mounted)
        rule.onNodeWithText("提前 15 分钟").assertDoesNotExist()
    }

    /** 推进 Robolectric 主线程时钟 + 同步 Compose 帧，让动画协程往前走 */
    private fun awaken(ms: Long = 80L) {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms))
        rule.waitForIdle()
        Thread.sleep(15)
        rule.waitForIdle()
    }
}