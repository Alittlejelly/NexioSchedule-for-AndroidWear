package com.haooz.chedule

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.haooz.chedule.data.SampleSchedule
import com.haooz.chedule.data.SyncMeta
import com.haooz.chedule.notify.ClassNotifier
import com.haooz.chedule.sync.WatchSync
import com.haooz.chedule.ui.AboutScreen
import com.haooz.chedule.ui.HomeScreen
import com.haooz.chedule.ui.ImportJsonScreen
import com.haooz.chedule.ui.NotifyCard
import com.haooz.chedule.ui.ReminderTimeScreen
import com.haooz.chedule.ui.Tokens
import com.haooz.chedule.ui.UpdateDetailContent
import com.haooz.chedule.ui.UpdateUi
import com.haooz.chedule.update.AppUpdate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.LocalTime

/**
 * 离屏截图：在 JVM 里真实渲染 Compose 界面并落 PNG，
 * 用于在没有手表 / 模拟器的情况下核对与设计稿的一致性。
 *
 * 圆屏 480×480 = 240dp × 240dp @2x，与 Figma 画布 1:1 对应。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w240dp-h240dp-xxhdpi")
class ScreenshotTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun capture(name: String) {
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(
            view.width.coerceAtLeast(480),
            view.height.coerceAtLeast(480),
            Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(bitmap)
        view.draw(canvas)
        val out = File("build/screenshots/$name.png")
        out.parentFile?.mkdirs()
        FileOutputStream(out).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("[screenshot] ${out.absolutePath} ${bitmap.width}x${bitmap.height}")
    }

    @Test
    fun home_running() {
        val payload = SampleSchedule.build()
        rule.setContent {
            Box(modifier = Modifier.fillMaxSize().background(Tokens.Bg)) {
                HomeScreen(
                    payload = payload,
                    now = LocalTime.of(14, 30),
                    onAbout = {},
                )
            }
        }
        capture("home_running")
    }

    @Test
    fun home_soon() {
        val payload = SampleSchedule.build()
        rule.setContent {
            Box(modifier = Modifier.fillMaxSize().background(Tokens.Bg)) {
                HomeScreen(
                    payload = payload,
                    now = LocalTime.of(13, 45),
                    onAbout = {},
                )
            }
        }
        capture("home_soon")
    }

    @Test
    fun about() {
        rule.setContent {
            Box(modifier = Modifier.fillMaxSize().background(Tokens.Bg)) {
                AboutScreen(
                    meta = SyncMeta(
                        lastReceivedAt = System.currentTimeMillis(),
                        receiveCount = 3,
                        lastVersion = 4,
                        lastSource = "手机推送",
                    ),
                    versionName = "1.0.4",
                    onBack = {},
                )
            }
        }
        capture("about")
    }

    /** 版本更新详情页：按 468×468 设计稿重做后的默认（已是最新）状态 */
    @Test
    fun update_detail() {
        rule.setContent {
            Box(modifier = Modifier.fillMaxSize().background(Tokens.Bg)) {
                UpdateDetailContent(
                    ui = UpdateUi.UpToDate,
                    info = AppUpdate.Info(
                        versionCode = 103,
                        versionName = "1.0.3 Wear",
                        apkPath = "",
                        notes = "1. 修复检查到新版本时界面无提示的问题，现在会自动跳转到更新页",
                        source = "Gitee",
                    ),
                    currentVersionName = "1.0.3 Wear",
                    onBack = {},
                    onCheck = {},
                    onDownload = {},
                    onInstall = {},
                )
            }
        }
        capture("update_detail")
    }

    /** 版本更新详情页：真实的多条更新日志 + 发现新版本状态（日志区滚动、按钮「下载并安装」） */
    @Test
    fun update_detail_has_update() {
        val info = AppUpdate.Info(
            versionCode = 104,
            versionName = "1.0.4 Wear",
            apkPath = "apk/Nexio-watch-1.0.4-Wear-104.apk",
            notes = "1. 修复检查到新版本时界面无提示的问题，现在会自动跳转到更新页\n" +
                "2. 更新页整页支持上下滚动与表冠操作\n" +
                "3. 优化更新日志展示，长日志不再截断",
            source = "Gitee",
        )
        rule.setContent {
            Box(modifier = Modifier.fillMaxSize().background(Tokens.Bg)) {
                UpdateDetailContent(
                    ui = UpdateUi.HasUpdate(info),
                    info = info,
                    currentVersionName = "1.0.3 Wear",
                    onBack = {},
                    onCheck = {},
                    onDownload = {},
                    onInstall = {},
                )
            }
        }
        capture("update_detail_has_update")
    }

    /** 长日志上滑后：标题栏与按钮固定，日志滚动、顶部出现渐隐 */
    @Test
    fun update_detail_has_update_scrolled() {
        val info = AppUpdate.Info(
            versionCode = 104,
            versionName = "1.0.4 Wear",
            apkPath = "apk/Nexio-watch-1.0.4-Wear-104.apk",
            notes = "1. 修复检查到新版本时界面无提示的问题，现在会自动跳转到更新页\n" +
                "2. 更新页整页支持上下滚动与表冠操作\n" +
                "3. 优化更新日志展示，长日志不再截断",
            source = "Gitee",
        )
        rule.setContent {
            Box(modifier = Modifier.fillMaxSize().background(Tokens.Bg)) {
                UpdateDetailContent(
                    ui = UpdateUi.HasUpdate(info),
                    info = info,
                    currentVersionName = "1.0.3 Wear",
                    onBack = {},
                    onCheck = {},
                    onDownload = {},
                    onInstall = {},
                )
            }
        }
        // 从日志区内部（屏幕中段）起手，避开底部按钮的点击热区
        rule.onRoot().performTouchInput { swipeUp(startY = 430f, endY = 180f, durationMillis = 400) }
        rule.waitForIdle()
        capture("update_detail_has_update_scrolled")
    }

    /** 主动通知设置卡：按设计稿「按钮打开样式」核对（开 / 关两种状态） */
    @Test
    fun notify_card_on() {
        rule.setContent {
            Box(
                modifier = Modifier.fillMaxSize().background(Tokens.Bg).padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                NotifyCard(enabled = true, onToggle = {}, onTimeSettingClick = {})
            }
        }
        capture("notify_card_on")
    }

    @Test
    fun notify_card_off() {
        rule.setContent {
            Box(
                modifier = Modifier.fillMaxSize().background(Tokens.Bg).padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                NotifyCard(enabled = false, onToggle = {}, onTimeSettingClick = {})
            }
        }
        capture("notify_card_off")
    }

    /** 「设置提醒时间」独立页面：新页面 + 选项列表 */
    @Test
    fun reminder_time_page() {
        ClassNotifier.setLeadMinutes(rule.activity, 15)
        rule.setContent {
            Box(modifier = Modifier.fillMaxSize().background(Tokens.Bg)) {
                ReminderTimeScreen(onBack = {})
            }
        }
        capture("reminder_time")
    }

    /** 关于页向上滑一点：确认「主动通知」卡片排在版本更新卡片下面 */
    @Test
    fun about_update_and_notify_card() {
        rule.setContent {
            Box(modifier = Modifier.fillMaxSize().background(Tokens.Bg)) {
                AboutScreen(meta = SyncMeta(), versionName = "1.0.3 Wear", onBack = {})
            }
        }
        repeat(2) {
            rule.onRoot().performTouchInput { swipeUp(startY = 430f, endY = 200f, durationMillis = 300) }
            rule.waitForIdle()
        }
        rule.waitForIdle()
        capture("about_update_notify")
    }

    /** 「手动导入课表」独立页面 */
    @Test
    fun import_json_page() {
        rule.setContent {
            Box(modifier = Modifier.fillMaxSize().background(Tokens.Bg)) {
                ImportJsonScreen(onBack = {})
            }
        }
        capture("import_json")
    }
}
