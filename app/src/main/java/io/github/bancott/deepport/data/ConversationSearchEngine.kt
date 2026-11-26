package io.github.bancott.deepport.data

import io.github.bancott.deepport.ui.chat.ChatRole
import java.text.Normalizer
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.ln

data class ConversationSearchHit(
    val conversation: StoredConversation,
    val snippet: String,
    val titleHit: Boolean,
    val score: Double,
)

/**
 * 本机会话检索：BM25 词项相关度 + 字段权重 + 覆盖率 + 短语/新近度加成。
 * 中文按二元词项召回，英文/数字按完整词项；不依赖网络，也不会改变搜索页交互。
 */
object ConversationSearchEngine {
    private val TokenPattern = Regex("[\\p{L}\\p{N}_]+")
    private val HanPattern = Regex("\\p{IsHan}+")
    private val StopChars = setOf('的', '了', '是', '和', '与', '在', '有', '我', '你', '他', '它', '这', '那')
    private val StopWords = setOf(
        "a", "an", "and", "are", "for", "from", "of", "on", "the", "to", "with",
    )

    private enum class FieldKind { Title, User, Assistant, Reasoning, Attachment, Source }

    private data class QuerySpec(
        val raw: String,
        val normalized: String,
        val terms: LinkedHashSet<String>,
    )

    private data class FieldIndex(
        val text: String,
        val normalized: String,
        val terms: Map<String, Int>,
        val length: Int,
        val weight: Double,
        val kind: FieldKind,
    )

    private data class ConversationIndex(
        val conversation: StoredConversation,
        val fields: List<FieldIndex>,
    )

    fun search(
        query: String,
        conversations: List<StoredConversation>,
        now: Long = System.currentTimeMillis(),
        limit: Int = 100,
    ): List<ConversationSearchHit> {
        val spec = querySpec(query)
        if (spec.terms.isEmpty() || conversations.isEmpty()) return emptyList()

        val indexes = conversations.map { index(it) }
        val allFields = indexes.flatMap { it.fields }
        if (allFields.isEmpty()) return emptyList()

        val documentFrequency = HashMap<String, Int>()
        spec.terms.forEach { term ->
            documentFrequency[term] = allFields.count { it.terms.containsKey(term) }
        }
        val averageLength = allFields.sumOf { it.length }.toDouble()
            .div(allFields.size.coerceAtLeast(1))
            .coerceAtLeast(1.0)
        val requiredCoverage = ceil(spec.terms.size * MIN_COVERAGE).toInt().coerceAtLeast(1)

        return indexes.mapNotNull { index ->
            val titleField = index.fields.firstOrNull { it.kind == FieldKind.Title }
            val fieldScores = index.fields.associateWith { field ->
                scoreField(field, spec, documentFrequency, allFields.size, averageLength)
            }
            val matchedTerms = LinkedHashSet<String>()
            spec.terms.forEach { term ->
                if (index.fields.any { it.terms.containsKey(term) }) matchedTerms += term
            }
            val exactPhrase = index.fields.any { it.normalized.contains(spec.normalized) }
            if (matchedTerms.isEmpty()) return@mapNotNull null
            if (!exactPhrase && matchedTerms.size < requiredCoverage) return@mapNotNull null

            val titleHit = titleField?.let { field ->
                field.normalized.contains(spec.normalized) ||
                    spec.terms.count { field.terms.containsKey(it) } >= requiredCoverage
            } == true
            val contentFields = index.fields
                .filter { it.kind != FieldKind.Title }
                .sortedByDescending { fieldScores[it] ?: 0.0 }
            val bestField = contentFields.firstOrNull { (fieldScores[it] ?: 0.0) > 0.0 }
                ?: contentFields.firstOrNull { it.text.isNotBlank() }
            val bestScore = bestField?.let { fieldScores[it] ?: 0.0 } ?: 0.0
            val otherScore = contentFields
                .drop(1)
                .sumOf { fieldScores[it] ?: 0.0 } * SECONDARY_FIELD_WEIGHT
            val coverage = matchedTerms.size.toDouble() / spec.terms.size
            val ageDays = ((now - index.conversation.updatedAt).coerceAtLeast(0L) /
                MILLIS_PER_DAY.toDouble())
            val recency = RECENCY_WEIGHT / (1.0 + ageDays / RECENCY_HALF_LIFE_DAYS)
            val titleScore = titleField?.let { fieldScores[it] ?: 0.0 } ?: 0.0
            val score = titleScore +
                bestScore +
                otherScore +
                coverage * COVERAGE_WEIGHT +
                recency +
                if (index.conversation.pinned) PIN_WEIGHT else 0.0
            val snippet = bestField?.text?.let { snippetOf(it, spec) }
                ?: index.conversation.activeMessages().firstOrNull { it.text.isNotBlank() }
                    ?.text?.replace('\n', ' ')?.take(SNIPPET_FALLBACK)
                    .orEmpty()

            ConversationSearchHit(
                conversation = index.conversation,
                snippet = snippet,
                titleHit = titleHit,
                score = score,
            )
        }.sortedWith(
            compareByDescending<ConversationSearchHit> { it.score }
                .thenByDescending { it.titleHit }
                .thenByDescending { it.conversation.pinned }
                .thenByDescending { it.conversation.updatedAt },
        ).take(limit.coerceAtLeast(1))
    }

