package com.example.rideassistant.shell

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

class ShellActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val buildIdentifier = packageName
        setContent {
            RideTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text("Ride Assistant", style = MaterialTheme.typography.headlineMedium)
                        Text(buildIdentifier, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

private val RidePalette = darkColorScheme(
    background = Color(0xFF0B1515),
    surface = Color(0xFF0B1515),
    surfaceVariant = Color(0xFF112022),
    primary = Color(0xFF31EAD2),
    onSurface = Color(0xFFF3F7F5),
    onSurfaceVariant = Color(0xFFADBDBA),
    outline = Color(0xFF335454),
)

@Composable
private fun RideTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = RidePalette, content = content)
}
