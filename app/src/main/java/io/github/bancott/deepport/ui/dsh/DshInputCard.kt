package io.github.bancott.deepport.ui.dsh

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme

/** DSH 模式的输入卡：沿用原生输入栏的圆角卡片、胶囊按钮与圆形发送键。 */
@Composable
fun DshInputCard(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    permissionLabel: String,
    onPermissionClick: () -> Unit,
    modelLabel: String,
    onModelClick: () -> Unit,
    sending: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DsTheme.colors
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface1, shape)
            .border(1.dp, colors.outline, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Column {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = DsText.body.copy(fontSize = 17.sp, color = colors.textPrimary),
                cursorBrush = SolidColor(colors.primary),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    if (value.isEmpty()) {
                        Text(placeholder, style = DsText.body.copy(fontSize = 17.sp), color = colors.textTertiary)
                    }
                    inner()
                },
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Chip(text = permissionLabel, onClick = onPermissionClick)
                Spacer(Modifier.size(8.dp))
                Chip(text = modelLabel, onClick = onModelClick)
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .size(34.dp)
                        .background(colors.surface2, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Text("+", style = DsText.body.copy(fontSize = 20.sp), color = colors.textPrimary) }
                Spacer(Modifier.size(10.dp))
                Box(
                    Modifier
                        .size(34.dp)
                        .background(if (sending) colors.primary else if (value.isBlank()) colors.surface2 else colors.primary, CircleShape)
                        .clickable(enabled = sending || value.isNotBlank(), onClick = { if (sending) onStop() else onSend() }),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (sending) "■" else "↑",
                        style = DsText.body.copy(fontSize = if (sending) 12.sp else 18.sp),
                        color = if (value.isBlank() && !sending) colors.textSecondary else colors.onPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun Chip(text: String, onClick: () -> Unit) {
    val colors = DsTheme.colors
    Row(
        Modifier
            .background(colors.chipBg, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = DsText.caption.copy(fontSize = 13.sp), color = colors.chipContent)
    }
}
