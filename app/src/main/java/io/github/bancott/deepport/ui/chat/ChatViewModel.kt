package io.github.bancott.deepport.ui.chat

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.bancott.deepport.data.ApiFile
import io.github.bancott.deepport.data.ApiMessage
import io.github.bancott.deepport.data.CallAudioRecorder
import io.github.bancott.deepport.data.ChatRepository
import io.github.bancott.deepport.data.ChatStore
import io.github.bancott.deepport.data.ConversationStore
import io.github.bancott.deepport.data.SettingsStore
import io.github.bancott.deepport.data.StreamEvent
import io.github.bancott.deepport.data.StoredConversation
import io.github.bancott.deepport.data.TtsPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import java.util.UUID

/** 搜索结果：会话 + 命中片段 */
data class SearchHit(
    val conversationId: String,
    val title: String,
    val group: String,
    val snippet: String,
    val titleHit: Boolean,
)

/** 通话模式只带最近 N 条上下文，避免长会话越聊首字越慢 */
private const val CALL_HISTORY_MESSAGES = 8

/**
 * 会话页 ViewModel：单向数据流（UiState → Compose），业务动作走 Repository。
 *
 * 消息是**树**：`nodes` 存全部节点（含历史分支），`activeChild` 存每个父节点选了哪个子节点。
 * 每次对外只暴露 active path，并能顺便算出每个节点的 branchIndex/branchCount。
 */
class ChatViewModel(app: Application) : AndroidViewModel(app) {

    private val settings = SettingsStore.get(app)
    private val store = ConversationStore(app)
    private val repository = ChatRepository()
    private val tts = TtsPlayer(app)
    private var currentId: String = ""

    /** 全部消息节点（插入顺序 = 创建顺序，兄弟节点顺序即分支顺序） */
    private val nodes = LinkedHashMap<String, MessageUi>()

    /** 父节点 id → 选中的子节点 id；key "" 表示根 */
    private val activeChild = LinkedHashMap<String, String>()

    private var title: String = ""
    private var titleEdited: Boolean = false
    private var pinned: Boolean = false
    private var pinnedAt: Long = 0L

    private val _state = MutableStateFlow(ChatUiState())

    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    private var streamJob: Job? = null
    private var callConnectJob: Job? = null
    private var callTimerJob: Job? = null
    private var callListenJob: Job? = null
    private var callSpeechEpoch = 0

    // —— 通话流式朗读：模型边生成、句子边入队合成播放，不等全文 ——
    private val callSpeechQueue = ArrayDeque<String>()
    private var callSpeechJob: Job? = null
    private val callSentenceBuf = StringBuilder()
    private var callSpeechDone = false
    private var callSpeechAborted = false
    private val callAudio = CallAudioRecorder(app)

    /** 附件路径 → files API 的 file_id，避免同一文件重复上传 */
    private val uploadedFileIds = HashMap<String, String>()
    /** 跨进程序列化：冷启动后历史附件不必重传 */
    private val fileIdCache = io.github.bancott.deepport.data.FileIdCache(app)

    private val greetingOptions = listOf(
        "嗨！今天想聊些什么？",
        "你好，让我们开始聊天吧",
        "欢迎回来，想从哪里开始？",
        "欢迎回来，随时开始吧",
        "你好，我能帮什么忙吗？",
        "你好，有什么我能帮你的吗？",
    )
    private var lastGreetingIndex = -1

    private fun nextGreeting(): String {
        if (greetingOptions.size <= 1) return greetingOptions.first()
        var index: Int
        do {
            index = (0 until greetingOptions.size).random()
        } while (index == lastGreetingIndex)
        lastGreetingIndex = index
        return greetingOptions[index]
    }
    /** 本轮附件解析页数（PDF/图片），用于用量面板的 OCR 组 */
    private var pendingOcrPages = 0

    init {
        // 初始化顺序原因：问候语放这里（greetingOptions 已初始化）
        _state.value = _state.value.copy(greeting = nextGreeting())
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { store.maintainStorage() }
        // 朗读状态回灌到 UiState（加载/播放/结束），失败原因交给界面 toast
        viewModelScope.launch {
            tts.state.collect { state ->
                val mapped = when (state) {
                    TtsPlayer.State.Idle -> ReadAloudState.Idle
                    TtsPlayer.State.Loading -> ReadAloudState.Loading
                    TtsPlayer.State.Playing -> ReadAloudState.Playing
                }
                _state.update {
                    it.copy(
                        readingState = mapped,
                        readingMessageId = if (mapped == ReadAloudState.Idle) null else it.readingMessageId,
                    )
                }
            }
        }
        viewModelScope.launch {
            tts.error.collect { message ->
                if (message != null) {
                    _state.update { it.copy(speechError = message) }
                    tts.clearError()
                }
            }
        }
        // 一次性迁移：老版本把单会话存在 ChatStore（ds_chat.xml）里
        if (store.loadAll().isEmpty()) {
            ChatStore(app).load()?.let { (oldTitle, messages) ->
                if (messages.isNotEmpty()) {
                    val chain = messages.mapIndexed { index, m ->
                        m.copy(parentId = messages.getOrNull(index - 1)?.id)
                    }
                    store.upsert(
                        StoredConversation(
                            id = store.newId(),
                            title = oldTitle.ifBlank { "新对话" },
                            updatedAt = System.currentTimeMillis(),
                            messages = chain,
                            activeChild = chain.associate { it.parentId.orEmpty() to it.id },
                        ),
                    )
                }
            }
        }
        // 冷启动一律进「新对话」：进程被系统回收后重新打开时，不再自动接回上一次的会话。
        // 只退到后台、进程还活着时 ViewModel 不重建，当前会话保持不变；
        // 历史会话仍在抽屉里，点一下就能回去。
        currentId = store.newId()
    }

    /* ----------------------------- 会话生命周期 ----------------------------- */

    private fun bind(c: StoredConversation) {
        currentId = c.id
        title = c.title
        titleEdited = c.titleEdited
        pinned = c.pinned
        pinnedAt = c.pinnedAt
        nodes.clear()
        c.messages.forEach { nodes[it.id] = it }
        activeChild.clear()
        activeChild.putAll(c.activeChild.ifEmpty { inferActiveChild(c.messages) })
        val prev = _state.value
        _state.value = ChatUiState(
            title = c.title,
            messages = activePath(),
            sessionTokens = sessionTokens(),
            isSpeechOutputOn = prev.isSpeechOutputOn,
            input = prev.input.copy(
                text = "",
                attachments = emptyList(),
                transcribing = false,
                transcribedNotice = null,
            ),
        )
    }

    /** 打开历史会话 */
    fun open(id: String) {
        if (id == currentId) return
        streamJob?.cancel()
        streamJob = null
        tts.stop()
        val target = store.loadAll().firstOrNull { it.id == id } ?: return
        bind(target)
    }

    fun newChat() {
        streamJob?.cancel()
        streamJob = null
        tts.stop()
        currentId = store.newId()
        nodes.clear()
        activeChild.clear()
        title = ""
        titleEdited = false
        pinned = false
        pinnedAt = 0L
        val prev = _state.value
        _state.value = ChatUiState(
            greeting = nextGreeting(),
            isSpeechOutputOn = prev.isSpeechOutputOn,
            input = prev.input.copy(text = "", attachments = emptyList(), transcribedNotice = null),
        )
    }

