package io.github.secnewt.maps.car

import android.content.Context
import io.github.secnewt.maps.nav.NavText
import io.github.secnewt.maps.saved.RecentPlaces
import io.github.secnewt.maps.saved.SavedPlace
import io.github.secnewt.maps.saved.SavedPlaces
import io.github.secnewt.maps.search.PhotonSearch
import java.io.File

/** A row on the car's Places list: where it goes, and the smaller line under its name. */
data class CarPlace(val place: SavedPlace, val detail: String)

/** Home first, then saved places, nearest first, then the recent ones. */
object CarPlaces {

    // Kept free for recent places when there are more saved ones than the car allows on a list.
    private const val ROOM_FOR_RECENT = 3
    private const val METERS_PER_MILE = 1609.344

    /** Reads files: call off the main thread. */
    fun load(context: Context, here: Pair<Double, Double>?, limit: Int): List<CarPlace> =
        list(SavedPlaces(File(context.filesDir, "saved.json")), RecentPlaces(File(context.filesDir, "recent.json")).places, here, limit)

    internal fun list(saved: SavedPlaces, recent: List<SavedPlace>, here: Pair<Double, Double>?, limit: Int): List<CarPlace> {
        val mine = listOfNotNull(saved.homeToGo()) + saved.places.sortedBy { place -> here?.let { miles(it, place) } ?: 0.0 }
        // A recent place saved since then is in the list above already.
        val lately = recent.filter { saved.at(it.lat, it.lng) == null && !saved.isHome(it.lat, it.lng) }
        val shown = mine.take((limit - minOf(lately.size, ROOM_FOR_RECENT)).coerceAtLeast(1))
        return shown.map { row(it, here, recent = false) } + lately.take((limit - shown.size).coerceAtLeast(0)).map { row(it, here, recent = true) }
    }

    /** "2.4 mi · Recent · 123 Example St". Recent is written on the row, since Gearslip leaves out headings. */
    private fun row(place: SavedPlace, here: Pair<Double, Double>?, recent: Boolean) = CarPlace(
        place,
        listOfNotNull(
            here?.let { NavText.distance(miles(it, place) * METERS_PER_MILE) },
            "Recent".takeIf { recent },
            place.address?.takeIf { it != place.name },
        ).joinToString(" · "),
    )

    private fun miles(here: Pair<Double, Double>, place: SavedPlace) = PhotonSearch.miles(here.first, here.second, place.lat, place.lng)
}