    private fun index(conversation: StoredConversation): ConversationIndex {
        val fields = mutableListOf<FieldIndex>()
        fun add(text: String, kind: FieldKind, weight: Double) {
            val clean = text.trim()
            if (clean.isEmpty()) return
            val normalized = normalize(clean)
            val frequencies = termFrequency(normalized)
            if (frequencies.isEmpty()) return
            fields += FieldIndex(
                text = clean,
                normalized = normalized,
                terms = frequencies,
                length = combinedTermCount(frequencies),
                weight = weight,
                kind = kind,
            )
        }

        add(conversation.title, FieldKind.Title, TITLE_WEIGHT)
        conversation.activeMessages().forEach { message ->
            add(
                message.text,
                if (message.role == ChatRole.User) FieldKind.User else FieldKind.Assistant,
                if (message.role == ChatRole.User) USER_WEIGHT else ASSISTANT_WEIGHT,
            )
            add(message.reasoning, FieldKind.Reasoning, REASONING_WEIGHT)
            message.attachments.forEach { attachment ->
                add(attachment.displayName, FieldKind.Attachment, ATTACHMENT_WEIGHT)
            }
            message.sources.forEach { source ->
                add("${source.title} ${source.snippet}", FieldKind.Source, SOURCE_WEIGHT)
            }
        }
        return ConversationIndex(conversation, fields)
    }

    private fun scoreField(
        field: FieldIndex,
        query: QuerySpec,
        documentFrequency: Map<String, Int>,
        fieldCount: Int,
        averageLength: Double,
    ): Double {
        var score = 0.0
        query.terms.forEach { term ->
            val frequency = field.terms[term] ?: return@forEach
            val df = documentFrequency[term] ?: 0
            val inverseDocumentFrequency =
                ln(1.0 + (fieldCount - df + 0.5) / (df + 0.5)).coerceAtLeast(0.05)
            val lengthNormalization =
                1.0 - BM25_B + BM25_B * field.length / averageLength
            val bm25 = frequency * (BM25_K1 + 1.0) /
                (frequency + BM25_K1 * lengthNormalization)
            score += inverseDocumentFrequency * bm25 * field.weight
        }
        if (field.normalized.contains(query.normalized)) {
            score += PHRASE_BOOST * field.weight
        }
        return score
    }

    private fun querySpec(query: String): QuerySpec {
        val raw = query.trim()
        val normalized = normalize(raw)
        return QuerySpec(raw, normalized, terms(normalized))
    }

    private fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun terms(text: String): LinkedHashSet<String> {
        val out = LinkedHashSet<String>()
        TokenPattern.findAll(text).forEach { match ->
            out += tokenTerms(match.value)
        }
        return out
    }

    private fun termFrequency(normalized: String): Map<String, Int> {
        val frequencies = HashMap<String, Int>()
        TokenPattern.findAll(normalized).forEach { match ->
            tokenTerms(match.value).forEach { term ->
                frequencies[term] = (frequencies[term] ?: 0) + 1
            }
        }
        return frequencies
    }

    private fun tokenTerms(token: String): List<String> {
        if (!HanPattern.containsMatchIn(token)) {
            return if (token.length > 1 && token !in StopWords) listOf(token) else emptyList()
        }
        if (HanPattern.matches(token)) return hanTerms(token)
        return buildList {
            if (token.length > 1) add(token)
            HanPattern.findAll(token).forEach { addAll(hanTerms(it.value)) }
        }
    }

    private fun hanTerms(run: String): List<String> {
        if (run.length == 1) {
            return if (run.first() !in StopChars) listOf(run) else emptyList()
        }
        if (run.length == 2) return listOf(run)
        return buildList(run.length - 1) {
            for (index in 0..run.length - 2) add(run.substring(index, index + 2))
        }
    }

    private fun combinedTermCount(frequencies: Map<String, Int>): Int =
        frequencies.values.sum().coerceAtLeast(1)

    private fun snippetOf(text: String, query: QuerySpec): String {
        val flat = text.replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
        if (flat.isEmpty()) return ""
        var index = flat.indexOf(query.raw, ignoreCase = true)
        if (index < 0) {
            query.terms.sortedByDescending { it.length }.forEach { term ->
                if (index >= 0) return@forEach
                index = flat.indexOf(term, ignoreCase = true)
            }
        }
        if (index < 0) return flat.take(SNIPPET_FALLBACK)
        val start = (index - SNIPPET_BEFORE).coerceAtLeast(0)
        val end = (index + query.raw.length + SNIPPET_AFTER).coerceAtMost(flat.length)
        return buildString {
            if (start > 0) append('…')
            append(flat.substring(start, end))
            if (end < flat.length) append('…')
        }
    }

    private const val BM25_K1 = 1.35
    private const val BM25_B = 0.72
    private const val MIN_COVERAGE = 0.45
    private const val TITLE_WEIGHT = 4.2
    private const val USER_WEIGHT = 1.75
    private const val ASSISTANT_WEIGHT = 1.0
    private const val REASONING_WEIGHT = 0.55
    private const val ATTACHMENT_WEIGHT = 1.35
    private const val SOURCE_WEIGHT = 0.65
    private const val PHRASE_BOOST = 8.0
    private const val COVERAGE_WEIGHT = 2.2
    private const val PIN_WEIGHT = 0.2
    private const val RECENCY_WEIGHT = 0.35
    private const val RECENCY_HALF_LIFE_DAYS = 30.0
    private const val SECONDARY_FIELD_WEIGHT = 0.14
    private const val SNIPPET_BEFORE = 32
    private const val SNIPPET_AFTER = 54
    private const val SNIPPET_FALLBACK = 90
    private const val MILLIS_PER_DAY = 24L * 60L * 60L * 1000L
}
