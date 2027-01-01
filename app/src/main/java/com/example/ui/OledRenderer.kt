package com.example.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import com.example.battle.BattleSnapshot
import com.example.battle.ExplosionBurst
import com.example.battle.HardpointType
import com.example.battle.MunitionKind
import com.example.battle.ShipPhase
import com.example.battle.Side
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Dedicated True-Black OLED Renderer.
 * Leaves sky & deep ocean at pure #000000 (OLED pixels completely off) while rendering
 * razor-sharp rim-lit battleship silhouettes, glowing molten destroyed hardpoints,
 * minimalist bioluminescent ocean contour lines, and luminous HDR tracers & bursts.
 */
object OledRenderer {

    private val pureBlack = Color(0xFF000000)
    private val leftRimCyan = Color(0xFF52D1FF)
    private val rightRimAmber = Color(0xFFFF8C42)
    private val hullSteelEdge = Color(0xFF22364E)
    private val oledWaveDim = Color(0xFF0E2A40)
    private val oledWaveBright = Color(0xFF2E7EA6)
    private val oledLightning = Color(0xFFB8E8FF)

    fun DrawScope.render(snap: BattleSnapshot) {
        if (size.width <= 1f || size.height <= 1f) return
        val worldW = snap.worldWidth.coerceAtLeast(240f)
        val px = size.width / worldW
        val gridW = worldW.toInt() + 1
        val gridH = (size.height / px).toInt() + 1
        val horizon = snap.horizonY.toInt()

        // 1. Pure #000000 OLED True-Black Void Background (covers full viewport beneath pixel-shift)
        drawRect(color = pureBlack, topLeft = Offset.Zero, size = size)

        // Imperceptible slow Lissajous OLED pixel shift (±3.5 world units) to prevent long-session burn-in
        val shiftX = sin(snap.timeSec * 0.031f) * 3.5f * px
        val shiftY = cos(snap.timeSec * 0.023f) * 2.5f * px

        translate(left = shiftX, top = shiftY) {
        // Subtle lightning flash illumination only during peak bolt strike
        if (snap.lightningFlash > 0.38f) {
            drawRect(
                color = oledLightning.copy(alpha = (snap.lightningFlash - 0.38f) * 0.22f),
                topLeft = Offset(-shiftX, -shiftY),
                size = Size(size.width, (snap.horizonY * px + shiftY).coerceAtLeast(0f))
            )
            drawOledLightning(snap.lightningBoltX, snap.horizonY, px, snap.timeSec)
        }

        // 2. Minimal crisp OLED stars, horizon line, searchlights & star-shell flares
        for (i in 0 until 24) {
            val sx = ((i * 73 + 21) % gridW) * px
            val sy = (((i * 37 + 9) % (horizon - 16).coerceAtLeast(16)) + 4) * px
            val twinkle = 0.25f + 0.55f * ((sin(snap.timeSec * 2.2f + i) + 1f) * 0.5f)
            drawRect(
                color = Color(0xFFA8D8FF).copy(alpha = twinkle),
                topLeft = Offset(sx, sy),
                size = Size(px.coerceAtLeast(1.5f), px.coerceAtLeast(1.5f))
            )
        }
        drawOledSearchlights(snap, px)
        for (f in snap.starShells) {
            val center = Offset(f.x * px, f.y * px)
            if (f.deployed) {
                val rem = (1f - f.age / f.duration).coerceIn(0.1f, 1f)
                val flareR = (32f * px).coerceAtLeast(1f)
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to Color.White.copy(alpha = rem * 0.9f),
                        0.28f to Color(0xFFFFD878).copy(alpha = rem * 0.38f),
                        1f to Color.Transparent,
                        center = center,
                        radius = flareR
                    ),
                    radius = flareR,
                    center = center
                )
                drawLine(Color(0xAA88B8D8), Offset((f.x - 3f) * px, (f.y - 5f) * px), Offset((f.x + 3f) * px, (f.y - 5f) * px), strokeWidth = 1.4f * px)
                drawCircle(Color.White.copy(alpha = rem), radius = 2.1f * px, center = center)
            } else {
                drawCircle(PixelArtPalette.fireYellow, radius = 1.6f * px, center = center)
            }
        }
        drawLine(
            color = oledWaveDim,
            start = Offset(-shiftX, snap.horizonY * px),
            end = Offset(size.width - shiftX, snap.horizonY * px),
            strokeWidth = px.coerceAtLeast(1f)
        )

