package io.github.secnewt.maps.nav

import org.junit.Assert.assertEquals
import org.junit.Test

class StopOrderTest {
    private val destination = 32.95 to -96.70

    private val here = 32.80 to -96.70

    @Test fun noOtherStopsLeavesNothingBeforeTheDestination() =
        assertEquals(emptyList<Pair<Double, Double>>(), StopOrder.stillAhead(listOf(destination)))

    @Test fun theDestinationIsDroppedEvenWhenTheServerMovedIt() =
        assertEquals(emptyList<Pair<Double, Double>>(), StopOrder.stillAhead(listOf(32.951 to -96.702)))

    @Test fun earlierStopsStayInOrder() {
        val gas = 32.85 to -96.70
        assertEquals(listOf(gas), StopOrder.stillAhead(listOf(gas, destination)))
    }

    // Heading north from here to the destination, with gas already added near the start.
    private val gas = 32.82 to -96.70

    @Test fun aStopNearTheEndGoesAfterAnEarlierOne() =
        assertEquals(listOf(gas, 32.94 to -96.70), StopOrder.insert(here, listOf(gas), destination, 32.94 to -96.70))

    @Test fun aStopNearTheStartGoesFirst() =
        assertEquals(listOf(32.81 to -96.70, gas), StopOrder.insert(here, listOf(gas), destination, 32.81 to -96.70))

    @Test fun theFirstStopGoesBeforeTheDestination() =
        assertEquals(listOf(gas), StopOrder.insert(here, emptyList(), destination, gas))
}
