package com.example.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * Authentic 8-bit NES-inspired palette interpolator for Dynamic Day/Dusk/Storm
 * and Stormy Night Duel modes, plus lightning flash illumination.
 */
data class BattlePalette(
    val skyTop: Color,
    val skyMid: Color,
    val skyHorizon: Color,
    val cloudLight: Color,
    val cloudDark: Color,
    val seaDeep: Color,
    val seaMid: Color,
    val seaLight: Color,
    val seaFoam: Color,
    val leftHullLight: Color,
    val leftHullMid: Color,
    val leftHullDark: Color,
    val rightHullLight: Color,
    val rightHullMid: Color,
    val rightHullDark: Color,
    val rainColor: Color
)

object PixelArtPalette {

    // NES-tuned Daylight Atlantic palette
    private val daySkyTop = Color(0xFF2858A8)
    private val daySkyMid = Color(0xFF4888D0)
    private val daySkyHorizon = Color(0xFF88B8E8)
    private val dayCloudLight = Color(0xFFD8E4F0)
    private val dayCloudDark = Color(0xFF8CA0B8)
    private val daySeaDeep = Color(0xFF103058)
    private val daySeaMid = Color(0xFF184878)
    private val daySeaLight = Color(0xFF2868A0)
    private val daySeaFoam = Color(0xFFC8E8F8)

    // NES Golden Dusk / Sunset Battle palette
    private val duskSkyTop = Color(0xFF282058)
    private val duskSkyMid = Color(0xFF883858)
    private val duskSkyHorizon = Color(0xFFE07838)
    private val duskCloudLight = Color(0xFFF0A868)
    private val duskCloudDark = Color(0xFF683048)
    private val duskSeaDeep = Color(0xFF141838)
    private val duskSeaMid = Color(0xFF282850)
    private val duskSeaLight = Color(0xFF583858)
    private val duskSeaFoam = Color(0xFFF0B888)

    // NES Stormy Night Duel palette (high contrast for blazing tracers & explosions)
    private val nightSkyTop = Color(0xFF060A16)
    private val nightSkyMid = Color(0xFF0C1428)
    private val nightSkyHorizon = Color(0xFF162440)
    private val nightCloudLight = Color(0xFF22304A)
    private val nightCloudDark = Color(0xFF101828)
    private val nightSeaDeep = Color(0xFF050C18)
    private val nightSeaMid = Color(0xFF0A182E)
    private val nightSeaLight = Color(0xFF142A48)
    private val nightSeaFoam = Color(0xFF6888A8)

    // Crisp incandescent ordnance & fire tokens (always pop in day & stormy night)
    val flashCore = Color(0xFFFFFCE0)
    val fireYellow = Color(0xFFFFD038)
    val fireOrange = Color(0xFFFF6E18)
    val fireCrimson = Color(0xFFD02418)
    val smokeLight = Color(0xFFB8C4CE)
    val smokeDark = Color(0xFF262C36)
    val flakBlack = Color(0xFF181C24)
    val lightningWhite = Color(0xFFE4F0FF)
    val moonGlow = Color(0xFFE8F0C8)
    val tracerBright = Color(0xFFFFF090)

