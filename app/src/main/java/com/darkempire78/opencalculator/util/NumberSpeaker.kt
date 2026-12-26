package com.darkempire78.opencalculator.util

/**
 * 中文报数：把数字（含小数、负数、科学计数法）转换成中文朗读的片段 ID 序列。
 *
 * 纯 Kotlin 实现（不依赖 Android），可直接在 JVM 单元测试中验证。
 * 片段 ID 1..49 与 `assets/voice/rateN/tXX.pcm` 一一对应，
 * 顺序与 `tools/generate_voice_clips.py` 中的 TOKENS 保持一致。
 */
object NumberSpeaker {

    const val CLIP_COUNT = 79

    // 数字 0-9
    const val ZERO = 1
    const val ONE = 2
    const val TWO = 3
    const val THREE = 4
    const val FOUR = 5
    const val FIVE = 6
    const val SIX = 7
    const val SEVEN = 8
    const val EIGHT = 9
    const val NINE = 10

    // 数位
    const val TEN = 11          // 十
    const val HUNDRED = 12      // 百
    const val THOUSAND = 13     // 千
    const val TEN_THOUSAND = 14 // 万
    const val HUNDRED_MILLION = 15 // 亿

    // 小数点与符号
    const val POINT = 16        // 点
    const val NEGATIVE = 17     // 负

    // 科学计数法：乘以十的 N 次方
    const val MULTIPLY = 18     // 乘
    const val BY = 19           // 以
    const val OF = 20           // 的
    const val POWER = 21        // 次
    const val SQUARE = 22       // 方

    // 结果 / 清空
    const val EQUALS = 23       // 等
    const val TO = 24           // 于
    const val CLEAR = 25        // 清
    const val EMPTY = 26        // 空

    // 错误提示
    const val WRONG = 27        // 错
    const val ERROR = 28        // 误
    const val DIVIDE = 29       // 除
    const val NUMBER = 30       // 数
    const val NOT = 31          // 不
    const val CAN = 32          // 能
    const val BE = 33           // 为
    const val LANGUAGE = 34     // 语
    const val GRAMMAR = 35      // 法
    const val DEFINE = 36       // 定
    const val MEANING = 37      // 义
    const val DOMAIN = 38       // 域
    const val EXCEED = 39       // 超
    const val OUT = 40          // 出
    const val RANGE = 41        // 范
    const val SCOPE = 42        // 围
    const val WITHOUT = 43      // 无
    const val EFFECT = 44       // 效
    const val COMPUTE = 45      // 计
    const val CALCULATE = 46    // 算
    const val TIE = 47          // 结
    const val FRUIT = 48        // 果
    const val VALUE = 49        // 值

    // 运算符播报：加 减 分 号 阶 根 平
    const val JIA = 50          // 加
    const val JIAN = 51         // 减
    const val FEN = 52          // 分
    const val HAO = 53          // 号
    const val JIE = 54          // 阶
    const val GEN = 55          // 根
    const val PING = 56         // 平

    // 归零与括号播报：归 左 右 括
    const val GUI_ZERO = 57     // 归
    const val LEFT = 58         // 左
    const val RIGHT = 59        // 右
    const val BRACKET = 60      // 括

    // 固定短语整词音频：避免把多字词语拆成孤立单字后拼接
    const val LEFT_PARENTHESIS_PHRASE = 61   // 左括号
    const val RIGHT_PARENTHESIS_PHRASE = 62  // 右括号
    const val PERCENT_SIGN_PHRASE = 63       // 百分号
    const val DIVIDED_BY_PHRASE = 64         // 除以
    const val POWER_PHRASE = 65              // 次方
    const val SQUARED_PHRASE = 66            // 平方
    const val FACTORIAL_PHRASE = 67          // 阶乘
    const val SQUARE_ROOT_PHRASE = 68        // 根号
    const val EQUALS_PHRASE = 69             // 等于
    const val CLEAR_TO_ZERO_PHRASE = 70      // 归零
    const val CLEAR_PHRASE = 71              // 清空
    const val SYNTAX_ERROR_PHRASE = 72       // 语法错误
    const val DOMAIN_ERROR_PHRASE = 73       // 定义域错误
    const val INVALID_RESULT_PHRASE = 74     // 无效结果
    const val OUT_OF_RANGE_PHRASE = 75       // 数值超出范围
    const val DIVIDE_BY_ZERO_PHRASE = 76     // 除数不能为零
    const val MULTIPLIED_BY_PHRASE = 77      // 乘以
    const val MULTIPLY_BY_TEN_OF_PHRASE = 78 // 乘以十的
    const val DELETE_PHRASE = 79              // 删除

