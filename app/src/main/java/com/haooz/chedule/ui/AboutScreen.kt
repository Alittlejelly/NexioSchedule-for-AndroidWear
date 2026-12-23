package com.haooz.chedule.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyColumnDefaults
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.material3.TimeText
import androidx.core.content.ContextCompat
import com.haooz.chedule.R
import com.haooz.chedule.data.SyncMeta
import com.haooz.chedule.notify.ClassNotifier
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * 关于页 / 应用状态。
 *
 * 内容按 Vela 版（MI Band Pro 手环端）的关于页逐项对齐：
 *   应用状态头 → 应用信息 → 手机连接状态卡 → 如何使用 → 开发人员名单 → 打赏支持
 * 视觉按 Figma 102:82 的圆屏规范：顶部曲面时间、白色圆形图标、琥珀色渐变状态卡。
 *
 * 版本号由调用方从 PackageManager 读入（不依赖生成的 BuildConfig，
 * 避免 IDE 索引未同步时出现找不到 BuildConfig 的假报错）。
 */
@Composable
fun AboutScreen(
    meta: SyncMeta,
    versionName: String,
    onBack: () -> Unit,
    onOpenUpdateDetail: () -> Unit = {},
    onOpenReminderTime: () -> Unit = {},
    onOpenImportJson: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    // ItemCenter 锚点下，首项顶部落在「屏幕半高 − 项高/2 − scrollOffset」处。
    // 默认开屏把首项滚到屏幕正中，顶部空出一大块；这里给显式初始位置：
    // 首项（标题，高 30dp）顶部正好在 58dp，即曲面时间正下方。
    val initialOffsetPx = with(density) {
        (config.screenHeightDp.dp / 2 - 73.dp).toPx().roundToInt()
    }
    val listState = rememberScalingLazyListState(
        initialCenterItemIndex = 0,
        initialCenterItemScrollOffset = initialOffsetPx,
    )

    val context = LocalContext.current
    // 「主动通知」：课前提醒开关 + 提醒提前量，持久化在 ClassNotifier 的 SharedPreferences 里
    var notifyEnabled by remember { mutableStateOf(ClassNotifier.isEnabled(context)) }
    var notifyHint by remember { mutableStateOf<String?>(null) }

    // Android 13+ 发通知需要运行时权限：打开开关时申请，拒绝就把开关退回关闭
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            ClassNotifier.setEnabled(context, true)
            notifyEnabled = true
            notifyHint = null
        } else {
            ClassNotifier.setEnabled(context, false)
            notifyEnabled = false
            notifyHint = "未授予通知权限，主动通知已关闭"
        }
    }

    fun onNotifyToggle(want: Boolean) {
        notifyHint = null
        if (!want) {
            ClassNotifier.setEnabled(context, false)
            notifyEnabled = false
            return
        }
        ClassNotifier.setEnabled(context, true)
        notifyEnabled = true
        val needsRuntimePermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (needsRuntimePermission) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (!ClassNotifier.canPostNotifications(context)) {
            notifyHint = "系统通知未开启，请在系统设置中允许"
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        ScalingLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = Tokens.ScreenPaddingH,
                end = Tokens.ScreenPaddingH,
                top = 58.dp,
                bottom = 30.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            scalingParams = ScalingLazyColumnDefaults.scalingParams(),
            // 关掉 autoCentering：它会在列表头部插占位 Spacer，抢占 index 0，
            // 使上面的 initialCenterItemIndex = 0 指向 Spacer 而不是标题
            autoCentering = null,
            // 表冠滚动：默认触觉反馈依赖 Google Wear 系统库（小米手表5上不存在，会闪退），
            // hapticFeedbackEnabled = false 绕开它；详见 HomeScreen 同款注释
            rotaryScrollableBehavior = RotaryScrollableDefaults.behavior(
                listState,
                hapticFeedbackEnabled = false,
            ),
        ) {
            // 「应用状态」标题跟随列表滚动
            item { AboutHeader(onBack = onBack) }

            item { AppIdentity(versionName) }

            item {
                StatusCard(
                    lastSyncAt = meta.lastReceivedAt,
                    error = meta.lastError,
                )
            }

            item { SectionHeader("版本更新") }
            item { UpdateCard(versionName, onOpenUpdateDetail) }

            // 「主动通知」放在版本更新卡片下面；「设置提醒时间」进入独立页面
            item {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    NotifyCard(
                        enabled = notifyEnabled,
                        onToggle = { onNotifyToggle(it) },
                        onTimeSettingClick = onOpenReminderTime,
                    )
                    notifyHint?.let { hint ->
                        Label(
                            hint,
                            TextStyle(fontSize = 9.sp, color = Tokens.TextSecondary),
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                        )
                    }
                }
            }

            // 手动导入课表 JSON（不走蓝牙也能换课表）
            item { ImportCard(onClick = onOpenImportJson) }

            item { SectionHeader("如何使用") }
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Tokens.CardRadius))
                        .background(Tokens.Surface)
                        .padding(vertical = 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    HowLine("安卓手机下载")
                    HowLine("Nexio课程表")
                    HowLine("在手机端设置-导入导出-导出中导入课表")
                }
            }

            item { SectionHeader("开发人员名单") }
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Tokens.CardRadius))
                        .background(Tokens.Surface)
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    CreditRow(R.drawable.avatar_1, "一個小果冻", "快应用开发设计")
                    CreditRow(R.drawable.avatar_3, "安龙 Aurysian", "快应用 UI 设计")
                    CreditRow(R.drawable.avatar_2, "Sunlight", "原应用开发设计")
                }
            }

            item { SectionHeader("打赏支持") }
            item { RewardCard() }
        }

        // 贴合屏幕上边缘的曲面时间（覆盖层，不参与列表滚动）
        TimeText(modifier = Modifier.align(Alignment.TopCenter))
    }
}