        // 3. Minimalist Luminous Ocean Contour Lines on Pure Black Water + Reflections
        drawOledOcean(gridW, gridH, horizon, px, snap)

        // 3b. Floating Wreckage & Oil Sheen Contours
        for (w in snap.wreckage) {
            val alpha = (1f - (w.age / w.duration) * 0.85f).coerceIn(0.08f, 1f)
            val wy = (w.waterlineY + sin(w.bobPhase) * 0.8f) * px
            val x1 = (w.x - w.width * 0.5f) * px
            val x2 = (w.x + w.width * 0.5f) * px
            if (w.isOilSlick) {
                drawLine(oledWaveBright.copy(alpha = alpha * 0.35f), Offset(x1, wy), Offset(x2, wy), strokeWidth = (1.5f * px).coerceAtLeast(1.2f))
            } else {
                drawLine(hullSteelEdge.copy(alpha = alpha * 0.9f), Offset(x1, wy), Offset(x2, wy), strokeWidth = (2.0f * px).coerceAtLeast(1.8f))
                if (w.burning) {
                    drawCircle(PixelArtPalette.fireOrange.copy(alpha = alpha * 0.9f), radius = (1.8f * px).coerceAtLeast(1.6f), center = Offset(w.x * px, wy - 1.5f * px))
                }
            }
        }

        // 4. Sculpted Rim-Lit Tactical Vector Aircraft
        for (plane in snap.aircraft) {
            val rim = if (plane.owner == Side.LEFT) leftRimCyan else rightRimAmber
            with(OledShipVector) { drawSculptedAircraft(plane, px, rim) }
        }

        // 5. Subtle Dark-Ember Smoke Wisps (very low alpha to keep OLED dark)
        for (s in snap.smoke) {
            if (!s.dark) continue
            val prog = (s.age / s.duration).coerceIn(0f, 1f)
            val alpha = ((1f - prog) * 0.24f).coerceIn(0f, 0.28f)
            val rad = s.size * (0.7f + prog * 0.9f) * px
            drawCircle(
                color = Color(0xFF283444).copy(alpha = alpha),
                radius = rad.coerceAtLeast(1.5f),
                center = Offset(s.x * px, s.y * px)
            )
        }

        // 6. Dedicated Sculpted True-Black Tactical Vector Warships
        val sortedShips = snap.ships.sortedBy { it.waterlineOffsetY }
        for (ship in sortedShips) {
            val rim = if (ship.side == Side.LEFT) leftRimCyan else rightRimAmber
            with(OledShipVector) { drawSculptedWarship(ship, snap.horizonY, snap.timeSec, px, rim) }
        }

        // 7. Directional HDR Muzzle Blast Cones & Anamorphic Glint
        for (m in snap.muzzleFlashes) {
            val t = (m.age / m.duration).coerceIn(0f, 1f)
            val fade = (1f - t).coerceIn(0f, 1f)
            val center = Offset(m.x * px, m.y * px)
            val coneLen = m.size * (2.6f - t * 0.9f) * px
            val coneHalf = m.size * (0.95f + t * 0.55f) * px
            val tip = Offset(center.x + m.dirX * coneLen, center.y)
            val conePath = Path().apply {
                moveTo(center.x, center.y)
                lineTo(tip.x - m.dirX * coneLen * 0.25f, center.y - coneHalf)
                lineTo(tip.x, center.y)
                lineTo(tip.x - m.dirX * coneLen * 0.25f, center.y + coneHalf)
                close()
            }
            drawPath(
                path = conePath,
                brush = Brush.linearGradient(
                    0f to Color.White.copy(alpha = fade),
                    0.35f to PixelArtPalette.fireYellow.copy(alpha = fade * 0.88f),
                    1f to PixelArtPalette.fireOrange.copy(alpha = 0f),
                    start = center,
                    end = tip
                )
            )
            // Soft outer halo + sharp horizontal glint
            val haloR = (m.size * (1.7f + t * 0.8f) * px).coerceAtLeast(3f)
            drawCircle(
                brush = Brush.radialGradient(
                    0f to Color.White.copy(alpha = fade * 0.95f),
                    0.35f to PixelArtPalette.fireYellow.copy(alpha = fade * 0.55f),
                    1f to Color.Transparent,
                    center = center,
                    radius = haloR
                ),
                radius = haloR,
                center = center
            )
            drawLine(
                color = Color.White.copy(alpha = fade * 0.6f),
                start = Offset(center.x - haloR * 1.4f, center.y),
                end = Offset(center.x + haloR * 1.4f, center.y),
                strokeWidth = (1.1f * px).coerceAtLeast(1f)
            )
        }

