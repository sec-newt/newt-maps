package io.github.secnewt.maps.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import io.github.secnewt.maps.search.SearchHit
import io.github.secnewt.test.newtScreenshot
import io.github.secnewt.ui.NewtTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The buttons and cards over the map. The map itself can't draw here (it needs the phone's
 * graphics), so a plain stand-in takes its place; the emulator test screenshots the real one.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class MapScreenTest {

    @get:Rule val composeRule = createComposeRule()

    private val street = MapCard.Street("Main Street", "Street", null)
    private val place = MapCard.Place("The Catch, 5949 Broadway Blvd", 32.86791, -96.63412)

    @Composable
    private fun Screen(
        card: MapCard?,
        onZoomIn: () -> Unit = {},
        onClose: () -> Unit = {},
        preview: RoutePreview? = null,
        guidance: Guidance? = null,
        onStart: () -> Unit = {},
        onDirections: (MapCard.Place) -> Unit = {},
        onPick: (SearchHit) -> Unit = {},
        placeSaved: Boolean = false,
        placeIsHome: Boolean = false,
        onSave: (MapCard.Place, String) -> Unit = { _, _ -> },
        onRemove: (MapCard.Place) -> Unit = {},
        onSetHome: (MapCard.Place) -> Unit = {},
        onHome: () -> Unit = {},
        avoid: AvoidActions = AvoidActions(),
        onAvoidRoad: (MapCard.AvoidRoad) -> Unit = {},
        following: Boolean = true,
        onRecenter: () -> Unit = {},
        onOverview: () -> Unit = {},
        onClearRecent: () -> Unit = {},
        onAddStop: () -> Unit = {},
        addingStop: Boolean = false,
        onStopHere: (MapCard.Place) -> Unit = {},
    ) = MapScreen(
        map = { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) },
        card = card, searching = false, onSearch = {}, onZoomIn = onZoomIn, onZoomOut = {}, onMyLocation = {},
        onSettings = {}, onCloseCard = onClose, preview = preview, guidance = guidance, onStart = onStart, onDirections = onDirections, onPick = onPick,
        placeSaved = placeSaved, placeIsHome = placeIsHome, onSave = onSave, onRemove = onRemove, onSetHome = onSetHome, onHome = onHome,
        avoid = avoid, onAvoidRoad = onAvoidRoad, following = following, onRecenter = onRecenter, onOverview = onOverview, onClearRecent = onClearRecent,
        onAddStop = onAddStop, addingStop = addingStop, onStopHere = onStopHere,
    )

    private val preview = RoutePreview("The Catch, 5949 Broadway Blvd", "12 min", "4.3 mi", "3:45 PM", avoidTolls = true, practice = false)
    private val guidance = Guidance(
        turn = io.github.secnewt.maps.nav.Turn.RIGHT, distance = "0.3 mi", road = "Broadway Boulevard",
        spoken = "Turn right onto Broadway Boulevard.", then = "Then Main Street", timeLeft = "9 min", distanceLeft = "3.8 mi",
        arrival = "3:45 PM", muted = false, rerouting = false, practice = false,
    )

    private val results = MapCard.Results(
        "El Fenix",
        listOf(
            SearchHit("El Fenix", "255 Casa Linda Plaza, Dallas", 32.833, -96.7007, 6.38),
            SearchHit("El Fenix Mexican Restaurant", "3904 Towne Crossing Boulevard, Mesquite", 32.81, -96.62, 7.1),
            SearchHit("El Fenix", "Central Expressway, Plano", 33.0198, -96.70, 8.2),
            SearchHit("El Fenix", "West Northwest Highway, Dallas", 32.86, -96.77, 12.0),
        ),
    )

    @Test fun resultsDark() = composeRule.newtScreenshot("search-results-dark", dark = true) { Screen(results) }

    @Test fun resultsLight() = composeRule.newtScreenshot("search-results-light", dark = false) { Screen(results.copy(query = "Alamo Drafthouse Lake Highlands", shortenedTo = "Alamo Drafthouse")) }

    @Test fun resultsLargeText() = composeRule.newtScreenshot("search-results-200pct", dark = true, fontScale = 2f) { Screen(results) }

    @Test fun pickedPlaceWithAddress() = composeRule.newtScreenshot("map-place-address-dark", dark = true) { Screen(place.copy(name = "El Fenix", address = "255 Casa Linda Plaza, Dallas")) }

    @Test
    fun tappingAResultPicksIt() {
        var picked: SearchHit? = null
        composeRule.setContent { NewtTheme(darkTheme = true) { Screen(results, onPick = { picked = it }) } }
        composeRule.onNodeWithContentDescription("El Fenix Mexican Restaurant, 3904 Towne Crossing Boulevard, Mesquite, 7.1 miles").performClick()
        assertEquals(results.hits[1], picked)
    }

    @Test
    fun resultsSayWhenTheSearchWasShortened() {
        composeRule.setContent { NewtTheme(darkTheme = true) { Screen(results.copy(query = "Alamo Drafthouse Lake Highlands", shortenedTo = "Alamo Drafthouse")) } }
        composeRule.onNodeWithText("Nothing for \"Alamo Drafthouse Lake Highlands\". 4 places for \"Alamo Drafthouse\":").assertIsDisplayed()
    }

    @Test fun savedPlaceDark() = composeRule.newtScreenshot("map-place-saved-dark", dark = true) { Screen(place.copy(name = "Fish place", address = "The Catch"), placeSaved = true) }

    @Test fun homeLight() = composeRule.newtScreenshot("map-place-home-light", dark = false) { Screen(place.copy(name = "Home", address = "1234 Main St"), placeIsHome = true) }

    @Test fun savedPlaceLargeText() = composeRule.newtScreenshot("map-place-saved-200pct", dark = true, fontScale = 2f) { Screen(place, placeSaved = true) }

    @Test fun savedInResultsDark() = composeRule.newtScreenshot("search-results-saved-dark", dark = true) {
        Screen(MapCard.Results("", listOf(SearchHit("Home", "1234 Main St", 32.91, -96.64, 0.0, saved = true), SearchHit("Mom's", "", 32.8, -96.7, 9.1, saved = true)), title = "Saved places"))
    }

    private val withRecent = MapCard.Results(
        "",
        listOf(SearchHit("Home", "1234 Main St", 32.91, -96.64, 0.0, saved = true)),
        title = "Saved places",
        recent = listOf(SearchHit("Taco place", "100 Elm St", 32.90, -96.60, 2.4), SearchHit("Example Hardware", "", 32.95, -96.65, 3.1)),
    )

    @Test fun recentDark() = composeRule.newtScreenshot("search-recent-dark", dark = true) { Screen(withRecent) }

    @Test fun recentLargeText() = composeRule.newtScreenshot("search-recent-200pct", dark = true, fontScale = 2f) { Screen(withRecent) }

    @Test fun recentCanBeClearedFromItsMenu() {
        var cleared = false
        composeRule.setContent { NewtTheme(darkTheme = true) { Screen(withRecent, onClearRecent = { cleared = true }) } }
        composeRule.onNodeWithContentDescription("More for recent places").performClick()
        composeRule.onNodeWithText("Clear recent places").performClick()
        assertTrue(cleared)
    }

    /** Moves time on and lets the dialog window attach, without waiting for the cursor to stop blinking. */
    private fun settle() {
        repeat(5) {
            composeRule.mainClock.advanceTimeBy(100)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun saveAsksForANameFilledIn() {
        var savedAs: String? = null
        composeRule.setContent { NewtTheme(darkTheme = true) { Screen(place, onSave = { _, name -> savedAs = name }) } }
        // The dialog's blinking cursor never stops animating, so step the clock by hand.
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithContentDescription("Save this place").performClick()
        settle()
        composeRule.onNodeWithText("Save as").assertExists()
        composeRule.onNode(hasSetTextAction() and hasText(place.name)).assertExists() // filled in with the place's name
        composeRule.onAllNodesWithText("Save").onLast().performClick()
        settle()
        // Typing can't be tested here (it waits for the cursor to stop blinking); keeping the name is one tap.
        assertEquals(place.name, savedAs)
    }

    @Test
    fun removeAsksFirst() {
        var removed = false
        composeRule.setContent { NewtTheme(darkTheme = true) { Screen(place, placeSaved = true, onRemove = { removed = true }) } }
        composeRule.onNodeWithContentDescription("Remove from saved places").performClick()
        assertEquals(false, removed)
        composeRule.onAllNodesWithText("Remove").onLast().performClick()
        assertEquals(true, removed)
    }

    @Test
    fun aSavedPlaceHasNoSaveButton() {
        composeRule.setContent { NewtTheme(darkTheme = true) { Screen(place, placeSaved = true) } }
        composeRule.onAllNodesWithContentDescription("Save this place").assertCountEquals(0)
        composeRule.onNodeWithText("Saved").assertIsDisplayed()
    }

    @Test
    fun setAsHome() {
        var set = false
        composeRule.setContent { NewtTheme(darkTheme = true) { Screen(place, onSetHome = { set = true }) } }
        composeRule.onNodeWithContentDescription("More for ${place.name}").performClick()
        composeRule.onNodeWithText("Set as home").performClick()
        assertEquals(true, set)
    }

    @Test
    fun homeHasNoSetAsHomeButton() {
        composeRule.setContent { NewtTheme(darkTheme = true) { Screen(place, placeIsHome = true) } }
        composeRule.onNodeWithContentDescription("More for ${place.name}").performClick()
        composeRule.onNodeWithText("Share").assertExists()
        composeRule.onAllNodesWithText("Set as home").assertCountEquals(0)
    }

    @Test
    fun aTallPlaceCardScrollsToItsLastButton() {
        var opened = false
        composeRule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(androidx.compose.ui.platform.LocalDensity.current.density, fontScale = 2f),
            ) { NewtTheme(darkTheme = true) { MapScreen(map = {}, card = place, searching = false, onSearch = {}, onZoomIn = {}, onZoomOut = {}, onMyLocation = {}, onSettings = {}, onCloseCard = {}, placeSaved = true, onOpenElsewhere = { opened = true }) } }
        }
        composeRule.onNodeWithContentDescription("More for ${place.name}").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Open in another map app").performClick()
        assertEquals(true, opened)
    }

    @Test
    fun goHomeButton() {
        var home = false
        composeRule.setContent { NewtTheme(darkTheme = true) { Screen(null, onHome = { home = true }) } }
        composeRule.onNodeWithContentDescription("Go home").performClick()
        assertEquals(true, home)
    }

    @Test fun distances() {
        assertEquals("< 0.1 mi", milesText(0.04))
        assertEquals("4.2 mi", milesText(4.24))
        assertEquals("25 mi", milesText(25.3))
    }

    @Test fun previewDark() = composeRule.newtScreenshot("route-preview-dark", dark = true) { Screen(null, preview = preview) }

    @Test fun previewLargeText() = composeRule.newtScreenshot("route-preview-200pct", dark = false, fontScale = 2f) { Screen(null, preview = preview.copy(practice = true)) }

    @Test fun drivingDark() = composeRule.newtScreenshot("driving-dark", dark = true) { Screen(null, guidance = guidance) }

    @Test fun drivingLight() = composeRule.newtScreenshot("driving-light", dark = false) { Screen(null, guidance = guidance.copy(muted = true, then = null)) }
    private val exitGuidance = guidance.copy(
        turn = io.github.secnewt.maps.nav.Turn.RAMP_RIGHT,
        distance = "5.4 mi",
        road = "I 30 West",
        exit = "Exit 45",
        toward = "Fort Worth, Waco",
        spoken = "Take exit 45 on the right onto I 30 West toward Fort Worth, Waco.",
        then = null,
    )
    private val laneGuidance = exitGuidance.copy(
        distance = "0.2 mi",
        lanes = List(4) { io.github.secnewt.maps.nav.LaneArrow(io.github.secnewt.maps.nav.Turn.STRAIGHT, false) } +
            List(2) { io.github.secnewt.maps.nav.LaneArrow(io.github.secnewt.maps.nav.Turn.SLIGHT_RIGHT, true) },
        laneWords = "Use the right 2 lanes",
    )

    @Test fun drivingLanesDark() = composeRule.newtScreenshot("driving-lanes-dark", dark = true) { Screen(null, guidance = laneGuidance) }

    @Test fun drivingLanesLight() = composeRule.newtScreenshot("driving-lanes-light", dark = false) { Screen(null, guidance = laneGuidance) }

    @Test fun drivingLanesLargeText() = composeRule.newtScreenshot("driving-lanes-200pct", dark = true, fontScale = 2f) { Screen(null, guidance = laneGuidance) }

    @Test fun drivingExitDark() = composeRule.newtScreenshot("driving-exit-dark", dark = true) { Screen(null, guidance = exitGuidance) }

    @Test fun drivingExitLight() = composeRule.newtScreenshot("driving-exit-light", dark = false) { Screen(null, guidance = exitGuidance) }

    @Test fun drivingExitLargeText() = composeRule.newtScreenshot("driving-exit-200pct", dark = true, fontScale = 2f) { Screen(null, guidance = exitGuidance) }

    @Test fun addingStopDark() = composeRule.newtScreenshot("driving-add-stop-dark", dark = true) {
        Screen(place.copy(name = "Example Gas", address = "200 Elm St"), guidance = guidance, addingStop = true)
    }

    @Test fun addingStopLargeText() = composeRule.newtScreenshot("driving-add-stop-200pct", dark = true, fontScale = 2f) {
        Screen(place.copy(name = "Example Gas", address = "200 Elm St"), guidance = guidance, addingStop = true)
    }

    @Test fun plusOnTheTripBarFindsAStopAndTheCardAddsIt() {
        var asked = false
        var added: MapCard.Place? = null
        var adding by mutableStateOf(false)
        composeRule.setContent {
            NewtTheme(darkTheme = true) {
                Screen(if (adding) place else null, guidance = guidance, addingStop = adding, onAddStop = {
                    asked = true
                    adding = true
                }, onStopHere = { added = it })
            }
        }
        composeRule.onNodeWithContentDescription("Add a stop").performClick()
        assertTrue(asked)
        // The trip's own buttons step aside, and the place's big button adds it as a stop.
        composeRule.onNodeWithText("Directions").assertDoesNotExist()
        composeRule.onNodeWithText("Add stop").performClick()
        assertEquals(place, added)
    }

    @Test fun noSettingsWhileAddingAStop() {
        // Settings would leave the screen that holds the trip, banner, End and all.
        composeRule.setContent { NewtTheme(darkTheme = true) { Screen(null, guidance = guidance, addingStop = true) } }
        composeRule.onNodeWithContentDescription("Settings").assertDoesNotExist()
        composeRule.onNodeWithText("Back to trip").assertIsDisplayed()
    }

    @Test fun drivingLargeText() = composeRule.newtScreenshot("driving-200pct", dark = true, fontScale = 2f) { Screen(null, guidance = guidance.copy(rerouting = true)) }

    @Test fun drivingSpeedDark() = composeRule.newtScreenshot("driving-speed-dark", dark = true) { Screen(null, guidance = guidance.copy(speed = 38, speedLimit = 40)) }

    @Test fun drivingSpeedOverLight() = composeRule.newtScreenshot("driving-speed-over-light", dark = false) { Screen(null, guidance = guidance.copy(speed = 47, speedLimit = 40)) }

    @Test fun drivingSpeedLargeText() = composeRule.newtScreenshot("driving-speed-200pct", dark = true, fontScale = 2f) { Screen(null, guidance = guidance.copy(speed = 47, speedLimit = 40), following = false) }

    @Test fun drivingSpeed130Percent() = composeRule.newtScreenshot("driving-speed-130pct", dark = true, fontScale = 1.3f) { Screen(null, guidance = guidance.copy(speed = 47, speedLimit = 40), following = false) }

    /** Phone (Pixel 7 size) sideways at 200%: the speed, Re-center, Voice and End all still on screen. */
    @Test
    @org.robolectric.annotation.Config(qualifiers = "w915dp-h412dp-land")
    fun drivingSpeedSidewaysLargeText() {
        composeRule.newtScreenshot("driving-speed-sideways-200pct", dark = true, fontScale = 2f) { Screen(null, guidance = guidance.copy(speed = 47, speedLimit = 40), following = false) }
        composeRule.onNodeWithContentDescription("Going 47 miles an hour, speed limit 40, over the limit").assertIsDisplayed()
        composeRule.onNodeWithText("Re-center").assertIsDisplayed()
        composeRule.onNodeWithText("Voice on").assertIsDisplayed()
        composeRule.onNodeWithText("End").assertIsDisplayed()
    }

    @Test fun speedReadsOutAsOneSentence() {
        composeRule.setContent { NewtTheme(darkTheme = true) { Screen(null, guidance = guidance.copy(speed = 47, speedLimit = 40)) } }
        composeRule.onNodeWithContentDescription("Going 47 miles an hour, speed limit 40, over the limit").assertExists()
    }

    private val roads = listOf(RoadChoice("I 635 · Lyndon B. Johnson Freeway", on = true), RoadChoice("I 30", on = false))
    private val avoidCard = MapCard.AvoidRoad(
        io.github.secnewt.maps.nav.AvoidedRoad("I 635 · Lyndon B. Johnson Freeway", listOf(io.github.secnewt.maps.nav.Spot(32.85, -96.64))),
    )

    @Test fun previewAvoidingLargeText() = composeRule.newtScreenshot("route-preview-avoiding-200pct", dark = true, fontScale = 2f) {
        Screen(null, preview = preview.copy(avoidHighways = true), avoid = AvoidActions(roads = roads))
    }

    @Test fun avoidRoadCardLargeText() = composeRule.newtScreenshot("avoid-road-200pct", dark = true, fontScale = 2f) { Screen(avoidCard) }

    @Test
    fun highwaysSwitchAsksForANewRoute() {
        var toggled = false
        composeRule.setContent { NewtTheme(darkTheme = true) { Screen(null, preview = preview, avoid = AvoidActions(listOpen = true, onToggleHighways = { toggled = true })) } }
        composeRule.onNodeWithText("No highways").performClick()
        assertTrue(toggled)
    }

    @Test
    fun shortestSwitchAsksForANewRoute() {
        var toggled = false
        composeRule.setContent { NewtTheme(darkTheme = true) { Screen(null, preview = preview, avoid = AvoidActions(listOpen = true, onToggleShortest = { toggled = true })) } }
        composeRule.onNodeWithText("Shortest").performClick()
        assertTrue(toggled)
    }

    @Test
    fun avoidRoadsListSwitchesARoadForThisTrip() {
        var set: Pair<String, Boolean>? = null
        composeRule.setContent {
            // The list stays open across changes: its state lives outside the route card.
            var open by remember { mutableStateOf(false) }
            val avoid = AvoidActions(roads = roads, listOpen = open, onList = { open = it }, onSetRoad = { name, on -> set = name to on })
            NewtTheme(darkTheme = true) { Screen(null, preview = preview, avoid = avoid) }
        }
        composeRule.onNodeWithContentDescription("Route options: No tolls · avoiding 1 road").performClick()
        composeRule.onNodeWithText("I 30").performClick()
        assertEquals("I 30" to true, set)
        composeRule.onNodeWithText("Roads to avoid").assertExists()
    }

    @Test
    fun noRouteBecauseOfRoadsOffersTheList() {
        var opened = false
        composeRule.setContent {
            NewtTheme(darkTheme = true) { Screen(MapCard.Note("No route found that avoids your marked roads.", roadsButton = true), avoid = AvoidActions(onList = { opened = it })) }
        }
        composeRule.onNodeWithText("Roads to avoid").performClick()
        assertTrue(opened)
    }

    @Test
    fun aCardShowsOverAFoundRoute() {
        composeRule.setContent { NewtTheme(darkTheme = true) { Screen(avoidCard, preview = preview) } }
        composeRule.onNodeWithText("Avoid").assertExists()
    }

    @Test
    fun avoidCardSaysYes() {
        var avoided: MapCard.AvoidRoad? = null
        composeRule.setContent { NewtTheme(darkTheme = true) { Screen(avoidCard, onAvoidRoad = { avoided = it }) } }
        composeRule.onNodeWithText("Avoid").performClick()
        assertEquals(avoidCard, avoided)
    }

    @Test
    fun directionsAsksForARoute() {
        var routed: MapCard.Place? = null
        composeRule.setContent { NewtTheme(darkTheme = true) { Screen(place, onDirections = { routed = it }) } }
        composeRule.onNodeWithText("Directions").performClick()
        assertEquals(place, routed)
    }

    @Test
    fun startBeginsTheDrive() {
        var started = false
        composeRule.setContent { NewtTheme(darkTheme = true) { Screen(null, preview = preview, onStart = { started = true }) } }
        composeRule.onNodeWithText("12 min · 4.3 mi").assertIsDisplayed()
        composeRule.onNodeWithText("Start").performClick()
        assertEquals(true, started)
    }

    @Test
    fun drivingSaysTheTurnInOneSentence() {
        composeRule.setContent { NewtTheme(darkTheme = true) { Screen(null, guidance = guidance) } }
        composeRule.onNodeWithContentDescription("In 0.3 mi: Turn right onto Broadway Boulevard.").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Stop navigation").assertIsDisplayed()
        // Nothing else on the map while driving.
        assertEquals(0, composeRule.onAllNodesWithContentDescription("Zoom in").fetchSemanticsNodes().size)
    }

    @Test fun plainDark() = composeRule.newtScreenshot("map-plain-dark", dark = true) { Screen(null) }

    @Test fun streetDark() = composeRule.newtScreenshot("map-street-dark", dark = true) { Screen(street) }

    @Test fun streetLight() = composeRule.newtScreenshot("map-street-light", dark = false) { Screen(MapCard.Street("Broadway Boulevard", "Main road", "TX 78")) }

    @Test fun streetLargeText() = composeRule.newtScreenshot("map-street-200pct", dark = true, fontScale = 2f) { Screen(street) }

    @Test fun placeDark() = composeRule.newtScreenshot("map-place-dark", dark = true) { Screen(place) }

    @Test fun placeLargeText() = composeRule.newtScreenshot("map-place-200pct", dark = false, fontScale = 2f) { Screen(place) }

    @Test fun noteDark() = composeRule.newtScreenshot("map-note-dark", dark = true) { Screen(MapCard.Note("Couldn't find \"zzqx\".")) }

    @Test
    fun buttonsAreNamedAndWork() {
        var zoomed = 0
        var closed = false
        composeRule.setContent { NewtTheme(darkTheme = true) { Screen(street, onZoomIn = { zoomed++ }, onClose = { closed = true }) } }
        composeRule.onNodeWithContentDescription("Zoom in").performClick()
        composeRule.onNodeWithContentDescription("Zoom out").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Where am I").assertIsDisplayed()
        composeRule.onNodeWithText("Main Street").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Close").performClick()
        assertEquals(1, zoomed)
        assertEquals(true, closed)
    }

    @Test
    fun placeCardButtonsHaveWords() {
        var routed: MapCard.Place? = null
        composeRule.setContent { NewtTheme(darkTheme = true) { Screen(place, onDirections = { routed = it }) } }
        composeRule.onNodeWithText("Save").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("More for ${place.name}").performClick()
        listOf("Set as home", "Share", "Copy coordinates", "Open in another map app").forEach { composeRule.onNodeWithText(it).assertIsDisplayed() }
        composeRule.onNodeWithText("Directions").performClick()
        assertEquals(place, routed)
    }

    @Test fun drivingRecenterDark() = composeRule.newtScreenshot("driving-recenter-dark", dark = true) { Screen(null, guidance = guidance, following = false) }

    @Test fun drivingRecenterLargeText() = composeRule.newtScreenshot("driving-recenter-200pct", dark = true, fontScale = 2f) { Screen(null, guidance = guidance, following = false) }

    @Test
    fun routeOptionsListsEveryChoice() {
        composeRule.setContent { NewtTheme(darkTheme = true) { Screen(null, preview = preview, avoid = AvoidActions(roads = roads, tolls = true, listOpen = true)) } }
        listOf("No tolls", "No highways", "Shortest", "Roads to avoid", "I 30").forEach { composeRule.onNodeWithText(it).assertExists() }
    }

    @Test
    fun drivingSwapsOverviewAndRecenter() {
        var overview = false
        var recenter = false
        composeRule.setContent {
            var following by remember { mutableStateOf(true) }
            NewtTheme(darkTheme = true) {
                Screen(null, guidance = guidance, following = following, onOverview = {
                    overview = true
                    following = false
                }, onRecenter = {
                    recenter = true
                    following = true
                })
            }
        }
        composeRule.onNodeWithText("Overview").performClick()
        assertTrue(overview)
        composeRule.onNodeWithText("Overview").assertDoesNotExist()
        composeRule.onNodeWithText("Re-center").performClick()
        assertTrue(recenter)
        composeRule.onNodeWithText("Overview").assertIsDisplayed()
    }

    @Test
    fun routeOptionsSummarySaysWhatIsOn() {
        assertEquals("Fastest route", routeOptionsSummary(preview.copy(avoidTolls = false, avoidHighways = false, shortest = false), 0))
        assertEquals("No tolls · avoiding 2 roads", routeOptionsSummary(preview.copy(avoidTolls = true, avoidHighways = false, shortest = false), 2))
        assertEquals("Shortest · No highways", routeOptionsSummary(preview.copy(avoidTolls = false, avoidHighways = true, shortest = true), 0))
        assertEquals("Avoiding 1 road", routeOptionsSummary(preview.copy(avoidTolls = false), 1))
    }

    @Test
    fun drivingButtonsSayVoiceAndEnd() {
        composeRule.setContent { NewtTheme(darkTheme = true) { Screen(null, guidance = guidance.copy(muted = true)) } }
        composeRule.onNodeWithText("Voice off").assertIsDisplayed()
        composeRule.onNodeWithText("End").assertIsDisplayed()
    }

    @Test
    fun aStreetHasNoDirections() {
        composeRule.setContent { NewtTheme(darkTheme = true) { Screen(street) } }
        composeRule.onNodeWithText("Directions").assertDoesNotExist()
    }
}