    fun resolve(nightFactor: Float, duskFactor: Float, lightningFlash: Float): BattlePalette {
        val n = nightFactor.coerceIn(0f, 1f)
        val d = duskFactor.coerceIn(0f, 1f)
        val f = (lightningFlash * 0.72f).coerceIn(0f, 0.75f)

        fun blend3(day: Color, dusk: Color, night: Color): Color {
            val base = lerp(day, night, n)
            return lerp(base, dusk, d * (1f - n * 0.45f))
        }

        val skyTop = lerp(blend3(daySkyTop, duskSkyTop, nightSkyTop), lightningWhite, f * 0.85f)
        val skyMid = lerp(blend3(daySkyMid, duskSkyMid, nightSkyMid), lightningWhite, f * 0.90f)
        val skyHorizon = lerp(blend3(daySkyHorizon, duskSkyHorizon, nightSkyHorizon), lightningWhite, f * 0.75f)
        val cloudLight = lerp(blend3(dayCloudLight, duskCloudLight, nightCloudLight), lightningWhite, f * 0.65f)
        val cloudDark = lerp(blend3(dayCloudDark, duskCloudDark, nightCloudDark), Color(0xFF485C78), f * 0.55f)

        val seaDeep = lerp(blend3(daySeaDeep, duskSeaDeep, nightSeaDeep), Color(0xFF284868), f * 0.5f)
        val seaMid = lerp(blend3(daySeaMid, duskSeaMid, nightSeaMid), Color(0xFF3E6890), f * 0.55f)
        val seaLight = lerp(blend3(daySeaLight, duskSeaLight, nightSeaLight), Color(0xFF70A0C8), f * 0.65f)
        val seaFoam = lerp(blend3(daySeaFoam, duskSeaFoam, nightSeaFoam), lightningWhite, f * 0.75f)

        // Left fleet: crisp Atlantic steel-blue; Right fleet: high-contrast gunmetal iron
        // Keep clear silhouette luminance separation even at deep stormy night
        val shipShade = n * 0.38f
        val leftLight = lerp(lerp(Color(0xFFA6BCD2), Color(0xFF607C9C), shipShade), Color(0xFFD2E4F6), f * 0.50f)
        val leftMid = lerp(lerp(Color(0xFF6A829B), Color(0xFF3A5068), shipShade), Color(0xFF8AA2BA), f * 0.40f)
        val leftDark = lerp(Color(0xFF324254), Color(0xFF1A2634), shipShade)

        val rightLight = lerp(lerp(Color(0xFFB4B2AC), Color(0xFF6A707C), shipShade), Color(0xFFD6DAE2), f * 0.50f)
        val rightMid = lerp(lerp(Color(0xFF76787E), Color(0xFF424854), shipShade), Color(0xFF9096A2), f * 0.40f)
        val rightDark = lerp(Color(0xFF383C44), Color(0xFF1E222B), shipShade)

        val rainColor = lerp(Color(0x88A8C8E8), Color(0xAA78A0C8), n)

        return BattlePalette(
            skyTop = skyTop,
            skyMid = skyMid,
            skyHorizon = skyHorizon,
            cloudLight = cloudLight,
            cloudDark = cloudDark,
            seaDeep = seaDeep,
            seaMid = seaMid,
            seaLight = seaLight,
            seaFoam = seaFoam,
            leftHullLight = leftLight,
            leftHullMid = leftMid,
            leftHullDark = leftDark,
            rightHullLight = rightLight,
            rightHullMid = rightMid,
            rightHullDark = rightDark,
            rainColor = rainColor
        )
    }
}

/**
 * Dedicated hue-shifted 16-bit arcade palette (SNES / NeoGeo / Metal Slug clarity)
 * specifically tuned for the 270p pipeline — avoids muddy grey darkening while maintaining
 * crisp atmospheric depth and high silhouette separation for ships, planes, and firelight.
 */
object SixteenBitPalette {

    // Crisp Oceanic Daylight (cobalt zenith -> cerulean mid -> luminous mist horizon)
    private val daySkyTop = Color(0xFF1A468C)
    private val daySkyMid = Color(0xFF3474BA)
    private val daySkyHorizon = Color(0xFF7CB4DE)
    private val dayCloudLight = Color(0xFFEAF2FA)
    private val dayCloudDark = Color(0xFF7E98B6)
    private val daySeaDeep = Color(0xFF0A2444)
    private val daySeaMid = Color(0xFF14426C)
    private val daySeaLight = Color(0xFF286C9C)
    private val daySeaFoam = Color(0xFFD6F0FC)

    // Luminous Sunset / Golden Dusk (indigo-violet zenith -> crimson-rose -> amber gold)
    private val duskSkyTop = Color(0xFF1E1A4A)
    private val duskSkyMid = Color(0xFF7A3054)
    private val duskSkyHorizon = Color(0xFFE87A38)
    private val duskCloudLight = Color(0xFFFFBC76)
    private val duskCloudDark = Color(0xFF562846)
    private val duskSeaDeep = Color(0xFF101634)
    private val duskSeaMid = Color(0xFF242852)
    private val duskSeaLight = Color(0xFF664060)
    private val duskSeaFoam = Color(0xFFFFCA8C)

    // High-Clarity Midnight Storm (deep sapphire shadows, clean moonlight rim contrast)
    private val nightSkyTop = Color(0xFF060B18)
    private val nightSkyMid = Color(0xFF0E1B32)
    private val nightSkyHorizon = Color(0xFF1C3050)
    private val nightCloudLight = Color(0xFF2C405E)
    private val nightCloudDark = Color(0xFF121D30)
    private val nightSeaDeep = Color(0xFF040B16)
    private val nightSeaMid = Color(0xFF0C1E36)
    private val nightSeaLight = Color(0xFF1A3A5C)
    private val nightSeaFoam = Color(0xFF7CA4C4)

