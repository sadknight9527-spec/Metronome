package com.example.metronome

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.metronome.audio.MetronomeEngine
import kotlin.math.roundToInt

val TIME_SIGNATURES = listOf("2/4", "3/4", "4/4", "5/4", "6/4", "6/8", "7/8", "9/8")

const val MIN_BPM = 40
const val MAX_BPM = 240
const val DEFAULT_BPM = 120

/** 高亮保持时长 = clamp(拍间隔 × 15%, 40ms, 70ms)。 */
fun pulseHoldMs(bpm: Int): Long {
    val beatIntervalMs = 60_000.0 / bpm.coerceAtLeast(1)
    return (beatIntervalMs * 0.15).coerceIn(40.0, 70.0).toLong()
}

/** 过渡时长 = clamp(保持时长 × 80%, 35ms, 70ms)。 */
fun pulseTransitionMs(bpm: Int): Long {
    val beatIntervalMs = 60_000.0 / bpm.coerceAtLeast(1)
    val holdMs = (beatIntervalMs * 0.15).coerceIn(40.0, 70.0)
    return (holdMs * 0.8).coerceIn(35.0, 70.0).toLong()
}

/**
 * 节拍器状态持有类：包装 [MetronomeEngine]，管理 BPM / 拍号 / 播放 / 当前拍 / 脉冲高亮 / TAP 测速。
 * 在 Activity 中创建，onDestroy 时调用 [release]。
 */
class MetronomeController {
    private val engine = MetronomeEngine()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val tapTimesNanos = ArrayDeque<Long>()

    @Volatile
    private var runGeneration = 0

    private val clearPulseRunnable = Runnable { pulse = false }
    private val clearTapFlashRunnable = Runnable { tapHighlighted = false }

    var bpm by mutableIntStateOf(DEFAULT_BPM)
        private set
    var timeSignature by mutableStateOf("4/4")
        private set
    var playing by mutableStateOf(false)
        private set
    var currentBeat by mutableIntStateOf(-1)
        private set
    var pulse by mutableStateOf(false)
        private set
    var sheetOpen by mutableStateOf(false)
        private set
    var tapHighlighted by mutableStateOf(false)
        private set

    val beatsPerBar: Int
        get() = timeSignature.substringBefore('/').toInt()

    init {
        // 预创建轨道与点击音，避免首次播放冷启动延迟
        engine.prepare()
        engine.onBeat = { beatInBar, beatsPerBar, delayMs ->
            val generation = runGeneration
            // 按声音实际到达扬声器的延迟延后触发画面高亮，避免画面抢拍
            mainHandler.postDelayed(
                { handleBeat(generation, beatInBar, beatsPerBar) },
                delayMs,
            )
        }
    }

    fun togglePlay() {
        if (playing) {
            runGeneration++
            engine.stop()
            playing = false
            currentBeat = -1
            pulse = false
            mainHandler.removeCallbacks(clearPulseRunnable)
        } else {
            runGeneration++
            engine.start(bpm, beatsPerBar)
            playing = true
            currentBeat = -1
            pulse = false
        }
    }

    fun updateBpm(value: Int) {
        val clamped = value.coerceIn(MIN_BPM, MAX_BPM)
        if (clamped == bpm) return
        bpm = clamped
        engine.setBpm(clamped)
    }

    fun decreaseBpm() = updateBpm(bpm - 1)

    fun increaseBpm() = updateBpm(bpm + 1)

    fun tap() {
        val now = SystemClock.elapsedRealtimeNanos()
        if (tapTimesNanos.isNotEmpty() && now - tapTimesNanos.last() > TAP_RESET_NANOS) {
            tapTimesNanos.clear()
        }
        if (tapTimesNanos.size >= MAX_TAP_TIMES) {
            tapTimesNanos.removeFirst()
        }
        tapTimesNanos.addLast(now)

        tapHighlighted = true
        mainHandler.removeCallbacks(clearTapFlashRunnable)
        mainHandler.postDelayed(clearTapFlashRunnable, TAP_FLASH_MS)

        if (tapTimesNanos.size >= 2) {
            var totalNanos = 0L
            for (i in 1 until tapTimesNanos.size) {
                totalNanos += tapTimesNanos[i] - tapTimesNanos[i - 1]
            }
            val avgMs = totalNanos.toDouble() / (tapTimesNanos.size - 1) / 1_000_000.0
            if (avgMs > 0.0) {
                val newBpm = (60_000.0 / avgMs).roundToInt().coerceIn(MIN_BPM, MAX_BPM)
                updateBpm(newBpm)
            }
        }
    }

    fun openSheet() {
        sheetOpen = true
    }

    fun closeSheet() {
        sheetOpen = false
    }

    fun selectTimeSignature(signature: String) {
        if (signature !in TIME_SIGNATURES) return
        sheetOpen = false
        if (signature == timeSignature) return
        timeSignature = signature
        if (playing) {
            engine.setBeatsPerBar(beatsPerBar)
            currentBeat = -1
            pulse = false
            mainHandler.removeCallbacks(clearPulseRunnable)
        }
    }

    fun release() {
        runGeneration++
        mainHandler.removeCallbacksAndMessages(null)
        engine.onBeat = null
        engine.release()
        playing = false
        currentBeat = -1
        pulse = false
    }

    private fun handleBeat(generation: Int, beatInBar: Int, beatsPerBar: Int) {
        if (!playing || generation != runGeneration) return
        if (beatsPerBar != this.beatsPerBar) return
        currentBeat = beatInBar
        pulse = true
        mainHandler.removeCallbacks(clearPulseRunnable)
        mainHandler.postDelayed(clearPulseRunnable, pulseHoldMs(bpm))
    }

    private companion object {
        const val TAP_RESET_NANOS = 2_000_000_000L
        const val MAX_TAP_TIMES = 6
        const val TAP_FLASH_MS = 120L
    }
}
