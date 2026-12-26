package io.github.secnewt.maps.saved

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RecentPlacesTest {

    @get:Rule val folder = TemporaryFolder()
    private val file: File get() = File(folder.root, "recent.json")

    private val tacos = SavedPlace("Taco place", 32.90, -96.60, "100 Elm St")
    private val hardware = SavedPlace("Example Hardware", 32.95, -96.65)

    @Test fun newestFirstAndKeptBetweenRuns() {
        RecentPlaces(file).apply {
            add(tacos)
            add(hardware)
        }
        assertEquals(listOf(hardware, tacos), RecentPlaces(file).places)
    }

    @Test fun pickingAgainMovesItUpInsteadOfShowingTwice() {
        val recent = RecentPlaces(file).apply {
            add(tacos)
            add(hardware)
            add(tacos.copy(lat = tacos.lat + 0.0001))
        }
        assertEquals(listOf("Taco place", "Example Hardware"), recent.places.map { it.name })
    }

    @Test fun shopsNextDoorBothStay() {
        val recent = RecentPlaces(file).apply {
            add(tacos)
            add(hardware.copy(lat = tacos.lat + 0.0001, lng = tacos.lng))
        }
        assertEquals(listOf("Example Hardware", "Taco place"), recent.places.map { it.name })
    }

    @Test fun aFailedWriteDoesNotCrash() {
        val recent = RecentPlaces(File(folder.newFolder("gone"), "sub/recent.json"))
        recent.add(tacos)
        assertEquals(listOf(tacos), recent.places)
    }

    @Test fun keepsOnlyTheLastFew() {
        val recent = RecentPlaces(file, max = 3)
        (1..5).forEach { recent.add(SavedPlace("Place $it", 32.0 + it, -96.0)) }
        assertEquals(listOf("Place 5", "Place 4", "Place 3"), recent.places.map { it.name })
    }

    @Test fun clearForgetsThemForGood() {
        RecentPlaces(file).apply {
            add(tacos)
            clear()
        }
        assertTrue(RecentPlaces(file).places.isEmpty())
    }

    @Test fun damagedFileStartsEmpty() {
        file.writeText("not json")
        assertTrue(RecentPlaces(file).places.isEmpty())
    }
}
