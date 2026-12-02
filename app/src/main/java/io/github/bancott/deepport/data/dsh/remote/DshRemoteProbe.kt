package io.github.bancott.deepport.data.dsh.remote

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 一次性连通性探测：注册设备 → 拉 Host → 连控制通道，返回可读结果。 */
object DshRemoteProbe {

    suspend fun run(context: Context, accountToken: String): String = withContext(Dispatchers.IO) {
        runCatching {
            val identity = RemoteIdentity.loadOrCreate(context)
            val auth = RemoteAuth(context)
            auth.accountToken = accountToken
            if (auth.refreshToken.isBlank()) {
                auth.register(identity)
            } else {
                runCatching { auth.refresh() }.onFailure { auth.register(identity) }
            }
            val hosts = auth.hosts(identity)
            if (hosts.isEmpty()) return@runCatching "已连上服务，但没有在线 Host"
            val host = hosts.first()
            val control = RemoteControl(auth, identity)
            val ok = control.connect(host)
            control.close()
            val bridge = DshBridgeHost
            bridge.init(context)
            val connected = bridge.connect(identity, auth.accessToken, host)
            val sessions = if (connected.isSuccess) {
                val params = org.json.JSONObject()
                    .put("endpoint", "session/list")
                    .put("payload", org.json.JSONObject().put("args", org.json.JSONObject().put("_request", org.json.JSONObject())))
                bridge.rpc("harness.remote.call", params)
            } else Result.failure(connected.exceptionOrNull() ?: IllegalStateException("connect failed"))
            buildString {
                append("Host: ").append(host.name).append('\n')
                append("harness: ").append(host.harnessVersion).append('\n')
                append("控制通道: ").append(if (ok) "hello.ack 成功" else "失败 — " + (control.lastError ?: "超时")).append('\n')
                append("加密通道: ").append(if (connected.isSuccess) "Noise 握手成功" else "失败 — " + connected.exceptionOrNull()?.message).append('\n')
                if (sessions.isSuccess) {
                    val items = sessions.getOrNull()?.optJSONObject("value")?.optJSONArray("items")
                    append("会话数: ").append(items?.length() ?: 0)
                } else {
                    append("session/list 失败: ").append(sessions.exceptionOrNull()?.message)
                }
            }
        }.getOrElse { "失败: " + (it.message ?: it.javaClass.simpleName) }
    }
}
