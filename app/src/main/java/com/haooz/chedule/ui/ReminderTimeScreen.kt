package com.haooz.chedule.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import com.haooz.chedule.R
import com.haooz.chedule.notify.ClassNotifier

/**
 * 「设置提醒时间」页：选择上课前多久发课前通知。
 *
 * 从关于页「主动通知」卡片的「设置提醒时间」进入；点选项即保存（[ClassNotifier.setLeadMinutes]）
 * 并重排下一条提醒，返回键 / 标题左侧箭头回到关于页。
 */
@Composable
fun ReminderTimeScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(ClassNotifier.getLeadMinutes(context)) }
    val scrollState = rememberScrollState()
    val rotaryFocus = remember { FocusRequester() }
    BackHandler { onBack() }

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
                    "设置提醒时间",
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

            Spacer(Modifier.height(12.dp))

            // 课表下发的提前量若不在预设里也一并列出来，保证当前选中项可见
            val options = (ClassNotifier.LEAD_OPTIONS + selected).distinct().sorted()
            for (minutes in options) {
                ReminderLeadOption(
                    minutes = minutes,
                    selected = minutes == selected,
                    onClick = {
                        ClassNotifier.setLeadMinutes(context, minutes)
                        selected = ClassNotifier.getLeadMinutes(context)
                    },
                )
                Spacer(Modifier.height(6.dp))
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}

/** 单个提前量选项：整行可点，当前选中行蓝底 + 右侧白色对勾 */
@Composable
private fun ReminderLeadOption(minutes: Int, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Color(0xFF276DD6) else Tokens.Surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Label(
            "提前 $minutes 分钟",
            TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Color.White),
        )
        Spacer(Modifier.weight(1f))
        if (selected) {
            Canvas(modifier = Modifier.size(16.dp)) {
                val w = size.width
                val h = size.height
                val path = Path().apply {
                    moveTo(w * 0.14f, h * 0.52f)
                    lineTo(w * 0.4f, h * 0.76f)
                    lineTo(w * 0.86f, h * 0.24f)
                }
                drawPath(
                    path = path,
                    color = Color.White,
                    style = Stroke(
                        width = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
        }
    }
}
