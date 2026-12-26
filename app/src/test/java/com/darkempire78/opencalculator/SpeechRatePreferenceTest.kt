package com.darkempire78.opencalculator

import com.darkempire78.opencalculator.util.LocalVoiceSpeaker
import com.darkempire78.opencalculator.util.SpeechRatePreference
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechRatePreferenceTest {

    @Test
    fun sixPresetsWithExpectedLabelsAndRates() {
        assertEquals(6, SpeechRatePreference.PRESETS.size)
        assertEquals(listOf("0.6x", "0.8x", "1.0x", "1.25x", "1.5x", "2.0x"), SpeechRatePreference.labels().toList())
        assertEquals(listOf("0", "1", "2", "3", "4", "5"), SpeechRatePreference.values().toList())
        assertEquals(0.6f, SpeechRatePreference.rateOf(0), 0.0001f)
        assertEquals(1.0f, SpeechRatePreference.rateOf(2), 0.0001f)
        assertEquals(2.0f, SpeechRatePreference.rateOf(5), 0.0001f)
        assertEquals("1.0x", SpeechRatePreference.labelOf(SpeechRatePreference.DEFAULT_PRESET))
    }

    @Test
    fun invalidPresetsFallBackToDefault() {
        assertEquals(2, SpeechRatePreference.DEFAULT_PRESET)
        assertEquals(0, SpeechRatePreference.clamp(-3))
        assertEquals(5, SpeechRatePreference.clamp(99))
        assertEquals(2, SpeechRatePreference.fromValue(null))
        assertEquals(2, SpeechRatePreference.fromValue("not-a-number"))
        assertEquals(4, SpeechRatePreference.fromValue("4"))
    }

    @Test
    fun clipAssetPathsFollowVoiceLayout() {
        assertEquals("voice/rate2/t01.pcm", LocalVoiceSpeaker.clipAssetPath(2, 1))
        assertEquals("voice/rate0/t49.pcm", LocalVoiceSpeaker.clipAssetPath(0, 49))
        // 越界档位收敛到合法范围
        assertEquals("voice/rate5/t10.pcm", LocalVoiceSpeaker.clipAssetPath(9, 10))
        assertEquals("voice/rate0/t10.pcm", LocalVoiceSpeaker.clipAssetPath(-1, 10))
    }
}
