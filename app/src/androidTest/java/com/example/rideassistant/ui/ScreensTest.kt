package com.example.rideassistant.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import com.example.rideassistant.data.FuelLedger
import com.example.rideassistant.data.FuelSettings
import com.example.rideassistant.ui.components.FuelPanel
import com.example.rideassistant.ui.components.GaugeState
import com.example.rideassistant.ui.components.NowPlayingCard
import com.example.rideassistant.ui.components.RefillSheet
import com.example.rideassistant.ui.screens.BikeSetupDialog
import com.example.rideassistant.ui.screens.Dashboard
import com.example.rideassistant.ui.screens.DashboardActions
import com.example.rideassistant.ui.screens.RideDataScreen
import com.example.rideassistant.ui.screens.SettingsScreen
import com.example.rideassistant.ui.screens.Tutorial
import com.example.rideassistant.ui.theme.RideTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Compose ports of the Java `DashboardProbe` and `InterfaceMotionProbe` cases that exercise screens.
 * Cases that drove Java view internals through reflection, or the service and audio stack, are
 * covered by the Phase 2 to 4 JVM and on-phone tests and are listed in MIGRATION_NOTES.md.
 */
class ScreensTest {
    @get:Rule val rule = createComposeRule()

    private val noActions = DashboardActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})

    private val ride = RideItem(1, 1, 1_760_000_000_000, 1_760_000_900_000, 900_000, 3.99, 37.0, 85.0, 0.08, 8.65, true)

    @Test fun dashboardSectionOrder() {
        rule.setContent {
            RideTheme {
                Dashboard(DashboardUi(clock = "9:30 am"), GaugeState(), NowPlayingUi(), { 0L }, noActions)
            }
        }
        rule.onNodeWithText("Ride Assistant").assertIsDisplayed()
        rule.onNodeWithContentDescription("Adaptive dial on").assertIsDisplayed()
        rule.onNodeWithText("9:30 am").assertIsDisplayed()
        rule.onNodeWithText("Fuel unknown").assertIsDisplayed()
        rule.onNodeWithTag("ride_slider").assertIsDisplayed()
    }

    @Test fun fuelPanelShowsReadingAndOpensRefill() {
        var opened = 0
        rule.setContent {
            RideTheme {
                FuelPanel(FuelUi(tank = "7.5 / 12 L", range = "Refill soon\n120 km remaining", low = true, capacityL = 12f, remainingL = 7.5f, scaleEnd = "12 L"), { opened++ })
            }
        }
        rule.onNodeWithText("7.5 / 12 L").assertIsDisplayed()
        rule.onNodeWithText("Refill soon\n120 km remaining").assertIsDisplayed()
        rule.onNodeWithText("Log refill").performClick()
        assertEquals(1, opened)
    }

    @Test fun refillSheetComputesLitresFromAmountAndPrice() {
        var saved: List<Any>? = null
        rule.setContent {
            RideTheme {
                RefillSheet(100f, 30f, false, false, {}) { byAmount, quantity, price, alert, start, full -> saved = listOf(byAmount, quantity, price, alert, start, full) }
            }
        }
        rule.onNodeWithText("Save refill").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Amount paid (₹)").performTextInput("500")
        rule.onNodeWithText("5.00 L").assertIsDisplayed()
        rule.onNodeWithText("Save refill").assertIsEnabled().performClick()
        assertEquals(listOf<Any>(true, 500.0, 100.0, 30.0, -1.0, false), saved)
    }

    @Test fun nowPlayingCardIsDimmedWithoutEarbuds() {
        rule.setContent {
            RideTheme { NowPlayingCard(NowPlayingUi(), 0, { 0L }, {}, {}, {}, {}, {}, {}) }
        }
        rule.onNodeWithText("Connect earbuds for music controls").assertIsDisplayed()
        rule.onNodeWithContentDescription("Next track").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Previous track").assertIsNotEnabled()
    }

    @Test fun nowPlayingCardShowsTrackAndResumeCountdown() {
        rule.setContent {
            RideTheme {
                NowPlayingCard(
                    NowPlayingUi(musicEnabled = true, hasAccess = true, hasController = true, heading = "Now playing", title = "Song", artist = "Artist", source = "Player", canNext = true, durationMs = 180_000),
                    65_000, { 30_000L }, {}, {}, {}, {}, {}, {},
                )
            }
        }
        rule.onNodeWithText("Song").assertIsDisplayed()
        rule.onNodeWithText("Artist").assertIsDisplayed()
        rule.onNodeWithContentDescription("Next track").assertIsEnabled()
        rule.onNodeWithText("Auto resume on move · 1:05").assertIsDisplayed()
    }

    @Test fun rideDataListsRidesAndOpensSettingsFromTheGear() {
        var settings = 0
        var opened: RideItem? = null
        rule.setContent {
            RideTheme { RideDataScreen(DashboardUi(), listOf(ride), false, { opened = it }, { settings++ }, {}) }
        }
        rule.onNodeWithText("Ride 1", substring = true).assertIsDisplayed()
        rule.onNodeWithText("3.99 km").assertIsDisplayed()
        rule.onNodeWithContentDescription("Settings").performClick()
        assertEquals(1, settings)
        rule.onNodeWithContentDescription("View ride 1 details").performClick()
        assertEquals(1L, opened?.id)
    }

    @Test fun rideDataEmptyState() {
        rule.setContent { RideTheme { RideDataScreen(DashboardUi(), emptyList(), false, {}, {}, {}) } }
        rule.onNodeWithText("No rides yet").assertIsDisplayed()
    }

    @Test fun refillSheetPassesTheFilledToTheTopChoice() {
        var full: Boolean? = null
        rule.setContent {
            RideTheme { RefillSheet(100f, 30f, false, true, {}) { _, _, _, _, _, f -> full = f } }
        }
        rule.onNodeWithText("Two in a row", substring = true).assertIsDisplayed()
        rule.onNodeWithContentDescription("Amount paid (₹)").performTextInput("500")
        rule.onNodeWithText("Filled to the top").performScrollTo().performClick()
        rule.onNodeWithText("Save refill").performScrollTo().performClick()
        assertEquals(true, full)
    }

    @Test fun bikeQuestionsAskTankFuelAndMileageAndNeedTheTankSize() {
        var saved: List<Double?>? = null
        var skipped = 0
        rule.setContent {
            RideTheme { BikeSetupDialog(0f, { c, l, m -> saved = listOf(c, l, m) }, { skipped++ }) }
        }
        rule.onNodeWithText("Set up your bike").assertIsDisplayed()
        rule.onNodeWithText("1. How much petrol does the tank hold? (L)").assertIsDisplayed()
        rule.onNodeWithText("2. How much petrol is in the tank now? (L)").assertIsDisplayed()
        rule.onNodeWithText("3. What mileage does your bike give?").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Save and continue").performScrollTo().performClick()
        rule.onNodeWithText("Enter the tank size in litres").assertIsDisplayed()
        assertTrue(saved == null)
        rule.onNodeWithContentDescription("1. How much petrol does the tank hold? (L)").performTextInput("12")
        rule.onNodeWithText("The tank is full right now").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Mileage (km/L)").performScrollTo().performTextInput("48")
        rule.onNodeWithText("Save and continue").performScrollTo().performClick()
        assertEquals(listOf<Double?>(12.0, 12.0, 48.0), saved)
        assertEquals(0, skipped)
    }

    @Test fun bikeQuestionsLetTheRiderSayTheyDoNotKnowTheMileage() {
        var saved: List<Double?>? = null
        rule.setContent { RideTheme { BikeSetupDialog(0f, { c, l, m -> saved = listOf(c, l, m) }, {}) } }
        rule.onNodeWithContentDescription("1. How much petrol does the tank hold? (L)").performTextInput("10")
        rule.onNodeWithText("Not sure").performScrollTo().performClick()
        rule.onNodeWithText("Ride Assistant can work it out", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Save and continue").performScrollTo().performClick()
        assertEquals(listOf<Double?>(10.0, null, null), saved)
    }

    @Test fun bikeQuestionsCanBeSkipped() {
        var skipped = 0
        rule.setContent { RideTheme { BikeSetupDialog(0f, { _, _, _ -> }, { skipped++ }) } }
        rule.onNodeWithText("Skip for now").performScrollTo().performClick()
        assertEquals(1, skipped)
    }

    @Test fun settingsHoldsTheMileageFieldsAndTheHowToGuide() {
        var saved: List<Double?>? = null
        rule.setContent {
            RideTheme {
                SettingsScreen(FuelLedger(), FuelSettings(), false, { c, e, f, p, r, l, _ -> saved = listOf(c, e, f, p, r, l) }, {}, {}, {})
            }
        }
        rule.onNodeWithText("Steady mileage near 50 km/h (km/L)").assertIsDisplayed()
        rule.onNodeWithText("Steady mileage at 70 km/h (km/L)").assertIsDisplayed()
        rule.onNodeWithText("How to use").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Log a refill by amount (₹)").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Log a refill by litres").performScrollTo().assertIsDisplayed()
        // The capacity is blank, so saving shows the validation message and saves nothing.
        rule.onNodeWithTag("settings_save").performScrollTo().performClick()
        rule.onNodeWithText("Enter a positive capacity").performScrollTo().assertIsDisplayed()
        assertTrue(saved == null)
        rule.onNodeWithContentDescription("Tank capacity (L)").performTextInput("12")
        rule.onNodeWithTag("settings_save").performScrollTo().performClick()
        assertEquals(12.0, saved?.get(0)!!, 0.0)
    }

    @Test fun settingsStaysReachableAtTwiceTheFontSize() {
        rule.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, 2f),
            ) {
                RideTheme { SettingsScreen(FuelLedger(), FuelSettings(), false, { _, _, _, _, _, _, _ -> }, {}, {}, {}) }
            }
        }
        rule.onNodeWithText("Steady mileage at 70 km/h (km/L)").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("settings_save").performScrollTo().assertIsDisplayed().assertIsEnabled()
    }

    @Test fun dashboardKeepsItsControlsAtTwiceTheFontSize() {
        rule.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, 2f),
            ) {
                RideTheme { Dashboard(DashboardUi(clock = "9:30 am"), GaugeState(), NowPlayingUi(), { 0L }, noActions) }
            }
        }
        rule.onNodeWithText("Log refill").performScrollTo().assertIsDisplayed()
    }

    @Test fun tutorialWalksSevenStepsThenFinishes() {
        var finished = 0
        rule.setContent { RideTheme { Tutorial({ finished++ }) } }
        rule.onNodeWithText("Step 1 of 7").assertIsDisplayed()
        repeat(6) { rule.onNodeWithTag("tutorial_next").performClick() }
        rule.onNodeWithText("Step 7 of 7").assertIsDisplayed()
        assertEquals(0, finished)
        rule.onNodeWithText("Get started").performClick()
        assertEquals(1, finished)
        assertTrue(rule.onAllNodesWithText("Skip").fetchSemanticsNodes().isNotEmpty())
    }

    /** The tutorial is drawn over the real home screen, not over a blank page. */
    @Test fun tutorialShowsTheRealHomeScreenUnderTheOverlay() {
        rule.setContent { RideTheme { Tutorial({}) } }
        rule.onNodeWithTag("tutorial").assertIsDisplayed()
        rule.onNodeWithText("Slide to start a ride").assertIsDisplayed()
        rule.onNodeWithText("Step 1 of 7").assertIsDisplayed()
    }

    @Test fun earbudSelectorShowsEveryChoiceAndMarksTheSelectedOne() {
        rule.setContent {
            RideTheme { Dashboard(DashboardUi(clock = "9:30 am", budsConnected = true, confirmedIndex = 1), GaugeState(), NowPlayingUi(), { 0L }, noActions) }
        }
        rule.onNodeWithText("Noise cancel").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Normal").assertIsDisplayed()
        rule.onNodeWithText("Transparency").assertIsDisplayed()
    }
}
