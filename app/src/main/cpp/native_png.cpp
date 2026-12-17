#include <jni.h>
#include <android/bitmap.h>
#include <zlib.h>

#include <algorithm>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <new>
#include <vector>

namespace {

constexpr size_t kIdatChunkSize = 1u << 16;
constexpr int kBatchRows = 64;

struct PngStream {
    FILE* file = nullptr;
    int width = 0;
    int height = 0;
    z_stream zs{};
    bool zInitialized = false;
    bool failed = false;
    std::vector<uint8_t> idat;
    std::vector<uint8_t> scanlines;
    std::vector<uint8_t> out;
    std::vector<uint8_t> ioBuffer;
};

void throwIOException(JNIEnv* env, const char* message) {
    jclass cls = env->FindClass("java/io/IOException");
    if (cls != nullptr) {
        env->ThrowNew(cls, message);
    }
}

void putBe32(uint8_t* out, uint32_t value) {
    out[0] = static_cast<uint8_t>((value >> 24) & 0xFF);
    out[1] = static_cast<uint8_t>((value >> 16) & 0xFF);
    out[2] = static_cast<uint8_t>((value >> 8) & 0xFF);
    out[3] = static_cast<uint8_t>(value & 0xFF);
}

bool writeBytes(PngStream* s, const void* data, size_t size) {
    if (s->failed) return false;
    if (size == 0) return true;
    if (std::fwrite(data, 1, size, s->file) != size) {
        s->failed = true;
        return false;
    }
    return true;
}

bool writeChunk(PngStream* s, const char* type, const uint8_t* data, size_t size) {
    uint8_t header[8];
    putBe32(header, static_cast<uint32_t>(size));
    std::memcpy(header + 4, type, 4);
    if (!writeBytes(s, header, sizeof(header))) return false;
    if (size > 0 && !writeBytes(s, data, size)) return false;

    uLong crc = crc32(0L, Z_NULL, 0);
    crc = crc32(crc, reinterpret_cast<const Bytef*>(type), 4);
    if (size > 0) {
        crc = crc32(crc, reinterpret_cast<const Bytef*>(data), static_cast<uInt>(size));
    }
    uint8_t tail[4];
    putBe32(tail, static_cast<uint32_t>(crc));
    return writeBytes(s, tail, sizeof(tail));
}

bool flushIdat(PngStream* s) {
    if (s->failed) return false;
    if (s->idat.empty()) return true;
    if (!writeChunk(s, "IDAT", s->idat.data(), s->idat.size())) return false;
    s->idat.clear();
    return true;
}

bool deflateInput(PngStream* s, const uint8_t* data, size_t size) {
    if (s->failed) return false;
    size_t consumed = 0;
    while (consumed < size) {
        size_t remaining = size - consumed;
        uInt chunk = static_cast<uInt>(
            std::min<size_t>(remaining, static_cast<size_t>(0x7FFFFFFF))
        );
        s->zs.next_in = const_cast<Bytef*>(data + consumed);
        s->zs.avail_in = chunk;
        while (s->zs.avail_in > 0) {
            s->zs.next_out = s->out.data();
            s->zs.avail_out = static_cast<uInt>(s->out.size());
            int result = deflate(&s->zs, Z_NO_FLUSH);
            if (result != Z_OK && result != Z_BUF_ERROR) {
                s->failed = true;
                return false;
            }
            size_t produced = s->out.size() - static_cast<size_t>(s->zs.avail_out);
            if (produced > 0) {
                s->idat.insert(s->idat.end(), s->out.data(), s->out.data() + produced);
                if (s->idat.size() >= kIdatChunkSize && !flushIdat(s)) return false;
            } else if (s->zs.avail_in > 0) {
                s->failed = true;
                return false;
            }
        }
        consumed += chunk;
    }
    return true;
}

bool writeHeader(PngStream* s) {
    static const uint8_t signature[8] = {
        0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    };
    if (!writeBytes(s, signature, sizeof(signature))) return false;

    uint8_t ihdr[13];
    putBe32(ihdr, static_cast<uint32_t>(s->width));
    putBe32(ihdr + 4, static_cast<uint32_t>(s->height));
    ihdr[8] = 8;   // bit depth
    ihdr[9] = 2;   // color type: RGB
    ihdr[10] = 0;  // compression
    ihdr[11] = 0;  // filter
    ihdr[12] = 0;  // interlace
    return writeChunk(s, "IHDR", ihdr, sizeof(ihdr));
}

void destroyStream(PngStream* s) {
    if (s == nullptr) return;
    if (s->zInitialized) {
        deflateEnd(&s->zs);
        s->zInitialized = false;
    }
    if (s->file != nullptr) {
        std::fclose(s->file);
        s->file = nullptr;
    }
    delete s;
}

PngStream* openStream(const char* path, int width, int height) {
    PngStream* s = new (std::nothrow) PngStream();
    if (s == nullptr) return nullptr;
    s->width = width;
    s->height = height;

    size_t rowSize = 1 + static_cast<size_t>(width) * 3;
    s->idat.reserve(kIdatChunkSize + 4096);
    s->out.resize(kIdatChunkSize);
    s->scanlines.resize(static_cast<size_t>(kBatchRows) * rowSize);
    s->ioBuffer.resize(1u << 16);

    s->file = std::fopen(path, "wb");
    if (s->file == nullptr) {
        destroyStream(s);
        return nullptr;
    }
    std::setvbuf(
        s->file,
        reinterpret_cast<char*>(s->ioBuffer.data()),
        _IOFBF,
        s->ioBuffer.size()
    );

    s->zs.zalloc = Z_NULL;
    s->zs.zfree = Z_NULL;
    s->zs.opaque = Z_NULL;
    // 与 Kotlin Deflater(Deflater.BEST_SPEED) 相同的 zlib 参数：level 1、默认窗口/策略。
    if (deflateInit2(&s->zs, 1, Z_DEFLATED, 15, 8, Z_DEFAULT_STRATEGY) != Z_OK) {
        destroyStream(s);
        return nullptr;
    }
    s->zInitialized = true;
    if (!writeHeader(s)) {
        destroyStream(s);
        return nullptr;
    }
    return s;
}

bool writeBitmapRowsLocked(
    PngStream* s,
    const uint8_t* pixels,
    uint32_t stride,
    int srcY,
    int rows
) {
    size_t rowSize = 1 + static_cast<size_t>(s->width) * 3;
    int done = 0;
    while (done < rows && !s->failed) {
        int batch = std::min(kBatchRows, rows - done);
        uint8_t* dst = s->scanlines.data();
        for (int r = 0; r < batch; r++) {
            const uint8_t* src = pixels + static_cast<size_t>(srcY + done + r) * stride;
            dst[0] = 0;  // filter type: None
            uint8_t* out = dst + 1;
            for (int x = 0; x < s->width; x++) {
                // ANDROID_BITMAP_FORMAT_RGBA_8888 的字节序为 R,G,B,A
                out[0] = src[0];
                out[1] = src[1];
                out[2] = src[2];
                src += 4;
                out += 3;
            }
            dst += rowSize;
        }
        if (!deflateInput(s, s->scanlines.data(), static_cast<size_t>(batch) * rowSize)) {
            return false;
        }
        done += batch;
    }
    return !s->failed;
}

bool finalizeStream(PngStream* s) {
    if (s->failed) return false;
    for (;;) {
        s->zs.avail_in = 0;
        s->zs.next_in = Z_NULL;
        s->zs.next_out = s->out.data();
        s->zs.avail_out = static_cast<uInt>(s->out.size());
        int result = deflate(&s->zs, Z_FINISH);
        if (result != Z_OK && result != Z_STREAM_END && result != Z_BUF_ERROR) {
            s->failed = true;
            return false;
        }
        size_t produced = s->out.size() - static_cast<size_t>(s->zs.avail_out);
        if (produced > 0) {
            s->idat.insert(s->idat.end(), s->out.data(), s->out.data() + produced);
            if (s->idat.size() >= kIdatChunkSize && !flushIdat(s)) return false;
        }
        if (result == Z_STREAM_END) break;
        if (produced == 0) {
            s->failed = true;
            return false;
        }
    }
    if (!flushIdat(s)) return false;
    if (!writeChunk(s, "IEND", nullptr, 0)) return false;
    if (std::fflush(s->file) != 0) {
        s->failed = true;
        return false;
    }
    return true;
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_io_github_bancott_deepport_ui_share_NativePng_openPng(
    JNIEnv* env,
    jobject /* thiz */,
    jstring path,
    jint width,
    jint height
) {
    if (path == nullptr || width <= 0 || height <= 0) {
        throwIOException(env, "invalid PNG parameters");
        return 0;
    }
    const char* pathChars = env->GetStringUTFChars(path, nullptr);
    if (pathChars == nullptr) return 0;

    PngStream* stream = nullptr;
    try {
        stream = openStream(pathChars, width, height);
    } catch (...) {
        stream = nullptr;
    }
    env->ReleaseStringUTFChars(path, pathChars);
    if (stream == nullptr) {
        throwIOException(env, "unable to create PNG writer");
        return 0;
    }
    return reinterpret_cast<jlong>(stream);
}

extern "C" JNIEXPORT void JNICALL
Java_io_github_bancott_deepport_ui_share_NativePng_writeBitmapRows(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jobject bitmap,
    jint srcY,
    jint rows
) {
    auto* stream = reinterpret_cast<PngStream*>(handle);
    if (stream == nullptr || bitmap == nullptr || rows <= 0 || srcY < 0) {
        throwIOException(env, "invalid PNG write parameters");
        return;
    }

    AndroidBitmapInfo info{};
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS) {
        throwIOException(env, "unable to query bitmap");
        return;
    }
    if (info.format != ANDROID_BITMAP_FORMAT_RGBA_8888) {
        throwIOException(env, "bitmap format is not RGBA_8888");
        return;
    }
    if (static_cast<int>(info.width) != stream->width) {
        throwIOException(env, "bitmap width does not match PNG width");
        return;
    }
    if (static_cast<uint64_t>(srcY) + static_cast<uint64_t>(rows) > info.height) {
        throwIOException(env, "bitmap row range out of bounds");
        return;
    }

    void* pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS) {
        throwIOException(env, "unable to lock bitmap pixels");
        return;
    }

    bool ok = false;
    try {
        ok = writeBitmapRowsLocked(
            stream,
            static_cast<const uint8_t*>(pixels),
            info.stride,
            srcY,
            rows
        );
    } catch (...) {
        ok = false;
    }
    AndroidBitmap_unlockPixels(env, bitmap);
    if (!ok) {
        stream->failed = true;
        throwIOException(env, "PNG row encoding failed");
    }
}

extern "C" JNIEXPORT void JNICALL
Java_io_github_bancott_deepport_ui_share_NativePng_closePng(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle
) {
    auto* stream = reinterpret_cast<PngStream*>(handle);
    if (stream == nullptr) return;

    bool ok = false;
    try {
        ok = finalizeStream(stream);
    } catch (...) {
        ok = false;
    }
    destroyStream(stream);
    if (!ok) {
        throwIOException(env, "PNG finalization failed");
    }
}

extern "C" JNIEXPORT void JNICALL
Java_io_github_bancott_deepport_ui_share_NativePng_abortPng(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto* stream = reinterpret_cast<PngStream*>(handle);
    if (stream != nullptr) {
        destroyStream(stream);
    }
}
