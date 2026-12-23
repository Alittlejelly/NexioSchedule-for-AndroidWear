package com.haooz.chedule.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import com.haooz.chedule.R
import com.haooz.chedule.data.ImportedSchedule
import com.haooz.chedule.data.ScheduleImporter
import com.haooz.chedule.sync.WatchSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 导入结果提示 */
private sealed interface ImportState {
    data object Idle : ImportState
    data object Loading : ImportState
    data class Done(val summary: String) : ImportState
    data class Error(val message: String) : ImportState
}

/**
 * 「手动导入课表」页：从手表本地选 JSON 文件导入，或直接粘贴 JSON 文本导入。
 * 导入成功后通过 [WatchSync.onPayload] 落盘（来源「手动导入」），并刷新主页。
 */
@Composable
fun ImportJsonScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var state by remember { mutableStateOf<ImportState>(ImportState.Idle) }
    val scrollState = rememberScrollState()
    val rotaryFocus = remember { FocusRequester() }
    BackHandler { onBack() }

    fun apply(result: Result<ImportedSchedule>) {
        result.fold(
            onSuccess = { imported ->
                WatchSync.onPayload(imported.payloadJson, "手动导入")
                val p = imported.payload
                state = ImportState.Done(
                    "已导入「${p.scheduleName.ifBlank { "未命名课表" }}」\n" +
                        "${p.courses.size} 门课程 · ${imported.formatName}"
                )
            },
            onFailure = { state = ImportState.Error(it.message ?: "导入失败") },
        )
    }

    /** 系统文件选择器：只挑 JSON（部分手表没有文档界面时会退回用「粘贴」） */
    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        state = ImportState.Loading
        scope.launch {
            val result = withContext(Dispatchers.IO) { ScheduleImporter.importUri(context, uri) }
            apply(result)
        }
    }

    Box(modifier = modifier.fillMaxSize().background(Tokens.Bg)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .requestFocusOnHierarchyActive()
                .rotaryScrollable(
                    behavior = RotaryScrollableDefaults.behavior(
                        scrollState,
                        hapticFeedbackEnabled = false,
                    ),
                    focusRequester = rotaryFocus,
                )
                .verticalScroll(scrollState)
                .padding(horizontal = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(32.dp))

            // 标题栏：标题本身水平居中；返回箭头放在标题左侧（按标题实测宽度定位，不随标题字数变化）
            val density = androidx.compose.ui.platform.LocalDensity.current
            var titleW by remember { mutableStateOf(0) }
            var barW by remember { mutableStateOf(0) }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .onSizeChanged { barW = it.width },
            ) {
                Label(
                    "导入课表",
                    TextStyle(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Tokens.TextPrimary,
                    ),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .onSizeChanged { titleW = it.width },
                )
                Image(
                    painter = painterResource(R.drawable.ic_caret_left),
                    contentDescription = "返回",
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset(x = (((barW - titleW) / 2f - with(density) { 30.dp.toPx() }) / density.density).coerceAtLeast(0f).dp)
                        .size(30.dp)
                        .clickable(onClick = onBack)
                        .padding(8.dp),
                )
            }

            Spacer(Modifier.height(2.dp))
            Label(
                "从手表本地选择 JSON 文件，或粘贴课表 JSON",
                TextStyle(fontSize = 10.sp, color = Tokens.TextSecondary),
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
            Spacer(Modifier.height(8.dp))

            when (val s = state) {
                is ImportState.Loading -> {
                    Spacer(Modifier.height(14.dp))
                    LoadingRing()
                    Spacer(Modifier.height(8.dp))
                    Label(
                        "正在解析…",
                        TextStyle(fontSize = 12.sp, color = Tokens.TextSecondary),
                    )
                }
                is ImportState.Done -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF1E5B33))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Label(
                            s.summary,
                            TextStyle(fontSize = 11.sp, color = Color.White, lineHeight = 15.sp),
                            textAlign = TextAlign.Center,
                            maxLines = 3,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    ImportAction("再导入一份", Tokens.Surface) {
                        state = ImportState.Idle
                        filePicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                    }
                    Spacer(Modifier.height(6.dp))
                    ImportAction("完成，返回课表", Color(0xFF276DD6), onClick = onBack)
                }
                is ImportState.Error -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF5A1F1F))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Label(
                            "导入失败：${s.message}",
                            TextStyle(fontSize = 11.sp, color = Color.White, lineHeight = 15.sp),
                            textAlign = TextAlign.Center,
                            maxLines = 3,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    ImportAction("重新导入", Tokens.Surface) { state = ImportState.Idle }
                }
                ImportState.Idle -> {
                    ImportAction("选择 JSON 文件", Color(0xFF276DD6)) {
                        runCatching {
                            filePicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                        }.onFailure { state = ImportState.Error("无法打开文件选择器，请改用「粘贴 JSON」") }
                    }
                    Spacer(Modifier.height(8.dp))
                    ImportAction("粘贴 JSON 文本", Tokens.Surface) {
                        val text = clipboard.getText()?.text.orEmpty()
                        if (text.isBlank()) {
                            state = ImportState.Error("剪贴板是空的，请先复制课表 JSON 文本")
                        } else {
                            state = ImportState.Loading
                            scope.launch {
                                val result = withContext(Dispatchers.IO) { ScheduleImporter.importText(text) }
                                apply(result)
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Label(
                        "支持手表协议整表（protocol=nexio.schedule）与手机端导出的课表 JSON",
                        TextStyle(fontSize = 9.sp, color = Tokens.TextTertiary, lineHeight = 13.sp),
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}

/** 极简加载圈（不依赖 material 组件，避免额外主题约束） */
@Composable
private fun LoadingRing() {
    val spin = rememberInfiniteTransition(label = "importSpin")
    val angle by spin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "importSpinAngle",
    )
    androidx.compose.foundation.Canvas(modifier = Modifier.size(26.dp)) {
        drawArc(
            color = Color.White,
            startAngle = angle,
            sweepAngle = 280f,
            useCenter = false,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = 2.4.dp.toPx(),
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            ),
        )
    }
}

@Composable
private fun ImportAction(text: String, background: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Label(
            text,
            TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.White),
            textAlign = TextAlign.Center,
        )
    }
}
