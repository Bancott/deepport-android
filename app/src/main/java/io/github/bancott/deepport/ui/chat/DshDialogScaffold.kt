package io.github.bancott.deepport.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme

/**
 * DSH 弹窗的统一基座（确认需求 / 需要授权 / 后续同类弹窗都用它）。
 *
 * 约定：
 * - 点击空白不关闭（`dismissOnClickOutside = false`），也不响应返回键，避免误触打断审批；
 * - 关闭叉号固定 32dp 触控区 + 18dp 图标，位于标题行右侧，与标题基线对齐；
 * - 标题、序号、分隔线、内容区、底部按钮的位置全部在这里定死，子类只填内容。
 */
@Composable
fun DshDialogScaffold(
    title: String,
    trailing: String? = null,
    onClose: (() -> Unit)? = null,
    footer: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = DsTheme.colors
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnClickOutside = false,
            dismissOnBackPress = false,
        ),
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = colors.dialog,
        ) {
            Column(Modifier.width(340.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 10.dp, top = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        style = DsText.titleBar.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    if (!trailing.isNullOrBlank()) {
                        Text(
                            text = trailing,
                            style = DsText.caption.copy(fontSize = 13.sp),
                            color = colors.textSecondary,
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    if (onClose != null) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .background(androidx.compose.ui.graphics.Color.Transparent)
                                .clickable(onClick = onClose),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "关闭",
                                tint = colors.textSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    } else {
                        Spacer(Modifier.width(10.dp))
                    }
                }
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = colors.outline)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    content = content,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                    content = footer,
                )
            }
        }
    }
}

/** 弹窗底部文字按钮：primary 用主色，其余次级灰；disabled 降到三级灰且不可点 */
@Composable
fun RowScope.DshDialogButton(
    text: String,
    primary: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = DsTheme.colors
    Text(
        text = text,
        style = DsText.label.copy(
            fontSize = 15.sp,
            fontWeight = if (primary) FontWeight.Medium else FontWeight.Normal,
        ),
        color = when {
            !enabled -> colors.textTertiary
            primary -> colors.primary
            else -> colors.textSecondary
        },
        modifier = Modifier
            .padding(horizontal = 2.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

/** 单选项圆点：18dp 外环 + 选中时 9dp 实心点 */
@Composable
fun DshRadioDot(selected: Boolean) {
    val colors = DsTheme.colors
    Box(
        modifier = Modifier.size(18.dp),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
            drawCircle(
                color = if (selected) colors.primary else colors.textTertiary,
                radius = size.minDimension / 2f - 1.dp.toPx(),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx()),
            )
            if (selected) {
                drawCircle(color = colors.primary, radius = 4.5.dp.toPx())
            }
        }
    }
}

/** 弹窗内的一行选项：整行可点，左侧圆点，右侧文案 */
@Composable
fun DshOptionRow(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = DsTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DshRadioDot(selected)
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = DsText.body.copy(fontSize = 15.sp),
            color = if (enabled) colors.textPrimary else colors.textTertiary,
        )
    }
}

/** 弹窗里的小节标题（如「将要执行」） */
@Composable
fun DshDialogSectionLabel(text: String) {
    Text(
        text = text,
        style = DsText.caption.copy(fontSize = 12.sp),
        color = DsTheme.colors.textTertiary,
        modifier = Modifier.padding(bottom = 4.dp),
    )
}
