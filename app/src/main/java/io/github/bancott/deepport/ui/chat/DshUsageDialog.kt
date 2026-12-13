package io.github.bancott.deepport.ui.chat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import io.github.bancott.deepport.data.dsh.remote.DshRepository
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme
import org.json.JSONObject
import java.util.Locale

/**
 * 动作条上那颗「三层圆柱」用量图标（list.js 的 ICONS.usage，20×20 viewBox、stroke 1.5、圆角端点）。
 * 直接用 Canvas 描边复刻：ImageVector 走 tint 时对纯描边图形会有填充/粗细偏差。
 */
private val UsageDbPaths = listOf(
    "M16.3,5.62C16.301,6.12 16.01,6.613 15.457,7.046C14.904,7.48 14.109,7.84 13.151,8.091" +
        "C12.193,8.341 11.107,8.473 10.001,8.473C8.895,8.473 7.808,8.341 6.85,8.091" +
        "C5.892,7.841 5.096,7.48 4.543,7.047C3.99,6.613 3.698,6.121 3.698,5.62" +
        "C3.698,5.119 3.99,4.627 4.543,4.193C5.096,3.759 5.892,3.399 6.85,3.148" +
        "C7.808,2.898 8.895,2.766 10.001,2.766C11.107,2.766 12.193,2.898 13.151,3.149" +
        "C14.109,3.399 14.904,3.759 15.457,4.193C16.01,4.627 16.301,5.119 16.3,5.62Z",
    "M3.7,5.594V13.974",
    "M16.3,5.594V13.974",
    "M3.7,9.805C3.7,10.636 4.364,11.432 5.545,12.02C6.727,12.607 8.329,12.937 10,12.937" +
        "C11.671,12.937 13.274,12.607 14.455,12.02C15.636,11.432 16.3,10.636 16.3,9.805",
    "M3.7,13.974C3.7,14.838 4.364,15.668 5.545,16.279C6.727,16.89 8.329,17.234 10,17.234" +
        "C11.671,17.234 13.274,16.89 14.455,16.279C15.636,15.668 16.3,14.838 16.3,13.974",
)

@Composable
private fun UsageDbIcon(tint: Color, size: Dp = 20.dp) {
    Canvas(Modifier.size(size)) {
        // SVG 的坐标是 0..20 的 viewBox，必须整体缩放到画布尺寸；
        // 直接 drawPath 会按像素解释，图标只有 20px 大，看起来就是个点。
        val s = this.size.minDimension / 20f
        val parser = PathParser()
        scale(s, s, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            UsageDbPaths.forEach { d ->
                drawPath(
                    path = parser.parsePathString(d).toPath(),
                    color = tint,
                    style = Stroke(
                        width = 1.5f,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
        }
    }
}

/**
 * DSH 单轮用量卡片（对齐官方「本轮用量」）：
 *
 * ```
 * 本轮用量                    27,369,640 tok
 * 提供方 / 模型   deepseek-account/deepseek-flash
 * 缓存命中                            98.1%
 * 未缓存输入                       531,698 tok
 * 缓存读取                      26,773,248 tok
 * 缓存写入                             0 tok
 * 输出                            64,694 tok
 * ```
 *
 * 总量 = 未缓存输入 + 缓存读取 + 缓存写入 + 输出（参考值 27,369,640 正好等于四项之和）。
 */
@Composable
fun DshUsageDialog(
    usageJson: String,
    provider: String,
    model: String,
    onDismiss: () -> Unit,
) {
    val colors = DsTheme.colors
    val u = remember(usageJson) { runCatching { JSONObject(usageJson) }.getOrNull() }
    val uncached = u?.optInt("inputTokens", 0) ?: 0
    val cacheRead = u?.optInt("cacheReadTokens", 0) ?: 0
    val cacheWrite = u?.optInt("cacheWriteTokens", 0) ?: 0
    val output = u?.optInt("outputTokens", 0) ?: 0
    val total = DshRepository.parseUsage(u)
    val inputAll = uncached + cacheRead + cacheWrite
    val hit = if (inputAll > 0) cacheRead.toDouble() / inputAll else null
    val modelLine = when {
        provider.isBlank() && model.isBlank() -> "—"
        provider.isBlank() -> model
        model.isBlank() -> provider
        else -> "$provider/$model"
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.surface2,
        ) {
            Column(
                Modifier
                    .width(330.dp)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    UsageDbIcon(tint = colors.textSecondary)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "本轮用量",
                        style = DsText.label.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium),
                        color = colors.textPrimary,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "${fmtInt(total)} tok",
                        style = DsText.label.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                        color = colors.textPrimary,
                    )
                }
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = colors.outline)
                Spacer(Modifier.height(4.dp))

                UsageRow("提供方 / 模型", modelLine, scroll = true)
                UsageRow("缓存命中", hit?.let { String.format(Locale.US, "%.1f%%", it * 100) } ?: "—")
                UsageRow("未缓存输入", "${fmtInt(uncached)} tok")
                UsageRow("缓存读取", "${fmtInt(cacheRead)} tok")
                UsageRow("缓存写入", "${fmtInt(cacheWrite)} tok")
                UsageRow("输出", "${fmtInt(output)} tok")
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UsageRow(label: String, value: String, scroll: Boolean = false) {
    val colors = DsTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = DsText.body.copy(fontSize = 14.sp),
            color = colors.textSecondary,
            maxLines = 1,
        )
        Spacer(Modifier.width(12.dp))
        if (scroll) {
            // 装得下就靠右对齐；装不下由 basicMarquee 自动横向滚动
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Text(
                    text = value,
                    style = DsText.body.copy(fontSize = 14.sp),
                    color = colors.textPrimary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.basicMarquee(
                        repeatDelayMillis = 1200,
                        initialDelayMillis = 600,
                        velocity = 26.dp,
                    ),
                )
            }
        } else {
            Text(
                text = value,
                style = DsText.body.copy(fontSize = 14.sp),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** 千分位：27,369,640（官方卡片不用 K/M） */
internal fun fmtInt(n: Int): String = String.format(Locale.US, "%,d", n)