    /* ----------------------------- 语音通话 ----------------------------- */

    /**
     * 进入当前会话的通话页。
     *
     * 通信会话本身不另起：后续通话产生的用户/助手消息都会写进当前会话。
     * 接通后进入连续链路：VAD 收音 → ASR → 强制不思考的模型请求 → TTS → 再聆听。
     */
    fun startCall() {
        if (_state.value.call.active) return

        // 通话需要 ASR + 模型 + TTS，缺 Key 时直接提示，不进入一个永远接不通的通话页。
        if (settings.apiKey.isBlank() || settings.model.isBlank()) {
            _state.update { it.copy(speechError = "请先在「设置 → 模型设置」填写 API Key 并选择模型") }
            return
        }

        // 通话和普通文字生成不并发：先把正在跑的回复停掉，避免两边同时改同一棵树。
        stop()
        tts.stop()
        callConnectJob?.cancel()
        callTimerJob?.cancel()
        callListenJob?.cancel()
        callListenJob = null
        resetCallSpeech()
        _state.update {
            it.copy(call = CallUiState(active = true, phase = CallPhase.Connecting))
        }
        callConnectJob = viewModelScope.launch {
            delay(650)
            if (!_state.value.call.active) return@launch
            startCallTimer()
            // 从普通文字生成切进来时，等上一条流收尾后再开始收音
            while (_state.value.isGenerating) {
                delay(80)
                if (!_state.value.call.active) return@launch
            }
            beginCallListening()
        }
    }

    private fun startCallTimer() {
        callTimerJob?.cancel()
        callTimerJob = viewModelScope.launch {
            while (_state.value.call.active) {
                delay(1000)
                if (!_state.value.call.active) break
                _state.update {
                    it.copy(call = it.call.copy(elapsedSeconds = it.call.elapsedSeconds + 1))
                }
            }
        }
    }

    /** 红色挂断：直接结束通话，回到当前会话页 */
    fun endCall() {
        if (!_state.value.call.active) return
        callConnectJob?.cancel()
        callConnectJob = null
        callTimerJob?.cancel()
        callTimerJob = null
        callListenJob?.cancel()
        callListenJob = null
        resetCallSpeech()
        tts.stop()
        // 正在生成的通话回答尚未完成时，跟随挂断停掉；已完成的消息会持久化保留。
        if (_state.value.isGenerating) stop()
        _state.update { it.copy(call = CallUiState()) }
    }

    fun toggleCallMuted() {
        if (!_state.value.call.active) return
        val willMute = !_state.value.call.muted
        _state.update {
            it.copy(call = it.call.copy(muted = willMute))
        }
        if (willMute) {
            // 正在等用户说话时才停麦克风；思考/朗读中的静音只影响下一轮。
            if (_state.value.call.phase == CallPhase.Listening) {
                callListenJob?.cancel()
                callListenJob = null
            }
        } else if (_state.value.call.phase == CallPhase.Listening) {
            beginCallListening()
        }
    }

    fun toggleCallCaptions() {
        if (!_state.value.call.active) return
        _state.update {
            it.copy(call = it.call.copy(captionsVisible = !it.call.captionsVisible))
        }
    }

    /** 大光球下方的「轻触打断」被轻触：停掉本轮朗读，立刻重新聆听。 */
    fun interruptCall() {
        if (!_state.value.call.active) return
        if (_state.value.call.phase != CallPhase.Speaking) return
        // 本轮已读出的句子全部作废，模型继续流式的内容也不再朗读
        callSpeechAborted = true
        callSpeechQueue.clear()
        callSpeechJob?.cancel()
        callSpeechJob = null
        callSpeechEpoch++
        tts.stop()
        beginCallListening()
    }

