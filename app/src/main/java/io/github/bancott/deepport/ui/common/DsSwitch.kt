package io.github.bancott.deepport.ui.common

import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.bancott.deepport.ui.theme.DsTheme

/**
 * 全局统一的开关（对齐 DeepSeek 官方样式，设置页 / 个性化 / 字体页都用这一个）。
 *
 * - 开：轨道主题绿，圆点纯白；
 * - 关：浅色下轨道 #E9E9EB（浅灰卡片上能看出轮廓），深色下 #3A3A3C；
 *   圆点始终纯白、无描边。
 *
 * 之前各页各写一套 `SwitchDefaults.colors`，浅色下 `surface3` 是白色，
 * 关闭状态在白色卡片上直接隐形，所以集中到这里按主题取色。
 */
@Composable
fun DsSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = DsTheme.colors
    val dark = colors.bg.luminance() < 0.5f
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = colors.switchOn,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = Color.White,
            uncheckedTrackColor = if (dark) Color(0xFF3A3A3C) else Color(0xFFE9E9EB),
            uncheckedBorderColor = Color.Transparent,
        ),
    )
}
