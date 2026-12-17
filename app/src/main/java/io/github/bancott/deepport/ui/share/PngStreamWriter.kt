package io.github.bancott.deepport.ui.share

import android.graphics.Bitmap
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater

/**
 * 流式 PNG 编码器：只保留一屏像素，按行写 IDAT，高度不受 Bitmap 上限限制。
 * 颜色类型固定 RGB（2），不写 alpha，适合分享长图。
 */
class PngStreamWriter(
    file: File,
    private val width: Int,
    private val height: Int,
) : Closeable {

    private val out = BufferedOutputStream(FileOutputStream(file), 1 shl 16)
    private val deflater = Deflater(Deflater.BEST_SPEED)
    private val compressed = ByteArrayOutputStream(1 shl 16)
    private val deflateBuf = ByteArray(1 shl 16)
    private val filter = ByteArray(1)
    private var closed = false

    init {
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        val ihdr = ByteArrayOutputStream()
        writeInt(ihdr, width)
        writeInt(ihdr, height)
        ihdr.write(8)   // bit depth
        ihdr.write(2)   // color type: RGB
        ihdr.write(0)   // compression
        ihdr.write(0)   // filter
        ihdr.write(0)   // interlace
        writeChunk("IHDR", ihdr.toByteArray())
    }

    /** 写入 [rows] 行 RGB 像素，[rgb] 每行 [width]*3 字节。 */
    fun writeRows(rgb: ByteArray, rows: Int) {
        check(!closed)
        val rowBytes = width * 3
        var off = 0
        repeat(rows) {
            deflater.setInput(filter, 0, 1)
            drain()
            deflater.setInput(rgb, off, rowBytes)
            drain()
            off += rowBytes
        }
    }

    private fun drain() {
        while (!deflater.needsInput()) {
            val n = deflater.deflate(deflateBuf)
            if (n <= 0) break
            compressed.write(deflateBuf, 0, n)
            if (compressed.size() >= (1 shl 16)) flushIdat()
        }
    }

    private fun flushIdat() {
        if (compressed.size() == 0) return
        writeChunk("IDAT", compressed.toByteArray())
        compressed.reset()
    }

    override fun close() {
        if (closed) return
        closed = true
        deflater.finish()
        while (!deflater.finished()) {
            val n = deflater.deflate(deflateBuf)
            if (n <= 0) break
            compressed.write(deflateBuf, 0, n)
            if (compressed.size() >= (1 shl 16)) flushIdat()
        }
        flushIdat()
        writeChunk("IEND", ByteArray(0))
        deflater.end()
        out.flush()
        out.close()
    }

    private fun writeChunk(type: String, data: ByteArray) {
        writeInt(out, data.size)
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        out.write(typeBytes)
        out.write(data)
        val crc = CRC32()
        crc.update(typeBytes)
        crc.update(data)
        writeInt(out, crc.value.toInt())
    }

    private fun writeInt(target: ByteArrayOutputStream, value: Int) {
        target.write((value ushr 24) and 0xFF)
        target.write((value ushr 16) and 0xFF)
        target.write((value ushr 8) and 0xFF)
        target.write(value and 0xFF)
    }

    private fun writeInt(target: java.io.OutputStream, value: Int) {
        target.write((value ushr 24) and 0xFF)
        target.write((value ushr 16) and 0xFF)
        target.write((value ushr 8) and 0xFF)
        target.write(value and 0xFF)
    }
}

/** 长截图 Tile 写入器：Java 与原生实现共用同一采集循环。 */
internal interface PngTileWriter : Closeable {
    fun writeTile(bitmap: Bitmap, srcY: Int, rows: Int)
}

/** 回退路径：保持原 Kotlin 取像素 + Java Deflater 行为。 */
internal class JavaPngTileWriter(
    file: File,
    width: Int,
    height: Int,
    private val viewportHeight: Int,
) : PngTileWriter {

    private val png = PngStreamWriter(file, width, height)
    private val imageWidth = width
    private val pixels = IntArray(width * viewportHeight)
    private val rgb = ByteArray(width * viewportHeight * 3)

    override fun writeTile(bitmap: Bitmap, srcY: Int, rows: Int) {
        bitmap.getPixels(pixels, 0, imageWidth, 0, srcY, imageWidth, rows)
        var out = 0
        val end = imageWidth * rows
        for (i in 0 until end) {
            val c = pixels[i]
            rgb[out++] = ((c shr 16) and 0xFF).toByte()
            rgb[out++] = ((c shr 8) and 0xFF).toByte()
            rgb[out++] = (c and 0xFF).toByte()
        }
        png.writeRows(rgb, rows)
    }

    override fun close() {
        png.close()
    }
}

/** 原生路径：直接锁 Bitmap 像素，边转 RGB 边用 zlib 压缩写入。 */
internal class NativePngTileWriter(
    file: File,
    width: Int,
    height: Int,
) : PngTileWriter {

    private val writer = NativePngStreamWriter(file, width, height)

    override fun writeTile(bitmap: Bitmap, srcY: Int, rows: Int) {
        writer.writeBitmapRows(bitmap, srcY, rows)
    }

    override fun close() {
        writer.close()
    }
}
