package com.example.rideassistant

import android.app.Application
import com.example.rideassistant.data.AppContainer

/** Creates the dependency container once per process. */
class RideApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
