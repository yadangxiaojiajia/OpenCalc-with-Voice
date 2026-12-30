package com.darkempire78.opencalculator

import com.darkempire78.opencalculator.calculator.parser.ResultAnnotation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class ResultAnnotationTest {
    @Test
    fun thresholdsCoverChineseMagnitudeUnits() {
        assertNull(ResultAnnotation.annotationFor(BigDecimal("9999.99")))
        assertEquals("(万)", ResultAnnotation.annotationFor(BigDecimal("10000")))
        assertEquals("(千万)", ResultAnnotation.annotationFor(BigDecimal("99999999.99")))
        assertEquals("(亿)", ResultAnnotation.annotationFor(BigDecimal("100000000")))
        assertEquals("(万亿)", ResultAnnotation.annotationFor(BigDecimal("1000000000000")))
        assertEquals("(亿亿)", ResultAnnotation.annotationFor(BigDecimal("10000000000000000")))
        assertNull(ResultAnnotation.annotationFor(BigDecimal("100000000000000000000")))
    }

    @Test
    fun negativeNumbersUseAbsoluteValue() {
        assertEquals("(万)", ResultAnnotation.annotationFor(BigDecimal("-10000.5")))
        assertEquals("(亿)", ResultAnnotation.annotationFor(BigDecimal("-100000000")))
        assertNull(ResultAnnotation.annotationFor(BigDecimal("-9999.99")))
    }

    @Test
    fun formattedNumbersUseIntegerMagnitudeRegardlessOfDecimals() {
        assertEquals(
            "(万)",
            ResultAnnotation.annotationForDisplay("10,000.00", ".", ",")
        )
        assertEquals(
            "(十亿)",
            ResultAnnotation.annotationForDisplay("1.234.567.890,12", ",", ".")
        )
        assertEquals(
            "(亿)",
            ResultAnnotation.annotationForDisplay("1.23E+8", ".", ",")
        )
    }
}
