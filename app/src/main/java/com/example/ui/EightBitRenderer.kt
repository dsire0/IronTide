package com.example.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.example.battle.Aircraft
import com.example.battle.AircraftKind
import com.example.battle.BattleShipState
import com.example.battle.BattleSnapshot
import com.example.battle.ExplosionBurst
import com.example.battle.HardpointType
import com.example.battle.MunitionKind
import com.example.battle.ShipPhase
import com.example.battle.Side
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Dedicated 8-Bit Classic Console Renderer (Default Mode · 180p Integer Grid).
 * Bold, high-contrast NES/GBA-inspired handcrafted pixel-art sprite sheets across every
 * entity — ships, 9-angle rotating turrets, 5-pitch aircraft, curling ocean waves, clouds,
 * crescent moon, angled munitions, water geysers, and 6-frame starburst arcade explosions.
 */
object EightBitRenderer {

    private const val TARGET_HEIGHT_PX = 180
    private val surface = PixelSurface()

    // Reusable palette LUTs (zero per-frame allocations)
    private val lut8 = IntArray(14)
    private val skyLut8 = IntArray(14)
    private val seaLut8 = IntArray(14)
    private val smokeLut8 = IntArray(14)
    private val vfxLut8 = IntArray(14)
    private val debrisLut8 = IntArray(14)
    private val airLut8 = IntArray(14)

    fun DrawScope.render(snap: BattleSnapshot) {
        val metrics = GridMetrics.compute(size.width, size.height, TARGET_HEIGHT_PX, minPixelScale = 3)
        val grid = surface.obtain(metrics)
        renderToGrid(grid, snap)
        with(surface) { blit(metrics) }
    }

