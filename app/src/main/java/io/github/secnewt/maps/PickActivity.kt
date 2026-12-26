package io.github.secnewt.maps

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.secnewt.maps.google.GoogleLookup
import io.github.secnewt.maps.handoff.MapApps
import io.github.secnewt.maps.link.LinkPipeline
import io.github.secnewt.maps.link.LinkReader
import io.github.secnewt.maps.link.LinkResult
import io.github.secnewt.maps.link.Outcome
import io.github.secnewt.maps.link.Why
import io.github.secnewt.maps.ui.PickerScreen
import io.github.secnewt.maps.ui.PickerState
import io.github.secnewt.maps.ui.coordinates
import io.github.secnewt.ui.NewtTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Opened by a maps link, a geo: link, or Share → Newt Maps. */
class PickActivity : ComponentActivity() {

    private val pipeline = LinkPipeline()
    private var googleLookup: GoogleLookup? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val shared = when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> intent.dataString
        }.orEmpty()
        val link = LinkReader.firstLink(shared)
        val apps = MapApps(this)
        setContent {
            NewtTheme {
                var state by remember { mutableStateOf<PickerState>(PickerState.Working("Reading link…")) }
                LaunchedEffect(shared) {
                    state = when (val outcome = withContext(Dispatchers.IO) { pipeline.run(shared) }) {
                        is Outcome.Found -> PickerState.Ready(outcome.place, apps.installed())
                        is Outcome.NotFound -> PickerState.Failed(
                            outcome.why,
                            canOpenBrowser = outcome.link != null && !outcome.link.startsWith("geo:"),
                            searchText = outcome.searchText,
                            apps = if (outcome.searchText != null) apps.installed() else emptyList(),
                            canAskGoogle = outcome.link != null && outcome.why != Why.NO_INTERNET && GoogleLookup.isGoogleLink(outcome.link),
                        )
                    }
                }
                val place = (state as? PickerState.Ready)?.place
                PickerScreen(
                    state = state,
                    onOpenIn = { app ->
                        place?.let {
                            startActivity(apps.handoff(it, app))
                            finish()
                        }
                    },
                    onCopy = { place?.let(::copy) },
                    onOpenBrowser = { link?.let(::openInBrowser) },
                    onNewtMaps = if (intent.getBooleanExtra(EXTRA_FROM_MAP, false)) {
                        null
                    } else {
                        { directions ->
                            place?.let { openInNewtMaps(it, directions) }
                        }
                    },
                    onSearchIn = { app ->
                        (state as? PickerState.Failed)?.searchText?.let {
                            startActivity(apps.search(it, app))
                            finish()
                        }
                    },
                    onAskGoogle = {
                        val failed = state as? PickerState.Failed
                        if (failed != null && link != null) {
                            state = PickerState.Working("Asking Google…")
                            googleLookup = GoogleLookup(this).also { lookup ->
                                lookup.start(link) { found ->
                                    state = if (found != null) {
                                        PickerState.Ready(found.copy(name = found.name ?: failed.searchText), apps.installed())
                                    } else {
                                        failed.copy(why = Why.NOTHING_FOUND, canAskGoogle = false)
                                    }
                                }
                            }
                        }
                    },
                )
            }
        }
    }

    override fun onDestroy() {
        googleLookup?.cancel()
        super.onDestroy()
    }

    private fun openInNewtMaps(place: LinkResult.Place, directions: Boolean) {
        startActivity(
            Intent(this, MainActivity::class.java)
                // Into the app's own task, reusing the map if it's already open.
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_LAT, place.lat)
                .putExtra(MainActivity.EXTRA_LNG, place.lng)
                .putExtra(MainActivity.EXTRA_ZOOM, 16.0)
                .putExtra(MainActivity.EXTRA_NAME, place.name ?: place.address ?: "Dropped pin")
                .putExtra(MainActivity.EXTRA_ADDRESS, place.address.takeIf { place.name != null })
                .putExtra(MainActivity.EXTRA_DIRECTIONS, directions),
        )
        finish()
    }

    private fun copy(place: LinkResult.Place) {
        getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("Coordinates", coordinates(place)))
    }

    companion object {
        /** Opened from Newt Maps' own "Open in another app": no buttons leading back. */
        const val EXTRA_FROM_MAP = "from_map"
    }

    private fun openInBrowser(link: String) {
        // A chooser, so the link doesn't bounce straight back into Newt Maps.
        startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW, Uri.parse(link)), "Open in browser"))
    }
}