/** 标题栏（列表首项，跟随滚动）：箭头紧贴标题左侧，整组居中；末尾补等宽透明占位让标题落在屏幕中线 */
@Composable
private fun AboutHeader(onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_caret_left),
            contentDescription = "返回",
            modifier = Modifier
                .size(30.dp)
                .clickable(onClick = onBack)
                .padding(8.dp),
        )
        Spacer(Modifier.width(2.dp))
        Label(
            "应用状态",
            TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Tokens.TextPrimary),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.width(32.dp))
    }
}

@Composable
private fun AppIdentity(versionName: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(R.drawable.about_icon_round),
            contentDescription = null,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(Color.White),
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Label(
                "Nexio课程表",
                TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Tokens.TextPrimary),
            )
            Label(
                "v$versionName",
                TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, color = Tokens.TextTertiary),
            )
        }
    }
}

/**
 * 打赏卡（照 Vela 版 .rw-card）：
 * 一张白色圆角卡，二维码整块贴在上方，底部是绿色弧形横带（rw_band 上缘自带弧线），
 * 「微信」白色粗体压在带上。
 *
 * 注意不要写成「二维码在左、绿带在右」的横向排布——绿带是给白卡收口的，
 * 放在二维码旁边会像一块飘着的绿色方块，也就是之前看到的错位。
 */
