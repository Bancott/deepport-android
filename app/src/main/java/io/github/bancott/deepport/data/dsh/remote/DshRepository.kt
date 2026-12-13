package io.github.bancott.deepport.data.dsh.remote

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** DSH 侧边栏与对话数据。 */
object DshRepository {

    data class Session(
        val id: String,
        val title: String,
        val cwd: String,
        val running: Boolean,
        val updatedAt: Long,
        val turns: Int = 0,
        val tokens: Long = 0L,
        val contextWindow: Long = 0L,
        val model: String = "",
        val failed: Boolean = false,
    )
    data class Workspace(val path: String, val sessions: List<Session>)
    data class Message(
        val role: String,
        val text: String,
        val thinking: String,
        val time: Long = 0L,
        val usageTokens: Int = 0,
        /** 稳定去重键 `turn:step`：同一 step 的重复投递必须替换，不能追加 */
        val stepKey: String = "",
        /** 轮次键 `turn:N`：同一轮的所有 step 要合并成一条消息、一个思考栏 */
        val turnKey: String = "",
        /** 原始 usage JSON（input/output/cacheRead/cacheWrite/reasoning），点用量卡片用 */
        val usageJson: String = "",
    )

    @Volatile
    private var connected = false
    private val connectLock = Mutex()
    @Volatile
    private var cache: List<Workspace>? = null
    @Volatile
    private var cacheAt = 0L

    fun invalidate() { cache = null; cacheAt = 0L }

    /**
     * 把一轮内所有 step 的 usage 逐项相加。
     *
     * `assistant/message.data.usage` 是**该 step 单独**的消耗（不是整轮累计），
     * DSH 的「本轮用量」= 整轮求和。之前取最后一条，所以数值远小于官方。
     */
    fun sumUsage(jsons: List<String>): String {
        var input = 0
        var output = 0
        var cacheRead = 0
        var cacheWrite = 0
        for (j in jsons) {
            if (j.isBlank()) continue
            val u = runCatching { JSONObject(j) }.getOrNull() ?: continue
            input += u.optInt("inputTokens", 0)
            output += u.optInt("outputTokens", 0)
            cacheRead += u.optInt("cacheReadTokens", 0)
            cacheWrite += u.optInt("cacheWriteTokens", 0)
        }
        val total = input + output + cacheRead + cacheWrite
        if (total <= 0) return ""
        return JSONObject()
            .put("inputTokens", input)
            .put("outputTokens", output)
            .put("cacheReadTokens", cacheRead)
            .put("cacheWriteTokens", cacheWrite)
            .put("totalTokens", total)
            .toString()
    }

    /** 用量：兼容 camelCase / snake_case；totalTokens 缺失时必须把缓存读写算进去 */
    fun parseUsage(u: JSONObject?): Int {
        if (u == null) return 0
        fun pick(vararg keys: String): Int {
            for (k in keys) {
                val v = u.optInt(k, 0)
                if (v > 0) return v
            }
            return 0
        }
        val uncached = pick("inputTokens", "input_tokens", "input")
        val cacheRead = pick("cacheReadTokens", "cache_read_tokens", "cacheRead")
        val cacheWrite = pick("cacheWriteTokens", "cache_write_tokens", "cacheWrite")
        val output = pick("outputTokens", "output_tokens", "output")
        // 参考值：27,369,640 = 531,698(未缓存) + 26,773,248(缓存读) + 0(缓存写) + 64,694(输出)。
        // 只算 input + output 会漏掉整段 cacheRead，总量会小一个量级。
        return pick("totalTokens", "total_tokens", "total").takeIf { it > 0 }
            ?: (uncached + cacheRead + cacheWrite + output)
    }

