package com.example.rideassistant.ui.screens

import android.location.Geocoder
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.rideassistant.data.RouteCodec
import com.example.rideassistant.domain.IconConfig
import com.example.rideassistant.ui.RideItem
import com.example.rideassistant.ui.components.AnimatedIcon
import com.example.rideassistant.ui.components.PreparedRoute
import com.example.rideassistant.ui.components.RouteCanvas
import com.example.rideassistant.ui.components.StreetMap
import com.example.rideassistant.ui.components.streetMapAvailable
import com.example.rideassistant.ui.formatDuration
import com.example.rideassistant.ui.theme.RideColors
import com.example.rideassistant.ui.theme.currentLocale
import com.example.rideassistant.ui.theme.RideText
import com.example.rideassistant.domain.RoutePoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private sealed interface RouteLoad {
    data object Loading : RouteLoad
    data object Failed : RouteLoad
    data class Ready(val route: PreparedRoute, val belowAverageMs: Long) : RouteLoad
}

/** Full-screen details of one saved ride. The route is read and prepared off the main thread. */
@Composable
fun TripDetails(
    ride: RideItem,
    is24Hour: Boolean,
    loadRoute: suspend (Long) -> List<RoutePoint>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val load by produceState<RouteLoad>(RouteLoad.Loading, ride.id) {
        value = try {
            withContext(Dispatchers.Default) {
                val points = loadRoute(ride.id)
                val prepared = PreparedRoute(RouteCodec.toArrays(points))
                RouteLoad.Ready(prepared, prepared.belowAverageMs(ride.averageKmh))
            }
        } catch (_: IllegalArgumentException) { RouteLoad.Failed } catch (_: IOException) { RouteLoad.Failed }
    }
    var showLoading by remember { mutableStateOf(false) }
    LaunchedEffect(load) { if (load is RouteLoad.Loading) { delay(300); showLoading = true } }
    val ready = load as? RouteLoad.Ready
    val timeFormat = SimpleDateFormat(if (is24Hour) "HH:mm" else "h:mm a", currentLocale())
    val showMap = remember { streetMapAvailable(context) }
    var mapFailed by remember { mutableStateOf(false) }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).testTag("ride_trip_back")
                    .semantics { contentDescription = "Back to Ride Data" }
                    .clickable(role = Role.Button, onClick = onBack),
                contentAlignment = Alignment.Center,
            ) { AnimatedIcon(IconConfig.BACK, RideColors.Ink, Modifier.size(30.dp)) }
            BasicText("Ride ${ride.number}", Modifier.padding(start = 4.dp).semantics { heading() }, style = RideText.body(26, bold = true))
        }
        BasicText(
            DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ride.startMs)),
            Modifier.padding(start = 4.dp, top = 2.dp), style = RideText.body(15, RideColors.Muted),
        )
        Row(Modifier.fillMaxWidth().padding(top = 14.dp)) {
            Metric("Distance", String.format(currentLocale(), "%.2f km", ride.distanceKm), Modifier.weight(1f))
            Metric("Duration", formatDuration(ride.durationMs), Modifier.weight(1f))
            Metric("Average", String.format(currentLocale(), "%.1f km/h", ride.averageKmh), Modifier.weight(1f))
            Metric("Top", String.format(currentLocale(), "%.1f km/h", ride.topKmh), Modifier.weight(1f))
        }
        FuelSummary(ride)
        Box(Modifier.padding(top = 12.dp).fillMaxWidth().height(1.dp).background(RideColors.Line))
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            AnimatedIcon(IconConfig.GPS, RideColors.Mint, Modifier.size(26.dp), busy = load is RouteLoad.Loading)
            BasicText("GPS route", Modifier.padding(start = 8.dp).weight(1f).semantics { heading() }, style = RideText.body(18, bold = true))
            if (ready != null && ready.belowAverageMs > 0) {
                BasicText(
                    "Below average", Modifier.semantics { contentDescription = "Amber means below average for ${formatDuration(ready.belowAverageMs)}" },
                    style = RideText.body(12, RideColors.LegendAmber),
                )
            }
        }
        Box(Modifier.padding(top = 10.dp).fillMaxWidth()) {
            val screenHeight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp
            val mapHeight = maxOf(280.dp, screenHeight * 0.43f)
            Box(
                Modifier.fillMaxWidth().height(mapHeight)
                    .background(RideColors.Panel, RoundedCornerShape(12.dp))
                    .border(1.dp, RideColors.Line, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    ready != null && ready.route.size >= 2 -> {
                        RouteCanvas(ready.route, ride.averageKmh, Modifier.fillMaxSize())
                        if (showMap && !mapFailed) StreetMap(ready.route, ride.averageKmh, { mapFailed = true }, Modifier.fillMaxSize())
                    }
                    ready != null -> BasicText("Too few saved GPS points to draw a route.", Modifier.padding(16.dp), style = RideText.body(14, RideColors.Muted))
                    load is RouteLoad.Failed -> BasicText("The saved GPS route could not be read.", Modifier.padding(16.dp), style = RideText.body(14, RideColors.Muted))
                    showLoading -> BasicText("Loading route…", style = RideText.body(14, RideColors.Muted))
                }
            }
        }
        if (ready != null && ready.route.size >= 2) {
            Endpoints(ready.route, ride, timeFormat, ride.startMs)
        }
        Box(Modifier.height(24.dp))
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        BasicText(label, style = RideText.body(11, RideColors.Muted))
        BasicText(value, style = RideText.numeric(17).copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), maxLines = 1)
    }
}

