package io.github.bancott.deepport.ui.dsh

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.bancott.deepport.R
import io.github.bancott.deepport.data.dsh.remote.DshRepository
import io.github.bancott.deepport.ui.common.CircleIconButton
import io.github.bancott.deepport.ui.common.DeepSeekTopBar
import io.github.bancott.deepport.ui.common.SvgIcon
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme

/** DSH 模式：先列出工作区与会话，随后接入对话与输入栏。 */
@Composable
fun DshModeOverlay(onExit: () -> Unit) {
    val colors = DsTheme.colors
    val context = LocalContext.current
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var workspaces by remember { mutableStateOf<List<DshRepository.Workspace>>(emptyList()) }

    LaunchedEffect(Unit) {
        val result = DshRepository.load(context)
        result.onSuccess { workspaces = it }.onFailure { error = it.message }
        loading = false
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.bg),
    ) {
        DeepSeekTopBar(
            title = "DSH 远程",
            onMenuClick = onExit,
            menuDescription = "返回 DeepSeek",
        ) {
            CircleIconButton(contentDescription = "返回", onClick = onExit) {
                SvgIcon(R.drawable.ic_chevron_left_outline_20, tint = colors.textPrimary, size = 22.dp)
            }
        }

        when {
            loading -> Column(
                Modifier
                    .fillMaxSize()
                    .padding(top = 120.dp),
                horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator(color = colors.primary)
                Spacer(Modifier.height(12.dp))
                Text("正在连接 DSH…", style = DsText.caption, color = colors.textSecondary)
            }

            error != null -> Text(
                text = error.orEmpty(),
                style = DsText.caption.copy(fontSize = 14.sp),
                color = colors.textSecondary,
                modifier = Modifier.padding(20.dp),
            )

            else -> LazyColumn(Modifier.fillMaxSize()) {
                workspaces.forEach { workspace ->
                    item(key = "w-${workspace.path}") {
                        Text(
                            text = workspace.path.substringAfterLast('\\').ifBlank { workspace.path },
                            style = DsText.caption.copy(fontSize = 13.sp),
                            color = colors.textSecondary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp),
                        )
                    }
                    items(workspace.sessions, key = { it.id }) { session ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable { /* 打开会话：下一轮接 */ }
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                        ) {
                            Text(
                                text = session.title.ifBlank { session.id.take(24) },
                                style = DsText.body.copy(fontSize = 15.sp),
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (session.running) {
                                Text(
                                    text = "运行中",
                                    style = DsText.caption.copy(fontSize = 12.sp),
                                    color = colors.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
