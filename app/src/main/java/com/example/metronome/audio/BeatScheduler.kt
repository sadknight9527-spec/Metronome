package com.example.metronome.audio

import kotlin.math.roundToLong

/**
 * 单个已调度的拍点，[frame] 为从起始帧开始计数的绝对采样帧位置。
 */
data class ScheduledBeat(val frame: Long, val beatInBar: Int)

/**
 * 纯 Kotlin 节拍调度器，以采样帧为唯一时间基准。
 *
 * 拍点位置始终按锚点公式计算：frame = anchorFrame + round(index * framesPerBeat)，
 * 因此长时间运行不会因逐拍取整而累积漂移（理论误差 <= 1 帧）。
 *
 * 非线程安全：调用方需要保证只在单一线程中访问（引擎中只在音频渲染线程访问）。
 */
class BeatScheduler(
    val sampleRate: Int = DEFAULT_SAMPLE_RATE,
    bpm: Int = DEFAULT_BPM,
    beatsPerBar: Int = DEFAULT_BEATS_PER_BAR,
) {
    var bpm: Int = clampBpm(bpm)
        private set

    var beatsPerBar: Int = clampBeatsPerBar(beatsPerBar)
        private set

    private var framesPerBeat: Double = computeFramesPerBeat(this.bpm)
    private var anchorFrame: Long = 0L
    private var beatsSinceAnchor: Long = 0L
    private var nextBeatInBar: Int = 0

    /**
     * 下一拍所在小节内的拍索引（0 表示重拍）。
     * 与 [peekNextBeat] 返回的 beatInBar 一致。
     */
    val currentBeatInBar: Int
        get() = nextBeatInBar

    /**
     * 从 [startFrame] 开始（重新）建立时间线，第一拍位于 [startFrame]，拍索引归零。
     */
    fun start(startFrame: Long) {
        anchorFrame = startFrame
        beatsSinceAnchor = 0L
        nextBeatInBar = 0
    }

    /**
     * 查看下一拍的位置与小节内拍索引，不改变内部状态。
     */
    fun peekNextBeat(): ScheduledBeat =
        ScheduledBeat(
            frame = anchorFrame + (beatsSinceAnchor * framesPerBeat).roundToLong(),
            beatInBar = nextBeatInBar,
        )

    /**
     * 将内部游标推进到下一拍。调用方通常先 [peekNextBeat] 取走当前拍，再调用本方法。
     */
    fun advanceBeat() {
        beatsSinceAnchor++
        nextBeatInBar++
        if (nextBeatInBar >= beatsPerBar) {
            nextBeatInBar = 0
        }
    }

    /**
     * 设置 BPM（钳制到 40..240）。
     *
     * 播放中变速时，以“上一拍帧位置 + 新间隔（四舍五入）”作为下一拍位置，
     * 并把该下一拍作为新锚点的第 1 拍，后续拍点继续按新锚点精确累加，不重置小节内拍计数。
     */
    fun setBpm(newBpm: Int) {
        val clamped = clampBpm(newBpm)
        if (clamped == bpm) return

        if (beatsSinceAnchor > 0L) {
            // 上一拍（即 beatsSinceAnchor - 1 号拍）在旧速度下的精确位置
            val lastBeatFrame = anchorFrame + ((beatsSinceAnchor - 1L) * framesPerBeat).roundToLong()
            anchorFrame = lastBeatFrame
            beatsSinceAnchor = 1L
        }
        bpm = clamped
        framesPerBeat = computeFramesPerBeat(clamped)
    }

    /**
     * 设置每小节拍数（钳制到 2..9）。下一拍从 beatInBar = 0 重新开始。
     */
    fun setBeatsPerBar(newBeatsPerBar: Int) {
        beatsPerBar = clampBeatsPerBar(newBeatsPerBar)
        nextBeatInBar = 0
    }

    /**
     * 跳过所有帧位置严格早于 [currentFrame] 的拍点（例如加速后下一拍落到已渲染帧之前）。
     * 返回被跳过的拍数。
     */
    fun skipPassedBeats(currentFrame: Long): Int {
        var skipped = 0
        while (peekNextBeat().frame < currentFrame) {
            advanceBeat()
            skipped++
        }
        return skipped
    }

    private fun computeFramesPerBeat(bpm: Int): Double =
        60000.0 / bpm / 1000.0 * sampleRate

    companion object {
        const val MIN_BPM = 40
        const val MAX_BPM = 240
        const val MIN_BEATS_PER_BAR = 2
        const val MAX_BEATS_PER_BAR = 9
        const val DEFAULT_SAMPLE_RATE = 48000
        const val DEFAULT_BPM = 120
        const val DEFAULT_BEATS_PER_BAR = 4

        fun clampBpm(bpm: Int): Int = bpm.coerceIn(MIN_BPM, MAX_BPM)

        fun clampBeatsPerBar(beatsPerBar: Int): Int =
            beatsPerBar.coerceIn(MIN_BEATS_PER_BAR, MAX_BEATS_PER_BAR)
    }
}
