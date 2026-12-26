package com.darkempire78.opencalculator.calculator.parser

import java.math.BigDecimal

/**
 * 为计算结果生成显示用中文量级备注。
 * 备注仅用于 UI 展示，不会写入历史模型，也不参与复制/填入/导出。
 */
object ResultAnnotation {
    private val WAN = BigDecimal("10000")
    private val YI = BigDecimal("100000000")
    private val WAN_YI = BigDecimal("1000000000000")
    private val YI_YI = BigDecimal("10000000000000000")
    private val AFTER_YI_YI = BigDecimal("100000000000000000000")

    /** 返回如 "(万)"、"(亿)" 的备注；不满足条件时返回 null。 */
    fun annotationFor(value: BigDecimal): String? {
        val absoluteValue = value.abs()
        val unit = when {
            absoluteValue < WAN -> return null
            absoluteValue < YI -> "万"
            absoluteValue < WAN_YI -> "亿"
            absoluteValue < YI_YI -> "万亿"
            absoluteValue < AFTER_YI_YI -> "亿亿"
            else -> return null
        }
        return "($unit)"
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