    fun renderToGrid(grid: PixelGrid, snap: BattleSnapshot) {
        val gridW = grid.width
        val gridH = grid.height
        val worldW = snap.worldWidth.coerceAtLeast(200f)
        val worldH = snap.worldHeight.coerceAtLeast(120f)
        val scaleX = gridW.toFloat() / worldW
        val scaleY = gridH.toFloat() / worldH
        val scale = (scaleX + scaleY) * 0.5f
        val horizon = (snap.horizonY * scaleY).roundToInt().coerceIn(32, gridH - 24)

        fun gx(wx: Float): Int = PixelGrid.snapToGrid(wx * scaleX)
        fun gy(wy: Float): Int = PixelGrid.snapToGrid(wy * scaleY)
        fun gs(wLen: Float): Int = PixelGrid.snapToGrid(wLen * scale)
        fun q(c: Color): Int = PixelGrid.quantize8Bit(c)

        val palette = PixelArtPalette.resolve(snap.nightFactor, snap.duskFactor, snap.lightningFlash)
        val skyTop = q(palette.skyTop)
        val skyMid = q(palette.skyMid)
        val skyHorizon = q(palette.skyHorizon)
        val cloudLight = q(palette.cloudLight)
        val cloudDark = q(palette.cloudDark)
        val seaDeep = q(palette.seaDeep)
        val seaMid = q(palette.seaMid)
        val seaLight = q(palette.seaLight)
        val seaFoam = q(palette.seaFoam)
        val rainCol = q(palette.rainColor)

        val outlineDark = q(Color(0xFF0A0E18))
        val flashCore = q(PixelArtPalette.flashCore)
        val fireYellow = q(PixelArtPalette.fireYellow)
        val fireGold = q(Color(0xFFFFB424))
        val fireOrange = q(PixelArtPalette.fireOrange)
        val fireCrimson = q(PixelArtPalette.fireCrimson)
        val smokeLight = q(PixelArtPalette.smokeLight)
        val smokeDark = q(PixelArtPalette.smokeDark)
        val flakBlack = q(PixelArtPalette.flakBlack)
        val lightningWhite = q(PixelArtPalette.lightningWhite)
        val moonGlow = q(PixelArtPalette.moonGlow)
        val tracerBright = q(PixelArtPalette.tracerBright)
        val starCol = q(Color(0xFFE4F2FF))
        val flareGold = q(Color(0xFFFFDE82))
        val flareWhite = q(Color(0xFFFFFCE0))
        val beamCol = q(Color(0xFFC8E4FF))
        val white = q(Color.White)

        // Populate reusable 8-bit fire/ordnance/explosion LUT
        vfxLut8[PixelSpriteKit.IDX_OUTLINE] = outlineDark
        vfxLut8[PixelSpriteKit.IDX_DEEP] = fireCrimson
        vfxLut8[PixelSpriteKit.IDX_DARK] = fireOrange
        vfxLut8[PixelSpriteKit.IDX_MID] = fireGold
        vfxLut8[PixelSpriteKit.IDX_LIGHT] = fireYellow
        vfxLut8[PixelSpriteKit.IDX_RIM] = flashCore
        vfxLut8[PixelSpriteKit.IDX_CHAR] = q(Color(0xFF1C2028))
        vfxLut8[PixelSpriteKit.IDX_GLASS] = q(Color(0xFF9CE0FC))
        vfxLut8[PixelSpriteKit.IDX_PROP] = q(Color(0xFFA0B0C0))

        seaLut8[PixelSpriteKit.IDX_DARK] = seaDeep
        seaLut8[PixelSpriteKit.IDX_MID] = seaMid
        seaLut8[PixelSpriteKit.IDX_LIGHT] = seaLight
        seaLut8[PixelSpriteKit.IDX_RIM] = seaFoam

        // 1. Clean Stepped 4-Band Console Sky
        val skyUpperMid = PixelGrid.lerpArgb(skyTop, skyMid, 0.5f, sixteenBit = false)
        grid.fillBands(0, horizon, intArrayOf(skyTop, skyUpperMid, skyMid, skyHorizon))
        if (snap.flareGlow > 0.04f) {
            grid.blendRect(0, 0, gridW, horizon, flareGold, (snap.flareGlow * 0.22f).coerceAtMost(0.32f))
        }

        // Stars, Handcrafted Crescent Moon, and Stepped Horizon Dusk Sun
        if (snap.nightFactor > 0.35f) {
            val starCount = (30 * ((snap.nightFactor - 0.35f) / 0.65f * (1f - snap.stormFactor * 0.45f)).coerceIn(0.2f, 1f)).roundToInt()
            for (i in 0 until starCount) {
                val sx = (i * 53 + 17) % gridW
                val sy = ((i * 29 + 7) % (horizon - 14).coerceAtLeast(14)) + 3
                if (((snap.timeSec * 2.5f + i).toInt() % 6) != 0) {
                    grid.setPixel(sx, sy, starCol)
                }
            }
            val moonX = (gridW * 0.77f).roundToInt()
            val moonY = (horizon * 0.22f).roundToInt().coerceAtLeast(9)
            grid.blendDisc(moonX, moonY, 9, moonGlow, 0.22f * snap.nightFactor)
            skyLut8[PixelSpriteKit.IDX_LIGHT] = moonGlow
            skyLut8[PixelSpriteKit.IDX_RIM] = white
            grid.blitSprite(PixelWorldAndVfxSprites.moon8, moonX, moonY, skyLut8)
        }
        if (snap.duskFactor > 0.25f) {
            val sunX = (gridW * 0.50f).roundToInt()
            grid.blendDisc(sunX, horizon - 2, 16, fireOrange, snap.duskFactor * 0.34f)
            grid.blitSprite(PixelWorldAndVfxSprites.duskSun8, sunX, horizon - 1, vfxLut8, clipMaxY = horizon)
        }

        // 2. Stepped Classic Lightning Bolt
        if (snap.lightningFlash > 0.32f) {
            var lx = gx(snap.lightningBoltX)
            var ly = 0
            val seed = (snap.timeSec * 12f).toInt()
            while (ly < horizon - 3) {
                val seg = 5 + ((ly + seed) % 5)
                grid.blendRect(lx - 2, ly, 6, seg, beamCol, 0.32f)
                grid.fillRect(lx, ly, 2, seg, lightningWhite)
                lx += if (((ly + seed) % 2) == 0) 3 else -3
                ly += seg
            }
        }

        // 3. Handcrafted Classic Console Clouds
        val cloudRim = PixelGrid.lerpArgb(cloudLight, white, 0.35f, sixteenBit = false)
        val cloudShade = PixelGrid.lerpArgb(cloudDark, skyTop, 0.35f, sixteenBit = false)
        val cloudSprites = PixelWorldAndVfxSprites.clouds8
        for (idx in snap.clouds.indices) {
            val c = snap.clouds[idx]
            val cx = gx(c.x + c.width * 0.5f)
            val cy = gy(c.y + c.height * 0.5f)
            val cw = gs(c.width).coerceAtLeast(10)
            val cScale = (cw / 18).coerceIn(1, 2)
            if (c.layer == 0) {
                skyLut8[PixelSpriteKit.IDX_DARK] = cloudDark
                skyLut8[PixelSpriteKit.IDX_MID] = cloudLight
                skyLut8[PixelSpriteKit.IDX_LIGHT] = cloudLight
                skyLut8[PixelSpriteKit.IDX_RIM] = cloudRim
            } else {
                skyLut8[PixelSpriteKit.IDX_DARK] = cloudShade
                skyLut8[PixelSpriteKit.IDX_MID] = cloudDark
                skyLut8[PixelSpriteKit.IDX_LIGHT] = cloudDark
                skyLut8[PixelSpriteKit.IDX_RIM] = cloudLight
            }
            grid.blitSprite(
                cloudSprites[idx % cloudSprites.size],
                cx,
                cy,
                skyLut8,
                flipX = (idx and 1) == 1,
                clipMaxY = horizon,
                scale = cScale
            )
        }

        // 3b. Clean Pixel-Blended Night Searchlights
        if (snap.nightFactor > 0.35f) {
            val beamAlpha = ((snap.nightFactor - 0.35f) / 0.65f * 0.24f).coerceIn(0.06f, 0.26f)
            val beamLen = 152f * scale
            for (ship in snap.ships) {
                if (ship.phase != ShipPhase.FIGHTING || ship.isHardpointDestroyed(HardpointType.BRIDGE)) continue
                val dir = if (ship.side == Side.LEFT) 1f else -1f
                val ox = gx(ship.x + dir * (4f * ship.effectiveScale))
                val oy = gy(snap.horizonY + ship.waterlineOffsetY - 19f * ship.effectiveScale)
                grid.blendSearchlightCone(ox, oy, dir, ship.searchlightAngle, beamLen, 0.085f, beamCol, beamAlpha)
                grid.setPixel(ox, oy, white)
            }
        }

        // 3c. Handcrafted 2-Frame Swaying Parachute Star-Shell Flares
        skyLut8[PixelSpriteKit.IDX_OUTLINE] = outlineDark
        skyLut8[PixelSpriteKit.IDX_MID] = flareGold
        skyLut8[PixelSpriteKit.IDX_LIGHT] = cloudLight
        skyLut8[PixelSpriteKit.IDX_RIM] = flareWhite
        skyLut8[PixelSpriteKit.IDX_PROP] = cloudDark
        for (f in snap.starShells) {
            val fx = gx(f.x)
            val fy = gy(f.y)
            if (f.deployed) {
                val rem = (1f - f.age / f.duration).coerceIn(0.15f, 1f)
                grid.blendDisc(fx, fy, (15f * rem).roundToInt().coerceAtLeast(5), flareGold, 0.38f * rem)
                val sway = ((snap.timeSec * 3.5f + f.x).toInt() and 1)
                grid.blitSprite(PixelAircraftAndOrdnanceSprites.flareCanopy8[sway], fx, fy, skyLut8)
            } else {
                grid.blitSprite(PixelAircraftAndOrdnanceSprites.apShell8[0], fx, fy, vfxLut8)
            }
        }

        // 4. Clean Rhythmic Stepped 8-Bit Console Ocean + Curling Wave Sprites
        val seaH = (gridH - horizon).coerceAtLeast(24)
        grid.fillBands(horizon, gridH, intArrayOf(seaMid, seaDeep, seaDeep))
        val waveSprites = PixelWorldAndVfxSprites.waveCrest8
        val bands = 5
        for (b in 0 until bands) {
            val bandTop = horizon + 2 + (seaH * b / bands)
            val dir = if (b % 2 == 0) 1 else -1
            val speedPx = (6f + b * 2f) * (1f + snap.stormFactor * 0.45f)
            val stepW = 10 + b * 2
            val scrollPx = PixelGrid.snapToGrid(snap.timeSec * speedPx) * dir
            val phaseOffset = ((scrollPx % stepW) + stepW) % stepW
            seaLut8[PixelSpriteKit.IDX_MID] = if (b % 2 == 0) seaMid else seaLight
            seaLut8[PixelSpriteKit.IDX_LIGHT] = seaLight
            seaLut8[PixelSpriteKit.IDX_RIM] = seaFoam
            var x = -stepW + phaseOffset
            while (x < gridW + stepW) {
                val worldWaveX = x - scrollPx
                val wave = sin(worldWaveX * 0.065f + b * 1.7f)
                if (wave > -0.10f) {
                    val off = PixelGrid.snapToGrid(wave * (1.1f + snap.stormFactor * 0.9f))
                    val frame = when {
                        wave > 0.58f -> 2
                        wave > 0.25f -> 1
                        else -> 0
                    }
                    grid.blitSprite(waveSprites[frame], x + stepW / 2, bandTop + off, seaLut8, flipX = dir < 0)
                }
                x += stepW
            }
        }

        // Crisp clean horizontal water reflections
        if (snap.nightFactor > 0.45f) {
            val moonX = (gridW * 0.77f).roundToInt()
            for (r in 0 until 5) {
                val ry = horizon + 3 + r * 6
                if (ry >= gridH) break
                val wob = ((snap.timeSec * 3f + r).toInt() % 3) - 1
                val rw = (8 - r).coerceAtLeast(2)
                grid.blendRect(moonX - rw / 2 + wob, ry, rw, 1, moonGlow, 0.36f * snap.nightFactor)
            }
        }
        if (snap.duskFactor > 0.28f) {
            val sunX = (gridW * 0.50f).roundToInt()
            for (r in 0 until 6) {
                val ry = horizon + 2 + r * 5
                if (ry >= gridH) break
                val wob = ((snap.timeSec * 4f + r).toInt() % 3) - 1
                val rw = (12 - r).coerceAtLeast(3)
                grid.blendRect(sunX - rw / 2 + wob, ry, rw, 1, if (r < 2) fireYellow else fireOrange, snap.duskFactor * 0.65f)
            }
        }
        for (f in snap.starShells) {
            if (!f.deployed) continue
            val rem = (1f - f.age / f.duration).coerceIn(0.15f, 1f)
            val fx = gx(f.x)
            for (r in 0 until 6) {
                val ry = horizon + 3 + r * 5
                if (ry >= gridH) break
                val w = (10 - r).coerceAtLeast(2)
                grid.blendRect(fx - w / 2 + ((snap.timeSec * 4f + r).toInt() % 2), ry, w, 1, flareGold, rem * 0.42f)
            }
        }
        for (ship in snap.ships) {
            if (ship.fires.isEmpty()) continue
            val shipBaseY = gy(snap.horizonY + ship.waterlineOffsetY)
            val worldYaw = PixelShipSprites.worldYawOf(ship.side, ship.headingAngle)
            for (fire in ship.fires) {
                val fx = gx(ship.x + PixelShip3DBuilder.projectOffsetX(worldYaw, fire.offsetX * ship.effectiveScale))
                for (r in 0 until 3) {
                    val ry = shipBaseY + 2 + r * 3
                    if (ry >= gridH) break
                    grid.blendRect(fx - 2, ry, (4 - r).coerceAtLeast(2), 1, fireOrange, 0.42f + snap.nightFactor * 0.3f)
                }
            }
        }
        for (m in snap.muzzleFlashes) {
            grid.blendRect(gx(m.x) - 3, horizon + 4, 7, 1, fireYellow, 0.55f)
        }
        for (e in snap.explosions) {
            if (e.isFlak) continue
            val t = (e.age / e.duration).coerceIn(0f, 1f)
            val ex = gx(e.x)
            for (r in 0 until 4) {
                val ry = horizon + 3 + r * 5
                if (ry >= gridH) break
                val w = ((9 - r * 2) * (1f - t * 0.5f)).roundToInt().coerceAtLeast(2)
                grid.blendRect(ex - w / 2, ry, w, 1, fireOrange, (1f - t) * 0.65f)
            }
        }

        // 4b. Handcrafted Floating Wreckage & Oil Slick Sprites
        debrisLut8[PixelSpriteKit.IDX_OUTLINE] = outlineDark
        debrisLut8[PixelSpriteKit.IDX_DEEP] = q(Color(0xFF0A1018))
        debrisLut8[PixelSpriteKit.IDX_DARK] = q(Color(0xFF283444))
        debrisLut8[PixelSpriteKit.IDX_MID] = q(Color(0xFF464A54))
        debrisLut8[PixelSpriteKit.IDX_LIGHT] = q(Color(0xFF7690AA))
        debrisLut8[PixelSpriteKit.IDX_RIM] = q(Color(0xFFA0B8D0))
        debrisLut8[PixelSpriteKit.IDX_WARM_WOOD] = q(Color(0xFF785E42))
        debrisLut8[PixelSpriteKit.IDX_GLASS] = q(Color(0xFF3878AC))
        val wreckSprites = PixelAircraftAndOrdnanceSprites.wreckage8
        val deckFires = PixelWorldAndVfxSprites.deckFire8
        for (idx in snap.wreckage.indices) {
            val w = snap.wreckage[idx]
            val alpha = (1f - (w.age / w.duration) * 0.85f).coerceIn(0.15f, 1f)
            val bobY = sin(w.bobPhase) * 0.8f
            val wx = gx(w.x)
            val wy = gy(w.waterlineY + bobY)
            if (w.isOilSlick) {
                grid.blitSpriteBlended(PixelAircraftAndOrdnanceSprites.oilSlick8, wx, wy, debrisLut8, alpha * 0.72f)
            } else {
                val variant = (idx + w.width.roundToInt()) % wreckSprites.size
                grid.blitSpriteBlended(wreckSprites[variant], wx, wy, debrisLut8, alpha, flipX = (idx and 1) == 1)
                if (w.burning) {
                    val fFrame = ((snap.timeSec * 10f + w.bobPhase * 2f).toInt() and 3)
                    grid.blitSprite(deckFires[fFrame], wx, wy - 1, vfxLut8)
                }
            }
        }

        // 5. Handcrafted 5-Pitch 8-Bit Console Aircraft Sprites
        for (a in snap.aircraft) {
            drawConsoleAircraft(grid, a, gx(a.x), gy(a.y), snap.nightFactor, snap.lightningFlash, outlineDark)
        }

        // 6. Billowing 8-Bit / Voxel Smoke Puffs
        val vfxVoxel = VoxelSpriteBank.tier(hiRes = false)
        val smokeSprites = PixelWorldAndVfxSprites.smokePuff8
        val smokeDeep = q(Color(0xFF181A20))
        for (idx in snap.smoke.indices) {
            val s = snap.smoke[idx]
            val prog = (s.age / s.duration).coerceIn(0f, 1f)
            val spScale = (gs(s.size) / 6).coerceIn(1, 2)
            val alpha = ((1f - prog) * if (s.dark) 0.76f else 0.54f).coerceIn(0.10f, 0.80f)
            if (vfxVoxel != null && s.dark) {
                val frame = (prog * vfxVoxel.smokePlume.size).toInt().coerceIn(0, vfxVoxel.smokePlume.size - 1)
                grid.blitRgbaSprite(vfxVoxel.smokePlume[frame], gx(s.x), gy(s.y), flipX = (idx and 1) == 1, alpha = alpha, scale = spScale)
            } else {
                val frame = (prog * smokeSprites.size).toInt().coerceIn(0, smokeSprites.size - 1)
                if (s.dark) {
                    smokeLut8[PixelSpriteKit.IDX_DARK] = smokeDeep
                    smokeLut8[PixelSpriteKit.IDX_MID] = smokeDark
                    smokeLut8[PixelSpriteKit.IDX_LIGHT] = smokeLight
                } else {
                    smokeLut8[PixelSpriteKit.IDX_DARK] = smokeDark
                    smokeLut8[PixelSpriteKit.IDX_MID] = smokeLight
                    smokeLut8[PixelSpriteKit.IDX_LIGHT] = cloudLight
                }
                grid.blitSpriteBlended(smokeSprites[frame], gx(s.x), gy(s.y), smokeLut8, alpha, flipX = (idx and 1) == 1, scale = spScale)
            }
        }

        // 7. Dedicated 8-Bit Classic Console Warships + Rotating Turrets (and Voxel Asset Class)
        val sortedShips = snap.ships.sortedBy { it.waterlineOffsetY }
        for (ship in sortedShips) {
            drawConsoleShip(
                grid = grid,
                ship = ship,
                horizonY = snap.horizonY,
                timeSec = snap.timeSec,
                scaleX = scaleX,
                scaleY = scaleY,
                scale = scale,
                palette = palette,
                nightFactor = snap.nightFactor,
                outlineDark = outlineDark,
                fireYellow = fireYellow
            )
        }

        // 8. Directional Muzzle Flashes (Voxel Sheet Row 1 / Procedural Fallback)
        val muzzleSprites = PixelWorldAndVfxSprites.muzzleFlash8
        for (m in snap.muzzleFlashes) {
            val t = (m.age / m.duration).coerceIn(0f, 1f)
            val mScale = if (m.size >= 7f) 2 else 1
            if (vfxVoxel != null) {
                val frame = (t * 5f).toInt().coerceIn(0, 4)
                grid.blitRgbaSprite(vfxVoxel.muzzleFlash[frame], gx(m.x), gy(m.y), flipX = m.dirX < 0f, scale = mScale)
            } else {
                val frame = (t * muzzleSprites.size).toInt().coerceIn(0, muzzleSprites.size - 1)
                grid.blitSprite(muzzleSprites[frame], gx(m.x), gy(m.y), vfxLut8, flipX = m.dirX < 0f, scale = mScale)
            }
        }

        // 9. Voxel / Handcrafted 8-Bit Munitions (All 8 Types)
        val torpFrame = ((snap.timeSec * 10f).toInt() and 1)
        val rocketFrame = ((snap.timeSec * 16f).toInt() and 1)
        val mortarFrame = ((snap.timeSec * 9f).toInt() and 1)
        for (p in snap.projectiles) {
            val x = gx(p.x)
            val y = gy(p.y)
            val pxPrev = gx(p.prevX)
            val pyPrev = gy(p.prevY)
            val flipX = p.vx < 0f
            val angIdx = PixelAircraftAndOrdnanceSprites.velocityToAngleIndex(p.vx, p.vy)
            val voxelOrd = vfxVoxel?.munitionForVelocity(p.kind, p.vx, p.vy)
            when (p.kind) {
                MunitionKind.AP_SHELL -> {
                    grid.drawLine(pxPrev, pyPrev, x, y, fireOrange)
                    if (voxelOrd != null) {
                        grid.blitRgbaSprite(voxelOrd.sprite, x, y, flipX = voxelOrd.flipX)
                    } else {
                        grid.blitSprite(PixelAircraftAndOrdnanceSprites.apShell8[angIdx], x, y, vfxLut8, flipX = flipX)
                    }
                }
                MunitionKind.HE_SALVO -> {
                    grid.drawLine(pxPrev, pyPrev, x, y, fireCrimson)
                    if (voxelOrd != null) {
                        grid.blitRgbaSprite(voxelOrd.sprite, x, y, flipX = voxelOrd.flipX)
                    } else {
                        grid.blitSprite(PixelAircraftAndOrdnanceSprites.heSalvo8[angIdx], x, y, vfxLut8, flipX = flipX)
                    }
                }
                MunitionKind.TORPEDO -> {
                    val dir = if (p.vx >= 0f) 1 else -1
                    grid.blendRect(x - dir * 10, y, 5, 1, seaFoam, 0.65f)
                    if (voxelOrd != null) {
                        grid.blitRgbaSprite(voxelOrd.sprite, x, y, flipX = voxelOrd.flipX)
                    } else {
                        grid.blitSprite(PixelAircraftAndOrdnanceSprites.torpedo8[torpFrame], x, y, vfxLut8, flipX = flipX)
                    }
                }
                MunitionKind.ROCKET -> {
                    grid.drawLine(pxPrev, pyPrev, x, y, fireOrange)
                    if (voxelOrd != null) {
                        grid.blitRgbaSprite(voxelOrd.sprite, x, y, flipX = voxelOrd.flipX)
                    } else {
                        grid.blitSprite(PixelAircraftAndOrdnanceSprites.rocket8[angIdx][rocketFrame], x, y, vfxLut8, flipX = flipX)
                    }
                }
                MunitionKind.MORTAR -> {
                    grid.setPixel(pxPrev, pyPrev, fireOrange)
                    if (voxelOrd != null) {
                        grid.blitRgbaSprite(voxelOrd.sprite, x, y, flipX = voxelOrd.flipX)
                    } else {
                        grid.blitSprite(PixelAircraftAndOrdnanceSprites.mortar8[mortarFrame], x, y, vfxLut8)
                    }
                }
                MunitionKind.BOMB -> {
                    grid.blitSprite(PixelAircraftAndOrdnanceSprites.bomb8, x, y, vfxLut8)
                }
                MunitionKind.AA_FLAK -> grid.drawLine(pxPrev, pyPrev, x, y, tracerBright)
                MunitionKind.AIR_TRACER -> grid.drawLine(pxPrev, pyPrev, x, y, fireYellow)
            }
        }

        // 10. Foreground Stepped Wave Crest Sprites
        val fgY = gy(snap.horizonY + 39f)
        if (fgY < gridH + 3) {
            seaLut8[PixelSpriteKit.IDX_MID] = seaMid
            seaLut8[PixelSpriteKit.IDX_LIGHT] = seaLight
            seaLut8[PixelSpriteKit.IDX_RIM] = seaFoam
            val fgScroll = PixelGrid.snapToGrid(snap.timeSec * 16f)
            val fgPhase = ((-fgScroll % 10) + 10) % 10
            val fgSprites = PixelWorldAndVfxSprites.fgWave8
            var x = -10 + fgPhase
            var tileIdx = 0
            while (x < gridW + 10) {
                val wave = sin((x + fgScroll) * 0.07f + 4.1f)
                val off = PixelGrid.snapToGrid(wave * (1.2f + snap.stormFactor * 0.9f))
                grid.blitSprite(fgSprites[(tileIdx + (snap.timeSec * 3f).toInt()) and 1], x + 5, fgY + off, seaLut8)
                x += 10
                tileIdx++
            }
        }

        // 11. Cascading Water Geysers (Voxel Sheet Row 0 / Procedural Fallback)
        val plumeSprites = PixelWorldAndVfxSprites.waterPlume8
        val nightTint = 0x1E3C66
        val nightAmt = (snap.nightFactor * 0.30f).coerceIn(0f, 0.32f)
        val waterBright = (1f - snap.nightFactor * 0.32f).coerceIn(0.65f, 1f)
        for (w in snap.waterPlumes) {
            val t = (w.age / w.duration).coerceIn(0f, 1f)
            val pScale = if (gs(w.maxHeight) >= 13) 2 else 1
            if (vfxVoxel != null) {
                val frame = (t * vfxVoxel.waterPlume.size).toInt().coerceIn(0, vfxVoxel.waterPlume.size - 1)
                grid.blitRgbaSprite(
                    vfxVoxel.waterPlume[frame],
                    gx(w.x),
                    gy(w.y),
                    scale = pScale,
                    brightness = waterBright,
                    tintRgb = nightTint,
                    tintAmount = nightAmt
                )
            } else {
                val frame = (t * plumeSprites.size).toInt().coerceIn(0, plumeSprites.size - 1)
                grid.blitSprite(plumeSprites[frame], gx(w.x), gy(w.y), seaLut8, scale = pScale)
            }
        }

        // 12. Voxel / Handcrafted Classic Starburst Console Explosions & Flak
        for (e in snap.explosions) {
            drawConsoleExplosion(grid, e, gx(e.x), gy(e.y), scale, fireYellow, smokeDark, flakBlack, vfxVoxel)
        }

        // 13. Clean 1px Bresenham Storm Rain
        if (snap.stormFactor > 0.35f) {
            val count = (snap.rain.size * ((snap.stormFactor - 0.3f) / 0.7f)).toInt().coerceIn(0, snap.rain.size)
            for (i in 0 until count) {
                val r = snap.rain[i]
                val rx = gx(r.x)
                val ry = gy(r.y)
                grid.blendLine(rx, ry, rx - 2, ry + 4, rainCol, 0.55f)
            }
        }
    }

