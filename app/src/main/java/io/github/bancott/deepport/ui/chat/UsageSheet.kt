package io.github.bancott.deepport.ui.chat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.bancott.deepport.R
import io.github.bancott.deepport.ui.common.SvgIcon
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime

/** 官方文档单价（元 / 百万 tokens），高峰为空闲的两倍 */
object UsagePricing {

    data class Price(val hit: Double, val miss: Double, val output: Double)

    private val FLASH = Price(hit = 0.04, miss = 2.0, output = 8.0)
    private val PRO = Price(hit = 0.30, miss = 9.0, output = 27.0)

    /** 北京时间 周一至周五 9:00-12:00、14:00-18:00 为高峰（节假日未单独扣除） */
    fun isPeak(now: ZonedDateTime = ZonedDateTime.now(ZoneId.of("Asia/Shanghai"))): Boolean {
        if (now.dayOfWeek == DayOfWeek.SATURDAY || now.dayOfWeek == DayOfWeek.SUNDAY) return false
        val hour = now.hour
        return hour in 9..11 || hour in 14..17
    }

    fun priceFor(model: String, peak: Boolean): Price {
        val base = if (model.contains("pro", ignoreCase = true)) PRO else FLASH
        return if (peak) base else Price(base.hit / 2, base.miss / 2, base.output / 2)
    }

    fun money(value: Double): String =
        BigDecimal.valueOf(value)
            .setScale(8, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()

    fun priceText(value: Double): String =
        BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()

    fun tokens(value: Int): String = String.format(java.util.Locale.US, "%,d", value)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsageSheet(
    message: MessageUi,
    contextWindowK: Int,
    model: String,
    contextTokens: Int,
    onDismiss: () -> Unit,
) {
    val colors = DsTheme.colors
    // 面板两层底色：深色 30/41，浅色 248/255（固定值，不跟主题其它色联动）
    val dark = colors.bg.luminance() < 0.5f
    val sheetColor = if (dark) Color(0xFF1E1E1E) else Color(0xFFF8F8F8)
    val cardColor = if (dark) Color(0xFF292929) else Color(0xFFFFFFFF)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val usage = message.usage ?: TokenUsage()
    val peak = UsagePricing.isPeak()
    val price = UsagePricing.priceFor(model, peak)
    val hit = usage.cacheHit
    val miss = usage.prompt
    val output = usage.completion
    val hitCost = hit / 1_000_000.0 * price.hit
    val missCost = miss / 1_000_000.0 * price.miss
    val outputCost = output / 1_000_000.0 * price.output
    val ocrPages = usage.ocrPages
    val ocrCost = ocrPages / 1000.0 * 1.5
    val sections = buildList {
        if (ocrPages > 0) {
            add(
                UsageSection(
                    title = "OCR",
                    subtitle = "文件解析",
                    price = "1.5 元 / 千页",
                    count = ocrPages,
                    unit = "页",
                    amount = UsagePricing.money(ocrCost) + " 元",
                    cost = ocrCost,
                ),
            )
        }
        if (hit > 0) {
            add(
                UsageSection(
                    title = "输入",
                    subtitle = "缓存命中",
                    price = UsagePricing.priceText(price.hit) + " 元 / 百万 tokens",
                    count = hit,
                    unit = "tokens",
                    amount = UsagePricing.money(hitCost) + " 元",
                    cost = hitCost,
                ),
            )
        }
        if (miss > 0) {
            add(
                UsageSection(
                    title = "输入",
                    subtitle = "缓存未命中",
                    price = UsagePricing.priceText(price.miss) + " 元 / 百万 tokens",
                    count = miss,
                    unit = "tokens",
                    amount = UsagePricing.money(missCost) + " 元",
                    cost = missCost,
                ),
            )
        }
        add(
            UsageSection(
                title = "输出",
                subtitle = "",
                price = UsagePricing.priceText(price.output) + " 元 / 百万 tokens",
                count = output,
                unit = "tokens",
                amount = UsagePricing.money(outputCost) + " 元",
                cost = outputCost,
            ),
        )
    }
    val totalCost = sections.sumOf { it.cost }
    val window = (contextWindowK.coerceAtLeast(1)) * 1000
    val usedPercent = (contextTokens * 100.0 / window).coerceIn(0.0, 100.0)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        // 关键：内容高于半屏时也一次展开到位，不停在半展开状态
        sheetState = sheetState,
        containerColor = sheetColor,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 6.dp)
                    .size(width = 36.dp, height = 5.dp)
                    .background(Color(0xFF5F6064), CircleShape),
            )
        },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
        ) {
            Row(
                Modifier.padding(start = 18.dp, end = 18.dp, top = 28.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SvgIcon(
                    R.drawable.ic_usage_outline_20,
                    tint = colors.textPrimary,
                    size = 20.dp,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "本轮消耗额度",
                    style = DsText.bodyTight.copy(fontSize = 19.sp, fontWeight = FontWeight.Medium),
                    color = colors.textPrimary,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = UsagePricing.money(totalCost) + " 元",
                    style = DsText.bodyTight.copy(
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    ),
                    color = colors.textPrimary,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                modifier = Modifier.padding(horizontal = 18.dp),
                text = "按「${if (peak) "高峰时段" else "低谷时段"}」价格估算",
                style = DsText.caption.copy(fontSize = 14.sp),
                color = colors.textSecondary,
            )
            Spacer(Modifier.height(20.dp))

            Column(
                Modifier
                    .fillMaxWidth()
                    .background(cardColor, RoundedCornerShape(18.dp))
                    .padding(horizontal = 26.dp, vertical = 28.dp),
            ) {
                sections.forEachIndexed { index, section ->
                    if (index > 0) {
                        HorizontalDivider(
                            color = colors.outline,
                            thickness = 1.dp,
                            modifier = Modifier.padding(start = 104.dp, top = 16.dp, bottom = 16.dp),
                        )
                    }
                    PriceGroup(section)
                }
            }

            Spacer(Modifier.height(20.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ContextRing(percent = usedPercent, track = colors.outline, accent = colors.textSecondary)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "截止到本轮，上下文已占用 ${usedPercent.toInt()}%",
                    style = DsText.caption.copy(fontSize = 14.sp),
                    color = colors.textSecondary,
                )
            }
        }
    }
}

