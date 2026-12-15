package com.camidefteri.app.domain

import android.icu.util.IslamicCalendar
import com.batoulapps.adhan.CalculationMethod
import com.batoulapps.adhan.CalculationParameters
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.Madhab
import com.batoulapps.adhan.PrayerTimes
import com.batoulapps.adhan.data.DateComponents
import com.camidefteri.app.data.db.PrayerName
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

data class DailyPrayerTimes(
    val fajr: Instant,
    val sunrise: Instant,
    val dhuhr: Instant,
    val asr: Instant,
    val maghrib: Instant,
    val isha: Instant,
)

object PrayerTimesHelper {
    val ZONE: ZoneId = ZoneId.of("Europe/Istanbul")

    /** Parameters close to Diyanet's: Fajr 18°, Isha 17°, plus Diyanet's temkin offsets. */
    private fun params(): CalculationParameters =
        CalculationMethod.OTHER.parameters.apply {
            fajrAngle = 18.0
            ishaAngle = 17.0
            madhab = Madhab.SHAFI
            methodAdjustments.sunrise = -7
            methodAdjustments.dhuhr = 5
            methodAdjustments.asr = 4
            methodAdjustments.maghrib = 7
        }

    fun forDate(lat: Double, lon: Double, date: LocalDate): DailyPrayerTimes {
        val pt = PrayerTimes(
            Coordinates(lat, lon),
            DateComponents(date.year, date.monthValue, date.dayOfMonth),
            params(),
        )
        return DailyPrayerTimes(
            pt.fajr.toInstant(), pt.sunrise.toInstant(), pt.dhuhr.toInstant(),
            pt.asr.toInstant(), pt.maghrib.toInstant(), pt.isha.toInstant(),
        )
    }

    /**
     * Which prayer's time it is at [instant]. Before today's Fajr it is still last night's
     * Isha; between sunrise and Dhuhr there is no obligatory prayer (NAFL).
     */
    fun prayerAt(lat: Double, lon: Double, instant: Instant): PrayerName {
        val today = forDate(lat, lon, instant.atZone(ZONE).toLocalDate())
        return when {
            instant < today.fajr -> PrayerName.ISHA
            instant < today.sunrise -> PrayerName.FAJR
            instant < today.dhuhr -> PrayerName.NAFL
            instant < today.asr -> PrayerName.DHUHR
            instant < today.maghrib -> PrayerName.ASR
            instant < today.isha -> PrayerName.MAGHRIB
            else -> PrayerName.ISHA
        }
    }

    fun isFriday(instant: Instant): Boolean =
        instant.atZone(ZONE).dayOfWeek == DayOfWeek.FRIDAY

    /**
     * True during the nights of Ramadan. The Islamic day starts at sunset, so an evening
     * (Isha/Tarawih) check-in belongs to the next civil day.
     */
    fun isRamadanNight(instant: Instant): Boolean {
        var t: ZonedDateTime = instant.atZone(ZONE)
        if (t.hour >= 12) t = t.plusDays(1)
        val cal = IslamicCalendar()
        cal.calculationType = IslamicCalendar.CalculationType.ISLAMIC_UMALQURA
        cal.timeInMillis = t.toInstant().toEpochMilli()
        return cal.get(IslamicCalendar.MONTH) == IslamicCalendar.RAMADAN
    }
}