    private fun drawConsoleShip(
        grid: PixelGrid,
        ship: BattleShipState,
        horizonY: Float,
        timeSec: Float,
        scaleX: Float,
        scaleY: Float,
        scale: Float,
        palette: BattlePalette,
        nightFactor: Float,
        outlineDark: Int,
        fireYellow: Int
    ) {
        val isLeft = ship.side == Side.LEFT
        val worldYaw = PixelShipSprites.worldYawOf(ship.side, ship.headingAngle)
        val bowFacingRight = cos(worldYaw) >= 0f
        val sideDir = if (isLeft) 1 else -1
        val s = ship.effectiveScale * scale
        val spriteScale = scaleY.roundToInt().coerceIn(1, 2)
        val bobPx = PixelGrid.snapToGrid(sin(ship.bobPhase) * 1.05f * ship.depthScale * scaleY)
        val sinkPx = PixelGrid.snapToGrid(ship.sinkProgress * 29f * ship.effectiveScale * scaleY)
        val cx = PixelGrid.snapToGrid(ship.x * scaleX)
        val waterPx = PixelGrid.snapToGrid((horizonY + ship.waterlineOffsetY) * scaleY)
        val baseY = waterPx + bobPx + sinkPx

        val foreBroken = ship.isHardpointDestroyed(HardpointType.FORE_TURRET)
        val aftBroken = ship.isHardpointDestroyed(HardpointType.AFT_TURRET)
        val bridgeBroken = ship.isHardpointDestroyed(HardpointType.BRIDGE)
        val funnelBroken = ship.isHardpointDestroyed(HardpointType.FUNNEL)

        val voxelTier = if (VoxelSpriteBank.hasVoxelHull(ship.shipClass)) VoxelSpriteBank.tier(hiRes = false) else null
        if (voxelTier != null) {
            NoitaShipRenderer.drawVoxelWarship(
                grid = grid,
                tier = voxelTier,
                ship = ship,
                worldYaw = worldYaw,
                bowFacingRight = bowFacingRight,
                cx = cx,
                waterPx = waterPx,
                bobPx = bobPx,
                horizonMinY = PixelGrid.snapToGrid(horizonY * scaleY),
                timeSec = timeSec,
                spriteScale = spriteScale,
                nightFactor = nightFactor,
                foreBroken = foreBroken,
                aftBroken = aftBroken,
                bridgeBroken = bridgeBroken,
                funnelBroken = funnelBroken,
                wakeLut = seaLut8,
                hiRes = false
            )
            return
        }

        val (tintCol, tintAmt) = when (ship.shipClass) {
            com.example.battle.ShipClass.IOWA, com.example.battle.ShipClass.HEAVY_CRUISER, com.example.battle.ShipClass.FLETCHER_DESTROYER ->
                Color(0xFF3A628E) to 0.25f
            com.example.battle.ShipClass.KING_GEORGE_V, com.example.battle.ShipClass.COUNTY_CRUISER,
            com.example.battle.ShipClass.FRIGATE, com.example.battle.ShipClass.CORVETTE ->
                Color(0xFFB4CCD8) to 0.22f
            com.example.battle.ShipClass.YAMATO, com.example.battle.ShipClass.TAKAO, com.example.battle.ShipClass.KAGERO_DESTROYER ->
                Color(0xFF404850) to 0.28f
            com.example.battle.ShipClass.BISMARCK, com.example.battle.ShipClass.SCHARNHORST, com.example.battle.ShipClass.Z_DESTROYER ->
                Color(0xFFD4D8E0) to 0.20f
        }
        val hDark = androidx.compose.ui.graphics.lerp(if (isLeft) palette.leftHullDark else palette.rightHullDark, tintCol, tintAmt)
        val hMid = androidx.compose.ui.graphics.lerp(if (isLeft) palette.leftHullMid else palette.rightHullMid, tintCol, tintAmt)
        val hLight = androidx.compose.ui.graphics.lerp(if (isLeft) palette.leftHullLight else palette.rightHullLight, tintCol, tintAmt)

        lut8[PixelShipSprites.IDX_OUTLINE] = outlineDark
        lut8[PixelShipSprites.IDX_HULL_DEEP] = PixelGrid.quantize8Bit(Color(0xFF181A20))
        lut8[PixelShipSprites.IDX_HULL_DARK] = PixelGrid.quantize8Bit(hDark)
        lut8[PixelShipSprites.IDX_HULL_MID] = PixelGrid.quantize8Bit(hMid)
        lut8[PixelShipSprites.IDX_HULL_LIGHT] = PixelGrid.quantize8Bit(hLight)
        lut8[PixelShipSprites.IDX_STEEL_RIM] = PixelGrid.quantize8Bit(if (isLeft) Color(0xFFC8DCEE) else Color(0xFFE4E6EC))
        lut8[PixelShipSprites.IDX_RED_HULL] = PixelGrid.quantize8Bit(Color(0xFF9E1C16))
        lut8[PixelShipSprites.IDX_TEAK_DECK] = PixelGrid.quantize8Bit(if (isLeft) Color(0xFFB2946C) else Color(0xFF9297A0))
        lut8[PixelShipSprites.IDX_WINDOW] = fireYellow
        lut8[PixelShipSprites.IDX_CAMO] = PixelGrid.quantize8Bit(if (isLeft) Color(0xFFC8DCEE) else Color(0xFFE4E6EC))
        lut8[PixelShipSprites.IDX_CHAR] = PixelGrid.quantize8Bit(Color(0xFF181A20))

        val heelFrame = PixelShipSprites.rollToHeelFrame(ship.rollAngle)
        val spec = PixelShipSprites.getShipSpriteForYaw(
            shipClass = ship.shipClass,
            hiRes = false,
            heelFrame = heelFrame,
            bridgeBroken = bridgeBroken,
            funnelBroken = funnelBroken,
            worldYaw = worldYaw
        )
        // Smoothly tighten waterline clip during initial plunge so angled bows never pop off in one frame
        val clipY = if (ship.phase == ShipPhase.SINKING) {
            val blend = (ship.sinkProgress / 0.16f).coerceIn(0f, 1f)
            val floatDrop = PixelGrid.snapToGrid(24f * ship.effectiveScale * scaleY)
            (waterPx + 2 + ((1f - blend) * floatDrop).roundToInt()).coerceAtMost(grid.height)
        } else {
            grid.height
        }

        val tiltRad = if (ship.phase == ShipPhase.SINKING) {
            ((ship.sinkProgress * 0.40f * ship.capsizeSign * sideDir) / 0.08f).roundToInt() * 0.08f
        } else {
            0f
        }
        if (tiltRad == 0f) {
            grid.blitSprite(spec.sprite, cx, baseY, lut8, flipX = false, clipMaxY = clipY, scale = spriteScale)
        } else {
            grid.blitSpriteTilted(spec.sprite, cx, baseY, lut8, angleRad = tiltRad, flipX = false, clipMaxY = clipY, scale = spriteScale)
        }

        // Smoothly rotating 8-bit console turrets using continuous screen-space azimuth across 360° hull yaw
        val cosT = cos(tiltRad)
        val sinT = sin(tiltRad)
        for (mount in spec.mounts) {
            val lx = mount.offsetX * spriteScale.toFloat()
            val ly = mount.offsetY * spriteScale.toFloat()
            val mx = cx + PixelGrid.snapToGrid(lx * cosT - ly * sinT)
            val my = baseY + PixelGrid.snapToGrid(lx * sinT + ly * cosT)
            val yaw = if (mount.isFore) ship.foreTurretYaw else ship.aftTurretYaw
            val elev = if (mount.isFore) ship.foreTurretElevation else ship.aftTurretElevation
            val recoil = if (mount.isFore) ship.cannonRecoil else maxOf(ship.cannonRecoil * 0.7f, ship.mortarRecoil)
            val azimuth = PixelShipSprites.turretScreenAzimuth(ship.side, worldYaw, yaw)
            PixelShipSprites.drawRotatingTurret(
                grid = grid,
                mountX = mx,
                mountY = my,
                facingDir = sideDir,
                yawRad = yaw,
                elevationRad = elev,
                recoilNorm = recoil,
                barrelCount = mount.barrelCount,
                isCapital = mount.isCapital,
                hiRes = false,
                destroyed = if (mount.isFore) foreBroken else aftBroken,
                paletteLut = lut8,
                clipMaxY = clipY,
                scale = spriteScale,
                screenAzimuthRad = azimuth
            )
        }

        // Handcrafted 4-Frame Pixel Deck Fires (3D-projected onto rotated hull)
        val fireSheet = PixelWorldAndVfxSprites.deckFire8
        fun drawFire(fx: Float, fy: Float, phase: Float) {
            val px = cx + PixelGrid.snapToGrid(PixelShip3DBuilder.projectOffsetX(worldYaw, fx * s))
            val py = baseY + PixelGrid.snapToGrid(PixelShip3DBuilder.projectOffsetY(worldYaw, fx * s, fy * s, hiRes = false))
            if (py >= clipY) return
            val frame = ((timeSec * 10f + phase * 3f).toInt() and 3)
            grid.blitSprite(fireSheet[frame], px, py, vfxLut8, flipX = (frame and 1) == 1, clipMaxY = clipY, scale = spriteScale)
        }
        if (bridgeBroken) drawFire(2f, -13f, 0.3f)
        if (funnelBroken) drawFire(-12f, -15f, 1.5f)
        if (foreBroken) drawFire(20f, -10f, 2.6f)
        if (aftBroken) drawFire(-25f, -10f, 3.8f)
        for (fire in ship.fires) drawFire(fire.offsetX, fire.offsetY, fire.phase)

        // Handcrafted 3-Frame Animated Bow Wave & Stern Foam (clipped strictly below horizon)
        if (ship.phase != ShipPhase.SINKING || ship.sinkProgress < 0.9f) {
            val wakeFrame = ((timeSec * 7f + ship.id).toInt() % 3).let { if (it < 0) it + 3 else it }
            val horizonMinY = PixelGrid.snapToGrid(horizonY * scaleY)
            val bowX = cx + spec.bowWakeX * spriteScale
            val bowY = waterPx + 1 + spec.bowWakeY * spriteScale
            val sternX = cx + spec.sternWakeX * spriteScale
            val sternY = waterPx + 1 + spec.sternWakeY * spriteScale
            grid.blitSprite(PixelWorldAndVfxSprites.bowWake8[wakeFrame], bowX, bowY, seaLut8, flipX = !bowFacingRight, scale = spriteScale, clipMinY = horizonMinY)
            grid.blitSprite(PixelWorldAndVfxSprites.sternWake8[wakeFrame], sternX, sternY, seaLut8, flipX = !bowFacingRight, scale = spriteScale, clipMinY = horizonMinY)
        }
    }

