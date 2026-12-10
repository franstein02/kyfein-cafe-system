package com.example.kyfein_frontend.service

import com.example.kyfein_frontend.domain.BusinessMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.osmdroid.util.GeoPoint
import java.util.Locale
import java.util.concurrent.TimeUnit

data class OsmRouteResult(
    val points: List<GeoPoint>,
    val distanceMeters: Double,
    val durationMinutes: Double,
    val isRoadRoute: Boolean
)

/**
 * OpenStreetMap OSRM Routing client returning road polyline coordinates, route distance,
 * and estimated travel duration from employee GPS to Kyfein Cafe.
 * Falls back cleanly to a direct polyline if offline or OSRM is unreachable.
 */
object OsmRoutingHelper {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    suspend fun fetchRoute(
        startLat: Double,
        startLng: Double,
        endLat: Double,
        endLng: Double
    ): OsmRouteResult = withContext(Dispatchers.IO) {
        val straightMeters = BusinessMath.haversineDistanceMeters(startLat, startLng, endLat, endLng)
        val fallback = OsmRouteResult(
            points = listOf(GeoPoint(startLat, startLng), GeoPoint(endLat, endLng)),
            distanceMeters = straightMeters,
            durationMinutes = (straightMeters / 80.0).coerceAtLeast(1.0),
            isRoadRoute = false
        )
        try {
            val url = String.format(
                Locale.US,
                "https://router.project-osrm.org/route/v1/driving/%.6f,%.6f;%.6f,%.6f?overview=full&geometries=geojson",
                startLng, startLat, endLng, endLat
            )
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "KyfeinApp/1.0 (com.example.kyfein_frontend)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext fallback
                val body = resp.body?.string() ?: return@withContext fallback
                val json = JSONObject(body)
                val routes = json.optJSONArray("routes") ?: return@withContext fallback
                if (routes.length() == 0) return@withContext fallback
                val route0 = routes.getJSONObject(0)
                val dist = route0.optDouble("distance", straightMeters)
                val durMin = route0.optDouble("duration", 60.0) / 60.0
                val coords = route0.getJSONObject("geometry").getJSONArray("coordinates")
                val pts = mutableListOf<GeoPoint>()
                for (i in 0 until coords.length()) {
                    val pair = coords.getJSONArray(i)
                    pts.add(GeoPoint(pair.getDouble(1), pair.getDouble(0)))
                }
                if (pts.size < 2) fallback else OsmRouteResult(pts, dist, durMin, true)
            }
        } catch (_: Exception) {
            fallback
        }
    }
}
