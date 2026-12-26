package io.github.secnewt.maps.search

import io.github.secnewt.maps.link.HttpStatusException
import io.github.secnewt.maps.link.HttpTransport
import io.github.secnewt.maps.link.Transport
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One place a search found. [miles] is how far it is from where I am (or the map), when
 * known. [saved] marks one of my own saved places (or home).
 */
data class SearchHit(
    val name: String,
    val address: String,
    val lat: Double,
    val lng: Double,
    val miles: Double?,
    val saved: Boolean = false,
    /** A piece of road (Photon finds "Marilla Street" for "1500 Marilla"). */
    val road: Boolean = false,
)

sealed interface SearchOutcome {
    /** [shortenedTo] is set when nothing matched the whole search and these are for fewer words. */
    data class Results(val hits: List<SearchHit>, val shortenedTo: String? = null) : SearchOutcome
    data object NotFound : SearchOutcome
    data object NoInternet : SearchOutcome

    /** The server was reached (or looked up) but didn't answer in time: a slow link, not none. */
    data object TimedOut : SearchOutcome
    data object ServerProblem : SearchOutcome
}

/**
 * The search box: Photon (OpenStreetMap data, forgiving about spelling and apostrophes),
 * asked to prefer places near [near]. Only the search text and that point are sent.
 *
 * Photon's public server is komoot's; the same program can run at home later, which is
 * just a different [baseUrl].
 */
