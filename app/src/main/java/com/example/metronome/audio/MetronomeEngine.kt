package com.example.metronome.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.os.Process
import java.util.Arrays

/**
 * 低延迟节拍器音频引擎。
 *
 * - 使用 [AudioTrack] MODE_STREAM + PERFORMANCE_MODE_LOW_LATENCY，48kHz 16bit 单声道。
 * - 常驻音频流：[AudioTrack] 创建后由渲染线程持续写入（暂停时写静音），跨播放/暂停不断流，
 *   避免每次播放重新启动音频管线带来的延迟；可提前调用 [prepare] 预热。
 * - 播放/暂停只控制节拍调度：播放中在拍点对应的采样帧位置混入 [ClickSynth] 点击音，
 *   拍点定位在写入帧上达到采样级精度。
 * - 通过 [AudioTrack.playbackHeadPosition]（扩展为 64 位并处理 32 位回绕）判断拍点已越过播放头，
 *   并用 [AudioTrack.getTimestamp] 估算该拍点真正到达扬声器的时刻，把对应的 UI 延迟量一并回调。
 * - 在音频线程回调 [onBeat]，调用方负责切换到主线程并按延迟量对齐画面。
 * - 不申请任何权限；Activity 销毁时调用 [release]。
 */
class MetronomeEngine(
    private val sampleRate: Int = ClickSynth.DEFAULT_SAMPLE_RATE,
) {
    /**
     * 拍点回调：在音频渲染线程触发，参数为（小节内拍序、每小节拍数、建议延迟毫秒）。
     * 延迟毫秒用于让 UI 高亮对齐声音实际到达扬声器的时刻。
     */
    @Volatile
    var onBeat: ((beatInBar: Int, beatsPerBar: Int, delayMs: Long) -> Unit)? = null

    private class PendingBeat(val frame: Long, val beatInBar: Int, val beatsPerBar: Int)

    private class CarriedClick(val pcm: ShortArray, var position: Int)

    private class ClickPcm(val accent: ShortArray, val normal: ShortArray)

    private val lock = Any()

    @Volatile
    private var targetBpm: Int = BeatScheduler.DEFAULT_BPM

    @Volatile
    private var targetBeatsPerBar: Int = BeatScheduler.DEFAULT_BEATS_PER_BAR

    @Volatile
    private var wantPlaying: Boolean = false

    // 每次开始/停止播放递增，渲染线程据此重建或丢弃调度器
    @Volatile
    private var requestId: Int = 0

    // 控制渲染线程生命周期（常驻流开启后一直为 true，直到 release）
    @Volatile
    private var streamActive: Boolean = false

    private var renderThread: Thread? = null
    private var audioTrack: AudioTrack? = null
    private var clickPcm: ClickPcm? = null

    /**
     * 预热：提前创建 [AudioTrack] 与点击音 PCM，并启动常驻音频流（输出静音）。
     * 可重复调用；线程安全。
     */
    fun prepare() {
        synchronized(lock) {
            ensureStreamLocked()
        }
    }

    /**
     * 开始播放，第一拍立即从重拍开始。
     */
    fun start(bpm: Int, beatsPerBar: Int) {
        synchronized(lock) {
            ensureStreamLocked()
            targetBpm = BeatScheduler.clampBpm(bpm)
            targetBeatsPerBar = BeatScheduler.clampBeatsPerBar(beatsPerBar)
            wantPlaying = true
            requestId++
        }
    }

    /**
     * 暂停播放：只停止节拍调度，常驻音频流继续输出静音。
     */
    fun stop() {
        wantPlaying = false
        requestId++
    }

    /**
     * 播放中变速（钳制到 40..240），线程安全，由渲染线程在下一次写入前应用。
     */
    fun setBpm(bpm: Int) {
        targetBpm = BeatScheduler.clampBpm(bpm)
    }

    /**
     * 播放中切换拍号（钳制到 2..9），线程安全，由渲染线程应用，下一拍从重拍开始。
     */
    fun setBeatsPerBar(beatsPerBar: Int) {
        targetBeatsPerBar = BeatScheduler.clampBeatsPerBar(beatsPerBar)
    }

    /**
     * 停止播放并释放所有资源。
     */
    fun release() {
        val thread: Thread?
        synchronized(lock) {
            streamActive = false
            wantPlaying = false
            thread = renderThread
            renderThread = null
        }
        if (thread != null && thread !== Thread.currentThread()) {
            try {
                thread.join(500L)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        synchronized(lock) {
            val track = audioTrack
            audioTrack = null
            clickPcm = null
            if (track != null) {
                try {
                    track.release()
                } catch (_: IllegalStateException) {
                }
            }
        }
    }

    /**
     * 需在持有 [lock] 时调用：惰性创建轨道、点击音 PCM 并启动常驻渲染线程。
     */
    private fun ensureStreamLocked() {
        if (clickPcm == null) {
            clickPcm = ClickPcm(
                accent = ClickSynth.create(accent = true, sampleRate = sampleRate),
                normal = ClickSynth.create(accent = false, sampleRate = sampleRate),
            )
        }
        if (audioTrack == null) {
            audioTrack = createAudioTrack()
        }
        if (!streamActive) {
            streamActive = true
            renderThread = Thread(
                { renderLoop() },
                "MetronomeAudio",
            ).also {
                it.isDaemon = true
                it.start()
            }
        }
    }

    private fun createAudioTrack(): AudioTrack {
        val minBufferBytes = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        val bufferSizeBytes = maxOf(minBufferBytes, CHUNK_FRAMES * 2 * 2)

        // 按媒体音量输出，避免跟随系统提示音通道被压得过小
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        val format = AudioFormat.Builder()
            .setSampleRate(sampleRate)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()

        return AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(format)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .setBufferSizeInBytes(bufferSizeBytes)
            .build()
    }

    private fun renderLoop() {
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        } catch (_: Throwable) {
        }

        val track = audioTrack ?: return
        val pcm = clickPcm ?: return
        val accentPcm = pcm.accent
        val normalPcm = pcm.normal
        val mixBuffer = ShortArray(CHUNK_FRAMES)
        val carriedClicks = ArrayList<CarriedClick>()
        val pendingBeats = ArrayDeque<PendingBeat>()

        // 常驻流从 play() 开始累计的已写入帧数
        var streamFrame = 0L
        var appliedRequestId = -1
        var scheduler: BeatScheduler? = null
        var appliedBpm = targetBpm
        var appliedBeatsPerBar = targetBeatsPerBar

        // 64 位扩展的 playbackHeadPosition（相对本次常驻流起点）
        var headWrap: Long = 0L
        var lastRawHead: Int = 0

        // 输出延迟校准数据：播放头领先实际出声位置的回退帧数（时间戳失败时兜底）
        val audioTimestamp = AudioTimestamp()
        var latencyFrames: Long = 0L

        var trackPlaying = false
        try {
            track.play()
            trackPlaying = true

            while (streamActive && !Thread.currentThread().isInterrupted) {
                // 处理开始 / 暂停请求
                val rid = requestId
                if (rid != appliedRequestId) {
                    appliedRequestId = rid
                    carriedClicks.clear()
                    pendingBeats.clear()
                    if (wantPlaying) {
                        // 恢复输出增益（暂停期间保持在 0，避免残余声音）
                        try {
                            track.setVolume(1f)
                        } catch (_: IllegalStateException) {
                            streamActive = false
                            return
                        }
                        // 以当前流位置作为第一拍锚点，下一写入块立即出声
                        val newScheduler = BeatScheduler(
                            sampleRate,
                            targetBpm,
                            targetBeatsPerBar,
                        )
                        newScheduler.start(streamFrame)
                        scheduler = newScheduler
                        appliedBpm = newScheduler.bpm
                        appliedBeatsPerBar = newScheduler.beatsPerBar
                    } else {
                        if (scheduler != null) {
                            // 暂停：先瞬间静音（混音端立即生效），再清空轨道内已排队的音频
                            try {
                                track.setVolume(0f)
                                track.pause()
                                track.flush()
                                track.play()
                            } catch (_: IllegalStateException) {
                                streamActive = false
                                return
                            }
                            // flush 会把播放头归零，同步重置流位置统计
                            streamFrame = 0L
                            headWrap = 0L
                            lastRawHead = 0
                            latencyFrames = 0L
                        }
                        scheduler = null
                    }
                }

                Arrays.fill(mixBuffer, 0)

                // 混入上一块未播完的点击音尾部
                var index = 0
                while (index < carriedClicks.size) {
                    val carried = carriedClicks[index]
                    val count = minOf(CHUNK_FRAMES, carried.pcm.size - carried.position)
                    mixInto(mixBuffer, 0, carried.pcm, carried.position, count)
                    carried.position += count
                    if (carried.position >= carried.pcm.size) {
                        carriedClicks.removeAt(index)
                    } else {
                        index++
                    }
                }

                val activeScheduler = scheduler
                if (activeScheduler != null) {
                    // 应用主线程下发的变速 / 换拍号
                    val newBpm = targetBpm
                    if (newBpm != appliedBpm) {
                        activeScheduler.setBpm(newBpm)
                        appliedBpm = activeScheduler.bpm
                    }
                    val newBeatsPerBar = targetBeatsPerBar
                    if (newBeatsPerBar != appliedBeatsPerBar) {
                        activeScheduler.setBeatsPerBar(newBeatsPerBar)
                        appliedBeatsPerBar = activeScheduler.beatsPerBar
                    }

                    // 跳过因加速落到已渲染帧之前的拍点（这些拍点不再发声）
                    activeScheduler.skipPassedBeats(streamFrame)

                    // 把落在当前块 [streamFrame, streamFrame + CHUNK_FRAMES) 内的拍点混入点击音
                    while (true) {
                        val beat = activeScheduler.peekNextBeat()
                        if (beat.frame >= streamFrame + CHUNK_FRAMES) break
                        val offset = (beat.frame - streamFrame).toInt().coerceAtLeast(0)
                        val clickForBeat = if (beat.beatInBar == 0) accentPcm else normalPcm
                        val count = minOf(clickForBeat.size, CHUNK_FRAMES - offset)
                        mixInto(mixBuffer, offset, clickForBeat, 0, count)
                        if (count < clickForBeat.size) {
                            carriedClicks.add(CarriedClick(clickForBeat, count))
                        }
                        pendingBeats.addLast(
                            PendingBeat(beat.frame, beat.beatInBar, activeScheduler.beatsPerBar),
                        )
                        activeScheduler.advanceBeat()
                    }
                }

                // 阻塞写入以跟随音频硬件节拍（暂停时写入的是全 0 静音）
                var written = 0
                while (written < CHUNK_FRAMES && streamActive) {
                    val n = track.write(
                        mixBuffer,
                        written,
                        CHUNK_FRAMES - written,
                        AudioTrack.WRITE_BLOCKING,
                    )
                    if (n <= 0) break
                    written += n
                }
                if (written < CHUNK_FRAMES) break
                streamFrame += written

                // 读取播放头并触发已越过播放头的拍点回调
                val rawHead = track.playbackHeadPosition
                val currentRaw = rawHead.toLong() and 0xFFFFFFFFL
                val previousRaw = lastRawHead.toLong() and 0xFFFFFFFFL
                if (currentRaw < previousRaw) {
                    headWrap += 1L shl 32
                }
                lastRawHead = rawHead
                val headFrame = headWrap + currentRaw

                while (pendingBeats.isNotEmpty() && headFrame > pendingBeats.first().frame) {
                    val beat = pendingBeats.removeFirst()
                    val nowNs = System.nanoTime()
                    val hasTimestamp = try {
                        track.getTimestamp(audioTimestamp)
                    } catch (_: IllegalStateException) {
                        false
                    }
                    val delayMs = if (hasTimestamp && audioTimestamp.nanoTime > 0L) {
                        // 拍点实际到达扬声器的时刻 = 时间戳所代表的呈现时刻 + 帧差
                        val beatPresentationNs = audioTimestamp.nanoTime +
                            (beat.frame - audioTimestamp.framePosition) * 1_000_000_000L / sampleRate
                        // 校准播放头领先实际出声位置的帧数，供时间戳不可用时兜底
                        val elapsedFrames = (nowNs - audioTimestamp.nanoTime) * sampleRate / 1_000_000_000L
                        val presentedFrame = audioTimestamp.framePosition + elapsedFrames
                        latencyFrames = (headFrame - presentedFrame).coerceAtLeast(0L)
                        ((beatPresentationNs - nowNs) / 1_000_000L)
                            .coerceIn(0L, MAX_UI_DELAY_MS)
                    } else {
                        val remainingFrames = beat.frame + latencyFrames - headFrame
                        (remainingFrames * 1000L / sampleRate)
                            .coerceIn(0L, MAX_UI_DELAY_MS)
                    }
                    onBeat?.invoke(beat.beatInBar, beat.beatsPerBar, delayMs)
                }
            }
        } catch (_: IllegalStateException) {
            // 释放 AudioTrack 可能导致正在进行的 write 抛出该异常，正常退出即可
        } finally {
            if (trackPlaying) {
                try {
                    track.pause()
                    track.flush()
                } catch (_: IllegalStateException) {
                }
            }
        }
    }

    private fun mixInto(
        dest: ShortArray,
        destOffset: Int,
        src: ShortArray,
        srcOffset: Int,
        count: Int,
    ) {
        for (i in 0 until count) {
            val sum = dest[destOffset + i] + src[srcOffset + i]
            dest[destOffset + i] = when {
                sum > Short.MAX_VALUE -> Short.MAX_VALUE
                sum < Short.MIN_VALUE -> Short.MIN_VALUE
                else -> sum.toShort()
            }
        }
    }

    companion object {
        private const val CHUNK_FRAMES = 256
        private const val MAX_UI_DELAY_MS = 200L
    }
}