    private fun drawConsoleAircraft(
        grid: PixelGrid,
        plane: Aircraft,
        px: Int,
        py: Int,
        nightFactor: Float,
        lightningFlash: Float,
        outlineDark: Int
    ) {
        val facingRight = plane.vx >= 0f
        val body = PixelGrid.quantize8Bit(
            when {
                lightningFlash > 0.45f -> Color(0xFFD2E4F6)
                nightFactor > 0.6f -> if (plane.owner == Side.LEFT) Color(0xFF6484A4) else Color(0xFF727884)
                else -> if (plane.owner == Side.LEFT) Color(0xFF4E6E8E) else Color(0xFF606670)
            }
        )
        airLut8[PixelSpriteKit.IDX_OUTLINE] = outlineDark
        airLut8[PixelSpriteKit.IDX_DEEP] = PixelGrid.quantize8Bit(Color(0xFF181A20))
        airLut8[PixelSpriteKit.IDX_DARK] = PixelGrid.quantize8Bit(if (plane.owner == Side.LEFT) Color(0xFF283444) else Color(0xFF2B2E36))
        airLut8[PixelSpriteKit.IDX_MID] = body
        airLut8[PixelSpriteKit.IDX_LIGHT] = PixelGrid.quantize8Bit(Color(0xFFA0B8D0))
        airLut8[PixelSpriteKit.IDX_RIM] = PixelGrid.quantize8Bit(Color(0xFFC8DCEE))
        airLut8[PixelSpriteKit.IDX_ACCENT_RED] = PixelGrid.quantize8Bit(Color(0xFFD82818))
        airLut8[PixelSpriteKit.IDX_CAMO] = PixelGrid.quantize8Bit(if (plane.owner == Side.LEFT) Color(0xFFECF6FF) else Color(0xFFD82818))
        airLut8[PixelSpriteKit.IDX_CHAR] = PixelGrid.quantize8Bit(Color(0xFF181A20))
        airLut8[PixelSpriteKit.IDX_GLASS] = PixelGrid.quantize8Bit(Color(0xFF9CE0FC))
        airLut8[PixelSpriteKit.IDX_PROP] = PixelGrid.quantize8Bit(Color(0xFFFCFCFC))

        if (plane.payloadRemaining > 0) {
            if (plane.kind == AircraftKind.DIVE_BOMBER) {
                grid.blitSprite(PixelAircraftAndOrdnanceSprites.slungBomb8, px, py + 2, airLut8, flipX = !facingRight)
            } else if (plane.kind == AircraftKind.TORPEDO_BOMBER) {
                grid.blitSprite(PixelAircraftAndOrdnanceSprites.slungTorpedo8, px, py + 2, airLut8, flipX = !facingRight)
            }
        }

        val sprite = PixelAircraftAndOrdnanceSprites.getAircraftSprite(
            kind = plane.kind,
            pitchAngle = plane.pitchAngle,
            propPhase = plane.propPhase,
            hiRes = false
        )
        grid.blitSprite(sprite, px, py, airLut8, flipX = !facingRight)
    }

