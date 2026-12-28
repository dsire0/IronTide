package com.example.ui

import com.example.battle.ShipClass
import com.example.battle.ShipRole
import com.example.ui.PixelSpriteKit.SpriteCanvas
import com.example.ui.PixelSpriteKit.parseAscii
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Handcrafted palette-indexed pixel-art warship & turret sprite bank for IronTide's
 * 16-Bit (270p) and 8-Bit (180p) rendering engines.
 *
 * Every bridge tower, pagoda mast, armored casemate, raked funnel, barbette, crane, hull bow,
 * and 9-angle rotating turret is authored pixel-by-pixel via ASCII palette templates so warships
 * share the exact same crisp, solid pixel-art fidelity as the turrets.
 */
internal object PixelShipSprites {

    // Palette LUT indices (aligned 1:1 with PixelSpriteKit)
    const val IDX_TRANSPARENT = PixelSpriteKit.IDX_TRANSPARENT
    const val IDX_OUTLINE = PixelSpriteKit.IDX_OUTLINE
    const val IDX_HULL_DEEP = PixelSpriteKit.IDX_DEEP
    const val IDX_HULL_DARK = PixelSpriteKit.IDX_DARK
    const val IDX_HULL_MID = PixelSpriteKit.IDX_MID
    const val IDX_HULL_LIGHT = PixelSpriteKit.IDX_LIGHT
    const val IDX_STEEL_RIM = PixelSpriteKit.IDX_RIM
    const val IDX_RED_HULL = PixelSpriteKit.IDX_ACCENT_RED
    const val IDX_TEAK_DECK = PixelSpriteKit.IDX_WARM_WOOD
    const val IDX_WINDOW = PixelSpriteKit.IDX_GLOW
    const val IDX_CAMO = PixelSpriteKit.IDX_CAMO
    const val IDX_CHAR = PixelSpriteKit.IDX_CHAR

    const val TURRET_ANGLE_COUNT = 9
    const val HEADING_ASPECT_COUNT = 5 // Legacy discrete aspect indices (mapped cleanly onto continuous 72-step yaw)
    const val YAW_STEP_COUNT = 72 // 5° per step across full 360° — zero snap flipping!
    private const val MAX_HULL_CACHE_ENTRIES = 160

    data class TurretMount(
        val offsetX: Int,
        val offsetY: Int,
        val isFore: Boolean,
        val barrelCount: Int,
        val isCapital: Boolean,
        val depth: Float = 0f
    )

    data class ShipSpriteSpec(
        val sprite: PixelSprite,
        val mounts: List<TurretMount>,
        val bowWakeX: Int,
        val bowWakeY: Int,
        val sternWakeX: Int,
        val sternWakeY: Int
    )

