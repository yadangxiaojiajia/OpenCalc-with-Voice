package com.darkempire78.opencalculator.calculator.parser

object NumberFormatter {
    fun format(
        text: String,
        decimalSeparatorSymbol: String,
        groupingSeparatorSymbol: String,
        useGrouping: Boolean = true
    ): String {
        val textNoSeparator = removeSeparators(text, groupingSeparatorSymbol)
        val numbersList = extractString(textNoSeparator, decimalSeparatorSymbol)
        val numbersWithSeparators =
            addSeparators(numbersList, decimalSeparatorSymbol, groupingSeparatorSymbol, useGrouping)

        val newString = StringBuilder()
        for (item in numbersWithSeparators) {
            newString.append(item)
        }
        return newString.toString()
    }

    private fun extractString(text: String, decimalSeparatorSymbol: String): List<String> {
        val result = mutableListOf<String>()
        var currentNumber = StringBuilder()

        for (char in text) {
            when {
                char.isDigit() || char == decimalSeparatorSymbol.single() -> {
                    currentNumber.append(char)
                }
                else -> {
                    if (currentNumber.isNotEmpty()) {
                        result.add(currentNumber.toString())
                        currentNumber = StringBuilder()
                    }
                    result.add(char.toString())
                }
            }
        }

        if (currentNumber.isNotEmpty()) {
            result.add(currentNumber.toString())
        }
        return result
    }

    private fun addSeparators(
        numbersList: List<String>,
        decimalSeparatorSymbol: String,
        groupingSeparatorSymbol: String,
        useGrouping: Boolean
    ): List<String> {
        return numbersList.map {
            if (it.contains(decimalSeparatorSymbol)) {
                if (it.first() == decimalSeparatorSymbol[0]) {
                    it
                } else {
                    val integersPart = it.substring(0, it.indexOf(decimalSeparatorSymbol))
                    val fractions = it.substring(it.indexOf(decimalSeparatorSymbol) + 1)
                    formatIntegers(
                        integersPart,
                        groupingSeparatorSymbol,
                        useGrouping
                    ) + decimalSeparatorSymbol + fractions
                }
            } else {
                formatIntegers(it, groupingSeparatorSymbol, useGrouping)
            }
        }
    }

    private fun formatIntegers(
        integers: String,
        groupingSeparatorSymbol: String,
        useGrouping: Boolean
    ): String {
        if (!useGrouping) return integers
        return integers.reversed()
            .chunked(3)
            .joinToString(groupingSeparatorSymbol)
            .reversed()
    }

    private fun removeSeparators(text: String, groupingSeparatorSymbol: String): String =
        text.replace(groupingSeparatorSymbol, "")
}
