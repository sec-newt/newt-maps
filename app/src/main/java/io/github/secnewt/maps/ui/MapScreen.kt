package io.github.secnewt.maps.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.secnewt.maps.search.SearchHit
import io.github.secnewt.ui.NewtButton
import io.github.secnewt.ui.NewtFonts
import io.github.secnewt.ui.NewtPrimaryButton
import io.github.secnewt.ui.NewtTone
import io.github.secnewt.ui.neonFieldColors
import io.github.secnewt.ui.neonOutline

/** What the card at the bottom of the map is showing. */
sealed interface MapCard {
    /** A street I tapped: its name in big type, so I don't have to read it off the map. */
    data class Street(val name: String, val kind: String?, val ref: String?) : MapCard

    /** A place a search or link found. */
    data class Place(val name: String, val lat: Double, val lng: Double, val address: String? = null) : MapCard

    /** Everything a search found, nearest first-ish; tap one to see it. */
    data class Results(
        val query: String,
        val hits: List<SearchHit>,
        val shortenedTo: String? = null,
        val title: String? = null,
        /** Places picked from earlier searches, shown under [hits] when the empty search box is tapped. */
        val recent: List<SearchHit> = emptyList(),
    ) : MapCard

    /**
     * Something went wrong or needs saying ("Couldn't find that"). [roadsButton]: the
     * problem is the marked roads, so offer the list to turn some off. [fastestButton]: the
     * problem is Shortest's hard no tolls / no highways, so offer the fastest route.
     */
    data class Note(val text: String, val roadsButton: Boolean = false, val fastestButton: Boolean = false) : MapCard

    /** A road I pressed and held: avoid it there? */
    data class AvoidRoad(val road: io.github.secnewt.maps.nav.AvoidedRoad) : MapCard
}

/**
 * The map, full screen, with as little on top of it as possible: a search box, and big icon
 * buttons for zoom and "where am I". Tapping a street shows its name in a card at the
 * bottom, in large type. Every icon has a name for screen readers.
 *
 * [map] is the map itself (MapLibre on the phone, a stand-in in tests).
 */