    /**
     * 用量可能出现的位置（按优先级）：
     * 1. `data.usage`（AssistantMessageEvent.usage）
     * 2. `data.message.usage`
     * 3. `data.stream` 里的 `{type:'usage', usage:{...}}` 或 `{type:'chunk', chunk:{type:'usage', usage}}`
     */
    fun extractUsage(data: JSONObject?): JSONObject? {
        if (data == null) return null
        data.optJSONObject("usage")?.let { if (it.length() > 0) return it }
        data.optJSONObject("message")?.optJSONObject("usage")?.let { if (it.length() > 0) return it }
        val stream = data.optJSONArray("stream") ?: return null
        var last: JSONObject? = null
        for (i in 0 until stream.length()) {
            val rec = stream.optJSONObject(i) ?: continue
            val u = when (rec.optString("type")) {
                "chunk" -> rec.optJSONObject("chunk")?.optJSONObject("usage")
                "usage" -> rec.optJSONObject("usage")
                else -> null
            }
            if (u != null && u.length() > 0) last = u
        }
        return last
    }

    /**
     * 把 `assistant/message.data.stream` 里的压缩记录展开成 (text, thinking)。
     * 协议里没有 `assistant/chunk` 事件，流式内容全在这个数组里：
     * - `{type:'chunk', chunk:{type:'text-delta'|'reasoning-delta', text}}`
     * - `{type:'text-chunks'|'reasoning-chunks', texts:[...]}`
     */
    fun expandStream(stream: JSONArray?): Pair<String, String> {
        if (stream == null) return "" to ""
        val text = StringBuilder()
        val thinking = StringBuilder()
        for (i in 0 until stream.length()) {
            val rec = stream.optJSONObject(i) ?: continue
            when (rec.optString("type")) {
                "chunk" -> {
                    val c = rec.optJSONObject("chunk") ?: continue
                    when (c.optString("type")) {
                        "text-delta" -> text.append(c.optString("text"))
                        "reasoning-delta" -> thinking.append(c.optString("text"))
                    }
                }
                "text-chunks" -> {
                    val arr = rec.optJSONArray("texts") ?: continue
                    for (j in 0 until arr.length()) text.append(arr.optString(j))
                }
                "reasoning-chunks" -> {
                    val arr = rec.optJSONArray("texts") ?: continue
                    for (j in 0 until arr.length()) thinking.append(arr.optString(j))
                }
            }
        }
        return text.toString() to thinking.toString()
    }

    private suspend fun ensureConnected(context: Context) {
        connectLock.withLock {
        if (connected) return
        val auth = RemoteAuth(context)
        require(auth.accountToken.isNotBlank()) { "未设置账号 token，请先在设置里测试连接" }
        val identity = RemoteIdentity.loadOrCreate(context)
        if (auth.refreshToken.isBlank()) {
            auth.register(identity)
        } else {
            runCatching { auth.refresh() }.onFailure { auth.register(identity) }
        }
        val hosts = auth.hosts(identity)
        require(hosts.isNotEmpty()) { "没有在线 Host" }
        DshBridgeHost.init(context)
        DshBridgeHost.connect(identity, auth.accessToken, hosts.first()).getOrThrow()
        connected = true
        }
    }


    /** bridge 调用包装：遇到「连接已关闭」时重建连接并重试一次。 */
    private suspend fun bridgeCall(
        context: Context,
        name: String,
        args: JSONArray = JSONArray(),
    ): Result<String> {
        ensureConnected(context)
        val first = DshBridgeHost.call(name, args)
        val message = first.exceptionOrNull()?.message.orEmpty()
        if (first.isFailure && (message.contains("closed") || message.contains("not connected"))) {
            connected = false
            ensureConnected(context)
            return DshBridgeHost.call(name, args)
        }
        return first
    }

