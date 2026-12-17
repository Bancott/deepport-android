package io.github.bancott.deepport.ui.share

import android.graphics.Bitmap
import java.io.Closeable
import java.io.File
import java.io.IOException

/**
 * 原生长截图 PNG 编码器入口。加载失败时 available=false，调用方回退到纯 Kotlin 实现。
 */
internal object NativePng {
    val available: Boolean = runCatching {
        System.loadLibrary("deepport_native")
        true
    }.getOrDefault(false)

    external fun openPng(path: String, width: Int, height: Int): Long

    external fun writeBitmapRows(handle: Long, bitmap: Bitmap, srcY: Int, rows: Int)

    external fun closePng(handle: Long)

    external fun abortPng(handle: Long)
}

internal class NativePngStreamWriter(
    file: File,
    width: Int,
    height: Int,
) : Closeable {

    private var handle: Long = NativePng.openPng(file.absolutePath, width, height)
    private var failed = false

    fun writeBitmapRows(bitmap: Bitmap, srcY: Int, rows: Int) {
        val h = handle
        if (h == 0L) throw IOException("native PNG writer is closed")
        try {
            NativePng.writeBitmapRows(h, bitmap, srcY, rows)
        } catch (t: Throwable) {
            failed = true
            throw t
        }
    }

    override fun close() {
        val h = handle
        handle = 0L
        if (h == 0L) return
        if (failed) {
            NativePng.abortPng(h)
        } else {
            NativePng.closePng(h)
        }
    }
}
