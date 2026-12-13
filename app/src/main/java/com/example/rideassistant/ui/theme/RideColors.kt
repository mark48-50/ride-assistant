package com.example.rideassistant.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Every colour in the app, as flat values. No composable holds a colour literal.
 *
 * Nothing here is a ramp: a "shade" is a different token, never a gradient. Depth comes from
 * flat fills, solid hairlines and the off-white family.
 */
object RideColors {
    // ---- Appendix C1: the existing palette, preserved exactly -------------------------------
    val Back = Color(0xFF0B1515)
    val Panel = Color(0xFF112022)
    val Mint = Color(0xFF31EAD2)
    val Muted = Color(0xFFADBDBA)
    val Line = Color(0xFF335454)
    val Cyan = Color(0xFF30F2E4)
    val Amber = Color(0xFFFFA452)
    val Coral = Color(0xFFF46049)
    val Red = Color(0xFFFF6768)

    // The Java code has a second, slightly different palette for sheets and the fuel panel.
    // Both are kept as named tokens. Whether to unify them is an owner decision.
    val SheetBack = Color(0xFF101316)
    val SheetPanel = Color(0xFF151B20)
    val SheetLine = Color(0xFF354249)
    val SheetMuted = Color(0xFFADB9C9)
    val SheetCoral = Color(0xFFFF8079)

    val NotificationSurface = Color(0xFF151B20)
    val NotificationStroke = Color(0xFF30424B)
    val RouteContour = Color(0xFF244442)
    val RouteContourBack = Color(0xFF101E1F)

    // ---- Appendix C2: the off-white family --------------------------------------------------
    /** Primary ink: digits, needle shaft, titles, body text. */
    val OffWhite100 = Color(0xFFF4F2EC)
    /** Needle hub, thumb outer layer, filled primary icons, text on coral or mint. */
    val OffWhite200 = Color(0xFFE8E5DC)
    /** Thumb inner layer, route marker rings, pressed highlight. */
    val OffWhite300 = Color(0xFFD6D2C6)
    /** Hairlines on off-white fills, secondary labels on light fills. */
    val OffWhite400 = Color(0xFFB9B5A8)
    /** Quiet dividers and inactive ticks on a dark surface. */
    val OffWhite500 = Color(0xFF8C897F)

    val Ink = OffWhite100

    // ---- Appendix B: the solid replacements for the three gradient sites --------------------
    // Slider track layers (B1): the old light-to-dark pairs are now one solid each.
    val TrackShade = Color(0xFF080E14)
    val TrackMid = Color(0xFF334352)
    val TrackCore = Color(0xFF1C2C39)
    // Slider state colours, the per-channel average of the old stops, rounded down.
    val SliderStart = Color(0xFF23AD97)
    val SliderEnd = Color(0xFF9A524A)
    val SliderTrackStart = Color(0xFF15332F)
    val SliderTrackEnd = Color(0xFF3D242A)
    // Gauge housing (B3): the middle stop of the old bezel ramp.
    val Bezel = Color(0xFF272F30)
    val BezelOutline = Color(0xFF495654)
    val BezelRing = Color(0xFF3B8479)
    val GaugeFace = Color(0xFF0E1716)
    val ScrewBase = Color(0xFF151C1D)
    val ScrewHead = Color(0xFF83918E)
    val ScrewSlot = Color(0xFF293331)

    // ---- Gauge, fuel, media and sheet details ------------------------------------------------
    val DialTrack = Color(0xFF23343A)
    val EcoGreen = Color(0xFF62E39A)
    val TickDim = Color(0xFF64858A)
    val GlassWake = Color(0xFF8AF6E8)
    val GlassDot = Color(0xFF82FFEC)
    val TankCell = Color(0xFF1F3C3C)
    val TabActive = Color(0xFF152728)
    val TabFocus = Color(0xFF1C3539)
    val CoverBack = Color(0xFF233C49)
    val ChoiceOn = Color(0xFF23584D)
    val FocusFocus = Color(0xFF204B49)
    val AllowBack = Color(0xFF203C43)
    val LegendAmber = Color(0xFFFFBF59)
    val OnMint = Color(0xFF09241F)
    val SheetScrim = Color(0xAA000000)
    /** Dims the real home screen behind a tutorial step; the highlighted part is cut out of it. */
    val TutorialScrim = Color(0xD2000000)
    val Transparent = Color(0x00000000)
}
