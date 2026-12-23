package com.haooz.chedule

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.hierarchicalFocusGroup
import com.haooz.chedule.data.ScheduleStore
import com.haooz.chedule.notify.ClassNotifier
import com.haooz.chedule.sync.BleScheduleServer
import com.haooz.chedule.sync.WatchSync
import com.haooz.chedule.ui.AboutScreen
import com.haooz.chedule.ui.HomeScreen
import com.haooz.chedule.ui.ImportJsonScreen
import com.haooz.chedule.ui.Label
import com.haooz.chedule.ui.PillButton
import com.haooz.chedule.ui.ReminderTimeScreen
import com.haooz.chedule.ui.Tokens
import com.haooz.chedule.ui.UpdateDetailScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime

/** 二级页导航的跨组件测试观察状态（NexioApp 仅在二级页状态变化时写入，不参与组合读取以免触发重组） */
object SubPageTestState {
    @Volatile var mounted: Boolean = false
    @Volatile var progress: Float = 0f
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WatchSync.init(this)
        // 主动通知：按当前课表补排下一条课前提醒（开关关闭时只会清理残留闹钟）
        ClassNotifier.sync(this)

        setContent {
            // 权限申请放在 Compose 里：Activity 字段式 registerForActivityResult 会触发
            // lint 的 InvalidFragmentVersionForActivityResult（本工程不含 fragment，属误报），
            // 而 rememberLauncherForActivityResult 走的是 activity-compose 内部注册，不生这个告警。
            val context = LocalContext.current
            val permissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) {
                // 拿到（或被拒）都试一次启动；拒绝时 start 内部会记日志并返回 false，本地缓存仍可看
                BleScheduleServer.start(context)
            }

            LaunchedEffect(Unit) {
                if (BleScheduleServer.hasPermissions(context)) {
                    BleScheduleServer.start(context)
                } else {
                    permissionLauncher.launch(BleScheduleServer.requiredPermissions())
                }
            }

            Box(modifier = Modifier.fillMaxSize().background(Tokens.Bg)) {
                NexioApp()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // 从后台回来时广播可能已被系统停掉，补一次（start 内部幂等）
        if (BleScheduleServer.hasPermissions(this)) BleScheduleServer.start(this)
        // 回到前台也重排一次课前提醒：系统清过闹钟 / 刚在设置里授予通知权限都能恢复
        ClassNotifier.sync(this)
    }
}

/** 盖在关于页上的三个二级页面（版本更新 / 设置提醒时间 / 手动导入课表） */
enum class SubPage { UPDATE_DETAIL, REMINDER_TIME, IMPORT_JSON }

