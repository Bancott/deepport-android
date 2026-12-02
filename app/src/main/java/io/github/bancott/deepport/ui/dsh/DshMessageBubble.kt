package io.github.bancott.deepport.ui.dsh

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.bancott.deepport.data.dsh.remote.DshRepository
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DshMessageBubble(message: DshRepository.Message) {
    val colors = DsTheme.colors
    val context = LocalContext.current
    val isUser = message.role == "user"
    var thinkingOpen by remember { mutableStateOf(false) }

    fun copy() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("message", message.text))
        Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = if (isUser) 48.dp else 0.dp, end = if (isUser) 0.dp else 48.dp),
    ) {
        if (!isUser && message.thinking.isNotBlank()) {
            Row(
                Modifier
                    .padding(bottom = 4.dp)
                    .background(colors.surface2, RoundedCornerShape(10.dp))
                    .combinedClickable(onClick = { thinkingOpen = !thinkingOpen }, onLongClick = {})
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(
                    text = (if (thinkingOpen) "▾ " else "▸ ") + "已思考",
                    style = DsText.caption.copy(fontSize = 12.sp),
                    color = colors.textSecondary,
                )
            }
            if (thinkingOpen) {
                Text(
                    text = message.thinking,
                    style = DsText.caption.copy(fontSize = 13.sp),
                    color = colors.textSecondary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surface2, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                )
                Spacer(Modifier.height(6.dp))
            }
        }
        if (isUser) {
            SelectionContainer {
                Text(
                    text = message.text,
                    style = DsText.body.copy(fontSize = 15.sp),
                    color = colors.textPrimary,
                    modifier = Modifier
                        .background(colors.primaryContainer, RoundedCornerShape(14.dp))
                        .combinedClickable(onClick = {}, onLongClick = { copy() })
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                )
            }
        } else {
            DshMarkdown(
                text = message.text,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surface1, RoundedCornerShape(14.dp))
                    .combinedClickable(onClick = {}, onLongClick = { copy() })
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            )
        }
    }
}
