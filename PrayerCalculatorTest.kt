package com.microtec.tvlauncher

import com.microtec.tvlauncher.prayer.PrayerCalculator
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class PrayerCalculatorTest {
    @Test fun alThuqbahWinterDayIsPlausibleAndOrdered() {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Riyadh")).apply {
            set(2026, Calendar.DECEMBER, 25, 12, 0, 0)
        }
        val t = PrayerCalculator.calculate(26.26022, 50.20486, "Asia/Riyadh", cal)
        // Sanity ranges for Al Khobar in late December (Umm al-Qura), not a substitute
        // for checking against the official local timetable on the target TV.
        assertTrue("Fajr ${t.fajr}", t.fajr in (4 * 60 + 45)..(5 * 60 + 30))
        assertTrue("Dhuhr ${t.dhuhr}", t.dhuhr in (11 * 60 + 25)..(11 * 60 + 55))
        assertTrue("Asr ${t.asr}", t.asr in (14 * 60 + 30)..(15 * 60 + 5))
        assertTrue("Maghrib ${t.maghrib}", t.maghrib in (16 * 60 + 50)..(17 * 60 + 25))
        assertTrue(t.fajr < t.dhuhr && t.dhuhr < t.asr && t.asr < t.maghrib && t.maghrib < t.isha)
        assertTrue(t.isha - t.maghrib == 90)
    }
}
