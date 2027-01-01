package io.github.secnewt.maps.car

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.car.app.CarAppService
import androidx.car.app.model.Action
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.testing.SessionController
import androidx.car.app.testing.TestCarContext
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class CarScreenTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `car apps can find it as a navigation app`() {
        val found = context.packageManager.queryIntentServices(
            Intent(CarAppService.SERVICE_INTERFACE).addCategory(CarAppService.CATEGORY_NAVIGATION_APP).setPackage(context.packageName),
            PackageManager.GET_META_DATA,
        )
        assertEquals(listOf(NewtCarAppService::class.java.name), found.map { it.serviceInfo.name })
        assertTrue(found.single().serviceInfo.exported)
    }

    @Test
    fun `only known car apps may connect, Gearslip by its own signature`() {
        val validator = Robolectric.buildService(NewtCarAppService::class.java).create().get().createHostValidator()
        assertNotSame(HostValidator.ALLOW_ALL_HOSTS_VALIDATOR, validator)
        assertEquals(
            listOf("4cc56ebdd13a54d260eca9b7e2b2ae6b30e2f225bfda8f508f0709edf084948b"),
            validator.allowedHosts["app.seb3thehacker.gearslip"],
        )
        assertTrue("Android Auto may connect", "com.google.android.projection.gearhead" in validator.allowedHosts)
    }

    @Test
    fun `the map has pan for knob-only cars, zoom both ways, places and where am I`() {
        val car = TestCarContext.createCarContext(context)
        val session = NewtCarSession()
        val controller = SessionController(session, car, Intent())
        controller.moveToState(Lifecycle.State.CREATED)
        val template = CarMapScreen(car, CarMap(car, session.lifecycle), CarGuide(car, session.lifecycle)).onGetTemplate() as NavigationTemplate
        val buttons = template.mapActionStrip!!.actions
        assertEquals(3, buttons.size)
        assertEquals(Action.TYPE_PAN, (buttons[0] as Action).type)
        assertEquals(listOf(CarPlacesScreen.TITLE, CarMapScreen.WHERE_AM_I), template.actionStrip!!.actions.map { (it as Action).title.toString() })
        controller.moveToState(Lifecycle.State.DESTROYED)
    }

    @Test
    fun `dark at night, or when the car says so`() {
        val dallas = 32.8 to -96.8
        val noon = Instant.parse("2026-06-21T18:00:00Z")
        val midnight = Instant.parse("2026-06-21T05:00:00Z")
        assertFalse(carMapDark(carIsDark = false, nightMap = true, near = dallas, now = noon))
        assertTrue(carMapDark(carIsDark = true, nightMap = true, near = dallas, now = noon))
        assertTrue(carMapDark(carIsDark = false, nightMap = true, near = dallas, now = midnight))
        assertFalse("switched off in Settings", carMapDark(carIsDark = false, nightMap = false, near = dallas, now = midnight))
        assertFalse("before the map is ready", carMapDark(carIsDark = false, nightMap = true, near = null, now = midnight))
    }
}
