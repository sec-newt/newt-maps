package io.github.secnewt.maps.car

import android.content.Intent
import android.content.res.Configuration
import androidx.car.app.CarAppService
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.SessionInfo
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import io.github.secnewt.maps.R
import io.github.secnewt.maps.nav.Trips

/**
 * Newt Maps on the car's screen. Gearslip finds this service, connects to it
 * and shows what [CarMapScreen] describes.
 */
class NewtCarAppService : CarAppService() {

    /**
     * Only the real Gearslip may connect, in test builds too: whatever connects is shown my home,
     * my saved places and where I'm going. Google's car apps are left out on purpose.
     */
    override fun createHostValidator(): HostValidator =
        HostValidator.Builder(applicationContext)
            .addAllowedHosts(R.array.car_hosts)
            .build()

    override fun onCreateSession(sessionInfo: SessionInfo): Session = NewtCarSession()
}

/** One connection to a car. */
class NewtCarSession : Session() {
    private var map: CarMap? = null

    override fun onCreateScreen(intent: Intent): Screen {
        val map = CarMap(carContext, lifecycle).also { this.map = it }
        // A trip started here used the phone's voice; done with it, unless the trip carries on.
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) = Trips.leave(carContext)
        })
        return CarMapScreen(carContext, map, CarGuide(carContext, lifecycle))
    }

    /** The car switched between day and night. */
    override fun onCarConfigurationChanged(newConfiguration: Configuration) {
        map?.updateLook()
    }
}
