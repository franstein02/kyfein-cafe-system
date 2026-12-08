package com.example.kyfein_frontend.ui.components

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.kyfein_frontend.service.LocationHelper
import com.example.kyfein_frontend.ui.theme.KyfeinColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import java.net.URLEncoder
import java.util.Locale

data class NominatimResult(val displayName: String, val lat: Double, val lon: Double)

@Composable
fun MapLokasiPickerDialog(
    initialLat: Double,
    initialLng: Double,
    radiusMeter: Double,
    onDismiss: () -> Unit,
    onLocationSelected: (Double, Double) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedLat by remember { mutableDoubleStateOf(initialLat) }
    var selectedLng by remember { mutableDoubleStateOf(initialLng) }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<NominatimResult>>(emptyList()) }
    var mapViewRef by remember { mutableStateOf<MapView?>(null) }

    fun updateMapPin(mv: MapView, lat: Double, lng: Double, zoomTo: Double? = null) {
        val pt = GeoPoint(lat, lng)
        mv.overlays.removeAll { it is Marker || it is Polygon }

        val circle = Polygon().apply {
            points = Polygon.pointsAsCircle(pt, radiusMeter.coerceAtLeast(10.0))
            fillPaint.color = AndroidColor.argb(45, 27, 67, 50)
            outlinePaint.color = AndroidColor.rgb(27, 67, 50)
            outlinePaint.strokeWidth = 3f
        }
        val marker = Marker(mv).apply {
            position = pt
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            title = "Titik Lokasi Cafe"
        }
        mv.overlays.add(circle)
        mv.overlays.add(marker)
        if (zoomTo != null) mv.controller.setZoom(zoomTo)
        mv.controller.animateTo(pt)
        mv.invalidate()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.95f).heightIn(max = 640.dp),
            shape = RoundedCornerShape(20.dp),
            color = KyfeinColors.Surface
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Pilih Titik Lokasi Cafe", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = null) }
                }

                // Nominatim OSM address search
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Cari alamat / nama tempat...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (searchQuery.isNotBlank()) {
                                scope.launch {
                                    searchResults = searchNominatim(searchQuery)
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
                    ) {
                        Icon(Icons.Default.Search, contentDescription = "Cari")
                    }
                }

                if (searchResults.isNotEmpty()) {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 135.dp)) {
                        items(searchResults) { res ->
                            Text(
                                res.displayName,
                                fontSize = 12.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedLat = res.lat
                                        selectedLng = res.lon
                                        searchResults = emptyList()
                                        mapViewRef?.let { updateMapPin(it, res.lat, res.lon, 17.0) }
                                    }
                                    .padding(vertical = 8.dp, horizontal = 4.dp)
                            )
                            HorizontalDivider()
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Interactive OSMDroid Map
                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            MapView(ctx).apply {
                                setTileSource(TileSourceFactory.MAPNIK)
                                setMultiTouchControls(true)
                                controller.setZoom(16.0)
                                controller.setCenter(GeoPoint(selectedLat, selectedLng))
                                overlays.add(
                                    MapEventsOverlay(object : MapEventsReceiver {
                                        override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                                            selectedLat = p.latitude
                                            selectedLng = p.longitude
                                            updateMapPin(this@apply, p.latitude, p.longitude)
                                            return true
                                        }

                                        override fun longPressHelper(p: GeoPoint): Boolean = false
                                    })
                                )
                                updateMapPin(this, selectedLat, selectedLng)
                                mapViewRef = this
                            }
                        }
                    )

                    // Overlay GPS & Zoom buttons
                    Column(
                        modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SmallFloatingActionButton(
                            onClick = {
                                scope.launch {
                                    LocationHelper.getCurrentLocation(context)?.let { loc ->
                                        selectedLat = loc.latitude
                                        selectedLng = loc.longitude
                                        mapViewRef?.let { updateMapPin(it, loc.latitude, loc.longitude, 17.0) }
                                    }
                                }
                            },
                            containerColor = KyfeinColors.Surface
                        ) {
                            Icon(Icons.Default.MyLocation, contentDescription = "GPS", tint = KyfeinColors.Primary)
                        }
                        SmallFloatingActionButton(
                            onClick = { mapViewRef?.controller?.zoomIn() },
                            containerColor = KyfeinColors.Surface
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Zoom In")
                        }
                        SmallFloatingActionButton(
                            onClick = { mapViewRef?.controller?.zoomOut() },
                            containerColor = KyfeinColors.Surface
                        ) {
                            Icon(Icons.Default.Remove, contentDescription = "Zoom Out")
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    "Koordinat: ${String.format(Locale.US, "%.8f", selectedLat)}, ${String.format(Locale.US, "%.8f", selectedLng)} · Radius ${radiusMeter.toInt()}m",
                    fontSize = 11.5.sp,
                    color = KyfeinColors.TextMuted
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                        Text("Batal")
                    }
                    Button(
                        onClick = { onLocationSelected(selectedLat, selectedLng) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = KyfeinColors.Primary)
                    ) {
                        Text("Gunakan Lokasi Ini")
                    }
                }
            }
        }
    }
}

private suspend fun searchNominatim(query: String): List<NominatimResult> = withContext(Dispatchers.IO) {
    try {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val req = Request.Builder()
            .url("https://nominatim.openstreetmap.org/search?q=$q&format=jsonv2&limit=5&addressdetails=1")
            .header("User-Agent", "KyfeinApp/1.0 (attendance-geofence)")
            .build()
        OkHttpClient().newCall(req).execute().use { resp ->
            val body = resp.body?.string() ?: return@withContext emptyList()
            val arr = JSONArray(body)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.getJSONObject(i)
                val lat = obj.optString("lat").toDoubleOrNull() ?: return@mapNotNull null
                val lon = obj.optString("lon").toDoubleOrNull() ?: return@mapNotNull null
                NominatimResult(obj.optString("display_name"), lat, lon)
            }
        }
    } catch (_: Exception) {
        emptyList()
    }
}