        // 8. Luminous Glowing Ordnance Tracers & Torpedo Tracks
        for (p in snap.projectiles) {
            val start = Offset(p.prevX * px, p.prevY * px)
            val end = Offset(p.x * px, p.y * px)
            val tailStart = Offset((p.x - p.vx * 0.14f) * px, (p.y - p.vy * 0.14f) * px)
            when (p.kind) {
                MunitionKind.AP_SHELL -> {
                    drawLine(PixelArtPalette.fireYellow.copy(alpha = 0.38f), tailStart, end, strokeWidth = (3.6f * px).coerceAtLeast(3.2f))
                    drawLine(PixelArtPalette.fireYellow, start, end, strokeWidth = (1.7f * px).coerceAtLeast(1.8f))
                    drawCircle(Color.White, radius = (1.4f * px).coerceAtLeast(1.5f), center = end)
                }
                MunitionKind.HE_SALVO -> {
                    drawLine(PixelArtPalette.fireCrimson.copy(alpha = 0.45f), tailStart, end, strokeWidth = (3.2f * px).coerceAtLeast(2.8f))
                    drawLine(PixelArtPalette.fireOrange, start, end, strokeWidth = (1.5f * px).coerceAtLeast(1.6f))
                }
                MunitionKind.TORPEDO -> {
                    val dir = if (p.vx >= 0f) 1f else -1f
                    val wakeStart = Offset((p.x - dir * 18f) * px, p.y * px)
                    drawLine(leftRimCyan.copy(alpha = 0.40f), wakeStart, end, strokeWidth = (3.2f * px).coerceAtLeast(2.8f))
                    drawLine(Color.White.copy(alpha = 0.85f), Offset((p.x - dir * 6f) * px, p.y * px), end, strokeWidth = (1.4f * px).coerceAtLeast(1.5f))
                }
                MunitionKind.ROCKET -> {
                    drawLine(Color(0xFF60E0FF).copy(alpha = 0.42f), tailStart, end, strokeWidth = (4.0f * px).coerceAtLeast(3.5f))
                    drawLine(Color.White, start, end, strokeWidth = (1.8f * px).coerceAtLeast(2f))
                }
                MunitionKind.MORTAR -> {
                    drawLine(Color(0xFFFF9030).copy(alpha = 0.40f), tailStart, end, strokeWidth = (2.6f * px).coerceAtLeast(2.2f))
                    drawCircle(PixelArtPalette.fireYellow, radius = (1.8f * px).coerceAtLeast(2f), center = end)
                }
                MunitionKind.BOMB -> {
                    drawLine(Color(0xFFFF6830), Offset(p.x * px, (p.y - 3f) * px), Offset(p.x * px, (p.y + 2f) * px), strokeWidth = (2.0f * px).coerceAtLeast(2f))
                    drawCircle(PixelArtPalette.fireYellow, radius = (1.3f * px).coerceAtLeast(1.5f), center = Offset(p.x * px, (p.y + 2f) * px))
                }
                MunitionKind.AA_FLAK -> {
                    drawLine(Color(0xFF90F0FF), start, end, strokeWidth = (1.2f * px).coerceAtLeast(1.4f))
                }
                MunitionKind.AIR_TRACER -> {
                    drawLine(PixelArtPalette.fireYellow, start, end, strokeWidth = (1.3f * px).coerceAtLeast(1.4f))
                }
            }
        }

