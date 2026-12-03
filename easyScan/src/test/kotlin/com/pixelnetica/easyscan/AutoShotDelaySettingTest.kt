package com.pixelnetica.easyscan

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutoShotDelaySettingTest {
    @Test
    fun missingAndInvalidValuesUseOneSecond() {
        assertEquals(1_000, AppSettings.getDefaultInstance().resolvedAutoShotDelayMillis())
        for (invalid in listOf(-1, 10_001)) {
            assertEquals(1_000, AppSettings.newBuilder().setAutoShotDelayMillis(invalid).build().resolvedAutoShotDelayMillis())
        }
    }

    @Test
    fun explicitZeroAndSavedDelaySurviveAnotherSettingsEdit() {
        for (millis in listOf(0, 3_000, 10_000)) {
            val saved = AppSettings.newBuilder().setAutoShotDelayMillis(millis).build()
            val edited = AppSettings.parseFrom(saved.toByteArray()).toBuilder().setDynamicColors(true).build()
            assertEquals(millis, edited.resolvedAutoShotDelayMillis())
        }
    }

    @Test
    fun decimalInputUsesTheCurrentLocale() {
        val german = AutoShotDelayFormat(Locale.GERMANY)
        assertEquals("0,125", german.format(125))
        assertEquals(125, german.parse("0,125"))
        assertEquals(10_000, german.parse("10,000"))
        val english = AutoShotDelayFormat(Locale.US)
        for (invalid in listOf("", "-0.5", "10.001", "0.1234", "1,000", "1x")) {
            assertNull(invalid, english.parse(invalid))
        }
    }
}