    private fun drawConsoleExplosion(
        grid: PixelGrid,
        e: ExplosionBurst,
        cx: Int,
        cy: Int,
        scale: Float,
        fireYellow: Int,
        smokeDark: Int,
        flakBlack: Int,
        vfxVoxel: VoxelSpriteBank.TierAssets?
    ) {
        val t = (e.age / e.duration).coerceIn(0f, 1f)
        val r = (e.maxRadius * scale * sin(t * PI.toFloat() * 0.85f + 0.25f)).roundToInt().coerceAtLeast(2)

        if (e.isFlak) {
            if (vfxVoxel != null) {
                val frame = (3 + t * 5f).toInt().coerceIn(3, 7)
                grid.blitRgbaSprite(vfxVoxel.muzzleFlash[frame], cx, cy, alpha = (1f - t * 0.45f).coerceIn(0.35f, 0.95f))
                return
            }
            val flakSheet = PixelWorldAndVfxSprites.flakPuff8
            val frame = (t * flakSheet.size).toInt().coerceIn(0, flakSheet.size - 1)
            val savedOutline = vfxLut8[PixelSpriteKit.IDX_OUTLINE]
            val savedChar = vfxLut8[PixelSpriteKit.IDX_CHAR]
            vfxLut8[PixelSpriteKit.IDX_OUTLINE] = flakBlack
            vfxLut8[PixelSpriteKit.IDX_CHAR] = smokeDark
            grid.blitSpriteBlended(flakSheet[frame], cx, cy, vfxLut8, alpha = (1f - t * 0.50f).coerceIn(0.35f, 0.95f))
            vfxLut8[PixelSpriteKit.IDX_OUTLINE] = savedOutline
            vfxLut8[PixelSpriteKit.IDX_CHAR] = savedChar
            return
        }

        val alpha = (1f - t * t * 0.55f).coerceIn(0.35f, 1f)
        if (vfxVoxel != null) {
            if (e.isMagazineBlast) {
                val frame = (t * vfxVoxel.magazineBlast.size).toInt().coerceIn(0, vfxVoxel.magazineBlast.size - 1)
                val pScale = if (e.maxRadius * scale >= 15f) 2 else 1
                if (t < 0.48f) {
                    grid.drawCircleOutline(cx, cy, (r * (1.25f + t)).roundToInt(), fireYellow)
                }
                val magAlpha = if (t < 0.80f) 1f else (1f - (t - 0.80f) * 2.5f).coerceIn(0.45f, 1f)
                grid.blitRgbaSprite(vfxVoxel.magazineBlast[frame], cx, cy + 3, alpha = magAlpha, scale = pScale)
                return
            }
            val frame = (t * vfxVoxel.shellExplosion.size).toInt().coerceIn(0, vfxVoxel.shellExplosion.size - 1)
            val eScale = if (e.maxRadius * scale >= 11f) 2 else 1
            grid.blitRgbaSprite(vfxVoxel.shellExplosion[frame], cx, cy, alpha = alpha, scale = eScale)
            return
        }

        if (e.isMagazineBlast) {
            val pillarSheet = PixelWorldAndVfxSprites.magazinePillar8
            val pFrame = (t * pillarSheet.size).toInt().coerceIn(0, pillarSheet.size - 1)
            val pScale = (e.maxRadius * scale / 6f).roundToInt().coerceIn(2, 3)
            if (t < 0.48f) {
                grid.drawCircleOutline(cx, cy, (r * (1.25f + t)).roundToInt(), fireYellow)
            }
            grid.blitSpriteBlended(pillarSheet[pFrame], cx, cy + 1, vfxLut8, alpha = alpha, scale = pScale)
            return
        }

        val expSheet = PixelWorldAndVfxSprites.explosion8
        val frame = (t * expSheet.size).toInt().coerceIn(0, expSheet.size - 1)
        val eScale = (e.maxRadius * scale / 5.5f).roundToInt().coerceIn(1, 3)
        grid.blitSpriteBlended(expSheet[frame], cx, cy, vfxLut8, alpha = alpha, scale = eScale)
    }
}
