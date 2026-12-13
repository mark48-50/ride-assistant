package com.example.rideassistant.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.rideassistant.RideApplication
import com.example.rideassistant.domain.RoutePoint
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Opt-in helper for looking at Ride Data and Trip details on a phone: it replaces the history of the
 * installed test build (`.kmig`) with one made-up ride along a public road grid. It never runs in
 * the normal suite. Run with `-e seedRide true` through `am instrument`.
 */
@RunWith(AndroidJUnit4::class)
class SeedRideTest {
    @Test fun seedOneSampleRide() {
        assumeTrue("pass -e seedRide true to seed a sample ride", InstrumentationRegistry.getArguments().getString("seedRide") == "true")
        val context = ApplicationProvider.getApplicationContext<Context>()
        val container = (context as RideApplication).container
        // Waypoints near central Bengaluru, joined by straight legs; every leg is 80 points two seconds apart.
        val waypoints = listOf(
            12.9352 to 77.6245, 12.9500 to 77.6100, 12.9716 to 77.5946, 12.9780 to 77.6080, 12.9850 to 77.6400,
        )
        val route = ArrayList<RoutePoint>()
        var t = 2000L
        for (leg in 0 until waypoints.size - 1) {
            val (la, lo) = waypoints[leg]
            val (lb, lc) = waypoints[leg + 1]
            for (i in 0 until 80) {
                val f = i / 80.0
                val speed = 38.0 + 24.0 * Math.sin((route.size / 18.0)) - if (leg == 2 && i in 20..50) 28.0 else 0.0
                route += RoutePoint(
                    t, Math.round((la + (lb - la) * f) * 1e5), Math.round((lo + (lc - lo) * f) * 1e5),
                    Math.round(Math.max(3.0, speed) * 10),
                )
                t += 2000
            }
        }
        val start = System.currentTimeMillis() - 3_600_000L
        runBlocking {
            container.settings.setTutorialSeen(true)
            container.settings.setSetupSeen(true)
            container.settings.setBikeSetupSeen(true)
            val repository = (container.store.open() as StoreState.Ready).repository
            repository.deleteAllRideData()
            repository.finalizeRide(NewRide(start, start + t, t, 11.8, 36.5, 68.0, 0.2, 111f, route))
        }
    }
}