    private val TEXTS = arrayOf(
        "",
        "零", "一", "二", "三", "四", "五", "六", "七", "八", "九",
        "十", "百", "千", "万", "亿", "点", "负",
        "乘", "以", "的", "次", "方",
        "等", "于", "清", "空",
        "错", "误", "除", "数", "不", "能", "为", "语", "法", "定", "义", "域",
        "超", "出", "范", "围", "无", "效", "计", "算", "结", "果", "值",
        "加", "减", "分", "号", "阶", "根", "平",
        "归", "左", "右", "括",
        "左括号", "右括号", "百分号", "除以", "次方", "平方", "阶乘", "根号",
        "等于", "归零", "清空", "语法错误", "定义域错误", "无效结果",
        "数值超出范围", "除数不能为零", "乘以", "乘以十的", "删除"
    )

    /** 删除键播报：删除 */
    val PHRASE_DELETE: List<Int> = listOf(DELETE_PHRASE)

    /** 结果播报前缀：等于 */
    val PHRASE_EQUALS: List<Int> = listOf(EQUALS_PHRASE)

    /** 清空（AC）操作播报：归零 */
    val PHRASE_CLEAR: List<Int> = listOf(CLEAR_TO_ZERO_PHRASE)

    /** 除数不能为零 */
    val PHRASE_DIVIDE_BY_ZERO: List<Int> = listOf(DIVIDE_BY_ZERO_PHRASE)

    /** 语法错误 */
    val PHRASE_SYNTAX_ERROR: List<Int> = listOf(SYNTAX_ERROR_PHRASE)

    /** 定义域错误 */
    val PHRASE_DOMAIN_ERROR: List<Int> = listOf(DOMAIN_ERROR_PHRASE)

    /** 无效结果 */
    val PHRASE_INVALID_RESULT: List<Int> = listOf(INVALID_RESULT_PHRASE)

    /** 数值超出范围 */
    val PHRASE_OUT_OF_RANGE: List<Int> = listOf(OUT_OF_RANGE_PHRASE)

    /** 片段 ID 对应的中文文本；越界返回空串。 */
    fun clipText(id: Int): String = TEXTS.getOrElse(id) { "" }

    /** 把片段序列拼成中文文本（用于测试、日志与无障碍文本）。 */
    fun textOf(tokens: List<Int>): String = tokens.joinToString("") { clipText(it) }

    /** 数字字符串 -> 中文文本，例如 "1234.5" -> "一千二百三十四点五"。 */
    fun chineseForNumber(input: String): String = textOf(tokensForNumber(input))

