package com.darkempire78.opencalculator.calculator.parser

import java.math.BigDecimal

/**
 * 为历史记录的结果生成显示用中文量级备注。
 *
 * 备注只参与界面显示，不写入历史模型，也不参与复制、填入、导出等纯数字操作。
 * 量级按绝对值整数部分的位数判断：
 * - 5 位：万
 * - 6 位：十万
 * - 7 位：百万
 * - 8 位：千万
 * - 9 位：亿
 * - 以此类推到 20 位：千亿亿
 * - 21 位及以上不再标注
 */
object ResultAnnotation {
    private const val MIN_ANNOTATED_DIGITS = 5
    private const val MAX_ANNOTATED_DIGITS = 20

    private val SCALE_UNITS = arrayOf(
        "",       // 0
        "",       // 1
        "",       // 2
        "",       // 3
        "",       // 4
        "万",     // 5
        "十万",   // 6
        "百万",   // 7
        "千万",   // 8
        "亿",     // 9
        "十亿",   // 10
        "百亿",   // 11
        "千亿",   // 12
        "万亿",   // 13
        "十万亿", // 14
        "百万亿", // 15
        "千万亿", // 16
        "亿亿",   // 17
        "十亿亿", // 18
        "百亿亿", // 19
        "千亿亿"  // 20
    )

    /** 返回如 "(万)"、"(十万)"、"(亿)" 的备注；不满足条件时返回 null。 */
    fun annotationFor(value: BigDecimal): String? {
        val integerDigits = value.abs().toBigInteger().toString().length
        if (integerDigits < MIN_ANNOTATED_DIGITS || integerDigits > MAX_ANNOTATED_DIGITS) {
            return null
        }
        val unit = SCALE_UNITS[integerDigits]
        return if (unit.isEmpty()) null else "($unit)"
    }

    /**
     * 从已经格式化的结果文本判断备注。会先移除分组分隔符，再统一小数点后解析，
     * 因此兼容本地化小数分隔符与科学计数法。
     */
    fun annotationForDisplay(
        formattedResult: String,
        decimalSeparatorSymbol: String,
        groupingSeparatorSymbol: String
    ): String? {
        val normalized = formattedResult
            .replace(groupingSeparatorSymbol, "")
            .replace(decimalSeparatorSymbol, ".")
            .replace('−', '-')
        val value = normalized.toBigDecimalOrNull() ?: return null
        return annotationFor(value)
    }
}