    suspend fun load(context: Context): Result<List<Workspace>> = withContext(Dispatchers.IO) {
        runCatching {
            cache?.let { if (System.currentTimeMillis() - cacheAt < 60_000) return@runCatching it }
            ensureConnected(context)
            val listJson = bridgeCall(context, "sessionList").getOrThrow()
            val items = runCatching { JSONArray(listJson) }.getOrNull() ?: return@runCatching emptyList()
            val sessions = ArrayList<Session>()
            for (i in 0 until items.length()) {
                val o = items.optJSONObject(i) ?: continue
                val id = o.optString("sessionId")
                if (id.isBlank()) continue
                val timeline = o.optJSONObject("projections")
                    ?.optJSONObject("values")
                    ?.optJSONObject("contextTimeline")
                val counts = timeline?.optJSONObject("counts")
                val total = timeline?.optJSONObject("current")?.optLong("total") ?: 0L
                val window = timeline?.optLong("contextWindow") ?: 0L
                val turns = counts?.optInt("turns") ?: 0
                val model = timeline?.optString("model").orEmpty()
                val failed = o.optBoolean("failed") ||
                    o.optString("status").equals("failed", ignoreCase = true) ||
                    o.optString("lastError").isNotBlank()
                sessions += Session(
                    id = id,
                    title = o.optString("title").ifBlank { id.take(24) },
                    cwd = o.optString("cwd").ifBlank { "未命名工作区" },
                    running = o.optBoolean("running"),
                    updatedAt = o.optLong("updatedAt"),
                    failed = failed,
                    turns = turns,
                    tokens = total,
                    contextWindow = window,
                    model = model,
                )
            }
            sessions
                .groupBy { it.cwd }
                .map { (path, list) -> Workspace(path, list.sortedByDescending { it.updatedAt }) }
                .sortedByDescending { w -> w.sessions.maxOfOrNull { it.updatedAt } ?: 0L }
                .also { cache = it; cacheAt = System.currentTimeMillis() }
        }
    }

