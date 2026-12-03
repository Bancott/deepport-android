package io.github.bancott.deepport.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.bancott.deepport.data.dsh.remote.DshSessionMonitor
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme
import org.json.JSONArray
import org.json.JSONObject

/** DSH 需求选择器：一题一屏，支持选项选择/跳过/提交。 */
@Composable
fun DshQuestionDialog(
    question: DshSessionMonitor.Question,
    onAnswer: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = DsTheme.colors
    val questions = remember(question.rpcId) { question.raw }
    var index by remember(question.rpcId) { mutableStateOf(0) }
    val selections = remember(question.rpcId) { mutableStateOf<MutableMap<String, String?>>(mutableMapOf()) }

    val current = questions.optJSONObject(index)
    val prompt = current?.let {
        it.optString("question").ifBlank { it.optString("prompt") }.ifBlank { it.optString("text") }
    }.orEmpty()
    val options = current?.optJSONArray("options") ?: JSONArray()

    AlertDialog(
        onDismissRequest = {},
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("确认需求", color = colors.textPrimary, modifier = Modifier.weight(1f))
                Text(
                    text = "${index + 1}/${questions.length()}",
                    style = DsText.caption,
                    color = colors.textSecondary,
                )
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = onDismiss) { Text("×") }
            }
        },
        text = {
            Column {
                Text(prompt, style = DsText.body.copy(fontSize = 15.sp), color = colors.textPrimary)
                Spacer(Modifier.height(12.dp))
                LazyColumn(Modifier.height(280.dp)) {
                    itemsIndexed((0 until options.length()).toList()) { _, i ->
                        val option = options.optJSONObject(i) ?: return@itemsIndexed
                        val id = option.optString("id")
                        val label = option.optString("label").ifBlank { option.optString("title") }
                        val selected = selections.value[current?.optString("id")] == id
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selections.value[current?.optString("id").orEmpty()] = id
                                    selections.value = selections.value.toMutableMap()
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (selected) "●" else "○",
                                color = if (selected) colors.primary else colors.textSecondary,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(label, style = DsText.body.copy(fontSize = 15.sp), color = colors.textPrimary)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (index < questions.length() - 1) {
                    index += 1
                } else {
                    onAnswer(buildAnswer(questions, selections.value))
                }
            }) { Text(if (index < questions.length() - 1) "下一题" else "提交") }
        },
        dismissButton = {
            TextButton(onClick = { onAnswer("{\"answers\":[]}") }) { Text("跳过") }
        },
    )
}

private fun buildAnswer(
    questions: JSONArray,
    selections: MutableMap<String, String?>,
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
