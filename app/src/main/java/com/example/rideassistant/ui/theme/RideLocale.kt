package com.example.rideassistant.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import java.util.Locale

/** The locale to format numbers and dates with; reads the configuration so a language change recomposes. */
@Composable
fun currentLocale(): Locale = LocalConfiguration.current.locales[0]