@Composable
private fun FuelSummary(ride: RideItem) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        AnimatedIcon(IconConfig.FUEL, RideColors.Mint, Modifier.size(21.dp, 26.dp))
        val litres = ride.fuelLitres
        if (litres != null) {
            val mileage = if (litres > 0 && ride.distanceKm > 0) String.format(currentLocale(), "%.1f km/L", ride.distanceKm / litres) else "—"
            FuelValue("Petrol estimate", String.format(currentLocale(), "%.2f L", litres), Modifier.weight(1f))
            FuelValue("Effective mileage", mileage, Modifier.weight(1f))
            FuelValue("Estimated cost", String.format(currentLocale(), "₹%.2f", ride.fuelCost ?: 0.0), Modifier.weight(1f))
        } else {
            FuelValue("Petrol estimate", "Unavailable", Modifier.weight(1f))
        }
    }
}

@Composable
private fun FuelValue(name: String, value: String, modifier: Modifier) {
    Column(modifier.padding(start = 8.dp)) {
        BasicText(name, style = RideText.body(11, RideColors.Muted))
        BasicText(value, style = RideText.body(15, bold = true))
    }
}

@Composable
private fun Endpoints(route: PreparedRoute, ride: RideItem, format: SimpleDateFormat, startMs: Long) {
    val a = route.arrays
    val last = a.times.size - 1
    val context = LocalContext.current
    val from by produceState("", ride.id) { value = place(context, a.lat[0], a.lon[0]) }
    val to by produceState("", ride.id) { value = place(context, a.lat[last], a.lon[last]) }
    val startLabel = format.format(Date(startMs + a.times[0]))
    val endLabel = format.format(Date(startMs + a.times[last]))
    Column(Modifier.padding(top = 10.dp)) {
        Row(
            Modifier.semantics { contentDescription = "Start, $startLabel" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedIcon(IconConfig.ROUTE_START, RideColors.Mint, Modifier.size(20.dp))
            BasicText("Start  $startLabel", Modifier.padding(start = 6.dp), style = RideText.body(14))
        }
        Row(
            Modifier.padding(top = 4.dp).semantics { contentDescription = "End, $endLabel" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedIcon(IconConfig.ROUTE_END, RideColors.Red, Modifier.size(20.dp))
            BasicText("End  $endLabel", Modifier.padding(start = 6.dp), style = RideText.body(14))
        }
        if (from.isNotEmpty() || to.isNotEmpty()) {
            BasicText("From  $from\nTo       $to", Modifier.padding(top = 8.dp), style = RideText.body(13, RideColors.Muted))
        }
        BasicText(
            "Street names come from your phone's location service, which may send the start and end points of this trip to its provider.",
            Modifier.padding(top = 6.dp), style = RideText.body(11, RideColors.OffWhite500),
        )
    }
}

/** A street address when the phone can resolve one, else the coordinates. Runs off the main thread. */
private suspend fun place(context: android.content.Context, lat1e5: Double, lon1e5: Double): String = withContext(Dispatchers.IO) {
    val lat = lat1e5 / 100000.0
    val lon = lon1e5 / 100000.0
    if (Geocoder.isPresent()) {
        try {
            @Suppress("DEPRECATION")
            val addresses = Geocoder(context.applicationContext).getFromLocation(lat, lon, 1)
            val line = addresses?.firstOrNull()?.getAddressLine(0)
            if (!line.isNullOrEmpty()) return@withContext line
        } catch (_: IOException) {
        } catch (_: IllegalArgumentException) {
        }
    }
    String.format(Locale.US, "%.5f, %.5f", lat, lon)
}
