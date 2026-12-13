package io.github.bancott.deepport.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.bancott.deepport.data.dsh.remote.DshSessionMonitor
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme

@Composable
fun DshApprovalDialog(
    approval: DshSessionMonitor.Approval,
    onAllow: () -> Unit,
    onDeny: () -> Unit,
) {
    val colors = DsTheme.colors
    // 按 approvalId 重置：连续两次审批不会继承上一次的忙碌态
    var busy by remember(approval.approvalId) { mutableStateOf(false) }

    DshDialogScaffold(
        title = "需要授权",
        onClose = { if (!busy) { busy = true; onDeny() } },
        footer = {
            DshDialogButton(text = "拒绝", enabled = !busy) {
                if (!busy) {
                    busy = true
                    onDeny()
                }
            }
            DshDialogButton(
                text = if (busy) "处理中…" else "允许一次",
                primary = true,
                enabled = !busy,
            ) {
                if (!busy) {
                    busy = true
                    onAllow()
                }
            }
        },
    ) {
        DshDialogSectionLabel("将要执行")
        Text(
            text = approval.toolName.ifBlank { "未知工具" },
            style = DsText.body.copy(
                fontSize = 14.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
            ),
            color = colors.textPrimary,
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface2, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        )
        if (approval.reason.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            DshDialogSectionLabel("原因")
            Text(
                text = approval.reason,
                style = DsText.body.copy(fontSize = 14.sp),
                color = colors.textSecondary,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "允许后该工具会立即执行；拒绝则本轮终止。",
            style = DsText.caption.copy(fontSize = 12.sp),
            color = colors.textTertiary,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}