    suspend fun messages(context: Context, sessionId: String): Result<List<Message>> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            val args = JSONArray().put(sessionId).put(80)
            val json = bridgeCall(context, "sessionMessages", args).getOrThrow()
            val arr = JSONArray(json)
            val out = ArrayList<Message>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                // 上下文注入 / 系统提示不是"人说的话"，不能进对话流，否则会被当成用户消息显示
                val source = o.optJSONObject("source")
                if (o.optString("role") == "user" && source != null) {
                    val kind = source.optString("kind")
                    if ((kind.isNotBlank() && kind != "human") || !source.optBoolean("human", true)) continue
                }
                // usage 原文要一并带回：用量卡片靠它展示分项，只留总数会导致卡片全 0
                val usageObj = o.optJSONObject("usage")
                out += Message(
                    role = o.optString("role"),
                    text = o.optString("text").ifBlank { o.optString("content") },
                    thinking = o.optString("thinking").ifBlank { o.optString("reasoning") },
                    time = o.optLong("time"),
                    usageTokens = o.optInt("usageTokens", 0).takeIf { it > 0 }
                        ?: parseUsage(usageObj),
                    usageJson = usageObj?.toString().orEmpty(),
                )
            }
            out
        }
    }

    suspend fun send(context: Context, sessionId: String, text: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            val args = JSONArray().put(sessionId).put(text)
            bridgeCall(context, "sessionPromptText", args).getOrThrow()
            Unit
        }
    }

    suspend fun createSession(context: Context, cwd: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            val json = bridgeCall(context, "sessionCreate", JSONArray().put(cwd)).getOrThrow()
            JSONObject(json).optString("sessionId")
        }
    }

    suspend fun selectPermission(context: Context, sessionId: String, preset: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            bridgeCall(context, "selectPermission", JSONArray().put(sessionId).put(preset)).getOrThrow()
            Unit
        }
    }

    suspend fun models(context: Context, sessionId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            bridgeCall(context, "sessionModels", JSONArray().put(sessionId)).getOrThrow()
        }
    }

    suspend fun selectModel(context: Context, sessionId: String, provider: String, model: String, effort: String?): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            val args = JSONArray().put(sessionId).put(provider).put(model)
            if (effort != null) args.put(effort)
            bridgeCall(context, "selectModel", args).getOrThrow()
            Unit
        }
    }

    suspend fun presets(context: Context): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            bridgeCall(context, "agentPresets").getOrThrow()
        }
    }

    suspend fun selectPreset(context: Context, sessionId: String, preset: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            bridgeCall(context, "selectPreset", JSONArray().put(sessionId).put(preset)).getOrThrow()
            Unit
        }
    }

    suspend fun follow(context: Context, sessionId: String): Result<List<Message>> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            val json = bridgeCall(context, "sessionFollow", JSONArray().put(sessionId).put(80)).getOrThrow()
            val arr = JSONArray(json)
            val out = ArrayList<Message>()
            // 一次性排查：看 follow 返回的扁平消息里 usage 到底在不在、什么形状
            runCatching {
                val a = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                    .firstOrNull { it.optString("role") == "assistant" }
                android.util.Log.d(
                    "DSHDBG",
                    "follow keys=" + (a?.keys()?.asSequence()?.joinToString(",") ?: "none") +
                        " usage=" + (a?.opt("usage")?.toString() ?: "null") +
                        " raw=" + (a?.toString()?.take(500) ?: ""),
                )
            }
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                // 上下文注入 / 系统提示不是"人说的话"，不能进对话流，否则会被当成用户消息显示
                val source = o.optJSONObject("source")
                if (o.optString("role") == "user" && source != null) {
                    val kind = source.optString("kind")
                    if ((kind.isNotBlank() && kind != "human") || !source.optBoolean("human", true)) continue
                }
                // usage 原文要一并带回：用量卡片靠它展示分项，只留总数会导致卡片全 0
                val usageObj = o.optJSONObject("usage")
                out += Message(
                    role = o.optString("role"),
                    text = o.optString("text").ifBlank { o.optString("content") },
                    thinking = o.optString("thinking").ifBlank { o.optString("reasoning") },
                    time = o.optLong("time"),
                    usageTokens = o.optInt("usageTokens", 0).takeIf { it > 0 }
                        ?: parseUsage(usageObj),
                    usageJson = usageObj?.toString().orEmpty(),
                )
            }
            out
        }
    }

    suspend fun cancel(context: Context, sessionId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            bridgeCall(context, "cancel", JSONArray().put(sessionId)).getOrThrow()
            Unit
        }
    }

    suspend fun setAgentTeam(context: Context, sessionId: String, enabled: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            DshBridgeHost.call("setAgentTeam", JSONArray().put(sessionId).put(enabled)).getOrThrow()
            Unit
        }
    }

    suspend fun detail(context: Context, sessionId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            DshBridgeHost.call("sessionDetail", JSONArray().put(sessionId)).getOrThrow()
        }
    }

    suspend fun runCommand(context: Context, sessionId: String, line: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            DshBridgeHost.call("runCommand", JSONArray().put(sessionId).put(line)).getOrThrow()
        }
    }

    data class WorkspaceRef(val id: String, val path: String, val title: String)

    suspend fun createSessionIn(context: Context, workspaceId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            val json = bridgeCall(context, "createSessionIn", JSONArray().put(workspaceId)).getOrThrow()
            JSONObject(json).optString("sessionId")
        }
    }

    suspend fun ensureWorkspace(context: Context, path: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            val json = bridgeCall(context, "workspaceEnsure", JSONArray().put(path)).getOrThrow()
            val root = JSONObject(json)
            val value = root.optJSONObject("value") ?: root
            val workspace = value.optJSONObject("workspace") ?: value
            workspace.optString("workspaceId").ifBlank { workspace.optString("id") }
        }
    }

    suspend fun respondQuestion(context: Context, rpcId: String, sessionId: String, answerJson: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            ensureConnected(context)
            bridgeCall(context, "respondQuestion", JSONArray().put(rpcId).put(sessionId).put(answerJson)).getOrThrow()
            Unit
        }
    }
}
