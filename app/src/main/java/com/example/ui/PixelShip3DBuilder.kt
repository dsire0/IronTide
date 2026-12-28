package com.example.ui

import com.example.battle.ShipClass
import com.example.battle.ShipRole
import com.example.ui.PixelShipSprites.IDX_CAMO
import com.example.ui.PixelShipSprites.IDX_CHAR
import com.example.ui.PixelShipSprites.IDX_HULL_DARK
import com.example.ui.PixelShipSprites.IDX_HULL_DEEP
import com.example.ui.PixelShipSprites.IDX_HULL_LIGHT
import com.example.ui.PixelShipSprites.IDX_HULL_MID
import com.example.ui.PixelShipSprites.IDX_OUTLINE
import com.example.ui.PixelShipSprites.IDX_RED_HULL
import com.example.ui.PixelShipSprites.IDX_STEEL_RIM
import com.example.ui.PixelShipSprites.IDX_TEAK_DECK
import com.example.ui.PixelShipSprites.IDX_WINDOW
import com.example.ui.PixelShipSprites.ShipSpriteSpec
import com.example.ui.PixelShipSprites.TurretMount
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Watertight Z-buffered 3D oblique pixel-art warship projector.
 *
 * Projects every ship's curved hull, flared bow, red waterline belt, teak weather deck,
 * barbettes, casemates, stepped superstructure, pagoda/bridge wings, raked funnels,
 * tripod masts, and cranes through continuous 360° yaw (72 steps = 5° each) so turning
 * ships smoothly rotate through bow-on and stern-on angles with ZERO mirror flipping.
 */
internal object PixelShip3DBuilder {

    const val CAMERA_TILT_16 = 0.24f
    const val CAMERA_TILT_8 = 0.22f

    fun cameraTilt(hiRes: Boolean): Float = if (hiRes) CAMERA_TILT_16 else CAMERA_TILT_8

    /** Projects a ship-local (x=keel, y=vertical up<0, z=beam) point to sprite-local (px, py, depth). */
    fun projectOffsetX(worldYaw: Float, lx: Float, lz: Float = 0f): Float =
        lx * cos(worldYaw) - lz * sin(worldYaw)

    fun projectOffsetZ(worldYaw: Float, lx: Float, lz: Float = 0f): Float =
        lx * sin(worldYaw) + lz * cos(worldYaw)

    fun projectOffsetY(worldYaw: Float, lx: Float, ly: Float, lz: Float = 0f, hiRes: Boolean): Float =
        ly + projectOffsetZ(worldYaw, lx, lz) * cameraTilt(hiRes)

    /** Smooth curved battleship/cruiser/escort half-beam profile for normalized station u in [0=stern..1=bow]. */
    private fun hullHalfBeam(u: Float, maxBeam: Float): Float = when {
        u <= 0f || u >= 1f -> 0f
        u < 0.18f -> maxBeam * (0.28f + 0.72f * (u / 0.18f).pow(0.60f))
        u > 0.68f -> maxBeam * ((1f - u) / 0.32f).pow(0.74f)
        else -> maxBeam
    }

    /** Crisp 4-tone (16-bit) or 3-tone (8-bit) directional hull armor shading from rotated surface normal. */
    private fun shadeSteel(rnx: Float, rnz: Float, hiRes: Boolean, sunlitLift: Boolean = false): Int {
        // Key light from upper-left-front so sunlight smoothly rolls across curved bows during rotation
        val dot = rnx * -0.40f + rnz * 0.90f
        return if (hiRes) {
            when {
                dot > 0.62f || (sunlitLift && dot > 0.36f) -> IDX_HULL_LIGHT
                dot > 0.08f -> IDX_HULL_MID
                dot > -0.45f -> IDX_HULL_DARK
                else -> IDX_HULL_DEEP
            }
        } else {
            when {
                dot > 0.50f || (sunlitLift && dot > 0.28f) -> IDX_HULL_LIGHT
                dot > -0.10f -> IDX_HULL_MID
                else -> IDX_HULL_DARK
            }
        }
    }

    private class ZBufferCanvas(val width: Int, val height: Int, val anchorX: Int, val anchorY: Int) {
        val pixels = ByteArray(width * height)
        val depth = FloatArray(width * height) { -1e9f }