@Composable
private fun RewardCard() {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(144.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painter = painterResource(R.drawable.img_reward_qr),
                contentDescription = "微信赞赏码",
                modifier = Modifier
                    .padding(top = 8.dp)
                    .width(104.dp)
                    .aspectRatio(232f / 252f),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(59.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Image(
                    painter = painterResource(R.drawable.rw_band),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.FillBounds,
                )
                Label(
                    "微信",
                    TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White),
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun HowLine(text: String) {
    Label(
        text,
        TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Tokens.TextPrimary),
        modifier = Modifier.padding(vertical = 1.dp),
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun CreditRow(avatarRes: Int, name: String, role: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(
            painter = painterResource(avatarRes),
            contentDescription = null,
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape),
        )
        Spacer(Modifier.width(8.dp))
        Column {
            Label(name, TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Tokens.TextPrimary))
            Label(role, TextStyle(fontSize = 10.sp, color = Tokens.TextSecondary))
        }
    }
}

/**
 * 状态卡：渐变底 + 时间 + 右上徽标（Figma #102:62）。
 * BLE 连接只在推送课表那几秒真实存在，所以不显示「已连接/未连接」瞬时态：
 * 只要连接过（收到过一次课表）就整卡绿色 + 对勾，标题恒为「最近一次连接」，
 * 时间为最近一次收到课表的时刻；从未收到过才是琥珀色 + 印章。
 */
@Composable
private fun StatusCard(lastSyncAt: Long, error: String) {
    val everConnected = lastSyncAt > 0
    val topColor = if (everConnected) Tokens.StatusOkTop else Tokens.StatusWarnTop
    val bottomColor = Tokens.StatusWarnBottom
    val accent = if (everConnected) Tokens.StatusOkAccent else Tokens.StatusWarnAccent

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .background(Brush.verticalGradient(0f to topColor, 1f to bottomColor)),
    ) {
        Column(
            modifier = Modifier.padding(start = 9.dp, top = 7.dp, end = 9.dp, bottom = 9.dp),
        ) {
            Label(
                "最近一次连接",
                TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Tokens.TextPrimary),
            )
            Spacer(Modifier.height(2.dp))
            Label(
                syncTimeText(lastSyncAt),
                TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold, color = accent),
            )
            // 从未连接过时把失败原因直接摆出来：是没发现手机、还是拉取失败，
            // 否则只有一个 --:--，出问题只能靠猜。
            if (!everConnected && error.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Label(
                    error,
                    TextStyle(fontSize = 9.sp, color = Tokens.TextTertiary),
                    maxLines = 2,
                )
            }
        }
        Image(
            painter = painterResource(if (everConnected) R.drawable.ic_check else R.drawable.ic_seal),
            contentDescription = null,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 8.dp, top = 6.dp)
                .size(53.dp),
        )
    }
}

/**
 * 「主动通知」设置卡（画板「按钮打开样式」）：
 * 一行开关（主动通知）+ 一行可点的「设置提醒时间」。深灰圆角卡 + 右侧蓝色胶囊开关。
 */
@Composable
internal fun NotifyCard(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onTimeSettingClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Tokens.Surface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .toggleable(value = enabled, role = Role.Switch, onValueChange = onToggle)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(
                "主动通知",
                TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Medium, color = Color.White),
            )
            Spacer(Modifier.weight(1f))
            NotifySwitch(checked = enabled)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clickable(onClick = onTimeSettingClick)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(
                "设置提醒时间",
                TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Medium, color = Color.White),
            )
        }
    }
}

/** 设计稿里的胶囊开关：56×28dp，开启 #3773FF，白色圆点 22dp、四周留 3dp */
@Composable
private fun NotifySwitch(checked: Boolean) {
    val fraction by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(durationMillis = 160),
        label = "notifySwitch",
    )
    Canvas(modifier = Modifier.size(width = 56.dp, height = 28.dp)) {
        val radius = size.height / 2f
        drawRoundRect(
            color = lerp(Color(0xFF48484A), Color(0xFF3773FF), fraction),
            cornerRadius = CornerRadius(radius, radius),
        )
        val thumbRadius = 22.dp.toPx() / 2f
        val inset = 3.dp.toPx()
        val startX = inset + thumbRadius
        val endX = size.width - inset - thumbRadius
        drawCircle(
            color = Color.White,
            radius = thumbRadius,
            center = Offset(startX + (endX - startX) * fraction, size.height / 2f),
        )
    }
}