    /**
     * 数字字符串 -> 片段 ID 序列。
     *
     * 支持：
     * - 整数、小数（"3.14" -> 三点一四）
     * - 负号（"-12.5" -> 负十二点五）
     * - 分组分隔符（"1,234,567"）
     * - 科学计数法：输入本身带 E（"1.23E+10"）或绝对值 >= 1e12、< 1e-6 时，
     *   读作 "一点二三乘以十的十次方" / "一乘以十的负七次方"
     * - 无意义的前导零与小数末尾零会被忽略（"007" -> 七，"3.50" -> 三点五）
     *
     * 无法解析时返回空序列。
     */
    fun tokensForNumber(input: String): List<Int> {
        var s = input.trim()
        if (s.isEmpty()) return emptyList()
        s = s.replace(",", "").replace("_", "").replace(" ", "")
            .replace("\u00A0", "").replace("\u202F", "").replace("'", "")
        if (s.isEmpty()) return emptyList()

        var negative = false
        if (s.startsWith("-") || s.startsWith("−") || s.startsWith("－")) {
            negative = true
            s = s.substring(1)
        } else if (s.startsWith("+")) {
            s = s.substring(1)
        }
        if (s.isEmpty()) return emptyList()

        // 显式指数部分（E/e）
        var explicitExponent = 0
        var hasExplicitExponent = false
        val expIndex = s.indexOfFirst { it == 'e' || it == 'E' }
        if (expIndex >= 0) {
            val expPart = s.substring(expIndex + 1)
            val parsedExp = parseSignedInt(expPart) ?: return emptyList()
            explicitExponent = parsedExp
            hasExplicitExponent = true
            s = s.substring(0, expIndex)
        }

        val dotIndex = s.indexOf('.')
        var intPart = if (dotIndex >= 0) s.substring(0, dotIndex) else s
        var fracPart = if (dotIndex >= 0) s.substring(dotIndex + 1) else ""
        if (intPart.isEmpty() && fracPart.isEmpty()) return emptyList()
        if (intPart.any { it !in '0'..'9' } || fracPart.any { it !in '0'..'9' }) return emptyList()

        intPart = intPart.trimStart('0').ifEmpty { "0" }
        fracPart = fracPart.trimEnd('0')

        val combined = intPart + fracPart
        if (combined.all { it == '0' }) return listOf(ZERO)

        val leadingZeros = combined.indexOfFirst { it != '0' }
        val significantDigits = combined.substring(leadingZeros).trimEnd('0')
        val digitsBeforePoint = intPart.length - leadingZeros
        val exponent10 = digitsBeforePoint - 1 + explicitExponent

        val scientific = hasExplicitExponent || exponent10 >= 12 || exponent10 <= -7

        val tokens = mutableListOf<Int>()
        if (negative) tokens.add(NEGATIVE)

        if (scientific) {
            // 尾数：首位 . 其余有效数字
            tokens.add(ZERO + (significantDigits[0] - '0'))
            if (significantDigits.length > 1) {
                tokens.add(POINT)
                for (i in 1 until significantDigits.length) {
                    tokens.add(ZERO + (significantDigits[i] - '0'))
                }
            }
            // 乘以十的
            tokens.add(MULTIPLY_BY_TEN_OF_PHRASE)
            // 指数（可带负号）
            if (exponent10 < 0) {
                tokens.add(NEGATIVE)
                tokens.addAll(readInteger((-exponent10.toLong()).toString()))
            } else {
                tokens.addAll(readInteger(exponent10.toLong().toString()))
            }
            // 次方
            tokens.add(POWER_PHRASE)
        } else {
            tokens.addAll(readInteger(intPart))
            if (fracPart.isNotEmpty()) {
                tokens.add(POINT)
                for (c in fracPart) tokens.add(ZERO + (c - '0'))
            }
        }
        return tokens
    }

    /**
     * 按键报数：数字键（含其他数字字符）-> 对应数字；小数点 -> 点；负号 -> 负。
     * 其它按键返回空序列（不播报）。
     */
    fun tokensForDigitKey(key: String): List<Int> {
        val k = key.trim()
        if (k.length != 1) return emptyList()
        val c = k[0]
        val numeric = Character.getNumericValue(c)
        if (numeric in 0..9 && (c.isDigit() || c in '０'..'９')) {
            return listOf(ZERO + numeric)
        }
        return when (c) {
            '.', '．', '·', '。' -> listOf(POINT)
            '-', '−', '－' -> listOf(NEGATIVE)
            else -> emptyList()
        }
    }