class PhotonSearch(
    private val transport: Transport = HttpTransport(),
    private val baseUrl: String = BASE_URL,
    private val reverseUrl: String = REVERSE_URL,
) {
    /** The (city, state) at [near], or null if Photon can't say. */
    fun area(near: Pair<Double, Double>): Pair<String?, String?>? = try {
        val body = transport.get("$reverseUrl?lat=${near.first}&lon=${near.second}&lang=en")
        val features = JSONObject(body).getJSONArray("features")
        if (features.length() == 0) {
            null
        } else {
            val p = features.getJSONObject(0).getJSONObject("properties")
            (p.text("city") to p.text("state")).takeIf { it.second != null }
        }
    } catch (_: IOException) {
        null
    } catch (_: JSONException) {
        null
    }

    fun search(text: String, near: Pair<Double, Double>?): SearchOutcome {
        // Photon's lat/lon only nudges the ranking, so "coffee broadway" can come back
        // full of places in other states. Look around me first, and only then everywhere.
        if (near != null) {
            val local = ask(text, near, nearbyOnly = true)
            if (local !is SearchOutcome.Results || local.hits.isNotEmpty()) return local
        }
        val first = ask(text, near)
        if (first !is SearchOutcome.Results || first.hits.isNotEmpty()) return first.orNotFound()
        // Nothing at all: drop words from the end ("Alamo Drafthouse Lake Highlands" →
        // "Alamo Drafthouse"), keeping at least two, and take the first try with something nearby.
        var words = text.trim().split(Regex("\\s+"))
        repeat(MAX_DROPS) {
            if (words.size <= 2) return SearchOutcome.NotFound
            words = words.dropLast(1)
            val shorter = words.joinToString(" ")
            when (val next = ask(shorter, near, nearbyOnly = near != null)) {
                is SearchOutcome.Results -> if (next.hits.isNotEmpty()) return next.copy(shortenedTo = shorter)
                else -> return next
            }
        }
        return SearchOutcome.NotFound
    }

    private fun SearchOutcome.orNotFound() = if (this is SearchOutcome.Results && hits.isEmpty()) SearchOutcome.NotFound else this

    /** [nearbyOnly]: only places within about [LOCAL_MILES] of [near] (a box around it). */
    private fun ask(text: String, near: Pair<Double, Double>?, nearbyOnly: Boolean = false): SearchOutcome {
        val url = buildString {
            append(baseUrl).append("?q=").append(URLEncoder.encode(text, Charsets.UTF_8))
            append("&limit=").append(LIMIT).append("&lang=en")
            if (near != null) append("&lat=").append(near.first).append("&lon=").append(near.second)
            if (near != null && nearbyOnly) append("&bbox=").append(box(near.first, near.second))
        }
        val body = try {
            transport.get(url)
        } catch (_: HttpStatusException) {
            return SearchOutcome.ServerProblem
        } catch (e: SocketTimeoutException) {
            android.util.Log.w("PhotonSearch", "search timed out", e)
            return SearchOutcome.TimedOut
        } catch (e: IOException) {
            // Logged with its type (UnknownHostException = DNS, ConnectException, SSL…), since
            // "no internet" alone can't tell those apart.
            android.util.Log.w("PhotonSearch", "search failed", e)
            return SearchOutcome.NoInternet
        }
        return try {
            SearchOutcome.Results(tidy(parse(body, near), near))
        } catch (_: JSONException) {
            SearchOutcome.NotFound
        }
    }

    private fun parse(body: String, near: Pair<Double, Double>?): List<SearchHit> {
        val features = JSONObject(body).getJSONArray("features")
        return (0 until features.length()).mapNotNull { i ->
            val feature = features.getJSONObject(i)
            val p = feature.getJSONObject("properties")
            if (!p.optString("countrycode").equals("US", ignoreCase = true)) return@mapNotNull null
            val coordinates = feature.getJSONObject("geometry").getJSONArray("coordinates")
            val lng = coordinates.getDouble(0)
            val lat = coordinates.getDouble(1)
            val street = listOfNotNull(p.text("housenumber"), p.text("street")).joinToString(" ").ifEmpty { null }
            val city = p.text("city") ?: p.text("county")
            val name = p.text("name")
            val hit = if (name != null) {
                SearchHit(name, listOfNotNull(street, city).joinToString(", "), lat, lng, null)
            } else {
                SearchHit(street ?: city ?: return@mapNotNull null, if (street != null) city.orEmpty() else "", lat, lng, null)
            }
            hit.copy(miles = near?.let { miles(it.first, it.second, lat, lng) }, road = p.optString("osm_key") == "highway")
        }
    }

    /**
     * Drop repeats of the same place, and far-away results when there are nearby ones.
     * Closest first, so of several shops with the same name the one down the road leads.
     */
    private fun tidy(hits: List<SearchHit>, near: Pair<Double, Double>?): List<SearchHit> {
        val unique = hits.fold(listOf<SearchHit>()) { kept, hit ->
            if (kept.any { it.name == hit.name && miles(it.lat, it.lng, hit.lat, hit.lng) < 0.1 }) kept else kept + hit
        }
        if (near == null) return unique
        val nearby = unique.filter { it.miles!! <= NEARBY_MILES }
        return nearby.ifEmpty { unique }.sortedBy { it.miles }
    }

    private fun JSONObject.text(key: String): String? = optString(key).trim().takeIf { it.isNotEmpty() }

    companion object {
        const val BASE_URL = "https://photon.komoot.io/api/"
        const val REVERSE_URL = "https://photon.komoot.io/reverse"
        private const val LIMIT = 10
        private const val MAX_DROPS = 3
        internal const val NEARBY_MILES = 60.0
        private const val LOCAL_MILES = 30.0

        /** Photon's bbox (west,south,east,north) reaching about [LOCAL_MILES] each way. */
        private fun box(lat: Double, lng: Double): String {
            val dLat = LOCAL_MILES / 69.0
            val dLng = LOCAL_MILES / (69.0 * cos(Math.toRadians(lat)))
            // Kept inside the world's edges: Photon refuses a box past ±180 / ±90.
            return "%.4f,%.4f,%.4f,%.4f".format(
                java.util.Locale.US,
                (lng - dLng).coerceAtLeast(-180.0),
                (lat - dLat).coerceAtLeast(-90.0),
                (lng + dLng).coerceAtMost(180.0),
                (lat + dLat).coerceAtMost(90.0),
            )
        }

        /** Straight-line miles between two points. */
        fun miles(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
            val r = Math.toRadians(1.0)
            val a = sin((lat2 - lat1) * r / 2).pow(2) + cos(lat1 * r) * cos(lat2 * r) * sin((lng2 - lng1) * r / 2).pow(2)
            return 2 * 3958.8 * asin(sqrt(a))
        }
    }
}
