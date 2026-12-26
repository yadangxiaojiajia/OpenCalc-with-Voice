package com.darkempire78.opencalculator.util

/**
 * 语音语速档位：0～5 共六档，对应 assets/voice/rate0..rate5。
 * 档位 2 为默认档（1.0x）。纯 Kotlin，便于单元测试。
 */
object SpeechRatePreference {

    const val MIN_PRESET = 0
    const val MAX_PRESET = 5
    const val DEFAULT_PRESET = 2

    private val LABELS = arrayOf("0.6x", "0.8x", "1.0x", "1.25x", "1.5x", "2.0x")
    private val RATES = floatArrayOf(0.6f, 0.8f, 1.0f, 1.25f, 1.5f, 2.0f)

    /** 可选档位 0..5。 */
    val PRESETS: List<Int> = (MIN_PRESET..MAX_PRESET).toList()

    /** 将任意值收敛到合法档位。 */
    fun clamp(preset: Int): Int = preset.coerceIn(MIN_PRESET, MAX_PRESET)

    /** 档位对应的倍速，例如 2 -> 1.0f。 */
    fun rateOf(preset: Int): Float = RATES[clamp(preset)]

    /** 档位对应的显示文本，例如 2 -> "1.0x"。 */
    fun labelOf(preset: Int): String = LABELS[clamp(preset)]

    /** 设置页 ListPreference 的显示项（0.6x … 2.0x）。 */
    fun labels(): Array<String> = LABELS.copyOf()

    /** 设置页 ListPreference 的取值（"0" … "5"）。 */
    fun values(): Array<String> = PRESETS.map { it.toString() }.toTypedArray()

    /** 从 ListPreference 的字符串取值解析档位；非法值回退到默认档。 */
    fun fromValue(value: String?): Int = clamp(value?.toIntOrNull() ?: DEFAULT_PRESET)
}
