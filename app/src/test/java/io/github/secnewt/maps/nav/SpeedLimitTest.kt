package io.github.secnewt.maps.nav

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SpeedLimitTest {
    @Test fun mphSignAsIs() = assertEquals(40, SpeedLimit.mph("""{"maxspeed":{"speed":40,"unit":"mph"},"speed":12.1}"""))

    @Test fun kmhSignInMphToTheNearestFive() = assertEquals(30, SpeedLimit.mph("""{"maxspeed":{"speed":48,"unit":"km/h"}}"""))

    @Test fun oddKmhLimitKeepsItsOwnNumber() = assertEquals(33, SpeedLimit.mph("""{"maxspeed":{"speed":53,"unit":"km/h"}}"""))

    @Test fun unknownLimitHides() = assertNull(SpeedLimit.mph("""{"maxspeed":{"unknown":true}}"""))

    @Test fun noLimitHides() = assertNull(SpeedLimit.mph("""{"maxspeed":{"none":true}}"""))

    @Test fun noAnnotationHides() = assertNull(SpeedLimit.mph(null))

    @Test fun brokenAnnotationHides() = assertNull(SpeedLimit.mph("not json"))

    @Test fun gpsSpeedInMph() = assertEquals(45, SpeedLimit.mphFromMetersPerSecond(20.1))

    @Test fun noGpsSpeedHides() = assertNull(SpeedLimit.mphFromMetersPerSecond(null))

    @Test fun fiveOverIsOver() = assertTrue(SpeedLimit.isOver(45, 40))

    @Test fun fourOverIsNot() = assertFalse(SpeedLimit.isOver(44, 40))

    @Test fun onceOverStaysOverUntilThreeOver() {
        assertTrue(SpeedLimit.isOver(43, 40, wasOver = true))
        assertFalse(SpeedLimit.isOver(42, 40, wasOver = true))
    }

    @Test fun unknownLimitIsNeverOver() = assertFalse(SpeedLimit.isOver(90, null))
}
