package io.github.bancott.deepport.data

import io.github.bancott.deepport.ui.chat.SourceItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * 官方 chat-demo 同款协议（Anthropic 兼容）：
 * - 对话：POST {origin}/anthropic/v1/messages，`thinking` 开关 + `tools[deepseek_web_search]` 联网
 * - 文件：POST {origin}/anthropic/v1/files（multipart，需 `anthropic-beta: files-api-2025-04-14`）
 * - 语音：POST {origin}/v1/tools/asr、/v1/tools/tts
 * 文档来源：github.com/deepseek-ai/chat-demo
 */
data class ApiFile(val id: String, val isImage: Boolean)

/** 一条请求消息：text 为空时只发文件块 */
data class ApiMessage(
    val role: String,
    val text: String,
    val files: List<ApiFile> = emptyList(),
)

/** 流式事件 */
sealed interface ApiEvent {
    data class Thinking(val delta: String) : ApiEvent
    data class Text(val delta: String) : ApiEvent
    /** 正文引用角标：index 是来源在本次回答 sources 列表里的 1-based 序号 */
    data class Citation(
        val index: Int,
        val url: String,
        val title: String,
    ) : ApiEvent
    data class Sources(val items: List<SourceItem>) : ApiEvent
    /**
     * 服务端工具调用开始（对齐官方 chat-demo 的 server_tool_use）：
     * action = search / open_page / find_in_page / read_link，queries 为搜索词数组。
     */
    data class ToolUse(
        val id: String,
        val kind: String,
        val queries: List<String> = emptyList(),
        val url: String = "",
        val pattern: String = "",
        val title: String = "",
    ) : ApiEvent
    /** 工具结果（按 tool_use_id 关联回对应步骤） */
    data class ToolResult(
        val id: String,
        val kind: String,
        val count: Int,
        val items: List<SourceItem> = emptyList(),
        val title: String = "",
        val url: String = "",
    ) : ApiEvent
    data class Usage(val input: Int, val output: Int, val cacheRead: Int = 0) : ApiEvent
    data class Stop(val reason: String) : ApiEvent
    /** message_delta 里下发的会话标题（只在请求带 title 时出现） */
    data class Title(val title: String) : ApiEvent
}

class DeepSeekApi {

    /* ------------------------------ 对话 ------------------------------ */

