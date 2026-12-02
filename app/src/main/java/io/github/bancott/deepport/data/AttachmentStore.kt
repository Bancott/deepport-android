package io.github.bancott.deepport.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import io.github.bancott.deepport.ui.chat.AttachmentUi
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/**
 * 附件仓库：把相册 / 文件 / 相机拿到的内容统一复制到 App 私有目录，
 * 这样重启后还能读到（content:// 授权会失效），也便于把本地路径落盘。
 *
 * 体积控制：
 * - 图片导入时立刻压到长边 2048、JPEG 85，只存这一份；
 * - 所有附件按内容 SHA-256 命名，同一文件重复导入只存一份。
 */
class AttachmentStore(context: Context) {

    private val app = context.applicationContext
    /** 文档类附件（需要长期保留） */
    private val dir: File = File(app.filesDir, "attachments").apply { mkdirs() }
    /** 图片展示副本（可被系统回收，缺失时界面显示占位） */
    private val imageCacheDir: File = File(app.cacheDir, "attachments").apply { mkdirs() }

    /** 从 content:// 或 file:// 导入 */
    fun importUri(uri: Uri): AttachmentUi? {
        val resolver = app.contentResolver
        val name = queryDisplayName(uri) ?: "附件"
        val mime = resolver.getType(uri).orEmpty()
        val temp = File(dir, "tmp-" + UUID.randomUUID().toString().take(8))
        return runCatching {
            val saved = resolver.openInputStream(uri)?.use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            } != null
            if (!saved) return null
            build(name = name, file = temp, mime = mime)
        }.getOrNull()
    }

    /** 导入 App 自己生成的文件（相机拍摄 / 录音） */
    fun importFile(file: File, name: String = file.name): AttachmentUi? {
        if (!file.exists()) return null
        val temp = File(dir, "tmp-" + UUID.randomUUID().toString().take(8))
        return runCatching {
            file.copyTo(temp, overwrite = true)
            build(name = name, file = temp, mime = null)
        }.getOrNull()
    }

    private fun pdfPages(file: File): Int = runCatching {
        android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            android.graphics.pdf.PdfRenderer(pfd).use { it.pageCount }
        }
    }.getOrDefault(0)

    fun delete(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching { File(path).delete() }
    }

    private fun build(name: String, file: File, mime: String?): AttachmentUi? {
        val isImage = when {
            !mime.isNullOrBlank() -> mime.startsWith("image/")
            else -> name.substringAfterLast('.', "").lowercase() in IMAGE_EXTENSIONS
        }
        val source = if (isImage) compressImage(file) else file
        val hash = sha256(source)
        val ext = when {
            isImage -> "jpg"
            else -> name.substringAfterLast('.', "").lowercase().take(8).ifBlank { "bin" }
        }
        val targetDir = if (isImage) imageCacheDir else dir
        val target = File(targetDir, "$hash.$ext")
        runCatching {
            if (target.exists()) {
                source.delete()
            } else if (!source.renameTo(target)) {
                source.copyTo(target, overwrite = true)
                source.delete()
            }
        }.onFailure {
            source.delete()
            return null
        }
        return AttachmentUi(
            id = "att-" + UUID.randomUUID().toString().take(8),
            displayName = name,
            isImage = isImage,
            path = target.absolutePath,
            sizeBytes = target.length(),
            pages = when {
                isImage -> 1
                name.substringAfterLast('.', "").lowercase() == "pdf" -> pdfPages(target)
                else -> 0
            },
        )
    }

    /** 压到长边 2048、JPEG 85；失败或没有变小就保留原文件 */
    private fun compressImage(source: File): File {
        val out = File(imageCacheDir, "tmp-" + UUID.randomUUID().toString().take(8) + ".jpg")
        return try {
            val bitmap = decodeScaled(source) ?: return source
            out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            bitmap.recycle()
            if (out.length() in 1 until source.length()) {
                source.delete()
                out
            } else {
                out.delete()
                source
            }
        } catch (t: Throwable) {
            out.delete()
            source
        }
    }

    private fun decodeScaled(source: File): Bitmap? {
        val maxSide = 2048
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return runCatching {
                val src = ImageDecoder.createSource(source)
                ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    val scale = maxSide.toFloat() / maxOf(w, h).coerceAtLeast(1)
                    if (scale < 1f) {
                        decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                    }
                }
            }.getOrNull()
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return runCatching { BitmapFactory.decodeFile(source.absolutePath, options) }.getOrNull()
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }.take(32)
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }.getOrNull()

    companion object {
        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "bmp")
    }
}
