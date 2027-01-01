package io.github.secnewt.maps.nav

import android.content.Context
import android.content.SharedPreferences
import io.github.secnewt.maps.saved.SavedPlace
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import uniffi.ferrostar.Route
import java.io.File

/**
 * Starts and ends trips, for the phone's map and the car's screen alike. The trip belongs to
 * neither of them: one started in the car runs without the phone's map open, and closing either
 * screen leaves it running. Call everything here on the main thread.
 */
object Trips {
    private const val LAST_WORDS_MS = 10_000L
    private val scope = MainScope()
    private var navigator: Navigator? = null
    private val screens = mutableSetOf<Any>()

    // Keeps the driving notification's next turn current, and notices the arrival.
    private var note: Job? = null

    /** The one navigator, kept ready (its voice takes a moment to wake) until every [screen] using it has called [leave]. */
    fun navigator(context: Context, screen: Any): Navigator {
        screens += screen
        return navigator ?: Navigator(context).also { navigator = it }
    }

    /** [screen] has closed. The last one out frees the voice, unless a trip still needs it. */
    fun leave(screen: Any) {
        screens -= screen
        freeVoice()
    }

    private fun freeVoice() {
        if (screens.isNotEmpty() || SharedTrip.current.value != null) return
        navigator?.shutdown()
        navigator = null
    }

    /** Drive [route] to [destination]. Show its notification too, which keeps location on with the phone locked. */
    fun start(context: Context, navigator: Navigator, route: Route, destination: SavedPlace, options: RouteOptions, practice: Boolean) {
        end(context)
        navigator.start(route, options, practice)
        DrivingService.start(context)
        val state = navigator.state(options)
        SharedTrip.start(ActiveTrip(state, destination, options, practice))
        // Collected here, not on a screen: the phone's stops drawing when it's off, and the
        // turn must still update.
        note = scope.launch {
            state
                .map { now -> if (NavGuidance.arrived(now)) null else NavGuidance.from(now, muted = false, practice = practice)?.let(DrivingNote::from) }
                .distinctUntilChanged()
                .collect { words ->
                    if (words != null) {
                        DrivingService.update(context, words)
                    } else if (NavGuidance.arrived(state.value)) {
                        // End it here, so location stops now rather than when the phone is next opened.
                        end(context)
                    }
                }
        }
    }

    /** End the trip everywhere, whichever screen started it. Does nothing when none is running. */
    fun end(context: Context) {
        val trip = SharedTrip.current.value ?: return
        val job = note
        note = null
        // Before the trip is stopped, while it can still be seen whether it arrived.
        SharedTrip.finish(arrived = NavGuidance.arrived(trip.state.value))
        DrivingService.stop(context)
        navigator?.stop()
        // With both screens closed nothing else would free it. Later, so it can finish its last words.
        scope.launch {
            delay(LAST_WORDS_MS)
            freeVoice()
        }
        // Last: on arrival this is running inside that very job.
        job?.cancel()
    }
}

/** The route choices last made on the phone, as saved there, for a trip that starts in the car. */
object TripChoices {
    const val PREFS = "navigation"

    fun prefs(context: Context): SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun practice(prefs: SharedPreferences) = prefs.getBoolean("practice", false)

    /** Reads a file: call off the main thread. */
    fun options(context: Context): RouteOptions {
        val prefs = prefs(context)
        return RouteOptions(
            avoidTolls = TollChoice.avoidTolls(prefs),
            avoidHighways = prefs.getBoolean("avoid_highways", false),
            avoid = AvoidedRoads(File(context.filesDir, "avoided-roads.json")).activeSpots(),
            shortest = prefs.getBoolean("shortest", false),
        )
    }
}
