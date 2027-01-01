package io.github.secnewt.maps

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.lifecycleScope
import com.stadiamaps.ferrostar.core.location.toAndroidLocation
import io.github.secnewt.maps.handoff.MapApps
import io.github.secnewt.maps.handoff.geoUri
import io.github.secnewt.maps.link.LinkResult
import io.github.secnewt.maps.map.MapController
import io.github.secnewt.maps.map.MapStyle
import io.github.secnewt.maps.map.NewtMap
import io.github.secnewt.maps.map.SunTimes
import io.github.secnewt.maps.nav.ActiveTrip
import io.github.secnewt.maps.nav.AvoidedRoads
import io.github.secnewt.maps.nav.DrivingNote
import io.github.secnewt.maps.nav.DrivingService
import io.github.secnewt.maps.nav.NavGuidance
import io.github.secnewt.maps.nav.Navigator
import io.github.secnewt.maps.nav.RouteOptions
import io.github.secnewt.maps.nav.RouteProblem
import io.github.secnewt.maps.nav.SharedTrip
import io.github.secnewt.maps.nav.StopOrder
import io.github.secnewt.maps.nav.TollChoice
import io.github.secnewt.maps.saved.HomeShortcut
import io.github.secnewt.maps.saved.RecentPlaces
import io.github.secnewt.maps.saved.SavedPlace
import io.github.secnewt.maps.saved.SavedPlaces
import io.github.secnewt.maps.search.PhotonSearch
import io.github.secnewt.maps.search.PlaceSearch
import io.github.secnewt.maps.search.SearchHit
import io.github.secnewt.maps.search.SearchOutcome
import io.github.secnewt.maps.ui.AvoidActions
import io.github.secnewt.maps.ui.HomeScreen
import io.github.secnewt.maps.ui.MapCard
import io.github.secnewt.maps.ui.MapScreen
import io.github.secnewt.maps.ui.RoadChoice
import io.github.secnewt.maps.ui.linkHostsAllOn
import io.github.secnewt.ui.NewtTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import uniffi.ferrostar.Route
import java.io.File

class MainActivity : ComponentActivity() {
    private val needsTurningOn = mutableStateOf(true)
    private val controller = MapController()
    private val search by lazy { PlaceSearch() }

    // A place handed over by a maps link (PickActivity): show it, or find a route to it.
    private val incoming = mutableStateOf<Incoming?>(null)
    private val saved by lazy { SavedPlaces(File(filesDir, "saved.json")) }
    private val recent by lazy { RecentPlaces(File(filesDir, "recent.json")) }

    // Bumped on every change to saved places, so the screen redraws.
    private val savedVersion = mutableStateOf(0)
    private val navigator by lazy { Navigator(this) }
    private val navPrefs by lazy { getSharedPreferences("navigation", MODE_PRIVATE) }
    private val avoided by lazy { AvoidedRoads(File(filesDir, "avoided-roads.json")) }
    private val practice = mutableStateOf(false)

    // Set by the Drive home shortcut (long-press the app icon): find the route home.
    private val driveHome = mutableStateOf(false)

    // Dark map and screen after sunset, even with the phone set to light (Settings switch).
    private val nightMap = mutableStateOf(true)

    // Keeps the driving notification's next turn current, even with the screen off.
    private var tripNote: kotlinx.coroutines.Job? = null