    /**
     * 打开/恢复本轮收音。
     *
     * 麦克风权限已经由通话入口申请；这里只负责 VAD、ASR，并在识别出文字后
     * 把一句话交给当前会话走一条「强制不思考」的模型请求。
     */
    private fun beginCallListening() {
        if (!_state.value.call.active) return
        _state.update { it.copy(call = it.call.copy(phase = CallPhase.Listening)) }
        if (_state.value.call.muted) return
        if (_state.value.isGenerating) return
        if (callListenJob?.isActive == true) return

        callListenJob = viewModelScope.launch {
            while (true) {
                if (!_state.value.call.active) break
                if (_state.value.call.muted) break

                val file = try {
                    withContext(Dispatchers.IO) { callAudio.listenForUtterance() }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failCall("无法使用麦克风：${e.message ?: "请检查麦克风权限"}")
                    break
                } ?: continue

                if (!_state.value.call.active) {
                    file.delete()
                    break
                }

                _state.update {
                    it.copy(call = it.call.copy(phase = CallPhase.Thinking))
                }

                val text = try {
                    withContext(Dispatchers.IO) {
                        repository.transcribe(settings.baseUrl, settings.apiKey, file)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    file.delete()
                    throw e
                } catch (e: Exception) {
                    file.delete()
                    if (!_state.value.call.active) break
                    _state.update {
                        it.copy(
                            speechError = e.message?.takeIf { msg -> msg.isNotBlank() }
                                ?: "语音识别失败，请重试",
                            call = it.call.copy(phase = CallPhase.Listening),
                        )
                    }
                    continue
                }
                file.delete()
                if (!_state.value.call.active) break

                val clean = text.trim()
                if (clean.isEmpty()) {
                    // 识别结果为空时给一次轻提示，避免用户以为没反应
                    _state.update {
                        it.copy(
                            speechError = "没听清，请再说一遍",
                            call = it.call.copy(phase = CallPhase.Listening),
                        )
                    }
                    continue
                }
                sendCallText(clean)
                break
            }
        }
    }

    /** 把通话里的一句话写进当前会话，并走一条强制关闭思考的请求。 */
    private fun sendCallText(text: String) {
        if (_state.value.isGenerating) return
        resetCallSpeech()
        val parentKey = activePath().lastOrNull()?.id.orEmpty()
        val userId = newId("u")
        val assistantId = newId("a")
        nodes[userId] = MessageUi(
            id = userId,
            role = ChatRole.User,
            text = text,
            status = MessageStatus.Sent,
            parentId = parentKey.ifEmpty { null },
        )
        nodes[assistantId] = MessageUi(
            id = assistantId,
            role = ChatRole.Assistant,
            parentId = userId,
            status = MessageStatus.Connecting,
        )
        activeChild[parentKey] = userId
        activeChild[userId] = assistantId

        if (title.isBlank()) {
            title = text.take(20).ifBlank { "新对话" }
        }
        _state.update {
            it.copy(
                title = title,
                generation = GenerationState.Connecting,
                messages = activePath(),
                sessionTokens = sessionTokens(),
                call = it.call.copy(phase = CallPhase.Thinking),
            )
        }
        startStream(assistantId, userId, callMode = true)
    }

    /** 本轮回答生成完：冲刷剩余未成句的尾巴，队列播完后自动回到聆听。 */
    private fun onCallAnswerComplete(assistantId: String) {
        if (!_state.value.call.active) return
        val node = nodes[assistantId] ?: run {
            beginCallListening()
            return
        }
        if (node.text.isBlank() || TtsPlayer.plainText(node.text).isBlank()) {
            beginCallListening()
            return
        }
        if (settings.apiKey.isBlank()) {
            _state.update { it.copy(speechError = "请先在「设置 → 模型设置」填写 API Key") }
            beginCallListening()
            return
        }
        if (callSpeechAborted) {
            // 本轮已被轻触打断：剩余内容不再朗读，直接回聆听
            beginCallListening()
            return
        }
        // 把还没有句末标点的尾巴也切出来
        drainCallSentences(flushAll = true)
        callSpeechDone = true
        if (callSpeechQueue.isEmpty() && callSpeechJob?.isActive != true) {
            // 没有任何可朗读内容（如整段只有代码块被替换为空）→ 直接回聆听
            beginCallListening()
            return
        }
        ensureCallSpeechPlayer()
    }

    /* ------------------------- 通话流式朗读 ------------------------- */

    /** 新的一轮 / 结束通话：清空上一轮的朗读队列与残句。 */
    private fun resetCallSpeech() {
        callSpeechJob?.cancel()
        callSpeechJob = null
        callSpeechQueue.clear()
        callSentenceBuf.setLength(0)
        callSpeechDone = false
        callSpeechAborted = false
        callSpeechEpoch++
    }

    /**
     * 从流式正文里切出可朗读的句子：遇到句末标点/换行即切，超长无标点段在逗号或
     * 64 字处强制断句；未闭合的 ``` 代码块先不切，等闭合后整段交给 plainText 变「代码块」。
     */
    private fun drainCallSentences(flushAll: Boolean) {
        val text = callSentenceBuf.toString()
        if (text.isEmpty()) return
        var cut = 0
        var soft = -1
        var fence = false
        var i = 0
        while (i < text.length) {
            if (i + 2 < text.length && text[i] == '`' && text[i + 1] == '`' && text[i + 2] == '`') {
                fence = !fence
                i += 3
                continue
            }
            if (!fence) {
                val c = text[i]
                if (c == '。' || c == '！' || c == '？' || c == '!' || c == '?' ||
                    c == '\n' || c == '；' || c == ';'
                ) {
                    cut = i + 1
                    soft = -1
                } else if (c == '，' || c == ',' || c == '、' || c == '…') {
                    soft = i + 1
                }
                if (cut <= 0 && i + 1 >= 64) {
                    cut = if (soft > 0) soft else i + 1
                    soft = -1
                }
            }
            i++
        }
        if (fence && !flushAll) return // 代码块未闭合，等后续
        if (cut <= 0) {
            if (!flushAll) return
            cut = text.length
        }
        val raw = text.substring(0, cut)
        callSentenceBuf.delete(0, cut)
        val plain = TtsPlayer.plainText(raw)
        if (plain.isNotBlank()) {
            callSpeechQueue.addLast(plain)
            ensureCallSpeechPlayer()
        }
        // 一次可能切出多句（模型一次 delta 常带整段），递归把剩余部分也切干净
        if (callSentenceBuf.isNotEmpty() && (flushAll || cut < text.length)) drainCallSentences(flushAll)
    }

    /** 队列播放协程：逐句合成并等播完，全部播完且流已结束 → 回到聆听。 */
    private fun ensureCallSpeechPlayer() {
        if (!_state.value.call.active) return
        if (callSpeechJob?.isActive == true) return
        callSpeechJob = viewModelScope.launch {
            while (callSpeechQueue.isNotEmpty()) {
                val next = callSpeechQueue.removeFirst()
                if (next.isBlank()) continue
                if (!_state.value.call.active) return@launch
                _state.update { it.copy(call = it.call.copy(phase = CallPhase.Speaking)) }
                playCallSentence(next)
            }
            if (!_state.value.call.active) return@launch
            if (callSpeechDone && callSpeechQueue.isEmpty()) {
                // 整轮朗读完毕 → 回到聆听
                callSpeechJob = null
                beginCallListening()
            } else if (_state.value.call.phase == CallPhase.Speaking) {
                // 队列暂时排空但模型还在生成：回思考态等下一句（下次入队会重新拉起本协程）
                _state.update { it.copy(call = it.call.copy(phase = CallPhase.Thinking)) }
            }
        }
    }

    /** 播一句并挂起到播完；被打断/重播时随协程取消一起放弃。 */
    private suspend fun playCallSentence(text: String): Boolean =
        suspendCancellableCoroutine { cont ->
            val started = startSpeaking(text, null) { ok ->
                if (cont.isActive) cont.resume(ok)
            }
            if (!started && cont.isActive) cont.resume(false)
        }

    /** 麦克风不可用等无法继续通话的硬错误：提示后结束通话，避免页面卡在假聆听。 */
    private fun failCall(message: String) {
        if (!_state.value.call.active) return
        _state.update { it.copy(speechError = message) }
        endCall()
    }

    fun deleteConversation(id: String) {
        store.delete(id)
        if (id == currentId) newChat()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            store.pruneOrphanAttachments(_state.value.input.attachments.mapNotNull { it.path }.toSet())
        }
    }

