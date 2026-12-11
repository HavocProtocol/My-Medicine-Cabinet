package com.example.boxscan

import com.example.boxscan.parsing.DateParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DateParserTest {

    private val fixedNow = LocalDate.of(2026, 3, 15)
    private val parser = DateParser(referenceDate = fixedNow)

    @Test
    fun parsesMonthYearFormatsAndNormalizesExpiryToFirstDayOfMonth() {
        // Non-leap February -> 02/2027, normalized to 1st of month
        val feb2027 = parser.parseDate("02/2027", isExpiry = true)
        assertNotNull(feb2027)
        assertEquals("2027-02-01", feb2027!!.isoDate)
        assertEquals("02/2027", feb2027.monthYearText)
        assertEquals("02/2027", feb2027.displayText)
        assertTrue(feb2027.isMonthOnly)

        // Leap year February -> 02/2028, normalized to 1st of month
        val feb2028 = parser.parseDate("02/2028", isExpiry = true)
        assertNotNull(feb2028)
        assertEquals("2028-02-01", feb2028!!.isoDate)
        assertEquals("02/2028", feb2028.monthYearText)

        // 2-digit year MM-YY: 01/26 -> 01/2026 (2026-01-01)
        val jan26 = parser.parseDate("01/26", isExpiry = true)
        assertNotNull(jan26)
        assertEquals("2026-01-01", jan26!!.isoDate)
        assertEquals("01/2026", jan26.monthYearText)

        // Manufacturing date with month-only normalizes to first day of month
        val mfgJan26 = parser.parseDate("01/2025", isExpiry = false)
        assertNotNull(mfgJan26)
        assertEquals("2025-01-01", mfgJan26!!.isoDate)
    }

    @Test
    fun parsesFullDayMonthYearAndIsoFormatsAsMonthYearForExpiry() {
        val dmy = parser.parseDate("15/08/2027", isExpiry = true)
        assertNotNull(dmy)
        assertEquals("2027-08-01", dmy!!.isoDate)
        assertEquals("08/2027", dmy.monthYearText)

        val ymd = parser.parseDate("2028/11/30", isExpiry = true)
        assertNotNull(ymd)
        assertEquals("2028-11-01", ymd!!.isoDate)
        assertEquals("11/2028", ymd.monthYearText)

        val ym = parser.parseDate("2027-09", isExpiry = true)
        assertNotNull(ym)
        assertEquals("2027-09-01", ym!!.isoDate)
        assertEquals("09/2027", ym.monthYearText)
    }

    @Test
    fun parsesEnglishAndArabicMonthNames() {
        val eng = parser.parseDate("AUG 2027", isExpiry = true)
        assertNotNull(eng)
        assertEquals("08/2027", eng!!.monthYearText)

        val engShort = parser.parseDate("DEC-28", isExpiry = true)
        assertNotNull(engShort)
        assertEquals("12/2028", engShort!!.monthYearText)

        val araGregorian = parser.parseDate("أغسطس ٢٠٢٧", isExpiry = true)
        assertNotNull(araGregorian)
        assertEquals("08/2027", araGregorian!!.monthYearText)

        val araLevantine = parser.parseDate("كانون الأول 2027", isExpiry = true)
        assertNotNull(araLevantine)
        assertEquals("12/2027", araLevantine!!.monthYearText)
    }

    @Test
    fun rejectsInvalidMonthsDaysAndFarFutureDates() {
        assertNull(parser.parseDate("13/2026", isExpiry = true))
        assertNull(parser.parseDate("00/2026", isExpiry = true))
        assertNull(parser.parseDate("32/01/2026", isExpiry = true))
        // More than 10 years after fixedNow (2026-03-15 -> max 2036-03-15)
        assertNull(parser.parseDate("05/2039", isExpiry = true))
    }
}
