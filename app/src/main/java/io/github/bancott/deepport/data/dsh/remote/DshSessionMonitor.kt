package io.github.bancott.deepport.data.dsh.remote

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import org.json.JSONArray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 会话状态中枢：一次种子 + 事件驱动。
 * 状态优先级：审批中 > 运行中 > 失败 > 完成。
 */
object DshSessionMonitor {

    enum class Status { Running, Approval, Failed, Done }

    data class Approval(
        val rpcId: String,
        val sessionId: String,
        val approvalId: String,
        val toolName: String,
        val reason: String,
    )

    val statuses = mutableStateOf<Map<String, Status>>(emptyMap())
    val approvals = mutableStateOf<List<Approval>>(emptyList())
    val refreshTick = mutableStateOf(0)
    data class Question(val rpcId: String, val sessionId: String, val raw: JSONArray)
    val questions = mutableStateOf<List<Question>>(emptyList())

    private var started = false

    fun start(context: Context) {
        if (started) return
        started = true
        DshBridgeHost.addEventListener { json -> handle(json) }
    }

    fun seed(sessions: List<DshRepository.Session>) {
        val map = statuses.value.toMutableMap()
        sessions.forEach { session ->
            if (map[session.id] == Status.Approval) return@forEach
            map[session.id] = when {
                session.failed -> Status.Failed
                session.running -> Status.Running
                else -> Status.Done
            }
        }
        statuses.value = map
    }

    private fun handle(json: String) {
        runCatching {
            val payload = JSONObject(json).optJSONObject("data")?.optJSONObject("payload") ?: return
            val type = payload.optString("type")
            val sessionId = payload.optString("sessionId")
            when (type) {
                "session/status" -> {
                    if (sessionId.isBlank()) return
                    val map = statuses.value.toMutableMap()
                    map[sessionId] = if (payload.optBoolean("running")) Status.Running else Status.Done
                    statuses.value = map
                }
                "session/error" -> {
                    if (sessionId.isBlank()) return
                    val map = statuses.value.toMutableMap()
                    map[sessionId] = Status.Failed
                    statuses.value = map
                }
                "approval/requested" -> {
                    val approval = Approval(
                        rpcId = payload.optString("rpcId").ifBlank { payload.optString("approvalId") },
                        sessionId = sessionId,
                        approvalId = payload.optString("approvalId"),
                        toolName = payload.optString("toolName").ifBlank { "Harness 工具" },
                        reason = payload.optString("reason"),
                    )
                    approvals.value = approvals.value.filterNot { it.approvalId == approval.approvalId } + approval
                    if (sessionId.isNotBlank()) {
                        val map = statuses.value.toMutableMap()
                        map[sessionId] = Status.Approval
                        statuses.value = map
                    }
                }
                "question/requested" -> {
                    val raw = payload.optJSONArray("questions") ?: JSONArray()
                    val q = Question(payload.optString("rpcId").ifBlank { payload.optString("questionRpcId") }, sessionId, raw)
                    questions.value = questions.value.filterNot { it.rpcId == q.rpcId } + q
                }
                "question/resolved" -> {
                    val id = payload.optString("questionRpcId").ifBlank { payload.optString("rpcId") }
                    questions.value = questions.value.filterNot { it.rpcId == id }
                }
                "approval/resolved" -> {
                    val approvalId = payload.optString("approvalId")
                    approvals.value = approvals.value.filterNot { it.approvalId == approvalId }
                    if (sessionId.isNotBlank()) {
                        val map = statuses.value.toMutableMap()
                        map[sessionId] = Status.Running
                        statuses.value = map
                    }
                }
            }
        }
    }

    fun bumpRefresh() { refreshTick.value = refreshTick.value + 1 }

    fun removeQuestion(rpcId: String) {
        questions.value = questions.value.filterNot { it.rpcId == rpcId }
    }

    suspend fun respond(context: Context, approval: Approval, allow: Boolean) {
        withContext(Dispatchers.IO) {
        DshBridgeHost.call(
            "respondApproval",
            JSONArray()
                .put(approval.rpcId)
                .put(approval.sessionId)
                .put(approval.approvalId)
                .put(if (allow) "allowed-once" else "rejected"),
        )
        }
        approvals.value = approvals.value.filterNot { it.approvalId == approval.approvalId }
        val map = statuses.value.toMutableMap()
        if (approval.sessionId.isNotBlank()) map[approval.sessionId] = Status.Running
        statuses.value = map
    }
}
