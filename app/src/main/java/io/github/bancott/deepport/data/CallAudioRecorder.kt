package io.github.bancott.deepport.data

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.sqrt

/**
 * 通话收音：等用户开口，检测一句话结束，输出官方 ASR 接口需要的 WAV（16k 单声道）。
 *
 * 与「按住说话」不同，通话不需要手动松手：
 * - 先缓存一小段预录音，避免吃掉句首；
 * - 连续 2 帧超过语音阈值才认为开口；
 * - 持续静音约 0.9 秒即判定这一句说完；
 * - 最长 30 秒强制切段，避免异常情况下无限录下去。
 *
 * 不负责权限检查，调用方需要先拿到 RECORD_AUDIO。
 */
class CallAudioRecorder(context: Context) {

    private val appContext = context.applicationContext

    /**
     * 阻塞等待一段语音，检测到句尾后返回 WAV；协程被取消时释放录音并抛 CancellationException。
     * 没有语音时一直等待。
     */
    @SuppressLint("MissingPermission")
    suspend fun listenForUtterance(): File? {
        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuffer <= 0) throw IllegalStateException("无法初始化麦克风")
        val bufferBytes = maxOf(minBuffer * 2, CHUNK_BYTES * 4)

        // VOICE_RECOGNITION 在多数机型上有降噪/自动增益，更贴近 ASR 的输入；
        // 个别机型没有这个 source 或初始化失败时退回普通 MIC。
        val recorder = createRecorder(MediaRecorder.AudioSource.VOICE_RECOGNITION, bufferBytes)
            ?: createRecorder(MediaRecorder.AudioSource.MIC, bufferBytes)
            ?: throw IllegalStateException("无法打开麦克风")
        try {
            val started = runCatching { recorder.startRecording() }.isSuccess &&
                recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING
            if (!started) throw IllegalStateException("麦克风启动失败")

            val chunk = ByteArray(CHUNK_BYTES)
            // 刚打开麦克风时有些机型会有一段启动瞬态/AGC 爬升，直接丢前 0.3 秒，
            // 否则会被误判成用户开口，进而反复触发空识别。
            repeat(WARMUP_CHUNKS) {
                currentCoroutineContext().ensureActive()
                runCatching { recorder.read(chunk, 0, chunk.size) }
            }
            val preRoll = ArrayDeque<ByteArray>(PRE_ROLL_CHUNKS + 2)
            val pcm = ByteArrayOutputStream(MAX_BYTES)
            var speechHits = 0
            var inSpeech = false
            var silentChunks = 0

            while (true) {
                currentCoroutineContext().ensureActive()
                val read = recorder.read(chunk, 0, chunk.size)
                if (read <= 0) {
                    if (read < 0) throw IllegalStateException("麦克风读取失败")
                    continue
                }
                val data = chunk.copyOf(read)
                val rms = rms(data, read)

                if (!inSpeech) {
                    preRoll.addLast(data)
                    while (preRoll.size > PRE_ROLL_CHUNKS + 2) preRoll.removeFirst()
                    if (rms >= SPEECH_START_RMS) {
                        speechHits++
                        if (speechHits >= SPEECH_HITS) {
                            inSpeech = true
                            silentChunks = 0
                            preRoll.forEach { pcm.write(it) }
                            preRoll.clear()
                        }
                    } else {
                        speechHits = 0
                    }
                } else {
                    pcm.write(data)
                    if (rms < SILENCE_RMS) silentChunks++ else silentChunks = 0
                    if (silentChunks >= SILENCE_CHUNKS) break
                    if (pcm.size() >= MAX_BYTES) break
                }
            }

            if (!inSpeech || pcm.size() < MIN_BYTES) return null
            return writeWav(pcm.toByteArray())
        } finally {
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
        }
    }

    private fun createRecorder(source: Int, bufferBytes: Int): AudioRecord? {
        val recorder = runCatching {
            AudioRecord(
                source,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferBytes,
            )
        }.getOrNull() ?: return null
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return null
        }
        return recorder
    }

    private fun writeWav(pcm: ByteArray): File {
        val target = File(appContext.cacheDir, "call_${System.currentTimeMillis()}.wav")
        target.outputStream().use { out ->
            out.write(wavHeader(pcm.size))
            out.write(pcm)
        }
        return target
    }

    private fun rms(buffer: ByteArray, length: Int): Float {
        if (length < 2) return 0f
        var sum = 0.0
        var i = 0
        while (i + 1 < length) {
            val sample = ((buffer[i + 1].toInt() shl 8) or (buffer[i].toInt() and 0xFF)).toShort()
            val normalized = sample.toDouble() / 32768.0
            sum += normalized * normalized
            i += 2
        }
        return sqrt(sum / (length / 2)).toFloat()
    }

    private fun wavHeader(dataLength: Int): ByteArray {
        val header = ByteArray(44)
        fun putString(offset: Int, value: String) {
            value.toByteArray(Charsets.US_ASCII).copyInto(header, offset)
        }

        fun putInt(offset: Int, value: Int) {
            header[offset] = (value and 0xFF).toByte()
            header[offset + 1] = ((value shr 8) and 0xFF).toByte()
            header[offset + 2] = ((value shr 16) and 0xFF).toByte()
            header[offset + 3] = ((value shr 24) and 0xFF).toByte()
        }

        fun putShort(offset: Int, value: Int) {
            header[offset] = (value and 0xFF).toByte()
            header[offset + 1] = ((value shr 8) and 0xFF).toByte()
        }

        putString(0, "RIFF")
        putInt(4, dataLength + 36)
        putString(8, "WAVE")
        putString(12, "fmt ")
        putInt(16, 16)
        putShort(20, 1) // PCM
        putShort(22, 1) // mono
        putInt(24, SAMPLE_RATE)
        putInt(28, SAMPLE_RATE * 2)
        putShort(32, 2)
        putShort(34, 16)
        putString(36, "data")
        putInt(40, dataLength)
        return header
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        private const val CHUNK_BYTES = 3_200 // 100ms
        private const val WARMUP_CHUNKS = 3
        private const val PRE_ROLL_CHUNKS = 4
        private const val SPEECH_HITS = 3
        private const val SILENCE_CHUNKS = 9 // ~0.9s
        private const val SPEECH_START_RMS = 0.030f
        private const val SILENCE_RMS = 0.012f
        private const val MIN_BYTES = 12_800 // 0.4s
        private const val MAX_BYTES = 30 * SAMPLE_RATE * 2
    }
}
