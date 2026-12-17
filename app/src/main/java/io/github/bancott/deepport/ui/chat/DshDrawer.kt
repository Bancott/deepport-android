package io.github.bancott.deepport.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.bancott.deepport.R
import io.github.bancott.deepport.data.dsh.remote.DshRepository
import io.github.bancott.deepport.data.dsh.remote.DshSessionMonitor
import io.github.bancott.deepport.ui.common.SvgIcon
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme

/** DSH 侧边栏：工作区可展开，下面挂会话；外观复用历史抽屉的容器。 */
@Composable
fun DshDrawer(
    modifier: Modifier = Modifier,
    onSessionClick: (DshRepository.Session) -> Unit = {},
    onClose: () -> Unit = {},
    userName: String = "",
    avatarUrl: String = "",
    onFooterClick: () -> Unit = {},
    onRemoteClick: () -> Unit = {},
) {
    val colors = DsTheme.colors
    val context = LocalContext.current
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var workspaces by remember { mutableStateOf<List<DshRepository.Workspace>>(emptyList()) }
    var expanded by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(io.github.bancott.deepport.data.dsh.remote.DshSessionMonitor.refreshTick.value) {
        DshRepository.invalidate()
        DshRepository.load(context)
            .onSuccess { list ->
                workspaces = list
                DshSessionMonitor.seed(list.flatMap { it.sessions })
                if (expanded.isEmpty()) list.firstOrNull()?.let { expanded = setOf(it.path) }
                error = null
            }
            .onFailure { error = it.message }
        loading = false
    }

    Surface(modifier = modifier.fillMaxHeight(), color = colors.drawerSurface) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.material3.Text(
                    text = "DSH 远程",
                    style = DsText.h1.copy(fontSize = 20.sp),
                    color = colors.textPrimary,
                )
                Spacer(Modifier.weight(1f))
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading -> Column(
                    Modifier.fillMaxWidth().padding(top = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) { CircularProgressIndicator(color = colors.primary) }

                error != null -> androidx.compose.material3.Text(
                    text = error.orEmpty(),
                    style = DsText.caption.copy(fontSize = 13.sp),
                    color = colors.textSecondary,
                    modifier = Modifier.padding(20.dp),
                )

                else -> LazyColumn(Modifier.fillMaxSize()) {
                    workspaces.forEach { workspace ->
                        val open = workspace.path in expanded
                        item(key = "w-${workspace.path}") {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        expanded = if (open) expanded - workspace.path else expanded + workspace.path
                                    }
                                    .padding(start = 20.dp, end = 28.dp, top = 14.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SvgIcon(R.drawable.ic_folder_outline_20, tint = colors.textSecondary, size = 16.dp)
                                Spacer(Modifier.width(8.dp))
                                androidx.compose.material3.Text(
                                    text = workspace.path.substringAfterLast('\\').ifBlank { workspace.path },
                                    style = DsText.body.copy(fontSize = 14.sp),
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                androidx.compose.material3.Text(
                                    text = if (open) "▾" else "▸",
                                    style = DsText.caption.copy(fontSize = 18.sp),
                                    color = colors.textTertiary,
                                )
                            }
                        }
                        if (open) {
                            items(workspace.sessions, key = { it.id }) { session ->
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { onSessionClick(session) }
                                        .padding(start = 44.dp, end = 28.dp, top = 10.dp, bottom = 10.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        androidx.compose.foundation.layout.Box(
                                            Modifier
                                                .width(7.dp)
                                                .height(7.dp)
                                                .background(
                                                    when (DshSessionMonitor.statuses.value[session.id] ?: when {
                                                        session.running -> DshSessionMonitor.Status.Running
                                                        session.failed -> DshSessionMonitor.Status.Failed
                                                        else -> DshSessionMonitor.Status.Done
                                                    }) {
                                                        DshSessionMonitor.Status.Approval -> androidx.compose.ui.graphics.Color(0xFFFFB020)
                                                        DshSessionMonitor.Status.Running -> androidx.compose.ui.graphics.Color(0xFF3B82F6)
                                                        DshSessionMonitor.Status.Failed -> androidx.compose.ui.graphics.Color(0xFFFF453A)
                                                        DshSessionMonitor.Status.Done -> androidx.compose.ui.graphics.Color(0xFF34C759)
                                                    },
                                                    androidx.compose.foundation.shape.CircleShape,
                                                ),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        androidx.compose.material3.Text(
                                            text = session.title,
                                            style = DsText.body.copy(fontSize = 15.sp),
                                            color = colors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (session.running) {
                                        androidx.compose.material3.Text(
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
            Column(Modifier.height(FooterSlotHeight)) {
                DrawerFooter(
                    name = userName,
                    avatarUrl = avatarUrl,
                    onClick = onFooterClick,
                    onRemoteClick = onRemoteClick,
                    remoteActive = true,
                )
            }
        }
    }
}