    val fireCore = Color(0xFFFFFCE8)
    val fireGold = Color(0xFFFFD848)
    val fireAmber = Color(0xFFFF7220)
    val fireVermilion = Color(0xFFD8281C)
    val smokeCoolLight = Color(0xFFC8D6E4)
    val smokeCoolRim = Color(0xFFEAF2FA)
    val smokeSootMid = Color(0xFF1C2430)
    val smokeSootRim = Color(0xFF3A4658)

    fun resolve(nightFactor: Float, duskFactor: Float, lightningFlash: Float): BattlePalette {
        val n = nightFactor.coerceIn(0f, 1f)
        val d = duskFactor.coerceIn(0f, 1f)
        val f = (lightningFlash * 0.70f).coerceIn(0f, 0.72f)
        val flashCol = PixelArtPalette.lightningWhite

        fun blend3(day: Color, dusk: Color, night: Color): Color {
            val base = lerp(day, night, n)
            return lerp(base, dusk, d * (1f - n * 0.42f))
        }

        val skyTop = lerp(blend3(daySkyTop, duskSkyTop, nightSkyTop), flashCol, f * 0.82f)
        val skyMid = lerp(blend3(daySkyMid, duskSkyMid, nightSkyMid), flashCol, f * 0.88f)
        val skyHorizon = lerp(blend3(daySkyHorizon, duskSkyHorizon, nightSkyHorizon), flashCol, f * 0.74f)
        val cloudLight = lerp(blend3(dayCloudLight, duskCloudLight, nightCloudLight), flashCol, f * 0.65f)
        val cloudDark = lerp(blend3(dayCloudDark, duskCloudDark, nightCloudDark), Color(0xFF4E6684), f * 0.55f)

        val seaDeep = lerp(blend3(daySeaDeep, duskSeaDeep, nightSeaDeep), Color(0xFF284C70), f * 0.48f)
        val seaMid = lerp(blend3(daySeaMid, duskSeaMid, nightSeaMid), Color(0xFF3E709A), f * 0.54f)
        val seaLight = lerp(blend3(daySeaLight, duskSeaLight, nightSeaLight), Color(0xFF72AACF), f * 0.62f)
        val seaFoam = lerp(blend3(daySeaFoam, duskSeaFoam, nightSeaFoam), flashCol, f * 0.72f)

        // Clean hue-shifted hull ramps: crisp Atlantic blue-steel (left) vs warm gunmetal iron (right)
        val shipNight = n * 0.36f
        val leftLight = lerp(lerp(Color(0xFFB8D0E6), Color(0xFF6A8EB2), shipNight), Color(0xFFDEF0FF), f * 0.48f)
        val leftMid = lerp(lerp(Color(0xFF6E8BA8), Color(0xFF3E5A78), shipNight), Color(0xFF94B2CE), f * 0.38f)
        val leftDark = lerp(Color(0xFF30445A), Color(0xFF1A283A), shipNight)

        val rightLight = lerp(lerp(Color(0xFFC4C2BA), Color(0xFF78808C), shipNight), Color(0xFFE4E8F0), f * 0.48f)
        val rightMid = lerp(lerp(Color(0xFF7A7E86), Color(0xFF48505E), shipNight), Color(0xFF9CA2AE), f * 0.38f)
        val rightDark = lerp(Color(0xFF363B46), Color(0xFF1E242E), shipNight)

        val rainColor = lerp(Color(0x88B4D4F2), Color(0xAA84B0D8), n)

        return BattlePalette(
            skyTop = skyTop,
            skyMid = skyMid,
            skyHorizon = skyHorizon,
            cloudLight = cloudLight,
            cloudDark = cloudDark,
            seaDeep = seaDeep,
            seaMid = seaMid,
            seaLight = seaLight,
            seaFoam = seaFoam,
            leftHullLight = leftLight,
            leftHullMid = leftMid,
            leftHullDark = leftDark,
            rightHullLight = rightLight,
            rightHullMid = rightMid,
            rightHullDark = rightDark,
            rainColor = rainColor
        )
    }
}
