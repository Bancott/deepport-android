package io.github.bancott.deepport.ui.common

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.bancott.deepport.R
import io.github.bancott.deepport.ui.theme.DsTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** 头像只按 URL 保留最近 12 张，避免设置页和抽屉重复下载或无限占用内存。 */
private val AvatarCache = object : LruCache<String, ImageBitmap>(12) {
    override fun sizeOf(key: String, value: ImageBitmap): Int = 1
}

@Composable
fun UserAvatar(
    userName: String,
    avatarUrl: String,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val colors = DsTheme.colors
    val loggedIn = userName.isNotBlank() || avatarUrl.isNotBlank()
    val bitmap = rememberAvatar(avatarUrl)
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(if (loggedIn) colors.surface3 else colors.outline.copy(alpha = 0.5f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_deepseek_whale),
            contentDescription = null,
            tint = if (loggedIn) colors.primary else colors.textTertiary,
            modifier = Modifier.size(size * 0.56f),
        )
        bitmap?.let {
            Image(
                bitmap = it,
                contentDescription = if (userName.isBlank()) "用户头像" else "$userName 的头像",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape),
            )
        }
    }
}

@Composable
private fun rememberAvatar(url: String): ImageBitmap? {
    val normalized = url.trim().let { if (it.startsWith("//")) "https:$it" else it }
    var bitmap by remember(normalized) { mutableStateOf(AvatarCache.get(normalized)) }
    LaunchedEffect(normalized) {
        if (normalized.isBlank() || bitmap != null) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val connection = URL(normalized).openConnection() as HttpURLConnection
                try {
                    connection.connectTimeout = 4000
                    connection.readTimeout = 4000
                    BitmapFactory.decodeStream(connection.inputStream)?.asImageBitmap()
                } finally {
                    connection.disconnect()
                }
            }.getOrNull()
        }
        if (loaded != null) {
            AvatarCache.put(normalized, loaded)
            bitmap = loaded
        }
    }
    return bitmap
}
