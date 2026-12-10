// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.io

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.util.Locale
import java.util.TimeZone

class DateUtilPdfDateTest {

    private lateinit var originalTimeZone: TimeZone
    private lateinit var originalLocale: Locale

    @Before
    fun useUtc() {
        originalTimeZone = TimeZone.getDefault()
        originalLocale = Locale.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        Locale.setDefault(Locale.ROOT)
    }

    @After
    fun restoreDefaults() {
        TimeZone.setDefault(originalTimeZone)
        Locale.setDefault(originalLocale)
    }

    @Test
    fun yearOnlyDefaultsToJanuaryFirst() {
        assertEquals("2024-01-01", convertDateString("D:2024"))
    }

    @Test
    fun dayBeyondFebruaryClampsToLeapDay() {
        assertEquals("2024-02-29", convertDateString("D:20240231"))
    }

    @Test
    fun positiveOffsetSubtractsHoursAndMinutes() {
        assertEquals("2024-01-15 05:00", convertDateString("D:20240115103000+05'30'"))
    }

    @Test
    fun zuluOffsetKeepsTheUtcTime() {
        assertEquals("2024-01-15 10:30", convertDateString("D:20240115103000Z"))
    }

    @Test
    fun negativeOffsetMovesTheTimeIntoTheNextUtcDay() {
        assertEquals("2024-01-16 04:30", convertDateString("D:20240115203000-08'00'"))
    }

    @Test
    fun invalidOffsetIsIgnoredWithoutRejectingTheDate() {
        assertEquals("2024-01-15 10:30", convertDateString("D:20240115103000+25'00'"))
    }

    @Test
    fun offsetsWithoutATimePartLeaveTheDateUnchanged() {
        assertEquals("2024-01-15", convertDateString("D:20240115Z"))
        assertEquals("2024-01-15", convertDateString("D:20240115+05'30'"))
    }

    @Test
    fun monthZeroClampsToJanuary() {
        assertEquals("2024-01-15", convertDateString("D:20240015"))
    }

    @Test
    fun secondSixtyClampsWithoutRollingIntoTheNextMinute() {
        assertEquals("2024-01-15 10:30", convertDateString("D:20240115103060"))
    }

    @Test
    fun incompleteYearsAndNonDatesAreRejected() {
        assertNull(convertDateString("D:202"))
        assertNull(convertDateString("garbage"))
    }

    @Test
    fun arabicEgyptLocaleStillProducesAsciiDigits() {
        Locale.setDefault(Locale.forLanguageTag("ar-EG"))
        assertEquals("2024-01-15", convertDateString("D:20240115"))
        assertEquals("2024-01-15 05:00", convertDateString("D:20240115103000+05'30'"))
    }

    @Test
    fun localizeDigitsWritesTheDigitsOfTheGivenLocale() {
        assertEquals("\u0662\u0660\u0662\u0666-\u0661\u0661-\u0661\u0665 \u0660\u0664:\u0664\u0669", localizeDigits("2026-11-15 04:49", Locale.forLanguageTag("ar-EG")))
        assertEquals("\u06F2\u06F0\u06F2\u06F6-\u06F1\u06F1-\u06F1\u06F5 \u06F0\u06F4:\u06F4\u06F9", localizeDigits("2026-11-15 04:49", Locale.forLanguageTag("fa-IR")))
        assertEquals("2026-11-15 04:49", localizeDigits("2026-11-15 04:49", Locale.US))
    }

    @Test
    fun localizeDigitsMatchesTheDigitsOfAFormattedCount() {
        for (tag in listOf("ar-EG", "fa-IR", "ar", "hi-IN", "en-US", "de-DE")) {
            val locale = Locale.forLanguageTag(tag)
            assertEquals(tag, String.format(locale, "%d", 1234567890), localizeDigits("1234567890", locale))
        }
    }

    @Test
    fun localizeDateUsesSlashesForArabicOnly() {
        assertEquals("\u0662\u0660\u0662\u0666/\u0661\u0661/\u0661\u0665 \u0660\u0664:\u0664\u0669", localizeDate("2026-11-15 04:49", Locale.forLanguageTag("ar-EG")))
        assertEquals(localizeDigits("2026/11/15", Locale.forLanguageTag("ar")), localizeDate("2026-11-15", Locale.forLanguageTag("ar")))
        assertEquals("\u06F2\u06F0\u06F2\u06F6-\u06F1\u06F1-\u06F1\u06F5", localizeDate("2026-11-15", Locale.forLanguageTag("fa-IR")))
        assertEquals("2026-11-15 04:49", localizeDate("2026-11-15 04:49", Locale.US))
    }
}
