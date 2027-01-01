package com.example.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import com.example.battle.Aircraft
import com.example.battle.AircraftKind
import com.example.battle.BattleShipState
import com.example.battle.HardpointType
import com.example.battle.ShipClass
import com.example.battle.ShipPhase
import com.example.battle.ShipRole
import com.example.battle.Side
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * True-Black 3D Volumetric Vector Warship & Aircraft Renderer for OLED Mode.
 *
 * Projects every warship's curved hull flanks, tapered teak-dark weather deck, casemates,
 * stepped bridge towers, pagoda masts, raked funnels, barbettes, and rotating armored turrets
 * in genuine continuous 3D with back-to-front painter sorting, smooth rudder banking,
 * directional rim shading, and sweeping Kelvin bow wakes — ZERO flat cards or snap flips.
 */
internal object OledShipVector {

    private val hullVoid = Color(0xFF03060B)
    private val hullDark = Color(0xFF08101C)
    private val hullMid = Color(0xFF102033)
    private val hullDeck = Color(0xFF0D1A2B)
    private val moltenCore = Color(0xFFFF5A24)

    private fun hullHalfBeam(u: Float, maxBeam: Float): Float = when {
        u <= 0f || u >= 1f -> 0f
        u < 0.18f -> maxBeam * (0.30f + 0.70f * (u / 0.18f).pow(0.58f))
        u > 0.66f -> maxBeam * ((1f - u) / 0.34f).pow(0.76f)
        else -> maxBeam
    }

