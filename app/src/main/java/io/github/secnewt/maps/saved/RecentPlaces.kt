package io.github.secnewt.maps.saved

import io.github.secnewt.maps.search.PhotonSearch
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * The last few places I picked from a search, newest first, so the empty search box can offer
 * them again. Kept in a small JSON file in the app's private storage and never sent anywhere.
 * Written to a temp file, then renamed, like [SavedPlaces].
 */
class RecentPlaces(private val file: File, private val max: Int = MAX) {

    // Changed off the main thread, read on it.
    @Volatile var places: List<SavedPlace> = emptyList()
        private set

    init {
        load()
    }

    /**
     * Put [place] at the top; the same place picked again moves up instead of showing twice.
     * Same means same name at the same spot: two shops next door both stay.
     */
    @Synchronized fun add(place: SavedPlace) {
        places = (listOf(place) + places.filterNot { it.name == place.name && near(it, place.lat, place.lng) }).take(max)
        write()
    }

    @Synchronized fun clear() {
        places = emptyList()
        write()
    }

    private fun near(place: SavedPlace, lat: Double, lng: Double) = PhotonSearch.miles(place.lat, place.lng, lat, lng) < SAME_PLACE_MILES

    private fun load() {
        val text = try {
            if (file.exists()) file.readText() else return
        } catch (_: IOException) {
            return
        }
        try {
            val list = JSONObject(text).optJSONArray("places") ?: JSONArray()
            places = (0 until list.length()).mapNotNull { i ->
                list.optJSONObject(i)?.let { json ->
                    try {
                        SavedPlace(json.getString("name"), json.getDouble("lat"), json.getDouble("lng"), json.optString("address").ifEmpty { null })
                    } catch (_: JSONException) {
                        null
                    }
                }
            }.take(max)
        } catch (_: JSONException) {
            // A damaged file: start empty. Only a convenience list, so nothing worth keeping.
        }
    }

    // A failed write (full storage) loses only this list's newest change, never the app.
    private fun write() = try {
        writeFile()
    } catch (e: IOException) {
        android.util.Log.w("RecentPlaces", "couldn't save recent places", e)
    }

    private fun writeFile() {
        val list = JSONArray(places.map { p -> JSONObject().put("name", p.name).put("lat", p.lat).put("lng", p.lng).apply { p.address?.let { put("address", it) } } })
        val json = JSONObject().put("version", 1).put("places", list).toString(2)
        val temp = File(file.path + ".tmp")
        temp.writeText(json)
        if (!temp.renameTo(file)) {
            file.writeText(json)
            temp.delete()
        }
    }

    companion object {
        const val MAX = 8
        private const val SAME_PLACE_MILES = 0.02 // about 30 m
    }
}
