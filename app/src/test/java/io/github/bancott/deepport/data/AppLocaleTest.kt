package io.github.bancott.deepport.data

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLocaleTest {
    @Test
    fun normalizesSupportedLanguageAliases() {
        assertEquals(AppLocale.SYSTEM, AppLocale.normalizeTag(null))
        assertEquals(AppLocale.SIMPLIFIED_CHINESE, AppLocale.normalizeTag("zh_CN"))
        assertEquals(AppLocale.SIMPLIFIED_CHINESE, AppLocale.normalizeTag("zh-Hans-CN"))
        assertEquals(AppLocale.TRADITIONAL_CHINESE, AppLocale.normalizeTag("zh_Hant_TW"))
        assertEquals(AppLocale.ENGLISH, AppLocale.normalizeTag("en-GB"))
        assertEquals(AppLocale.JAPANESE, AppLocale.normalizeTag("ja-JP"))
        assertEquals(AppLocale.KOREAN, AppLocale.normalizeTag("ko-KR"))
    }

    @Test
    fun unsupportedLanguageFallsBackToSystem() {
        assertEquals(AppLocale.SYSTEM, AppLocale.normalizeTag("fr-FR"))
        assertEquals(AppLocale.SYSTEM, AppLocale.normalizeTag("not-a-locale"))
    }
}
