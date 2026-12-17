package io.github.bancott.deepport.data

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import kotlin.math.sqrt

/**
 * 通话收音：等用户开口，检测一句话结束，输出官方 ASR 接口需要的 WAV（16k 单声道）。
 *
 * 录音源固定用 MIC：官方本地采集（反编译 base.apk 的 AudioRecord(1, 16000, 16, 2)）
 * 与「按住说话」的 VoiceRecorder 都用 MIC；VOICE_RECOGNITION 在部分 ROM 上能初始化
 * 成功但返回静音/极低增益，不会触发初始化失败回退，会导致 VAD 永远等不到开口
 * （「识别不到外部声音」）。
 *
 * 阈值按实测留余量：开口 1.4%（连续 2 块 200ms）、判停静音 0.6%（0.9s），
 * 小声/稍远也能触发；每 10 块打印一次电平日志（logcat -s CallAudio）。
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

        val recorder = createRecorder(MediaRecorder.AudioSource.MIC, bufferBytes)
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
            var zeroReads = 0
            var chunkIndex = 0
            var peakRms = 0f
            // 自适应噪声底：非语音时用 EMA 跟踪环境/麦克风自噪，避免固定阈值在吵环境里
            // 永不判停（录到 30s 上限）或在极安静环境里过度敏感
            var noiseFloor = NOISE_FLOOR_INIT

            while (true) {
                currentCoroutineContext().ensureActive()
                val read = recorder.read(chunk, 0, chunk.size)
                if (read <= 0) {
                    if (read < 0) throw IllegalStateException("麦克风读取失败")
                    // 连续 1 秒读不到任何数据：认为麦克风异常，避免在聆听态空转
                    if (++zeroReads >= 10) throw IllegalStateException("麦克风没有数据")
                    continue
                }
                zeroReads = 0
                chunkIndex++
                val data = chunk.copyOf(read)
                val rms = rms(data, read)
                if (rms > peakRms) peakRms = rms
                if (chunkIndex % 10 == 0) {
                    Log.d(
                        TAG,
                        String.format(
                            Locale.US,
                            "listening rms=%.4f peak=%.4f noise=%.4f inSpeech=%b",
                            rms,
                            peakRms,
                            noiseFloor,
                            inSpeech,
                        ),
                    )
                    peakRms = 0f
                }

                if (!inSpeech) {
                    noiseFloor = noiseFloor * 0.94f + rms * 0.06f
                    preRoll.addLast(data)
                    while (preRoll.size > PRE_ROLL_CHUNKS + 2) preRoll.removeFirst()
                    // 开口阈值 = max(绝对下限, 底噪×倍数)：安静环境用下限，吵环境自动抬高
                    val startThreshold = maxOf(SPEECH_START_MIN, noiseFloor * SPEECH_NOISE_FACTOR)
                    if (rms >= startThreshold) {
                        speechHits++
                        if (speechHits >= SPEECH_HITS) {
                            inSpeech = true
                            silentChunks = 0
                            preRoll.forEach { pcm.write(it) }
                            preRoll.clear()
                            Log.d(TAG, "speech start after $chunkIndex chunks")
                        }
                    } else {
                        speechHits = 0
                    }
                } else {
                    pcm.write(data)
                    // 判停：回落到接近底噪即视为停止说话，避免环境底噪卡住判停
                    val stopThreshold = maxOf(SILENCE_MIN, noiseFloor * SILENCE_NOISE_FACTOR)
                    if (rms < stopThreshold) silentChunks++ else silentChunks = 0
                    if (silentChunks >= SILENCE_CHUNKS) break
                    if (pcm.size() >= MAX_BYTES) break
                }
            }

            if (!inSpeech || pcm.size() < MIN_BYTES) {
                Log.d(TAG, "utterance too short: ${pcm.size()} bytes")
                return null
            }
            Log.d(TAG, "utterance ${pcm.size()} bytes")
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
        private const val TAG = "CallAudio"
        const val SAMPLE_RATE = 16_000
        private const val CHUNK_BYTES = 3_200 // 100ms
        private const val WARMUP_CHUNKS = 3
        private const val PRE_ROLL_CHUNKS = 4
        private const val SPEECH_HITS = 2
        private const val SILENCE_CHUNKS = 6 // ~0.6s
        private const val SPEECH_START_MIN = 0.010f
        private const val SILENCE_MIN = 0.0035f
        private const val SPEECH_NOISE_FACTOR = 2.6f
        private const val SILENCE_NOISE_FACTOR = 1.5f
        private const val NOISE_FLOOR_INIT = 0.004f
        private const val MIN_BYTES = 12_800 // 0.4s
        private const val MAX_BYTES = 30 * SAMPLE_RATE * 2
    }
}
