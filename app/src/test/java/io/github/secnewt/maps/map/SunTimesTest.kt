package io.github.secnewt.maps.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class SunTimesTest {
    // Downtown Dallas.
    private val lat = 32.78
    private val lng = -96.80

    @Test fun summerAfternoonIsDay() = assertFalse(SunTimes.isNight(lat, lng, Instant.parse("2026-06-21T18:00:00Z")))

    @Test fun summerAfterMidnightIsNight() = assertTrue(SunTimes.isNight(lat, lng, Instant.parse("2026-06-21T06:00:00Z")))

    // Sunset there on the shortest day is about 17:25 local (23:25 UTC).
    @Test fun winterBeforeSunsetIsDay() = assertFalse(SunTimes.isNight(lat, lng, Instant.parse("2026-12-21T23:05:00Z")))

    @Test fun winterAfterSunsetIsNight() = assertTrue(SunTimes.isNight(lat, lng, Instant.parse("2026-12-21T23:45:00Z")))

    // Sunrise there on the longest day is about 06:20 local (11:20 UTC).
    @Test fun summerBeforeSunriseIsNight() = assertTrue(SunTimes.isNight(lat, lng, Instant.parse("2026-06-21T11:00:00Z")))

    @Test fun summerAfterSunriseIsDay() = assertFalse(SunTimes.isNight(lat, lng, Instant.parse("2026-06-21T11:40:00Z")))

    @Test fun highSunAtNoonInSummer() = assertEquals(80.7, SunTimes.elevation(lat, lng, Instant.parse("2026-06-21T18:27:00Z")), 1.0)
}
