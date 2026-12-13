package io.github.bancott.deepport.ui.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.bancott.deepport.data.dsh.remote.DshSessionMonitor
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme
import org.json.JSONArray
import org.json.JSONObject

/** DSH 需求选择器：一题一屏，支持选项选择 / 跳过 / 提交。 */
@Composable
fun DshQuestionDialog(
    question: DshSessionMonitor.Question,
    onAnswer: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = DsTheme.colors
    // 不 remember raw：同一 rpcId 的内容若被服务端更新，也要立刻反映到界面上
    val questions = question.raw
    var index by remember(question.rpcId) { mutableStateOf(0) }
    var selections by remember(question.rpcId) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var busy by remember(question.rpcId) { mutableStateOf(false) }

    val total = questions.length()
    val current = questions.optJSONObject(index)
    val prompt = current?.let {
        it.optString("question").ifBlank { it.optString("prompt") }.ifBlank { it.optString("text") }
    }.orEmpty()
    val options = current?.optJSONArray("options") ?: JSONArray()
    val currentId = current?.optString("id").orEmpty()
    val selectedId = selections[currentId]

    fun submit() {
        if (busy) return
        busy = true
        onAnswer(buildAnswer(questions, selections))
    }

    DshDialogScaffold(
        title = "确认需求",
        trailing = if (total > 0) "${index + 1}/$total" else null,
        onClose = { if (!busy) onDismiss() },
        footer = {
            DshDialogButton(text = "跳过", enabled = !busy) {
                if (!busy) {
                    busy = true
                    onAnswer("{\"answers\":[]}")
                }
            }
            val last = index >= total - 1
            DshDialogButton(
                text = when {
                    busy -> "提交中…"
                    last -> "提交"
                    else -> "下一题"
                },
                primary = true,
                enabled = !busy && (last || selectedId != null),
            ) {
                if (busy) return@DshDialogButton
                if (!last) {
                    index += 1
                } else {
                    submit()
                }
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 340.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            if (prompt.isNotBlank()) {
                Text(
                    text = prompt,
                    style = DsText.body.copy(fontSize = 15.sp),
                    color = colors.textPrimary,
                )
                Spacer(Modifier.height(10.dp))
            }
            for (i in 0 until options.length()) {
                val option = options.optJSONObject(i) ?: continue
                val id = option.optString("id")
                val label = option.optString("label").ifBlank { option.optString("title") }
                DshOptionRow(
                    label = label,
                    selected = selectedId == id,
                    enabled = !busy,
                ) {
                    selections = selections.toMutableMap().apply { put(currentId, id) }
                }
            }
        }
    }
}

private fun buildAnswer(
    questions: JSONArray,
    selections: Map<String, String>,
): String {
    val answers = JSONArray()
    for (i in 0 until questions.length()) {
        val q = questions.optJSONObject(i) ?: continue
        val id = q.optString("id")
        val selected = selections[id] ?: continue
        answers.put(
            JSONObject()
                .put("id", id)
                .put("selected", JSONArray().put(selected)),
        )
    }
    return JSONObject().put("answers", answers).toString()
}