        fun put(sx: Float, sy: Float, sz: Float, colorIdx: Int) {
            val ix = sx.roundToInt() + anchorX
            val iy = sy.roundToInt() + anchorY
            if (ix in 0 until width && iy in 0 until height) {
                val idx = iy * width + ix
                if (sz >= depth[idx]) {
                    depth[idx] = sz
                    pixels[idx] = colorIdx.toByte()
                }
            }
        }

        fun bakeOutline(outlineIdx: Int) {
            val outlineByte = outlineIdx.toByte()
            val copy = pixels.copyOf()
            for (y in 0 until height) {
                val row = y * width
                for (x in 0 until width) {
                    if (copy[row + x].toInt() != 0) continue
                    val hit = (x > 0 && copy[row + x - 1].toInt() != 0) ||
                        (x < width - 1 && copy[row + x + 1].toInt() != 0) ||
                        (y > 0 && copy[row - width + x].toInt() != 0) ||
                        (y < height - 1 && copy[row + width + x].toInt() != 0)
                    if (hit) pixels[row + x] = outlineByte
                }
            }
        }

        fun toSprite(): PixelSprite = PixelSprite(width, height, anchorX, anchorY, pixels)
    }

    fun buildProjectedShip(
        shipClass: ShipClass,
        hiRes: Boolean,
        heel: Int,
        bridgeBroken: Boolean,
        funnelBroken: Boolean,
        worldYaw: Float
    ): ShipSpriteSpec {
        val isCapital = shipClass.role == ShipRole.BATTLESHIP
        val isCruiser = shipClass.role == ShipRole.CRUISER

        // Class hull dimensions in sprite-grid units (16-bit 270p vs 8-bit 180p)
        val halfLen = if (hiRes) {
            when {
                shipClass == ShipClass.YAMATO || shipClass == ShipClass.IOWA -> 54f
                isCapital -> 50f
                isCruiser -> 41f
                else -> 31f
            }
        } else {
            when {
                shipClass == ShipClass.YAMATO || shipClass == ShipClass.IOWA -> 37f
                isCapital -> 34f
                isCruiser -> 28f
                else -> 21f
            }
        }
        val maxBeam = if (hiRes) {
            when {
                shipClass == ShipClass.YAMATO -> 9.8f
                isCapital -> 8.6f
                isCruiser -> 6.4f
                else -> 4.6f
            }
        } else {
            when {
                shipClass == ShipClass.YAMATO -> 6.8f
                isCapital -> 6.0f
                isCruiser -> 4.5f
                else -> 3.4f
            }
        }
        val freeboard = if (hiRes) {
            when {
                isCapital -> 10.2f
                isCruiser -> 9.0f
                else -> 7.6f
            }
        } else {
            when {
                isCapital -> 6.8f
                isCruiser -> 5.8f
                else -> 4.9f
            }
        }
        val bowSheerRise = if (hiRes) {
            if (isCapital) 3.2f else 2.2f
        } else {
            if (isCapital) 2.0f else 1.4f
        }
        val redBeltH = if (hiRes) {
            (2.2f + heel * 0.55f).coerceIn(1.2f, 3.2f)
        } else {
            (1.5f + heel * 0.35f).coerceIn(1.0f, 2.2f)
        }

        val tilt = cameraTilt(hiRes)
        val cosY = cos(worldYaw)
        val sinY = sin(worldYaw)
        val sScale = if (hiRes) 1.0f else 0.68f
        val step = if (hiRes) 0.55f else 0.60f

        // Compute tight bounding canvas that accommodates full 360° swing without clipping masts or bow
        val maxProjX = (halfLen * abs(cosY) + maxBeam * abs(sinY)).roundToInt() + (if (hiRes) 12 else 8)
        val maxProjZ = (halfLen * abs(sinY) + maxBeam * abs(cosY)) * tilt
        val superHeight = if (hiRes) {
            if (isCapital) 40 else if (isCruiser) 32 else 26
        } else {
            if (isCapital) 28 else if (isCruiser) 22 else 18
        }
        val w = maxProjX * 2 + 4
        val topSpace = superHeight + maxProjZ.roundToInt() + 6
        val bottomSpace = maxProjZ.roundToInt() + 7
        val h = topSpace + bottomSpace
        val c = ZBufferCanvas(w, h, maxProjX + 2, topSpace)

        // Subtle hydrodynamic heel roll shifts deck slightly during rudder bank
        val heelSlope = heel * (if (hiRes) 0.08f else 0.06f)

        fun put3D(lx: Float, ly: Float, lz: Float, colorIdx: Int, depthBias: Float = 0f) {
            val sx = lx * cosY - lz * sinY
            val sz = lx * sinY + lz * cosY
            val sy = ly + lz * heelSlope + sz * tilt
            c.put(sx, sy, sz + depthBias, colorIdx)
        }

        fun box3D(
            cx: Float,
            yBottom: Float,
            cz: Float,
            hx: Float,
            bh: Float,
            hz: Float,
            topCol: Int = IDX_TEAK_DECK,
            wallLight: Boolean = false,
            accentWindowY: Float? = null,
            stripeDark: Boolean = false,
            forceCol: Int? = null
        ) {
            val yTop = yBottom - bh
            // Front (+Z) & Back (-Z) hull/superstructure walls
            for (zSign in intArrayOf(-1, 1)) {
                val lz = cz + zSign * hz
                val nz = zSign.toFloat()
                val rnx = -nz * sinY
                val rnz = nz * cosY
                if (rnz < -0.18f && abs(rnx) < 0.85f) continue // backface cull hidden wall slightly
                val col = forceCol ?: if (stripeDark) IDX_CHAR else shadeSteel(rnx, rnz, hiRes, wallLight)
                var lx = cx - hx
                while (lx <= cx + hx + 0.01f) {
                    var ly = yTop
                    while (ly <= yBottom + 0.01f) {
                        val isWin = accentWindowY != null &&
                            abs(ly - accentWindowY) < (if (hiRes) 0.65f else 0.55f) &&
                            abs(lx - cx) < hx * 0.78f &&
                            ((lx * 0.65f).roundToInt() and 1) == 0
                        val finalCol = if (isWin) IDX_WINDOW else col
                        put3D(lx, ly, lz, finalCol)
                        ly += step
                    }
                    lx += step
                }
            }
            // Bow (+X) & Stern (-X) walls
            for (xSign in intArrayOf(-1, 1)) {
                val lx = cx + xSign * hx
                val nx = xSign.toFloat()
                val rnx = nx * cosY
                val rnz = nx * sinY
                if (rnz < -0.18f && abs(rnx) < 0.85f) continue
                val col = forceCol ?: if (stripeDark) IDX_CHAR else shadeSteel(rnx, rnz, hiRes, wallLight || xSign > 0)
                var lz = cz - hz
                while (lz <= cz + hz + 0.01f) {
                    var ly = yTop
                    while (ly <= yBottom + 0.01f) {
                        val isWin = xSign > 0 && accentWindowY != null &&
                            abs(ly - accentWindowY) < (if (hiRes) 0.65f else 0.55f) &&
                            abs(lz - cz) < hz * 0.72f
                        put3D(lx, ly, lz, if (isWin) IDX_WINDOW else col)
                        ly += step
                    }
                    lz += step
                }
            }
            // Horizontal roof/deck cap
            var lx = cx - hx
            while (lx <= cx + hx + 0.01f) {
                var lz = cz - hz
                while (lz <= cz + hz + 0.01f) {
                    val isEdge = abs(lx - cx) >= hx - step * 1.1f || abs(lz - cz) >= hz - step * 1.1f
                    val col = forceCol ?: if (isEdge) IDX_STEEL_RIM else topCol
                    put3D(lx, yTop, lz, col, depthBias = 0.05f)
                    lz += step
                }
                lx += step
            }
        }

        fun cylinder3D(
            cx: Float,
            yBottom: Float,
            cz: Float,
            radX: Float,
            radZ: Float,
            ch: Float,
            rakeX: Float,
            capCol: Int = IDX_CHAR,
            bandCol: Int? = null
        ) {
            val angStep = if (hiRes) 0.19f else 0.28f
            var ly = 0f
            while (ly <= ch + 0.01f) {
                val frac = ly / max(ch, 0.1f)
                val ox = cx + rakeX * frac
                val curY = yBottom - ly
                val isCap = frac > 0.86f
                val isBand = bandCol != null && frac in 0.68f..0.82f
                var ang = 0f
                while (ang < 6.2832f) {
                    val ca = cos(ang)
                    val sa = sin(ang)
                    val rnx = ca * cosY - sa * sinY
                    val rnz = ca * sinY + sa * cosY
                    val col = when {
                        isCap -> capCol
                        isBand -> bandCol
                        else -> shadeSteel(rnx, rnz, hiRes)
                    }
                    put3D(ox + ca * radX, curY, cz + sa * radZ, col)
                    ang += angStep
                }
                ly += step
            }
            // Flat dark flue opening on top
            val topX = cx + rakeX
            val topY = yBottom - ch
            var dx = -radX
            while (dx <= radX) {
                var dz = -radZ
                while (dz <= radZ) {
                    if ((dx * dx) / (radX * radX) + (dz * dz) / (radZ * radZ) <= 1f) {
                        val rim = (dx * dx) / (radX * radX) + (dz * dz) / (radZ * radZ) > 0.58f
                        put3D(topX + dx, topY, cz + dz, if (rim) IDX_STEEL_RIM else capCol, depthBias = 0.06f)
                    }
                    dz += step
                }
                dx += step
            }
        }

        fun line3D(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, col: Int, thick: Boolean = false) {
            val dist = sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0) + (z1 - z0) * (z1 - z0)).coerceAtLeast(1f)
            val steps = (dist / (if (hiRes) 0.55f else 0.70f)).roundToInt().coerceAtLeast(1)
            for (i in 0..steps) {
                val t = i.toFloat() / steps.toFloat()
                val lx = x0 + (x1 - x0) * t
                val ly = y0 + (y1 - y0) * t
                val lz = z0 + (z1 - z0) * t
                put3D(lx, ly, lz, col, depthBias = 0.08f)
                if (thick && hiRes) put3D(lx, ly - 0.5f, lz, IDX_STEEL_RIM, depthBias = 0.08f)
            }
        }

        // ---------------------------------------------------------------------
        // 1. WATERLINE-TO-DECK CURVED 3D WARSHIP HULL + TEAK WEATHER DECK
        // ---------------------------------------------------------------------
        val xStep = if (hiRes) 0.62f else 0.70f
        var lx = -halfLen
        while (lx <= halfLen + 0.01f) {
            val u = ((lx + halfLen) / (halfLen * 2f)).coerceIn(0f, 1f)
            val baseBeam = hullHalfBeam(u, maxBeam)
            val nextBeam = hullHalfBeam((u + 0.02f).coerceIn(0f, 1f), maxBeam)
            val prevBeam = hullHalfBeam((u - 0.02f).coerceIn(0f, 1f), maxBeam)
            val slopeX = (nextBeam - prevBeam) / (0.04f * halfLen * 2f)

            val bowRise = ((u - 0.72f) / 0.28f).coerceAtLeast(0f)
            val deckY = -freeboard - bowRise * bowSheerRise

            // Draw port (-1) and starboard (+1) curved outer armor skin
            for (sideSign in intArrayOf(-1, 1)) {
                val rawNx = -slopeX * sideSign
                val rawNz = sideSign.toFloat()
                val invLen = 1f / sqrt(rawNx * rawNx + rawNz * rawNz).coerceAtLeast(0.001f)
                val nx = rawNx * invLen
                val nz = rawNz * invLen
                val rnx = nx * cosY - nz * sinY
                val rnz = nx * sinY + nz * cosY

                var ly = 0f
                while (ly >= deckY - 0.01f) {
                    val hFrac = (ly / deckY).coerceIn(0f, 1f)
                    // Graceful bow flare toward upper deck + subtle midships armor tumblehome
                    val flare = 1f + bowRise * hFrac * 0.26f
                    val lz = sideSign * baseBeam * flare
                    val col = when {
                        ly > -redBeltH -> IDX_RED_HULL
                        hiRes && ly > -redBeltH - 1.3f -> IDX_HULL_DEEP
                        u > 0.965f -> IDX_STEEL_RIM // sharp bright clipper prow cutwater
                        u < 0.025f -> IDX_HULL_DEEP
                        else -> {
                            val camoStripe = when (shipClass) {
                                ShipClass.BISMARCK -> hiRes && ly < deckY + 4.4f && (
                                    (lx in -29f..-24f) || (lx in -15f..-10f) || (lx in 11f..16f) || (lx in 23f..28f)
                                    )
                                ShipClass.KING_GEORGE_V -> hiRes && ly in (deckY + 1.5f)..(deckY + 4.8f) && lx in -20f..-8f
                                else -> false
                            }
                            when {
                                camoStripe && shipClass == ShipClass.BISMARCK && (lx > 20f || lx < -20f) -> IDX_CAMO
                                camoStripe && shipClass == ShipClass.BISMARCK -> IDX_CHAR
                                camoStripe -> IDX_CAMO
                                hiRes && abs(ly - (deckY + 3.0f)) < 0.45f && ((lx * 0.22f).roundToInt() and 1) == 0 && u in 0.14f..0.82f ->
                                    IDX_WINDOW // illuminated hull portholes wrapping smoothly around both flanks
                                else -> shadeSteel(rnx, rnz, hiRes, sunlitLift = hFrac > 0.72f && bowRise > 0.2f)
                            }
                        }
                    }
                    put3D(lx, ly, lz, col)
                    ly -= step
                }
                // Crisp outer gunwale steel rail rim
                put3D(lx, deckY, sideSign * baseBeam * (1f + bowRise * 0.26f), IDX_STEEL_RIM, depthBias = 0.04f)
            }

            // Fill solid stern transom cap (u == 0)
            if (u < 0.02f) {
                var lz = -baseBeam
                while (lz <= baseBeam + 0.01f) {
                    var ly = 0f
                    while (ly >= deckY - 0.01f) {
                        val col = if (ly > -redBeltH) IDX_RED_HULL else shadeSteel(-cosY, -sinY, hiRes)
                        put3D(lx, ly, lz, col)
                        ly -= step
                    }
                    lz += step
                }
            }

            // Fill solid tapered teak weather deck across the entire hull width!
            val topBeam = baseBeam * (1f + bowRise * 0.26f)
            var lz = -topBeam
            while (lz <= topBeam + 0.01f) {
                val deckEdge = abs(lz) >= topBeam - step * 1.15f || u > 0.96f || u < 0.02f
                val isCenterSeam = hiRes && abs(lz) < 0.35f && u in 0.10f..0.86f
                val col = when {
                    deckEdge -> IDX_STEEL_RIM
                    isCenterSeam -> IDX_HULL_DARK
                    else -> IDX_TEAK_DECK
                }
                put3D(lx, deckY, lz, col, depthBias = 0.03f)
                lz += step
            }
            lx += xStep
        }

        // ---------------------------------------------------------------------
        // 2. CLASS-SPECIFIC 3D SUPERSTRUCTURE, CASEMATES, FUNNELS, MASTS & CRANES
        // ---------------------------------------------------------------------
        val dY = -freeboard
        val bridgeWinCol = dY - (if (hiRes) 10.5f else 7.2f)

        if (isCapital) {
            // Lower armored casemate citadel deck + stern aircraft crane
            box3D(cx = -1f * sScale, yBottom = dY, cz = 0f, hx = 21f * sScale, bh = 4.6f * sScale, hz = maxBeam * 0.62f, topCol = IDX_TEAK_DECK)
            box3D(cx = -15f * sScale, yBottom = dY - 1f * sScale, cz = 0f, hx = 4.5f * sScale, bh = 3.5f * sScale, hz = maxBeam * 0.78f, topCol = IDX_HULL_MID)
            box3D(cx = 10f * sScale, yBottom = dY - 1f * sScale, cz = 0f, hx = 4.5f * sScale, bh = 3.5f * sScale, hz = maxBeam * 0.78f, topCol = IDX_HULL_MID)
            // Stern crane boom
            val crX = -halfLen + 9f * sScale
            line3D(crX, dY, 0f, crX, dY - 8f * sScale, 0f, IDX_HULL_DARK, thick = true)
            line3D(crX, dY - 8f * sScale, 0f, crX - 6f * sScale, dY - 12f * sScale, 0f, IDX_STEEL_RIM)
        } else if (isCruiser) {
            box3D(cx = -1f * sScale, yBottom = dY, cz = 0f, hx = 16f * sScale, bh = 3.8f * sScale, hz = maxBeam * 0.60f, topCol = IDX_TEAK_DECK)
        } else {
            box3D(cx = 1f * sScale, yBottom = dY, cz = 0f, hx = 10f * sScale, bh = 2.8f * sScale, hz = maxBeam * 0.58f, topCol = IDX_HULL_MID)
            if (shipClass == ShipClass.FLETCHER_DESTROYER) {
                cylinder3D(-10f * sScale, dY, 0f, 2.2f * sScale, 2.2f * sScale, 2.6f * sScale, 0f, IDX_HULL_DARK)
            }
        }

        // Funnels (3D raked smokestacks!)
        val funnelBaseY = dY - (if (isCapital) 4.4f else if (isCruiser) 3.6f else 2.6f) * sScale
        if (funnelBroken) {
            cylinder3D(-13f * sScale, funnelBaseY, 0f, 3.5f * sScale, 2.8f * sScale, 3.4f * sScale, -0.5f, IDX_CHAR)
        } else {
            when (shipClass) {
                ShipClass.IOWA, ShipClass.KING_GEORGE_V, ShipClass.HEAVY_CRUISER, ShipClass.FLETCHER_DESTROYER -> {
                    cylinder3D(-16.5f * sScale, funnelBaseY, 0f, 2.4f * sScale, 2.0f * sScale, 10.5f * sScale, -2.4f * sScale, IDX_CHAR, IDX_HULL_DARK)
                    cylinder3D(-7.5f * sScale, funnelBaseY, 0f, 2.4f * sScale, 2.0f * sScale, 11.4f * sScale, -2.4f * sScale, IDX_CHAR, IDX_HULL_DARK)
                }
                else -> {
                    val r = if (isCapital) 3.8f else 2.6f
                    val fh = if (isCapital) 12.2f else 9.2f
                    cylinder3D(-12.5f * sScale, funnelBaseY, 0f, r * sScale, (r * 0.72f) * sScale, fh * sScale, -2.8f * sScale, IDX_CHAR, IDX_HULL_DARK)
                }
            }
        }

        // Forward Bridge Tower / Pagoda / Mast
        val bridgeX = (if (isCapital) 3.5f else if (isCruiser) 4.0f else 4.5f) * sScale
        if (bridgeBroken) {
            box3D(bridgeX, funnelBaseY, 0f, 5.2f * sScale, 4.0f * sScale, maxBeam * 0.48f, topCol = IDX_CHAR, forceCol = IDX_CHAR)
            line3D(bridgeX - 1f, funnelBaseY - 4f * sScale, 0f, bridgeX + 2f, funnelBaseY - 10f * sScale, 1f, IDX_HULL_DARK)
        } else {
            when (shipClass) {
                ShipClass.YAMATO -> {
                    box3D(bridgeX, funnelBaseY, 0f, 6.2f * sScale, 6.5f * sScale, maxBeam * 0.56f, IDX_HULL_LIGHT, accentWindowY = bridgeWinCol)
                    box3D(bridgeX + 0.5f * sScale, funnelBaseY - 6.5f * sScale, 0f, 4.8f * sScale, 5.5f * sScale, maxBeam * 0.66f, IDX_HULL_LIGHT, accentWindowY = bridgeWinCol - 4.5f * sScale)
                    box3D(bridgeX + 0.5f * sScale, funnelBaseY - 12.0f * sScale, 0f, 3.3f * sScale, 4.8f * sScale, maxBeam * 0.36f, IDX_HULL_LIGHT)
                    // Towering pagoda tripod mast & rangefinder wings
                    val mTop = funnelBaseY - 23.5f * sScale
                    line3D(bridgeX + 0.5f * sScale, funnelBaseY - 16.5f * sScale, 0f, bridgeX + 0.8f * sScale, mTop, 0f, IDX_STEEL_RIM, thick = true)
                    line3D(bridgeX, mTop + 4f * sScale, -5.5f * sScale, bridgeX, mTop + 4f * sScale, 5.5f * sScale, IDX_STEEL_RIM)
                }
                ShipClass.BISMARCK -> {
                    box3D(bridgeX, funnelBaseY, 0f, 6.4f * sScale, 6.0f * sScale, maxBeam * 0.58f, IDX_HULL_LIGHT, accentWindowY = bridgeWinCol)
                    // Iconic armored bridge wings projecting sideways
                    box3D(bridgeX + 1.0f * sScale, funnelBaseY - 4.5f * sScale, 0f, 2.5f * sScale, 2.4f * sScale, maxBeam * 0.86f, IDX_HULL_LIGHT)
                    box3D(bridgeX + 0.5f * sScale, funnelBaseY - 6.0f * sScale, 0f, 3.8f * sScale, 5.2f * sScale, maxBeam * 0.40f, IDX_HULL_LIGHT)
                    val mTop = funnelBaseY - 21.5f * sScale
                    line3D(bridgeX, funnelBaseY - 11f * sScale, 0f, bridgeX + 0.5f * sScale, mTop, 0f, IDX_STEEL_RIM, thick = true)
                    line3D(bridgeX - 3f * sScale, funnelBaseY - 10f * sScale, -2.5f * sScale, bridgeX + 0.3f * sScale, mTop + 5f * sScale, 0f, IDX_HULL_DARK)
                    line3D(bridgeX - 3f * sScale, funnelBaseY - 10f * sScale, 2.5f * sScale, bridgeX + 0.3f * sScale, mTop + 5f * sScale, 0f, IDX_HULL_DARK)
                    line3D(bridgeX, mTop + 4.5f * sScale, -5.0f * sScale, bridgeX, mTop + 4.5f * sScale, 5.0f * sScale, IDX_STEEL_RIM)
                    line3D(bridgeX + 0.5f * sScale, mTop + 1f * sScale, 0f, -15f * sScale, funnelBaseY - 11.5f * sScale, 0f, IDX_HULL_LIGHT)
                }
                ShipClass.IOWA, ShipClass.KING_GEORGE_V -> {
                    box3D(bridgeX + 1.0f * sScale, funnelBaseY, 0f, 6.0f * sScale, 5.8f * sScale, maxBeam * 0.55f, IDX_HULL_LIGHT, accentWindowY = bridgeWinCol)
                    box3D(bridgeX + 1.5f * sScale, funnelBaseY - 5.8f * sScale, 0f, 3.6f * sScale, 4.8f * sScale, maxBeam * 0.42f, IDX_HULL_LIGHT)
                    val mTop = funnelBaseY - 20.0f * sScale
                    line3D(bridgeX + 1.5f * sScale, funnelBaseY - 10.5f * sScale, 0f, bridgeX + 1.8f * sScale, mTop, 0f, IDX_STEEL_RIM, thick = true)
                    line3D(bridgeX + 1.5f * sScale, mTop + 4f * sScale, -4.5f * sScale, bridgeX + 1.5f * sScale, mTop + 4f * sScale, 4.5f * sScale, IDX_STEEL_RIM)
                }
                ShipClass.SCHARNHORST, ShipClass.HEAVY_CRUISER -> {
                    box3D(bridgeX, funnelBaseY, 0f, 5.0f * sScale, 5.0f * sScale, maxBeam * 0.54f, IDX_HULL_LIGHT, accentWindowY = bridgeWinCol)
                    box3D(bridgeX + 0.5f * sScale, funnelBaseY - 5.0f * sScale, 0f, 2.8f * sScale, 3.8f * sScale, maxBeam * 0.42f, IDX_HULL_LIGHT)
                    val mTop = funnelBaseY - 17.5f * sScale
                    line3D(bridgeX + 0.5f * sScale, funnelBaseY - 8.5f * sScale, 0f, bridgeX + 0.8f * sScale, mTop, 0f, IDX_STEEL_RIM, thick = true)
                    line3D(bridgeX + 0.5f * sScale, mTop + 3.5f * sScale, -3.8f * sScale, bridgeX + 0.5f * sScale, mTop + 3.5f * sScale, 3.8f * sScale, IDX_STEEL_RIM)
                }
                else -> {
                    box3D(bridgeX, funnelBaseY, 0f, 4.2f * sScale, 4.2f * sScale, maxBeam * 0.58f, IDX_HULL_LIGHT, accentWindowY = bridgeWinCol)
                    val mTop = funnelBaseY - 13.0f * sScale
                    line3D(bridgeX, funnelBaseY - 4.2f * sScale, 0f, bridgeX + 0.4f * sScale, mTop, 0f, IDX_STEEL_RIM)
                    line3D(bridgeX, mTop + 3f * sScale, -3.2f * sScale, bridgeX, mTop + 3f * sScale, 3.2f * sScale, IDX_STEEL_RIM)
                }
            }
        }

        // ---------------------------------------------------------------------
        // 3. ARMORED BARBETTES + 3D-PROJECTED TURRET MOUNTS (BACK-TO-FRONT)
        // ---------------------------------------------------------------------
        val mainBarrels = if (shipClass == ShipClass.YAMATO || shipClass == ShipClass.IOWA) 3 else 2
        val mounts = ArrayList<TurretMount>(4)

        fun addMount3D(rawX: Float, elevOnDeck: Float, isFore: Boolean, barrels: Int, cap: Boolean, barbetteH: Float) {
            val u = ((rawX + halfLen) / (halfLen * 2f)).coerceIn(0f, 1f)
            val bowRise = ((u - 0.72f) / 0.28f).coerceAtLeast(0f)
            val localDeckY = dY - bowRise * bowSheerRise
            if (barbetteH > 0.2f) {
                val br = (if (cap) 4.0f else 2.6f) * sScale
                cylinder3D(rawX, localDeckY, 0f, br, br, barbetteH, 0f, IDX_HULL_DARK)
            }
            val mountY = localDeckY - barbetteH - elevOnDeck
            val mx = projectOffsetX(worldYaw, rawX)
            val mz = projectOffsetZ(worldYaw, rawX)
            val my = mountY + mz * tilt
            mounts.add(
                TurretMount(
                    offsetX = mx.roundToInt(),
                    offsetY = my.roundToInt(),
                    isFore = isFore,
                    barrelCount = barrels,
                    isCapital = cap,
                    depth = mz
                )
            )
        }

        if (isCapital) {
            addMount3D(21f * sScale, 1.0f * sScale, isFore = true, barrels = mainBarrels, cap = true, barbetteH = 3.8f * sScale)
            addMount3D(33f * sScale, 1.0f * sScale, isFore = true, barrels = mainBarrels, cap = true, barbetteH = 1.6f * sScale)
            addMount3D(-24f * sScale, 1.0f * sScale, isFore = false, barrels = mainBarrels, cap = true, barbetteH = 3.4f * sScale)
            addMount3D(-35f * sScale, 1.0f * sScale, isFore = false, barrels = 2, cap = true, barbetteH = 1.4f * sScale)
        } else if (isCruiser) {
            addMount3D(18f * sScale, 0.8f * sScale, isFore = true, barrels = 2, cap = true, barbetteH = 2.8f * sScale)
            addMount3D(28f * sScale, 0.8f * sScale, isFore = true, barrels = 2, cap = true, barbetteH = 1.2f * sScale)
            addMount3D(-25f * sScale, 0.8f * sScale, isFore = false, barrels = 2, cap = true, barbetteH = 1.8f * sScale)
        } else {
            addMount3D(16f * sScale, 0.8f * sScale, isFore = true, barrels = 1, cap = false, barbetteH = 1.5f * sScale)
            addMount3D(-19f * sScale, 0.8f * sScale, isFore = false, barrels = 1, cap = false, barbetteH = 1.0f * sScale)
        }

        mounts.sortBy { it.depth }
        c.bakeOutline(IDX_OUTLINE)

        val bowTipX = halfLen + (if (hiRes) 2f else 1f)
        val sternTipX = -halfLen - (if (hiRes) 2f else 1f)
        return ShipSpriteSpec(
            sprite = c.toSprite(),
            mounts = mounts,
            bowWakeX = projectOffsetX(worldYaw, bowTipX).roundToInt(),
            bowWakeY = (projectOffsetZ(worldYaw, bowTipX) * tilt).roundToInt(),
            sternWakeX = projectOffsetX(worldYaw, sternTipX).roundToInt(),
            sternWakeY = (projectOffsetZ(worldYaw, sternTipX) * tilt).roundToInt()
        )
    }
}
