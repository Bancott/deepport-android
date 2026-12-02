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
            val result = buildString {
                append("Host: ").append(host.name).append('\n')
                append("harness: ").append(host.harnessVersion).append('\n')
                append("控制通道: ").append(if (ok) "hello.ack 成功" else "失败 — " + (control.lastError ?: "超时"))
            }
            control.close()
            result
        }.getOrElse { "失败: " + (it.message ?: it.javaClass.simpleName) }
    }
}
