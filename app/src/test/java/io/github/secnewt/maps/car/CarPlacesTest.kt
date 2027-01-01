package io.github.secnewt.maps.car

import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.car.app.ScreenManager
import androidx.car.app.model.Action
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.OnClickDelegate
import androidx.car.app.model.Row
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.testing.ScreenController
import androidx.car.app.testing.SessionController
import androidx.car.app.testing.TestCarContext
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stadiamaps.ferrostar.core.NavigationState
import io.github.secnewt.maps.nav.ActiveTrip
import io.github.secnewt.maps.nav.RouteProblem
import io.github.secnewt.maps.nav.SharedTrip
import io.github.secnewt.maps.saved.SavedPlace
import io.github.secnewt.maps.saved.SavedPlaces
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** Picking where to go from the car. Made-up places throughout. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class CarPlacesTest {

    @get:Rule val folder = TemporaryFolder()

    private val here = 32.90 to -96.70
    private val near = SavedPlace("Library", 32.91, -96.70, "1 Example Street")
    private val far = SavedPlace("Lake", 33.20, -96.70)
    private val cafe = SavedPlace("Cafe", 32.92, -96.70, "9 Sample Road")

    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val car = TestCarContext.createCarContext(app)
    private val session = NewtCarSession()
    private val controller = SessionController(session, car, Intent())
    private val screens get() = car.getCarService(ScreenManager::class.java)

    private fun saved(vararg places: SavedPlace, home: SavedPlace? = null, file: File = folder.newFile()) =
        SavedPlaces(file.also { it.delete() }).apply {
            places.forEach(::save)
            home?.let(::setHome)
        }

    @After
    fun end() {
        SharedTrip.finish(arrived = false)
        settle()
        File(app.filesDir, "saved.json").delete()
    }

    private fun settle() {
        // The list is read from its files on another thread.
        repeat(20) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    @Test
    fun `home first, then saved nearest first, then recent ones marked so`() {
        val list = CarPlaces.list(saved(far, near, home = SavedPlace("12 Main Street", 33.5, -96.7, "Exampleville")), listOf(near, cafe), here, limit = 12)
        assertEquals(listOf("Home", "Library", "Lake", "Cafe"), list.map { it.place.name })
        assertEquals("41 mi · 12 Main Street, Exampleville", list[0].detail)
        assertEquals("0.7 mi · 1 Example Street", list[1].detail)
        assertEquals("1.4 mi · Recent · 9 Sample Road", list[3].detail)
    }

    @Test
    fun `without my location there are no distances, rather than wrong ones`() {
        assertEquals(listOf("1 Example Street", "Recent · 9 Sample Road"), CarPlaces.list(saved(near), listOf(cafe), null, 12).map { it.detail })
    }

    @Test
    fun `a car's short list keeps home and room for recent places`() {
        val many = (1..10).map { SavedPlace("Place $it", 32.9 + it / 100.0, -96.7) }.toTypedArray()
        val recent = (1..5).map { SavedPlace("Recent $it", 32.9 - it / 100.0, -96.7) }
        assertEquals(
            listOf("Home", "Place 1", "Place 2", "Recent 1", "Recent 2", "Recent 3"),
            CarPlaces.list(saved(*many, home = far), recent, here, limit = 6).map { it.place.name },
        )
    }

    private fun open(drive: suspend (SavedPlace) -> Unit): CarPlacesScreen {
        saved(near, home = far, file = File(app.filesDir, "saved.json"))
        controller.moveToState(Lifecycle.State.RESUMED)
        val screen = CarPlacesScreen(car, { here }, drive)
        screens.push(screen)
        // The test library doesn't do this for a pushed screen; a car does.
        ScreenController(screen).moveToState(Lifecycle.State.RESUMED)
        settle()
        return screen
    }

    private fun CarPlacesScreen.rows() = (onGetTemplate() as ListTemplate).singleList!!.items.map { it as Row }

    private fun OnClickDelegate?.tap() {
        this!!.sendClick(object : androidx.car.app.OnDoneCallback {})
        settle()
    }

    @Test
    fun `one tap starts the trip and goes back to the map`() {
        var asked: SavedPlace? = null
        val screen = open {
            asked = it
            SharedTrip.start(ActiveTrip(MutableStateFlow(NavigationState()), it))
        }
        assertEquals(listOf("Home", "Library"), screen.rows().map { it.title.toString() })
        screen.rows()[1].onClickDelegate.tap()
        assertEquals("Library", asked!!.name)
        assertTrue(screens.top is CarMapScreen)
        assertTrue(screens.top.onGetTemplate() is NavigationTemplate)
    }

    @Test
    fun `while the route is looked up it says so, and going back calls it off`() {
        val answer = CompletableDeferred<Unit>()
        var started = false
        val screen = open {
            answer.await()
            started = true
        }
        screen.rows()[0].onClickDelegate.tap()
        val waiting = screen.onGetTemplate() as ListTemplate
        assertTrue(waiting.isLoading)
        assertEquals("Finding a route to Home…", waiting.header!!.title.toString())
        screens.pop()
        answer.complete(Unit)
        settle()
        assertFalse(started)
    }

    @Test
    fun `a route that can't be found says why and can be tried again`() {
        var tries = 0
        val screen = open {
            tries++
            throw RouteProblem("Couldn't reach the route server.")
        }
        screen.rows()[0].onClickDelegate.tap()
        val problem = screen.onGetTemplate() as MessageTemplate
        assertEquals("Couldn't reach the route server.", problem.message.toString())
        assertEquals(listOf(CarPlacesScreen.TRY_AGAIN), problem.actions.map { (it as Action).title.toString() })
        problem.actions.single().onClickDelegate.tap()
        assertEquals(2, tries)
    }

    @Test
    fun `a trip started on the phone closes the list`() {
        open { }
        SharedTrip.start(ActiveTrip(MutableStateFlow(NavigationState()), far))
        settle()
        assertTrue(screens.top is CarMapScreen)
    }

    @Test
    fun `with nothing saved it says where to save places`() {
        controller.moveToState(Lifecycle.State.RESUMED)
        val screen = CarPlacesScreen(car, { null }, { })
        screens.push(screen)
        settle()
        val list = (screen.onGetTemplate() as ListTemplate).singleList!!
        assertEquals(0, list.items.size)
        assertEquals(CarPlacesScreen.NO_PLACES, list.noItemsMessage.toString())
    }
}