/** 「手动导入课表」入口卡：点整张卡进入导入页 */
@Composable
private fun ImportCard(onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Tokens.Surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Label(
            "手动导入课表",
            TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Medium, color = Color.White),
        )
        Spacer(Modifier.height(2.dp))
        Label(
            "从手表本地选择 JSON 文件，或粘贴 JSON 文本",
            TextStyle(fontSize = 10.sp, color = Tokens.TextSecondary),
        )
    }
}

private val syncFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

private fun syncTimeText(lastSyncAt: Long): String {
    if (lastSyncAt <= 0) return "--:--"
    return runCatching {
        Instant.ofEpochMilli(lastSyncAt)
            .atZone(ZoneId.systemDefault())
            .toLocalTime()
            .format(syncFormatter)
    }.getOrDefault("--:--")
}

/**
 * 在线更新卡片（画板29）：黑→蓝渐变 + 当前版本 + 检查更新 + 箭头徽标。
 * 检查/下载逻辑在 [UpdateSession]；「版本更新」详情页是独立页面
 * （[UpdateDetailScreen]，由 MainActivity 挂载）。
 *
 * 整张卡片都可点击进入更新页；只有左下角「检查更新」按钮只触发检查
 * （按钮是独立的可点击子项，会自己消费点击，不会冒泡到整卡）。
 */
@Composable
private fun UpdateCard(currentVersionName: String, onOpenDetail: () -> Unit) {
    val context = LocalContext.current
    val ui = UpdateSession.ui

    // 检测到新版本时自动进入更新页（更新详情由独立页面展示）
    LaunchedEffect(ui) {
        if (ui is UpdateUi.HasUpdate) onOpenDetail()
    }

    UpdateCardContent(
        currentVersionName = currentVersionName,
        ui = ui,
        onOpenDetail = onOpenDetail,
        onCheck = { UpdateSession.check(context) },
    )
}

/** [UpdateCard] 的无状态内容：便于离屏测试「整卡进详情、按钮只检查」的点击行为 */
@Composable
internal fun UpdateCardContent(
    currentVersionName: String,
    ui: UpdateUi,
    onOpenDetail: () -> Unit,
    onCheck: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.verticalGradient(0f to UpdateCardTop, 1f to UpdateCardBottom))
            .clickable(onClickLabel = "查看更新日志", onClick = onOpenDetail),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 9.dp, end = 12.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Label(
                    "当前版本",
                    TextStyle(fontSize = 12.sp, color = Color.White),
                )
                Spacer(Modifier.height(2.dp))
                Label(
                    "v$currentVersionName",
                    TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White),
                )
                when (val s = ui) {
                    UpdateUi.Checking -> {
                        Spacer(Modifier.height(3.dp))
                        Label(
                            "正在检查更新…",
                            TextStyle(fontSize = 10.sp, color = Color.White.copy(alpha = 0.7f)),
                        )
                    }
                    UpdateUi.UpToDate -> {
                        Spacer(Modifier.height(3.dp))
                        Label(
                            "已是最新版本",
                            TextStyle(fontSize = 10.sp, color = Color.White.copy(alpha = 0.7f)),
                        )
                    }
                    is UpdateUi.HasUpdate -> {
                        Spacer(Modifier.height(3.dp))
                        Label(
                            "发现新版本 v${s.info.versionName}",
                            TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White),
                        )
                    }
                    is UpdateUi.Failed -> {
                        Spacer(Modifier.height(3.dp))
                        Label(
                            s.message,
                            TextStyle(fontSize = 10.sp, color = Color.White.copy(alpha = 0.7f)),
                            maxLines = 2,
                        )
                    }
                    else -> {}
                }
                Spacer(Modifier.height(6.dp))
                UpdatePill("检查更新", onClick = onCheck)
            }
            // 右上箭头徽标（画板 30）：纯装饰，点击由整张卡片统一接管
            Image(
                painter = painterResource(R.drawable.ic_update_badge),
                contentDescription = null,
                modifier = Modifier.size(46.dp),
            )
        }
    }
}
