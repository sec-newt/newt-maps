package io.github.secnewt.maps.nav

import org.junit.Assert.assertEquals
import org.junit.Test

class StopOrderTest {
    private val destination = 32.95 to -96.70

    @Test fun noOtherStopsLeavesNothingBeforeTheDestination() =
        assertEquals(emptyList<Pair<Double, Double>>(), StopOrder.stillAhead(listOf(destination), destination))

    @Test fun anEarlierStopStaysInOrder() {
        val gas = 32.90 to -96.65
        val food = 32.92 to -96.68
        assertEquals(listOf(gas, food), StopOrder.stillAhead(listOf(gas, food, destination), destination))
    }
}
