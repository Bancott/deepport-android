package io.github.bancott.deepport.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.bancott.deepport.data.dsh.remote.DshRemoteProbe
import io.github.bancott.deepport.data.dsh.remote.RemoteAuth
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 临时调试入口：填账号 token，跑一次注册/拉 Host/WS hello。 */
@Composable
fun DshRemoteTestDialog(onDismiss: () -> Unit, autoStart: Boolean = false) {
    val colors = DsTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val auth = remember { RemoteAuth(context) }
    var token by remember { mutableStateOf(auth.accountToken) }
    var result by remember { mutableStateOf<String?>(null) }
    var running by remember { mutableStateOf(false) }

    fun start() {
        if (token.isBlank() || running) return
        running = true
        result = null
        scope.launch {
            val text = DshRemoteProbe.run(context, token)
            withContext(Dispatchers.Main) {
                result = text
                running = false
            }
        }
    }

    androidx.compose.runtime.LaunchedEffect(autoStart) {
        if (autoStart && token.isNotBlank()) start()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("登录 DSH 远程", color = colors.textPrimary) },
        text = {
            Column {
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it.trim() },
                    label = { Text("DSH 远程账号 token") },
                    singleLine = false,
                    maxLines = 3,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = result ?: if (running) "登录并连接中…" else "登录后即可在 DSH 模式下连接你的电脑",
                    style = DsText.caption.copy(fontSize = 13.sp),
                    color = colors.textSecondary,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = token.isNotBlank() && !running,
                onClick = { start() },
            ) { Text("登录并连接") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}