    fun DrawScope.drawSculptedWarship(
        ship: BattleShipState,
        horizonY: Float,
        timeSec: Float,
        px: Float,
        rimColor: Color
    ) {
        val worldYaw = PixelShipSprites.worldYawOf(ship.side, ship.headingAngle)
        val cosY = cos(worldYaw)
        val sinY = sin(worldYaw)
        val tilt = PixelShip3DBuilder.CAMERA_TILT_16
        val scale = ship.effectiveScale
        val bob = sin(ship.bobPhase) * 1.1f * ship.depthScale
        val sinkDrop = ship.sinkProgress * 29f * scale
        val cx = ship.x
        val waterY = horizonY + ship.waterlineOffsetY
        val baseY = waterY + bob + sinkDrop
        val capsizeFlatten = if (ship.phase == ShipPhase.SINKING) (1f - ship.sinkProgress * 0.42f).coerceAtLeast(0.45f) else 1f
        val listSlope = if (ship.phase == ShipPhase.SINKING) ship.sinkProgress * 0.40f * ship.capsizeSign else 0f
        val rollHeel = ship.rollAngle * 0.12f

        fun depthOf(rx: Float, rz: Float): Float = rx * sinY + rz * cosY

        fun pt3(rx: Float, ry: Float, rz: Float = 0f): Offset {
            val sx = (rx * cosY - rz * sinY) * scale
            val sz = (rx * sinY + rz * cosY) * scale
            val sy = (ry + rz * rollHeel) * scale * capsizeFlatten + sz * tilt + sx * listSlope
            return Offset((cx + sx) * px, (baseY + sy) * px)
        }

        fun shadeFace(rnx: Float, rnz: Float, deckBoost: Boolean = false): Color {
            val dot = (rnx * -0.40f + rnz * 0.90f).coerceIn(-1f, 1f)
            val t = ((dot + 1f) * 0.5f).coerceIn(0f, 1f)
            val base = lerp(hullVoid, if (deckBoost) hullDeck else hullMid, t * 0.92f)
            return lerp(base, rimColor, (t * t * 0.16f).coerceIn(0f, 0.22f))
        }

        fun fillPoly(fill: Color, stroke: Color?, strokeW: Float, pts: List<Offset>) {
            if (pts.size < 3) return
            val path = Path().apply {
                moveTo(pts[0].x, pts[0].y)
                for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                close()
            }
            drawPath(path, color = fill)
            if (stroke != null && strokeW > 0f) {
                drawPath(path, color = stroke, style = Stroke(width = strokeW, join = StrokeJoin.Round))
            }
        }

        fun seg(a: Offset, b: Offset, color: Color, width: Float) {
            drawLine(color = color, start = a, end = b, strokeWidth = width, cap = StrokeCap.Round)
        }

        val hairline = (0.85f * px).coerceAtLeast(0.9f)
        val thin = (1.15f * px).coerceAtLeast(1.1f)
        val med = (1.65f * px).coerceAtLeast(1.5f)
        val rimDim = rimColor.copy(alpha = 0.36f)
        val rimMid = rimColor.copy(alpha = 0.68f)
        val rimBright = rimColor.copy(alpha = 0.96f)
        val windowCol = if (ship.side == Side.LEFT) Color(0xFFB4F6FF) else Color(0xFFFFDE88)

        val isCapital = ship.shipClass.role == ShipRole.BATTLESHIP
        val isCruiser = ship.shipClass.role == ShipRole.CRUISER
        val isEscort = !isCapital && !isCruiser
        val halfLen = ship.shipClass.halfLength
        val maxBeam = when (ship.shipClass) {
            ShipClass.YAMATO -> 10.2f
            ShipClass.BISMARCK -> 9.0f
            ShipClass.KING_GEORGE_V -> 8.8f
            ShipClass.IOWA -> 8.2f
            ShipClass.SCHARNHORST -> 7.0f
            ShipClass.COUNTY_CRUISER -> 6.8f
            ShipClass.HEAVY_CRUISER -> 6.4f
            ShipClass.TAKAO -> 6.2f
            ShipClass.CORVETTE -> 5.2f
            ShipClass.Z_DESTROYER -> 4.9f
            ShipClass.FLETCHER_DESTROYER, ShipClass.FRIGATE -> 4.6f
            ShipClass.KAGERO_DESTROYER -> 4.4f
        }
        val freeboard = when (ship.shipClass) {
            ShipClass.KING_GEORGE_V -> 11.4f
            ShipClass.YAMATO, ShipClass.BISMARCK -> 10.4f
            ShipClass.IOWA -> 9.8f
            ShipClass.COUNTY_CRUISER -> 10.0f
            ShipClass.HEAVY_CRUISER -> 8.8f
            ShipClass.SCHARNHORST -> 8.4f
            ShipClass.TAKAO -> 8.2f
            ShipClass.CORVETTE -> 8.0f
            ShipClass.FRIGATE, ShipClass.Z_DESTROYER -> 7.8f
            ShipClass.FLETCHER_DESTROYER -> 7.2f
            ShipClass.KAGERO_DESTROYER -> 6.6f
        }
        val bowSheer = when (ship.shipClass) {
            ShipClass.IOWA -> 4.2f
            ShipClass.SCHARNHORST -> 3.8f
            ShipClass.YAMATO, ShipClass.BISMARCK, ShipClass.Z_DESTROYER, ShipClass.CORVETTE -> 3.4f
            ShipClass.TAKAO, ShipClass.HEAVY_CRUISER -> 2.8f
            ShipClass.FLETCHER_DESTROYER, ShipClass.FRIGATE -> 2.4f
            ShipClass.KAGERO_DESTROYER -> 2.0f
            ShipClass.KING_GEORGE_V, ShipClass.COUNTY_CRUISER -> 1.3f
        }

        val foreBroken = ship.isHardpointDestroyed(HardpointType.FORE_TURRET)
        val aftBroken = ship.isHardpointDestroyed(HardpointType.AFT_TURRET)
        val bridgeBroken = ship.isHardpointDestroyed(HardpointType.BRIDGE)
        val funnelBroken = ship.isHardpointDestroyed(HardpointType.FUNNEL)

        // 0. Sweeping 3D Kelvin Bow Wake & Trailing Aerated Stern Foam Ribbon (clipped strictly to ocean below horizon)
        if (ship.phase != ShipPhase.SINKING || ship.sinkProgress < 0.9f) {
            val bowPt = pt3(halfLen + 1f, 0.2f, 0f)
            val wavePulse = sin(timeSec * 5.2f + ship.id) * 0.8f
            val wakeLen = halfLen * 1.15f
            val wakeSpread = maxBeam * (1.85f + wavePulse * 0.08f)
            val portWakeTip = pt3(halfLen - wakeLen, 0.2f, -wakeSpread)
            val stbdWakeTip = pt3(halfLen - wakeLen, 0.2f, wakeSpread)
            val sternStart = pt3(-halfLen, 0.3f, 0f)
            val sternTrail = pt3(-halfLen - 22f - wavePulse * 3f, 0.4f, 0f)

            clipRect(left = -size.width, top = horizonY * px, right = size.width * 2f, bottom = size.height * 2f) {
                drawLine(
                    brush = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.52f), rimColor.copy(alpha = 0.22f), Color.Transparent), bowPt, portWakeTip),
                    start = bowPt, end = portWakeTip, strokeWidth = (1.6f * px).coerceAtLeast(1.4f), cap = StrokeCap.Round
                )
                drawLine(
                    brush = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.52f), rimColor.copy(alpha = 0.22f), Color.Transparent), bowPt, stbdWakeTip),
                    start = bowPt, end = stbdWakeTip, strokeWidth = (1.6f * px).coerceAtLeast(1.4f), cap = StrokeCap.Round
                )
                drawLine(
                    brush = Brush.linearGradient(listOf(rimColor.copy(alpha = 0.38f), Color.Transparent), sternStart, sternTrail),
                    start = sternStart, end = sternTrail, strokeWidth = (2.8f * px * scale).coerceAtLeast(2f), cap = StrokeCap.Round
                )
            }
        }

        // Helper: 3D depth-sorted shaded box prism with luminous edges and optional bridge windows
        data class DrawablePart(val depth: Float, val draw: () -> Unit)
        val parts = ArrayList<DrawablePart>(14)

        fun addBox3D(
            bx: Float, yBot: Float, bz: Float, hx: Float, bh: Float, hz: Float,
            rimTone: Color = rimMid,
            winY: Float? = null,
            forceFill: Color? = null,
            topRim: Color = rimBright
        ) {
            val yTop = yBot - bh
            parts.add(DrawablePart(depthOf(bx, bz)) {
                val faces = ArrayList<Pair<Float, () -> Unit>>(5)
                // Back/Front Z walls
                for (zs in intArrayOf(-1, 1)) {
                    val lz = bz + zs * hz
                    val rnx = -zs * sinY
                    val rnz = zs * cosY
                    if (rnz < -0.15f && abs(rnx) < 0.7f) continue
                    val fc = forceFill ?: shadeFace(rnx, rnz)
                    val zDepth = depthOf(bx, lz)
                    faces.add(zDepth to {
                        val p0 = pt3(bx - hx, yBot, lz)
                        val p1 = pt3(bx + hx, yBot, lz)
                        val p2 = pt3(bx + hx, yTop, lz)
                        val p3 = pt3(bx - hx, yTop, lz)
                        fillPoly(fc, rimTone, hairline, listOf(p0, p1, p2, p3))
                        if (winY != null && rnz > -0.05f) {
                            seg(pt3(bx - hx * 0.72f, winY, lz), pt3(bx + hx * 0.72f, winY, lz), windowCol, thin * 1.15f)
                        }
                    })
                }
                // Stern/Bow X walls
                for (xs in intArrayOf(-1, 1)) {
                    val lx = bx + xs * hx
                    val rnx = xs * cosY
                    val rnz = xs * sinY
                    if (rnz < -0.15f && abs(rnx) < 0.7f) continue
                    val fc = forceFill ?: shadeFace(rnx, rnz)
                    val xDepth = depthOf(lx, bz)
                    faces.add(xDepth to {
                        val p0 = pt3(lx, yBot, bz - hz)
                        val p1 = pt3(lx, yBot, bz + hz)
                        val p2 = pt3(lx, yTop, bz + hz)
                        val p3 = pt3(lx, yTop, bz - hz)
                        fillPoly(fc, rimTone, hairline, listOf(p0, p1, p2, p3))
                        if (xs > 0 && winY != null && rnz > -0.05f) {
                            seg(pt3(lx, winY, bz - hz * 0.72f), pt3(lx, winY, bz + hz * 0.72f), windowCol, thin * 1.15f)
                        }
                    })
                }
                // Top roof cap
                val roofPts = listOf(
                    pt3(bx - hx, yTop, bz - hz),
                    pt3(bx + hx, yTop, bz - hz),
                    pt3(bx + hx, yTop, bz + hz),
                    pt3(bx - hx, yTop, bz + hz)
                )
                faces.add((depthOf(bx, bz) + 0.4f) to {
                    fillPoly(forceFill ?: hullDeck, topRim, hairline, roofPts)
                })
                faces.sortBy { it.first }
                for (f in faces) f.second()
            })
        }

        fun addFunnel3D(fx: Float, yBot: Float, radX: Float, radZ: Float, fh: Float, rakeX: Float, damaged: Boolean) {
            parts.add(DrawablePart(depthOf(fx, 0f)) {
                val segs = 10
                val topX = fx + rakeX
                val yTop = yBot - fh
                for (i in 0 until segs) {
                    val a0 = i * (2f * PI.toFloat() / segs)
                    val a1 = (i + 1) * (2f * PI.toFloat() / segs)
                    val am = (a0 + a1) * 0.5f
                    val rnx = cos(am) * cosY - sin(am) * sinY
                    val rnz = cos(am) * sinY + sin(am) * cosY
                    if (rnz < -0.15f) continue
                    val fc = if (damaged) hullVoid else shadeFace(rnx, rnz)
                    val p0 = pt3(fx + cos(a0) * radX, yBot, sin(a0) * radZ)
                    val p1 = pt3(fx + cos(a1) * radX, yBot, sin(a1) * radZ)
                    val p2 = pt3(topX + cos(a1) * radX * 0.92f, yTop, sin(a1) * radZ * 0.92f)
                    val p3 = pt3(topX + cos(a0) * radX * 0.92f, yTop, sin(a0) * radZ * 0.92f)
                    fillPoly(fc, if (damaged) moltenCore.copy(alpha = 0.65f) else rimDim, 0.7f * px, listOf(p0, p1, p2, p3))
                }
                val capPts = (0 until segs).map { i ->
                    val a = i * (2f * PI.toFloat() / segs)
                    pt3(topX + cos(a) * radX * 0.92f, yTop, sin(a) * radZ * 0.92f)
                }
                fillPoly(hullVoid, if (damaged) moltenCore else rimBright, thin, capPts)
            })
        }

        fun addMast3D(mx: Float, yBot: Float, topY: Float, yardHalfZ: Float) {
            parts.add(DrawablePart(depthOf(mx, 0f) + 0.1f) {
                seg(pt3(mx, yBot, 0f), pt3(mx + 0.5f, topY, 0f), rimBright, med)
                seg(pt3(mx - 3f, yBot + 1f, -2.2f), pt3(mx + 0.3f, topY + 4.5f, 0f), rimDim, hairline)
                seg(pt3(mx - 3f, yBot + 1f, 2.2f), pt3(mx + 0.3f, topY + 4.5f, 0f), rimDim, hairline)
                seg(pt3(mx + 0.2f, topY + 4.0f, -yardHalfZ), pt3(mx + 0.2f, topY + 4.0f, yardHalfZ), rimBright, thin)
                seg(pt3(mx + 0.4f, topY + 1.0f, -yardHalfZ * 0.6f), pt3(mx + 0.4f, topY + 1.0f, yardHalfZ * 0.6f), rimMid, hairline)
            })
        }

        fun addTurret3D(tx: Float, deckY: Float, barbetteH: Float, yawRel: Float, elevRad: Float, recoil: Float, barrels: Int, cap: Boolean, broken: Boolean) {
            val az = PixelShipSprites.turretScreenAzimuth(ship.side, worldYaw, yawRel)
            val dx = cos(az)
            val dz = sin(az)
            val turY = deckY - barbetteH
            parts.add(DrawablePart(depthOf(tx, 0f) + 1.2f) {
                if (barbetteH > 0.3f) {
                    val br = if (cap) 3.8f else 2.5f
                    val bPts = (0 until 8).map { i ->
                        val a = i * (2f * PI.toFloat() / 8f)
                        pt3(tx + cos(a) * br, turY, sin(a) * br)
                    }
                    fillPoly(hullDark, rimDim, hairline, bPts)
                }
                if (broken) {
                    val cPts = (0 until 6).map { i ->
                        val a = i * (2f * PI.toFloat() / 6f)
                        pt3(tx + cos(a) * 3.5f, turY - 0.8f, sin(a) * 3.5f)
                    }
                    fillPoly(hullVoid, moltenCore, thin, cPts)
                    return@DrawablePart
                }
                // Turret armor housing rotated continuously in world space by `az`
                val halfL = if (cap) 4.6f else 3.2f
                val halfW = if (cap) 3.5f else 2.3f
                val h = if (cap) 3.4f else 2.6f
                // Turret local basis in screen-aligned world coordinates (X/Z already world-rotated!)
                val centerBase = pt3(tx, turY, 0f)
                fun tp(fl: Float, fy: Float, fw: Float): Offset {
                    val wx = fl * dx - fw * dz
                    val wz = fl * dz + fw * dx
                    return Offset(
                        centerBase.x + wx * scale * px,
                        centerBase.y + (fy + wz * tilt) * scale * px
                    )
                }
                val b0 = tp(-halfL, 0f, -halfW)
                val b1 = tp(halfL, 0f, -halfW * 0.78f)
                val b2 = tp(halfL, 0f, halfW * 0.78f)
                val b3 = tp(-halfL, 0f, halfW)
                val t0 = tp(-halfL * 0.85f, -h, -halfW * 0.86f)
                val t1 = tp(halfL * 0.70f, -h, -halfW * 0.68f)
                val t2 = tp(halfL * 0.70f, -h, halfW * 0.68f)
                val t3 = tp(-halfL * 0.85f, -h, halfW * 0.86f)

                val turretSideCol = shadeFace(-dz, dx)
                val turretFrontCol = shadeFace(dx, dz)
                val turretBackCol = shadeFace(-dx, -dz)
                fillPoly(hullVoid, rimDim, hairline, listOf(b0, b1, b2, b3))
                if (dz >= -0.2f) fillPoly(turretSideCol, rimMid, hairline, listOf(b1, b2, t2, t1))
                fillPoly(if (dx >= 0f) turretFrontCol else turretBackCol, rimDim, hairline, listOf(b0, b3, t3, t0))
                fillPoly(turretSideCol, rimMid, hairline, listOf(b2, b3, t3, t2))
                fillPoly(turretSideCol, rimMid, hairline, listOf(b0, b1, t1, t0))
                fillPoly(hullMid, rimBright, hairline, listOf(t0, t1, t2, t3))

                // Twin / triple tapered barrels tracking exact continuous azimuth + elevation + recoil
                val cosE = cos(elevRad).coerceIn(0.35f, 1f)
                val sinE = sin(elevRad).coerceIn(0.08f, 0.90f)
                val bLen = ((if (cap) 14.5f else 9.8f) - recoil).coerceAtLeast(3.0f)
                for (bi in 0 until barrels) {
                    val lat = (bi - (barrels - 1) * 0.5f) * (if (cap) 1.55f else 0f)
                    val start = tp(halfL * 0.62f, -h * 0.56f, lat)
                    val tip = tp(halfL * 0.62f + bLen * cosE, -h * 0.56f - bLen * sinE, lat)
                    seg(start, tip, hullVoid, (if (cap) 2.9f else 2.2f) * px * scale)
                    seg(start, tip, rimBright, (if (cap) 1.5f else 1.2f) * px * scale)
                    drawCircle(Color.White.copy(alpha = 0.72f), radius = (0.75f * px * scale).coerceAtLeast(0.8f), center = tip)
                }
            })
        }

        // Smoothly tighten waterline clip during initial plunge so angled bows never pop off in one frame
        val sinkClipBlend = if (ship.phase == ShipPhase.SINKING) (ship.sinkProgress / 0.16f).coerceIn(0f, 1f) else 0f
        val floatExtra = 24f * scale
        val clipBottomPx = (waterY + floatExtra * (1f - sinkClipBlend) + 1.5f * sinkClipBlend) * px
        clipRect(left = -size.width, top = -size.height, right = size.width * 2f, bottom = clipBottomPx) {
            // 1. TRUE 3D CURVED WARSHIP HULL (port/starboard flanks + stern transom + full weather deck)
            val stations = 14
            val uList = FloatArray(stations + 1) { it.toFloat() / stations }
            val portTop = Array(stations + 1) { Offset.Zero }
            val portBot = Array(stations + 1) { Offset.Zero }
            val stbdTop = Array(stations + 1) { Offset.Zero }
            val stbdBot = Array(stations + 1) { Offset.Zero }
            val portBelt = Array(stations + 1) { Offset.Zero }
            val stbdBelt = Array(stations + 1) { Offset.Zero }
            val portNorm = FloatArray(stations + 1)
            val stbdNorm = FloatArray(stations + 1)

            for (i in 0..stations) {
                val u = uList[i]
                val rx = -halfLen + u * halfLen * 2f
                val b = hullHalfBeam(u, maxBeam)
                val rise = ((u - 0.72f) / 0.28f).coerceAtLeast(0f) * bowSheer
                val forecastleLift = when {
                    (ship.shipClass == ShipClass.FRIGATE || ship.shipClass == ShipClass.CORVETTE) && u > 0.44f -> 2.1f
                    ship.shipClass == ShipClass.KAGERO_DESTROYER && u > 0.62f -> 1.3f
                    else -> 0f
                }
                val topB = b * (1f + ((u - 0.72f) / 0.28f).coerceAtLeast(0f) * 0.24f)
                val topY = -freeboard - rise - forecastleLift
                val beltY = -freeboard * 0.36f - rise * 0.2f
                portTop[i] = pt3(rx, topY, -topB)
                portBot[i] = pt3(rx, 0.3f, -b)
                portBelt[i] = pt3(rx, beltY, -(b + topB) * 0.5f)
                stbdTop[i] = pt3(rx, topY, topB)
                stbdBot[i] = pt3(rx, 0.3f, b)
                stbdBelt[i] = pt3(rx, beltY, (b + topB) * 0.5f)

                val du = 0.03f
                val slopeX = (hullHalfBeam((u + du).coerceAtMost(1f), maxBeam) - hullHalfBeam((u - du).coerceAtLeast(0f), maxBeam)) / (du * 2f * halfLen * 2f)
                val inv = 1f / sqrt(slopeX * slopeX + 1f)
                portNorm[i] = (-slopeX * -1f * inv) * sinY + (-1f * inv) * cosY
                stbdNorm[i] = (-slopeX * 1f * inv) * sinY + (1f * inv) * cosY
            }

            // Build 3D hull flank strips sorted back-to-front so bow-on & stern-on angles render solidly!
            val hullQuads = ArrayList<DrawablePart>(stations * 2 + 2)
            for (i in 0 until stations) {
                val uMid = (uList[i] + uList[i + 1]) * 0.5f
                val rxMid = -halfLen + uMid * halfLen * 2f
                val bMid = hullHalfBeam(uMid, maxBeam)
                val pColor = shadeFace(-sinY * -1f, portNorm[i])
                val sColor = shadeFace(-sinY, stbdNorm[i])

                hullQuads.add(DrawablePart(depthOf(rxMid, -bMid)) {
                    fillPoly(pColor, rimDim.copy(alpha = 0.22f), 0f, listOf(portBot[i], portBot[i + 1], portTop[i + 1], portTop[i]))
                    seg(portBot[i], portBot[i + 1], rimMid.copy(alpha = 0.55f), thin)
                    seg(portBelt[i], portBelt[i + 1], rimDim.copy(alpha = 0.45f), hairline)
                    if (isCapital && i % 2 == 1 && uMid in 0.14f..0.78f && portNorm[i] > -0.1f) {
                        val pMid = Offset((portTop[i].x + portTop[i + 1].x) * 0.5f, (portTop[i].y + portTop[i + 1].y) * 0.5f + 2.6f * px * scale)
                        drawCircle(windowCol.copy(alpha = 0.65f), radius = (0.75f * px * scale).coerceAtLeast(0.8f), center = pMid)
                    }
                })
                hullQuads.add(DrawablePart(depthOf(rxMid, bMid)) {
                    fillPoly(sColor, rimDim.copy(alpha = 0.22f), 0f, listOf(stbdBot[i], stbdBot[i + 1], stbdTop[i + 1], stbdTop[i]))
                    seg(stbdBot[i], stbdBot[i + 1], rimMid.copy(alpha = 0.55f), thin)
                    seg(stbdBelt[i], stbdBelt[i + 1], rimDim.copy(alpha = 0.45f), hairline)
                    if (isCapital && i % 2 == 1 && uMid in 0.14f..0.78f && stbdNorm[i] > -0.1f) {
                        val pMid = Offset((stbdTop[i].x + stbdTop[i + 1].x) * 0.5f, (stbdTop[i].y + stbdTop[i + 1].y) * 0.5f + 2.6f * px * scale)
                        drawCircle(windowCol.copy(alpha = 0.65f), radius = (0.75f * px * scale).coerceAtLeast(0.8f), center = pMid)
                    }
                })
            }
            // Stern transom wall
            hullQuads.add(DrawablePart(depthOf(-halfLen, 0f)) {
                fillPoly(shadeFace(-cosY, -sinY), rimMid, hairline, listOf(portBot[0], stbdBot[0], stbdTop[0], portTop[0]))
            })
            hullQuads.sortBy { it.depth }
            for (q in hullQuads) q.draw()

            // Full 3D tapered armored weather deck capping hull flanks
            val deckPoly = ArrayList<Offset>((stations + 1) * 2)
            for (i in 0..stations) deckPoly.add(portTop[i])
            for (i in stations downTo 0) deckPoly.add(stbdTop[i])
            fillPoly(hullDeck, rimBright, thin, deckPoly)
            // Center keel seam line along deck
            seg(pt3(-halfLen + 3f, -freeboard, 0f), pt3(halfLen - 2f, -freeboard - bowSheer * 0.85f, 0f), rimDim.copy(alpha = 0.35f), hairline)
            // Crisp cutwater bow prow highlight edge
            seg(portBot[stations], portTop[stations], Color.White.copy(alpha = 0.72f), med)

            // 2. Class-Specific 3D Superstructure, Casemates, Funnels, Masts & Rotating Turrets (depth-sorted!)
            val dY = -freeboard
            val supH = if (isCapital) 4.6f else if (isCruiser) 3.8f else 2.8f
            val funnelBaseY = dY - supH

            when (ship.shipClass) {
                ShipClass.YAMATO -> {
                    addBox3D(-2f, dY, 0f, 19f, supH, maxBeam * 0.60f, rimDim)
                    addBox3D(-14f, dY - 0.8f, 0f, 4.4f, 3.6f, maxBeam * 0.82f, rimDim)
                    addBox3D(10f, dY - 0.8f, 0f, 4.4f, 3.6f, maxBeam * 0.82f, rimDim)
                }
                ShipClass.BISMARCK -> {
                    addBox3D(-1f, dY, 0f, 20f, supH, maxBeam * 0.64f, rimDim)
                    addBox3D(-17f, dY - supH, 0f, 4.8f, 4.8f, maxBeam * 0.50f, rimMid)
                    addBox3D(9f, dY - 0.8f, 0f, 4.2f, 3.4f, maxBeam * 0.80f, rimDim)
                }
                ShipClass.IOWA -> {
                    addBox3D(-1f, dY, 0f, 19f, 4.2f, maxBeam * 0.56f, rimDim)
                    addMast3D(-17.5f, funnelBaseY, funnelBaseY - 16.5f, 3.6f)
                }
                ShipClass.KING_GEORGE_V -> {
                    addBox3D(-1f, dY, 0f, 20f, supH, maxBeam * 0.66f, rimDim)
                    addMast3D(-19.5f, funnelBaseY, funnelBaseY - 15.5f, 4.0f)
                }
                ShipClass.SCHARNHORST -> {
                    addBox3D(-2f, dY, 0f, 16f, supH, maxBeam * 0.58f, rimDim)
                    addMast3D(-18.5f, funnelBaseY, funnelBaseY - 14.5f, 3.6f)
                }
                ShipClass.TAKAO -> {
                    addBox3D(-3f, dY, 0f, 15f, 3.5f, maxBeam * 0.58f, rimDim)
                    addMast3D(-20f, funnelBaseY, funnelBaseY - 13.0f, 3.0f)
                }
                ShipClass.COUNTY_CRUISER -> {
                    addBox3D(-2f, dY, 0f, 18f, supH, maxBeam * 0.60f, rimDim)
                    addMast3D(-20.5f, funnelBaseY, funnelBaseY - 13.0f, 3.4f)
                }
                ShipClass.HEAVY_CRUISER -> {
                    addBox3D(-1f, dY, 0f, 15f, supH, maxBeam * 0.58f, rimDim)
                    addMast3D(-17.5f, funnelBaseY, funnelBaseY - 12.5f, 3.0f)
                }
                ShipClass.KAGERO_DESTROYER -> {
                    addBox3D(-1f, dY, 0f, 11f, 2.5f, maxBeam * 0.58f, rimDim)
                    addBox3D(-9.5f, dY - 2.4f, 0f, 3.2f, 2.8f, maxBeam * 0.62f, rimMid)
                }
                ShipClass.Z_DESTROYER -> {
                    addBox3D(1f, dY, 0f, 11f, 3.0f, maxBeam * 0.58f, rimDim)
                    addBox3D(-15.5f, dY, 0f, 4.2f, 2.6f, maxBeam * 0.54f, rimDim)
                }
                ShipClass.FRIGATE -> {
                    addBox3D(1f, dY - 1.2f, 0f, 8.5f, 2.6f, maxBeam * 0.60f, rimDim)
                    addBox3D(-14f, dY, 0f, 4.5f, 3.0f, maxBeam * 0.52f, rimMid)
                }
                ShipClass.CORVETTE -> {
                    addBox3D(-1f, dY - 0.8f, 0f, 7.5f, 2.8f, maxBeam * 0.64f, rimDim)
                }
                ShipClass.FLETCHER_DESTROYER -> {
                    addBox3D(0f, dY, 0f, 10.5f, supH, maxBeam * 0.56f, rimDim)
                }
            }

            // Class-Authentic 3D Funnels (single swept, single upright, twin upright, twin raked, or THREE funnels!)
            when (ship.shipClass) {
                ShipClass.YAMATO -> {
                    addFunnel3D(-11.5f, funnelBaseY, 4.4f, 3.2f, 13.8f, -5.2f, funnelBroken)
                }
                ShipClass.BISMARCK -> {
                    addFunnel3D(-10.0f, funnelBaseY, 4.2f, 3.1f, 13.2f, -0.9f, funnelBroken)
                }
                ShipClass.IOWA -> {
                    addFunnel3D(-14.5f, funnelBaseY, 2.4f, 1.9f, 11.0f, -3.4f, funnelBroken)
                    addFunnel3D(-4.5f, funnelBaseY, 2.4f, 1.9f, 12.2f, -3.4f, funnelBroken)
                }
                ShipClass.KING_GEORGE_V -> {
                    addFunnel3D(-14.5f, funnelBaseY, 2.6f, 2.2f, 11.4f, 0f, funnelBroken)
                    addFunnel3D(-5.0f, funnelBaseY, 2.6f, 2.2f, 11.8f, 0f, funnelBroken)
                }
                ShipClass.COUNTY_CRUISER -> {
                    addFunnel3D(-16.5f, funnelBaseY, 1.9f, 1.6f, 10.6f, -2.6f, funnelBroken)
                    addFunnel3D(-9.5f, funnelBaseY, 1.9f, 1.6f, 11.2f, -2.6f, funnelBroken)
                    addFunnel3D(-2.5f, funnelBaseY, 1.9f, 1.6f, 11.6f, -2.6f, funnelBroken)
                }
                ShipClass.HEAVY_CRUISER -> {
                    addFunnel3D(-13.5f, funnelBaseY, 2.3f, 1.9f, 10.8f, -2.5f, funnelBroken)
                    addFunnel3D(-5.0f, funnelBaseY, 2.3f, 1.9f, 11.5f, -2.5f, funnelBroken)
                }
                ShipClass.SCHARNHORST -> {
                    addFunnel3D(-8.5f, funnelBaseY, 3.6f, 2.5f, 11.2f, -2.2f, funnelBroken)
                }
                ShipClass.TAKAO -> {
                    addFunnel3D(-7.5f, funnelBaseY, 3.0f, 2.2f, 11.4f, -4.2f, funnelBroken)
                    addFunnel3D(-15.5f, funnelBaseY, 1.9f, 1.6f, 9.6f, -2.4f, funnelBroken)
                }
                ShipClass.FLETCHER_DESTROYER -> {
                    addFunnel3D(-11.5f, funnelBaseY, 1.7f, 1.5f, 8.6f, -1.6f, funnelBroken)
                    addFunnel3D(-3.5f, funnelBaseY, 1.7f, 1.5f, 9.2f, -1.6f, funnelBroken)
                }
                ShipClass.KAGERO_DESTROYER -> {
                    addFunnel3D(-4.5f, funnelBaseY, 2.3f, 1.7f, 9.2f, -3.2f, funnelBroken)
                    addFunnel3D(-13.0f, funnelBaseY, 1.5f, 1.3f, 7.6f, -2.6f, funnelBroken)
                }
                ShipClass.Z_DESTROYER -> {
                    addFunnel3D(-4.0f, funnelBaseY, 2.1f, 1.7f, 9.8f, -1.8f, funnelBroken)
                    addFunnel3D(-12.0f, funnelBaseY, 1.8f, 1.5f, 8.2f, -1.6f, funnelBroken)
                }
                ShipClass.FRIGATE -> {
                    addFunnel3D(-6.5f, funnelBaseY, 2.0f, 1.7f, 9.6f, 0f, funnelBroken)
                }
                ShipClass.CORVETTE -> {
                    addFunnel3D(-4.5f, funnelBaseY, 2.6f, 2.1f, 9.2f, -0.4f, funnelBroken)
                }
            }

            // Class-Authentic 3D Bridge Tower / Pagoda / Queen Anne's Mansion / Castle / Wheelhouse
            val bx = when (ship.shipClass) {
                ShipClass.COUNTY_CRUISER -> 6.0f
                ShipClass.TAKAO -> 3.0f
                ShipClass.IOWA -> 5.5f
                ShipClass.KING_GEORGE_V -> 4.5f
                ShipClass.SCHARNHORST -> 5.0f
                ShipClass.Z_DESTROYER, ShipClass.KAGERO_DESTROYER -> 6.0f
                ShipClass.CORVETTE -> 3.0f
                else -> if (isCapital) 3.5f else if (isCruiser) 4.0f else 4.8f
            }
            if (bridgeBroken) {
                addBox3D(bx, funnelBaseY, 0f, 5.2f, 4.0f, maxBeam * 0.48f, moltenCore, forceFill = hullVoid, topRim = moltenCore)
            } else {
                when (ship.shipClass) {
                    ShipClass.YAMATO -> {
                        addBox3D(bx, funnelBaseY, 0f, 6.4f, 6.2f, maxBeam * 0.56f, rimMid, winY = funnelBaseY - 4.4f)
                        addBox3D(bx + 0.5f, funnelBaseY - 6.2f, 0f, 5.0f, 5.4f, maxBeam * 0.66f, rimMid, winY = funnelBaseY - 9.6f)
                        addBox3D(bx + 0.6f, funnelBaseY - 11.6f, 0f, 3.6f, 4.8f, maxBeam * 0.42f, rimBright)
                        addBox3D(bx + 0.7f, funnelBaseY - 16.4f, 0f, 2.2f, 3.2f, maxBeam * 0.28f, rimBright)
                        addMast3D(bx + 0.7f, funnelBaseY - 19.2f, funnelBaseY - 25.5f, 6.2f)
                    }
                    ShipClass.BISMARCK -> {
                        addBox3D(bx, funnelBaseY, 0f, 6.4f, 6.0f, maxBeam * 0.58f, rimMid, winY = funnelBaseY - 4.0f)
                        addBox3D(bx + 1.0f, funnelBaseY - 4.5f, 0f, 2.5f, 2.4f, maxBeam * 0.90f, rimBright)
                        addBox3D(bx + 0.5f, funnelBaseY - 6.0f, 0f, 3.8f, 5.4f, maxBeam * 0.42f, rimBright)
                        addMast3D(bx + 0.4f, funnelBaseY - 11.2f, funnelBaseY - 21.5f, 5.0f)
                    }
                    ShipClass.IOWA -> {
                        addBox3D(bx, funnelBaseY, 0f, 5.0f, 5.4f, maxBeam * 0.50f, rimMid, winY = funnelBaseY - 3.6f)
                        addFunnel3D(bx + 0.8f, funnelBaseY - 5.4f, 2.8f, 2.6f, 6.8f, 0f, damaged = false)
                        addMast3D(bx + 0.8f, funnelBaseY - 12.0f, funnelBaseY - 22.0f, 4.2f)
                    }
                    ShipClass.KING_GEORGE_V -> {
                        addBox3D(bx, funnelBaseY, 0f, 7.6f, 8.6f, maxBeam * 0.66f, rimMid, winY = funnelBaseY - 5.2f)
                        addBox3D(bx - 1.0f, funnelBaseY - 8.6f, 0f, 4.4f, 2.8f, maxBeam * 0.44f, rimBright)
                        addMast3D(bx - 2.0f, funnelBaseY - 11.0f, funnelBaseY - 19.5f, 4.6f)
                    }
                    ShipClass.SCHARNHORST -> {
                        addBox3D(bx, funnelBaseY, 0f, 4.6f, 6.2f, maxBeam * 0.54f, rimMid, winY = funnelBaseY - 3.8f)
                        addBox3D(bx + 0.6f, funnelBaseY - 6.2f, 0f, 2.8f, 4.6f, maxBeam * 0.40f, rimBright)
                        addMast3D(bx + 0.5f, funnelBaseY - 10.5f, funnelBaseY - 19.0f, 4.0f)
                    }
                    ShipClass.TAKAO -> {
                        addBox3D(bx, funnelBaseY, 0f, 6.4f, 6.4f, maxBeam * 0.64f, rimMid, winY = funnelBaseY - 4.2f)
                        addBox3D(bx + 0.4f, funnelBaseY - 6.4f, 0f, 4.8f, 5.2f, maxBeam * 0.54f, rimMid, winY = funnelBaseY - 9.2f)
                        addBox3D(bx + 0.6f, funnelBaseY - 11.6f, 0f, 3.0f, 3.8f, maxBeam * 0.36f, rimBright)
                        addMast3D(bx + 0.5f, funnelBaseY - 15.0f, funnelBaseY - 21.5f, 4.4f)
                    }
                    ShipClass.COUNTY_CRUISER -> {
                        addBox3D(bx, funnelBaseY, 0f, 4.6f, 6.8f, maxBeam * 0.60f, rimMid, winY = funnelBaseY - 4.6f)
                        addMast3D(bx - 0.8f, funnelBaseY - 6.8f, funnelBaseY - 17.0f, 3.8f)
                    }
                    ShipClass.HEAVY_CRUISER -> {
                        addBox3D(bx, funnelBaseY, 0f, 4.8f, 4.6f, maxBeam * 0.52f, rimMid, winY = funnelBaseY - 3.2f)
                        addBox3D(bx + 0.5f, funnelBaseY - 4.6f, 0f, 2.6f, 3.4f, maxBeam * 0.38f, rimBright)
                        addMast3D(bx + 0.5f, funnelBaseY - 8.0f, funnelBaseY - 16.5f, 3.5f)
                    }
                    ShipClass.KAGERO_DESTROYER -> {
                        addBox3D(bx, funnelBaseY, 0f, 3.8f, 5.4f, maxBeam * 0.56f, rimMid, winY = funnelBaseY - 3.4f)
                        addMast3D(bx - 0.6f, funnelBaseY - 5.2f, funnelBaseY - 14.5f, 3.0f)
                    }
                    ShipClass.Z_DESTROYER -> {
                        addBox3D(bx, funnelBaseY, 0f, 4.8f, 4.8f, maxBeam * 0.62f, rimMid, winY = funnelBaseY - 3.0f)
                        addMast3D(bx, funnelBaseY - 4.8f, funnelBaseY - 14.0f, 3.4f)
                    }
                    ShipClass.FRIGATE -> {
                        addBox3D(bx, funnelBaseY, 0f, 3.6f, 4.6f, maxBeam * 0.56f, rimMid, winY = funnelBaseY - 3.0f)
                        addMast3D(bx - 1.0f, funnelBaseY - 4.6f, funnelBaseY - 13.5f, 2.8f)
                    }
                    ShipClass.CORVETTE -> {
                        addBox3D(bx, funnelBaseY, 0f, 3.4f, 3.8f, maxBeam * 0.58f, rimMid, winY = funnelBaseY - 2.4f)
                        addMast3D(bx + 1.2f, funnelBaseY - 3.8f, funnelBaseY - 12.2f, 2.6f)
                    }
                    ShipClass.FLETCHER_DESTROYER -> {
                        addBox3D(bx, funnelBaseY, 0f, 4.2f, 4.0f, maxBeam * 0.58f, rimMid, winY = funnelBaseY - 2.6f)
                        addMast3D(bx, funnelBaseY - 4.0f, funnelBaseY - 13.0f, 3.2f)
                    }
                }
            }

            // Class-Authentic Rotating 3D Fore & Aft Main Batteries
            val foreRecoil = ship.cannonRecoil * 2.8f
            val aftRecoil = maxOf(ship.cannonRecoil * 2.0f, ship.mortarRecoil * 2.4f)
            when (ship.shipClass) {
                ShipClass.BISMARCK -> {
                    addTurret3D(20f, dY, 3.8f, ship.foreTurretYaw, ship.foreTurretElevation, foreRecoil, 2, cap = true, broken = foreBroken)
                    addTurret3D(32f, dY - 0.5f, 1.6f, ship.foreTurretYaw, ship.foreTurretElevation, foreRecoil, 2, cap = true, broken = foreBroken)
                    addTurret3D(-23f, dY, 3.4f, ship.aftTurretYaw, ship.aftTurretElevation, aftRecoil, 2, cap = true, broken = aftBroken)
                    addTurret3D(-34f, dY, 1.4f, ship.aftTurretYaw, ship.aftTurretElevation, aftRecoil, 2, cap = true, broken = aftBroken)
                }
                ShipClass.YAMATO -> {
                    addTurret3D(21f, dY, 4.0f, ship.foreTurretYaw, ship.foreTurretElevation, foreRecoil, 3, cap = true, broken = foreBroken)
                    addTurret3D(34f, dY - 0.5f, 1.8f, ship.foreTurretYaw, ship.foreTurretElevation, foreRecoil, 3, cap = true, broken = foreBroken)
                    addTurret3D(-28f, dY, 2.6f, ship.aftTurretYaw, ship.aftTurretElevation, aftRecoil, 3, cap = true, broken = aftBroken)
                }
                ShipClass.IOWA -> {
                    addTurret3D(21f, dY, 3.8f, ship.foreTurretYaw, ship.foreTurretElevation, foreRecoil, 3, cap = true, broken = foreBroken)
                    addTurret3D(33f, dY - 0.6f, 1.6f, ship.foreTurretYaw, ship.foreTurretElevation, foreRecoil, 3, cap = true, broken = foreBroken)
                    addTurret3D(-28f, dY, 2.4f, ship.aftTurretYaw, ship.aftTurretElevation, aftRecoil, 3, cap = true, broken = aftBroken)
                }
                ShipClass.KING_GEORGE_V -> {
                    addTurret3D(20f, dY, 4.0f, ship.foreTurretYaw, ship.foreTurretElevation, foreRecoil, 2, cap = true, broken = foreBroken)
                    addTurret3D(32f, dY - 0.3f, 1.5f, ship.foreTurretYaw, ship.foreTurretElevation, foreRecoil, 3, cap = true, broken = foreBroken)
                    addTurret3D(-28f, dY, 2.2f, ship.aftTurretYaw, ship.aftTurretElevation, aftRecoil, 3, cap = true, broken = aftBroken)
                }
                ShipClass.SCHARNHORST -> {
                    addTurret3D(18f, dY, 3.0f, ship.foreTurretYaw, ship.foreTurretElevation, foreRecoil, 3, cap = true, broken = foreBroken)
                    addTurret3D(29f, dY - 0.5f, 1.3f, ship.foreTurretYaw, ship.foreTurretElevation, foreRecoil, 3, cap = true, broken = foreBroken)
                    addTurret3D(-27f, dY, 1.9f, ship.aftTurretYaw, ship.aftTurretElevation, aftRecoil, 3, cap = true, broken = aftBroken)
                }
                ShipClass.TAKAO -> {
                    addTurret3D(14f, dY, 3.2f, ship.foreTurretYaw, ship.foreTurretElevation, foreRecoil, 2, cap = true, broken = foreBroken)
                    addTurret3D(22f, dY - 0.2f, 1.8f, ship.foreTurretYaw, ship.foreTurretElevation, foreRecoil, 2, cap = true, broken = foreBroken)
                    addTurret3D(30f, dY - 0.4f, 0.8f, ship.foreTurretYaw, ship.foreTurretElevation, foreRecoil, 2, cap = true, broken = foreBroken)
                    addTurret3D(-27f, dY, 1.6f, ship.aftTurretYaw, ship.aftTurretElevation, aftRecoil, 2, cap = true, broken = aftBroken)
                }
                ShipClass.COUNTY_CRUISER -> {
                    addTurret3D(18f, dY, 2.8f, ship.foreTurretYaw, ship.foreTurretElevation, foreRecoil, 2, cap = true, broken = foreBroken)
                    addTurret3D(28f, dY - 0.2f, 1.2f, ship.foreTurretYaw, ship.foreTurretElevation, foreRecoil, 2, cap = true, broken = foreBroken)
                    addTurret3D(-24f, dY, 2.4f, ship.aftTurretYaw, ship.aftTurretElevation, aftRecoil, 2, cap = true, broken = aftBroken)
                    addTurret3D(-33f, dY, 1.0f, ship.aftTurretYaw, ship.aftTurretElevation, aftRecoil, 2, cap = true, broken = aftBroken)
                }
                ShipClass.HEAVY_CRUISER -> {
                    addTurret3D(17f, dY, 2.8f, ship.foreTurretYaw, ship.foreTurretElevation, foreRecoil, 3, cap = true, broken = foreBroken)
                    addTurret3D(27f, dY - 0.4f, 1.2f, ship.foreTurretYaw, ship.foreTurretElevation, foreRecoil, 3, cap = true, broken = foreBroken)
                    addTurret3D(-25f, dY, 1.8f, ship.aftTurretYaw, ship.aftTurretElevation, aftRecoil, 3, cap = true, broken = aftBroken)
                }
                ShipClass.FLETCHER_DESTROYER -> {
                    addTurret3D(13f, dY, 2.4f, ship.foreTurretYaw, ship.foreTurretElevation, foreRecoil, 1, cap = false, broken = foreBroken)
                    addTurret3D(21f, dY, 1.0f, ship.foreTurretYaw, ship.foreTurretElevation, foreRecoil, 1, cap = false, broken = foreBroken)
                    addTurret3D(-21f, dY, 1.2f, ship.aftTurretYaw, ship.aftTurretElevation, aftRecoil, 1, cap = false, broken = aftBroken)
                }
                ShipClass.KAGERO_DESTROYER -> {
                    addTurret3D(19f, dY, 1.4f, ship.foreTurretYaw, ship.foreTurretElevation, foreRecoil, 2, cap = false, broken = foreBroken)
                    addTurret3D(-17f, dY, 2.5f, ship.aftTurretYaw, ship.aftTurretElevation, aftRecoil, 2, cap = false, broken = aftBroken)
                    addTurret3D(-25f, dY, 1.0f, ship.aftTurretYaw, ship.aftTurretElevation, aftRecoil, 2, cap = false, broken = aftBroken)
                }
                ShipClass.Z_DESTROYER -> {
                    addTurret3D(19f, dY, 1.6f, ship.foreTurretYaw, ship.foreTurretElevation, foreRecoil, 2, cap = false, broken = foreBroken)
                    addTurret3D(-22f, dY, 1.1f, ship.aftTurretYaw, ship.aftTurretElevation, aftRecoil, 1, cap = false, broken = aftBroken)
                }
                ShipClass.FRIGATE -> {
                    addTurret3D(17f, dY, 1.5f, ship.foreTurretYaw, ship.foreTurretElevation, foreRecoil, 1, cap = false, broken = foreBroken)
                    addTurret3D(-19f, dY, 1.0f, ship.aftTurretYaw, ship.aftTurretElevation, aftRecoil, 1, cap = false, broken = aftBroken)
                }
                ShipClass.CORVETTE -> {
                    addTurret3D(14f, dY, 2.8f, ship.foreTurretYaw, ship.foreTurretElevation, foreRecoil, 1, cap = false, broken = foreBroken)
                }
            }

            parts.sortBy { it.depth }
            for (p in parts) p.draw()

            // 3. Layered Flickering HDR Deck Fire Plumes & Rising Ember Sparks (3D-glued to hull!)
            fun drawOledFire(fx: Float, fy: Float, phase: Float) {
                val base = pt3(fx, fy, 0f)
                val flick = sin(timeSec * 14f + phase * 3.1f)
                val h = (6.5f + flick * 2.1f) * scale * px
                val w = (3.6f + flick * 0.6f) * scale * px
                // Soft ambient ember glow on surrounding steel
                val glowR = (h * 1.45f).coerceAtLeast(1f)
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to PixelArtPalette.fireOrange.copy(alpha = 0.42f),
                        0.55f to PixelArtPalette.fireCrimson.copy(alpha = 0.16f),
                        1f to Color.Transparent,
                        center = Offset(base.x, base.y - h * 0.35f),
                        radius = glowR
                    ),
                    radius = glowR,
                    center = Offset(base.x, base.y - h * 0.35f)
                )
                // Multi-tongue tapered flame silhouette
                val sway = cos(timeSec * 10f + phase * 2f) * w * 0.42f
                val outerFlame = Path().apply {
                    moveTo(base.x - w, base.y)
                    quadraticTo(base.x - w * 0.6f, base.y - h * 0.55f, base.x + sway, base.y - h)
                    quadraticTo(base.x + w * 0.7f, base.y - h * 0.55f, base.x + w, base.y)
                    close()
                }
                drawPath(outerFlame, color = PixelArtPalette.fireCrimson.copy(alpha = 0.90f))
                val innerFlame = Path().apply {
                    moveTo(base.x - w * 0.58f, base.y)
                    quadraticTo(base.x - w * 0.25f, base.y - h * 0.42f, base.x + sway * 0.6f, base.y - h * 0.72f)
                    quadraticTo(base.x + w * 0.35f, base.y - h * 0.42f, base.x + w * 0.58f, base.y)
                    close()
                }
                drawPath(innerFlame, color = PixelArtPalette.fireYellow.copy(alpha = 0.95f))
                drawCircle(Color.White, radius = (w * 0.28f).coerceAtLeast(1f), center = Offset(base.x, base.y - h * 0.22f))
                // Rising spark embers
                for (ei in 0 until 2) {
                    val et = ((timeSec * 1.8f + phase + ei * 0.52f) % 1f)
                    val ex = base.x + sin(timeSec * 7f + ei * 3f + phase) * w * 1.3f
                    val ey = base.y - h * (0.4f + et * 1.9f)
                    drawCircle(PixelArtPalette.fireOrange.copy(alpha = (1f - et) * 0.9f), radius = (0.9f * px).coerceAtLeast(0.9f), center = Offset(ex, ey))
                }
            }
            if (bridgeBroken) drawOledFire(bx, funnelBaseY - 2f, 0.3f)
            if (funnelBroken) drawOledFire(-12.5f, funnelBaseY - 2f, 1.4f)
            if (foreBroken) drawOledFire(22f, dY - 1f, 2.5f)
            if (aftBroken) drawOledFire(-28f, dY - 1f, 3.6f)
            for (fire in ship.fires) drawOledFire(fire.offsetX, fire.offsetY, fire.phase)
        }
    }

    fun DrawScope.drawSculptedAircraft(plane: Aircraft, px: Float, rimColor: Color) {
        val dir = if (plane.vx >= 0f) 1f else -1f
        val cx = plane.x * px
        val cy = plane.y * px
        val len = when (plane.kind) {
            AircraftKind.HEAVY_BOMBER -> 12.0f * px
            AircraftKind.TORPEDO_BOMBER -> 9.0f * px
            AircraftKind.DIVE_BOMBER -> 8.0f * px
            AircraftKind.FIGHTER -> 6.2f * px
        }
        val dyPitch = len * plane.pitchAngle * 0.85f
        val tail = Offset(cx - dir * len, cy - dyPitch)
        val nose = Offset(cx + dir * len, cy + dyPitch)
        val tailTip = Offset(tail.x - dir * 1.9f * px, tail.y - 3.6f * px)
        val belly = Offset(cx + dir * (len * 0.14f), cy + 1.8f * px)
        val wingBack = Offset(cx - dir * (len * 0.25f), cy - 0.8f * px)
        val wingTipFar = Offset(cx - dir * (len * 0.45f), cy - 3.1f * px)
        val wingTipNear = Offset(cx + dir * (len * 0.08f), cy + 3.0f * px)

        // Far swept wing behind fuselage
        val farWing = Path().apply {
            moveTo(Offset(cx + dir * (len * 0.22f), cy - 0.4f * px).x, Offset(cx + dir * (len * 0.22f), cy - 0.4f * px).y)
            lineTo(wingTipFar.x, wingTipFar.y)
            lineTo(wingBack.x, wingBack.y)
            close()
        }
        drawPath(farWing, color = hullDark)
        drawPath(farWing, color = rimColor.copy(alpha = 0.6f), style = Stroke(width = (1.0f * px).coerceAtLeast(1f)))

        // Sculpted fuselage
        val bodyPath = Path().apply {
            moveTo(nose.x, nose.y)
            lineTo(belly.x, belly.y)
            lineTo(tail.x, tail.y)
            lineTo(tailTip.x, tailTip.y)
            lineTo(tail.x + dir * 2.5f * px, tail.y - 0.9f * px)
            close()
        }
        drawPath(bodyPath, color = hullVoid)
        drawPath(bodyPath, color = rimColor, style = Stroke(width = (1.35f * px).coerceAtLeast(1.25f), join = StrokeJoin.Round))

        // Near wing
        val nearWing = Path().apply {
            moveTo(Offset(cx + dir * (len * 0.18f), cy + 0.5f * px).x, Offset(cx + dir * (len * 0.18f), cy + 0.5f * px).y)
            lineTo(wingTipNear.x, wingTipNear.y)
            lineTo(Offset(cx - dir * (len * 0.28f), cy + 0.9f * px).x, Offset(cx - dir * (len * 0.28f), cy + 0.9f * px).y)
            close()
        }
        drawPath(nearWing, color = hullMid)
        drawPath(nearWing, color = rimColor, style = Stroke(width = (1.1f * px).coerceAtLeast(1.0f)))

        // Glowing canopy glint + spinning prop arc
        drawLine(Color.White.copy(alpha = 0.88f), Offset(cx + dir * (len * 0.1f), cy - 0.9f * px), Offset(cx + dir * (len * 0.45f), cy + dyPitch * 0.3f - 0.7f * px), strokeWidth = (1.2f * px).coerceAtLeast(1.1f))
        drawLine(Color.White.copy(alpha = 0.55f), Offset(nose.x + dir * 0.6f * px, nose.y - 2.6f * px), Offset(nose.x + dir * 0.6f * px, nose.y + 2.6f * px), strokeWidth = (1.0f * px).coerceAtLeast(1.0f))

        if (plane.kind == AircraftKind.TORPEDO_BOMBER && plane.payloadRemaining > 0) {
            drawLine(Color.White.copy(alpha = 0.88f), Offset(cx - dir * 3f * px, cy + 2.8f * px), Offset(cx + dir * 4f * px, cy + 2.8f * px), strokeWidth = (1.5f * px).coerceAtLeast(1.4f))
        } else if (plane.kind == AircraftKind.DIVE_BOMBER && plane.payloadRemaining > 0) {
            drawCircle(Color(0xFFFF6830), radius = (1.5f * px).coerceAtLeast(1.4f), center = Offset(cx, cy + 2.8f * px))
        }
    }
}
