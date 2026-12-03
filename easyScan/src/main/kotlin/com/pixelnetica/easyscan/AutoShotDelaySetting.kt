package com.pixelnetica.easyscan

import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.NumberFormat
import java.text.ParsePosition
import java.util.Locale

internal const val DEFAULT_AUTO_SHOT_DELAY_MILLIS = 1_000
private const val MAX_AUTO_SHOT_DELAY_MILLIS = 10_000

internal fun AppSettings.resolvedAutoShotDelayMillis(): Int =
    if (hasAutoShotDelayMillis() && autoShotDelayMillis in 0..MAX_AUTO_SHOT_DELAY_MILLIS) {
        autoShotDelayMillis
    } else {
        DEFAULT_AUTO_SHOT_DELAY_MILLIS
    }

internal class AutoShotDelayFormat(locale: Locale) {
    private val seconds = (NumberFormat.getNumberInstance(locale) as DecimalFormat).apply {
        isGroupingUsed = false
        isParseBigDecimal = true
        maximumFractionDigits = 3
    }

    fun format(millis: Int): String = seconds.format(BigDecimal.valueOf(millis.toLong(), 3))

    fun parse(value: String): Int? {
        val text = value.trim()
        val position = ParsePosition(0)
        val number = seconds.parse(text, position) as? BigDecimal ?: return null
        if (position.index != text.length || number.scale() > 3) return null
        val millis = number.movePointRight(3)
        if (millis.signum() < 0 || millis > BigDecimal.valueOf(MAX_AUTO_SHOT_DELAY_MILLIS.toLong())) {
            return null
        }
        return millis.toInt()
    }
}
