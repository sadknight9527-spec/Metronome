package com.example.metronome

import com.example.metronome.audio.BeatScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class BeatSchedulerTest {

    private val sampleRate = 48000

    private fun framesPerBeat(bpm: Int): Double =
        60000.0 / bpm / 1000.0 * sampleRate

    @Test
    fun bpm120At48000Hz_has24000FrameInterval() {
        val scheduler = BeatScheduler(sampleRate, 120, 4)
        scheduler.start(0L)

        val first = scheduler.peekNextBeat()
        assertEquals(0L, first.frame)
        assertEquals(0, first.beatInBar)

        scheduler.advanceBeat()
        val second = scheduler.peekNextBeat()
        assertEquals(24000L, second.frame)
        assertEquals(1, second.beatInBar)
    }

    @Test
    fun longRun1200BeatsAt120Bpm_noDrift() {
        val bpm = 120
        val interval = framesPerBeat(bpm)
        val scheduler = BeatScheduler(sampleRate, bpm, 4)
        scheduler.start(0L)

        for (n in 0 until 1200) {
            val beat = scheduler.peekNextBeat()
            val expected = Math.round(n * interval)
            assertTrue(
                "beat $n: frame=${beat.frame}, expected=$expected",
                abs(beat.frame - expected) <= 1L,
            )
            assertEquals("beat $n beatInBar", n % 4, beat.beatInBar)
            scheduler.advanceBeat()
        }
    }

    @Test
    fun tempoChangeMidPlayback_intervalsCorrectAndNoDrift() {
        val scheduler = BeatScheduler(sampleRate, 120, 4)
        scheduler.start(1000L)

        var lastBeatFrame = 1000L
        val interval120 = framesPerBeat(120)
        for (i in 0 until 5) {
            val beat = scheduler.peekNextBeat()
            assertEquals(i % 4, beat.beatInBar)
            assertTrue(abs(beat.frame - (1000L + Math.round(i * interval120))) <= 1L)
            lastBeatFrame = beat.frame
            scheduler.advanceBeat()
        }

        // 120 -> 180：下一拍 = 上一拍 + 新间隔，拍号计数连续
        scheduler.setBpm(180)
        val interval180 = framesPerBeat(180)
        val anchor180 = lastBeatFrame
        for (i in 5 until 60) {
            val beat = scheduler.peekNextBeat()
            assertEquals("beat $i beatInBar after 120->180", i % 4, beat.beatInBar)
            val expected = anchor180 + Math.round((i - 4).toLong() * interval180)
            assertTrue(
                "beat $i after 180bpm: frame=${beat.frame}, expected=$expected",
                abs(beat.frame - expected) <= 1L,
            )
            lastBeatFrame = beat.frame
            scheduler.advanceBeat()
        }

        // 180 -> 90：继续以新锚点精确累加
        scheduler.setBpm(90)
        val interval90 = framesPerBeat(90)
        val anchor90 = lastBeatFrame
        for (i in 60 until 120) {
            val beat = scheduler.peekNextBeat()
            assertEquals("beat $i beatInBar after 180->90", i % 4, beat.beatInBar)
            val expected = anchor90 + Math.round((i - 59).toLong() * interval90)
            assertTrue(
                "beat $i after 90bpm: frame=${beat.frame}, expected=$expected",
                abs(beat.frame - expected) <= 1L,
            )
            lastBeatFrame = beat.frame
            scheduler.advanceBeat()
        }

        // 相邻拍间隔在 ±1 帧内
        val a = scheduler.peekNextBeat()
        scheduler.advanceBeat()
        val b = scheduler.peekNextBeat()
        assertEquals(32000L, b.frame - a.frame)
    }

    @Test
    fun multipleTempoChangesBetweenBeats_noDrift() {
        val scheduler = BeatScheduler(sampleRate, 120, 4)
        scheduler.start(0L)
        repeat(5) { scheduler.advanceBeat() }
        val lastBeatFrame = scheduler.peekNextBeat().frame - Math.round(framesPerBeat(120)).toLong()
        // 上一拍位置：第 4 拍 = 4 * 24000
        assertEquals(96000L, lastBeatFrame)

        scheduler.setBpm(180)
        scheduler.setBpm(200)
        scheduler.setBpm(90)

        val expectedNext = lastBeatFrame + Math.round(framesPerBeat(90))
        assertEquals(expectedNext, scheduler.peekNextBeat().frame)
    }

    @Test
    fun changeBeatsPerBar_nextBeatStartsAtZero() {
        val scheduler = BeatScheduler(sampleRate, 120, 4)
        scheduler.start(0L)
        repeat(3) { scheduler.advanceBeat() }
        assertEquals(3, scheduler.peekNextBeat().beatInBar)

        scheduler.setBeatsPerBar(3)
        assertEquals(3, scheduler.beatsPerBar)
        assertEquals(0, scheduler.peekNextBeat().beatInBar)
        assertEquals(0, scheduler.currentBeatInBar)

        scheduler.advanceBeat()
        assertEquals(1, scheduler.peekNextBeat().beatInBar)
        scheduler.advanceBeat()
        assertEquals(2, scheduler.peekNextBeat().beatInBar)
        scheduler.advanceBeat()
        assertEquals(0, scheduler.peekNextBeat().beatInBar)

        // beatsPerBar 钳制到 2..9
        scheduler.setBeatsPerBar(1)
        assertEquals(2, scheduler.beatsPerBar)
        scheduler.setBeatsPerBar(99)
        assertEquals(9, scheduler.beatsPerBar)
    }

    @Test
    fun bpmClampedTo40Through240() {
        val scheduler = BeatScheduler(sampleRate, 10, 4)
        assertEquals(40, scheduler.bpm)
        scheduler.start(0L)
        scheduler.advanceBeat()
        // 40 BPM 间隔 = 72000 帧
        assertEquals(72000L, scheduler.peekNextBeat().frame)

        scheduler.setBpm(1000)
        assertEquals(240, scheduler.bpm)
        // 上一拍在 0，下一拍 = 0 + round(12000)
        assertEquals(12000L, scheduler.peekNextBeat().frame)

        scheduler.advanceBeat()
        scheduler.setBpm(1)
        assertEquals(40, scheduler.bpm)
        // 上一拍在 12000，下一拍 = 12000 + 72000
        assertEquals(84000L, scheduler.peekNextBeat().frame)

        val clampedBar = BeatScheduler(sampleRate, 120, 1)
        assertEquals(2, clampedBar.beatsPerBar)
        val clampedHighBar = BeatScheduler(sampleRate, 250, 12)
        assertEquals(240, clampedHighBar.bpm)
        assertEquals(9, clampedHighBar.beatsPerBar)
    }

    @Test
    fun skipPassedBeats_skipsBeatsBeforeCurrentFrame() {
        val scheduler = BeatScheduler(sampleRate, 120, 4)
        scheduler.start(0L)
        // 拍点：0(beat0), 24000(beat1), 48000(beat2), 72000(beat3), 96000(beat0)...
        scheduler.advanceBeat()
        scheduler.advanceBeat()
        assertEquals(48000L, scheduler.peekNextBeat().frame)
        assertEquals(2, scheduler.peekNextBeat().beatInBar)

        // 当前已渲染到 50000：48000 的拍点被跳过，下一拍为 72000 beatInBar=3
        val skipped = scheduler.skipPassedBeats(50000L)
        assertEquals(1, skipped)
        assertEquals(72000L, scheduler.peekNextBeat().frame)
        assertEquals(3, scheduler.peekNextBeat().beatInBar)

        // 当前帧恰好等于拍点位置时不应跳过
        assertEquals(0, scheduler.skipPassedBeats(72000L))
    }

    @Test
    fun start_reanchorsTimeline() {
        val scheduler = BeatScheduler(sampleRate, 120, 4)
        scheduler.start(0L)
        repeat(3) { scheduler.advanceBeat() }

        scheduler.start(5000L)
        val beat = scheduler.peekNextBeat()
        assertEquals(5000L, beat.frame)
        assertEquals(0, beat.beatInBar)
    }

    @Test
    fun chunkedRendering_at137Bpm_actualTempoMatchesAndNoDrift() {
        // 按引擎的方式每 256 帧渲染一块，统计 10 分钟内实际写入的拍点位置
        val bpm = 137
        val chunkFrames = 256
        val startFrame = 4096L
        val totalFrames = 10L * 60 * sampleRate
        val scheduler = BeatScheduler(sampleRate, bpm, 4)
        scheduler.start(startFrame)

        val renderedBeats = ArrayList<Long>()
        var streamFrame = startFrame
        while (streamFrame < startFrame + totalFrames) {
            scheduler.skipPassedBeats(streamFrame)
            while (true) {
                val beat = scheduler.peekNextBeat()
                if (beat.frame >= streamFrame + chunkFrames) break
                renderedBeats.add(beat.frame)
                scheduler.advanceBeat()
            }
            streamFrame += chunkFrames
        }

        val intervalFrames = 60.0 / bpm * sampleRate
        assertEquals(startFrame, renderedBeats.first())

        // 每一拍与理论位置的偏差不超过 1 帧（约 0.02ms）
        for ((n, frame) in renderedBeats.withIndex()) {
            val expected = startFrame + Math.round(n * intervalFrames)
            assertTrue(
                "beat $n: frame=$frame, expected=$expected",
                abs(frame - expected) <= 1L,
            )
        }

        // 10 分钟内实际拍数符合 137 BPM
        val expectedCount = (totalFrames / intervalFrames).toInt() + 1
        assertTrue(
            "beat count=${renderedBeats.size}, expected≈$expectedCount",
            abs(renderedBeats.size - expectedCount) <= 1,
        )

        // 平均相邻拍间隔等于理论帧间隔
        val averageInterval =
            (renderedBeats.last() - renderedBeats.first()).toDouble() / (renderedBeats.size - 1)
        assertTrue(
            "average interval=$averageInterval, expected=$intervalFrames",
            abs(averageInterval - intervalFrames) < 0.01,
        )
    }
}