    private val hullCache = object : LinkedHashMap<Int, ShipSpriteSpec>(MAX_HULL_CACHE_ENTRIES + 8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, ShipSpriteSpec>?): Boolean =
            size > MAX_HULL_CACHE_ENTRIES
    }

    /** Converts faction-relative headingAngle to continuous screen-space worldYaw in [-PI..PI] (0=+X right, +PI/2=toward camera). */
    fun worldYawOf(side: com.example.battle.Side, headingAngle: Float): Float {
        var w = if (side == com.example.battle.Side.LEFT) headingAngle else PI.toFloat() - headingAngle
        val twoPi = (PI * 2.0).toFloat()
        while (w > PI.toFloat()) w -= twoPi
        while (w < -PI.toFloat()) w += twoPi
        return w
    }

    /** Quantizes continuous worldYaw to one of 72 smooth 5° steps [0..71]. */
    fun yawToStep(worldYaw: Float): Int {
        val raw = (worldYaw / (PI.toFloat() * 2f) * YAW_STEP_COUNT).roundToInt()
        return ((raw % YAW_STEP_COUNT) + YAW_STEP_COUNT) % YAW_STEP_COUNT
    }

    /** Computes continuous screen-space barrel azimuth toward the enemy fleet across all 360° hull headings. */
    fun turretScreenAzimuth(side: com.example.battle.Side, worldYaw: Float, relativeTurretYaw: Float): Float {
        val towardCam = sin(worldYaw) >= 0f
        return if (side == com.example.battle.Side.LEFT) {
            if (towardCam) worldYaw - relativeTurretYaw else worldYaw + relativeTurretYaw
        } else {
            if (towardCam) worldYaw + relativeTurretYaw else worldYaw - relativeTurretYaw
        }
    }

    /** Maps continuous ship headingAngle [-PI..PI] to one of 5 canonical aspect indices (kept for compatibility). */
    fun headingToAspect(headingAngle: Float): Int {
        val absCos = abs(cos(headingAngle))
        val towardCamera = sin(headingAngle) >= 0f
        return when {
            absCos >= 0.88f -> 0
            absCos >= 0.52f -> if (towardCamera) 1 else 3
            else -> if (towardCamera) 2 else 4
        }
    }

    /** Returns +1 if the ship's bow currently points right on screen, -1 if it points left. */
    fun bowScreenDir(side: com.example.battle.Side, headingAngle: Float): Int {
        val sideDir = if (side == com.example.battle.Side.LEFT) 1f else -1f
        return if (cos(headingAngle) * sideDir >= 0f) 1 else -1
    }

    internal val capitalTurret16: Array<PixelSprite> by lazy { buildCapitalTurretSheet(hiRes = true) }
    internal val escortTurret16: Array<PixelSprite> by lazy { buildEscortTurretSheet(hiRes = true) }
    internal val capitalTurret8: Array<PixelSprite> by lazy { buildCapitalTurretSheet(hiRes = false) }
    internal val escortTurret8: Array<PixelSprite> by lazy { buildEscortTurretSheet(hiRes = false) }
    internal val destroyedTurret16: PixelSprite by lazy { buildDestroyedTurretSprite(hiRes = true) }
    internal val destroyedTurret8: PixelSprite by lazy { buildDestroyedTurretSprite(hiRes = false) }

    // Handcrafted 16-bit superstructure, funnel, barbette, and equipment ASCII modules
    private val bridgeBismarck16 by lazy {
        parseAscii(8, 29, arrayOf(
            "........h........",
            ".......dhl.......",
            ".....hhdhlhh.....",
            ".......dhl.......",
            "...hhhhlmhhhh....",
            ".......dhl.......",
            "......odmlo......",
            ".....ohlllho.....",
            "....ohmmmlmho....",
            "....odcwwwcdo....",
            "....okddddkdo....",
            "...ohhhllllhho...",
            "..ohllmmmmlllho..",
            "..odmmwwwwmmlho..",
            "..odmccccccmlho..",
            "..odmmllllmmmdo..",
            ".ohhlmmmmmmmlhho.",
            ".odmmmdlllmmmdmo.",
            ".odmwmmdmmdmwmmo.",
            ".okdddddddddddko.",
            "ohhhllllllllllhho",
            "ohllmmmmmmmmmmlho",
            "odmmwmmwmmwmmwmdo",
            "odmmmmmmmmmmmmmdo",
            "okdddddddddddddkO".lowercase(),
            "okddddddddddddkko",
            "okkkkkkkkkkkkkkko",
            "okkkkkkkkkkkkkkko",
            "okkkkkkkkkkkkkkko",
            "okkkkkkkkkkkkkkko"
        ))
    }

    private val bridgeYamato16 by lazy {
        parseAscii(9, 31, arrayOf(
            ".........h.........",
            "........dhl........",
            "......hhdhlhh......",
            "........dhl........",
            "..hhhhhhlmhhhhhh...",
            ".......ohllho......",
            "......ohmmmlho.....",
            ".....ohllmmllho....",
            ".....odmwwwwmdo....",
            "....ohhhllllhhho...",
            "....odmmmmmmmmdo...",
            "...ohllmmmmmmllho..",
            "...odmmwmmwmmwmdo..",
            "..ohhhllllllllhhho.",
            "..ohllmmmmmmmmllho.",
            "..odmccccccccccmdo.",
            "..odmmwwwwwwwwmmdo.",
            ".ohhlmmmmmmmmmmlhho",
            ".odmmmmmmmmmmmmmmdo",
            ".odmmwmmwmmwmmwmmmo",
            ".okddddddddddddddko",
            "ohhhllllllllllllhho",
            "ohllmmmmmmmmmmmmlho",
            "odmmwmmwmmwmmwmmmdo",
            "odmmmmmmmmmmmmmmmdo",
            "okdddddddddddddddkO".lowercase(),
            "okddddddddddddddkko",
            "okkkkkkkkkkkkkkkkko",
            "okkkkkkkkkkkkkkkkko",
            "okkkkkkkkkkkkkkkkko",
            "okkkkkkkkkkkkkkkkko",
            "okkkkkkkkkkkkkkkkko"
        ))
    }

    private val bridgeIowa16 by lazy {
        parseAscii(8, 29, arrayOf(
            ".........h.......",
            "........dh.......",
            ".....hhhhmhhh....",
            "........dhl......",
            ".......ohllho....",
            "......ohmmlho....",
            "......odmwlho....",
            "......odmmmdo....",
            ".....ohhhllhho...",
            ".....ohllmmlho...",
            ".....odmwwwmdo...",
            "....ohllmmmmlho..",
            "....odmcccccmdo..",
            "...ohhhllllllhho.",
            "...ohllmmmmmmlho.",
            "...odmmwwwwmmmdo.",
            "..ohhlmmmmmmmlhho",
            "..odmmwmmwmmwmmdo",
            "..okdddddddddddko",
            "ohhhllllllllllhho",
            "ohllmmmmmmmmmmlho",
            "odmmwmmwmmwmmwmdo",
            "odmmmmmmmmmmmmmdo",
            "okddddddddddddddo",
            "okddddddddddddkko",
            "okkkkkkkkkkkkkkko",
            "okkkkkkkkkkkkkkko",
            "okkkkkkkkkkkkkkko",
            "okkkkkkkkkkkkkkko",
            "okkkkkkkkkkkkkkko"
        ))
    }

    private val bridgeKgv16 by lazy {
        parseAscii(8, 26, arrayOf(
            "........h........",
            ".......dhl.......",
            "....hhhhlmhhhh...",
            ".......dhl.......",
            "......dhlmd......",
            ".....ohlllho.....",
            "....ohmmmmmlo....",
            "..ohhhllllllhho..",
            "..ohllmmmmmmllho.",
            "..odmmwwwwwwmmdo.",
            "..odmmccccccmmdo.",
            "..odmmmmmmmmmmdo.",
            "..odmmwmmwmmwmdo.",
            "..odmmmmmmmmmmdo.",
            "..okddddddddddko.",
            "ohhhllllllllllhho",
            "ohllmmmmmmmmmmlho",
            "odmmwmmwmmwmmwmdo",
            "odmmmmmmmmmmmmmdo",
            "okddddddddddddddo",
            "okddddddddddddkko",
            "okkkkkkkkkkkkkkko",
            "okkkkkkkkkkkkkkko",
            "okkkkkkkkkkkkkkko",
            "okkkkkkkkkkkkkkko",
            "okkkkkkkkkkkkkkko",
            "okkkkkkkkkkkkkkko"
        ))
    }

    private val bridgeCruiser16 by lazy {
        parseAscii(6, 22, arrayOf(
            "......h......",
            ".....dhl.....",
            "...hhhlmhhh..",
            ".....dhl.....",
            "....ohllho...",
            "...ohmmmlho..",
            "..ohhhlllhho.",
            "..odmwwwwmdo.",
            "..odmccccmdo.",
            ".ohllmmmmllho",
            ".odmmwmmwmmdo",
            ".okddddddddko",
            "ohhhllllllhho",
            "ohllmmmmmmlho",
            "odmmwmmwmmmdo",
            "okddddddddddo",
            "okkkkkkkkkkko",
            "okkkkkkkkkkko",
            "okkkkkkkkkkko",
            "okkkkkkkkkkko",
            "okkkkkkkkkkko",
            "okkkkkkkkkkko",
            "okkkkkkkkkkko"
        ))
    }

    private val bridgeEscort16 by lazy {
        parseAscii(5, 18, arrayOf(
            ".....h.....",
            "....dhl....",
            "..hhhlmhh..",
            "....dhl....",
            "...ohllho..",
            "..ohmmmlho.",
            "..odmwwmdo.",
            ".ohllmmllho",
            ".odmwmwmmdo",
            ".okddddddko",
            "ohhhllllhho",
            "ohllmmmmlho",
            "odmmwmmwmdo",
            "okddddddddo",
            "okkkkkkkkko",
            "okkkkkkkkko",
            "okkkkkkkkko",
            "okkkkkkkkko",
            "okkkkkkkkko"
        ))
    }

    private val bridgeBroken16 by lazy {
        parseAscii(8, 10, arrayOf(
            "......o...o......",
            ".....oc..od......",
            "....ock..dc.o....",
            "...occkkcdcco....",
            "..occckkkdccco...",
            ".okdcccckkdccko..",
            "okddccckkkccddko.",
            "okdddkkkkkkdddko.",
            "okkkkkkkkkkkkkko.",
            "okkkkkkkkkkkkkko.",
            "okkkkkkkkkkkkkko."
        ))
    }

    private val funnelWide16 by lazy {
        parseAscii(4, 12, arrayOf(
            ".occccco..",
            ".occcccco.",
            "..ohhhhho.",
            "..odmmmlo.",
            "..odmmmlho",
            "...odmmlho",
            "...odmmlho",
            "...okmmlho",
            "....okmlho",
            "....okdmlo",
            "....okddko",
            "....okddko",
            "....okkkko"
        ))
    }

    private val funnelSlim16 by lazy {
        parseAscii(3, 10, arrayOf(
            ".occco..",
            ".occcco.",
            "..ohhho.",
            "..odmlo.",
            "..odmlho",
            "...odmlo",
            "...okmlo",
            "...okdlo",
            "....okdo",
            "....okko",
            "....okko"
        ))
    }

    private val funnelBroken16 by lazy {
        parseAscii(4, 5, arrayOf(
            "..o..o...",
            ".occ.co..",
            "occckcco.",
            "okddkkdko",
            "okkkkkkko",
            "okkkkkkko"
        ))
    }

    private val casemate16 by lazy {
        parseAscii(5, 4, arrayOf(
            ".ohhhhhhho.",
            "ohllmmmmlho",
            "odmwmcmwmdo",
            "okdddddddko",
            "okkkkkkkkko"
        ))
    }

    private val barbetteCapital16 by lazy {
        parseAscii(5, 3, arrayOf(
            "ohhhhhhhhho",
            "odmmmmmmmlo",
            "okdddddddko",
            "okkkkkkkkko"
        ))
    }

    private val barbetteLow16 by lazy {
        parseAscii(5, 1, arrayOf(
            "ohhhhhhhhho",
            "okdddddddko"
        ))
    }

    private val sternCrane16 by lazy {
        parseAscii(4, 6, arrayOf(
            "hhhhh.",
            "h...lh",
            "....dl",
            "....dl",
            "....dk",
            "...odk",
            "...okk"
        ))
    }

    private val torpedoBank16 by lazy {
        parseAscii(4, 2, arrayOf(
            ".hhhhhh.",
            "odlllllo",
            "okddddko"
        ))
    }

    private val depthChargeRack16 by lazy {
        parseAscii(3, 2, arrayOf(
            "hhhhh",
            "odmdo",
            "okkko"
        ))
    }

    // Handcrafted 8-bit classic console modules (bold, compact, unmistakable silhouettes)
    private val bridgeYamato8 by lazy {
        parseAscii(5, 19, arrayOf(
            ".....h.....",
            "....dhl....",
            ".hhhhlmhhh.",
            "....ohlo...",
            "...ohmlho..",
            "...odwmdo..",
            "..ohllmlho.",
            "..odmwwmdo.",
            ".ohhlmmlhho",
            ".odmccccmdo",
            ".odmmwwmmdo",
            "ohhhllllhho",
            "ohllmmmmlho",
            "odmmwmmwmdo",
            "okdddddddko",
            "okkkkkkkkko",
            "okkkkkkkkko",
            "okkkkkkkkko",
            "okkkkkkkkko",
            "okkkkkkkkko"
        ))
    }

    private val bridgeCapital8 by lazy {
        parseAscii(5, 17, arrayOf(
            ".....h.....",
            "..hhhlmhh..",
            "....dhl....",
            "...ohllho..",
            "..ohmmmlho.",
            "..odmwwmdo.",
            ".ohhhlllhho",
            ".odmccccmdo",
            ".odmmwwmmdo",
            "ohhhllllhho",
            "ohllmmmmlho",
            "odmmwmmwmdo",
            "okdddddddko",
            "okkkkkkkkko",
            "okkkkkkkkko",
            "okkkkkkkkko",
            "okkkkkkkkko",
            "okkkkkkkkko"
        ))
    }

    private val bridgeEscort8 by lazy {
        parseAscii(4, 12, arrayOf(
            "....h....",
            "..hhlmh..",
            "...dhl...",
            "..ohllho.",
            "..odwwdo.",
            ".ohlmllho",
            ".odmwmmdo",
            "ohhhllhho",
            "odmmwmmdo",
            "okdddddko",
            "okkkkkkko",
            "okkkkkkko",
            "okkkkkkko"
        ))
    }

    private val bridgeBroken8 by lazy {
        parseAscii(5, 6, arrayOf(
            "...o..o....",
            "..ock.co...",
            ".occkkcco..",
            "okdcckcdko.",
            "okddkkkddko",
            "okkkkkkkkko",
            "okkkkkkkkko"
        ))
    }

    private val funnel8 by lazy {
        parseAscii(2, 7, arrayOf(
            "occco.",
            ".ohho.",
            ".odmlo",
            ".odmlo",
            "..oklo",
            "..okdo",
            "..okko",
            "..okko"
        ))
    }

    private val funnelBroken8 by lazy {
        parseAscii(2, 3, arrayOf(
            ".o.o.",
            "ockco",
            "okdko",
            "okkko"
        ))
    }

    /** Maps continuous turret yaw [0..PI] to one of the 9 smooth turning sprite frames [0..8]. */
    fun yawToFrameIndex(yawRad: Float): Int {
        val norm = (yawRad / PI.toFloat()).coerceIn(0f, 1f)
        return (norm * (TURRET_ANGLE_COUNT - 1)).roundToInt().coerceIn(0, TURRET_ANGLE_COUNT - 1)
    }

    /** Maps continuous hull roll [-1..+1] to discrete pixel-art heel frame (-1, 0, +1). */
    fun rollToHeelFrame(rollAngle: Float): Int = when {
        rollAngle < -0.32f -> -1
        rollAngle > 0.32f -> 1
        else -> 0
    }

    fun getShipSprite(
        shipClass: ShipClass,
        hiRes: Boolean,
        heelFrame: Int,
        bridgeBroken: Boolean,
        funnelBroken: Boolean,
        aspectIdx: Int = 0
    ): ShipSpriteSpec {
        val aspectYaw = when (aspectIdx.coerceIn(0, HEADING_ASPECT_COUNT - 1)) {
            1 -> 0.78f
            2 -> 1.22f
            3 -> -0.78f
            4 -> -1.22f
            else -> 0f
        }
        return getShipSpriteForYaw(shipClass, hiRes, heelFrame, bridgeBroken, funnelBroken, aspectYaw)
    }

    fun getShipSpriteForYaw(
        shipClass: ShipClass,
        hiRes: Boolean,
        heelFrame: Int,
        bridgeBroken: Boolean,
        funnelBroken: Boolean,
        worldYaw: Float
    ): ShipSpriteSpec {
        val clampedHeel = heelFrame.coerceIn(-1, 1)
        val yawStep = yawToStep(worldYaw)
        val quantizedYaw = yawStep * (PI.toFloat() * 2f / YAW_STEP_COUNT)
        val key = (if (hiRes) 1 else 0) or
            (shipClass.ordinal shl 1) or
            ((clampedHeel + 1) shl 5) or
            ((if (bridgeBroken) 1 else 0) shl 7) or
            ((if (funnelBroken) 1 else 0) shl 8) or
            (yawStep shl 9)
        return hullCache.getOrPut(key) {
            PixelShip3DBuilder.buildProjectedShip(
                shipClass = shipClass,
                hiRes = hiRes,
                heel = clampedHeel,
                bridgeBroken = bridgeBroken,
                funnelBroken = funnelBroken,
                worldYaw = quantizedYaw
            )
        }
    }

    /**
     * Draws a smoothly rotating pixel-art turret using the 9-angle sprite sheet plus
     * foreshortened elevated pixel barrels with crisp dark outlines and axial recoil.
     * Passing [screenAzimuthRad] tracks the target smoothly across 360° with zero flip.
     */
    fun drawRotatingTurret(
        grid: PixelGrid,
        mountX: Int,
        mountY: Int,
        facingDir: Int,
        yawRad: Float,
        elevationRad: Float,
        recoilNorm: Float,
        barrelCount: Int,
        isCapital: Boolean,
        hiRes: Boolean,
        destroyed: Boolean,
        paletteLut: IntArray,
        clipMaxY: Int,
        scale: Int = 1,
        screenAzimuthRad: Float? = null
    ) {
        if (destroyed) {
            val crater = if (hiRes) destroyedTurret16 else destroyedTurret8
            grid.blitSprite(crater, mountX, mountY, paletteLut, flipX = facingDir < 0, clipMaxY = clipMaxY, scale = scale)
            return
        }

        val dirX: Float
        val dirZ: Float
        val drawFacingDir: Int
        val housingYaw: Float
        if (screenAzimuthRad != null) {
            dirX = cos(screenAzimuthRad)
            dirZ = sin(screenAzimuthRad)
            drawFacingDir = if (dirX >= 0f) 1 else -1
            housingYaw = kotlin.math.atan2(abs(dirZ), abs(dirX))
        } else {
            dirX = cos(yawRad) * facingDir
            dirZ = sin(yawRad)
            drawFacingDir = facingDir
            housingYaw = yawRad
        }

        val frameIdx = yawToFrameIndex(housingYaw)
        val housing = when {
            hiRes && isCapital -> capitalTurret16[frameIdx]
            hiRes -> escortTurret16[frameIdx]
            isCapital -> capitalTurret8[frameIdx]
            else -> escortTurret8[frameIdx]
        }

        grid.blitSprite(housing, mountX, mountY, paletteLut, flipX = drawFacingDir < 0, clipMaxY = clipMaxY, scale = scale)

        val cosElev = cos(elevationRad).coerceIn(0.35f, 1f)
        val sinElev = sin(elevationRad).coerceIn(0.05f, 0.90f)
        val absSinZ = abs(dirZ)

        val baseLen = when {
            hiRes && isCapital -> 14f
            hiRes -> 9.5f
            isCapital -> 9.5f
            else -> 6.5f
        }
        val effectiveLen = (baseLen - recoilNorm * (if (hiRes) 2.6f else 1.8f)).coerceAtLeast(2.5f)

        val pivotX = mountX + PixelGrid.snapToGrid(dirX * (if (hiRes) 3.5f else 2.2f) * scale)
        val pivotY = mountY - PixelGrid.snapToGrid((if (hiRes && isCapital) 3.2f else 2.2f) * scale)

        val tipDx = dirX * cosElev * effectiveLen * scale
        val tipDy = -sinElev * effectiveLen * (0.45f + 0.55f * abs(dirX)) * scale + dirZ * sinElev * (if (hiRes) 2.4f else 1.6f) * scale * (if (screenAzimuthRad != null) 1f else -1f)

        val outlineCol = paletteLut[IDX_OUTLINE]
        val barrelTop = paletteLut[IDX_STEEL_RIM]
        val barrelBody = paletteLut[IDX_HULL_LIGHT]
        val barrelShadow = paletteLut[IDX_HULL_DARK]
        val boreCol = paletteLut[IDX_CHAR]

        val count = if (isCapital) barrelCount.coerceIn(2, 3) else 1
        for (b in 0 until count) {
            val spreadIdx = b - (count - 1) * 0.5f
            val latX = PixelGrid.snapToGrid(spreadIdx * absSinZ * (if (hiRes) 2.4f else 1.6f) * scale)
            val latY = PixelGrid.snapToGrid(spreadIdx * (1f - absSinZ * 0.65f) * (if (hiRes) 1.15f else 0.9f) * scale)

            val x0 = pivotX + latX
            val y0 = pivotY + latY
            val x1 = x0 + PixelGrid.snapToGrid(tipDx)
            val y1 = y0 + PixelGrid.snapToGrid(tipDy)

            if (y0 >= clipMaxY && y1 >= clipMaxY) continue

            grid.drawLine(x0, y0 + scale, x1, y1 + scale, outlineCol)
            val shaftCol = if (b == 0) barrelTop else if (b == 1) barrelBody else barrelShadow
            grid.drawLine(x0, y0, x1, y1, shaftCol)

            if (dirZ > 0.68f) {
                grid.setPixel(x1, y1, boreCol)
                if (hiRes) {
                    grid.setPixel(x1, y1 - 1, barrelTop)
                    grid.setPixel(x1, y1 + 1, outlineCol)
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // HANDCRAFTED 9-ANGLE TURRET SPRITE SHEETS (ASCII PIXEL ART)
    // -------------------------------------------------------------------------

    private fun buildCapitalTurretSheet(hiRes: Boolean): Array<PixelSprite> {
        if (!hiRes) {
            return arrayOf(
                parseAscii(4, 4, arrayOf("..oooo..", ".ohllmmo", "odmmmlho", "okddddko", ".oooooo.")),
                parseAscii(4, 4, arrayOf("..ooooo.", ".ohllmlo", "odmmllho", "okdddcko", ".oooooo.")),
                parseAscii(4, 4, arrayOf(".oooooo.", "ohlllmlo", "odmmlcho", "okddccko", ".oooooo.")),
                parseAscii(4, 4, arrayOf(".oooooo.", "ohllllho", "odmclcho", "okdcddko", ".oooooo.")),
                parseAscii(4, 4, arrayOf(".oooooo.", "ohllllho", "omclclmo", "okddddko", ".oooooo.")),
                parseAscii(4, 4, arrayOf(".oooooo.", "ohllllho", "ohclcmdo", "okddcdko", ".oooooo.")),
                parseAscii(4, 4, arrayOf(".oooooo.", "olmlhllo", "ohclmmdo", "okccddko", ".oooooo.")),
                parseAscii(4, 4, arrayOf(".ooooo..", "olmlhllo", "ohllmmdo", "okcdddko", ".oooooo.")),
                parseAscii(4, 4, arrayOf("..oooo..", "ommllho.", "ohlmmmdo", "okddddko", ".oooooo."))
            )
        }
        return arrayOf(
            parseAscii(6, 6, arrayOf("...ooooooo...", "..ohhhllllo..", ".ohllmmmmllo.", ".odmmmmmmmlo.", "okddddddddlho", "okkkkkkkkkkko", "..ooooooooo..")),
            parseAscii(6, 6, arrayOf("...ooooooo...", "..ohhhllllo..", ".ohllmmmmlho.", "odmmmmmmcllo.", "okddddddcllho", "okkkkkkkkkkko", "..ooooooooo..")),
            parseAscii(6, 6, arrayOf("..oooooooo...", ".ohhhhllllo..", "ohllmmmmllho.", "odmmmmcclllo.", "okddddcclddko", "okkkkkkkkkkko", ".ooooooooooo.")),
            parseAscii(6, 6, arrayOf("..ooooooooo..", ".ohhhhllllho.", "ohlllmmlcllho", "odmmmclclldko", "okdddccldddko", "okkkkkkkkkkko", ".ooooooooooo.")),
            parseAscii(6, 6, arrayOf("..ooooooooo..", ".ohhhhhhhhho.", "ohllmmmmlllho", "ommlclclclmmo", "okddclclcddko", "okkkkkkkkkkko", ".ooooooooooo.")),
            parseAscii(6, 6, arrayOf("..ooooooooo..", ".ohllllhhhho.", "ohllclmmlllho", "okdllclclmmdo", "okdddlccdddko", "okkkkkkkkkkko", ".ooooooooooo.")),
            parseAscii(6, 6, arrayOf("...oooooooo..", "..ollllhhhho.", ".ohllmmmmllho", ".olllccmmmmdo", "okddlccddddko", "okkkkkkkkkkko", ".ooooooooooo.")),
            parseAscii(6, 6, arrayOf("...ooooooo...", "..ollllhhho..", ".ohlmmmmllho.", ".ollcmmmmmmdo", "ohllcddddddko", "okkkkkkkkkkko", "..ooooooooo..")),
            parseAscii(6, 6, arrayOf("...ooooooo...", "..ollllhhho..", ".ollmmmmllho.", ".olmmmmmmmdo.", "ohlddddddddko", "okkkkkkkkkkko", "..ooooooooo.."))
        )
    }

    private fun buildEscortTurretSheet(hiRes: Boolean): Array<PixelSprite> {
        if (!hiRes) {
            return arrayOf(
                parseAscii(3, 3, arrayOf(".oooo.", "ohllmo", "odddko", ".oooo.")),
                parseAscii(3, 3, arrayOf(".oooo.", "ohllmo", "oddcko", ".oooo.")),
                parseAscii(3, 3, arrayOf(".oooo.", "ohlmlo", "odccko", ".oooo.")),
                parseAscii(3, 3, arrayOf("oooooo", "ohllho", "odcdko", ".oooo.")),
                parseAscii(3, 3, arrayOf("oooooo", "ohhhho", "omcmmo", ".oooo.")),
                parseAscii(3, 3, arrayOf("oooooo", "ohllho", "okdcdo", ".oooo.")),
                parseAscii(3, 3, arrayOf(".oooo.", "olmlho", "okccdo", ".oooo.")),
                parseAscii(3, 3, arrayOf(".oooo.", "omllho", "okcddo", ".oooo.")),
                parseAscii(3, 3, arrayOf(".oooo.", "omllho", "okdddo", ".oooo."))
            )
        }
        return arrayOf(
            parseAscii(4, 4, arrayOf("..ooooo..", ".ohhhllo.", "odmmmmlho", "okddddddo", ".ooooooo.")),
            parseAscii(4, 4, arrayOf("..ooooo..", ".ohhhllo.", "odmmmclho", "okddddcko", ".ooooooo.")),
            parseAscii(4, 4, arrayOf(".ooooooo.", "ohhhlllo.", "odmmcllho", "okddcckdo", ".ooooooo.")),
            parseAscii(4, 4, arrayOf(".ooooooo.", "ohhhhllho", "odmclclho", "okddcddko", ".ooooooo.")),
            parseAscii(4, 4, arrayOf(".ooooooo.", "ohhhhhhho", "ommlclmmo", "okddcddko", ".ooooooo.")),
            parseAscii(4, 4, arrayOf(".ooooooo.", "ohllhhhho", "ohlclcmdo", "okddcddko", ".ooooooo.")),
            parseAscii(4, 4, arrayOf(".ooooooo.", ".olllhhho", "ohllcmmdo", "odkccddko", ".ooooooo.")),
            parseAscii(4, 4, arrayOf("..ooooo..", ".ollhhho.", "ohlcmmmdo", "okcddddko", ".ooooooo.")),
            parseAscii(4, 4, arrayOf("..ooooo..", ".ollhhho.", "ohlmmmmdo", "oddddddko", ".ooooooo."))
        )
    }

    private fun buildDestroyedTurretSprite(hiRes: Boolean): PixelSprite =
        if (hiRes) {
            parseAscii(5, 4, arrayOf("..oo..oo...", ".occkkcco..", "occckkccco.", "okkkkkkkkk.", ".ooooooooo."))
        } else {
            parseAscii(3, 3, arrayOf(".o..o..", "occkco.", "okkkko.", ".oooo.."))
        }

    // -------------------------------------------------------------------------
    // HANDCRAFTED 16-BIT MULTI-HEADING OBLIQUE WARSHIP SPRITES (270p NATIVE)
    // -------------------------------------------------------------------------

    private fun build16BitShip(
        shipClass: ShipClass,
        heel: Int,
        bridgeBroken: Boolean,
        funnelBroken: Boolean,
        aspectIdx: Int
    ): ShipSpriteSpec {
        val isCapital = shipClass.role == ShipRole.BATTLESHIP
        val isCruiser = shipClass.role == ShipRole.CRUISER
        val baseHalfLen = when {
            shipClass == ShipClass.YAMATO || shipClass == ShipClass.IOWA -> 55
            isCapital -> 52
            isCruiser -> 42
            else -> 32
        }
        val xScale = when (aspectIdx) {
            0 -> 1.00f
            1, 3 -> 0.76f
            else -> 0.56f
        }
        // Perspective depth shear: positive tilts bow lower/closer to camera, negative tilts stern closer
        val zShear = when (aspectIdx) {
            1 -> 0.11f
            2 -> 0.17f
            3 -> -0.11f
            4 -> -0.17f
            else -> 0f
        }
        val deckExtra = when (aspectIdx) {
            0 -> 0
            1, 3 -> if (isCapital) 3 else 2
            else -> if (isCapital) 5 else 3
        }

        fun px(localX: Int): Int = (localX * xScale).roundToInt()
        fun pyShear(localX: Int): Int = (localX * zShear).roundToInt()

        val halfLen = px(baseHalfLen).coerceAtLeast(18)
        val shearMargin = (baseHalfLen * abs(zShear)).roundToInt() + 4
        val w = halfLen * 2 + 16
        val h = (if (isCapital) 52 else if (isCruiser) 44 else 36) + shearMargin * 2 + deckExtra
        val ax = halfLen + 7
        val ay = h - 4 - shearMargin
        val c = SpriteCanvas(w, h, ax, ay)

        val deckThick = (if (heel > 0) 2 else 1) + deckExtra
        val redBeltH = if (heel > 0) 3 else if (heel < 0) 1 else 2
        val hullTopY = if (isCapital) -10 else if (isCruiser) -9 else -8
        val bowPeakY = hullTopY - (if (isCapital) 3 else 2)

        val sternRaw = -baseHalfLen + 4
        val bowRaw = baseHalfLen - 7
        val sternX = px(sternRaw)
        val bowWaterX = px(bowRaw)
        val hullSpan = (bowWaterX - sternX).coerceAtLeast(12)

        // 1. Sculpted 3D-perspective pixel-art hull with angled waterline & visible oblique teak deck
        for (colX in sternX..(bowWaterX + 7)) {
            val u = ((colX - sternX).toFloat() / hullSpan.toFloat()).coerceIn(0f, 1.15f)
            val localApprox = (colX / xScale).roundToInt()
            val wlY = pyShear(localApprox)
            // Compute top & bottom of hull at this column (tapered stern, flared clipper bow)
            val isBowFlare = colX > bowWaterX
            val bowStep = (colX - bowWaterX).coerceAtLeast(0)
            val colBottomY = if (isBowFlare) wlY - (bowStep * 1.15f).roundToInt() else wlY
            val colTopY = when {
                colX >= bowWaterX + 4 -> wlY + bowPeakY + (colX - (bowWaterX + 7)).coerceAtLeast(0)
                colX > bowWaterX - 3 -> wlY + hullTopY - ((colX - (bowWaterX - 3)) * (hullTopY - bowPeakY) / 7)
                else -> wlY + hullTopY
            }
            if (colTopY > colBottomY) continue

            // Draw hull freeboard column
            for (py in colBottomY downTo colTopY) {
                val relY = py - wlY
                val col = when {
                    relY > -redBeltH -> IDX_RED_HULL
                    relY > -redBeltH - 2 -> IDX_HULL_DEEP
                    relY > hullTopY + 3 -> if (heel < 0) IDX_HULL_DARK else IDX_HULL_MID
                    relY == hullTopY + 1 -> IDX_HULL_DEEP
                    else -> IDX_HULL_MID
                }
                c.put(colX, py, col)
                if (relY in (hullTopY + 2)..(hullTopY + 4) && colX > bowWaterX - (if (isCapital) 12 else 8)) {
                    c.put(colX, py, IDX_HULL_LIGHT)
                }
                if (relY == hullTopY + 2 && heel >= 0 && colX in (sternX + 2) until (bowWaterX + 6)) {
                    c.put(colX, py, IDX_HULL_LIGHT)
                }
            }

            // Visible oblique 3D teak weather deck tapering cleanly at bow prow & rounded stern!
            if (colX <= bowWaterX + 4) {
                val taper = when {
                    u > 0.80f -> ((1.05f - u) / 0.25f).coerceIn(0.20f, 1f)
                    u < 0.14f -> (u / 0.14f).coerceIn(0.35f, 1f)
                    else -> 1f
                }
                val localDeckH = (deckThick * taper).roundToInt().coerceAtLeast(1)
                for (dy in 0 until localDeckH) {
                    val deckCol = if (dy == 0 && deckExtra > 0) IDX_HULL_LIGHT else IDX_TEAK_DECK
                    c.put(colX, colTopY - dy, deckCol)
                }
                // Crisp far-side steel gunwale rail
                c.put(colX, colTopY - localDeckH, IDX_STEEL_RIM)
            }
            // Bright bow prow steel edge & stern shadow bevel
            if (colX == sternX) {
                for (py in colBottomY downTo colTopY) c.put(colX, py, IDX_HULL_DEEP)
            } else if (colX == bowWaterX + 7) {
                for (py in colBottomY downTo colTopY) c.put(colX, py, IDX_STEEL_RIM)
            }
        }

        // Anchor hawsepipe, illuminated portholes & class hull camo following oblique perspective line
        val hawseX = px(bowRaw + 2)
        val hawseY = pyShear(bowRaw + 2) + hullTopY + 3
        c.put(hawseX, hawseY, IDX_CHAR)
        c.put(hawseX + 1, hawseY, IDX_STEEL_RIM)
        val portStep = if (isCapital || isCruiser) 8 else 9
        for (rawX in (sternRaw + 8)..(bowRaw - 6) step portStep) {
            c.put(px(rawX), pyShear(rawX) + hullTopY + 3, IDX_WINDOW)
        }
        when (shipClass) {
            ShipClass.BISMARCK -> {
                for (stripeX in intArrayOf(-28, -14, 12, 24)) {
                    val col = if (stripeX == -14 || stripeX == 24) IDX_CHAR else IDX_CAMO
                    val sx = px(stripeX)
                    val sy = pyShear(stripeX) + hullTopY + 2
                    for (dy in 0..3) c.hLine(sx - dy / 2, sx + 2 - dy / 2, sy + dy, col)
                }
            }
            ShipClass.YAMATO -> {
                c.box(px(bowRaw + 4), pyShear(bowRaw + 4) + bowPeakY + 1, 2, 2, IDX_WINDOW)
            }
            ShipClass.KING_GEORGE_V -> {
                val sx = px(-20)
                c.box(sx, pyShear(-20) + hullTopY + 2, px(12).coerceAtLeast(5), 3, IDX_CAMO)
            }
            else -> Unit
        }

        // 2. Collect superstructure, funnels, barbettes & deck equipment and stamp BACK-TO-FRONT!
        data class DeckPart(val rawX: Int, val yOff: Int, val sprite: PixelSprite)
        val parts = ArrayList<DeckPart>(10)
        val deckBaseY = hullTopY - (deckThick / 2).coerceAtLeast(1)

        if (isCapital) {
            parts.add(DeckPart(sternRaw + 3, 0, sternCrane16))
            parts.add(DeckPart(-15, 0, casemate16))
            parts.add(DeckPart(10, 0, casemate16))
        } else if (isCruiser) {
            parts.add(DeckPart(-10, 0, casemate16))
        } else {
            parts.add(DeckPart(sternRaw + 3, 0, depthChargeRack16))
            if (shipClass == ShipClass.FLETCHER_DESTROYER) {
                parts.add(DeckPart(-11, 0, torpedoBank16))
            }
        }

        val funnelYOff = -(if (isCapital) 4 else if (isCruiser) 3 else 2)
        if (funnelBroken) {
            parts.add(DeckPart(-13, funnelYOff, funnelBroken16))
        } else {
            when (shipClass) {
                ShipClass.IOWA, ShipClass.KING_GEORGE_V, ShipClass.HEAVY_CRUISER, ShipClass.FLETCHER_DESTROYER -> {
                    parts.add(DeckPart(-16, funnelYOff, funnelSlim16))
                    parts.add(DeckPart(-8, funnelYOff - 1, funnelSlim16))
                }
                else -> parts.add(DeckPart(-13, funnelYOff, if (isCapital) funnelWide16 else funnelSlim16))
            }
        }

        if (bridgeBroken) {
            parts.add(DeckPart(1, 0, bridgeBroken16))
        } else {
            val bridgeSprite = when (shipClass) {
                ShipClass.BISMARCK -> bridgeBismarck16
                ShipClass.YAMATO -> bridgeYamato16
                ShipClass.IOWA -> bridgeIowa16
                ShipClass.KING_GEORGE_V -> bridgeKgv16
                ShipClass.SCHARNHORST, ShipClass.HEAVY_CRUISER -> bridgeCruiser16
                else -> bridgeEscort16
            }
            parts.add(DeckPart(if (isCapital) 2 else if (isCruiser) 3 else 4, 0, bridgeSprite))
        }

        val mounts = ArrayList<TurretMount>(4)
        val mainBarrels = if (shipClass == ShipClass.YAMATO || shipClass == ShipClass.IOWA) 3 else 2
        fun addMount(rawX: Int, barbetteYOff: Int, isFore: Boolean, barrels: Int, cap: Boolean, barbette: PixelSprite?) {
            if (barbette != null) parts.add(DeckPart(rawX, 0, barbette))
            mounts.add(
                TurretMount(
                    offsetX = px(rawX),
                    offsetY = deckBaseY + pyShear(rawX) + barbetteYOff,
                    isFore = isFore,
                    barrelCount = barrels,
                    isCapital = cap
                )
            )
        }
        if (isCapital) {
            addMount(21, -4, isFore = true, barrels = mainBarrels, cap = true, barbette = barbetteCapital16)
            addMount(34, -2, isFore = true, barrels = mainBarrels, cap = true, barbette = barbetteLow16)
            addMount(-25, -4, isFore = false, barrels = mainBarrels, cap = true, barbette = barbetteCapital16)
            addMount(-36, -2, isFore = false, barrels = 2, cap = true, barbette = barbetteLow16)
        } else if (isCruiser) {
            addMount(19, -3, isFore = true, barrels = 2, cap = true, barbette = barbetteCapital16)
            addMount(29, -1, isFore = true, barrels = 2, cap = true, barbette = barbetteLow16)
            addMount(-27, -2, isFore = false, barrels = 2, cap = true, barbette = barbetteLow16)
        } else {
            val foreY = if (shipClass == ShipClass.FRIGATE || shipClass == ShipClass.CORVETTE) -3 else -1
            addMount(18, foreY, isFore = true, barrels = 1, cap = false, barbette = null)
            addMount(-20, -1, isFore = false, barrels = 1, cap = false, barbette = null)
        }

        // Back-to-front perspective sort so whichever end is closer to camera cleanly overlaps the farther end!
        if (zShear >= 0f) {
            parts.sortBy { it.rawX }
            mounts.sortBy { it.offsetX }
        } else {
            parts.sortByDescending { it.rawX }
            mounts.sortByDescending { it.offsetX }
        }
        for (part in parts) {
            c.stamp(part.sprite, px(part.rawX), deckBaseY + pyShear(part.rawX) + part.yOff)
        }

        c.bakeOutline(IDX_OUTLINE)
        return ShipSpriteSpec(
            sprite = c.toSprite(),
            mounts = mounts,
            bowWakeX = bowWaterX + 3,
            bowWakeY = pyShear(bowRaw + 3),
            sternWakeX = sternX - 4,
            sternWakeY = pyShear(sternRaw - 4)
        )
    }

    // -------------------------------------------------------------------------
    // HANDCRAFTED 8-BIT MULTI-HEADING OBLIQUE WARSHIP SPRITES (180p NATIVE)
    // -------------------------------------------------------------------------

    private fun build8BitShip(
        shipClass: ShipClass,
        heel: Int,
        bridgeBroken: Boolean,
        funnelBroken: Boolean,
        aspectIdx: Int
    ): ShipSpriteSpec {
        val isCapital = shipClass.role == ShipRole.BATTLESHIP
        val isCruiser = shipClass.role == ShipRole.CRUISER
        val baseHalfLen = when {
            isCapital -> 36
            isCruiser -> 28
            else -> 21
        }
        val xScale = when (aspectIdx) {
            0 -> 1.00f
            1, 3 -> 0.78f
            else -> 0.58f
        }
        val zShear = when (aspectIdx) {
            1 -> 0.10f
            2 -> 0.16f
            3 -> -0.10f
            4 -> -0.16f
            else -> 0f
        }
        val deckExtra = when (aspectIdx) {
            0 -> 0
            1, 3 -> 1
            else -> 2
        }

        fun px(localX: Int): Int = (localX * xScale).roundToInt()
        fun pyShear(localX: Int): Int = (localX * zShear).roundToInt()

        val halfLen = px(baseHalfLen).coerceAtLeast(13)
        val shearMargin = (baseHalfLen * abs(zShear)).roundToInt() + 3
        val w = halfLen * 2 + 12
        val h = (if (isCapital) 36 else if (isCruiser) 30 else 26) + shearMargin * 2 + deckExtra
        val ax = halfLen + 5
        val ay = h - 3 - shearMargin
        val c = SpriteCanvas(w, h, ax, ay)

        val hullTopY = if (isCapital) -7 else if (isCruiser) -6 else -5
        val redH = if (heel > 0) 2 else 1
        val sternRaw = -baseHalfLen + 3
        val bowRaw = baseHalfLen - 5
        val sternX = px(sternRaw)
        val bowX = px(bowRaw)
        val hullSpan = (bowX - sternX).coerceAtLeast(8)

        for (colX in sternX..(bowX + 5)) {
            val u = ((colX - sternX).toFloat() / hullSpan.toFloat()).coerceIn(0f, 1.15f)
            val localApprox = (colX / xScale).roundToInt()
            val wlY = pyShear(localApprox)
            val bowStep = (colX - bowX).coerceAtLeast(0)
            val colBottomY = if (bowStep > 0) wlY - (bowStep * 1.1f).roundToInt() else wlY
            val colTopY = if (colX >= bowX + 2) wlY + hullTopY - 1 else wlY + hullTopY
            if (colTopY > colBottomY) continue

            for (py in colBottomY downTo colTopY) {
                val relY = py - wlY
                val col = when {
                    relY > -redH -> IDX_RED_HULL
                    relY > hullTopY + 2 -> IDX_HULL_DARK
                    else -> IDX_HULL_MID
                }
                c.put(colX, py, col)
                if (relY == hullTopY + 1 && colX > bowX - 5) c.put(colX, py, IDX_HULL_LIGHT)
            }
            if (colX <= bowX + 3) {
                val taper = if (u > 0.80f) 0.5f else 1f
                val dH = ((1 + deckExtra) * taper).roundToInt().coerceAtLeast(1)
                for (dy in 0 until dH) c.put(colX, colTopY - dy, IDX_TEAK_DECK)
                if (heel > 0 || deckExtra > 0) c.put(colX, colTopY - dH, IDX_STEEL_RIM)
            }
            if (colX == sternX) {
                for (py in colBottomY downTo colTopY) c.put(colX, py, IDX_HULL_DEEP)
            } else if (colX == bowX + 5) {
                for (py in colBottomY downTo colTopY) c.put(colX, py, IDX_STEEL_RIM)
            }
        }

        if (isCapital || isCruiser) {
            for (rawX in (sternRaw + 5)..(bowRaw - 4) step 7) {
                c.put(px(rawX), pyShear(rawX) + hullTopY + 2, IDX_WINDOW)
            }
        }

        val deckBaseY = hullTopY - 1 - (deckExtra / 2)
        data class Part8(val rawX: Int, val yOff: Int, val sprite: PixelSprite)
        val parts = ArrayList<Part8>(4)

        val funnelYOff = -(if (isCapital) 3 else 2)
        if (funnelBroken) {
            parts.add(Part8(-9, funnelYOff, funnelBroken8))
        } else {
            parts.add(Part8(-10, funnelYOff, funnel8))
            if (shipClass == ShipClass.IOWA || shipClass == ShipClass.KING_GEORGE_V || shipClass == ShipClass.HEAVY_CRUISER) {
                parts.add(Part8(-4, funnelYOff, funnel8))
            }
        }
        if (bridgeBroken) {
            parts.add(Part8(0, 0, bridgeBroken8))
        } else {
            val bridge8 = when (shipClass) {
                ShipClass.YAMATO -> bridgeYamato8
                ShipClass.BISMARCK, ShipClass.IOWA, ShipClass.KING_GEORGE_V -> bridgeCapital8
                else -> bridgeEscort8
            }
            parts.add(Part8(if (isCapital) 2 else 3, 0, bridge8))
        }
        if (zShear >= 0f) parts.sortBy { it.rawX } else parts.sortByDescending { it.rawX }
        for (p in parts) c.stamp(p.sprite, px(p.rawX), deckBaseY + pyShear(p.rawX) + p.yOff)

        val mounts = ArrayList<TurretMount>(4)
        val mainBarrels = if (shipClass == ShipClass.YAMATO || shipClass == ShipClass.IOWA) 3 else 2
        fun addMount8(rawX: Int, yOff: Int, isFore: Boolean, barrels: Int, cap: Boolean) {
            mounts.add(TurretMount(px(rawX), deckBaseY + pyShear(rawX) + yOff, isFore, barrels, cap))
        }
        if (isCapital) {
            addMount8(14, -2, isFore = true, barrels = mainBarrels, cap = true)
            addMount8(23, 0, isFore = true, barrels = mainBarrels, cap = true)
            addMount8(-18, -2, isFore = false, barrels = mainBarrels, cap = true)
            addMount8(-26, 0, isFore = false, barrels = 2, cap = true)
        } else if (isCruiser) {
            addMount8(15, -1, isFore = true, barrels = 2, cap = true)
            addMount8(-18, -1, isFore = false, barrels = 2, cap = true)
        } else {
            addMount8(11, -1, isFore = true, barrels = 1, cap = false)
            addMount8(-13, -1, isFore = false, barrels = 1, cap = false)
        }
        if (zShear >= 0f) mounts.sortBy { it.offsetX } else mounts.sortByDescending { it.offsetX }

        c.bakeOutline(IDX_OUTLINE)
        return ShipSpriteSpec(
            sprite = c.toSprite(),
            mounts = mounts,
            bowWakeX = bowX + 2,
            bowWakeY = pyShear(bowRaw + 2),
            sternWakeX = sternX - 2,
            sternWakeY = pyShear(sternRaw - 2)
        )
    }
}
