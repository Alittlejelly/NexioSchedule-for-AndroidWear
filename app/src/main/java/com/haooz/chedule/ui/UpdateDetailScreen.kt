package com.haooz.chedule.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import com.haooz.chedule.update.AppUpdate
import java.io.File

/*
 * 「版本更新」详情页，按 468×468 圆屏设计稿还原：
 *   - 整屏竖向渐变：#050C19（上部 1/3 纯色）→ #2358AF（屏幕底部），无卡片底色
 *   - 顶部：白色返回箭头 + 居中标题「版本更新」（36px）
 *   - 中部可滚动日志：版本号 36px；「更新日志」与正文 32px、行高 41.2px
 *   - 底部固定 CTA：#276DD6 实色胶囊（201×67，圆角 33.5），文字「检查更新」32px
 *
 * 设计稿以 468px 画布绘制，实际逻辑屏宽 240dp，所以这里按 240/468 等比换算
 * （不同于 Tokens 里 480 画布 ÷2 的写法）。尺寸常量均写设计稿 px，便于对照。
 */
private const val UPDATE_DESIGN_WIDTH_PX = 468f
private const val UPDATE_SCREEN_WIDTH_DP = 240f
private const val UPDATE_DESIGN_SCALE = UPDATE_SCREEN_WIDTH_DP / UPDATE_DESIGN_WIDTH_PX

private fun updateDp(designPx: Float): Dp = (designPx * UPDATE_DESIGN_SCALE).dp
private fun updateSp(designPx: Float): TextUnit = (designPx * UPDATE_DESIGN_SCALE).sp

private val DetailBgTop = Color(0xFF050C19)
/** 设计稿渐变终点 #327EFA 在 y=624（画布外），画布底部 y=468 处的实际颜色 */
private val DetailBgBottom = Color(0xFF2358AF)
private val DetailAction = Color(0xFF276DD6)
/** 日志滚动区底边处的背景色（设计稿渐变在 y≈377px 的值），用于滚动淡出遮罩 */
private val DetailScrollFade = Color(0xFF1A4283)

/** 设计稿统一字距（字距略收紧，贴近设计稿的字面宽度） */
private val DetailTracking = (-0.03).em

/** 「1. 修复…」→「1.修复…」：设计稿列表序号后不带空格 */
private val NumberedItemSpace = Regex("""(?m)^(\d+\.)[ \t]+""")

/**
 * 「版本更新」详情页：独立全屏页面，从关于页的更新卡片进入。
 * 有新版本时展示新版本日志 + 下载/安装；已是最新时展示当前版本的更新日志。
 * 状态来自 [UpdateSession]，与关于页的更新卡片共享，页面切换不打断下载。
 */
@Composable
fun UpdateDetailScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // 读取 Snapshot 状态即建立订阅，UpdateSession 里任何变化都会触发重组
    val ui = UpdateSession.ui
    val currentVersionName = remember(context) { AppUpdate.currentVersionName(context) }
    BackHandler { onBack() }

    // 进入页面：先读上次检查的本地缓存（没点过检查更新也有日志可看），
    // 然后自动检测一次更新，结果回来即刷新页面
    LaunchedEffect(Unit) {
        UpdateSession.loadCache(context)
        if (UpdateSession.ui == UpdateUi.Idle) UpdateSession.check(context)
    }

    // 下载中 / 下载完成时 ui 不再携带 Info，需要从最近一次检查结果里取；
    // 按 versionCode 取最新的，避免旧的「已是最新」记录盖过刚发现的新版本。
    val info = (ui as? UpdateUi.HasUpdate)?.info
        ?: listOfNotNull(UpdateSession.cachedLog, UpdateSession.currentLog)
            .maxByOrNull { it.versionCode }

    UpdateDetailContent(
        ui = ui,
        info = info,
        currentVersionName = currentVersionName,
        onBack = onBack,
        onCheck = { UpdateSession.check(context) },
        onDownload = { UpdateSession.download(context, it) },
        onInstall = { UpdateSession.install(context, it) },
        modifier = modifier,
    )
}

