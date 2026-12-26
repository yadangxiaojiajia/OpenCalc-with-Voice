package com.darkempire78.opencalculator.util

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import java.util.concurrent.atomic.AtomicInteger

/**
 * 本地语音播放器：用 AudioTrack 顺序拼接 assets/voice 下的 PCM 片段。
 *
 * - 资源格式：16 kHz、16-bit 有符号小端、单声道（raw PCM）
 * - 片段之间插入约 8 ms 静音，并对片段首尾做 3 ms 淡入淡出
 * - 完全离线，运行时不访问网络、不调用系统 TTS
 * - 支持打断：再次调用 [speak] 或 [stop] 会立即终止当前播放（包括正在写入的片段）
 */
class LocalVoiceSpeaker(context: Context) {

    private val assets = context.applicationContext.assets

    /** 每次播报递增；工作线程在每个片段/写入块前检查，不一致即中止。 */
    private val generation = AtomicInteger(0)
    private val lock = Any()

    @Volatile
    private var activeTrack: AudioTrack? = null

    @Volatile
    private var worker: Thread? = null

    /**
     * 播报一串片段 ID（见 [NumberSpeaker]）。非阻塞；会打断正在进行的播报。
     *
     * @param tokens 片段 ID 序列
     * @param ratePreset 语速档位 0..5（默认 1.0x）
     * @param gapMs 片段间静音时长，默认 8ms
     */
    fun speak(tokens: List<Int>, ratePreset: Int = SpeechRatePreference.DEFAULT_PRESET, gapMs: Int = GAP_MS) {
        if (tokens.isEmpty()) return
        val preset = SpeechRatePreference.clamp(ratePreset)
        val myGeneration = synchronized(lock) {
            val gen = generation.incrementAndGet()
            interruptActiveTrack()
            gen
        }
        val thread = Thread({
            play(tokens, preset, gapMs, myGeneration)
        }, "LocalVoiceSpeaker")
        worker = thread
        thread.start()
    }

    /** 立即停止当前播报并丢弃尚未播放的数据。 */
    fun stop() {
        synchronized(lock) {
            generation.incrementAndGet()
            interruptActiveTrack()
        }
    }

    /** 释放资源（Activity/Fragment 销毁时调用）。 */
    fun release() {
        stop()
        worker = null
    }

    /** 是否正在播报（仅用于界面状态判断）。 */
    val isSpeaking: Boolean
        get() = worker?.isAlive == true && activeTrack != null

    private fun isStale(myGeneration: Int): Boolean = generation.get() != myGeneration

    private fun interruptActiveTrack() {
        val track = activeTrack ?: return
        // pause + flush 丢弃未播放数据；stop 结束播放。任一调用失败都忽略，避免打断时崩溃。
        runCatching { track.pause() }
        runCatching { track.flush() }
        runCatching { track.stop() }
    }

    private fun play(tokens: List<Int>, preset: Int, gapMs: Int, myGeneration: Int) {
        val minBuffer = runCatching {
            AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        }.getOrDefault(0)
        val bufferSize = maxOf(minBuffer, SILENCE_BASE.size * 2)

        val track = try {
            createTrack(bufferSize)
        } catch (e: Exception) {
            null
        } ?: return

        synchronized(lock) {
            if (isStale(myGeneration)) {
                runCatching { track.release() }
                return
            }
            activeTrack = track
        }
        try {
            if (isStale(myGeneration)) return
            track.play()

            val silence = silenceBytes(gapMs)
            for ((index, token) in tokens.withIndex()) {
                if (isStale(myGeneration)) return
                val pcm = loadClip(preset, token)?.let { applyEdgeFade(it) } ?: continue
                if (!writeAll(track, pcm, myGeneration)) return
                if (index != tokens.lastIndex && silence.isNotEmpty()) {
                    if (!writeAll(track, silence, myGeneration)) return
                }
            }
            // 流模式下 stop() 会等已写入缓冲播放完再停止
            if (!isStale(myGeneration)) {
                runCatching { track.stop() }
            }
        } catch (_: Exception) {
            // 打断或设备异常：静默结束
        } finally {
            if (activeTrack === track) activeTrack = null
            runCatching { track.release() }
        }
    }

