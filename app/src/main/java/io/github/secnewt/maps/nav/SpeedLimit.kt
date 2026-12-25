package io.github.secnewt.maps.nav

import org.json.JSONException
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * The speed limit where I am, from the route itself: my Valhalla server sends OpenStreetMap's
 * limit for each stretch of road along with the route, so nothing extra is asked of anyone.
 */
object SpeedLimit {
    private const val MPH_PER_KMH = 0.621371
    private const val MPH_PER_MS = 2.236936

    /**
     * The limit in mph from Ferrostar's annotation for the current stretch, or null when the
     * map data has none (or says there's no limit). [json] looks like
     * `{"maxspeed": {"speed": 40, "unit": "mph"}, ...}`.
     */
    fun mph(json: String?): Int? {
        if (json.isNullOrBlank()) return null
        val max = try {
            JSONObject(json).optJSONObject("maxspeed")
        } catch (_: JSONException) {
            null
        } ?: return null
        if (!max.has("speed")) return null
        val speed = max.optDouble("speed", Double.NaN).takeIf { it.isFinite() && it > 0 } ?: return null
        return when (max.optString("unit", "km/h")) {
            "mph" -> speed.roundToInt()
            else -> {
                // Stored in km/h: back to mph. US limits are whole 5s, so snap when that's close.
                val mph = speed * MPH_PER_KMH
                val five = (mph / 5).roundToInt() * 5
                if (kotlin.math.abs(mph - five) <= 1.5) five else mph.roundToInt()
            }
        }
    }

    /** My speed in whole mph, from the GPS reading in meters per second. */
    fun mphFromMetersPerSecond(ms: Double?): Int? = ms?.takeIf { it.isFinite() && it >= 0 }?.let { (it * MPH_PER_MS).roundToInt() }

    /**
     * Over the limit by enough to point out (5 mph). Once over, it stays over until 3 over
     * ([wasOver]), so hovering right at 5 over doesn't make it blink.
     */
    fun isOver(speed: Int?, limit: Int?, wasOver: Boolean = false): Boolean =
        speed != null && limit != null && speed >= limit + if (wasOver) 3 else 5
}
