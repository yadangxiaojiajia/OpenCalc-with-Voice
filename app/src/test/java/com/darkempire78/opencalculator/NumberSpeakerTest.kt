package com.darkempire78.opencalculator

import com.darkempire78.opencalculator.util.NumberSpeaker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * NumberSpeaker 中文报数单元测试（JVM，无 Android 依赖）。
 */
class NumberSpeakerTest {

    private fun zh(input: String): String = NumberSpeaker.chineseForNumber(input)

    @Test
    fun zeroAndSingleDigits() {
        assertEquals("零", zh("0"))
        assertEquals("七", zh("7"))
        assertEquals("九", zh("9"))
        assertEquals(listOf(NumberSpeaker.ZERO), NumberSpeaker.tokensForNumber("0"))
        assertEquals(listOf(NumberSpeaker.SEVEN), NumberSpeaker.tokensForNumber("7"))
    }

    @Test
    fun tenAndTeensUseLeadingShi() {
        assertEquals("十", zh("10"))
        assertEquals("十一", zh("11"))
        assertEquals("十九", zh("19"))
        assertEquals(listOf(NumberSpeaker.TEN), NumberSpeaker.tokensForNumber("10"))
    }

    @Test
    fun tensAndHundreds() {
        assertEquals("二十", zh("20"))
        assertEquals("九十九", zh("99"))
        assertEquals("一百", zh("100"))
        assertEquals("一百一十", zh("110"))
        assertEquals("一百二十三", zh("123"))
    }

    @Test
    fun zerosInsideNumberCollapseToOneLing() {
        assertEquals("一百零一", zh("101"))
        assertEquals("一千零一", zh("1001"))
        assertEquals("一千零一十", zh("1010"))
        assertEquals("一千零一十一", zh("1011"))
        assertEquals("一万零一十", zh("10010"))
    }

    @Test
    fun tenThousandsAndGroupBoundaries() {
        assertEquals("一万", zh("10000"))
        assertEquals("一万零一", zh("10001"))
        assertEquals("一万二千三百四十五", zh("12345"))
        assertEquals("十万", zh("100000"))
        assertEquals("一百万", zh("1000000"))
        assertEquals("一百万零一百", zh("1000100"))
    }

    @Test
    fun hundredMillionsAndMixedGroups() {
        assertEquals("一亿", zh("100000000"))
        assertEquals("一亿零一万", zh("100010000"))
        assertEquals("一亿零一", zh("100000001"))
        assertEquals(
            "一亿二千三百四十五万六千七百八十九",
            zh("123456789")
        )
        assertEquals(
            "九千九百九十九亿九千九百九十九万九千九百九十九",
            zh("999999999999")
        )
    }

    @Test
    fun decimalsReadDigitByDigitAfterDian() {
        assertEquals("三点一四", zh("3.14"))
        assertEquals("零点零五", zh("0.05"))
        assertEquals("三点五", zh("3.50"))
        assertEquals("零点五", zh(".5"))
        assertEquals("零点零零一", zh("0.001"))
        val tokens = NumberSpeaker.tokensForNumber("3.14")
        assertEquals(
            listOf(NumberSpeaker.THREE, NumberSpeaker.POINT, NumberSpeaker.ONE, NumberSpeaker.FOUR),
            tokens
        )
    }

    @Test
    fun negativeNumbersUseFuPrefix() {
        assertEquals("负十二点五", zh("-12.5"))
        assertEquals("负零点五", zh("-0.5"))
        assertEquals("负一百", zh("-100"))
        assertEquals("零", zh("-0"))
        assertEquals(
            listOf(
                NumberSpeaker.NEGATIVE, NumberSpeaker.TEN, NumberSpeaker.TWO,
                NumberSpeaker.POINT, NumberSpeaker.FIVE
            ),
            NumberSpeaker.tokensForNumber("-12.5")
        )
    }

    @Test
    fun scientificNotationFromExplicitExponent() {
        assertEquals("一点二三乘以十的十次方", zh("1.23E+10"))
        assertEquals("一乘以十的负七次方", zh("1E-7"))
        assertEquals("二点五乘以十的负八次方", zh("2.5E-8"))
        assertEquals(
            listOf(
                NumberSpeaker.ONE, NumberSpeaker.POINT, NumberSpeaker.TWO, NumberSpeaker.THREE,
                NumberSpeaker.MULTIPLY_BY_TEN_OF_PHRASE,
                NumberSpeaker.TEN, NumberSpeaker.POWER_PHRASE
            ),
            NumberSpeaker.tokensForNumber("1.23E+10")
        )
    }

    @Test
    fun scientificNotationByMagnitudeThresholds() {
        // >= 1e12 -> scientific
        assertEquals("一点二三乘以十的十二次方", zh("1230000000000"))
        assertEquals("一乘以十的十二次方", zh("1000000000000"))
        // < 1e-6 -> scientific
        assertEquals("一乘以十的负七次方", zh("0.0000001"))
        // boundaries stay in plain Chinese reading
        assertEquals("一千亿", zh("100000000000"))
        assertEquals("零点零零零零零一", zh("0.000001"))
    }

