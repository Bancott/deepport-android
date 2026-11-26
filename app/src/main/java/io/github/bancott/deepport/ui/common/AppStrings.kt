package io.github.bancott.deepport.ui.common

import android.content.Context
import android.icu.text.Transliterator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import org.json.JSONObject
import java.util.Locale

class AppStrings internal constructor(
    val languageTag: String,
    private val official: Map<String, String>,
    private val overrides: Map<String, String>,
) {
    fun translate(source: String): String {
        if (languageTag == SIMPLIFIED_CHINESE || source.isBlank()) return source
        overrides[source]?.let { return it }
        official[source]?.let { return it }
        patternTranslation(source)?.let { return it }
        if (languageTag == TRADITIONAL_CHINESE) {
            return runCatching {
                Transliterator.getInstance("Hans-Hant").transliterate(source)
            }.getOrDefault(source)
        }
        return source
    }

    private fun patternTranslation(source: String): String? {
        val versionPrefix = "版本 "
        if (source.startsWith(versionPrefix)) {
            val value = source.removePrefix(versionPrefix)
            return when (languageTag) {
                ENGLISH -> "Version $value"
                TRADITIONAL_CHINESE -> "版本 $value"
                JAPANESE -> "バージョン $value"
                KOREAN -> "버전 $value"
                else -> source
            }
        }
        if (source.startsWith("发现新版本 v")) {
            val value = source.removePrefix("发现新版本 v")
            return when (languageTag) {
                ENGLISH -> "New version v$value"
                TRADITIONAL_CHINESE -> "發現新版本 v$value"
                JAPANESE -> "新しいバージョン v$value"
                KOREAN -> "새 버전 v$value"
                else -> source
            }
        }
        Regex("^(\\d+) 条结果$").matchEntire(source)?.let { match ->
            val count = match.groupValues[1]
            return when (languageTag) {
                ENGLISH -> if (count == "1") "1 result" else "$count results"
                TRADITIONAL_CHINESE -> "$count 筆結果"
                JAPANESE -> "$count 件"
                KOREAN -> "${count}개 결과"
                else -> source
            }
        }
        Regex("^用时 (\\d+) 秒$").matchEntire(source)?.let { match ->
            val seconds = match.groupValues[1]
            return when (languageTag) {
                ENGLISH -> "Took ${seconds}s"
                TRADITIONAL_CHINESE -> "用時 $seconds 秒"
                JAPANESE -> "${seconds}秒"
                KOREAN -> "${seconds}초 소요"
                else -> source
            }
        }
        return null
    }

    companion object {
        const val SYSTEM = "system"
        const val SIMPLIFIED_CHINESE = "zh-CN"
        const val TRADITIONAL_CHINESE = "zh-TW"
        const val ENGLISH = "en"
        const val JAPANESE = "ja"
        const val KOREAN = "ko"

        @Volatile
        private var cached: AppStrings? = null

        fun resolveTag(selected: String): String {
            if (selected != SYSTEM) return selected
            val locale = Locale.getDefault()
            return when {
                locale.language == "zh" && locale.country == "TW" -> TRADITIONAL_CHINESE
                locale.language == "zh" -> SIMPLIFIED_CHINESE
                locale.language == "ja" -> JAPANESE
                locale.language == "ko" -> KOREAN
                locale.language == "en" -> ENGLISH
                else -> SIMPLIFIED_CHINESE
            }
        }

        fun load(context: Context, selected: String): AppStrings {
            val tag = resolveTag(selected)
            cached?.takeIf { it.languageTag == tag }?.let { return it }
            val app = context.applicationContext
            val official = readLanguageMap(app, "app_strings_official.json", tag)
            val overrides = readLanguageMap(app, "app_strings_overrides.json", tag)
            return AppStrings(tag, official, overrides).also { cached = it }
        }

        private fun readLanguageMap(context: Context, asset: String, language: String): Map<String, String> {
            if (language == SIMPLIFIED_CHINESE) return emptyMap()
            return runCatching {
                val json = JSONObject(context.assets.open(asset).bufferedReader().use { it.readText() })
                val languageObject = json.optJSONObject(language) ?: return emptyMap()
                buildMap {
                    languageObject.keys().forEach { key ->
                        put(key, languageObject.optString(key))
                    }
                }
            }.getOrDefault(emptyMap())
        }
    }
}

val LocalAppStrings = staticCompositionLocalOf {
    AppStrings(AppStrings.SIMPLIFIED_CHINESE, emptyMap(), emptyMap())
}

/** 全局 Compose 文本入口：保留 Material 参数，同时只翻译字符串正文。 */
@Composable
fun AppText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalTextStyle.current,
) {
    MaterialText(
        text = LocalAppStrings.current.translate(text),
        modifier = modifier,
        color = color,
        fontSize = fontSize,
        fontStyle = fontStyle,
        fontWeight = fontWeight,
        fontFamily = fontFamily,
        letterSpacing = letterSpacing,
        textDecoration = textDecoration,
        textAlign = textAlign,
        lineHeight = lineHeight,
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
        minLines = minLines,
        onTextLayout = onTextLayout ?: {},
        style = style,
    )
}

@Composable
fun AppText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalTextStyle.current,
) {
    MaterialText(
        text = text,
        modifier = modifier,
        color = color,
        fontSize = fontSize,
        fontStyle = fontStyle,
        fontWeight = fontWeight,
        fontFamily = fontFamily,
        letterSpacing = letterSpacing,
        textDecoration = textDecoration,
        textAlign = textAlign,
        lineHeight = lineHeight,
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
        minLines = minLines,
        onTextLayout = onTextLayout ?: {},
        style = style,
    )
}
