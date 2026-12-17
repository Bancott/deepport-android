package io.github.bancott.deepport.ui.share

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.BackgroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import io.github.bancott.deepport.R
import io.github.bancott.deepport.data.SettingsStore
import java.io.File
import java.io.FileOutputStream

/** 一条要画进分享卡片的消息。 */
data class ShareMessage(val fromUser: Boolean, val text: String)

/**
 * 分享图片卡片：把整段对话渲染成 1080 宽的 PNG（深色底 + 鲸鱼标 + 标题 + 多轮消息 + 免责声明）。
 * 纯 Canvas 绘制，不依赖 WebView；生成到 cache/share 供 FileProvider 分享或保存到相册。
 */
object ShareCard {

    private const val WIDTH = 1080
    private const val PAD = 64f
    private const val PAGE_MAX = 12000
    private const val HEADER_HEIGHT = 104f
    private const val FOOTER_HEIGHT = 96f

    /** 渲染整段对话；超长对话按页拆成多张图。 */
    fun render(context: Context, title: String, messages: List<ShareMessage>): List<File>? = runCatching {
        val settings = SettingsStore.get(context)
        val systemScale = context.resources.configuration.fontScale
        val scale = (if (settings.fontScale > 0f) settings.fontScale else systemScale)
            .coerceIn(0.8f, 1.5f)
        val customTypeface = settings.fontPath
            .takeIf { it.isNotBlank() }
            ?.let { runCatching { Typeface.createFromFile(it) }.getOrNull() }
            ?: Typeface.DEFAULT

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#9AA0A6")
            textSize = 30f * scale
            typeface = customTypeface
        }
        val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#8C9094")
            textSize = 25f * scale
            typeface = Typeface.create(customTypeface, Typeface.BOLD)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 36f * scale
            typeface = customTypeface
        }
        val brandPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 34f * scale
            typeface = Typeface.create(customTypeface, Typeface.BOLD)
        }
        val hintPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#8C9094")
            textSize = 24f * scale
            typeface = customTypeface
        }

        val contentWidth = (WIDTH - PAD * 2).toInt()
        val titleLayout = buildLayout(
            title.ifBlank { "DeepSeek 对话" },
            titlePaint,
            contentWidth,
            maxLines = 2,
            ellipsize = true,
        )

        val blocks = ArrayList<Block>()
        messages.forEach { message ->
            if (message.text.isBlank()) return@forEach
            val label = if (message.fromUser) "我" else "DeepSeek"
            blocks += Block(label, buildLayout(label, labelPaint, contentWidth, 1), isLabel = true)
            val body = markdown(message.text, bodyPaint, customTypeface)
            blocks += Block("", buildLayout(body, bodyPaint, contentWidth, Int.MAX_VALUE), isLabel = false)
        }
        if (blocks.isEmpty()) return null

        val footer = buildLayout(
            "内容由 AI 生成，仅供参考",
            hintPaint,
            contentWidth,
            maxLines = 2,
            ellipsize = true,
        )

        val pages = paginate(blocks, contentWidth, bodyPaint, footer.height)
        if (pages.isEmpty()) return null

        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        dir.listFiles()?.forEach { if (it.isFile) it.delete() }
        val files = ArrayList<File>()

        pages.forEachIndexed { pageIndex, page ->
            val contentHeight = page.sumOf { it.layout.height.toDouble() + it.spacingAfter }.toFloat()
            val header = if (pageIndex == 0) HEADER_HEIGHT + titleLayout.height + 28f else 24f
            val height = (PAD + header + contentHeight + 24f + 2f + 32f + footer.height + PAD)
                .toInt().coerceAtLeast(640)

            val bitmap = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawPaint(
                Paint().apply {
                    shader = LinearGradient(
                        0f, 0f, 0f, height.toFloat(),
                        intArrayOf(
                            Color.parseColor("#1B2440"),
                            Color.parseColor("#0F0F0F"),
                            Color.parseColor("#0F0F0F"),
                        ),
                        floatArrayOf(0f, 0.35f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                },
            )

            if (pageIndex == 0) {
                ResourcesCompat.getDrawable(context.resources, R.drawable.ic_deepseek_whale, context.theme)
                    ?.mutate()
                    ?.apply {
                        setBounds(0, 0, 72, 72)
                        setTint(Color.WHITE)
                    }
                    ?.let { logo ->
                        canvas.save()
                        canvas.translate(PAD, PAD)
                        logo.draw(canvas)
                        canvas.restore()
                    }
                canvas.drawText("DeepSeek", PAD + 96f, PAD + 52f, brandPaint)

                var y = PAD + HEADER_HEIGHT
                canvas.save()
                canvas.translate(PAD, y)
                titleLayout.draw(canvas)
                canvas.restore()
                y += titleLayout.height + 28f
                drawBlocks(canvas, page, PAD, y)
            } else {
                drawBlocks(canvas, page, PAD, PAD + 24f)
            }

            // 分隔线 + 免责声明
            var y = height - PAD - footer.height - 32f - 2f
            canvas.drawRect(
                PAD, y, WIDTH - PAD, y + 2f,
                Paint().apply { color = Color.parseColor("#2A2A2A") },
            )
            y += 32f
            canvas.save()
            canvas.translate(PAD, y)
            footer.draw(canvas)
            canvas.restore()

            val file = File(dir, "deepseek-share-${System.currentTimeMillis()}-${pageIndex + 1}.png")
            FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            files += file
        }
        files
    }.getOrNull()

    private class Block(
        val label: String,
        val layout: StaticLayout,
        val isLabel: Boolean = false,
    ) {
        val spacingAfter: Float = if (isLabel) 6f else 28f
    }

    private fun drawBlocks(canvas: Canvas, page: List<Block>, left: Float, top: Float) {
        var y = top
        page.forEach { block ->
            canvas.save()
            canvas.translate(left, y)
            block.layout.draw(canvas)
            canvas.restore()
            y += block.layout.height + block.spacingAfter
        }
    }

    /** 按页拆分；单块过高时按行拆成多块，保证任何页都不超过 PAGE_MAX。 */
    private fun paginate(
        blocks: List<Block>,
        width: Int,
        bodyPaint: TextPaint,
        footerHeight: Int,
    ): List<List<Block>> {
        val pages = ArrayList<List<Block>>()
        var current = ArrayList<Block>()
        var used = 0f
        val limit = PAGE_MAX - PAD * 2 - HEADER_HEIGHT - FOOTER_HEIGHT - 80f

        fun flush() {
            if (current.isNotEmpty()) {
                pages += current
                current = ArrayList()
                used = 0f
            }
        }

        blocks.forEach { block ->
            var pending = block
            while (true) {
                val need = pending.layout.height + pending.spacingAfter
                if (used + need <= limit || (current.isEmpty() && !pending.isLabel)) {
                    if (used + need > limit && current.isEmpty()) {
                        // 单块超过整页：按行切
                        val text = pending.layout.text
                        val maxH = limit.toInt()
                        var start = 0
                        while (start < text.length) {
                            var end = start + 1
                            var lastFit = start + 1
                            while (end <= text.length) {
                                val sub = text.subSequence(start, end)
                                val h = buildLayout(sub, bodyPaint, width, Int.MAX_VALUE).height
                                if (h <= maxH) {
                                    lastFit = end
                                } else {
                                    break
                                }
                                end += maxOf(1, (end - start) / 2)
                            }
                            val chunk = text.subSequence(start, lastFit)
                            current += Block("", buildLayout(chunk, bodyPaint, width, Int.MAX_VALUE))
                            used += current.last().layout.height + current.last().spacingAfter
                            start = lastFit
                            if (start < text.length) flush()
                        }
                        pending = Block("", buildLayout("", bodyPaint, width, 1))
                    } else {
                        current += pending
                        used += need
                    }
                } else {
                    flush()
                    continue
                }
                return@forEach
            }
        }
        flush()
        return pages
    }

    /** Markdown → Spannable：标题加粗放大、列表变 •、去掉 `**`/`-` 等标记，文本按预览样式绘制。 */
    private fun markdown(text: String, paint: TextPaint, typeface: Typeface): CharSequence {
        val sb = SpannableStringBuilder()
        var inCode = false
        val lines = text.replace("\r\n", "\n").split("\n")
        lines.forEachIndexed { index, raw ->
            val trimmed = raw.trim()
            if (trimmed.startsWith("```")) {
                inCode = !inCode
                return@forEachIndexed
            }
            if (inCode) {
                val start = sb.length
                sb.append(raw)
                sb.setSpan(TypefaceSpan("monospace"), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(BackgroundColorSpan(Color.parseColor("#1A1A1A")), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            } else {
                var line = raw
                var prefix = ""
                val heading = Regex("^(#{1,6})\\s+").find(line)
                if (heading != null) {
                    line = line.substring(heading.range.last + 1)
                    val start = sb.length
                    appendInline(sb, line, typeface)
                    sb.setSpan(StyleSpan(Typeface.BOLD), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(
                        RelativeSizeSpan(if (heading.groupValues[1].length <= 2) 1.28f else 1.14f),
                        start,
                        sb.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                } else {
                    val bullet = Regex("^(\\s*)[-*+]\\s+").find(line)
                    val ordered = Regex("^(\\s*)(\\d+)[.)]\\s+").find(line)
                    val quote = Regex("^>\\s?").find(line)
                    when {
                        bullet != null -> {
                            prefix = bullet.groupValues[1] + "• "
                            line = line.substring(bullet.range.last + 1)
                        }
                        ordered != null -> {
                            prefix = ordered.groupValues[1] + ordered.groupValues[2] + ". "
                            line = line.substring(ordered.range.last + 1)
                        }
                        quote != null -> {
                            prefix = "│ "
                            line = line.substring(quote.range.last + 1)
                        }
                    }
                    sb.append(prefix)
                    appendInline(sb, line, typeface)
                }
            }
            if (index != lines.lastIndex) sb.append("\n")
        }
        return sb
    }

    private val inlineRegex = Regex(
        "(`[^`]+`)|(\\*\\*[^*]+\\*\\*)|(__[^_]+__)|(\\*[^*]+\\*)|(_[^_]+_)|(~~[^~]+~~)|(!?\\[[^\\]]*]\\([^)]*\\))",
    )

    private fun appendInline(sb: SpannableStringBuilder, text: String, typeface: Typeface) {
        var last = 0
        inlineRegex.findAll(text).forEach { match ->
            if (match.range.first > last) sb.append(text.substring(last, match.range.first))
            val token = match.value
            val start = sb.length
            when {
                token.startsWith("`") -> {
                    sb.append(token.substring(1, token.length - 1))
                    sb.setSpan(TypefaceSpan("monospace"), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(BackgroundColorSpan(Color.parseColor("#1A1A1A")), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                token.startsWith("**") || token.startsWith("__") -> {
                    sb.append(token.substring(2, token.length - 2))
                    sb.setSpan(StyleSpan(Typeface.BOLD), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                token.startsWith("~~") -> {
                    sb.append(token.substring(2, token.length - 2))
                    sb.setSpan(
                        android.text.style.StrikethroughSpan(),
                        start,
                        sb.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                }
                token.startsWith("*") || token.startsWith("_") -> {
                    sb.append(token.substring(1, token.length - 1))
                    sb.setSpan(StyleSpan(Typeface.ITALIC), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                token.startsWith("[") || token.startsWith("![") -> {
                    val label = token.substringAfter("[").substringBefore("]")
                    sb.append(label)
                }
            }
            last = match.range.last + 1
        }
        if (last < text.length) sb.append(text.substring(last))
    }

    private fun buildLayout(
        text: CharSequence,
        paint: TextPaint,
        width: Int,
        maxLines: Int,
        ellipsize: Boolean = false,
    ): StaticLayout = StaticLayout.Builder
        .obtain(text, 0, text.length, paint, width)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setLineSpacing(0f, 1.35f)
        .setIncludePad(false)
        .setMaxLines(maxLines)
        .setEllipsize(if (ellipsize) TextUtils.TruncateAt.END else null)
        .build()

    /** 分享多张图；单张走 ACTION_SEND，多张走 ACTION_SEND_MULTIPLE。返回是否成功拉起选择器。 */
    fun share(context: Context, files: List<File>): Boolean {
        if (files.isEmpty()) return false
        val uris = files.mapNotNull {
            runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it)
            }.getOrNull()
        }
        if (uris.isEmpty()) return false
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uris.first())
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "image/png"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList<Uri>(uris))
            }
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(Intent.createChooser(intent, "分享"))
            true
        }.getOrDefault(false)
    }

    /** 保存到相册，返回成功张数。 */
    fun saveToGallery(context: Context, files: List<File>): Int {
        var saved = 0
        files.forEach { file ->
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, file.name)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/DeepPort")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: return@runCatching
                    resolver.openOutputStream(uri)?.use { out ->
                        file.inputStream().use { it.copyTo(out) }
                    }
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    saved++
                } else {
                    val dir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                        "DeepPort",
                    ).apply { mkdirs() }
                    val dst = File(dir, file.name)
                    file.copyTo(dst, overwrite = true)
                    android.media.MediaScannerConnection.scanFile(
                        context,
                        arrayOf(dst.absolutePath),
                        arrayOf("image/png"),
                        null,
                    )
                    saved++
                }
            }
        }
        return saved
    }
}