@Composable
fun MapScreen(
    map: @Composable () -> Unit,
    card: MapCard?,
    searching: Boolean,
    onSearch: (String) -> Unit,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onMyLocation: () -> Unit,
    onSettings: () -> Unit,
    onCloseCard: () -> Unit,
    onShare: (MapCard.Place) -> Unit = {},
    onCopy: (MapCard.Place) -> Unit = {},
    onOpenElsewhere: (MapCard.Place) -> Unit = {},
    onDirections: (MapCard.Place) -> Unit = {},
    onPick: (SearchHit) -> Unit = {},
    /** Whether the place on the card is saved, or is home. */
    placeSaved: Boolean = false,
    placeIsHome: Boolean = false,
    onSave: (MapCard.Place, String) -> Unit = { _, _ -> },
    onRename: (MapCard.Place, String) -> Unit = { _, _ -> },
    onRemove: (MapCard.Place) -> Unit = {},
    onSetHome: (MapCard.Place) -> Unit = {},
    onHome: () -> Unit = {},
    /** The empty search box was tapped: a chance to show saved places. */
    onBrowseSaved: () -> Unit = {},
    onClearRecent: () -> Unit = {},
    /** A found route waiting for Start; replaces the card. */
    preview: RoutePreview? = null,
    onStart: () -> Unit = {},
    avoid: AvoidActions = AvoidActions(),
    /** Yes to the AvoidRoad card. */
    onAvoidRoad: (MapCard.AvoidRoad) -> Unit = {},
    onClosePreview: () -> Unit = {},
    /** While driving: the banner and trip bar replace everything else. */
    guidance: Guidance? = null,
    onMute: () -> Unit = {},
    onStop: () -> Unit = {},
    /** While driving: whether the map follows me. False after a drag or the overview. */
    following: Boolean = true,
    onRecenter: () -> Unit = {},
    onOverview: () -> Unit = {},
    /** While driving: + on the trip bar, to find a stop on the way. */
    onAddStop: () -> Unit = {},
    /** Finding a stop mid-trip: the search and cards come back, and a place's big button adds it. */
    addingStop: Boolean = false,
    onStopHere: (MapCard.Place) -> Unit = {},
    onBackToTrip: () -> Unit = {},
) {
    Box(Modifier.fillMaxSize()) {
        map()
        if (avoid.listOpen && guidance == null) AvoidRoadsDialog(avoid)
        if (guidance != null && !addingStop) {
            val swap = @Composable {
                if (following) {
                    MapPill(NewtIcons.Directions, "Overview", "Show the whole route", onOverview)
                } else {
                    MapPill(NewtIcons.MyLocation, "Re-center", "Follow me again", onRecenter)
                }
            }
            val controls = @Composable { modifier: Modifier ->
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp), modifier = modifier) {
                    // The speed on the left, where a car's own gauge is; one button that swaps on the
                    // right: the whole route while following, back to me once not.
                    SideBySideOrStacked(Modifier.fillMaxWidth()) {
                        SpeedGauge(guidance.speed, guidance.speedLimit)
                        swap()
                    }
                    TripBar(guidance, onMute, onStop, onAddStop)
                }
            }
            val config = LocalConfiguration.current
            if (config.screenWidthDp > config.screenHeightDp) {
                // Sideways there's no room to stack: the turn on the left, the rest on the right,
                // so nothing covers the street name.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(12.dp),
                ) {
                    // Left: the turn, with the speed under it. Right: the swap button and the trip bar.
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f).fillMaxHeight()) {
                        TurnBanner(guidance, Modifier)
                        Spacer(Modifier.weight(1f))
                        SpeedGauge(guidance.speed, guidance.speedLimit)
                    }
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    ) {
                        swap()
                        TripBar(guidance, onMute, onStop, onAddStop)
                    }
                }
            } else {
                TurnBanner(guidance, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp))
                controls(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp))
            }
            return@Box
        }
        // The search box on top and the buttons and card at the bottom share one column, so a
        // tall card (big text, a long result list) shrinks and scrolls instead of pushing the
        // buttons up over the search box.
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Finding a stop mid-trip: the next turn stays on screen, above the search.
                if (addingStop && guidance != null) TurnBanner(guidance, Modifier)
                SearchBar(searching, onSearch, onSettings.takeIf { !addingStop }, onBrowseSaved, Modifier)
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
                horizontalAlignment = Alignment.End,
                // Full width, so the buttons sit on the right even with no card open.
                modifier = Modifier.weight(1f, fill = false).fillMaxWidth().padding(top = 12.dp),
            ) {
                // Finding a stop: only the way back to the trip, so the turn, the search and the
                // card have the room (home would end the trip; pinch zooms).
                if (addingStop) {
                    MapPill(NewtIcons.Directions, "Back to trip", "Back to the directions", onBackToTrip)
                } else {
                    MapButton(Icons.Filled.Add, "Zoom in", onZoomIn)
                    MapButton(NewtIcons.ZoomOut, "Zoom out", onZoomOut)
                    MapButton(NewtIcons.MyLocation, "Where am I", onMyLocation)
                    MapButton(Icons.Filled.Home, "Go home", onHome)
                }
                // A card (a street tapped, a road to avoid) shows over a found route;
                // closing it brings the route back.
                if (card == null && preview != null) {
                    PreviewCard(preview, onStart, avoid, onClosePreview, Modifier.weight(1f, fill = false))
                } else if (card != null) {
                    CardView(
                        card, onCloseCard, onShare, onCopy, onOpenElsewhere, onDirections, onPick, onClearRecent, onAvoidRoad, { avoid.onList(true) }, avoid.onToggleShortest,
                        SavedActions(placeSaved, placeIsHome, onSave, onRename, onRemove, onSetHome),
                        Modifier.weight(1f, fill = false),
                        onStopHere = onStopHere.takeIf { addingStop },
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchBar(searching: Boolean, onSearch: (String) -> Unit, onSettings: (() -> Unit)?, onBrowseSaved: () -> Unit, modifier: Modifier) {
    var text by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val go = {
        if (text.isNotBlank()) {
            focus.clearFocus()
            onSearch(text.trim())
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = { Text(if (searching) "Searching…" else "Search for a place") },
            singleLine = true,
            textStyle = MaterialTheme.typography.titleMedium,
            colors = neonFieldColors(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { go() }),
            trailingIcon = {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(56.dp).clickable(onClickLabel = "Search", role = Role.Button) { go() }
                        .semantics { contentDescription = "Search" },
                ) { Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
            },
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .weight(1f)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
                .onFocusChanged { if (it.isFocused && text.isBlank()) onBrowseSaved() },
        )
        // None while adding a stop: Settings would leave the screen that holds the trip.
        if (onSettings != null) MapButton(Icons.Filled.Settings, "Settings", onSettings)
    }
}

/** A big square icon button with a solid back, so it reads over any part of the map. */
@Composable
internal fun MapButton(icon: ImageVector, description: String, onClick: () -> Unit, size: Int = 64) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(neonOutline(2.dp), shape)
            .clickable(onClickLabel = description, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size((size / 2).dp))
    }
}

/**
 * Two things: the first on the left and the second on the right when both fit on one line at
 * their full size, otherwise the first above the second. Nothing gets squeezed.
 */
@Composable
private fun SideBySideOrStacked(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    androidx.compose.ui.layout.Layout(content, modifier) { measurables, constraints ->
        val gap = 12.dp.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val (left, right) = measurables.map { it.measure(loose) }
        val width = constraints.maxWidth
        if (left.width + gap + right.width <= width) {
            val height = maxOf(left.height, right.height)
            layout(width, height) {
                left.place(0, height - left.height)
                right.place(width - right.width, height - right.height)
            }
        } else {
            val height = left.height + gap + right.height
            layout(width, height) {
                left.place(0, 0)
                right.place(width - right.width, left.height + gap)
            }
        }
    }
}

/** A map button with a word beside its icon, on a solid back so it reads over the map. */
@Composable
private fun MapPill(icon: ImageVector, label: String, clickLabel: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .heightIn(min = 64.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(neonOutline(2.dp), shape)
            .clickable(onClickLabel = clickLabel, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
        Text(label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun CardView(
    card: MapCard,
    onClose: () -> Unit,
    onShare: (MapCard.Place) -> Unit,
    onCopy: (MapCard.Place) -> Unit,
    onOpenElsewhere: (MapCard.Place) -> Unit,
    onDirections: (MapCard.Place) -> Unit,
    onPick: (SearchHit) -> Unit,
    onClearRecent: () -> Unit,
    onAvoidRoad: (MapCard.AvoidRoad) -> Unit,
    onRoadsList: () -> Unit,
    onFastest: () -> Unit,
    saved: SavedActions,
    modifier: Modifier,
    /** Set while finding a stop mid-trip: the big button adds the place as a stop. */
    onStopHere: ((MapCard.Place) -> Unit)? = null,
) {
    // Which question is open: a name to save under, a new name, or "remove this?".
    var asking by remember(card) { mutableStateOf<Ask?>(null) }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = neonOutline(2.dp),
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        // A place card with big text can be taller than the room left; it scrolls. (The results
        // list scrolls on its own, so it keeps the title in view.)
        val scroll = if (card is MapCard.Results) Modifier else Modifier.verticalScroll(rememberScrollState())
        Column(Modifier.then(scroll).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    when (card) {
                        is MapCard.Street -> {
                            Text(card.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                            val details = listOfNotNull(card.kind, card.ref).joinToString(" · ")
                            if (details.isNotEmpty()) Text(details, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        is MapCard.Place -> {
                            Text(card.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                            if (!card.address.isNullOrEmpty()) {
                                Text(card.address, style = MaterialTheme.typography.titleMedium)
                            } else {
                                // No address (a dropped pin): the coordinates say where it is.
                                Text(
                                    "%.5f, %.5f".format(card.lat, card.lng),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontFamily = NewtFonts.Mono,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (saved.isHome || saved.saved) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(if (saved.isHome) Icons.Filled.Home else Icons.Filled.Star, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                                    Text(
                                        if (saved.isHome) "Home" else "Saved",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.tertiary,
                                    )
                                }
                            }
                        }
                        is MapCard.Note -> Text(card.text, style = MaterialTheme.typography.titleLarge)
                        is MapCard.AvoidRoad -> {
                            Text("Avoid this road here?", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(card.road.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                        }
                        is MapCard.Results -> Text(card.title ?: resultsTitle(card), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                    }
                }
                MapButton(Icons.Filled.Close, "Close", onClose, size = 56)
            }
            if (card is MapCard.Results) {
                // Scrolls when there are more rows than fit (big text), leaving the top of the map visible.
                val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.5f).dp
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f, fill = false).heightIn(max = maxHeight).verticalScroll(rememberScrollState()),
                ) {
                    card.hits.forEach { hit -> ResultRow(hit, onPick) }
                    if (card.recent.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                            Text("Recent", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).semantics { heading() })
                            MoreMenu("More for recent places", listOf("Clear recent places" to onClearRecent))
                        }
                        card.recent.forEach { hit -> ResultRow(hit, onPick) }
                    }
                }
            }
            if (card is MapCard.Note && card.fastestButton) {
                // Shortest is on (that's when tolls and highways are forbidden outright): the
                // fastest route only prefers to avoid them, so it finds a way.
                NewtPrimaryButton("Use the fastest route", onClick = onFastest, large = true, modifier = Modifier.fillMaxWidth())
            }
            if (card is MapCard.Note && card.roadsButton) {
                NewtPrimaryButton("Roads to avoid", onClick = onRoadsList, large = true, modifier = Modifier.fillMaxWidth())
            }
            if (card is MapCard.AvoidRoad) {
                // The button first: with big text the explanation is what scrolls out of view.
                NewtPrimaryButton("Avoid", onClick = { onAvoidRoad(card) }, large = true, modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Avoid ${card.road.name} here" })
                Text("Routes go around it at this spot. Mark more spots for a longer stretch.", style = MaterialTheme.typography.titleMedium)
            }
            if (card is MapCard.Place) {
                // Directions is the one big green button (Add stop, mid-trip); the rest say what they do.
                NewtPrimaryButton(
                    if (onStopHere != null) "Add stop" else "Directions",
                    onClick = { onStopHere?.invoke(card) ?: onDirections(card) },
                    icon = if (onStopHere != null) Icons.Filled.Add else NewtIcons.Directions,
                    tone = NewtTone.Good,
                    large = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                // One more choice beside Directions (Save, or edit and delete once saved);
                // the rest wait in the ⋮ menu.
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (saved.saved) {
                        MapButton(Icons.Filled.Edit, "Rename", { asking = Ask.Rename }, size = 56)
                        MapButton(Icons.Filled.Delete, "Remove from saved places", { asking = Ask.Remove }, size = 56)
                    } else {
                        NewtButton("Save", onClick = { asking = Ask.Save }, icon = Icons.Filled.Star, modifier = Modifier.semantics { contentDescription = "Save this place" })
                    }
                    MoreMenu(
                        "More for ${card.name}",
                        listOfNotNull(
                            if (!saved.isHome) "Set as home" to { saved.onSetHome(card) } else null,
                            "Share" to { onShare(card) },
                            "Copy coordinates" to { onCopy(card) },
                            "Open in another map app" to { onOpenElsewhere(card) },
                        ),
                    )
                }
            }
        }
    }
    if (card is MapCard.Place) {
        when (asking) {
            Ask.Save -> NameDialog("Save as", card.name, "Save", onDone = {
                saved.onSave(card, it)
                asking = null
            }, onCancel = { asking = null })
            Ask.Rename -> NameDialog("Rename", card.name, "Rename", onDone = {
                saved.onRename(card, it)
                asking = null
            }, onCancel = { asking = null })
            Ask.Remove -> AlertDialog(
                onDismissRequest = { asking = null },
                title = { Text("Remove ${card.name}?", style = MaterialTheme.typography.headlineSmall) },
                text = { Text("It comes off your saved places. You can save it again any time.", style = MaterialTheme.typography.titleMedium) },
                confirmButton = {
                    NewtPrimaryButton("Remove", onClick = {
                        saved.onRemove(card)
                        asking = null
                    }, tone = NewtTone.Danger)
                },
                dismissButton = { NewtButton("Keep", onClick = { asking = null }) },
            )
            null -> {}
        }
    }
}

internal fun resultsTitle(card: MapCard.Results): String {
    val count = if (card.hits.size == 1) "1 place" else "${card.hits.size} places"
    return if (card.shortenedTo != null) {
        "Nothing for \"${card.query}\". $count for \"${card.shortenedTo}\":"
    } else {
        "$count for \"${card.query}\""
    }
}

/** "0.3 mi", "4.2 mi", "25 mi". */
internal fun milesText(miles: Double): String = when {
    miles < 0.1 -> "< 0.1 mi"
    miles < 10 -> "%.1f mi".format(miles)
    else -> "%.0f mi".format(miles)
}

/** One search result: a big row with the name, the street and town, and how far. */
@Composable
private fun ResultRow(hit: SearchHit, onPick: (SearchHit) -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val distance = hit.miles?.let(::milesText)
    val spoken = listOfNotNull(hit.name, if (hit.saved && hit.name != "Home") "saved" else null, hit.address.ifEmpty { null }, distance?.replace("mi", "miles")).joinToString(", ")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(shape)
            .border(neonOutline(2.dp), shape)
            .clickable(onClickLabel = "Show on the map", role = Role.Button) { onPick(hit) }
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        if (hit.saved) Icon(if (hit.name == "Home") Icons.Filled.Home else Icons.Filled.Star, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(hit.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (hit.address.isNotEmpty()) Text(hit.address, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (distance != null) Text(distance, style = MaterialTheme.typography.titleMedium, fontFamily = NewtFonts.Mono, color = MaterialTheme.colorScheme.primary)
    }
}

/** The saved-place state and buttons for the place card. */
private class SavedActions(
    val saved: Boolean,
    val isHome: Boolean,
    val onSave: (MapCard.Place, String) -> Unit,
    val onRename: (MapCard.Place, String) -> Unit,
    val onRemove: (MapCard.Place) -> Unit,
    val onSetHome: (MapCard.Place) -> Unit,
)

private enum class Ask { Save, Rename, Remove }

/** Asks for a name, filled in with [initial] so keeping it is one tap. */
@Composable
private fun NameDialog(title: String, initial: String, action: String, onDone: (String) -> Unit, onCancel: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    val done = { if (name.isNotBlank()) onDone(name.trim()) }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() }) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Name") },
                singleLine = true,
                textStyle = MaterialTheme.typography.titleLarge,
                colors = neonFieldColors(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { done() }),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { NewtPrimaryButton(action, onClick = done) },
        dismissButton = { NewtButton("Cancel", onClick = onCancel) },
    )
}