    /**
     * 运算符 / 括号按键 -> 片段 ID 序列：
     * + 加、- 减、× 乘、÷ 除以、^ 次方、^2 平方、% 百分号、! 阶乘、√ 根号、
     * ( 左括号、) 右括号。
     * 其它符号返回空序列（不播报）。
     */
    fun tokensForOperatorKey(key: String): List<Int> = when (key.trim()) {
        "+", "＋" -> listOf(JIA)
        "-", "−", "－" -> listOf(JIAN)
        "×", "*", "＊" -> listOf(MULTIPLY)                    // 乘
        "÷", "/", "／" -> listOf(DIVIDED_BY_PHRASE)          // 除以
        "^" -> listOf(POWER_PHRASE)                          // 次方
        "^2" -> listOf(SQUARED_PHRASE)                       // 平方
        "%" -> listOf(PERCENT_SIGN_PHRASE)                   // 百分号
        "!" -> listOf(FACTORIAL_PHRASE)                      // 阶乘
        "√" -> listOf(SQUARE_ROOT_PHRASE)                    // 根号
        "(" -> listOf(LEFT_PARENTHESIS_PHRASE)               // 左括号
        ")" -> listOf(RIGHT_PARENTHESIS_PHRASE)              // 右括号
        else -> emptyList()
    }

    private fun parseSignedInt(text: String): Int? {
        if (text.isEmpty()) return null
        var t = text
        var sign = 1
        if (t.startsWith("-") || t.startsWith("−")) {
            sign = -1
            t = t.substring(1)
        } else if (t.startsWith("+")) {
            t = t.substring(1)
        }
        if (t.isEmpty() || t.length > 9 || t.any { it !in '0'..'9' }) return null
        return sign * t.toInt()
    }

    /** 读非负整数（任意位数，按四位分组：个/万/亿/万亿…）。 */
    private fun readInteger(raw: String): List<Int> {
        val digits = raw.trimStart('0').ifEmpty { "0" }
        if (digits == "0") return listOf(ZERO)

        // 从右往左每 4 位一组
        val groups = mutableListOf<Int>()
        var end = digits.length
        while (end > 0) {
            val start = maxOf(0, end - 4)
            groups.add(digits.substring(start, end).toInt())
            end = start
        }

        val out = mutableListOf<Int>()
        var started = false
        var zeroPending = false
        for (gi in groups.indices.reversed()) {
            val group = groups[gi]
            if (group == 0) {
                if (started) zeroPending = true
                continue
            }
            if (started && (zeroPending || group < 1000)) {
                out.add(ZERO)
            }
            out.addAll(readGroup(group, isLeadingGroup = !started))
            out.addAll(unitTokens(gi))
            started = true
            zeroPending = false
        }
        return out
    }

    /** 组内单位：索引 0=个，1=万，2=亿，3=万亿，4 及以上=亿亿。 */
    private fun unitTokens(groupIndex: Int): List<Int> = when (groupIndex) {
        0 -> emptyList()
        1 -> listOf(TEN_THOUSAND)
        2 -> listOf(HUNDRED_MILLION)
        3 -> listOf(TEN_THOUSAND, HUNDRED_MILLION)
        else -> listOf(HUNDRED_MILLION, HUNDRED_MILLION)
    }

    /** 读 1..9999 的四位组；isLeadingGroup 为真且该组是最高位时，10..19 读作 "十…" 而非 "一十…"。 */
    private fun readGroup(group: Int, isLeadingGroup: Boolean): List<Int> {
        val out = mutableListOf<Int>()
        val thousands = group / 1000
        val hundreds = (group / 100) % 10
        val tens = (group / 10) % 10
        val ones = group % 10

        var started = false
        var zeroPending = false

        if (thousands > 0) {
            out.add(ZERO + thousands)
            out.add(THOUSAND)
            started = true
        }
        if (hundreds > 0) {
            if (zeroPending) {
                out.add(ZERO)
                zeroPending = false
            }
            out.add(ZERO + hundreds)
            out.add(HUNDRED)
            started = true
        } else if (started) {
            zeroPending = true
        }
        if (tens > 0) {
            if (zeroPending) {
                out.add(ZERO)
                zeroPending = false
            }
            // 最高位的 10..19 读作 十/十一/…，不读 一十
            if (!(tens == 1 && !started && isLeadingGroup)) {
                out.add(ZERO + tens)
            }
            out.add(TEN)
            started = true
        } else if (started) {
            zeroPending = true
        }
        if (ones > 0) {
            if (zeroPending) {
                out.add(ZERO)
                zeroPending = false
            }
            out.add(ZERO + ones)
        }
        return out
    }
}
