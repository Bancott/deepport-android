package io.github.bancott.deepport.ui.dsh

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.bancott.deepport.R
import io.github.bancott.deepport.ui.common.CircleIconButton
import io.github.bancott.deepport.ui.common.DeepSeekTopBar
import io.github.bancott.deepport.ui.common.SvgIcon
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme

/** DSH 模式占位屏：先验证入口与切换动画，随后替换为真正的侧栏 + 会话。 */
@Composable
fun DshModeOverlay(onExit: () -> Unit) {
    val colors = DsTheme.colors
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.bg),
    ) {
        androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
            DeepSeekTopBar(
                title = "DSH 远程",
                onMenuClick = onExit,
                menuDescription = "返回 DeepSeek",
            ) {
                CircleIconButton(contentDescription = "返回", onClick = onExit) {
                    SvgIcon(R.drawable.ic_chevron_left_outline_20, tint = colors.textPrimary, size = 22.dp)
                }
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "DSH 模式界面搭建中",
                    style = DsText.body.copy(fontSize = 17.sp),
                    color = colors.textSecondary,
                )
            }
        }
    }
}