    fun deleteConversations(ids: Collection<String>) {
        ids.forEach { store.delete(it) }
        if (ids.contains(currentId)) newChat()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            store.pruneOrphanAttachments(_state.value.input.attachments.mapNotNull { it.path }.toSet())
        }
    }

    fun renameConversation(id: String, newTitle: String) {
        val clean = newTitle.trim().replace('\n', ' ')
        if (clean.isEmpty()) return
        val target = store.loadAll().firstOrNull { it.id == id } ?: return
        store.upsert(target.copy(title = clean, titleEdited = true))
        if (id == currentId) {
            title = clean
            titleEdited = true
            _state.update { it.copy(title = clean) }
        }
    }

    fun togglePin(id: String) {
        val target = store.loadAll().firstOrNull { it.id == id } ?: return
        setPinned(target.copy(pinned = !target.pinned))
    }

    fun setPinned(ids: Collection<String>, pinned: Boolean) {
        val all = store.loadAll()
        all.filter { it.id in ids }.forEach { setPinned(it.copy(pinned = pinned)) }
    }

    private fun setPinned(c: StoredConversation) {
        val at = if (c.pinned) System.currentTimeMillis() else 0L
        store.upsert(c.copy(pinnedAt = at))
        if (c.id == currentId) {
            pinned = c.pinned
            pinnedAt = at
        }
    }

    /* ------------------------------- 抽屉 / 搜索 ------------------------------- */

    fun conversationGroups(): List<ConversationGroup> {
        val all = store.loadAll()
        val groups = mutableListOf<ConversationGroup>()
        val pinnedList = all.filter { it.pinned }.sortedByDescending { it.pinnedAt }
        if (pinnedList.isNotEmpty()) {
            groups += ConversationGroup("置顶", pinnedList.map { toUi(it, "置顶") })
        }
        all.filterNot { it.pinned }
            .groupBy { it.groupLabel }
            .forEach { (label, items) ->
                groups += ConversationGroup(label, items.map { toUi(it, label) })
            }
        return groups
    }

    private fun toUi(c: StoredConversation, label: String) = ConversationUi(
        id = c.id,
        title = c.title.ifBlank { "新对话" },
        group = label,
        pinned = c.pinned,
    )

    fun search(query: String): List<SearchHit> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val hits = mutableListOf<SearchHit>()
        store.loadAll().forEach { c ->
            val titleHit = c.title.contains(q, ignoreCase = true)
            val matched = c.activeMessages().firstOrNull { m ->
                m.role == ChatRole.User && m.text.contains(q, ignoreCase = true)
            } ?: c.activeMessages().firstOrNull { it.text.contains(q, ignoreCase = true) }
            if (!titleHit && matched == null) return@forEach
            val snippet = matched?.let { snippetOf(it.text, q) }
                ?: c.activeMessages().firstOrNull { it.text.isNotBlank() }?.text?.take(60).orEmpty()
            hits += SearchHit(
                conversationId = c.id,
                title = c.title.ifBlank { "新对话" },
                group = if (c.pinned) "置顶" else c.groupLabel,
                snippet = snippet,
                titleHit = titleHit,
            )
        }
        return hits.sortedByDescending { it.titleHit }
    }

    private fun snippetOf(text: String, query: String): String {
        val flat = text.replace('\n', ' ')
        val index = flat.indexOf(query, ignoreCase = true)
        if (index < 0) return flat.take(60)
        val start = (index - 24).coerceAtLeast(0)
        val end = (index + query.length + 36).coerceAtMost(flat.length)
        return buildString {
            if (start > 0) append('…')
            append(flat.substring(start, end))
            if (end < flat.length) append('…')
        }
    }

    /* ----------------------------- 输入区 ----------------------------- */

    fun updateInput(text: String) = _state.update { it.copy(input = it.input.copy(text = text)) }

    fun toggleDeepThinking() = _state.update {
        it.copy(input = it.input.copy(deepThinking = !it.input.deepThinking))
    }

    fun toggleSmartSearch() = _state.update {
        it.copy(input = it.input.copy(smartSearch = !it.input.smartSearch))
    }

    /** 通话设置里的「智能搜索」直接写值，避免开关状态和实际不一致 */
    fun setSmartSearch(enabled: Boolean) = _state.update {
        it.copy(input = it.input.copy(smartSearch = enabled))
    }

    fun toggleInputMode() = _state.update {
        val next = if (it.input.mode == InputMode.Text) InputMode.Voice else InputMode.Text
        it.copy(input = it.input.copy(mode = next))
    }

    fun dismissTranscribedNotice() = _state.update {
        it.copy(input = it.input.copy(transcribedNotice = null))
    }

    fun toggleSpeechOutput() {
        val enabled = !_state.value.isSpeechOutputOn
        if (!enabled) tts.stop()
        _state.update { it.copy(isSpeechOutputOn = enabled) }
    }

    fun speakMessage(
        message: MessageUi,
        onFinished: ((Boolean) -> Unit)? = null,
    ): Boolean = startSpeaking(TtsPlayer.plainText(message.text), message.id, onFinished)

    /** 朗读系统选区里的文字：走同一套 App 内置 TTS（不是系统 TTS）。
     *  带上所属消息 id，动作条的朗读按钮才能同步切成"朗读中"的波形。 */
    fun speakSelection(raw: String, messageId: String? = null): Boolean =
        startSpeaking(TtsPlayer.plainText(raw), messageId)

    /** 顶栏朗读按钮：朗读中再点一次立即停止 */
    fun stopSpeaking() {
        tts.stop()
    }

    /**
     * 动作条的喇叭：朗读这一条回答；没有正文时返回 false 让 UI 给个提示。
     * 正在读同一条时再点 = 停止；读别的消息时先停旧的再起新的。
     */
    private fun startSpeaking(
        text: String,
        messageId: String?,
        onFinished: ((Boolean) -> Unit)? = null,
    ): Boolean {
        if (text.isBlank()) {
            onFinished?.invoke(false)
            return false
        }
        val current = _state.value
        if (current.readingState != ReadAloudState.Idle) {
            tts.stop()
            if (messageId != null && current.readingMessageId == messageId) {
                onFinished?.invoke(false)
                return true
            }
        }
        if (settings.apiKey.isBlank()) {
            _state.update { it.copy(speechError = "请先在「设置 → 模型设置」填写 API Key") }
            onFinished?.invoke(false)
            return true
        }
        _state.update { it.copy(readingMessageId = messageId) }
        // 贝壳 / 白浪 是官方 App 的内测音色，/v1/tools/tts 只开放 stella / tide，
        // 直接提交会 400。这里回退到海星，并说明一句，别让它变成"朗读失败"。
        val requested = settings.ttsVoice
        val voice = requested.takeIf { it in SettingsStore.TTS_SUPPORTED_VOICES } ?: "stella"
        if (voice != requested) {
            val name = SettingsStore.TTS_VOICES.firstOrNull { it.first == requested }?.second ?: requested
            _state.update { it.copy(speechError = "「$name」暂未开放，本次用海星朗读") }
        }
        tts.play(
            repository.synthesizeStream(
                baseUrl = settings.baseUrl,
                apiKey = settings.apiKey,
                text = text,
                voice = voice,
            ),
            onFinished = onFinished,
        )
        return true
    }

    fun dismissSpeechError() = _state.update { it.copy(speechError = null) }

    /** 抽屉里用来高亮"当前所在会话" */
    fun currentConversationId(): String = currentId

    /** 充值页登录态回传：昵称 + 头像地址 */
    fun updateUserInfo(name: String, avatar: String) = settings.updateUserInfo(name, avatar)

    fun userName(): String = settings.userName
    fun userAvatar(): String = settings.userAvatar

    /** 导出全部历史对话为 Markdown 文本（调用方负责切到 IO 线程） */
    fun exportAllText(): String {
        val all = store.loadAll()
        if (all.isEmpty()) return ""
        return buildString {
            all.forEach { c ->
                appendLine("# ${c.title.ifBlank { "未命名对话" }}")
                appendLine()
                c.messages.forEach { m ->
                    val who = if (m.role == ChatRole.User) "我" else "DeepSeek"
                    appendLine("**$who**：${TtsPlayer.plainText(m.text)}")
                    appendLine()
                }
                appendLine("---")
                appendLine()
            }
        }.trim()
    }

    /** 清空所有历史对话，并回到新会话（调用方负责切到 IO 线程） */
    /** 导入历史对话（JSON），返回导入的会话条数 */
    fun importConversations(text: String): Int = store.importJson(text)

    fun deleteAllConversations() {
        store.loadAll().forEach { store.delete(it.id) }
        newChat()
    }

    /**
     * 当前会话的可分享纯文本。没有后端，生成不了官方那种在线链接，
     * 所以「分享」走系统分享面板，内容是标题 + 逐条问答（Markdown 已洗成纯文本）。
     */
    fun currentConversationText(): String {
        val s = _state.value
        if (s.messages.isEmpty()) return ""
        val title = s.title.ifBlank { "未命名对话" }
        return buildString {
            appendLine("《$title》")
            appendLine()
            s.messages.forEach { m ->
                val who = if (m.role == ChatRole.User) "我" else "DeepSeek"
                appendLine("$who：${TtsPlayer.plainText(m.text)}")
                appendLine()
            }
        }.trim()
    }

    override fun onCleared() {
        tts.release()
        super.onCleared()
    }

    fun addAttachments(items: List<AttachmentUi>) = _state.update {
        it.copy(input = it.input.copy(attachments = (it.input.attachments + items).take(9)))
    }

    fun removeAttachment(id: String) = _state.update {
        it.copy(input = it.input.copy(attachments = it.input.attachments.filterNot { a -> a.id == id }))
    }

    fun setTranscribing(value: Boolean) = _state.update {
        it.copy(input = it.input.copy(transcribing = value))
    }

    /** 语音转写结果回填：写入输入框并给出"已转为文字"提示 */
    fun applyTranscription(text: String) {
        _state.update {
            val merged = if (it.input.text.isBlank()) text else it.input.text + text
            it.copy(
                input = it.input.copy(
                    text = merged,
                    mode = InputMode.Text,
                    transcribing = false,
                    transcribedNotice = "已转为文字，可编辑",
                ),
            )
        }
    }

    /** 转写失败：清掉转写态并给出提示 */
    fun failTranscription(hint: String) {
        _state.update {
            it.copy(input = it.input.copy(transcribing = false, transcribedNotice = hint))
        }
    }

    /**
     * 录音转写：官方 ASR（POST {origin}/v1/tools/asr，WAV 16k 单声道）。
     * 成功把文字回填输入框，失败给出可读原因。
     */
    fun transcribeAudio(file: java.io.File) {
        if (_state.value.input.transcribing) {
            file.delete()
            return
        }
        if (settings.apiKey.isBlank()) {
            file.delete()
            failTranscription("请先在「设置 → 模型设置」填写 API Key")
            return
        }
        setTranscribing(true)
        viewModelScope.launch {
            val result = runCatching {
                repository.transcribe(settings.baseUrl, settings.apiKey, file)
            }
            runCatching { file.delete() }
            result
                .onSuccess { text ->
                    val clean = text.trim()
                    if (clean.isBlank()) {
                        failTranscription("没有识别到语音内容，请重试")
                    } else {
                        applyTranscription(clean)
                    }
                }
                .onFailure { failTranscription(it.message ?: "语音识别失败，请检查网络") }
        }
    }

    /* ----------------------------- 发送 / 停止 ----------------------------- */

    /** 进入编辑态：官方把编辑目标写进 VM，底部输入卡回填原文，原消息留在列表里 */
    fun beginEdit(message: MessageUi) {
        if (_state.value.isGenerating) return
        if (message.role != ChatRole.User) return
        _state.update {
            it.copy(
                editing = message,
                input = it.input.copy(text = message.text, mode = InputMode.Text),
            )
        }
    }

    /** 取消编辑：清掉编辑目标并清空输入框（官方点其它消息 / 关闭即取消） */
    fun cancelEdit() {
        if (_state.value.editing == null) return
        _state.update { it.copy(editing = null, input = it.input.copy(text = "")) }
    }

    fun send() {
        val current = _state.value
        // 编辑态下「发送」= 新建兄弟分支并重新回答
        current.editing?.let { target ->
            val clean = current.input.text.trim()
            if (clean.isEmpty() || clean == target.text) {
                cancelEdit()
                return
            }
            _state.update {
                it.copy(editing = null, input = it.input.copy(text = "", attachments = emptyList()))
            }
            editUserMessage(target, clean)
            return
        }
        if (!current.input.canSend || current.isGenerating) return

        val text = current.input.text.trim()
        val attachments = current.input.attachments
        pendingOcrPages = attachments.sumOf { it.pages }
        val parentKey = activePath().lastOrNull()?.id.orEmpty()

        val userId = newId("u")
        val assistantId = newId("a")
        nodes[userId] = MessageUi(
            id = userId,
            role = ChatRole.User,
            text = text,
            status = MessageStatus.Sent,
            parentId = parentKey.ifEmpty { null },
            attachments = attachments,
        )
        nodes[assistantId] = MessageUi(
            id = assistantId,
            role = ChatRole.Assistant,
            parentId = userId,
            status = MessageStatus.Connecting,
        )
        activeChild[parentKey] = userId
        activeChild[userId] = assistantId

        if (title.isBlank()) {
            title = (text.take(20).ifBlank { attachments.firstOrNull()?.displayName?.take(20) ?: "" })
                .ifBlank { "新对话" }
        }

        _state.update {
            it.copy(
                title = title,
                generation = GenerationState.Connecting,
                input = it.input.copy(text = "", attachments = emptyList(), transcribedNotice = null),
                messages = activePath(),
                sessionTokens = sessionTokens(),
            )
        }
        startStream(assistantId, userId)
    }

    fun stop() {
        streamJob?.cancel()
        streamJob = null
    }

    /** 重新生成：在同一父节点下新建 sibling，并切到新分支 */
    fun regenerate(message: MessageUi) {
        if (_state.value.isGenerating) return
        if (message.role != ChatRole.Assistant) return
        // parentId 缺失（老数据）时退回当前分支里的上一条，避免点了没反应
        val path = activePath()
        val idx = path.indexOfFirst { it.id == message.id }
        val parentKey = message.parentId
            ?: path.getOrNull(idx - 1)?.id
            ?: return
        if (nodes[parentKey] == null) return

        val assistantId = newId("a")
        nodes[assistantId] = MessageUi(
            id = assistantId,
            role = ChatRole.Assistant,
            parentId = parentKey,
            status = MessageStatus.Connecting,
        )
        activeChild[parentKey] = assistantId
        _state.update {
            it.copy(generation = GenerationState.Connecting, messages = activePath())
        }
        startStream(assistantId, parentKey)
    }

    /** 编辑用户消息：在同一个父节点下新建用户节点（兄弟分支），然后重新回答 */
    fun editUserMessage(message: MessageUi, newText: String) {
        val clean = newText.trim()
        if (clean.isEmpty() || clean == message.text) return
        if (_state.value.isGenerating) return
        if (message.role != ChatRole.User) return

        val userId = newId("u")
        val assistantId = newId("a")
        nodes[userId] = message.copy(
            id = userId,
            text = clean,
            status = MessageStatus.Sent,
            reasoning = "",
            reasoningSeconds = 0,
            reasoningExpanded = false,
            usage = null,
            errorHint = null,
            branchIndex = 1,
            branchCount = 1,
        )
        nodes[assistantId] = MessageUi(
            id = assistantId,
            role = ChatRole.Assistant,
            parentId = userId,
            status = MessageStatus.Connecting,
        )
        activeChild[message.parentId.orEmpty()] = userId
        activeChild[userId] = assistantId
        _state.update {
            it.copy(generation = GenerationState.Connecting, messages = activePath())
        }
        startStream(assistantId, userId)
    }

    /** 失败重试：复用同一节点原地重跑，不产生多余分支 */
    fun retry(message: MessageUi) {
        if (_state.value.isGenerating) return
        if (message.role != ChatRole.Assistant) return
        val parentKey = message.parentId ?: return
        if (nodes[message.id] == null) return

        nodes[message.id] = message.copy(
            text = "",
            reasoning = "",
            reasoningSeconds = 0,
            errorHint = null,
            usage = null,
            status = MessageStatus.Connecting,
        )
        activeChild[parentKey] = message.id
        _state.update {
            it.copy(generation = GenerationState.Connecting, messages = activePath())
        }
        startStream(message.id, parentKey)
    }

    /** 终止后「继续生成」：把已生成的部分作为 assistant 前缀，接着往下写并追加 */
    fun continueMessage(message: MessageUi) {
        val current = _state.value
        if (current.isGenerating) return
        if (message.role != ChatRole.Assistant) return
        val path = activePath()
        if (path.lastOrNull()?.id != message.id) return
        // 老数据/分支切换后 nodes 里可能没有这条，退回当前分支查找
        val node = nodes[message.id]
            ?: path.firstOrNull { it.id == message.id }
            ?: return
        // 和官方 chat-demo 的 canContinueReply 对齐：
        // 只有被停止或达到输出上限的回复可续写；联网工具调用过的回复不能续写。
        val canContinue = (node.status == MessageStatus.Aborted ||
            (node.status == MessageStatus.Completed && node.finishReason == "length")) &&
            node.finishReason != "refusal" &&
            node.finishReason != "tool_use" &&
            node.steps.none { it.type != "thinking" } &&
            node.sourcesCount == 0 &&
            node.sources.isEmpty() &&
            node.text.isNotBlank()
        if (!canContinue) return
        nodes[message.id] = node
        nodes[message.id] = node.copy(
            status = MessageStatus.Connecting,
            errorHint = null,
            finishReason = null,
        )
        _state.update {
            it.copy(generation = GenerationState.Connecting, messages = activePath())
        }
        val idx = path.indexOfFirst { it.id == message.id }
        val parentKey = message.parentId ?: path.getOrNull(idx - 1)?.id.orEmpty()
        startStream(message.id, parentKey, resume = node)
    }

    /** 分支切换：±1 在同父节点的兄弟之间移动，到头即停 */
    fun selectBranch(message: MessageUi, delta: Int) {
        val siblings = childrenOf(message.parentId)
        if (siblings.size < 2) return
        val index = siblings.indexOfFirst { it.id == message.id }
        if (index < 0) return
        val next = (index + delta).coerceIn(0, siblings.lastIndex)
        if (next == index) return
        activeChild[message.parentId.orEmpty()] = siblings[next].id
        _state.update { it.copy(messages = activePath(), sessionTokens = sessionTokens()) }
        persist()
    }

    fun toggleReasoning(id: String) {
        val node = nodes[id] ?: return
        nodes[id] = node.copy(reasoningExpanded = !node.reasoningExpanded)
        _state.update { it.copy(messages = activePath()) }
    }

    /* ----------------------------- 流式请求 ----------------------------- */

    private fun startStream(
        assistantId: String,
        parentKey: String,
        resume: MessageUi? = null,
        callMode: Boolean = false,
    ) {
        // 新一轮生成开始，先停掉上一条正在朗读的声音
        tts.stop()
        val apiKey = settings.apiKey
        val model = settings.model
        if (apiKey.isBlank() || model.isBlank()) {
            fail(assistantId, "请先在「设置 → 模型设置」填写 API Key 并选择模型")
            if (callMode && _state.value.call.active) beginCallListening()
            return
        }
        val historyAll = historyTo(parentKey)
        // 通话是长会话叠加场景：只带最近 8 条上下文，历史越长首字延迟越高。
        // 裁剪后的第一条不能是 assistant（API 会报「an assistant message must follow a
        // user message」），所以继续丢到第一条 user 为止。
        val history = if (callMode && historyAll.size > CALL_HISTORY_MESSAGES) {
            historyAll.takeLast(CALL_HISTORY_MESSAGES).dropWhile { it.role != ChatRole.User }
        } else {
            historyAll
        }
        // 续写请求不再套用当前输入的思考开关：已有前缀不经签名回放，按普通文本前缀续写最稳
        // 通话模式固定关闭深度思考；续写仍按纯文本前缀处理。
        val thinking = if (callMode || resume != null) false else _state.value.input.deepThinking
        val enableSearch = _state.value.input.smartSearch
        // 第一轮才让服务端补标题（history 已含本轮提问，所以看有没有历史回答）；
        // 已经手动改过标题就不再请求
        val requestTitle = resume == null && historyAll.none { it.role == ChatRole.Assistant } && !titleEdited

        streamJob = viewModelScope.launch {
            // 附件先走 files API 换成 file_id，再拼进消息
            val messages = try {
                withContext(Dispatchers.IO) { buildApiMessages(history) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(assistantId, e.message ?: "附件上传失败，请检查网络后重试")
                if (callMode && _state.value.call.active) beginCallListening()
                return@launch
            }
            val canPrepend = resume != null && resume.text.isNotBlank()
            val withPrefix = if (canPrepend) {
                messages + ApiMessage(role = "assistant", text = resume.text)
            } else {
                messages
            }
            streamInto(
                assistantId,
                withPrefix,
                thinking,
                enableSearch,
                requestTitle,
                resumeText = resume?.text.orEmpty(),
                resumeReasoning = resume?.reasoning.orEmpty(),
                resumeSteps = resume?.steps.orEmpty(),
                resumeCitations = resume?.citations.orEmpty(),
                callMode = callMode,
            )
        }
    }

    /** 会话树 → Anthropic 消息：附件上传成 file_id，图片用 image 块、其余用 document 块 */
    private suspend fun buildApiMessages(history: List<MessageUi>): List<ApiMessage> {
        val base = settings.baseUrl
        val apiKey = settings.apiKey
        val built = history.mapNotNull { message ->
            // 失败/空回答和空提问不进上下文（与官方一致）
            if (message.role == ChatRole.Assistant && message.text.isBlank()) return@mapNotNull null
            if (message.role == ChatRole.User &&
                message.text.isBlank() &&
                message.attachments.isEmpty()
            ) {
                return@mapNotNull null
            }
            val files = message.attachments.mapNotNull { attachment ->
                val path = attachment.path ?: return@mapNotNull null
                val cached = uploadedFileIds[path]
                    ?: fileIdCache.get(base, path)?.also { uploadedFileIds[path] = it }
                val id = cached ?: run {
                    val fileId = repository.upload(
                        baseUrl = base,
                        apiKey = apiKey,
                        file = java.io.File(path),
                        name = attachment.displayName,
                        isImage = attachment.isImage,
                    ) ?: throw IllegalStateException(
                        "「${attachment.displayName}」上传失败，请检查网络或换一个文件",
                    )
                    uploadedFileIds[path] = fileId
                    fileIdCache.put(base, path, fileId)
                    fileId
                }
                ApiFile(id = id, isImage = attachment.isImage)
            }
            ApiMessage(
                role = if (message.role == ChatRole.User) "user" else "assistant",
                text = message.text,
                files = files,
            )
        }
        // 失败的空回答被过滤后会留下相邻同角色消息（连续 user 或 assistant），
        // 而协议要求 user/assistant 交替（否则 400），这里合并相邻同角色消息。
        val merged = ArrayList<ApiMessage>(built.size)
        built.forEach { m ->
            val last = merged.lastOrNull()
            if (last != null && last.role == m.role) {
                merged[merged.lastIndex] = ApiMessage(
                    role = m.role,
                    text = listOf(last.text, m.text).filter { it.isNotBlank() }.joinToString("\n"),
                    files = last.files + m.files,
                )
            } else {
                merged += m
            }
        }
        return merged
    }

    private suspend fun streamInto(
        assistantId: String,
        history: List<ApiMessage>,
        thinking: Boolean,
        enableSearch: Boolean,
        requestTitle: Boolean,
        resumeText: String = "",
        resumeReasoning: String = "",
        resumeSteps: List<ChatStep> = emptyList(),
        resumeCitations: List<InlineCitation> = emptyList(),
        callMode: Boolean = false,
    ) {
        val startedAt = System.currentTimeMillis()
        val reasoning = StringBuilder(resumeReasoning)
        val content = StringBuilder(resumeText)
        var lastFlush = 0L
        var firstContentAt = 0L
        var usage: TokenUsage? = null
        var sources: List<SourceItem> = emptyList()
        val stepAcc = resumeSteps.toMutableList()
        val citations = resumeCitations.toMutableList()
        // tool_use_id → stepAcc 下标，用于把结果回填到对应步骤
        val toolStepIndex = HashMap<String, Int>()
        var finishReason: String? = null

        fun flush(force: Boolean = false) {
            val now = System.currentTimeMillis()
            if (!force && now - lastFlush < 60) return
            lastFlush = now
            val elapsed = if (firstContentAt > 0) firstContentAt - startedAt else now - startedAt
            // 推理很快时也至少显示 1 秒，避免出现"用时 0 秒"
            val seconds = ((elapsed / 1000).toInt()).coerceAtLeast(1)
            val node = nodes[assistantId] ?: return
            nodes[assistantId] = node.copy(
                reasoning = reasoning.toString(),
                text = content.toString(),
                reasoningSeconds = seconds,
                usage = usage,
                sources = sources,
                sourcesCount = sources.size,
                steps = stepAcc.toList(),
                citations = citations.toList(),
            )
            _state.update { it.copy(messages = activePath()) }
        }

        try {
            repository.streamChat(
                baseUrl = settings.baseUrl,
                apiKey = settings.apiKey,
                model = settings.model,
                messages = history,
                // 深度思考开关 → thinking.type
                thinking = thinking,
                // 智能搜索开关 → tools[deepseek_web_search]（deepseek_read_url 常开）
                enableSearch = enableSearch,
                requestTitle = requestTitle,
                // 个性化：角色定义（system 提示）、温度、思考强度（推理预算）
                system = io.github.bancott.deepport.data.DeepSeekApi.systemPrompt(settings.roleDefinition),
                temperature = settings.temperature,
                thinkingBudget = settings.thinkingBudgetTokens(),
            ).collect { event ->
                when (event) {
                    is StreamEvent.Reasoning -> {
                        if (reasoning.isEmpty()) {
                            nodes[assistantId]?.let {
                                nodes[assistantId] = it.copy(
                                    status = MessageStatus.Reasoning,
                                    reasoningExpanded = true,
                                )
                            }
                            _state.update { st ->
                                st.copy(generation = GenerationState.Reasoning, messages = activePath())
                            }
                        }
                        reasoning.append(event.delta)
                        // 思考按片段进时间线：中间插入搜索/浏览时自然分成多段
                        val lastStep = stepAcc.lastOrNull()
                        if (lastStep != null && lastStep.type == "thinking" && lastStep.status == "wip") {
                            stepAcc[stepAcc.size - 1] = lastStep.copy(text = lastStep.text + event.delta)
                        } else {
                            stepAcc += ChatStep(type = "thinking", text = event.delta, status = "wip")
                        }
                        flush()
                    }

                    is StreamEvent.Content -> {
                        if (firstContentAt == 0L) {
                            firstContentAt = System.currentTimeMillis()
                            val openThinking = stepAcc.indexOfLast { it.type == "thinking" && it.status == "wip" }
                            if (openThinking >= 0) {
                                stepAcc[openThinking] = stepAcc[openThinking].copy(status = "done")
                            }
                            nodes[assistantId]?.let {
                                nodes[assistantId] = it.copy(
                                    status = MessageStatus.Streaming,
                                    // 个性化里的「思考内容自动折叠」真正生效：关掉时正文开始后
                                    // 仍保持思考块展开，用户可以边看正文边对照推理。
                                    reasoningExpanded = !settings.autoCollapseReasoning,
                                )
                            }
                            _state.update { st ->
                                st.copy(generation = GenerationState.Streaming, messages = activePath())
                            }
                        }
                        content.append(event.delta)
                        if (callMode) {
                            // 通话：边生成边切句，每满一句立即排队合成朗读，不等 Done
                            callSentenceBuf.append(event.delta)
                            drainCallSentences(flushAll = false)
                        }
                        flush()
                    }

                    is StreamEvent.Citation -> {
                        if (event.url.isNotBlank()) {
                            // citations_delta 在文本块末尾到达；角标放在块尾空白之前
                            var offset = content.length
                            while (offset > 0 && content[offset - 1].isWhitespace()) offset--
                            val mark = InlineCitation(
                                offset = offset,
                                index = event.index,
                                url = event.url,
                                title = event.title,
                            )
                            if (citations.none { it.offset == mark.offset && it.url == mark.url }) {
                                citations += mark
                                flush(force = true)
                            }
                        }
                    }

                    is StreamEvent.Usage -> {
                        // message_start 带输入与缓存命中，message_delta 只带输出；
                        // 直接赋值会被后一次 usage 清零，所以逐项取较大值合并。
                        val prev = usage
                        usage = TokenUsage(
                            prompt = maxOf(prev?.prompt ?: 0, event.promptTokens),
                            cacheHit = maxOf(prev?.cacheHit ?: 0, event.cacheHitTokens),
                            completion = maxOf(prev?.completion ?: 0, event.completionTokens),
                            reasoning = event.reasoningTokens,
                            ocrPages = pendingOcrPages,
                        )
                    }

                    is StreamEvent.ToolStep -> {
                        // 按官方 view.ts 的规则合并：相邻同 kind 的调用并入同一步骤
                        if (event.status == null) {
                            val openThinking = stepAcc.indexOfLast { it.type == "thinking" && it.status == "wip" }
                            if (openThinking >= 0) {
                                stepAcc[openThinking] = stepAcc[openThinking].copy(status = "done")
                            }
                            val lastStep = stepAcc.lastOrNull()
                            when (event.kind) {
                                "search" -> {
                                    // 官方规则：普通搜索合并到「首次出现」的那一步，而不是每次新建
                                    val existing = stepAcc.indexOfFirst { it.type == "search" }
                                    if (existing >= 0) {
                                        val st = stepAcc[existing]
                                        stepAcc[existing] = st.copy(
                                            queries = (st.queries + event.queries).distinct(),
                                            status = "wip",
                                        )
                                        toolStepIndex[event.id] = existing
                                    } else {
                                        stepAcc += ChatStep(type = "search", queries = event.queries, status = "wip")
                                        toolStepIndex[event.id] = stepAcc.size - 1
                                    }
                                }
                                "open" -> {
                                    val placeholder = SourceItem(
                                        title = event.url,
                                        url = event.url,
                                        snippet = "",
                                        siteIcon = "",
                                    )
                                    if (lastStep != null && lastStep.type == "open" && lastStep.status == "wip") {
                                        stepAcc[stepAcc.size - 1] = lastStep.copy(
                                            count = lastStep.count + 1,
                                            items = lastStep.items + placeholder,
                                        )
                                    } else {
                                        stepAcc += ChatStep(
                                            type = "open",
                                            count = 1,
                                            items = listOf(placeholder),
                                            status = "wip",
                                        )
                                    }
                                    toolStepIndex[event.id] = stepAcc.size - 1
                                }
                                "find" -> {
                                    stepAcc += ChatStep(type = "find", queries = listOf(event.pattern), status = "wip")
                                    toolStepIndex[event.id] = stepAcc.size - 1
                                }
                                else -> {
                                    stepAcc += ChatStep(type = "read_link", status = "wip")
                                    toolStepIndex[event.id] = stepAcc.size - 1
                                }
                            }
                        } else {
                            val i = toolStepIndex[event.id]
                                ?: stepAcc.indexOfFirst { it.type == event.kind && it.status == "wip" }
                                ?: stepAcc.indexOfLast { it.type == event.kind }
                            if (i >= 0) {
                                val st = stepAcc[i]
                                stepAcc[i] = when (st.type) {
                                    "search" -> st.copy(
                                        count = event.count,
                                        items = event.items,
                                        status = "done",
                                    )
                                    "open" -> {
                                        // 用结果里的真实标题替换占位页
                                        val pages = st.items.toMutableList()
                                        val at = pages.indexOfLast { it.url == event.url }
                                        val page = SourceItem(
                                            title = event.title.ifBlank { event.url },
                                            url = event.url,
                                            snippet = "",
                                            siteIcon = "",
                                        )
                                        if (at >= 0) pages[at] = page else if (event.url.isNotBlank()) pages += page
                                        st.copy(items = pages, count = pages.size, status = "done")
                                    }
                                    else -> st.copy(status = "done")
                                }
                            }
                        }
                        nodes[assistantId]?.let {
                            nodes[assistantId] = it.copy(steps = stepAcc.toList())
                        }
                        _state.update { it.copy(messages = activePath()) }
                    }

                    is StreamEvent.Sources -> {
                        sources = event.items
                        nodes[assistantId]?.let {
                            nodes[assistantId] = it.copy(
                                sources = event.items,
                                sourcesCount = event.items.size,
                            )
                        }
                        _state.update { it.copy(messages = activePath()) }
                    }

                    is StreamEvent.Finish -> {
                        finishReason = event.reason
                    }

                    is StreamEvent.Title -> {
                        // 服务端从首条提问生成标题；用户手动改过就不覆盖
                        if (!titleEdited && event.title.isNotBlank()) {
                            title = event.title.trim().take(40)
                            _state.update { it.copy(title = title) }
                        }
                    }

                    StreamEvent.Done -> {
                        // 收尾：流结束时还挂在 wip 的步骤要落地，否则界面会一直显示「正在搜索…」
                        var changed = false
                        for (i in stepAcc.indices) {
                            if (stepAcc[i].status == "wip") {
                                stepAcc[i] = stepAcc[i].copy(status = "done")
                                changed = true
                            }
                        }
                        if (changed) {
                            nodes[assistantId]?.let {
                                nodes[assistantId] = it.copy(steps = stepAcc.toList())
                            }
                        }
                    }
                }
            }
            flush(force = true)
            nodes[assistantId]?.let {
                nodes[assistantId] = it.copy(
                    status = MessageStatus.Completed,
                    usage = usage,
                    finishReason = finishReason,
                )
            }
            _state.update {
                it.copy(
                    generation = GenerationState.Idle,
                    messages = activePath(),
                    sessionTokens = sessionTokens(),
                )
            }
            persist()
            if (callMode) {
                // 通话回答不走普通聊天的「自动朗读」开关，由通话状态机统一朗读并接回聆听。
                onCallAnswerComplete(assistantId)
            } else if (_state.value.isSpeechOutputOn) {
                // 顶栏朗读开关打开时，回答生成完自动读一遍
                nodes[assistantId]?.let { speakMessage(it) }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            flush(force = true)
            nodes[assistantId]?.let {
                nodes[assistantId] = it.copy(status = MessageStatus.Aborted)
            }
            _state.update {
                it.copy(generation = GenerationState.Idle, messages = activePath())
            }
            persist()
            if (callMode) resetCallSpeech()
            throw e
        } catch (e: Exception) {
            flush(force = true)
            fail(assistantId, e.message ?: "请求失败，请稍后重试")
            if (callMode) {
                resetCallSpeech()
                if (_state.value.call.active) beginCallListening()
            }
        }
    }

    private fun fail(assistantId: String, hint: String) {
        nodes[assistantId]?.let {
            nodes[assistantId] = it.copy(status = MessageStatus.Failed, errorHint = hint)
        }
        _state.update {
            it.copy(generation = GenerationState.Failed, messages = activePath())
        }
        persist()
    }

    /* ----------------------------- 树 / 持久化 ----------------------------- */

    /** 所有子节点（按创建顺序 = 分支顺序） */
    private fun childrenOf(parentId: String?): List<MessageUi> =
        nodes.values.filter { it.parentId == parentId }

    /** 从根到当前选中节点的可见消息；顺便把分支序号算好 */
    private fun activePath(): List<MessageUi> {
        val byParent = HashMap<String, MutableList<MessageUi>>()
        nodes.values.forEach { m -> byParent.getOrPut(m.parentId.orEmpty()) { mutableListOf() } += m }
        val path = mutableListOf<MessageUi>()
        val seen = HashSet<String>()
        var key = ""
        while (true) {
            val childId = activeChild[key] ?: break
            val node = nodes[childId] ?: break
            if (!seen.add(childId)) break
            path += node
            key = node.id
        }
        return path.map { node ->
            val siblings = byParent[node.parentId.orEmpty()].orEmpty()
            val index = siblings.indexOfFirst { it.id == node.id }
            node.copy(
                branchIndex = if (index >= 0) index + 1 else 1,
                branchCount = siblings.size.coerceAtLeast(1),
            )
        }
    }

    /** 从某节点回溯到根的完整路径（含自身），用于构造模型上下文 */
    private fun historyTo(nodeId: String): List<MessageUi> {
        val chain = mutableListOf<MessageUi>()
        var cursor: MessageUi? = nodes[nodeId]
        val seen = HashSet<String>()
        while (cursor != null && seen.add(cursor.id)) {
            chain += cursor
            cursor = cursor.parentId?.let { nodes[it] }
        }
        return chain.asReversed()
    }

    private fun sessionTokens(): Int = activePath().sumOf { it.usage?.total ?: 0 }

    private fun inferActiveChild(list: List<MessageUi>): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        list.forEach { map[it.parentId.orEmpty()] = it.id }
        return map
    }

    /** 手动触发存储维护：清无引用附件 + 临时缓存（数据管理页调用） */
    fun cleanupStorage() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { store.maintainStorage() }
    }

    private fun persist() {
        if (nodes.isEmpty()) return
        store.upsert(
            StoredConversation(
                id = currentId,
                title = title.ifBlank { "新对话" },
                updatedAt = System.currentTimeMillis(),
                messages = nodes.values.toList(),
                activeChild = activeChild.toMap(),
                pinned = pinned,
                pinnedAt = pinnedAt,
                titleEdited = titleEdited,
            ),
        )
    }

    private fun newId(prefix: String) = "$prefix-" + UUID.randomUUID().toString().take(8)

    val selectedModel: String get() = settings.model
    val hasApiKey: Boolean get() = settings.apiKey.isNotBlank()
}