    // Set when the trip finishes away from this screen: arriving while it isn't drawing, or ended
    // from the car. The map catches up next time it draws.
    private val finishedAway = mutableStateOf<Finished?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        practice.value = navPrefs.getBoolean("practice", false)
        nightMap.value = navPrefs.getBoolean("night_map", true)
        if (savedInstanceState == null) {
            incoming.value = Incoming.from(intent)
            driveHome.value = intent?.action == HomeShortcut.ACTION
        }
        HomeShortcut.sync(this, saved.home != null)
        setContent {
            val systemDark = isSystemInDarkTheme()
            // Checked every minute, where the map is (or I am). Worked out on the phone.
            // The first guess uses where the map opens, so a night start isn't light first.
            val firstGuess = remember { nightMap.value && startPosition().target?.let { SunTimes.isNight(it.latitude, it.longitude) } == true }
            val night by produceState(firstGuess, nightMap.value) {
                while (true) {
                    value = nightMap.value && controller.near()?.let { (lat, lng) -> SunTimes.isNight(lat, lng) } == true
                    // Soon again while the map is still loading, so the first look is right.
                    kotlinx.coroutines.delay(if (controller.near() == null) 2_000 else 60_000)
                }
            }
            val dark = systemDark || night
            // Status bar icons light on the dark screen, dark on the light one.
            LaunchedEffect(dark) {
                val style = androidx.activity.SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark }
                enableEdgeToEdge(style, style)
            }
            NewtTheme(darkTheme = dark) {
                var showSettings by rememberSaveable { mutableStateOf(false) }
                // Drive home from the app icon goes to the map, even from Settings.
                if (driveHome.value && showSettings) showSettings = false
                if (showSettings) {
                    BackHandler { showSettings = false }
                    HomeScreen(
                        linksNeedTurningOn = needsTurningOn.value,
                        onTurnOn = { startActivity(Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, Uri.parse("package:$packageName"))) },
                        onBack = { showSettings = false },
                        practice = practice.value,
                        onPractice = { on ->
                            practice.value = on
                            navPrefs.edit().putBoolean("practice", on).apply()
                        },
                        nightMap = nightMap.value,
                        onNightMap = { on ->
                            nightMap.value = on
                            navPrefs.edit().putBoolean("night_map", on).apply()
                        },
                        mapApp = remember { MapApps(this@MainActivity).installed().firstOrNull()?.label },
                        home = savedVersion.value.let { saved.home?.let { listOfNotNull(it.name, it.address).joinToString(", ") } },
                        onClearHome = {
                            saved.clearHome()
                            savedChanged()
                        },
                    )
                } else {
                    Map(dark, onSettings = { showSettings = true })
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun Map(dark: Boolean, onSettings: () -> Unit) {
        var card by remember { mutableStateOf<MapCard?>(null) }
        // The last search's list, so closing a place picked from it goes back to the list.
        var results by remember { mutableStateOf<MapCard.Results?>(null) }
        val scope = rememberCoroutineScope()
        val showResults = { list: MapCard.Results ->
            card = list
            controller.showMany((list.hits + list.recent).map { it.lat to it.lng })
        }
        val closeCard = {
            val list = results
            // Back to a search's list. Not to the saved-and-recent list: picking from it
            // changes it, so it would be out of date; tapping the box again shows it fresh.
            if (card is MapCard.Place && list != null && list.query.isNotEmpty()) {
                showResults(list)
            } else {
                results = null
                card = null
                controller.clearPlace()
            }
        }
        val version = savedVersion.value
        LaunchedEffect(version) { controller.showSaved(saved.all().map { Triple(it.name, it.lat, it.lng) }) }
        val placeSaved = (card as? MapCard.Place)?.let { saved.at(it.lat, it.lng) != null } ?: false
        val placeIsHome = (card as? MapCard.Place)?.let { saved.isHome(it.lat, it.lng) } ?: false
        val savedHits = { places: List<SavedPlace>, near: Pair<Double, Double>? ->
            places.map { SearchHit(it.name, it.address.orEmpty(), it.lat, it.lng, near?.let { n -> PhotonSearch.miles(n.first, n.second, it.lat, it.lng) }, saved = true) }
                .sortedBy { it.miles }
        }
        val pick = { hit: SearchHit ->
            // Remembered for the empty search box. Saved places already show there.
            // Written off the main thread; it's a file.
            if (!hit.saved) SavedPlace(hit.name, hit.lat, hit.lng, hit.address.ifEmpty { null }).let { p -> scope.launch(Dispatchers.IO) { recent.add(p) } }
            card = MapCard.Place(hit.name, hit.lat, hit.lng, hit.address.ifEmpty { null })
            controller.show(hit.lat, hit.lng)
        }
        var searching by remember { mutableStateOf(false) }
        val puck = MaterialTheme.colorScheme.primary.toArgb()
        LaunchedEffect(puck) { controller.recolorPuck(this@MainActivity, puck) }
        val follow = { if (!controller.followMe(this, puck)) card = MapCard.Note("The map is still loading. Try again in a moment.") }
        // What to do once location is allowed: "where am I", or finding a route.
        var afterPermission by remember { mutableStateOf<(() -> Unit)?>(null) }
        val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
            val next = afterPermission
            afterPermission = null
            if (granted.values.any { it }) next?.invoke() else card = MapCard.Note("Location is off for Newt Maps. Turn it on in Settings to see where you are.")
        }
        // The driving notification. The trip runs the same without it; it's only hidden.
        val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
        val withLocation = { action: () -> Unit ->
            val fine = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            val coarse = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (fine || coarse) {
                action()
            } else {
                afterPermission = action
                askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
        }

        // Directions: the place being routed to, the route found, and the trip once started.
        var destination by remember { mutableStateOf<MapCard.Place?>(null) }
        var route by remember { mutableStateOf<Route?>(null) }
        var avoidTolls by remember { mutableStateOf(TollChoice.avoidTolls(navPrefs)) }
        var avoidHighways by remember { mutableStateOf(navPrefs.getBoolean("avoid_highways", false)) }
        var shortest by remember { mutableStateOf(navPrefs.getBoolean("shortest", false)) }
        // The marked roads, and a count bumped on every change so the route card redraws.
        var roadsVersion by remember { mutableStateOf(0) }
        var roadsListOpen by remember { mutableStateOf(false) }
        // The route being looked up; a newer request (another avoid choice) cancels it, so a
        // slow answer for the old choices can't land on top of the new one.
        var routeJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
        // Read fresh each time: a lambda made earlier would otherwise keep the old choices.
        val currentOptions = { roadsVersion.let { RouteOptions(avoidTolls, avoidHighways, avoided.activeSpots(), shortest) } }
        val options = currentOptions()
        var driving by remember { mutableStateOf(false) }
        // Mid-trip, looking for a stop on the way: the search and cards come back.
        var addingStop by remember { mutableStateOf(false) }
        // The place search running now, so leaving stop search can drop its late answer.
        var searchJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
        var muted by remember { mutableStateOf(false) }
        val navState by remember(options) { navigator.state(options) }.collectAsState()
        val guidance = if (driving) NavGuidance.from(navState, muted, practice.value) else null
        val findRoute = { place: MapCard.Place ->
            withLocation {
                destination = place
                card = MapCard.Note("Finding a route…")
                routeJob?.cancel()
                routeJob = scope.launch {
                    try {
                        val found = navigator.route(place.lat, place.lng, currentOptions())
                        route = found
                        card = null
                        controller.showRoute(found.geometry.map { it.lat to it.lng })
                    } catch (problem: RouteProblem) {
                        card = MapCard.Note(problem.message.orEmpty(), roadsButton = problem.roads, fastestButton = problem.fastest)
                    }
                }
            }
        }
        val tooMany = MapCard.Note("That's too many spots to avoid at once (the route server takes ${AvoidedRoads.MAX_SPOTS}). Turn off or forget a road first.", roadsButton = true)
        // An avoid choice changed: find the route again with it.
        val reroute = {
            route = null
            controller.clearRoute()
            destination?.let(findRoute)
            Unit
        }
        val stopDriving = {
            endTripNote()
            if (addingStop) {
                searchJob?.cancel()
                searching = false
            }
            addingStop = false
            // A stop still being looked up mustn't restart the trip after it ends.
            routeJob?.cancel()
            navigator.stop()
            driving = false
            route = null
            controller.stopDriving(this)
            controller.clearRoute()
        }
        // While driving, the line follows Ferrostar's current route: going off route gets a
        // new one, and the old line would otherwise stay on the map.
        val drivingLine = navState.routeGeometry
        LaunchedEffect(drivingLine, driving) {
            if (driving && drivingLine.size >= 2) controller.drawRoute(drivingLine.map { it.lat to it.lng })
        }
        // While driving: move the arrow, keep the screen on, and finish on arrival.
        LaunchedEffect(navState, driving, finishedAway.value) {
            if (!driving) return@LaunchedEffect
            (navState.tripState as? uniffi.ferrostar.TripState.Navigating)?.let { controller.drivingAt(it.snappedUserLocation.toAndroidLocation()) }
            val away = finishedAway.value
            finishedAway.value = null
            if (away == Finished.ENDED_IN_CAR) {
                stopDriving()
            } else if (NavGuidance.arrived(navState) || away == Finished.ARRIVED) {
                val name = destination?.name
                stopDriving()
                card = MapCard.Note(if (name != null) "You've arrived at $name." else "You've arrived.")
            }
        }
        DisposableEffect(driving) {
            if (driving) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }
        val goHome = {
            val home = saved.home
            if (home == null) {
                card = MapCard.Note("No home set yet. Search for your address, then tap ⋮ and Set as home on its card.")
            } else {
                val place = MapCard.Place("Home", home.lat, home.lng, listOfNotNull(home.name.takeIf { it != "Home" }, home.address).joinToString(", ").ifEmpty { null })
                card = place
                findRoute(place)
            }
        }
        // The Drive home shortcut. Not mid-trip: the trip keeps the screen.
        val wantHome = driveHome.value
        LaunchedEffect(wantHome) {
            if (!wantHome) return@LaunchedEffect
            driveHome.value = false
            HomeShortcut.used(this@MainActivity)
            if (driving) {
                card = MapCard.Note("Stop driving first to go home.")
            } else {
                // Start clean, like a maps link: no old list to go back to, no old line.
                results = null
                route = null
                controller.clearRoute()
                goHome()
            }
        }
        // A place from a maps link. Not while driving: the trip keeps the screen.
        val handed = incoming.value
        LaunchedEffect(handed) {
            if (handed == null) return@LaunchedEffect
            incoming.value = null
            if (driving) {
                card = MapCard.Note("Stop driving first to go to ${handed.place.name}.")
                return@LaunchedEffect
            }
            results = null
            route = null
            controller.clearRoute()
            card = handed.place
            controller.show(handed.place.lat, handed.place.lng)
            if (handed.directions) findRoute(handed.place)
        }
        if (driving) BackHandler { stopDriving() }
        // Finding a stop: Back returns to the trip (a card open on top closes first).
        // Leave stop search: nothing half-looked-up may land on the trip afterwards.
        val backToTrip = {
            routeJob?.cancel()
            searchJob?.cancel()
            searching = false
            addingStop = false
            card = null
            results = null
            controller.clearPlace()
            controller.recenter()
        }
        // Closing the "Adding…" card (Back or its close button) calls the stop off and goes
        // back to the trip, as the README promises.
        val closeOrCancel = {
            if (driving && addingStop && routeJob?.isActive == true) {
                backToTrip()
            } else {
                closeCard()
            }
        }
        if (driving && addingStop) BackHandler { backToTrip() }
        if (route != null && !driving) {
            BackHandler {
                route = null
                controller.clearRoute()
            }
        }
        if (card != null) BackHandler { closeOrCancel() }
        MapScreen(
            map = {
                NewtMap(controller, dark, startPosition(), onLongPress = { lat, lng ->
                    if (driving) return@NewtMap
                    val looking = MapCard.Note("Looking up the road there…")
                    card = looking
                    scope.launch {
                        val answer = try {
                            navigator.roadAt(lat, lng)?.let { MapCard.AvoidRoad(it) } ?: MapCard.Note("No named road there. Press and hold right on the road.")
                        } catch (problem: RouteProblem) {
                            MapCard.Note(problem.message.orEmpty())
                        }
                        // Only if this lookup's card is still up: not closed, not replaced by
                        // another press or a tap on the map.
                        if (card === looking) card = answer
                    }
                }, onTap = { tapped ->
                    card = if (tapped is MapCard.Place) {
                        // A gold dot: fill in the address I saved with it.
                        val mine = if (saved.isHome(tapped.lat, tapped.lng) && tapped.name == "Home") saved.home else saved.at(tapped.lat, tapped.lng)
                        tapped.copy(address = mine?.address)
                    } else {
                        tapped
                    }
                }, modifier = Modifier.fillMaxSize())
            },
            card = card,
            searching = searching,
            onSearch = { text ->
                searching = true
                val near = controller.near()
                searchJob?.cancel()
                searchJob = scope.launch {
                    val outcome = withContext(Dispatchers.IO) { search.search(text, near) }
                    searching = false
                    results = null
                    // My saved places that match come first, then the search's, minus repeats.
                    val mine = savedHits(saved.matching(text), near)
                    val theirs = (outcome as? SearchOutcome.Results)?.hits.orEmpty()
                        .filterNot { hit -> mine.any { PhotonSearch.miles(it.lat, it.lng, hit.lat, hit.lng) < 0.05 } }
                    val shortened = (outcome as? SearchOutcome.Results)?.shortenedTo?.takeIf { mine.isEmpty() }
                    val hits = mine + theirs
                    when {
                        hits.size == 1 && shortened == null -> pick(hits.single())
                        hits.isNotEmpty() -> MapCard.Results(text, hits, shortened).let {
                            results = it
                            showResults(it)
                        }
                        outcome == SearchOutcome.NoInternet -> card = MapCard.Note("Can't reach the search server. Check your connection (and Tailscale, if it handles DNS).")
                        outcome == SearchOutcome.TimedOut -> card = MapCard.Note("The search server took too long to answer. Try again.")
                        outcome == SearchOutcome.ServerProblem -> card = MapCard.Note("The search server isn't answering. Try again in a minute.")
                        else -> {
                            card = MapCard.Note("Couldn't find \"$text\".")
                            controller.clearPlace()
                        }
                    }
                }
            },
            onPick = pick,
            placeSaved = placeSaved,
            placeIsHome = placeIsHome,
            onSave = { place, name ->
                saved.save(SavedPlace(name, place.lat, place.lng, place.address ?: place.name.takeIf { it != name }))
                savedChanged()
                card = place.copy(name = name)
            },
            onRename = { place, name ->
                saved.at(place.lat, place.lng)?.let { saved.rename(it, name) }
                savedChanged()
                card = place.copy(name = name)
            },
            onRemove = { place ->
                saved.at(place.lat, place.lng)?.let(saved::remove)
                savedChanged()
            },
            onSetHome = { place ->
                saved.setHome(SavedPlace(place.name, place.lat, place.lng, place.address))
                savedChanged()
            },
            onHome = goHome,
            onBrowseSaved = {
                val all = saved.all()
                val near = controller.near()
                // Recent places, minus any that are saved now (those show above already).
                val lately = recent.places.filter { saved.at(it.lat, it.lng) == null && !saved.isHome(it.lat, it.lng) }
                    .map { SearchHit(it.name, it.address.orEmpty(), it.lat, it.lng, near?.let { n -> PhotonSearch.miles(n.first, n.second, it.lat, it.lng) }) }
                if ((all.isNotEmpty() || lately.isNotEmpty()) && card !is MapCard.Results) {
                    val list = MapCard.Results("", savedHits(all, near), title = if (all.isNotEmpty()) "Saved places" else "Your places", recent = lately)
                    results = list
                    showResults(list)
                }
            },
            onClearRecent = {
                scope.launch(Dispatchers.IO) { recent.clear() }
                // The list changes; the map stays where it is.
                (card as? MapCard.Results)?.let { list ->
                    if (list.hits.isEmpty()) {
                        closeCard()
                    } else {
                        list.copy(recent = emptyList()).let {
                            results = it
                            card = it
                        }
                    }
                }
            },
            onZoomIn = { controller.zoomBy(1.0) },
            onZoomOut = { controller.zoomBy(-1.0) },
            onMyLocation = { withLocation(follow) },
            onSettings = onSettings,
            onCloseCard = closeOrCancel,
            onShare = { place ->
                val text = "${place.name}\nhttps://www.openstreetmap.org/?mlat=${place.lat}&mlon=${place.lng}#map=17/${place.lat}/${place.lng}"
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
            },
            onCopy = { place ->
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Coordinates", "%.6f, %.6f".format(place.lat, place.lng)))
            },
            onOpenElsewhere = { place ->
                val uri = geoUri(LinkResult.Place(place.lat, place.lng, name = place.name))
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setClass(this, PickActivity::class.java).putExtra(PickActivity.EXTRA_FROM_MAP, true))
            },
            onDirections = findRoute,
            preview = route?.takeIf { !driving }?.let {
                NavGuidance.preview(it, destination?.name.orEmpty(), avoidTolls, practice.value).copy(avoidHighways = avoidHighways, shortest = shortest)
            },
            onStart = {
                route?.let { found ->
                    navigator.setMuted(muted)
                    navigator.start(found, currentOptions(), practice.value)
                    controller.clearPlace()
                    controller.startDriving(this, puck)
                    driving = true
                    startTripNote(currentOptions(), destination?.name)
                    // Asked once, on the first trip: a dialog at every start would get in the way.
                    if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                        !navPrefs.getBoolean("asked_notifications", false)
                    ) {
                        navPrefs.edit().putBoolean("asked_notifications", true).apply()
                        askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            },
            following = controller.following.value,
            onRecenter = { controller.recenter() },
            onAddStop = {
                addingStop = true
                card = null
                results = null
                controller.stopFollowing()
            },
            addingStop = addingStop && driving,
            onBackToTrip = backToTrip,
            onStopHere = { stop ->
                val dest = destination
                val trip = navState.tripState as? uniffi.ferrostar.TripState.Navigating
                if (dest != null && trip != null) {
                    card = MapCard.Note("Adding ${stop.name} as a stop…")
                    routeJob?.cancel()
                    routeJob = scope.launch {
                        try {
                            // The new stop where it adds the least driving among any stops still
                            // ahead; the destination stays last.
                            val stopsAhead = {
                                val now = navState.tripState as? uniffi.ferrostar.TripState.Navigating ?: trip
                                StopOrder.stillAhead(now.remainingWaypoints.map { it.coordinate.lat to it.coordinate.lng })
                            }
                            var found: Route? = null
                            // A stop reached while this was looked up mustn't come back: if the
                            // stops ahead changed, look it up again from here.
                            repeat(3) {
                                if (found != null) return@repeat
                                val now = navState.tripState as? uniffi.ferrostar.TripState.Navigating ?: trip
                                val here = now.userLocation.coordinates.let { it.lat to it.lng }
                                val ahead = stopsAhead()
                                val via = StopOrder.insert(here, ahead, dest.lat to dest.lng, stop.lat to stop.lng)
                                val route = navigator.route(dest.lat, dest.lng, currentOptions(), via)
                                if (stopsAhead() == ahead) found = route
                            }
                            // Ended, or backed out, while it was being looked up: leave it.
                            if (!driving || !addingStop) return@launch
                            val route = found ?: throw RouteProblem("The trip moved on while the stop was being added. Tap Add stop again.")
                            navigator.start(route, currentOptions(), practice.value)
                            backToTrip()
                        } catch (problem: RouteProblem) {
                            card = MapCard.Note(problem.message.orEmpty())
                        }
                    }
                } else {
                    card = MapCard.Note("Can't add a stop just now. Try again in a moment.")
                }
            },
            onOverview = { controller.overview() },
            avoid = AvoidActions(
                roads = roadsVersion.let { avoided.roads.map { r -> RoadChoice(r.name, r.on) } },
                tolls = avoidTolls,
                highways = avoidHighways,
                shortest = shortest,
                listOpen = roadsListOpen,
                onList = { roadsListOpen = it },
                onToggleTolls = {
                    avoidTolls = !avoidTolls
                    navPrefs.edit().putBoolean(TollChoice.KEY, avoidTolls).apply()
                    reroute()
                },
                onToggleHighways = {
                    avoidHighways = !avoidHighways
                    navPrefs.edit().putBoolean("avoid_highways", avoidHighways).apply()
                    reroute()
                },
                onToggleShortest = {
                    shortest = !shortest
                    navPrefs.edit().putBoolean("shortest", shortest).apply()
                    reroute()
                },
                onSetRoad = { name, on ->
                    if (avoided.setOn(name, on)) {
                        roadsVersion++
                        reroute()
                    } else {
                        roadsListOpen = false
                        card = tooMany
                    }
                },
                onRemoveRoad = { name ->
                    avoided.remove(name)
                    roadsVersion++
                    reroute()
                },
            ),
            onAvoidRoad = { ask ->
                if (!avoided.add(ask.road)) {
                    card = tooMany
                } else {
                    roadsVersion++
                    if (route != null || routeJob?.isActive == true) {
                        // A route is waiting or being found: find it again around the new spot.
                        reroute()
                    } else {
                        card = MapCard.Note("Avoiding ${ask.road.name} at that spot. Turn it off for a trip under Route options on the route card.")
                    }
                }
            },
            onClosePreview = {
                route = null
                controller.clearRoute()
            },
            guidance = guidance,
            onMute = {
                muted = !muted
                navigator.setMuted(muted)
            },
            onStop = stopDriving,
        )
    }

    /**
     * Where the map opens: the coordinates in the launch intent if given (the emulator test
     * uses this), otherwise Garland, TX.
     */
    private fun startPosition(): CameraPosition {
        val lat = intent.getDoubleExtra(EXTRA_LAT, Double.NaN)
        val lng = intent.getDoubleExtra(EXTRA_LNG, Double.NaN)
        val zoom = intent.getDoubleExtra(EXTRA_ZOOM, 13.0)
        val at = if (lat.isNaN() || lng.isNaN()) MapStyle.START else LatLng(lat, lng)
        return CameraPosition.Builder().target(at).zoom(zoom).build()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        Incoming.from(intent)?.let { incoming.value = it }
        if (intent.action == HomeShortcut.ACTION) driveHome.value = true
    }

    /** How a trip ended away from this screen. */
    private enum class Finished { ARRIVED, ENDED_IN_CAR }

    /** A place sent from a maps link, and whether to go straight to directions. */
    private data class Incoming(val place: MapCard.Place, val directions: Boolean) {
        companion object {
            fun from(intent: Intent): Incoming? {
                val name = intent.getStringExtra(EXTRA_NAME) ?: return null
                val lat = intent.getDoubleExtra(EXTRA_LAT, Double.NaN)
                val lng = intent.getDoubleExtra(EXTRA_LNG, Double.NaN)
                if (lat.isNaN() || lng.isNaN()) return null
                return Incoming(MapCard.Place(name, lat, lng, intent.getStringExtra(EXTRA_ADDRESS)), intent.getBooleanExtra(EXTRA_DIRECTIONS, false))
            }
        }
    }

    /**
     * Show the trip in a notification and keep it current. Collected here, not on screen,
     * because the screen stops drawing when it's off and the turn must still update. The car's
     * screen is given the trip here too, for the same reason.
     */
    private fun startTripNote(options: RouteOptions, destination: String?) {
        tripNote?.cancel()
        DrivingService.start(this)
        SharedTrip.start(ActiveTrip(navigator.state(options), destination, end = ::endFromCar))
        val practiceTrip = practice.value
        tripNote = lifecycleScope.launch {
            navigator.state(options)
                .map { state -> if (NavGuidance.arrived(state)) null else NavGuidance.from(state, muted = false, practice = practiceTrip)?.let(DrivingNote::from) }
                .distinctUntilChanged()
                .collect { note ->
                    if (note != null) {
                        DrivingService.update(this@MainActivity, note)
                    } else if (NavGuidance.arrived(navigator.state(options).value)) {
                        // Arrived, maybe with the screen off: end the trip here, so location
                        // stops now rather than when the app is next opened.
                        endTripNote()
                        navigator.stop()
                        finishedAway.value = Finished.ARRIVED
                    }
                }
        }
    }

    /** The car's End button: stop now, even with the phone locked; the map catches up when it's next drawn. */
    private fun endFromCar() {
        // Already over: nothing may be left set that would end the next trip.
        if (tripNote == null) return
        endTripNote()
        navigator.stop()
        finishedAway.value = Finished.ENDED_IN_CAR
    }

    /**
     * Take the notification down, and the trip off the car's screen. The collector stops first,
     * so a late turn can't put it back. Call before the trip itself is stopped, while it can
     * still be seen whether it arrived.
     */
    private fun endTripNote() {
        tripNote?.cancel()
        tripNote = null
        SharedTrip.finish(arrived = SharedTrip.current.value?.let { NavGuidance.arrived(it.state.value) } == true)
        DrivingService.stop(this)
    }

    override fun onDestroy() {
        // The trip belongs to this screen; a new one starts without it, so end it here
        // either way rather than leave a notification nobody can update.
        // Only the screen running the trip ends it: a second copy of the map closing mustn't.
        if (tripNote != null) endTripNote()
        if (isFinishing) navigator.shutdown() else navigator.stop()
        super.onDestroy()
    }

    private fun savedChanged() {
        savedVersion.value++
        HomeShortcut.sync(this, saved.home != null)
    }

    // Checked on every return, since the user comes back here from Settings.
    override fun onResume() {
        super.onResume()
        needsTurningOn.value = !linkHostsAllOn(this)
    }

    companion object {
        const val EXTRA_LAT = "lat"
        const val EXTRA_LNG = "lng"
        const val EXTRA_ZOOM = "zoom"

        /** With [EXTRA_LAT]/[EXTRA_LNG]: open on this place's card. */
        const val EXTRA_NAME = "name"
        const val EXTRA_ADDRESS = "address"

        /** With [EXTRA_NAME]: and find a route to it. */
        const val EXTRA_DIRECTIONS = "directions"
    }
}