    fun streamMessage(
        origin: String,
        apiKey: String,
        model: String,
        messages: List<ApiMessage>,
        thinking: Boolean,
        search: Boolean,
        requestTitle: Boolean,
        system: String = systemPrompt(),
        /** 采样温度 0–2，来自「个性化 → 温度」 */
        temperature: Float = 1.0f,
        /** 深度思考的推理预算，来自「个性化 → 思考强度」 */
        thinkingBudget: Int? = null,
    ): Flow<ApiEvent> = flow {
        val url = trimOrigin(origin) + "/anthropic/v1/messages"
        val body = JSONObject().apply {
            put("model", model)
            put("stream", true)
            put("system", system)
            put("temperature", temperature.toDouble())
            put(
                "thinking",
                JSONObject().apply {
                    put("type", if (thinking) "enabled" else "disabled")
                    // 思考强度：只在开启思考时带预算，关闭时不传
                    if (thinking && thinkingBudget != null) put("budget_tokens", thinkingBudget)
                },
            )
            put("safety_check", JSONObject().put("level", "high"))
            // 阅读链接常开；智能搜索开关只决定是否再声明搜索工具（与官方 chat-demo 一致）
            put(
                "tools",
                JSONArray().apply {
                    put(
                        JSONObject()
                            .put("type", "deepseek_read_url")
                            .put("name", "deepseek_read_url"),
                    )
                    if (search) {
                        put(
                            JSONObject()
                                .put("type", "deepseek_web_search")
                                .put("name", "deepseek_web_search"),
                        )
                    }
                },
            )
            // 只有还没定标题的会话才让服务端补标题，避免每轮都白花一次生成
            if (requestTitle) put("title", JSONObject().put("enabled", true))
            put(
                "messages",
                JSONArray().apply {
                    messages.forEach { m -> put(toMessageJson(m)) }
                },
            )
        }.toString()

        val hasFile = messages.any { it.files.isNotEmpty() }
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 20_000
            readTimeout = 180_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "text/event-stream")
            // 兼容接口的鉴权方式（与官方 chat-demo 一致）
            setRequestProperty("x-api-key", apiKey)
            if (hasFile) setRequestProperty("anthropic-beta", FILES_BETA)
        }

        try {
            conn.outputStream.use { it.write(body.toByteArray()) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IllegalStateException(describeError(code, err))
            }
            if (!conn.contentType.orEmpty().contains("text/event-stream")) {
                // 正常请求不该走到这里；按接口文档回一段 JSON 错误时给出可读提示
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                throw IllegalStateException(describeError(code, text))
            }
            val sources = LinkedHashMap<String, SourceItem>()
            val reader = conn.inputStream.bufferedReader()
            var eventName = ""
            var data = StringBuilder()
            var stopped = false
            while (!stopped) {
                val raw = reader.readLine() ?: break
                val line = raw.trimEnd('\r')
                when {
                    line.startsWith("event:") -> eventName = line.removePrefix("event:").trim()
                    line.startsWith("data:") -> {
                        if (data.isNotEmpty()) data.append('\n')
                        data.append(line.removePrefix("data:").trim())
                    }
                    // 空行 = 一帧结束；事件名与 JSON 的 type 一致，SSE 的 event 名只用来识别错误帧
                    line.isBlank() -> {
                        if (data.isNotEmpty()) {
                            val frame = parseFrame(eventName, data.toString(), sources)
                            data = StringBuilder()
                            frame.events.forEach { emit(it) }
                            stopped = frame.stop
                        }
                        eventName = ""
                    }
                }
            }
            // 少数服务端不补最后一个空行，收尾时再解一次
            if (data.isNotEmpty()) {
                parseFrame(eventName, data.toString(), sources).events.forEach { emit(it) }
            }
            if (sources.isNotEmpty()) emit(ApiEvent.Sources(sources.values.toList()))
        } finally {
            conn.disconnect()
        }
    }.flowOn(Dispatchers.IO)

    private fun toMessageJson(m: ApiMessage): JSONObject {
        if (m.files.isEmpty()) return JSONObject().put("role", m.role).put("content", m.text)
        val blocks = JSONArray()
        m.files.forEach { f ->
            blocks.put(
                JSONObject()
                    .put("type", if (f.isImage) "image" else "document")
                    .put("source", JSONObject().put("type", "file").put("file_id", f.id)),
            )
        }
        if (m.text.isNotBlank()) blocks.put(JSONObject().put("type", "text").put("text", m.text))
        return JSONObject().put("role", m.role).put("content", blocks)
    }

    /** 一帧 SSE 的解析结果：要下发的事件 + 是否已经收到 message_stop */
    private class Frame(val events: List<ApiEvent> = emptyList(), val stop: Boolean = false)

    private fun parseFrame(
        eventName: String,
        raw: String,
        sources: MutableMap<String, SourceItem>,
    ): Frame {
        val obj = runCatching { JSONObject(raw) }.getOrNull()
            ?: return if (eventName == "error") throw IllegalStateException(raw) else Frame()
        // 流内错误：可能是 {"error":{...}} 的无名帧（无 type），也可能挂在 event: error 上
        obj.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }?.let {
            throw IllegalStateException(it)
        }
        if (eventName == "error") throw IllegalStateException(raw)
        return when (obj.optString("type")) {
            "content_block_start" -> {
                val block = obj.optJSONObject("content_block") ?: return Frame()
                // 工具开始：官方 chat-demo 的「正在搜索 / 正在浏览网页」就来自这里
                if (block.optString("type") == "server_tool_use") {
                    val id = block.optString("id")
                    val input = block.optJSONObject("input")
                    val action = input?.optString("action").orEmpty()
                    val kind = when (action) {
                        "search" -> "search"
                        "open_page" -> "open"
                        "find_in_page" -> "find"
                        "read_link" -> "read_link"
                        else -> when {
                            block.optString("name").contains("read_url") -> "read_link"
                            block.optString("name").contains("search") -> "search"
                            else -> ""
                        }
                    }
                    if (kind.isNotBlank()) {
                        val queries = mutableListOf<String>()
                        input?.optJSONArray("queries")?.let { arr ->
                            for (i in 0 until arr.length()) {
                                arr.optString(i).takeIf { it.isNotBlank() }?.let { queries += it }
                            }
                        }
                        val single = input?.optString("query").orEmpty()
                        if (queries.isEmpty() && single.isNotBlank()) queries += single
                        return Frame(
                            listOf(
                                ApiEvent.ToolUse(
                                    id = id,
                                    kind = kind,
                                    queries = queries,
                                    url = input?.optString("url").orEmpty(),
                                    pattern = input?.optString("pattern").orEmpty(),
                                ),
                            ),
                        )
                    }
                }
                if (block.optString("type") == "web_fetch_tool_result") {
                    val toolId = block.optString("tool_use_id")
                    val content = block.optJSONObject("content")
                    val url = content?.optString("url").orEmpty()
                    // 标题在 content.content.title（document 层），不在 web_fetch_result 顶层
                    val docTitle = content?.optJSONObject("content")?.optString("title").orEmpty()
                    val title = docTitle.ifBlank { content?.optString("title").orEmpty() }.ifBlank { url }
                    return Frame(
                        listOf(
                            ApiEvent.ToolResult(
                                id = toolId,
                                kind = "open",
                                count = if (url.isBlank()) 0 else 1,
                                items = if (url.isBlank()) emptyList() else listOf(
                                    SourceItem(title = title, url = url, snippet = "", siteIcon = ""),
                                ),
                                title = title,
                                url = url,
                            ),
                        ),
                    )
                }
                if (block.optString("type") == "web_search_tool_result") {
                    val arr = block.optJSONArray("content") ?: return Frame()
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        if (item.optString("type") != "web_search_result") continue
                        val url = item.optString("url")
                        if (url.isBlank()) continue
                        val title = item.optString("title").ifBlank { item.optString("site_name") }
                        sources[url] = SourceItem(
                            title = title.ifBlank { url },
                            url = url,
                            snippet = item.optString("snippet"),
                            siteIcon = item.optString("site_icon"),
                        )
                    }
                    val items = (0 until arr.length()).mapNotNull { i ->
                        val it = arr.optJSONObject(i) ?: return@mapNotNull null
                        if (it.optString("type") != "web_search_result") return@mapNotNull null
                        val u = it.optString("url")
                        if (u.isBlank()) return@mapNotNull null
                        SourceItem(
                            title = it.optString("title").ifBlank { it.optString("site_name") }.ifBlank { u },
                            url = u,
                            snippet = it.optString("snippet"),
                            siteIcon = it.optString("site_icon"),
                        )
                    }
                    return Frame(
                        listOf(
                            ApiEvent.ToolResult(
                                id = block.optString("tool_use_id"),
                                kind = "search",
                                count = items.size,
                                items = items,
                            ),
                        ),
                    )
                }
                Frame()
            }

            "content_block_delta" -> {
                val delta = obj.optJSONObject("delta") ?: return Frame()
                val event = when (delta.optString("type")) {
                    "thinking_delta" -> ApiEvent.Thinking(delta.optString("thinking"))
                    "text_delta" -> ApiEvent.Text(delta.optString("text"))
                    "citations_delta" -> {
                        val citation = delta.optJSONObject("citation")
                        val url = citation?.optString("url").orEmpty()
                        if (url.isNotBlank()) {
                            val existing = sources[url]
                            val title = citation?.optString("title").orEmpty()
                                .ifBlank { existing?.title ?: url }
                            sources[url] = SourceItem(
                                title = title,
                                url = url,
                                snippet = existing?.snippet?.takeIf { it.isNotBlank() }
                                    ?: citation?.optString("cited_text").orEmpty(),
                                siteIcon = existing?.siteIcon.orEmpty(),
                            )
                            ApiEvent.Citation(
                                index = sources.keys.indexOf(url) + 1,
                                url = url,
                                title = title,
                            )
                        } else {
                            null
                        }
                    }

                    else -> null
                }
                Frame(listOfNotNull(event))
            }

            "message_start" -> {
                val usage = obj.optJSONObject("message")?.optJSONObject("usage")
                Frame(
                    listOfNotNull(
                        usage?.let {
                            ApiEvent.Usage(
                                input = it.optInt("input_tokens"),
                                output = it.optInt("output_tokens"),
                                cacheRead = it.optInt("cache_read_input_tokens"),
                            )
                        },
                    ),
                )
            }

            // message_delta 同时带 stop_reason / title / usage，三者都要处理；
            // 之前只看 usage，导致「达到输出上限」的 stop_reason 被吞掉，截断提示永远不出现
            "message_delta" -> {
                val events = mutableListOf<ApiEvent>()
                obj.optJSONObject("usage")?.let {
                    events += ApiEvent.Usage(
                        input = it.optInt("input_tokens"),
                        output = it.optInt("output_tokens"),
                        cacheRead = it.optInt("cache_read_input_tokens"),
                    )
                }
                val delta = obj.optJSONObject("delta")
                delta?.optString("stop_reason")?.takeIf { it.isNotBlank() }?.let {
                    events += ApiEvent.Stop(it)
                }
                delta?.optString("title")?.trim()?.takeIf { it.isNotBlank() }?.let {
                    events += ApiEvent.Title(it)
                }
                Frame(events)
            }

            "message_stop" -> Frame(stop = true)
            "error" -> {
                val msg = obj.optJSONObject("error")?.optString("message").orEmpty()
                throw IllegalStateException(msg.ifBlank { "生成中断" })
            }

            else -> Frame()
        }
    }

    /* ------------------------------ 文件 ------------------------------ */

    /** 上传附件，返回 file_id；失败返回 null（发送时忽略该附件） */
    fun uploadFile(origin: String, apiKey: String, file: File, purpose: String?): String? {
        val url = trimOrigin(origin) + "/anthropic/v1/files"
        val boundary = "----DSClone" + System.currentTimeMillis()
        val fileName = file.name.ifBlank { "file" }
        val mime = guessMime(fileName)
        val head = buildString {
            if (purpose != null) {
                append("--").append(boundary).append("\r\n")
                append("Content-Disposition: form-data; name=\"purpose\"\r\n\r\n")
                append(purpose).append("\r\n")
            }
            append("--").append(boundary).append("\r\n")
            append("Content-Disposition: form-data; name=\"file\"; filename=\"")
            append(fileName).append("\"\r\n")
            append("Content-Type: ").append(mime).append("\r\n\r\n")
        }.toByteArray()
        val tail = "\r\n--$boundary--\r\n".toByteArray()

        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 20_000
            readTimeout = 120_000
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            setRequestProperty("x-api-key", apiKey)
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("anthropic-beta", FILES_BETA)
        }
        return try {
            conn.setFixedLengthStreamingMode(head.size + file.length() + tail.size)
            conn.outputStream.use { out ->
                out.write(head)
                file.inputStream().use { it.copyTo(out) }
                out.write(tail)
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                android.util.Log.w("DeepSeekApi", "upload failed $code: " + conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty())
                null
            } else {
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                android.util.Log.d("DSUpload", text)
                JSONObject(text).optString("id").takeIf { it.isNotBlank() }
            }
        } catch (e: Exception) {
            android.util.Log.w("DeepSeekApi", "upload error", e)
            null
        } finally {
            conn.disconnect()
        }
    }

    /* ------------------------------ 语音 ------------------------------ */

    /** 语音识别：WAV（单声道 16bit）或 Ogg Opus，≤120s / ≤8MiB */
    fun transcribe(origin: String, apiKey: String, wav: File): String {
        val url = trimOrigin(origin) + "/v1/tools/asr"
        val boundary = "----DSClone" + System.currentTimeMillis()
        val head = buildString {
            append("--").append(boundary).append("\r\n")
            append("Content-Disposition: form-data; name=\"file\"; filename=\"recording.wav\"\r\n")
            append("Content-Type: audio/wav\r\n\r\n")
        }.toByteArray()
        val tail = "\r\n--$boundary--\r\n".toByteArray()
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 20_000
            readTimeout = 120_000
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            setRequestProperty("Authorization", "Bearer $apiKey")
        }
        try {
            conn.setFixedLengthStreamingMode(head.size + wav.length() + tail.size)
            conn.outputStream.use { out ->
                out.write(head)
                wav.inputStream().use { it.copyTo(out) }
                out.write(tail)
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IllegalStateException(describeError(code, err))
            }
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            return runCatching { JSONObject(text).optString("text") }.getOrDefault("")
        } finally {
            conn.disconnect()
        }
    }

    /** 语音合成：返回裸 PCM（24kHz / 单声道 / 16bit 小端） */
    fun synthesize(origin: String, apiKey: String, text: String, voice: String): ByteArray {
        val url = trimOrigin(origin) + "/v1/tools/tts"
        val body = ttsBody(text, voice)
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 20_000
            readTimeout = 180_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Authorization", "Bearer $apiKey")
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray()) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IllegalStateException(describeError(code, err))
            }
            return conn.inputStream.readBytes()
        } finally {
            conn.disconnect()
        }
    }

    /**
     * 流式合成：逐块产出裸 PCM（24kHz / 单声道 / 16bit 小端），首块到达即可出声。
     * 上游在 IO 线程读 socket，下游按背压消费；取消时立刻断开连接，避免读阻塞拖住停止操作。
     */
    fun synthesizeStream(
        origin: String,
        apiKey: String,
        text: String,
        voice: String,
    ): Flow<ByteArray> = flow {
        val url = trimOrigin(origin) + "/v1/tools/tts"
        val body = ttsBody(text, voice)
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 20_000
            readTimeout = 180_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Authorization", "Bearer $apiKey")
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray()) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IllegalStateException(describeError(code, err))
            }
            currentCoroutineContext()[Job]?.invokeOnCompletion { runCatching { conn.disconnect() } }
            conn.inputStream.use { input ->
                val buffer = ByteArray(16 * 1024)
                var total = 0L
                while (currentCoroutineContext().isActive) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                    emit(buffer.copyOf(read))
                }
                android.util.Log.i("DeepSeekApi", "tts stream end: total=$total active=${currentCoroutineContext().isActive}")
            }
        } finally {
            conn.disconnect()
        }
    }.flowOn(Dispatchers.IO)

    private fun ttsBody(text: String, voice: String): String = JSONObject().apply {
        put("text", text)
        put("voice_id", voice)
        put("format", "pcm")
        // 服务端负责过滤 markdown 代码块/表格/引用，正文原样提交即可
        put("filter_markdown", true)
    }.toString()

    /* ------------------------------ 工具 ------------------------------ */

    private fun describeError(code: Int, body: String): String {
        val detail = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault("")
        val base = when (code) {
            400 -> "请求参数有误（400）"
            401 -> "API Key 无效（401），请到「设置 → 模型设置」重新填写"
            402 -> "余额不足（402）"
            403 -> "无访问权限（403）"
            404 -> "接口不存在（404），检查 Base URL"
            413 -> "文件过大（413）"
            429 -> "请求过于频繁（429），稍后再试"
            in 500..599 -> "服务端错误（$code），稍后重试"
            else -> "请求失败（HTTP $code）"
        }
        return if (detail.isBlank()) base else "$base：$detail"
    }

    private fun guessMime(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "heic" -> "image/heic"
        "pdf" -> "application/pdf"
        "doc" -> "application/msword"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "ppt" -> "application/vnd.ms-powerpoint"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "txt", "md", "csv", "json" -> "text/plain"
        else -> "application/octet-stream"
    }

    private fun trimOrigin(origin: String): String {
        var s = origin.trim().trimEnd('/')
        // 允许用户把 /anthropic/v1 也填进 Base URL
        listOf("/anthropic/v1", "/v1").forEach { suffix ->
            if (s.endsWith(suffix)) s = s.removeSuffix(suffix)
        }
        return s
    }

    companion object {
        const val FILES_BETA = "files-api-2025-04-14"
        /** 所有生成请求统一携带的助手身份说明（官方 chat-demo 同款） */
        const val SYSTEM_PROMPT = "该助手为DeepSeek，由深度求索公司创造。"

        /**
         * 官方 App / 网页端靠一条 `latest_reminder` 元信息告诉模型"今天几号"，
         * 格式：`<日期>,<星期>,<地点>,<平台>,<语言>`。
         * 公开 API（本项目的 Anthropic 兼容接口）不接受这个角色，所以等价信息放进 system 提示，
         * 每次请求实时生成，避免模型拿训练截止时间去猜日期。
         */
        fun reminderLine(): String {
            val now = java.time.ZonedDateTime.now()
            val date = now.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd"))
            val week = now.dayOfWeek.getDisplayName(
                java.time.format.TextStyle.FULL,
                java.util.Locale.CHINA,
            )
            val lang = java.util.Locale.getDefault().toLanguageTag()
            return "$date,$week,中国,Android,$lang"
        }

        /** system 提示 = 身份说明 + 时间锚点（日期/星期/地点/平台/语言） */
        /**
         * system 提示 = 身份说明 + 时间锚点 +（可选）用户在「个性化」里写的角色定义。
         * 角色定义放在最后，优先级高于前面的固定文案。
         */
        fun systemPrompt(roleDefinition: String = ""): String {
            val base = SYSTEM_PROMPT + "\n当前时间：" + reminderLine() + "。"
            val role = roleDefinition.trim()
            return if (role.isEmpty()) base else base + "\n\n" + role
        }
        /** 图片不传 purpose；PDF / Word / PPT 需要服务端做版面识别，其余按纯数据上传 */
        fun purposeFor(name: String, isImage: Boolean): String? = when {
            isImage -> null
            name.substringAfterLast('.', "").lowercase() in
                setOf("pdf", "doc", "docx", "ppt", "pptx") -> "rich_layout_recognition"
            else -> "user_data"
        }
    }
}