    @Test
    fun groupingSeparatorsAndWhitespaceAreIgnored() {
        assertEquals("一百二十三万四千五百六十七", zh("1,234,567"))
        assertEquals("一千", zh(" 1 000 "))
        assertEquals("负一亿二千三百四十五万六千七百八十九", zh("-123,456,789"))
        assertTrue(NumberSpeaker.tokensForNumber("abc").isEmpty())
        assertTrue(NumberSpeaker.tokensForNumber("").isEmpty())
    }

    @Test
    fun digitKeyTokensAndPhrases() {
        assertEquals(listOf(NumberSpeaker.SEVEN), NumberSpeaker.tokensForDigitKey("7"))
        assertEquals(listOf(NumberSpeaker.ZERO), NumberSpeaker.tokensForDigitKey("0"))
        assertEquals(listOf(NumberSpeaker.POINT), NumberSpeaker.tokensForDigitKey("."))
        assertEquals(listOf(NumberSpeaker.NEGATIVE), NumberSpeaker.tokensForDigitKey("-"))
        assertTrue(NumberSpeaker.tokensForDigitKey("+").isEmpty())

        assertEquals("等于", NumberSpeaker.textOf(NumberSpeaker.PHRASE_EQUALS))
        assertEquals("归零", NumberSpeaker.textOf(NumberSpeaker.PHRASE_CLEAR))
        assertEquals("除数不能为零", NumberSpeaker.textOf(NumberSpeaker.PHRASE_DIVIDE_BY_ZERO))
        assertEquals("语法错误", NumberSpeaker.textOf(NumberSpeaker.PHRASE_SYNTAX_ERROR))
        assertEquals("定义域错误", NumberSpeaker.textOf(NumberSpeaker.PHRASE_DOMAIN_ERROR))
        assertEquals("无效结果", NumberSpeaker.textOf(NumberSpeaker.PHRASE_INVALID_RESULT))
        assertEquals("数值超出范围", NumberSpeaker.textOf(NumberSpeaker.PHRASE_OUT_OF_RANGE))
        assertEquals("删除", NumberSpeaker.textOf(NumberSpeaker.PHRASE_DELETE))

        // 78 个片段，ID 连续且文本非空
        assertEquals(79, NumberSpeaker.CLIP_COUNT)
        for (id in 1..NumberSpeaker.CLIP_COUNT) {
            assertTrue("clip $id text empty", NumberSpeaker.clipText(id).isNotEmpty())
        }
    }

    @Test
    fun operatorKeyTokens() {
        assertEquals("加", NumberSpeaker.textOf(NumberSpeaker.tokensForOperatorKey("+")))
        assertEquals("减", NumberSpeaker.textOf(NumberSpeaker.tokensForOperatorKey("-")))
        assertEquals("乘", NumberSpeaker.textOf(NumberSpeaker.tokensForOperatorKey("×")))
        assertEquals("除以", NumberSpeaker.textOf(NumberSpeaker.tokensForOperatorKey("÷")))
        assertEquals("次方", NumberSpeaker.textOf(NumberSpeaker.tokensForOperatorKey("^")))
        assertEquals("平方", NumberSpeaker.textOf(NumberSpeaker.tokensForOperatorKey("^2")))
        assertEquals("百分号", NumberSpeaker.textOf(NumberSpeaker.tokensForOperatorKey("%")))
        assertEquals("阶乘", NumberSpeaker.textOf(NumberSpeaker.tokensForOperatorKey("!")))
        assertEquals("根号", NumberSpeaker.textOf(NumberSpeaker.tokensForOperatorKey("√")))
        assertEquals("左括号", NumberSpeaker.textOf(NumberSpeaker.tokensForOperatorKey("(")))
        assertEquals("右括号", NumberSpeaker.textOf(NumberSpeaker.tokensForOperatorKey(")")))
        assertEquals(
            listOf(NumberSpeaker.LEFT_PARENTHESIS_PHRASE),
            NumberSpeaker.tokensForOperatorKey("(")
        )
        assertEquals(
            listOf(NumberSpeaker.RIGHT_PARENTHESIS_PHRASE),
            NumberSpeaker.tokensForOperatorKey(")")
        )
        assertEquals(
            listOf(NumberSpeaker.DIVIDED_BY_PHRASE),
            NumberSpeaker.tokensForOperatorKey("÷")
        )
        assertEquals(
            listOf(NumberSpeaker.POWER_PHRASE),
            NumberSpeaker.tokensForOperatorKey("^")
        )
        assertEquals(
            listOf(NumberSpeaker.SQUARED_PHRASE),
            NumberSpeaker.tokensForOperatorKey("^2")
        )
        assertEquals(
            listOf(NumberSpeaker.PERCENT_SIGN_PHRASE),
            NumberSpeaker.tokensForOperatorKey("%")
        )
        assertEquals(
            listOf(NumberSpeaker.FACTORIAL_PHRASE),
            NumberSpeaker.tokensForOperatorKey("!")
        )
        assertEquals(
            listOf(NumberSpeaker.SQUARE_ROOT_PHRASE),
            NumberSpeaker.tokensForOperatorKey("√")
        )
        assertTrue(NumberSpeaker.tokensForOperatorKey("#").isEmpty())
    }
}