/**
 * 无状态页面内容，方便离屏截图核对设计稿。
 * 顶部标题栏与底部操作区固定，中间日志区域独立滚动（表冠 / 触摸）。
 */
@Composable
internal fun UpdateDetailContent(
    ui: UpdateUi,
    info: AppUpdate.Info?,
    currentVersionName: String,
    onBack: () -> Unit,
    onCheck: () -> Unit,
    onDownload: (AppUpdate.Info) -> Unit,
    onInstall: (File) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    val rotaryFocus = remember { FocusRequester() }

    // 设计稿版本号不带空格：v1.0.3 Wear → v1.0.3Wear
    val versionName = info?.versionName?.takeIf { it.isNotBlank() } ?: currentVersionName
    val versionLabel = "v" + versionName.replace(" ", "")

    val notes = info?.notes?.trim().orEmpty()
    val fallback = when (ui) {
        UpdateUi.Idle, UpdateUi.Checking -> "正在检查更新…"
        is UpdateUi.Failed -> ui.message
        UpdateUi.UpToDate -> "已是最新版本"
        else -> ""
    }
    val logBody = NumberedItemSpace.replace(notes.ifBlank { fallback }, "$1")
    // 版本号单独一行 36px；「更新日志」+ 正文 32px / 行高 41.2px（设计稿同一网格）
    val logText = buildString {
        append("更新日志")
        if (logBody.isNotBlank()) {
            append('\n')
            append(logBody)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to DetailBgTop,
                    // 设计稿渐变：y 0..156.9 保持 #050C19，之后线性过渡到 #327EFA（y=624.2）
                    156.892f / 468f to DetailBgTop,
                    1f to DetailBgBottom,
                )
            ),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // ===== 顶部标题栏（固定）=====
            Spacer(Modifier.height(updateDp(40.1f)))
            // 标题栏：标题本身水平居中；返回箭头放在标题左侧（按标题实测宽度定位）
            val density = androidx.compose.ui.platform.LocalDensity.current
            var titleW by remember { mutableStateOf(0) }
            var barW by remember { mutableStateOf(0) }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(30.dp)
                    .onSizeChanged { barW = it.width },
            ) {
                Label(
                    "版本更新",
                    TextStyle(
                        fontSize = updateSp(36f),
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                        letterSpacing = DetailTracking,
                    ),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .onSizeChanged { titleW = it.width },
                )
                // 返回箭头：可见图形 17×30px，点击热区 32dp；x 由标题宽度动态算出，始终紧贴标题左侧
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset(
                            x = (((barW - titleW) / 2f - with(density) { 32.dp.toPx() }) / density.density)
                                .coerceAtLeast(0f).dp
                        )
                        .size(32.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    BackChevron()
                }
            }
            Spacer(Modifier.height(updateDp(11.5f)))

            // ===== 日志区（中间自适应高度，内部滚动）=====
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .requestFocusOnHierarchyActive()
                    .rotaryScrollable(
                        behavior = RotaryScrollableDefaults.behavior(
                            scrollState,
                            hapticFeedbackEnabled = false,
                        ),
                        focusRequester = rotaryFocus,
                    ),
            ) {
                // 滚动内容
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = updateDp(54f), end = updateDp(42f)),
                    ) {
                        // 版本号：36px，独立一行。容器高度 35.9px 是按设计稿里
                        // 「版本号墨迹底 → 更新日志墨迹顶」的间距倒推的占位（不是行高）
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(updateDp(35.9f)),
                        ) {
                            BasicText(
                                text = versionLabel,
                                style = TextStyle(
                                    fontSize = updateSp(36f),
                                    fontWeight = FontWeight.Medium,
                                    color = Color.White,
                                    letterSpacing = DetailTracking,
                                ),
                                modifier = Modifier.wrapContentHeight(Alignment.Top, unbounded = true),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicText(
                            text = logText,
                            style = TextStyle(
                                fontSize = updateSp(32f),
                                lineHeight = updateSp(41.2f),
                                fontWeight = FontWeight.Medium,
                                color = Color.White,
                                letterSpacing = DetailTracking,
                            ),
                            maxLines = 200,
                            overflow = TextOverflow.Ellipsis,
                        )
                        // 已有缓存日志但本次检查失败时，把失败原因补在日志下方
                        if (ui is UpdateUi.Failed && info != null && notes.isNotBlank()) {
                            Spacer(Modifier.height(updateDp(14f)))
                            Label(
                                "检查失败：${ui.message}",
                                TextStyle(
                                    fontSize = updateSp(26f),
                                    lineHeight = updateSp(34f),
                                    color = Color.White.copy(alpha = 0.78f),
                                    letterSpacing = DetailTracking,
                                ),
                                maxLines = 4,
                            )
                        }
                    }
                }

                // 日志超出一屏时：上下边缘按背景色渐隐，提示还能滚动，也避免文字被硬切半行。
                // 遮罩是滚动容器（外层 Box）的子项，所以固定不动，不随日志一起滚走。
                if (scrollState.value > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(updateDp(26f))
                            .background(
                                Brush.verticalGradient(0f to DetailBgTop, 1f to Color.Transparent)
                            ),
                    )
                }
                if (scrollState.maxValue > 0 && scrollState.value < scrollState.maxValue) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(updateDp(30f))
                            .background(
                                Brush.verticalGradient(0f to Color.Transparent, 1f to DetailScrollFade)
                            ),
                    )
                }
            }

            // ===== 底部操作区（固定）=====
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = updateDp(24f)),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when (val s = ui) {
                    is UpdateUi.Downloading -> DownloadingAction(s.progress)
                    is UpdateUi.Ready -> {
                        Label(
                            "下载完成，请在安装器中确认",
                            TextStyle(
                                fontSize = updateSp(24f),
                                color = Color.White.copy(alpha = 0.82f),
                                letterSpacing = DetailTracking,
                            ),
                            modifier = Modifier.padding(horizontal = updateDp(70f)),
                            maxLines = 2,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(updateDp(10f)))
                        DetailActionButton("安装", onClick = { onInstall(s.file) })
                    }
                    is UpdateUi.HasUpdate -> DetailActionButton(
                        "下载并安装",
                        onClick = { onDownload(s.info) },
                    )
                    else -> DetailActionButton("检查更新", onClick = onCheck)
                }
            }
        }
    }
}

