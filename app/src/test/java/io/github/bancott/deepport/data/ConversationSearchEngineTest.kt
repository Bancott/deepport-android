package io.github.bancott.deepport.data

import io.github.bancott.deepport.ui.chat.ChatRole
import io.github.bancott.deepport.ui.chat.MessageUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationSearchEngineTest {
    @Test
    fun titlePhraseOutranksBodyPhrase() {
        val titleMatch = conversation(
            id = "title",
            title = "Kotlin 协程详解",
            text = "正文没有目标词",
            updatedAt = 1_000,
        )
        val bodyMatch = conversation(
            id = "body",
            title = "普通对话",
            text = "这篇正文详细解释 Kotlin 协程",
            updatedAt = 2_000,
        )

        val hits = ConversationSearchEngine.search("Kotlin 协程", listOf(bodyMatch, titleMatch), now = 3_000)

        assertEquals(listOf("title", "body"), hits.map { it.conversation.id })
    }

    @Test
    fun ranksHigherTermCoverageFirst() {
        val full = conversation(id = "full", title = "网络问题", text = "网络连接失败时先检查代理")
        val partial = conversation(id = "partial", title = "购物", text = "网络购物优惠活动")

        val hits = ConversationSearchEngine.search("网络 连接", listOf(partial, full))

        assertEquals("full", hits.first().conversation.id)
        assertTrue(hits.first().snippet.contains("网络连接失败"))
    }

    @Test
    fun longChineseQueryRejectsWeakNgramOverlap() {
        val weak = conversation(id = "weak", title = "网络", text = "网络购物")
        val relevant = conversation(id = "hit", title = "排障", text = "网络连接失败时检查路由")

        val hits = ConversationSearchEngine.search("网络连接失败", listOf(weak, relevant))

        assertEquals(listOf("hit"), hits.map { it.conversation.id })
    }

    @Test
    fun onlySearchesTheActiveBranch() {
        val conversation = StoredConversation(
            id = "branched",
            title = "分支",
            updatedAt = 1,
            messages = listOf(
                MessageUi(id = "root", role = ChatRole.User, text = "根问题"),
                MessageUi(id = "hidden", role = ChatRole.User, text = "隐藏分支关键词", parentId = "root"),
                MessageUi(id = "active", role = ChatRole.User, text = "当前分支内容", parentId = "root"),
            ),
            activeChild = mapOf("" to "root", "root" to "active"),
        )

        assertEquals(emptyList<ConversationSearchHit>(), ConversationSearchEngine.search("隐藏分支", listOf(conversation)))
        assertEquals("branched", ConversationSearchEngine.search("当前分支", listOf(conversation)).single().conversation.id)
    }

    private fun conversation(
        id: String,
        title: String,
        text: String,
        updatedAt: Long = 1,
    ) = StoredConversation(
        id = id,
        title = title,
        updatedAt = updatedAt,
        messages = listOf(MessageUi(id = "$id-message", role = ChatRole.User, text = text)),
        activeChild = mapOf("" to "$id-message"),
    )
}
