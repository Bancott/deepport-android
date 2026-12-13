package io.github.bancott.deepport.ui.theme

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import io.github.bancott.deepport.R
import java.io.File

/**
 * 字体来源。
 *
 * - [serifBold]：内置思源宋体（子集，GB2312 常用字，约 2.6MB），只用于空态问候；
 * - [custom]：用户从「设置 → 字体」导入的 ttf/otf，全局生效，文件不存在就退回系统默认。
 */
object DsFonts {

    /** 内置思源宋体 Bold（问候语专用，不跟随自定义字体） */
    val serifBold: FontFamily = FontFamily(
        Font(R.font.source_han_serif_bold, FontWeight.Bold),
    )

    /** 自定义字体：路径失效、文件被删或解析失败时返回 null，界面自动退回系统字体 */
    fun custom(path: String?): FontFamily? {
        if (path.isNullOrBlank()) return null
        val file = runCatching { File(path) }.getOrNull() ?: return null
        if (!file.isFile || file.length() == 0L) return null
        return runCatching {
            FontFamily(Font(file, FontWeight.Normal, FontStyle.Normal))
        }.getOrNull()
    }

    /** 内置思源宋体在私有目录里的落盘名：选中后网页侧也走同一个文件 */
    const val BUILTIN_FILE = "builtin_serif.otf"

    /**
     * 把内置思源宋体释放到私有目录并返回路径。
     * 网页的 @font-face 只能读文件 URL，所以内置字体也要落一份盘。
     */
    fun materializeBuiltin(context: android.content.Context): String? = runCatching {
        val dir = File(context.filesDir, "fonts").apply { mkdirs() }
        val dest = File(dir, BUILTIN_FILE)
        if (!dest.isFile || dest.length() == 0L) {
            context.resources.openRawResource(R.font.source_han_serif_bold).use { input ->
                dest.outputStream().use { out -> input.copyTo(out) }
            }
        }
        dest.absolutePath
    }.getOrNull()

    /** 设置页显示的字体名：内置字体另外给中文名，其余取文件名 */
    fun displayName(path: String?): String {
        if (path.isNullOrBlank()) return "系统默认"
        val name = File(path).nameWithoutExtension
        if (name == File(BUILTIN_FILE).nameWithoutExtension) return "思源宋体"
        return name.ifBlank { "自定义字体" }
    }

    /** 当前选的是不是内置思源宋体 */
    fun isBuiltin(path: String?): Boolean =
        !path.isNullOrBlank() && File(path).name == BUILTIN_FILE
}
