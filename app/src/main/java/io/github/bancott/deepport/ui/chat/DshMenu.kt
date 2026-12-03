package io.github.bancott.deepport.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.bancott.deepport.ui.common.AppText as Text
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme

/** 一处可选项：权限/模式/模型/工作区/推理等级共用。 */
data class DshMenuOption(val id: String, val label: String, val iconRes: Int? = null)

/** DSH 通用选择菜单：底边贴锚点顶线，列表超過高度可滚动。 */
@Composable
fun DshPickerPopup(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    anchor: Rect?,
    options: List<DshMenuOption>,
    selectedId: String? = null,
    width: Dp = 220.dp,
    gap: Dp = 8.dp,
    onSelect: (DshMenuOption) -> Unit,
) {
    if (!expanded) return
    val colors = DsTheme.colors
    val gapPx = with(LocalDensity.current) { gap.toPx() }
    Popup(
        popupPositionProvider = DshAnchoredPositionProvider(anchor, gapPx),
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true),
    ) {
        Surface(
            modifier = Modifier.width(width),
            shape = RoundedCornerShape(MenuCorner),
            color = colors.surface3,
            shadowElevation = 8.dp,
        ) {
            LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                itemsIndexed(options) { index, option ->
                    if (index > 0) SessionMenuDivider()
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clickable { onSelect(option) }
                            .padding(start = 16.dp, end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (option.iconRes != null) {
                            io.github.bancott.deepport.ui.common.SvgIcon(
                                option.iconRes,
                                tint = colors.textSecondary,
                                size = 16.dp,
                            )
                            androidx.compose.foundation.layout.Spacer(Modifier.width(10.dp))
                        }
                        Text(
                            text = option.label,
                            style = DsText.body.copy(fontSize = 15.sp),
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (option.id == selectedId) {
                            Text("✓", style = DsText.body.copy(fontSize = 16.sp), color = colors.primary)
                        }
                    }
                }
            }
        }
    }
}

/** 底边锚定：菜单底边固定在锚点顶线上方 gap 处；内容变高只向上长。 */
class DshAnchoredPositionProvider(
    private val anchor: Rect?,
    private val gapPx: Float,
) : androidx.compose.ui.window.PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: androidx.compose.ui.unit.IntRect,
        windowSize: androidx.compose.ui.unit.IntSize,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        popupContentSize: androidx.compose.ui.unit.IntSize,
    ): androidx.compose.ui.unit.IntOffset {
        val a = anchor ?: return androidx.compose.ui.unit.IntOffset(16, 200)
        return androidx.compose.ui.unit.IntOffset(
            (a.center.x - popupContentSize.width / 2f).toInt(),
            (a.top - popupContentSize.height - gapPx).toInt(),
        )
    }
}
