package io.github.bancott.deepport.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val Sans = FontFamily.Default

/** 映射到 Material3 的槽位，保证 M3 组件（Switch/Slider/Dialog）风格一致 */
val DsTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 30.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 17.sp,
        lineHeight = 24.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 24.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 17.sp,
        lineHeight = 28.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 24.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 11.5.sp,
        lineHeight = 14.sp,
    ),
)

/**
 * 设计 Token 的正文字号表。页面里只用这里的样式，不写裸 fontSize。
 *
 * 字体族由 `LocalDsTextStyles` 注入：用户在「设置 → 字体」里导入自定义字体后，
 * 整棵树换成对应 FontFamily；未设置时用系统默认。
 */
data class DsTextStyles(
    val display: TextStyle,
    val titleBar: TextStyle,
    val h1: TextStyle,
    val h2: TextStyle,
    val body: TextStyle,
    val bodyTight: TextStyle,
    val label: TextStyle,
    val caption: TextStyle,
    val meta: TextStyle,
    val button: TextStyle,
)

fun dsTextStyles(
    family: androidx.compose.ui.text.font.FontFamily,
    bold: Boolean = false,
): DsTextStyles {
    // 全局加粗只影响正文字重；标题/按钮本来就有自己的权重，不跟着变
    val bodyWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal
    return DsTextStyles(
    /** 空态问候 */
    display = TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 28.sp),
    /** 顶栏标题 */
    titleBar = TextStyle(fontFamily = family, fontWeight = FontWeight.Medium, fontSize = 17.sp, lineHeight = 24.sp),
    /** Markdown 一、二级标题 */
    h1 = TextStyle(fontFamily = family, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 30.sp),
    /** Markdown 三级标题 */
    h2 = TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 28.sp),
    /** Markdown 正文 */
    body = TextStyle(fontFamily = family, fontWeight = bodyWeight, fontSize = 17.sp, lineHeight = 28.sp),
    /** 气泡 / 推理正文 */
    bodyTight = TextStyle(fontFamily = family, fontWeight = bodyWeight, fontSize = 17.sp, lineHeight = 26.sp),
    /** 设置行、抽屉行 */
    label = TextStyle(fontFamily = family, fontWeight = bodyWeight, fontSize = 17.sp, lineHeight = 24.sp),
    /** 说明文字、免责声明 */
    caption = TextStyle(fontFamily = family, fontWeight = bodyWeight, fontSize = 14.sp, lineHeight = 20.sp),
    /** token 用量 */
    meta = TextStyle(fontFamily = family, fontWeight = bodyWeight, fontSize = 11.5.sp, lineHeight = 14.sp),
    /** 主按钮 */
    button = TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 24.sp),
    )
}

val LocalDsTextStyles = androidx.compose.runtime.staticCompositionLocalOf {
    dsTextStyles(androidx.compose.ui.text.font.FontFamily.Default)
}

object DsText {
    val display: TextStyle
        @androidx.compose.runtime.Composable
        @androidx.compose.runtime.ReadOnlyComposable
        get() = LocalDsTextStyles.current.display

    val titleBar: TextStyle
        @androidx.compose.runtime.Composable
        @androidx.compose.runtime.ReadOnlyComposable
        get() = LocalDsTextStyles.current.titleBar

    val h1: TextStyle
        @androidx.compose.runtime.Composable
        @androidx.compose.runtime.ReadOnlyComposable
        get() = LocalDsTextStyles.current.h1

    val h2: TextStyle
        @androidx.compose.runtime.Composable
        @androidx.compose.runtime.ReadOnlyComposable
        get() = LocalDsTextStyles.current.h2

    val body: TextStyle
        @androidx.compose.runtime.Composable
        @androidx.compose.runtime.ReadOnlyComposable
        get() = LocalDsTextStyles.current.body

    val bodyTight: TextStyle
        @androidx.compose.runtime.Composable
        @androidx.compose.runtime.ReadOnlyComposable
        get() = LocalDsTextStyles.current.bodyTight

    val label: TextStyle
        @androidx.compose.runtime.Composable
        @androidx.compose.runtime.ReadOnlyComposable
        get() = LocalDsTextStyles.current.label

    val caption: TextStyle
        @androidx.compose.runtime.Composable
        @androidx.compose.runtime.ReadOnlyComposable
        get() = LocalDsTextStyles.current.caption

    val meta: TextStyle
        @androidx.compose.runtime.Composable
        @androidx.compose.runtime.ReadOnlyComposable
        get() = LocalDsTextStyles.current.meta

    val button: TextStyle
        @androidx.compose.runtime.Composable
        @androidx.compose.runtime.ReadOnlyComposable
        get() = LocalDsTextStyles.current.button
}

