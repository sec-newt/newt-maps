package io.github.secnewt.maps.map

import java.time.Instant
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Whether it's dark out at a place, worked out on the phone from the date and where the map
 * is (the sun's height in the sky). Nothing is looked up anywhere.
 */
object SunTimes {

    /** The sun's height above the horizon, in degrees, at [lat], [lng] at [time]. Good to about a degree. */
    fun elevation(lat: Double, lng: Double, time: Instant): Double {
        // Days since noon on 1 January 2000 (UTC), then the usual low-precision sun position.
        val d = time.toEpochMilli() / 86_400_000.0 + 2_440_587.5 - 2_451_545.0
        val g = Math.toRadians(357.529 + 0.98560028 * d)
        val q = 280.459 + 0.98564736 * d
        val l = Math.toRadians(q + 1.915 * sin(g) + 0.020 * sin(2 * g))
        val e = Math.toRadians(23.439 - 0.00000036 * d)
        val rightAscension = Math.toDegrees(atan2(cos(e) * sin(l), cos(l)))
        val declination = asin(sin(e) * sin(l))
        val siderealDegrees = (18.697374558 + 24.06570982441908 * d) * 15.0
        val hourAngle = Math.toRadians(siderealDegrees + lng - rightAscension)
        val latRad = Math.toRadians(lat)
        return Math.toDegrees(asin(sin(latRad) * sin(declination) + cos(latRad) * cos(declination) * cos(hourAngle)))
    }

    /** Night: the sun has set (its top below the horizon, as sunset times count it). */
    fun isNight(lat: Double, lng: Double, time: Instant = Instant.now()): Boolean = elevation(lat, lng, time) < -0.833
}
