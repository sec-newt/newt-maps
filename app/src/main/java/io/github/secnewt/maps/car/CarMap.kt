package io.github.secnewt.maps.car

import android.Manifest
import android.annotation.SuppressLint
import android.app.Presentation
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.location.Location
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.TextView
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.coroutineScope
import com.stadiamaps.ferrostar.core.location.toAndroidLocation
import io.github.secnewt.maps.map.MapController
import io.github.secnewt.maps.map.MapStyle
import io.github.secnewt.maps.map.SunTimes
import io.github.secnewt.maps.nav.ActiveTrip
import io.github.secnewt.maps.nav.SharedTrip
import io.github.secnewt.maps.saved.SavedPlaces
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import uniffi.ferrostar.GeographicCoordinate
import uniffi.ferrostar.TripState
import java.io.File
import java.time.Instant
import kotlin.math.ln

/**
 * Draws the same map as the phone's on the car's screen. The car lends a bare surface, so the
 * map view is put on a private virtual display that paints onto it.
 */
class CarMap(private val carContext: CarContext, private val lifecycle: Lifecycle) :
    SurfaceCallback,
    DefaultLifecycleObserver {

    // A car screen is read at arm's length and has fewer dots per inch, so the usual dot is tiny there.
    // It's also much shorter than a phone, so driving starts a step further out to see as far ahead.
    private val controller = MapController(puckScale = 2.5f, drivingZoom = 16.0)
    private var display: VirtualDisplay? = null
    private var window: Presentation? = null
    private var mapView: MapView? = null
    private var credit: TextView? = null
    private var visible: Rect? = null
    private var dark: Boolean? = null

    // Kept when the car takes its surface away (the backup camera, say) and gives a new one.
    // Street level when it can follow me: following keeps the zoom it starts with until the first fix.
    private var camera = CameraPosition.Builder().target(MapStyle.START).zoom(if (canLocate()) 16.0 else 13.0).build()
    private val follow = MutableStateFlow(true)

    /** False once the map has been moved away from me. */
    val following: StateFlow<Boolean> = follow.asStateFlow()

    // The trip, while there is one, and where it last said I am.
    private var trip: ActiveTrip? = null
    private var spot: Location? = null

    init {
        lifecycle.addObserver(this)
    }

    override fun onCreate(owner: LifecycleOwner) {
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(this)
        lifecycle.coroutineScope.launch { SharedTrip.current.collectLatest(::showTrip) }
        lifecycle.coroutineScope.launch {
            while (true) {
                delay(60_000)
                updateLook()
            }
        }
    }

    override fun onDestroy(owner: LifecycleOwner) = release()

    /** The dots for home and my saved places, read again each time as they can change on the phone. */
    fun loadSaved() {
        lifecycle.coroutineScope.launch {
            val places = withContext(Dispatchers.IO) { SavedPlaces(File(carContext.filesDir, "saved.json")).all() }
            controller.showSaved(places.map { Triple(it.name, it.lat, it.lng) })
        }
    }

    override fun onSurfaceAvailable(container: SurfaceContainer) {
        release()
        val surface = container.surface ?: return
        Log.i(TAG, "car screen ${container.width}x${container.height} at ${container.dpi} dpi")
        val display = carContext.getSystemService(DisplayManager::class.java).createVirtualDisplay(
            "newt-maps-car",
            container.width,
            container.height,
            container.dpi,
            surface,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
        ) ?: return
        this.display = display
        MapLibre.getInstance(carContext)
        window = Presentation(carContext, display.display).apply {
            setContentView(content(context))
            show()
        }
    }

    override fun onSurfaceDestroyed(container: SurfaceContainer) = release()

    private fun content(context: Context): FrameLayout {
        val view = MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true))
        view.onCreate(null)
        view.onStart()
        view.onResume()
        mapView = view
        view.addOnDidFailLoadingMapListener { error -> Log.w(TAG, "map failed to load: $error") }
        view.getMapAsync { map ->
            // The car may have taken this surface back while the map was getting ready.
            if (mapView !== view) return@getMapAsync
            controller.map = map
            map.cameraPosition = camera
            map.uiSettings.apply {
                isCompassEnabled = false
                isLogoEnabled = false
                // The phone's "i" credit button can't be tapped here; the credit is written out below.
                isAttributionEnabled = false
            }
            updateLook()
        }
        view.addOnDidFinishLoadingStyleListener { Log.i(TAG, "style loaded") }
        // OpenStreetMap's license asks for the credit.
        val credit = TextView(context).apply {
            text = creditText()
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding(8, 2, 8, 2)
        }
        this.credit = credit
        return FrameLayout(context).apply {
            addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(credit, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.START))
            placeCredit()
        }
    }

    private fun release() {
        controller.map?.let { camera = it.cameraPosition }
        controller.map = null
        controller.style = null
        dark = null
        credit = null
        mapView?.apply {
            onPause()
            onStop()
            onDestroy()
        }
        mapView = null
        window?.dismiss()
        window = null
        display?.release()
        display = null
    }

    /** Dark or light, when the car says it's night or the sun has set where the map is. */
    fun updateLook() {
        val map = controller.map ?: return
        val nightMap = carContext.getSharedPreferences("navigation", Context.MODE_PRIVATE).getBoolean("night_map", true)
        val dark = carMapDark(carContext.isDarkMode, nightMap, controller.near())
        if (dark == this.dark) return
        this.dark = dark
        credit?.apply {
            setTextColor(if (dark) Color.WHITE else Color.BLACK)
            setBackgroundColor(if (dark) Color.BLACK else Color.WHITE)
        }
        // The phone's text size setting; the car's own configuration doesn't carry it.
        val textScale = carContext.applicationContext.resources.configuration.fontScale
        map.setStyle(Style.Builder().fromJson(MapStyle.json(dark, textScale))) { style ->
            if (controller.map !== map) return@setStyle
            controller.styleLoaded(style)
            controller.recolorPuck(carContext, puckColor())
            if (trip != null) {
                startDriving()
            } else if (follow.value && canLocate()) {
                controller.followMe(carContext, puckColor())
            }
        }
    }

    /** Draw the trip for as long as it runs: its line, and me on it with the road ahead pointing up. */
    private suspend fun showTrip(trip: ActiveTrip?) {
        val before = this.trip
        this.trip = trip
        spot = null
        credit?.text = creditText()
        if (trip == null) {
            if (before != null) stopDriving()
            return
        }
        follow.value = true
        startDriving()
        var line: List<GeographicCoordinate> = emptyList()
        trip.state.collect { state ->
            // A new line when going off the route finds another one.
            if (state.routeGeometry.size >= 2 && state.routeGeometry != line) {
                line = state.routeGeometry
                controller.drawRoute(line.map { it.lat to it.lng })
            }
            (state.tripState as? TripState.Navigating)?.let { now ->
                spot = now.snappedUserLocation.toAndroidLocation().also(controller::drivingAt)
                // Again at each move: the map turns it down while it's still swinging round to me.
                clearOfCards()
            }
        }
    }

    /** Also after the car gives a new surface mid-trip, or the map changes its look. */
    private fun startDriving() {
        controller.map ?: return
        if (controller.style == null) return
        clearOfCards()
        controller.startDriving(carContext, puckColor())
        if (!follow.value) controller.stopFollowing()
        spot?.let(controller::drivingAt)
    }

    private fun stopDriving() {
        controller.stopDriving(carContext)
        controller.clearRoute()
        clearOfCards()
        if (follow.value && canLocate()) controller.followMe(carContext, puckColor())
    }

    /**
     * While driving, keep my arrow clear of the car's cards and low in what's left, so most of
     * the map is the road ahead. Otherwise the whole screen is used evenly. Does nothing when
     * it's already so, or while I'm looking around.
     */
    private fun clearOfCards() {
        val map = controller.map ?: return
        if (trip != null && !follow.value) return
        val area = visible?.takeIf { trip != null }
        val padding = if (area == null) DoubleArray(4) else drivingPadding(area.left, area.top, area.right, area.bottom, map.width.toInt(), map.height.toInt())
        if (map.cameraPosition.padding?.contentEquals(padding) == true) return
        val me = map.locationComponent.takeIf { it.isLocationComponentActivated }
        if (me?.cameraMode == CameraMode.TRACKING_GPS) {
            // Moving the camera any other way counts as taking over from it, and it stops following me.
            me.paddingWhileTracking(padding, 300L)
        } else {
            map.moveCamera(CameraUpdateFactory.paddingTo(padding))
        }
    }

    /** Center on me and follow. Null when it worked, otherwise what to tell the driver. */
    fun whereAmI(): String? {
        if (trip != null) {
            follow.value = true
            controller.recenter()
            return null
        }
        if (!canLocate()) return ALLOW_LOCATION
        if (!controller.followMe(carContext, puckColor())) return "The map is still loading. Try again in a moment."
        follow.value = true
        return null
    }

    /** Where I am, or null when that isn't known yet (never just where the map is). */
    @SuppressLint("MissingPermission")
    fun here(): Pair<Double, Double>? =
        controller.map?.locationComponent?.takeIf { it.isLocationComponentActivated && it.isLocationComponentEnabled }
            ?.lastKnownLocation?.let { it.latitude to it.longitude }

    fun zoomBy(amount: Double) = zoomBy(amount, 300L)

    /** Keeps following me while it is: an ordinary zoom would quietly stop that, with no Re-center shown. */
    private fun zoomBy(amount: Double, millis: Long) {
        val map = controller.map ?: return
        val me = map.locationComponent.takeIf { it.isLocationComponentActivated && it.cameraMode != CameraMode.NONE }
        when {
            me != null -> me.zoomWhileTracking(map.cameraPosition.zoom + amount, millis)
            millis == 0L -> map.moveCamera(CameraUpdateFactory.zoomBy(amount))
            else -> controller.zoomBy(amount)
        }
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) {
        visible = visibleArea
        placeCredit()
        if (trip != null) clearOfCards()
    }

    override fun onScroll(distanceX: Float, distanceY: Float) {
        stopFollowing()
        controller.map?.scrollBy(-distanceX, -distanceY)
    }

    override fun onFling(velocityX: Float, velocityY: Float) {
        // The scrolls before it already moved the map; it stops where the finger lets go.
    }

    override fun onScale(focusX: Float, focusY: Float, scaleFactor: Float) {
        if (scaleFactor <= 0f) return
        zoomBy(ln(scaleFactor.toDouble()) / ln(2.0), 0L)
    }

    private fun stopFollowing() {
        follow.value = false
        controller.stopFollowing()
    }

    /** Keep the credit clear of the car's own bars and buttons. */
    private fun placeCredit() {
        val credit = credit ?: return
        val area = visible ?: return
        val height = display?.display?.let { android.graphics.Point().also(it::getRealSize).y } ?: return
        credit.layoutParams = (credit.layoutParams as? FrameLayout.LayoutParams ?: return).apply {
            leftMargin = area.left
            bottomMargin = (height - area.bottom).coerceAtLeast(0)
        }
    }

    /** Location is never asked for from the car; it works once it's been allowed on the phone. */
    private fun canLocate() = canLocate(carContext)

    private fun creditText() = if (trip?.practice == true) PRACTICE else CREDIT

    private fun puckColor() = Color.parseColor(if (dark == false) "#0F4B6E" else "#7DCFFF")

    companion object {
        /** Approximate is enough, as it is on the phone. */
        fun canLocate(context: Context) = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            .any { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

        const val ALLOW_LOCATION = "Tap Where am I in Newt Maps on the phone first, to allow location."
        private const val TAG = "NewtCarMap"
        private const val CREDIT = "© OpenStreetMap, OpenMapTiles"

        /** Always on the screen while practicing, so a made-up drive can't pass for a real one. */
        private const val PRACTICE = "PRACTICE DRIVE, not your real position\n$CREDIT"
    }
}

/** Dark when the car is in night mode, or after sunset at [near] if [nightMap] (Settings) is on. */
internal fun carMapDark(carIsDark: Boolean, nightMap: Boolean, near: Pair<Double, Double>?, now: Instant = Instant.now()): Boolean =
    carIsDark || (nightMap && near != null && SunTimes.isNight(near.first, near.second, now))

/**
 * Room to leave on each side (left, top, right, bottom) of a [width] x [height] map, so that the
 * middle of what's left is inside the part the car leaves clear, three quarters of the way down it.
 */
internal fun drivingPadding(left: Int, top: Int, right: Int, bottom: Int, width: Int, height: Int): DoubleArray =
    doubleArrayOf(left.toDouble(), top + (bottom - top) / 2.0, (width - right).coerceAtLeast(0).toDouble(), (height - bottom).coerceAtLeast(0).toDouble())