/** 底部实色蓝胶囊按钮（201×67，圆角 33.5，设计稿 #276DD6） */
@Composable
private fun DetailActionButton(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .width(updateDp(201f))
            .height(updateDp(67f))
            .clip(RoundedCornerShape(updateDp(33.5f)))
            .background(DetailAction)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Label(
            text,
            TextStyle(
                fontSize = updateSp(32f),
                fontWeight = FontWeight.Medium,
                color = Color.White,
                letterSpacing = DetailTracking,
            ),
            textAlign = TextAlign.Center,
        )
    }
}

/** 下载进度：保持按钮同高，避免进度变化时日志区跳动 */
@Composable
private fun DownloadingAction(progress: Int) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(updateDp(67f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(updateDp(10f)),
        ) {
            Box(
                modifier = Modifier
                    .width(updateDp(201f))
                    .height(updateDp(10f))
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.18f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progress.coerceIn(0, 100) / 100f)
                        .clip(RoundedCornerShape(50))
                        .background(DetailAction),
                )
            }
            Label(
                "正在下载… ${progress.coerceIn(0, 100)}%",
                TextStyle(
                    fontSize = updateSp(26f),
                    color = Color.White.copy(alpha = 0.85f),
                    letterSpacing = DetailTracking,
                ),
            )
        }
    }
}

/** 返回箭头：设计稿为 4px 圆头描边，外接框 17×30px */
@Composable
private fun BackChevron() {
    Canvas(modifier = Modifier.size(width = updateDp(17f), height = updateDp(30f))) {
        val stroke = updateDp(4f).toPx()
        val inset = stroke / 2f
        val path = Path().apply {
            moveTo(size.width - inset, inset)
            lineTo(inset, size.height / 2f)
            lineTo(size.width - inset, size.height - inset)
        }
        drawPath(
            path = path,
            color = Color.White,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}