        // 9. Sculpted Parabolic Cyan Water Geysers & Spray Droplets
        for (w in snap.waterPlumes) {
            val t = (w.age / w.duration).coerceIn(0f, 1f)
            val rise = sin(t * PI.toFloat()).coerceAtLeast(0f)
            val h = w.maxHeight * rise * px
            val wx = w.x * px
            val wy = w.y * px
            val alpha = (1f - t * 0.68f).coerceIn(0f, 1f)
            val baseHalf = (w.maxHeight * (0.28f + t * 0.24f) * px).coerceAtLeast(3f)

            // Wide splashing base ellipse ring on pure black sea
            drawOval(
                color = leftRimCyan.copy(alpha = alpha * 0.48f),
                topLeft = Offset(wx - baseHalf * 1.45f, wy - baseHalf * 0.28f),
                size = Size(baseHalf * 2.9f, baseHalf * 0.56f),
                style = Stroke(width = (1.3f * px).coerceAtLeast(1.2f))
            )
            // Tapered flared water column crown (skip degenerate zero-height gradient on spawn frame)
            if (h > 0.5f) {
                val plumePath = Path().apply {
                    moveTo(wx - baseHalf * 0.68f, wy)
                    quadraticTo(wx - baseHalf * 0.28f, wy - h * 0.65f, wx - baseHalf * 0.52f, wy - h)
                    quadraticTo(wx, wy - h * 1.12f, wx + baseHalf * 0.52f, wy - h)
                    quadraticTo(wx + baseHalf * 0.28f, wy - h * 0.65f, wx + baseHalf * 0.68f, wy)
                    close()
                }
                drawPath(
                    path = plumePath,
                    brush = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = alpha * 0.78f),
                        0.45f to leftRimCyan.copy(alpha = alpha * 0.55f),
                        1f to oledWaveDim.copy(alpha = alpha * 0.25f),
                        startY = wy - h * 1.1f,
                        endY = wy
                    )
                )
            }
            // Arcing ballistic spray droplets
            val seed = w.x * 0.71f + w.y * 0.37f
            for (d in 0 until 7) {
                val side = if (d % 2 == 0) 1f else -1f
                val spread = (0.35f + (abs(sin(seed + d * 2.1f)) * 0.95f)) * side
                val dx = spread * baseHalf * (0.9f + t * 2.2f)
                val dy = h * (0.55f + abs(cos(seed + d * 1.3f)) * 0.72f) - t * t * h * 1.25f
                drawCircle(
                    color = Color.White.copy(alpha = alpha * 0.8f),
                    radius = ((0.95f + (d % 2) * 0.35f) * px).coerceAtLeast(1f),
                    center = Offset(wx + dx, wy - dy.coerceAtLeast(0f))
                )
            }
        }

        // 10. High-Contrast HDR Explosion Bursts & Crisp Shockwave Rings
        for (e in snap.explosions) {
            drawOledExplosion(e, px)
        }

        // 11. Subtle Sparse Neon-Blue Storm Rain
        if (snap.stormFactor > 0.45f) {
            val count = (snap.rain.size * ((snap.stormFactor - 0.4f) / 0.6f) * 0.65f).toInt().coerceIn(0, snap.rain.size)
            for (i in 0 until count) {
                val r = snap.rain[i]
                drawLine(
                    color = Color(0x4448A8E0),
                    start = Offset(r.x * px, r.y * px),
                    end = Offset((r.x - r.length * 0.3f) * px, (r.y + r.length) * px),
                    strokeWidth = (0.8f * px).coerceAtLeast(1f)
                )
            }
        }
        } // end OLED pixel-shift translate
    }

    private fun DrawScope.drawOledLightning(boltX: Float, horizonY: Float, px: Float, timeSec: Float) {
        var x = boltX
        var y = 0f
        val seed = (timeSec * 14f).toInt()
        while (y < horizonY - 4f) {
            val ny = (y + 10f + ((y.toInt() + seed) % 8)).coerceAtMost(horizonY)
            val nx = x + if (((y.toInt() + seed) % 2) == 0) 6f else -6f
            drawLine(oledLightning.copy(alpha = 0.35f), Offset(x * px, y * px), Offset(nx * px, ny * px), strokeWidth = 5f * px)
            drawLine(Color.White, Offset(x * px, y * px), Offset(nx * px, ny * px), strokeWidth = 1.6f * px)
            x = nx
            y = ny
        }
    }

    private fun DrawScope.drawOledOcean(gridW: Int, gridH: Int, horizon: Int, px: Float, snap: BattleSnapshot) {
        val seaH = (gridH - horizon).coerceAtLeast(24)
        val rows = 6
        for (b in 0 until rows) {
            val yBase = horizon + 5f + (seaH * b / rows)
            val dir = if (b % 2 == 0) 1f else -1f
            val speed = (0.68f + b * 0.22f) * (1f + snap.stormFactor * 0.42f)
            val amp = (1.1f + b * 0.28f) * (1f + snap.stormFactor * 0.65f)
            val segLen = 14 + b * 4
            var x = -segLen
            while (x < gridW + segLen) {
                val wave = sin(x * 0.048f + snap.timeSec * speed * dir + b * 1.9f)
                if (wave > 0.12f) {
                    val x0 = x * px
                    val x1 = (x + segLen * 0.42f) * px
                    val x2 = (x + segLen * 0.84f) * px
                    val y0 = (yBase + wave * amp) * px
                    val yPeak = (yBase + (wave - 0.52f) * amp * 1.45f) * px
                    val y2 = (yBase + sin((x + segLen * 0.84f) * 0.048f + snap.timeSec * speed * dir + b * 1.9f) * amp) * px
                    val wavePath = Path().apply {
                        moveTo(x0, y0)
                        quadraticTo(x1, yPeak, x2, y2)
                    }
                    val col = if (wave > 0.65f) oledWaveBright.copy(alpha = 0.88f) else oledWaveDim.copy(alpha = 0.72f)
                    drawPath(wavePath, color = col, style = Stroke(width = (1.05f * px).coerceAtLeast(1f)))
                }
                x += segLen
            }
        }

        // Crisp luminous reflections beneath star shells, ship fires, muzzle flashes & explosions on pure black water
        for (f in snap.starShells) {
            if (!f.deployed) continue
            val rem = (1f - f.age / f.duration).coerceIn(0.1f, 1f)
            val fx = f.x * px
            for (r in 0 until 8) {
                val ry = (horizon + 5 + r * 6) * px
                if (ry >= size.height) break
                val halfW = ((13 - r * 1.4f) * px).coerceAtLeast(2f)
                val wobble = sin(snap.timeSec * 6f + r) * 2.5f * px
                drawLine(
                    color = Color(0xFFFFDE88).copy(alpha = rem * 0.42f * (1f - r * 0.1f)),
                    start = Offset(fx - halfW + wobble, ry),
                    end = Offset(fx + halfW + wobble, ry),
                    strokeWidth = (1.2f * px).coerceAtLeast(1.1f)
                )
            }
        }
        for (ship in snap.ships) {
            if (ship.fires.isEmpty()) continue
            val shipWaterPx = (snap.horizonY + ship.waterlineOffsetY) * px
            val worldYaw = PixelShipSprites.worldYawOf(ship.side, ship.headingAngle)
            for (fire in ship.fires) {
                val fx = (ship.x + PixelShip3DBuilder.projectOffsetX(worldYaw, fire.offsetX * ship.effectiveScale)) * px
                for (r in 0 until 3) {
                    val ry = shipWaterPx + (4f + r * 3.5f) * px
                    if (ry >= size.height) break
                    val hw = (3.5f - r * 0.8f) * px
                    drawLine(
                        color = PixelArtPalette.fireOrange.copy(alpha = 0.55f - r * 0.15f),
                        start = Offset(fx - hw, ry),
                        end = Offset(fx + hw, ry),
                        strokeWidth = (1.1f * px).coerceAtLeast(1f)
                    )
                }
            }
        }
        for (e in snap.explosions) {
            if (e.isFlak) continue
            val t = (e.age / e.duration).coerceIn(0f, 1f)
            val fade = (1f - t) * 0.85f
            val ex = e.x * px
            val startY = maxOf(snap.horizonY + 4f, e.y + 3f)
            for (r in 0 until 6) {
                val ry = (startY + r * 6f) * px
                if (ry >= size.height) break
                val halfW = ((11 - r * 1.5f) * (1f - t * 0.45f) * px).coerceAtLeast(2f)
                val wobble = sin(snap.timeSec * 9f + r) * 2.5f * px
                drawLine(
                    color = PixelArtPalette.fireOrange.copy(alpha = fade * (1f - r * 0.14f)),
                    start = Offset(ex - halfW + wobble, ry),
                    end = Offset(ex + halfW + wobble, ry),
                    strokeWidth = (1.3f * px).coerceAtLeast(1.2f)
                )
            }
        }
    }

    private fun DrawScope.drawOledSearchlights(snap: BattleSnapshot, px: Float) {
        for (ship in snap.ships) {
            if (ship.phase != ShipPhase.FIGHTING || ship.isHardpointDestroyed(HardpointType.BRIDGE)) continue
            val dir = if (ship.side == Side.LEFT) 1f else -1f
            val worldYaw = PixelShipSprites.worldYawOf(ship.side, ship.headingAngle)
            val rim = if (ship.side == Side.LEFT) leftRimCyan else rightRimAmber
            val bxLocal = 3.5f * ship.effectiveScale
            val ox = (ship.x + PixelShip3DBuilder.projectOffsetX(worldYaw, bxLocal)) * px
            val oy = (snap.horizonY + ship.waterlineOffsetY + PixelShip3DBuilder.projectOffsetY(worldYaw, bxLocal, -21f * ship.effectiveScale, hiRes = true)) * px
            val len = 152f * px
            val spread = 0.085f
            val a1 = ship.searchlightAngle - spread
            val a2 = ship.searchlightAngle + spread
            val p1 = Offset(ox + cos(a1) * dir * len, oy + sin(a1) * len)
            val p2 = Offset(ox + cos(a2) * dir * len, oy + sin(a2) * len)
            val path = Path().apply {
                moveTo(ox, oy)
                lineTo(p1.x, p1.y)
                lineTo(p2.x, p2.y)
                close()
            }
            drawPath(
                path = path,
                brush = Brush.linearGradient(
                    colors = listOf(rim.copy(alpha = 0.16f), Color.Transparent),
                    start = Offset(ox, oy),
                    end = Offset((p1.x + p2.x) * 0.5f, (p1.y + p2.y) * 0.5f)
                )
            )
            drawCircle(Color.White.copy(alpha = 0.85f), radius = (1.3f * px).coerceAtLeast(1.2f), center = Offset(ox, oy))
        }
    }

    private fun DrawScope.drawOledExplosion(e: ExplosionBurst, px: Float) {
        val t = (e.age / e.duration).coerceIn(0f, 1f)
        val center = Offset(e.x * px, e.y * px)
        val baseRad = (e.maxRadius * px).coerceAtLeast(6f)
        val expand = (0.35f + 1.05f * sin(t * PI.toFloat() * 0.62f)).coerceAtLeast(0.25f)
        val rad = baseRad * expand
        val seed = e.x * 0.37f + e.y * 0.61f + e.maxRadius * 1.13f

        // Flak: irregular ember-cored shrapnel puff + brief spark fragments
        if (e.isFlak) {
            val alpha = (1f - t).coerceIn(0f, 1f)
            for (i in 0 until 5) {
                val a = seed + i * 1.26f
                val d = rad * (0.28f + 0.35f * abs(sin(seed + i * 2.3f)))
                val pos = Offset(center.x + cos(a) * d, center.y + sin(a) * d)
                val pr = rad * (0.28f + 0.12f * (i % 2))
                drawCircle(Color(0xFF1A1412).copy(alpha = alpha * 0.8f), radius = pr, center = pos)
                if (t < 0.45f) {
                    drawCircle(Color(0xFFFFA84A).copy(alpha = (1f - t * 2.2f) * 0.85f), radius = pr * 0.45f, center = pos)
                }
            }
            if (t < 0.55f) {
                for (s in 0 until 6) {
                    val a = seed * 1.7f + s * 1.05f
                    val r0 = rad * (0.35f + t * 0.9f)
                    val r1 = r0 + rad * (0.35f + 0.2f * (s % 2))
                    drawLine(
                        color = Color(0xFFFFD878).copy(alpha = (1f - t * 1.8f).coerceAtLeast(0f)),
                        start = Offset(center.x + cos(a) * r0, center.y + sin(a) * r0),
                        end = Offset(center.x + cos(a) * r1, center.y + sin(a) * r1),
                        strokeWidth = (1.1f * px).coerceAtLeast(1f)
                    )
                }
            }
            return
        }

        val alpha = (1f - t * t).coerceIn(0.04f, 1f)
        val cool = t.coerceIn(0f, 1f)

        // 1. Perspective horizontal shockwave ellipse hugging the sea plane
        val ringHalfW = rad * (1.25f + t * 1.65f)
        val ringHalfH = ringHalfW * 0.22f
        val ringColor = if (e.isMagazineBlast) Color.White else PixelArtPalette.fireOrange
        drawOval(
            color = ringColor.copy(alpha = ((1f - t) * 0.62f).coerceAtLeast(0f)),
            topLeft = Offset(center.x - ringHalfW, center.y + rad * 0.12f - ringHalfH),
            size = Size(ringHalfW * 2f, ringHalfH * 2f),
            style = Stroke(width = ((if (e.isMagazineBlast) 2.4f else 1.5f) * (1f - t * 0.55f) * px).coerceAtLeast(1f))
        )

        // 2. Magazine detonation towering multi-plume fiery column
        if (e.isMagazineBlast) {
            val pillarH = rad * (1.8f + t * 1.9f)
            val lobes = 7
            for (li in 0 until lobes) {
                val frac = li.toFloat() / (lobes - 1).toFloat()
                val lx = center.x + sin(seed + li * 2.1f + t * 3f) * rad * (0.24f + frac * 0.32f)
                val ly = center.y - pillarH * frac
                val lr = (rad * (0.58f - frac * 0.16f + t * 0.35f)).coerceAtLeast(1f)
                val lobeCore = when {
                    frac < 0.35f -> Color.White
                    frac < 0.7f -> PixelArtPalette.fireYellow
                    else -> PixelArtPalette.fireOrange
                }
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to lobeCore.copy(alpha = alpha * 0.85f * (1f - frac * 0.3f)),
                        0.55f to PixelArtPalette.fireCrimson.copy(alpha = alpha * 0.45f),
                        1f to Color.Transparent,
                        center = Offset(lx, ly),
                        radius = lr
                    ),
                    radius = lr,
                    center = Offset(lx, ly)
                )
            }
        }

        // 3. Billowing dark smoke backing lobes (drifting upward as fireball cools)
        val smokeCount = if (e.isMagazineBlast) 8 else 6
        for (i in 0 until smokeCount) {
            val a = seed + i * (2f * PI.toFloat() / smokeCount)
            val drift = rad * (0.42f + 0.35f * abs(sin(seed + i * 1.9f))) * (0.55f + t * 0.95f)
            val sx = center.x + cos(a) * drift
            val sy = center.y + sin(a) * drift * 0.65f - t * rad * 0.68f
            val sr = (rad * (0.46f + 0.22f * abs(cos(seed + i * 1.4f))) * (0.7f + t * 0.55f)).coerceAtLeast(1f)
            drawCircle(
                brush = Brush.radialGradient(
                    0f to Color(0xFF1F1616).copy(alpha = (0.55f * (0.35f + cool * 0.65f) * (1f - t * 0.65f)).coerceAtLeast(0f)),
                    0.7f to Color(0xFF0A080A).copy(alpha = (0.35f * (1f - t * 0.7f)).coerceAtLeast(0f)),
                    1f to Color.Transparent,
                    center = Offset(sx, sy),
                    radius = sr
                ),
                radius = sr,
                center = Offset(sx, sy)
            )
        }

        // 4. Multi-lobe organic volumetric fireball (white -> gold -> amber -> crimson)
        val fireLobes = if (e.isMagazineBlast) 9 else 7
        for (i in 0 until fireLobes) {
            val a = seed * 0.9f + i * (2f * PI.toFloat() / fireLobes)
            val dist = rad * (0.18f + 0.38f * abs(sin(seed + i * 2.7f))) * (0.6f + t * 0.6f)
            val fx = center.x + cos(a) * dist
            val fy = center.y + sin(a) * dist * 0.72f - t * rad * 0.34f
            val fr = (rad * (0.44f + 0.22f * abs(cos(seed + i * 3.1f)))).coerceAtLeast(1f)
            val innerCol = when {
                cool < 0.28f -> Color.White
                cool < 0.55f -> PixelArtPalette.fireYellow
                cool < 0.78f -> PixelArtPalette.fireOrange
                else -> PixelArtPalette.fireCrimson
            }
            val outerCol = if (cool < 0.48f) PixelArtPalette.fireOrange else PixelArtPalette.fireCrimson
            drawCircle(
                brush = Brush.radialGradient(
                    0f to innerCol.copy(alpha = alpha * 0.92f),
                    0.48f to outerCol.copy(alpha = alpha * 0.62f),
                    1f to Color.Transparent,
                    center = Offset(fx, fy),
                    radius = fr
                ),
                radius = fr,
                center = Offset(fx, fy)
            )
        }

        // 5. Initial blinding starburst flash + horizontal anamorphic lens flare
        if (t < 0.34f) {
            val flashAlpha = ((0.34f - t) / 0.34f).coerceIn(0f, 1f)
            val spikeLen = rad * (1.7f + flashAlpha * 1.4f)
            drawLine(
                brush = Brush.linearGradient(
                    listOf(Color.Transparent, Color.White.copy(alpha = flashAlpha * 0.9f), Color.Transparent),
                    start = Offset(center.x - spikeLen, center.y),
                    end = Offset(center.x + spikeLen, center.y)
                ),
                start = Offset(center.x - spikeLen, center.y),
                end = Offset(center.x + spikeLen, center.y),
                strokeWidth = (2.2f * px * flashAlpha).coerceAtLeast(1.2f)
            )
            drawLine(
                brush = Brush.linearGradient(
                    listOf(Color.Transparent, Color(0xFFFFF0B0).copy(alpha = flashAlpha * 0.75f), Color.Transparent),
                    start = Offset(center.x, center.y - spikeLen * 0.72f),
                    end = Offset(center.x, center.y + spikeLen * 0.72f)
                ),
                start = Offset(center.x, center.y - spikeLen * 0.72f),
                end = Offset(center.x, center.y + spikeLen * 0.72f),
                strokeWidth = (1.6f * px * flashAlpha).coerceAtLeast(1.0f)
            )
        }

        // 6. Ballistic glowing spark streaks & tumbling shrapnel arcs under gravity
        val sparkCount = if (e.isMagazineBlast) 22 else 12
        for (i in 0 until sparkCount) {
            val ang = -0.18f - abs(sin(seed + i * 1.93f)) * 2.78f
            val speed = (0.7f + abs(cos(seed + i * 2.41f)) * 1.45f) * baseRad * 2.15f
            val grav = baseRad * 2.1f
            val x1 = center.x + cos(ang) * speed * t
            val y1 = center.y + sin(ang) * speed * t + 0.5f * grav * t * t
            val tPrev = (t - 0.08f).coerceAtLeast(0f)
            val x0 = center.x + cos(ang) * speed * tPrev
            val y0 = center.y + sin(ang) * speed * tPrev + 0.5f * grav * tPrev * tPrev
            val spAlpha = ((1f - t) * 0.95f).coerceIn(0f, 1f)
            val spCol = if (i % 3 == 0) Color.White else if (i % 2 == 0) PixelArtPalette.fireYellow else PixelArtPalette.fireOrange
            drawLine(
                color = spCol.copy(alpha = spAlpha),
                start = Offset(x0, y0),
                end = Offset(x1, y1),
                strokeWidth = ((if (e.isMagazineBlast) 1.5f else 1.1f) * px).coerceAtLeast(1f)
            )
        }
    }
}