@Composable
fun NexioApp() {
    val snapshot by ScheduleStore.state.collectAsState()

    // 上次崩溃日志：启动时异步读出，读到则盖一层反馈卡（复制 / 继续启动）
    var lastCrash by remember { mutableStateOf<String?>(null) }
    val clipboard = LocalClipboardManager.current
    val appContext = LocalContext.current
    LaunchedEffect(Unit) {
        val crash = withContext(Dispatchers.IO) { CrashReporter.consume(appContext) }
        if (!crash.isNullOrBlank()) lastCrash = crash
    }

    var showAbout by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(LocalTime.now()) }

    /** 盖在关于页上的三个二级页面（版本更新 / 设置提醒时间 / 手动导入课表） */

    var activeSubPage by remember { mutableStateOf<SubPage?>(null) }
    // 二级页的推进进度：1 = 独占屏幕（可见 / 已打开），0 = 完全让位给关于页。\n    // 与关于页→首页同一套动效：推入时底层（关于页）放大 + 压亮，退出时缩小变暗。
    val subProgress = remember { Animatable(0f) }
    // 供测试观察：二级页是否仍在组合中（关闭动画结束后置 false）
    var subMounted by remember { mutableStateOf(false) }
    // 每次进入/返回递增，作动画协程的 key：快速切换时自动取消上一次动画，从当前进度继续
    var subToken by remember { mutableStateOf(0) }

    fun openSubPage(page: SubPage) {
        if (activeSubPage == page) return
        activeSubPage = page
        subToken++
    }

    /** 关闭当前二级页：清空页面状态，由动画协程播完返回动画后再卸载 */
    fun closeSubPage() {
        if (activeSubPage != null) {
            activeSubPage = null
            subToken++
        }
    }

    /**
     * 二级页的进入 / 返回动画（与关于页同一套）：
     * 进入 → 底层（关于页）缩小压暗、二级页 1.10 → 1.0 放大淡入（320ms）；
     * 返回 → 二级页缩回 0.90 并变暗、关于页放大弹回（260ms），播完才卸载二级页。
     */
    LaunchedEffect(subToken) {
        val page = activeSubPage
        if (page != null) {
            if (!subMounted) subProgress.snapTo(0f)
            subMounted = true
            subProgress.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
        } else if (subMounted) {
            subProgress.animateTo(0f, tween(260, easing = FastOutSlowInEasing))
            subMounted = false
        }
    }


    // 同步测试观察状态（仅内存写入，不参与任何组合读取；状态变化时才写，避免每帧分配）
    LaunchedEffect(subMounted, subProgress.value) {
        SubPageTestState.mounted = subMounted
        SubPageTestState.progress = subProgress.value
    }
    // 系统返回键 / 侧边返回手势：二级页打开时先关闭二级页（播返回动画），其余情况交给关于页自己的 BackHandler
    BackHandler(enabled = activeSubPage != null || subMounted) { closeSubPage() }

    // 版本号从 PackageManager 读，不依赖 BuildConfig（生成类在 IDE 索引未同步时会误报找不到）
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val versionName = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }

    // 15 秒一跳：「还有 X 分钟」与状态卡片要跟着时间走
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalTime.now()
            delay(15_000L)
        }
    }

    val scope = rememberCoroutineScope()

    /**
     * 关于页的层级进度：0 = 完全盖住主界面，1 = 完全滑出屏幕右侧。
     *
     * 推入、退出、跟手拖拽全部由这一个 [Animatable] 驱动，所以手势中途松手、
     * 或者在归位动画途中再次按下，都能从当前值继续，不会跳帧。
     */
    val progress = remember { Animatable(1f) }
    var aboutMounted by remember { mutableStateOf(false) }

    BackHandler(enabled = showAbout) { showAbout = false }

    // 打开 / 关闭的统一入口：showAbout 变化即驱动进度
    LaunchedEffect(showAbout) {
        if (showAbout) {
            aboutMounted = true
            progress.snapTo(1f)
            progress.animateTo(0f, tween(320, easing = FastOutSlowInEasing))
        } else if (aboutMounted) {
            progress.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
            aboutMounted = false
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Tokens.Bg)) {
        // 下层主界面：随进度缩小 + 压暗，形成「关于页盖在上面」的层级感。
        // 常驻组合，返回时 Pager 页码与滚动位置都不丢。
        // hierarchicalFocusGroup：关于页打开时把主界面标为非活跃，
        // 表冠焦点只给关于页的列表，避免旋转表冠滚到屏幕背后的主页。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .hierarchicalFocusGroup(active = !showAbout)
                .graphicsLayer {
                    val open = 1f - progress.value
                    val scale = 1f - 0.10f * open
                    scaleX = scale
                    scaleY = scale
                    alpha = 1f - 0.45f * open
                },
        ) {
            HomeScreen(
                payload = snapshot.payload,
                now = now,
                onAbout = { showAbout = true },
            )
        }

        if (aboutMounted) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // 更新日志页 / 提醒时间页 / 手动导入页盖在关于页上时，让关于页让出表冠焦点
                    .hierarchicalFocusGroup(
                        active = activeSubPage == null && !subMounted
                    )
                    .graphicsLayer {
                        translationX = progress.value * size.width
                        // 被二级页盖住时：像首页被关于页盖住一样缩小 + 压暗，返回时放大弹回（同一套参数）
                        val covered = subProgress.value
                        val zoom = 1f - 0.10f * covered
                        scaleX = zoom
                        scaleY = zoom
                        alpha = 1f - 0.45f * covered
                    }
                    .pointerInput(Unit) {
                        val width = size.width.coerceAtLeast(1).toFloat()
                        val tracker = VelocityTracker()
                        detectHorizontalDragGestures(
                            onDragStart = {
                                tracker.resetTracking()
                                scope.launch { progress.stop() }
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                tracker.addPosition(change.uptimeMillis, change.position)
                                scope.launch {
                                    progress.snapTo(
                                        (progress.value + dragAmount / width).coerceIn(0f, 1f)
                                    )
                                }
                            },
                            onDragEnd = {
                                val velocity = tracker.calculateVelocity().x
                                scope.launch {
                                    val close = progress.value > 0.28f || velocity > 900f
                                    if (close) {
                                        progress.animateTo(1f, tween(200, easing = FastOutLinearInEasing))
                                        showAbout = false
                                    } else {
                                        progress.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 400f))
                                    }
                                }
                            },
                            onDragCancel = {
                                scope.launch {
                                    progress.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 400f))
                                }
                            },
                        )
                    },
            ) {
                Box(modifier = Modifier.fillMaxSize().background(Tokens.Bg)) {
                    AboutScreen(
                        meta = snapshot.meta,
                        versionName = versionName,
                        onBack = { showAbout = false },
                        onOpenUpdateDetail = { openSubPage(SubPage.UPDATE_DETAIL) },
                        onOpenReminderTime = { openSubPage(SubPage.REMINDER_TIME) },
                        onOpenImportJson = { openSubPage(SubPage.IMPORT_JSON) },
                    )
                }
            }
        }
        // 二级页面（版本更新 / 设置提醒时间 / 手动导入课表）：盖在关于页之上，
        // 打开时从右侧滑入，返回时向右滑出；向右滑可跟手拖动并返回
        val page = activeSubPage
        if (subMounted && page != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // 与「关于页推入/退出」同一套参数：推入时 1.10 → 1.0 并淡入，退出时缩回 0.90、透明度 0.55
                        val cover = subProgress.value
                        val zoom = 0.90f + 0.10f * cover
                        scaleX = zoom
                        scaleY = zoom
                        alpha = 0.55f + 0.45f * cover
                    }
                    .pointerInput(Unit) {
                        val width = size.width.coerceAtLeast(1).toFloat()
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var lastX = down.position.x
                            var velocity = 0f
                            var lastUptime = down.uptimeMillis
                            var dragging = false
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    if (dragging) {
                                        if (subProgress.value < 0.28f || velocity > 900f) closeSubPage()
                                        else scope.launch { subProgress.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 400f)) }
                                    }
                                    break
                                }
                                val dx = change.position.x - lastX
                                lastX = change.position.x
                                val dt = (change.uptimeMillis - lastUptime).coerceAtLeast(1L)
                                lastUptime = change.uptimeMillis
                                velocity = velocity * 0.6f + (dx / dt * 1000f) * 0.4f
                                if (!dragging && dx > 0f) dragging = true
                                if (dragging) {
                                    change.consume()
                                    val next = (subProgress.value - dx / width).coerceIn(0f, 1f)
                                    scope.launch {
                                        subProgress.stop()
                                        subProgress.snapTo(next)
                                    }
                                }
                            }
                        }
                    },
            ) {
                when (page) {
                    SubPage.UPDATE_DETAIL -> Box(Modifier.fillMaxSize().background(Tokens.Bg)) {
                        UpdateDetailScreen(onBack = { closeSubPage() })
                    }
                    SubPage.REMINDER_TIME -> Box(Modifier.fillMaxSize().background(Tokens.Bg)) {
                        ReminderTimeScreen(onBack = { closeSubPage() })
                    }
                    SubPage.IMPORT_JSON -> Box(Modifier.fillMaxSize().background(Tokens.Bg)) {
                        ImportJsonScreen(onBack = { closeSubPage() })
                    }
                }
            }
        }
        lastCrash?.let { crashText ->
            val crashScroll = rememberScrollState()
            Box(modifier = Modifier.fillMaxSize().background(Tokens.Bg)) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 30.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Label(
                        "上次运行崩溃",
                        TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Tokens.TextPrimary),
                    )
                    Spacer(Modifier.height(6.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(crashScroll)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Tokens.Surface)
                            .padding(8.dp),
                    ) {
                        Label(
                            crashText.take(6000),
                            TextStyle(fontSize = 8.sp, color = Tokens.TextSecondary),
                            maxLines = 500,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PillButton("复制", Tokens.Surface, onClick = {
                            clipboard.setText(AnnotatedString(crashText))
                        })
                        Spacer(Modifier.width(10.dp))
                        PillButton("继续", Tokens.FabBlue, onClick = { lastCrash = null })
                    }
                }
            }
        }
    }
}
