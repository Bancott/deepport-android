package io.github.bancott.deepport.data

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import java.util.Locale

/**
 * 应用内语言的唯一映射入口。界面选择、持久化与 Context 包装都使用同一组标签，
 * 避免 `en-US` / `en_GB` 这类别名被静默忽略后仍回退到系统语言。
 */
object AppLocale {
    const val SYSTEM = "system"
    const val SIMPLIFIED_CHINESE = "zh-CN"
    const val TRADITIONAL_CHINESE = "zh-TW"
    const val ENGLISH = "en"
    const val JAPANESE = "ja"
    const val KOREAN = "ko"

    val supportedTags = setOf(
        SYSTEM,
        SIMPLIFIED_CHINESE,
        TRADITIONAL_CHINESE,
        ENGLISH,
        JAPANESE,
        KOREAN,
    )

    fun normalizeTag(value: String?): String {
        val tag = value.orEmpty().trim().replace('_', '-').lowercase(Locale.ROOT)
        return when {
            tag.isBlank() || tag == SYSTEM -> SYSTEM
            tag == "zh-cn" || tag == "zh-hans" || tag == "zh-hans-cn" -> SIMPLIFIED_CHINESE
            tag == "zh-tw" || tag == "zh-hk" || tag == "zh-hant" || tag.startsWith("zh-hant-") ->
                TRADITIONAL_CHINESE
            tag == "en" || tag.startsWith("en-") -> ENGLISH
            tag == "ja" || tag.startsWith("ja-") -> JAPANESE
            tag == "ko" || tag.startsWith("ko-") -> KOREAN
            else -> SYSTEM
        }
    }

    fun localeForTag(value: String): Locale? {
        val tag = normalizeTag(value)
        if (tag == SYSTEM) return null
        return Locale.forLanguageTag(tag)
    }

    /**
     * 用应用选择的语言包装 Activity Context。同时同步进程默认 Locale，
     * 让日期、数字格式和 WebView 等读取 `Locale.getDefault()` 的组件保持一致。
     */
    fun wrapContext(base: Context, value: String): Context {
        val configuration = Configuration(base.resources.configuration)
        val systemLocale = configuration.locales.takeIf { it.size() > 0 }?.get(0) ?: Locale.getDefault()
        val locale = localeForTag(value) ?: systemLocale
        Locale.setDefault(locale)
        if (normalizeTag(value) == SYSTEM) return base

        configuration.setLocale(locale)
        configuration.setLocales(LocaleList(locale))
        configuration.setLayoutDirection(locale)
        return base.createConfigurationContext(configuration)
    }
}
