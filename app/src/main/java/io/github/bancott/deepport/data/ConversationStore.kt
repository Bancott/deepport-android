package io.github.bancott.deepport.data

import android.content.Context
import io.github.bancott.deepport.ui.chat.AttachmentUi
import io.github.bancott.deepport.ui.chat.ChatRole
import io.github.bancott.deepport.ui.chat.InlineCitation
import io.github.bancott.deepport.ui.chat.MessageStatus
import io.github.bancott.deepport.ui.chat.MessageUi
import io.github.bancott.deepport.ui.chat.SourceItem
import io.github.bancott.deepport.ui.chat.TokenUsage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * 一条会话。
 *
 * `messages` 是**整棵消息树**的扁平化列表（每个节点带 parentId），
 * `activeChild` 记录"每个父节点当前选中哪个子节点"，两者一起才能还原分支。
 * key 用空串表示根（第一条消息）。
 */
data class StoredConversation(
    val id: String,
    val title: String,
    val updatedAt: Long,
    val messages: List<MessageUi> = emptyList(),
    val activeChild: Map<String, String> = emptyMap(),
    val pinned: Boolean = false,
    val pinnedAt: Long = 0L,
    /** 用户手动重命名过，之后不再用首条问题覆盖标题 */
    val titleEdited: Boolean = false,
) {
    /** 抽屉里的分组：今天 / 昨天 / 更早（具体日期） */
    val groupLabel: String
        get() {
            val now = System.currentTimeMillis()
            val day = 24 * 60 * 60 * 1000L
            return when {
                now - updatedAt < day -> "今天"
                now - updatedAt < 2 * day -> "昨天"
                else -> SimpleDateFormat("M月d日", Locale.CHINA).format(Date(updatedAt))
            }
        }

    /** 当前分支上的消息（供搜索 / 预览用） */
    fun activeMessages(): List<MessageUi> {
        if (messages.isEmpty()) return emptyList()
        if (activeChild.isEmpty()) return messages
        val byId = messages.associateBy { it.id }
        val path = mutableListOf<MessageUi>()
        val seen = HashSet<String>()
        var key = ""
        while (true) {
            val childId = activeChild[key] ?: break
            val node = byId[childId] ?: break
            if (!seen.add(childId)) break
            path += node
            key = node.id
        }
        return path.ifEmpty { messages }
    }
}

/**
 * 会话存储（Room 版）：`conversations` 存元数据与分支选中关系，`messages` 存消息节点，
 * 复杂字段（附件 / 来源）以 JSON 列保存；每次 upsert 只替换这一条会话的消息。
 * 旧版 SharedPreferences 的 JSON 会在首次启动时一次性迁进 Room。
 */
class ConversationStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext
        .getSharedPreferences("ds_conversations", Context.MODE_PRIVATE)
    private val dao = ChatDatabase.get(appContext).chatDao()

    init {
        migrateLegacyIfNeeded()
    }

    /**
     * 启动时的存储维护（IO 线程调用）：
     * 1. 存量 jpg 图片原地压缩到长边 2048/85；
     * 2. 删除无引用附件与临时文件；
     * 3. app_webview 超过 40MB 时清缓存子目录。
     */
    fun maintainStorage(keep: Set<String> = emptySet()) {
        runCatching {
            val messages = dao.loadMessages()
            val referenced = messages
                .flatMap { entity ->
                    val arr = entity.attachmentsJson?.let { runCatching { JSONArray(it) }.getOrNull() }
                    parseAttachments(arr).mapNotNull { it.path }
                }
                .toMutableSet()
            referenced += keep

            val dirs = listOf(
                File(appContext.filesDir, "attachments"),
                File(appContext.cacheDir, "attachments"),
            )
            dirs.forEach { dir ->
                dir.listFiles()?.forEach { file ->
                    when {
                        file.name.startsWith("tmp-") -> file.delete()
                        file.absolutePath !in referenced -> file.delete()
                        file.extension.lowercase() in setOf("jpg", "jpeg") && file.length() > 300_000 ->
                            compressLegacyImage(file)
                    }
                }
            }

            // 录音 / 拍照 / 分享卡片的临时文件一直没人清，只在系统空间告急时才被回收。
            // 只删 1 天前的，避免误删正在转写的那份。
            val expire = System.currentTimeMillis() - 24L * 60 * 60 * 1000
            appContext.cacheDir.listFiles()?.forEach { f ->
                val temp = f.name.startsWith("voice_") || f.name.startsWith("camera_") || f.name == "share"
                if (temp && f.lastModified() < expire) f.deleteRecursively()
            }

            val webViewDir = File(appContext.dataDir, "app_webview")
            if (dirSize(webViewDir) > 40L * 1024 * 1024) {
                listOf("Cache", "Code Cache", "GPUCache", "Service Worker").forEach {
                    File(webViewDir, it).deleteRecursively()
                }
            }
        }
    }

    private fun compressLegacyImage(file: File) {
        val temp = File(file.parentFile, "tmp-" + file.name)
        runCatching {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 2048) sample *= 2
            val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
            val bitmap = android.graphics.BitmapFactory.decodeFile(file.absolutePath, options) ?: return
            temp.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
            bitmap.recycle()
            if (temp.length() in 1 until file.length()) {
                file.delete()
                temp.renameTo(file)
            } else {
                temp.delete()
            }
        }.onFailure { temp.delete() }
    }

    private fun dirSize(dir: File): Long = runCatching {
        dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }.getOrDefault(0L)

    /** 删除没有被任何消息引用的附件文件（keep 为当前待发送、尚未入库的路径） */
    fun pruneOrphanAttachments(keep: Set<String> = emptySet()) {
        runCatching {
            val referenced = dao.loadMessages()
                .flatMap { entity ->
                    val arr = entity.attachmentsJson?.let { runCatching { JSONArray(it) }.getOrNull() }
                    parseAttachments(arr).mapNotNull { it.path }
                }
                .toMutableSet()
            referenced += keep
            val dirs = listOf(
                File(appContext.filesDir, "attachments"),
                File(appContext.cacheDir, "attachments"),
            )
            dirs.forEach { dir ->
                dir.listFiles()?.forEach { file ->
                    if (file.absolutePath !in referenced) file.delete()
                }
            }
        }
    }

    /** 全部会话：置顶优先（按置顶时间倒序），其余按更新时间倒序 */
    fun loadAll(): List<StoredConversation> = runBlocking(Dispatchers.IO) {
        val conversations = dao.loadConversations()
        if (conversations.isEmpty()) return@runBlocking emptyList()
        val messages = dao.loadMessages().groupBy { it.conversationId }
        conversations.mapNotNull { conversation ->
            conversation.toStored(messages[conversation.id].orEmpty())
        }
    }

    /** 新建或更新一条会话（只重写这一条会话的消息） */
    fun upsert(conversation: StoredConversation) {
        runBlocking(Dispatchers.IO) {
            dao.replaceConversation(
                conversation.toEntity(),
                conversation.messages.mapIndexed { index, message ->
                    message.toEntity(conversation.id, index)
                },
            )
        }
    }

    /**
     * 导入历史对话（官方 App 导出的 JSON 为主，兼容常见字段名）：
     * - 顶层可以是数组，或 { "conversations": [...] } / { "data": [...] }
     * - 每条会话：title + messages[]，消息取 role/sender 与 content/text
     * 导入时全部重新分配 id、按顺序串成单链，避免与现有数据冲突。
     */
    fun importJson(text: String): Int {
        val root = runCatching { JSONTokener(text).nextValue() }.getOrNull() ?: return 0
        val list: JSONArray = when (root) {
            is JSONArray -> root
            is JSONObject -> root.optJSONArray("conversations")
                ?: root.optJSONArray("data")
                ?: JSONArray().put(root)
            else -> return 0
        }
        var imported = 0
        for (i in 0 until list.length()) {
            val obj = list.optJSONObject(i) ?: continue
            val messages = obj.optJSONArray("messages") ?: continue
            val title = obj.optString("title").ifBlank { "导入的对话" }.take(30)
            val out = mutableListOf<MessageUi>()
            val active = mutableMapOf<String, String>()
            var parentKey = ""
            var parentId: String? = null
            for (j in 0 until messages.length()) {
                val m = messages.optJSONObject(j) ?: continue
                val roleRaw = m.optString("role").ifBlank { m.optString("sender") }
                val content = m.optString("content").ifBlank { m.optString("text") }
                if (content.isBlank()) continue
                val role = if (
                    roleRaw.contains("user", true) || roleRaw.contains("human", true)
                ) ChatRole.User else ChatRole.Assistant
                val id = (if (role == ChatRole.User) "u-" else "a-") + newId()
                out += MessageUi(
                    id = id,
                    role = role,
                    text = content,
                    status = MessageStatus.Completed,
                    parentId = parentId,
                )
                active[parentKey] = id
                parentKey = id
                parentId = id
            }
            if (out.isEmpty()) continue
            upsert(
                StoredConversation(
                    id = newId(),
                    title = title,
                    updatedAt = System.currentTimeMillis(),
                    messages = out,
                    activeChild = active,
                ),
            )
            imported++
        }
        return imported
    }

    fun delete(id: String) {
        runBlocking(Dispatchers.IO) {
            dao.deleteMessages(id)
            dao.deleteConversation(id)
        }
    }

    fun newId(): String = "c-" + UUID.randomUUID().toString().take(8)

    /* ------------------------------ Entity 映射 ------------------------------ */

    private fun StoredConversation.toEntity(): ConversationEntity = ConversationEntity(
        id = id,
        title = title,
        updatedAt = updatedAt,
        pinned = pinned,
        pinnedAt = pinnedAt,
        titleEdited = titleEdited,
        activeChildJson = JSONObject().apply { activeChild.forEach { (k, v) -> put(k, v) } }.toString(),
    )

    private fun ConversationEntity.toStored(messages: List<MessageEntity>): StoredConversation {
        val childMap = mutableMapOf<String, String>()
        runCatching {
            val json = JSONObject(activeChildJson)
            json.keys().forEach { key -> childMap[key] = json.optString(key) }
        }
        return StoredConversation(
            id = id,
            title = title,
            updatedAt = updatedAt,
            messages = messages.sortedBy { it.orderIndex }.map { it.toUi() },
            activeChild = childMap,
            pinned = pinned,
            pinnedAt = pinnedAt,
            titleEdited = titleEdited,
        )
    }

    private fun MessageUi.toEntity(conversationId: String, index: Int): MessageEntity = MessageEntity(
        id = id,
        conversationId = conversationId,
        orderIndex = index,
        parentId = parentId,
        role = if (role == ChatRole.User) "user" else "assistant",
        text = text,
        reasoning = reasoning,
        status = status.name,
        finishReason = finishReason,
        reasoningSeconds = reasoningSeconds,
        reasoningExpanded = reasoningExpanded,
        usagePrompt = usage?.prompt,
        usageCacheHit = usage?.cacheHit,
        usageCompletion = usage?.completion,
        usageReasoning = usage?.reasoning,
        attachmentsJson = if (attachments.isEmpty()) null else attachmentsToJson(attachments).toString(),
        sourcesJson = if (sources.isEmpty()) null else sourcesToJson(sources).toString(),
        citationsJson = if (citations.isEmpty()) null else citationsToJson(citations).toString(),
        errorHint = errorHint,
        stepsJson = if (steps.isEmpty()) null else stepsToJson(steps).toString(),
        usageOcrPages = usage?.ocrPages,
    )

    private fun MessageEntity.toUi(): MessageUi {
        val sources = parseSources(sourcesJson?.let { runCatching { JSONArray(it) }.getOrNull() })
        val attachments = parseAttachments(
            attachmentsJson?.let { runCatching { JSONArray(it) }.getOrNull() },
        )
        return MessageUi(
            id = id,
            role = if (role == "user") ChatRole.User else ChatRole.Assistant,
            text = text,
            reasoning = reasoning,
            status = runCatching { MessageStatus.valueOf(status) }
                .getOrDefault(MessageStatus.Completed),
            usage = usagePrompt?.let {
                TokenUsage(
                    prompt = it,
                    cacheHit = usageCacheHit ?: 0,
                    completion = usageCompletion ?: 0,
                    reasoning = usageReasoning ?: 0,
                    ocrPages = usageOcrPages ?: 0,
                )
            },
            reasoningSeconds = reasoningSeconds,
            reasoningExpanded = reasoningExpanded,
            sourcesCount = sources.size,
            sources = sources,
            citations = parseCitations(
                citationsJson?.let { runCatching { JSONArray(it) }.getOrNull() },
            ),
            errorHint = errorHint,
            finishReason = finishReason,
            parentId = parentId,
            attachments = attachments,
            steps = parseSteps(stepsJson?.let { runCatching { JSONArray(it) }.getOrNull() }),
        )
    }

    /* ------------------------------ 旧数据迁移 ------------------------------ */

    private fun migrateLegacyIfNeeded() {
        if (prefs.getBoolean(KEY_ROOM_MIGRATED, false)) return
        val raw = prefs.getString(KEY_LIST, null)
        if (raw.isNullOrBlank()) {
            prefs.edit().putBoolean(KEY_ROOM_MIGRATED, true).apply()
            return
        }
        val imported = runCatching {
            val arr = JSONArray(raw)
            val list = (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { parseLegacy(it) }
            }
            runBlocking(Dispatchers.IO) {
                list.forEach { conversation ->
                    dao.replaceConversation(
                        conversation.toEntity(),
                        conversation.messages.mapIndexed { index, message ->
                            message.toEntity(conversation.id, index)
                        },
                    )
                }
            }
            true
        }.getOrDefault(false)
        if (imported) prefs.edit().putBoolean(KEY_ROOM_MIGRATED, true).apply()
    }

    private fun parseLegacy(o: JSONObject): StoredConversation? {
        val id = o.optString("id")
        if (id.isBlank()) return null
        val rawMessages = parseLegacyMessages(o.optJSONArray("messages"))
        // 老格式没有 parentId：把线性列表串成链，保证树结构自洽
        val messages = if (rawMessages.any { it.parentId != null }) {
            rawMessages
        } else {
            rawMessages.mapIndexed { index, m ->
                m.copy(parentId = rawMessages.getOrNull(index - 1)?.id)
            }
        }
        val activeChild = mutableMapOf<String, String>()
        o.optJSONObject("activeChild")?.let { obj ->
            obj.keys().forEach { k -> activeChild[k] = obj.optString(k) }
        }
        if (activeChild.isEmpty()) {
            messages.forEach { m -> activeChild[m.parentId ?: ""] = m.id }
        }
        return StoredConversation(
            id = id,
            title = o.optString("title"),
            updatedAt = o.optLong("updatedAt"),
            messages = messages,
            activeChild = activeChild,
            pinned = o.optBoolean("pinned"),
            pinnedAt = o.optLong("pinnedAt"),
            titleEdited = o.optBoolean("titleEdited"),
        )
    }

    private fun parseLegacyMessages(arr: JSONArray?): List<MessageUi> {
        if (arr == null) return emptyList()
        val list = mutableListOf<MessageUi>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val usage = o.optJSONObject("usage")?.let {
                TokenUsage(
                    prompt = it.optInt("prompt"),
                    completion = it.optInt("completion"),
                    reasoning = it.optInt("reasoning"),
                )
            }
            val sources = parseSources(o.optJSONArray("sources"))
            list += MessageUi(
                id = o.optString("id", "m-$i"),
                role = if (o.optString("role") == "user") ChatRole.User else ChatRole.Assistant,
                text = o.optString("text"),
                reasoning = o.optString("reasoning"),
                status = runCatching { MessageStatus.valueOf(o.optString("status")) }
                    .getOrDefault(MessageStatus.Completed),
                usage = usage,
                reasoningSeconds = o.optInt("reasoningSeconds"),
                reasoningExpanded = o.optBoolean("reasoningExpanded"),
                finishReason = if (o.has("finishReason") && !o.isNull("finishReason")) o.optString("finishReason") else null,
                parentId = if (o.has("parentId") && !o.isNull("parentId")) o.optString("parentId") else null,
                attachments = parseAttachments(o.optJSONArray("attachments")),
                sources = sources,
                sourcesCount = sources.size,
                citations = parseCitations(o.optJSONArray("citations")),
            )
        }
        return list
    }

    /* ------------------------------ JSON 列 ------------------------------ */

    private fun stepsToJson(list: List<io.github.bancott.deepport.ui.chat.ChatStep>): JSONArray {
        val arr = JSONArray()
        list.forEach { st ->
            arr.put(
                JSONObject().apply {
                    put("type", st.type)
                    put("text", st.text)
                    put("count", st.count)
                    put("status", st.status)
                    if (st.queries.isNotEmpty()) {
                        put("queries", JSONArray().apply { st.queries.forEach { put(it) } })
                    }
                    if (st.items.isNotEmpty()) {
                        put(
                            "items",
                            JSONArray().apply {
                                st.items.forEach { item ->
                                    put(
                                        JSONObject().apply {
                                            put("title", item.title)
                                            put("url", item.url)
                                            put("siteIcon", item.siteIcon)
                                        },
                                    )
                                }
                            },
                        )
                    }
                },
            )
        }
        return arr
    }

    private fun parseSteps(arr: JSONArray?): List<io.github.bancott.deepport.ui.chat.ChatStep> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val items = o.optJSONArray("items")?.let { list ->
                (0 until list.length()).mapNotNull { j ->
                    val it = list.optJSONObject(j) ?: return@mapNotNull null
                    val url = it.optString("url")
                    if (url.isBlank()) return@mapNotNull null
                    SourceItem(
                        title = it.optString("title").ifBlank { url },
                        url = url,
                        snippet = "",
                        siteIcon = it.optString("siteIcon"),
                    )
                }
            } ?: emptyList()
            val queries = o.optJSONArray("queries")?.let { q ->
                (0 until q.length()).mapNotNull { q.optString(it).takeIf { s -> s.isNotBlank() } }
            } ?: emptyList()
            io.github.bancott.deepport.ui.chat.ChatStep(
                type = o.optString("type"),
                text = o.optString("text"),
                count = o.optInt("count"),
                queries = queries,
                // 从库里读出来的步骤都已经是过去式：wip 一律落成 done，
                // 否则重进会话会一直显示「正在搜索…」
                status = "done",
                items = items,
            )
        }.filterNot { it.type == "read_link" }
            .let { mergeSteps(it) }
    }

    /**
     * 历史数据归一：旧版本没有合并规则，会出现多条「搜索到 N 个网页」/「浏览 1 个页面」。
     * 这里按官方 view.ts 的规则再合一次——搜索合并到首次出现位置，相邻浏览合并成一步。
     */
    private fun mergeSteps(list: List<io.github.bancott.deepport.ui.chat.ChatStep>):
        List<io.github.bancott.deepport.ui.chat.ChatStep> {
        val out = mutableListOf<io.github.bancott.deepport.ui.chat.ChatStep>()
        var searchAt = -1
        list.forEach { st ->
            when (st.type) {
                "search" -> {
                    if (searchAt < 0) {
                        searchAt = out.size
                        out += st.copy(status = "done")
                    } else {
                        val prev = out[searchAt]
                        val items = (prev.items + st.items).distinctBy { it.url }
                        out[searchAt] = prev.copy(
                            queries = (prev.queries + st.queries).distinct(),
                            items = items,
                            count = maxOf(prev.count, st.count, items.size),
                            status = "done",
                        )
                    }
                }
                "open" -> {
                    val last = out.lastOrNull()
                    if (last != null && last.type == "open") {
                        val items = (last.items + st.items).distinctBy { it.url }
                        out[out.size - 1] = last.copy(items = items, count = items.size, status = "done")
                    } else {
                        out += st.copy(status = "done")
                    }
                }
                else -> out += st
            }
        }
        return out
    }

    private fun attachmentsToJson(list: List<AttachmentUi>): JSONArray {
        val arr = JSONArray()
        list.forEach { a ->
            arr.put(
                JSONObject().apply {
                    put("id", a.id)
                    put("name", a.displayName)
                    put("isImage", a.isImage)
                    put("path", a.path ?: JSONObject.NULL)
                    put("size", a.sizeBytes)
                },
            )
        }
        return arr
    }

    private fun sourcesToJson(list: List<SourceItem>): JSONArray {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("title", item.title)
                    put("url", item.url)
                    put("snippet", item.snippet)
                    if (item.siteIcon.isNotBlank()) put("siteIcon", item.siteIcon)
                },
            )
        }
        return arr
    }

    private fun parseSources(arr: JSONArray?): List<SourceItem> {
        if (arr == null) return emptyList()
        val list = mutableListOf<SourceItem>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val url = o.optString("url")
            val title = o.optString("title")
            if (url.isBlank() && title.isBlank()) continue
            list += SourceItem(
                title = title.ifBlank { url },
                url = url,
                snippet = o.optString("snippet"),
                siteIcon = o.optString("siteIcon"),
            )
        }
        return list
    }

    private fun citationsToJson(list: List<InlineCitation>): JSONArray {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("offset", item.offset)
                    put("index", item.index)
                    put("url", item.url)
                    put("title", item.title)
                },
            )
        }
        return arr
    }

    private fun parseCitations(arr: JSONArray?): List<InlineCitation> {
        if (arr == null) return emptyList()
        val list = mutableListOf<InlineCitation>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val url = o.optString("url")
            if (url.isBlank()) continue
            val offset = o.optInt("offset", -1)
            val index = o.optInt("index", 0)
            if (offset < 0 || index <= 0) continue
            list += InlineCitation(
                offset = offset,
                index = index,
                url = url,
                title = o.optString("title"),
            )
        }
        return list
    }

    private fun parseAttachments(arr: JSONArray?): List<AttachmentUi> {
        if (arr == null) return emptyList()
        val list = mutableListOf<AttachmentUi>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            list += AttachmentUi(
                id = o.optString("id", "att-$i"),
                displayName = o.optString("name"),
                isImage = o.optBoolean("isImage"),
                path = if (o.has("path") && !o.isNull("path")) o.optString("path") else null,
                sizeBytes = o.optLong("size"),
            )
        }
        return list
    }

    private companion object {
        const val KEY_LIST = "conversations"
        const val KEY_ROOM_MIGRATED = "room_migrated_v1"
    }
}
