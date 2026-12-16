package com.example.metronome.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

/**
 * 代码合成电子节拍器点击音 PCM（16bit 单声道），不依赖任何音频资源文件。
 *
 * 重拍：约 1500Hz、较响；弱拍：约 1000Hz、较轻。
 * 包络为指数衰减 + 极短淡入 + 结尾归零，避免起音/收音爆音；
 * 末尾再经过 tanh 软饱和提升平均电平（响度），同时峰值不超出满幅。
 */
object ClickSynth {
    const val DEFAULT_SAMPLE_RATE = 48000

    // 单次点击音总时长（毫秒）
    private const val DURATION_MS = 70
    // 重拍基频（Hz）
    private const val ACCENT_FREQUENCY_HZ = 1500.0
    // 弱拍基频（Hz）
    private const val NORMAL_FREQUENCY_HZ = 1000.0
    // 重拍归一化后的目标峰值（0..1）
    private const val ACCENT_PEAK = 0.99
    // 弱拍归一化后的目标峰值（0..1）
    private const val NORMAL_PEAK = 0.72
    // 二次谐波权重，增加音色厚度
    private const val HARMONIC_2_WEIGHT = 0.29
    // 指数衰减时间常数（秒），控制点击音余音长度
    private const val DECAY_TAU_SECONDS = 0.011
    // 起音淡入时长（秒），避免起音爆音
    private const val FADE_IN_SECONDS = 0.001
    // 结尾线性归零时长（秒），避免收音爆音
    private const val FADE_OUT_SECONDS = 0.004
    // 软饱和驱动量，越大平均电平越高（响度越大），音色越硬
    private const val SATURATION_DRIVE = 2.5

    /**
     * 生成一段点击音 PCM（16bit 单声道）。
     *
     * @param accent true 生成重拍音，false 生成弱拍音
     * @param sampleRate 采样率，默认 48000
     */
    fun create(accent: Boolean, sampleRate: Int = DEFAULT_SAMPLE_RATE): ShortArray {
        val frequency = if (accent) ACCENT_FREQUENCY_HZ else NORMAL_FREQUENCY_HZ
        val targetPeak = if (accent) ACCENT_PEAK else NORMAL_PEAK
        val frameCount = (sampleRate * DURATION_MS / 1000).coerceAtLeast(1)
        val fadeInFrames = (sampleRate * FADE_IN_SECONDS).toInt().coerceAtLeast(1)
        val fadeOutFrames = (sampleRate * FADE_OUT_SECONDS).toInt().coerceAtLeast(1)

        val pcm = ShortArray(frameCount)
        val angularFrequency = 2.0 * PI * frequency
        // 谐波叠加后的峰值归一化系数，把波形归一到 ±1 峰值
        val harmonicNormalization = 1.0 + HARMONIC_2_WEIGHT
        // 软饱和归一化分母，保证输入 ±1 时输出仍为 ±1
        val driveNormalization = tanh(SATURATION_DRIVE)
        for (i in 0 until frameCount) {
            val t = i.toDouble() / sampleRate
            var envelope = exp(-t / DECAY_TAU_SECONDS)
            // 起音淡入
            envelope *= min(1.0, i.toDouble() / fadeInFrames)
            // 结尾线性归零，保证最后一个采样为 0
            val remainingFrames = frameCount - 1 - i
            envelope *= min(1.0, remainingFrames.toDouble() / fadeOutFrames)

            val tone = sin(angularFrequency * t) +
                HARMONIC_2_WEIGHT * sin(2.0 * angularFrequency * t)
            // 归一化波形（峰值 ±1），再做 tanh 软饱和抬升平均电平
            val normalized = tone / harmonicNormalization * envelope
            val saturated = tanh(SATURATION_DRIVE * normalized) / driveNormalization
            val sample = saturated * targetPeak
            pcm[i] = (sample * Short.MAX_VALUE).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
        return pcm
    }
}
