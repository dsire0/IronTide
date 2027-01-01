package com.example.ui

import com.example.battle.ShipClass
import com.example.ui.PixelSpriteKit.parseAscii
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Palette-indexed pixel-art warship & turret sprite bank for IronTide's
 * 16-Bit (270p) and 8-Bit (180p) rendering engines.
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
    const val HEADING_ASPECT_COUNT = 5 // Legacy discrete aspect indices (mapped cleanly onto continuous yaw)
    const val YAW_STEP_COUNT = 36 // 10° per step across full 360° — smooth turns with half the 3D cache pressure
    private const val MAX_HULL_CACHE_ENTRIES = 384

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

    /** Quantizes continuous worldYaw to one of 36 smooth 10° steps [0..35]. */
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
}
