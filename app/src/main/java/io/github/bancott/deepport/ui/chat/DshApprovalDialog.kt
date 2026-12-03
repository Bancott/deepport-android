package io.github.bancott.deepport.ui.chat

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
    AlertDialog(
        onDismissRequest = {},
        title = {
            androidx.compose.foundation.layout.Row(
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Text("需要授权", color = colors.textPrimary, modifier = Modifier.weight(1f))
                TextButton(onClick = onDeny) { Text("×") }
            }
        },
        text = {
            androidx.compose.foundation.layout.Column {
                Text(
                    text = approval.toolName,
                    style = DsText.body,
                    color = colors.textPrimary,
                )
                if (approval.reason.isNotBlank()) {
                    Text(
                        text = approval.reason,
                        style = DsText.caption,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onAllow) { Text("允许一次") } },
        dismissButton = { TextButton(onClick = onDeny) { Text("拒绝") } },
    )
}
