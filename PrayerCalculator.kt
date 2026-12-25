package com.microtec.tvlauncher.prayer

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.*

/**
 * Offline prayer calculation (Umm al-Qura convention used in Saudi Arabia):
 * Fajr 18.5 degrees, Isha = Maghrib + 90 minutes, Asr shadow factor 1.
 * Pure local solar maths: no network, no audio, no adhan, no alarms.
 */
object PrayerCalculator {
    data class DayTimes(val fajr: Int, val dhuhr: Int, val asr: Int, val maghrib: Int, val isha: Int) {
        fun ordered(): List<Pair<String, Int>> = listOf(
            "Fajr" to fajr, "Dhuhr" to dhuhr, "Asr" to asr, "Maghrib" to maghrib, "Isha" to isha
        )
    }

    fun calculate(lat: Double, lon: Double, timeZoneId: String, date: Calendar): DayTimes {
        val tz = TimeZone.getTimeZone(timeZoneId)
        val offsetHours = tz.getOffset(date.timeInMillis) / 3_600_000.0
        val year = date.get(Calendar.YEAR); val month = date.get(Calendar.MONTH) + 1; val day = date.get(Calendar.DAY_OF_MONTH)
        val jd = julian(year, month, day) - lon / (15.0 * 24.0)
        val (decl, eqTime) = sunPosition(jd)
        val noon = fixHour(12.0 - eqTime)
        fun hourAngleTime(angleDeg: Double, morning: Boolean): Double {
            val cosH = (-sin(rad(angleDeg)) - sin(rad(decl)) * sin(rad(lat))) / (cos(rad(decl)) * cos(rad(lat)))
            val h = deg(acos(cosH.coerceIn(-1.0, 1.0))) / 15.0
            return if (morning) noon - h else noon + h
        }
        val fajr = hourAngleTime(18.5, true)
        val sunrise = hourAngleTime(0.833, true)
        val sunset = hourAngleTime(0.833, false)
        // Asr (factor 1): sun altitude whose shadow equals object height + noon shadow.
        val asrAngle = -deg(atan(1.0 / (1.0 + tan(rad(abs(lat - decl))))))
        val asr = hourAngleTime(asrAngle, false)
        fun toMinutes(hoursLocalSolar: Double): Int {
            val local = fixHour(hoursLocalSolar + offsetHours - lon / 15.0)
            return ((local * 60.0).roundToInt() % 1440 + 1440) % 1440
        }
        val maghribMin = toMinutes(sunset)
        return DayTimes(
            fajr = toMinutes(fajr),
            dhuhr = toMinutes(noon),
            asr = toMinutes(asr),
            maghrib = maghribMin,
            isha = (maghribMin + 90) % 1440
        )
    }

    /** Daily offline cache keyed by date + coordinates; recalculates only when either changes. */
    fun cachedOrCalculate(context: android.content.Context, lat: Double, lon: Double, tzId: String, now: Calendar): DayTimes {
        val prefs = context.getSharedPreferences("prayer_cache", android.content.Context.MODE_PRIVATE)
        val key = "%04d-%02d-%02d|%.4f|%.4f|%s".format(now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH), lat, lon, tzId)
        if (prefs.getString("key", null) == key) {
            val parts = prefs.getString("times", null)?.split(",")?.mapNotNull { it.toIntOrNull() }
            if (parts != null && parts.size == 5) return DayTimes(parts[0], parts[1], parts[2], parts[3], parts[4])
        }
        val times = calculate(lat, lon, tzId, now)
        prefs.edit().putString("key", key)
            .putString("times", listOf(times.fajr, times.dhuhr, times.asr, times.maghrib, times.isha).joinToString(","))
            .apply()
        return times
    }

    fun format(minutes: Int): String = "%02d:%02d".format(minutes / 60, minutes % 60)

    private fun julian(y0: Int, m0: Int, d: Int): Double {
        var y = y0; var m = m0
        if (m <= 2) { y -= 1; m += 12 }
        val a = floor(y / 100.0); val b = 2 - a + floor(a / 4.0)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + d + b - 1524.5
    }
    private fun sunPosition(jd: Double): Pair<Double, Double> {
        val d = jd - 2451545.0
        val g = fixAngle(357.529 + 0.98560028 * d)
        val q = fixAngle(280.459 + 0.98564736 * d)
        val l = fixAngle(q + 1.915 * sin(rad(g)) + 0.020 * sin(rad(2 * g)))
        val e = 23.439 - 0.00000036 * d
        val ra = fixHour(deg(atan2(cos(rad(e)) * sin(rad(l)), cos(rad(l)))) / 15.0)
        val decl = deg(asin(sin(rad(e)) * sin(rad(l))))
        val eqTime = q / 15.0 - ra
        return decl to eqTime
    }
    private fun rad(d: Double) = d * PI / 180.0
    private fun deg(r: Double) = r * 180.0 / PI
    private fun fixAngle(a: Double): Double { var x = a % 360.0; if (x < 0) x += 360.0; return x }
    private fun fixHour(h: Double): Double { var x = h % 24.0; if (x < 0) x += 24.0; return x }
}
