package io.github.bancott.deepport.ui.dsh

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme

/** DSH 顶栏：标题超长时横向滚动。 */
@Composable
fun DshTopBar(
    title: String,
    onMenuClick: () -> Unit,
    menuDescription: String,
    menuIcon: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = DsTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        io.github.bancott.deepport.ui.common.CircleIconButton(
            contentDescription = menuDescription,
            onClick = onMenuClick,
        ) { menuIcon() }
        Box(
            Modifier
                .weight(1f)
                .padding(start = 4.dp),
        ) {
            MarqueeText(text = title, style = DsText.h1.copy(fontSize = 18.sp), color = colors.textPrimary)
        }
        actions()
    }
}

@Composable
private fun MarqueeText(text: String, style: TextStyle, color: androidx.compose.ui.graphics.Color) {
    var boxWidth by remember { mutableIntStateOf(0) }
    var textWidth by remember { mutableIntStateOf(0) }
    val overflow = textWidth > boxWidth && boxWidth > 0
    val transition = rememberInfiniteTransition(label = "dshTitle")
    val shift by transition.animateFloat(
        initialValue = 0f,
        targetValue = if (overflow) (textWidth - boxWidth).toFloat() else 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "dshTitleShift",
    )
    Box(Modifier.onSizeChanged { boxWidth = it.width }) {
        Text(
            text = text,
            style = style,
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
            onTextLayout = { textWidth = it.size.width },
            modifier = if (overflow) {
                Modifier.offset { IntOffset(-shift.toInt(), 0) }
            } else {
                Modifier
            },
        )
    }
}