/** 上下文占用环：底环 + 按比例画的进度弧（圆头） */
@Composable
private fun ContextRing(percent: Double, track: Color, accent: Color) {
    Canvas(Modifier.size(18.dp)) {
        val stroke = 3.dp.toPx()
        val inset = stroke / 2
        val arcSize = Size(size.width - stroke, size.height - stroke)
        drawArc(
            color = track,
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        val sweep = (percent / 100.0 * 360.0).toFloat().coerceIn(0f, 360f)
        if (sweep > 0f) {
            drawArc(
                color = accent,
                startAngle = -90f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
    }
}

private data class UsageSection(
    val title: String,
    val subtitle: String,
    val price: String,
    val count: Int,
    val unit: String,
    val amount: String,
    val cost: Double,
)

@Composable
private fun PriceGroup(section: UsageSection) {
    val colors = DsTheme.colors
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.width(104.dp)) {
            Text(
                text = section.title,
                style = DsText.bodyTight.copy(fontSize = 15.sp),
                color = colors.textPrimary,
            )
            if (section.subtitle.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = section.subtitle,
                    style = DsText.caption.copy(fontSize = 15.sp),
                    color = colors.textSecondary,
                )
            }
        }
        Column(Modifier.weight(1f)) {
            PriceLine("单价", section.price)
            PriceLine("用量", UsagePricing.tokens(section.count) + " " + section.unit)
            PriceLine("金额", section.amount)
        }
    }
}

@Composable
private fun PriceLine(label: String, value: String) {
    val colors = DsTheme.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = DsText.caption.copy(fontSize = 15.sp, lineHeight = 28.sp),
            color = colors.textSecondary,
            modifier = Modifier.width(44.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = DsText.bodyTight.copy(
                fontSize = 13.sp,
                lineHeight = 28.sp,
                fontFamily = FontFamily.Monospace,
            ),
            color = colors.textPrimary,
            textAlign = TextAlign.End,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}
