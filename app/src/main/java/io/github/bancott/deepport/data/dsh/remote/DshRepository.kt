package io.github.bancott.deepport.data.dsh.remote

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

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
            val params = JSONObject()
                .put("endpoint", "session/list")
                .put("payload", JSONObject().put("args", JSONObject().put("_request", JSONObject())))
            val result = DshBridgeHost.rpc("harness.remote.call", params).getOrThrow()
            val items = result.optJSONObject("value")?.optJSONArray("items")
                ?: result.optJSONArray("items")
                ?: return@runCatching emptyList()
            val sessions = ArrayList<Session>()
            for (i in 0 until items.length()) {
                val o = items.optJSONObject(i) ?: continue
                val lastUser = o.optJSONObject("projections")
                    ?.optJSONObject("values")
                    ?.optJSONObject("contextTimeline")
                    ?.optString("lastUser")
                    .orEmpty()
                sessions += Session(
                    id = o.optString("sessionId"),
                    title = o.optString("title").ifBlank { lastUser.take(24) },
                    cwd = o.optString("cwd"),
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