    /** 给每个片段首尾加短淡入淡出，降低硬拼接产生的颗粒感和爆音。 */
    private fun applyEdgeFade(pcm: ByteArray): ByteArray {
        if (pcm.size < 4) return pcm
        val sampleCount = pcm.size / BYTES_PER_SAMPLE
        val fadeSamples = minOf(sampleCount / 2, SAMPLE_RATE * EDGE_FADE_MS / 1000)
        if (fadeSamples <= 0) return pcm
        val out = pcm.copyOf()
        for (i in 0 until fadeSamples) {
            val gain = (i + 1).toFloat() / (fadeSamples + 1)
            scaleSample(out, i, gain)
            scaleSample(out, sampleCount - 1 - i, gain)
        }
        return out
    }

    private fun scaleSample(bytes: ByteArray, sampleIndex: Int, gain: Float) {
        val offset = sampleIndex * BYTES_PER_SAMPLE
        if (offset + 1 >= bytes.size) return
        val low = bytes[offset].toInt() and 0xFF
        val high = bytes[offset + 1].toInt()
        val sample = ((high shl 8) or low).toShort().toInt()
        val scaled = (sample * gain).toInt()
            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        bytes[offset] = (scaled and 0xFF).toByte()
        bytes[offset + 1] = ((scaled shr 8) and 0xFF).toByte()
    }
    /** 阻塞写入整段 PCM；被打断或写入失败时返回 false。 */
    private fun writeAll(track: AudioTrack, data: ByteArray, myGeneration: Int): Boolean {
        var offset = 0
        while (offset < data.size) {
            if (isStale(myGeneration)) return false
            val chunk = minOf(WRITE_CHUNK_BYTES, data.size - offset)
            val written = try {
                track.write(data, offset, chunk)
            } catch (_: Exception) {
                return false
            }
            if (written <= 0) return false
            offset += written
        }
        return true
    }

    private fun loadClip(preset: Int, token: Int): ByteArray? {
        if (token !in 1..NumberSpeaker.CLIP_COUNT) return null
        return try {
            assets.open(clipAssetPath(preset, token)).use { it.readBytes() }
        } catch (_: Exception) {
            null
        }
    }

    private fun createTrack(bufferSizeInBytes: Int): AudioTrack {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val format = AudioFormat.Builder()
            .setSampleRate(SAMPLE_RATE)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufferSizeInBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } else {
            @Suppress("DEPRECATION")
            AudioTrack(
                attributes,
                format,
                bufferSizeInBytes,
                AudioTrack.MODE_STREAM,
                AudioManager.AUDIO_SESSION_ID_GENERATE
            )
        }
    }

    companion object {
        const val SAMPLE_RATE = 16000
        const val GAP_MS = 8
        private const val BYTES_PER_SAMPLE = 2
        private const val EDGE_FADE_MS = 3
        private const val WRITE_CHUNK_BYTES = 4096

        /** 默认片段间隔静音。 */
        private val SILENCE_BASE = ByteArray(SAMPLE_RATE * BYTES_PER_SAMPLE * GAP_MS / 1000)

        private fun silenceBytes(gapMs: Int): ByteArray {
            if (gapMs <= 0) return ByteArray(0)
            if (gapMs == GAP_MS) return SILENCE_BASE
            return ByteArray(SAMPLE_RATE * BYTES_PER_SAMPLE * gapMs / 1000)
        }

        /** 片段资源路径，例如 preset=2, token=1 -> "voice/rate2/t01.pcm"。 */
        fun clipAssetPath(preset: Int, token: Int): String {
            val safePreset = SpeechRatePreference.clamp(preset)
            return "voice/rate$safePreset/t${token.toString().padStart(2, '0')}.pcm"
        }
    }
}
