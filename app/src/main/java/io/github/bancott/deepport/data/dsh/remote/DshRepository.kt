package io.github.bancott.deepport.data.dsh.remote

import android.content.Context
import kotlinx.coroutines.Dispatchers
import org.json.JSONArray
import kotlinx.coroutines.withContext

/** DSH 侧边栏数据：工作区（按 cwd 分组）与会话。 */
object DshRepository {

    data class Session(val id: String, val title: String, val cwd: String, val running: Boolean, val updatedAt: Long)
    data class Workspace(val path: String, val sessions: List<Session>)

    suspend fun load(context: Context, token: String? = null): Result<List<Workspace>> = withContext(Dispatchers.IO) {
        runCatching {
            val auth = RemoteAuth(context)
            if (!token.isNullOrBlank()) auth.accountToken = token
            require(auth.accountToken.isNotBlank()) { "未设置账号 token，请先在设置里测试连接" }
            val identity = RemoteIdentity.loadOrCreate(context)
            if (auth.refreshToken.isBlank()) {
                auth.register(identity)
            } else {
                runCatching { auth.refresh() }.onFailure { auth.register(identity) }
            }
            val hosts = auth.hosts(identity)
            require(hosts.isNotEmpty()) { "没有在线 Host" }
            val host = hosts.first()
            DshBridgeHost.init(context)
            DshBridgeHost.connect(identity, auth.accessToken, host).getOrThrow()
            val listJson = DshBridgeHost.call("sessionList").getOrThrow()
            val items = runCatching { org.json.JSONArray(listJson) }.getOrNull()
                ?: return@runCatching emptyList()
            val sessions = ArrayList<Session>()
            for (i in 0 until items.length()) {
                val o = items.optJSONObject(i) ?: continue
                val cwd = o.optString("cwd")
                val id = o.optString("sessionId")
                if (id.isBlank()) continue
                sessions += Session(
                    id = id,
                    title = o.optString("title").ifBlank { id.take(24) },
                    cwd = cwd.ifBlank { "未命名工作区" },
                    running = o.optBoolean("running"),
                    updatedAt = o.optLong("updatedAt"),
                )
            }
            sessions
                .filter { it.id.isNotBlank() }
                .groupBy { it.cwd.ifBlank { "未命名工作区" } }
                .map { (path, list) -> Workspace(path, list.sortedByDescending { it.updatedAt }) }
                .sortedByDescending { w -> w.sessions.maxOfOrNull { it.updatedAt } ?: 0L }
        }
    }
}
