package io.github.bancott.deepport.ui.dsh

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.bancott.deepport.data.dsh.remote.DshRepository
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme

/** DSH 侧边栏：工作区可展开，下面是会话列表。 */
@Composable
fun DshSidebarDialog(
    workspaces: List<DshRepository.Workspace>,
    loading: Boolean,
    error: String?,
    expanded: Set<String>,
    onToggleWorkspace: (String) -> Unit,
    onOpenSession: (DshRepository.Session) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = DsTheme.colors
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Row(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .width(300.dp)
                    .fillMaxHeight()
                    .background(colors.bgGrouped),
            ) {
                Text(
                    text = "DSH 远程",
                    style = DsText.h2.copy(fontSize = 18.sp),
                    color = colors.textPrimary,
                    modifier = Modifier.padding(start = 20.dp, top = 56.dp, bottom = 12.dp),
                )
                when {
                    loading -> Column(
                        Modifier.fillMaxWidth().padding(top = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator(color = colors.primary)
                    }
                    error != null -> Text(
                        text = error,
                        style = DsText.caption.copy(fontSize = 13.sp),
                        color = colors.textSecondary,
                        modifier = Modifier.padding(20.dp),
                    )
                    else -> LazyColumn(Modifier.fillMaxSize()) {
                        workspaces.forEach { workspace ->
                            val open = workspace.path in expanded
                            item(key = "w-${workspace.path}") {
                                Text(
                                    text = (if (open) "▾ " else "▸ ") +
                                        workspace.path.substringAfterLast('\\').ifBlank { workspace.path },
                                    style = DsText.caption.copy(fontSize = 13.sp),
                                    color = colors.textSecondary,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onToggleWorkspace(workspace.path) }
                                        .padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
                                )
                            }
                            if (open) {
                                items(workspace.sessions, key = { it.id }) { session ->
                                    Column(
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable { onOpenSession(session) }
                                            .padding(start = 28.dp, end = 16.dp, top = 9.dp, bottom = 9.dp),
                                    ) {
                                        Text(
                                            text = session.title,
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
            Spacer(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(colors.bg.copy(alpha = 0.45f))
                    .clickable { onDismiss() },
            )
        }
    }
}
