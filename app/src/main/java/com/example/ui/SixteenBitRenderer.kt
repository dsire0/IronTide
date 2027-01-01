package com.example.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.example.battle.BattleSnapshot
import com.example.battle.ExplosionBurst
import com.example.battle.HardpointType
import com.example.battle.MunitionKind
import com.example.battle.ShipPhase
import com.example.battle.Side
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Dedicated 16-Bit Noita-Inspired Granular Pixel Renderer (270p Integer Grid).
 * Combines handcrafted palette-indexed pixel-art sprite sheets (warships, 9-angle rotating turrets,
 * 5-pitch aircraft, curling ocean waves, sculpted clouds, cratered moon, billowing smoke, angled
 * munitions, water geysers, and 6-frame arcade explosions) with a real-time additive pixel-grid
 * dynamic lighting pass and cascading showers of incandescent sparks, embers, and spray droplets.
 */
object SixteenBitRenderer {

    private const val TARGET_HEIGHT_PX = 270
    private val surface = PixelSurface()
    private val particles = NoitaParticlePool(capacity = 360)

    // Reusable palette LUTs (zero per-frame allocations)
    private val skyLut = IntArray(14)
    private val seaLut = IntArray(14)
    private val smokeLut = IntArray(14)
    private val vfxLut = IntArray(14)
    private val debrisLut = IntArray(14)

    internal val activeParticleCount: Int
        get() = particles.activeCount

    fun resetVisualState() {
        particles.reset()
    }

    fun DrawScope.render(snap: BattleSnapshot) {
        val metrics = GridMetrics.compute(size.width, size.height, TARGET_HEIGHT_PX, minPixelScale = 2)
        val grid = surface.obtain(metrics)
        renderToGrid(grid, snap)
        with(surface) { blit(metrics) }
    }

    fun renderToGrid(grid: PixelGrid, snap: BattleSnapshot) {
        particles.update(snap)

        val gridW = grid.width
        val gridH = grid.height
        val worldW = snap.worldWidth.coerceAtLeast(240f)
        val worldH = snap.worldHeight.coerceAtLeast(120f)
        val scaleX = gridW.toFloat() / worldW
        val scaleY = gridH.toFloat() / worldH
        val scale = scaleY
        val horizon = PixelGrid.snapToGrid(snap.horizonY * scaleY).coerceIn(48, gridH - 36)

        fun gx(wx: Float): Int = PixelGrid.snapToGrid(wx * scaleX)
        fun gy(wy: Float): Int = PixelGrid.snapToGrid(wy * scaleY)
        fun gs(wLen: Float): Int = PixelGrid.snapToGrid(wLen * scale)
        fun q(c: Color): Int = PixelGrid.quantize16Bit(c)

        val palette = SixteenBitPalette.resolve(snap.nightFactor, snap.duskFactor, snap.lightningFlash)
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

        val outlineDark = q(Color(0xFF060A12))
        val flashCore = q(SixteenBitPalette.fireCore)
        val fireYellow = q(Color(0xFFFFF084))
        val fireGold = q(SixteenBitPalette.fireGold)
        val fireOrange = q(SixteenBitPalette.fireAmber)
        val fireCrimson = q(SixteenBitPalette.fireVermilion)
        val flakBlack = q(PixelArtPalette.flakBlack)
        val sootMid = q(SixteenBitPalette.smokeSootMid)
        val lightningWhite = q(PixelArtPalette.lightningWhite)
        val lightningHalo = q(Color(0xFF70C8FF))
        val moonGlow = q(PixelArtPalette.moonGlow)
        val moonCrater = PixelGrid.lerpArgb(moonGlow, skyTop, 0.32f, true)
        val moonDeep = PixelGrid.lerpArgb(moonGlow, skyTop, 0.52f, true)
        val tracerBright = q(PixelArtPalette.tracerBright)
        val flareWarm = q(Color(0xFFFFDC7C))
        val flareCore = q(Color(0xFFFFFCE8))
        val searchlightCol = q(Color(0xFFD4EEFF))
        val white = q(Color.White)

        // Populate reusable fire / ordnance / explosion LUT
        vfxLut[PixelSpriteKit.IDX_OUTLINE] = outlineDark
        vfxLut[PixelSpriteKit.IDX_DEEP] = fireCrimson
        vfxLut[PixelSpriteKit.IDX_DARK] = fireOrange
        vfxLut[PixelSpriteKit.IDX_MID] = fireGold
        vfxLut[PixelSpriteKit.IDX_LIGHT] = fireYellow
        vfxLut[PixelSpriteKit.IDX_RIM] = flashCore
        vfxLut[PixelSpriteKit.IDX_CHAR] = q(Color(0xFF1E242E))
        vfxLut[PixelSpriteKit.IDX_GLASS] = q(Color(0xFFB4F0FF))
        vfxLut[PixelSpriteKit.IDX_PROP] = q(Color(0xFF98A8B8))

        // Populate reusable ocean / wave / geyser LUT
        seaLut[PixelSpriteKit.IDX_DARK] = seaDeep
        seaLut[PixelSpriteKit.IDX_MID] = seaMid
        seaLut[PixelSpriteKit.IDX_LIGHT] = seaLight
        seaLut[PixelSpriteKit.IDX_RIM] = seaFoam

        // 1. Clean Multi-Band 16-Bit Sky
        val skyBands = intArrayOf(
            skyTop,
            PixelGrid.lerpArgb(skyTop, skyMid, 0.25f, true),
            PixelGrid.lerpArgb(skyTop, skyMid, 0.55f, true),
            skyMid,
            PixelGrid.lerpArgb(skyMid, skyHorizon, 0.30f, true),
            PixelGrid.lerpArgb(skyMid, skyHorizon, 0.65f, true),
            skyHorizon
        )
        grid.fillBands(0, horizon, skyBands)
        if (snap.flareGlow > 0.03f) {
            grid.blendRect(0, 0, gridW, horizon, flareWarm, (snap.flareGlow * 0.20f).coerceAtMost(0.32f))
        }

        // Crisp Twinkling Stars, Handcrafted Cratered Pixel Moon, & Dusk Sun
        if (snap.nightFactor > 0.32f) {
            val starBright = q(Color(0xFFE8F4FF))
            val starDim = q(Color(0xFF8CA8CC))
            val starCount = (48 * ((snap.nightFactor - 0.32f) / 0.68f * (1f - snap.stormFactor * 0.45f)).coerceIn(0.2f, 1f)).roundToInt()
            for (i in 0 until starCount) {
                val sx = (i * 67 + 19) % gridW
                val sy = ((i * 31 + 11) % (horizon - 18).coerceAtLeast(18)) + 3
                val phase = ((snap.timeSec * 2.5f + i).toInt() % 6)
                if (phase != 0) {
                    grid.setPixel(sx, sy, if (i % 4 == 0 && phase > 2) starBright else starDim)
                }
            }
            val moonX = (gridW * 0.77f).roundToInt()
            val moonY = (horizon * 0.22f).roundToInt().coerceAtLeast(12)
            grid.blendDisc(moonX, moonY, 18, moonGlow, snap.nightFactor * 0.24f)
            skyLut[PixelSpriteKit.IDX_DARK] = moonDeep
            skyLut[PixelSpriteKit.IDX_MID] = moonCrater
            skyLut[PixelSpriteKit.IDX_LIGHT] = moonGlow
            skyLut[PixelSpriteKit.IDX_RIM] = white
            grid.blitSprite(PixelWorldAndVfxSprites.moon16, moonX, moonY, skyLut, scale = 1)
        }
        if (snap.duskFactor > 0.25f) {
            val sunX = (gridW * 0.50f).roundToInt()
            val sunY = horizon - 1
            grid.blendDisc(sunX, sunY - 2, 26, fireOrange, snap.duskFactor * 0.32f)
            grid.blitSprite(PixelWorldAndVfxSprites.duskSun16, sunX, sunY, vfxLut, clipMaxY = horizon, scale = 1)
        }

        // 2. Branched Electric Lightning Bolt
        if (snap.lightningFlash > 0.30f) {
            var lx = gx(snap.lightningBoltX)
            var ly = 0
            val seed = (snap.timeSec * 14f).toInt()
            while (ly < horizon - 4) {
                val seg = 8 + ((ly + seed) % 7)
                grid.blendRect(lx - 4, ly, 10, seg, lightningHalo, 0.34f)
                grid.fillRect(lx, ly, 2, seg, lightningWhite)
                if (ly > horizon / 3 && ((ly + seed) % 3 == 0)) {
                    val dirB = if ((ly + seed) % 2 == 0) 1 else -1
                    grid.drawLine(lx + dirB, ly + 2, lx + dirB * 9, ly + seg + 4, lightningHalo)
                }
                lx += if (((ly + seed) % 2) == 0) 4 else -4
                ly += seg
            }
        }

        // 3. Handcrafted Multi-Tone Billowing 16-Bit Pixel Clouds
        val cloudRim = PixelGrid.lerpArgb(cloudLight, white, 0.24f, true)
        val cloudMid = PixelGrid.lerpArgb(cloudLight, cloudDark, 0.45f, true)
        val cloudSprites = PixelWorldAndVfxSprites.clouds16
        for (idx in snap.clouds.indices) {
            val c = snap.clouds[idx]
            val cx = gx(c.x + c.width * 0.5f)
            val cy = gy(c.y + c.height * 0.5f)
            val cw = gs(c.width).coerceAtLeast(16)
            val cScale = (cw / 26).coerceIn(1, 2)
            if (c.layer == 0) {
                skyLut[PixelSpriteKit.IDX_DARK] = cloudDark
                skyLut[PixelSpriteKit.IDX_MID] = cloudMid
                skyLut[PixelSpriteKit.IDX_LIGHT] = cloudLight
                skyLut[PixelSpriteKit.IDX_RIM] = cloudRim
            } else {
                skyLut[PixelSpriteKit.IDX_DARK] = PixelGrid.lerpArgb(cloudDark, skyTop, 0.35f, true)
                skyLut[PixelSpriteKit.IDX_MID] = cloudDark
                skyLut[PixelSpriteKit.IDX_LIGHT] = cloudMid
                skyLut[PixelSpriteKit.IDX_RIM] = cloudLight
            }
            grid.blitSpriteBlended(
                cloudSprites[idx % cloudSprites.size],
                cx,
                cy,
                skyLut,
                alpha = if (c.layer == 0) 0.96f else 0.84f,
                flipX = (idx and 1) == 1,
                clipMaxY = horizon,
                scale = cScale
            )
        }

        // 3b. Clean Pixel-Locked Volumetric Night Searchlights
        if (snap.nightFactor > 0.30f) {
            val maxAlpha = ((snap.nightFactor - 0.30f) / 0.70f * 0.26f).coerceIn(0.06f, 0.28f)
            val beamLen = 162f * scale
            for (ship in snap.ships) {
                if (ship.phase != ShipPhase.FIGHTING || ship.isHardpointDestroyed(HardpointType.BRIDGE)) continue
                val dir = if (ship.side == Side.LEFT) 1f else -1f
                val ox = gx(ship.x + dir * (4f * ship.effectiveScale))
                val oy = gy(snap.horizonY + ship.waterlineOffsetY - 20f * ship.effectiveScale)
                grid.blendSearchlightCone(ox, oy, dir, ship.searchlightAngle, beamLen, 0.088f, searchlightCol, maxAlpha)
                grid.fillRect(ox, oy, 2, 2, white)
            }
        }

        // 3c. Handcrafted 2-Frame Swaying Parachute Star-Shell Flares
        skyLut[PixelSpriteKit.IDX_OUTLINE] = outlineDark
        skyLut[PixelSpriteKit.IDX_MID] = flareWarm
        skyLut[PixelSpriteKit.IDX_LIGHT] = q(Color(0xFFDCE4EE))
        skyLut[PixelSpriteKit.IDX_RIM] = flareCore
        skyLut[PixelSpriteKit.IDX_PROP] = q(Color(0xFF9EB0C4))
        for (f in snap.starShells) {
            val fx = gx(f.x)
            val fy = gy(f.y)
            if (f.deployed) {
                val rem = (1f - f.age / f.duration).coerceIn(0.15f, 1f)
                grid.blendDisc(fx, fy, (24f * rem).roundToInt().coerceAtLeast(8), flareWarm, 0.30f * rem)
                val swayFrame = ((snap.timeSec * 3.5f + f.x).toInt() and 1)
                grid.blitSprite(PixelAircraftAndOrdnanceSprites.flareCanopy16[swayFrame], fx, fy, skyLut)
            } else {
                grid.blitSprite(PixelAircraftAndOrdnanceSprites.apShell16[0], fx, fy, vfxLut)
            }
        }

        // 4. Handcrafted Curling Pixel-Art Ocean + Shimmering Reflections
        val abyss = q(Color(0xFF030812))
        val seaBands = intArrayOf(
            seaMid,
            PixelGrid.lerpArgb(seaMid, seaDeep, 0.50f, true),
            seaDeep,
            PixelGrid.lerpArgb(seaDeep, abyss, 0.35f, true),
            PixelGrid.lerpArgb(seaDeep, abyss, 0.65f, true),
            abyss
        )
        grid.fillBands(horizon, gridH, seaBands)

        // Pixel-stepped scrolling handcrafted curling wave crest sprites
        val seaH = (gridH - horizon).coerceAtLeast(30)
        val waveSprites = PixelWorldAndVfxSprites.waveCrest16
        val bands = 7
        for (b in 0 until bands) {
            val bandTop = horizon + 3 + (seaH * b / bands)
            val dir = if (b % 2 == 0) 1 else -1
            val speedPx = (7f + b * 2.2f) * (1f + snap.stormFactor * 0.45f)
            val stepW = 16 + b * 3
            val scrollPx = PixelGrid.snapToGrid(snap.timeSec * speedPx) * dir
            val phaseOffset = ((scrollPx % stepW) + stepW) % stepW
            seaLut[PixelSpriteKit.IDX_DARK] = if (b >= 4) PixelGrid.lerpArgb(seaDeep, abyss, 0.4f, true) else seaDeep
            seaLut[PixelSpriteKit.IDX_MID] = seaMid
            seaLut[PixelSpriteKit.IDX_LIGHT] = seaLight
            seaLut[PixelSpriteKit.IDX_RIM] = seaFoam
            var x = -stepW + phaseOffset
            while (x < gridW + stepW) {
                val worldWaveX = x - scrollPx
                val wave = sin(worldWaveX * 0.048f + b * 1.7f)
                if (wave > -0.15f) {
                    val off = PixelGrid.snapToGrid(wave * (1.2f + snap.stormFactor * 1.0f))
                    val frameIdx = when {
                        wave > 0.62f -> 2
                        wave > 0.30f -> 1
                        wave > 0.05f -> 0
                        else -> 3
                    }
                    grid.blitSpriteBlended(
                        waveSprites[frameIdx],
                        x + stepW / 2,
                        bandTop + off,
                        seaLut,
                        alpha = (0.58f + b * 0.06f).coerceAtMost(0.95f),
                        flipX = dir < 0
                    )
                }
                x += stepW
            }
        }

        // Rippling broken-pixel ocean reflections
        if (snap.nightFactor > 0.38f) {
            val moonX = (gridW * 0.77f).roundToInt()
            for (r in 0 until 9) {
                val ry = horizon + 3 + r * 7
                if (ry >= gridH) break
                val wob = (sin(snap.timeSec * 4.5f + r * 1.2f) * 3f).roundToInt()
                val rw = (13 - r).coerceAtLeast(3)
                grid.blendRect(moonX - rw / 2 + wob, ry, rw, 1, moonGlow, 0.32f * snap.nightFactor)
            }
        }
        if (snap.duskFactor > 0.28f) {
            val sunX = (gridW * 0.50f).roundToInt()
            for (r in 0 until 10) {
                val ry = horizon + 2 + r * 6
                if (ry >= gridH) break
                val wob = (sin(snap.timeSec * 5.2f + r) * 3.5f).roundToInt()
                val rw = (22 - r * 1.6f).roundToInt().coerceAtLeast(4)
                grid.blendRect(sunX - rw / 2 + wob, ry, rw, 1, if (r < 3) fireGold else fireOrange, snap.duskFactor * 0.62f)
            }
        }
        for (f in snap.starShells) {
            if (!f.deployed) continue
            val rem = (1f - f.age / f.duration).coerceIn(0.15f, 1f)
            val fx = gx(f.x)
            for (r in 0 until 10) {
                val ry = horizon + 3 + r * 6
                if (ry >= gridH) break
                val wob = (sin(snap.timeSec * 6f + r * 1.3f) * 3.5f).roundToInt()
                val w = (18 - r * 1.5f).roundToInt().coerceAtLeast(3)
                grid.blendRect(fx - w / 2 + wob, ry, w, 1, flareWarm, rem * 0.38f)
            }
        }
        for (ship in snap.ships) {
            if (ship.fires.isEmpty()) continue
            val shipWater = gy(snap.horizonY + ship.waterlineOffsetY)
            val dir = if (ship.side == Side.LEFT) 1f else -1f
            for (fire in ship.fires) {
                val fx = gx(ship.x + fire.offsetX * dir * ship.effectiveScale)
                val a = (0.30f + snap.nightFactor * 0.32f).coerceIn(0.25f, 0.65f)
                for (r in 0 until 4) {
                    val ry = shipWater + 3 + r * 3
                    if (ry >= gridH) break
                    val wob = (sin(snap.timeSec * 8f + r + fire.phase) * 2f).roundToInt()
                    grid.blendRect(fx - 3 + wob, ry, (8 - r).coerceAtLeast(2), 1, fireOrange, a)
                }
            }
        }
        for (e in snap.explosions) {
            if (e.isFlak) continue
            val t = (e.age / e.duration).coerceIn(0f, 1f)
            val fade = (1f - t) * (0.45f + snap.nightFactor * 0.35f)
            val ex = gx(e.x)
            for (r in 0 until 7) {
                val ry = horizon + 4 + r * 6
                if (ry >= gridH) break
                val wob = (sin(snap.timeSec * 9f + r) * 3f).roundToInt()
                val w = ((16 - r * 2) * (1f - t * 0.45f)).roundToInt().coerceAtLeast(3)
                grid.blendRect(ex - w / 2 + wob, ry, w, 1, fireOrange, fade)
            }
        }

        // 4b. Handcrafted Floating Wreckage & Iridescent Oil Slick Sprites
        debrisLut[PixelSpriteKit.IDX_OUTLINE] = outlineDark
        debrisLut[PixelSpriteKit.IDX_DEEP] = q(Color(0xFF0A0F18))
        debrisLut[PixelSpriteKit.IDX_DARK] = q(Color(0xFF28303C))
        debrisLut[PixelSpriteKit.IDX_MID] = q(Color(0xFF424E5E))
        debrisLut[PixelSpriteKit.IDX_LIGHT] = q(Color(0xFF68788A))
        debrisLut[PixelSpriteKit.IDX_RIM] = q(Color(0xFF98A8B8))
        debrisLut[PixelSpriteKit.IDX_WARM_WOOD] = q(Color(0xFF9C7B52))
        debrisLut[PixelSpriteKit.IDX_GLASS] = q(Color(0xFF42708C))
        val wreckSprites = PixelAircraftAndOrdnanceSprites.wreckage16
        val deckFires = PixelWorldAndVfxSprites.deckFire16
        for (idx in snap.wreckage.indices) {
            val w = snap.wreckage[idx]
            val alpha = (1f - (w.age / w.duration) * 0.85f).coerceIn(0.15f, 1f)
            val bobY = sin(w.bobPhase) * 0.9f
            val wx = gx(w.x)
            val wy = gy(w.waterlineY + bobY)
            if (w.isOilSlick) {
                grid.blitSpriteBlended(PixelAircraftAndOrdnanceSprites.oilSlick16, wx, wy, debrisLut, alpha * 0.72f)
            } else {
                val variant = (idx + w.width.roundToInt()) % wreckSprites.size
                grid.blitSpriteBlended(wreckSprites[variant], wx, wy, debrisLut, alpha, flipX = (idx and 1) == 1)
                if (w.burning) {
                    val fFrame = ((snap.timeSec * 11f + w.bobPhase * 2f).toInt() and 3)
                    grid.blitSprite(deckFires[fFrame], wx, wy - 2, vfxLut)
                }
            }
        }

        // 5. Handcrafted 5-Pitch Integer-Scaled 16-Bit Aircraft Sprites
        for (a in snap.aircraft) {
            NoitaShipRenderer.drawAircraft(grid, a, gx(a.x), gy(a.y), scaleY, snap.nightFactor, snap.lightningFlash)
        }

        // 6. Handcrafted / Voxel Billowing Smoke Clouds (lit later by dynamic light pass)
        val vfxVoxel = VoxelSpriteBank.tier(hiRes = true)
        val smokeDarkDeep = q(Color(0xFF141820))
        val smokeDarkBody = q(SixteenBitPalette.smokeSootMid)
        val smokeDarkRim = q(SixteenBitPalette.smokeSootRim)
        val smokeLightDeep = q(Color(0xFF566474))
        val smokeLightBody = q(SixteenBitPalette.smokeCoolLight)
        val smokeLightRim = q(SixteenBitPalette.smokeCoolRim)
        val smokeSprites = PixelWorldAndVfxSprites.smokePuff16
        for (idx in snap.smoke.indices) {
            val s = snap.smoke[idx]
            val prog = (s.age / s.duration).coerceIn(0f, 1f)
            val spScale = (gs(s.size) / 7).coerceIn(1, 2)
            val alpha = ((1f - prog) * if (s.dark) 0.80f else 0.56f).coerceIn(0.10f, 0.84f)
            if (vfxVoxel != null && s.dark) {
                val frame = (prog * vfxVoxel.smokePlume.size).toInt().coerceIn(0, vfxVoxel.smokePlume.size - 1)
                grid.blitRgbaSprite(
                    vfxVoxel.smokePlume[frame],
                    gx(s.x),
                    gy(s.y),
                    flipX = (idx and 1) == 1,
                    alpha = alpha,
                    scale = spScale
                )
            } else {
                val frame = (prog * smokeSprites.size).toInt().coerceIn(0, smokeSprites.size - 1)
                if (s.dark) {
                    smokeLut[PixelSpriteKit.IDX_DARK] = smokeDarkDeep
                    smokeLut[PixelSpriteKit.IDX_MID] = smokeDarkBody
                    smokeLut[PixelSpriteKit.IDX_LIGHT] = smokeDarkRim
                } else {
                    smokeLut[PixelSpriteKit.IDX_DARK] = smokeLightDeep
                    smokeLut[PixelSpriteKit.IDX_MID] = smokeLightBody
                    smokeLut[PixelSpriteKit.IDX_LIGHT] = smokeLightRim
                }
                grid.blitSpriteBlended(
                    smokeSprites[frame],
                    gx(s.x),
                    gy(s.y),
                    smokeLut,
                    alpha = alpha,
                    flipX = (idx and 1) == 1,
                    scale = spScale
                )
            }
        }

        // 7. Dedicated Handcrafted 16-Bit Warships & Smooth 9-Angle Rotating Turrets
        val sortedShips = snap.ships.sortedBy { it.waterlineOffsetY }
        for (ship in sortedShips) {
            NoitaShipRenderer.drawWarship(
                grid = grid,
                ship = ship,
                horizonY = snap.horizonY,
                timeSec = snap.timeSec,
                scaleX = scaleX,
                scaleY = scaleY,
                palette = palette,
                nightFactor = snap.nightFactor
            )
        }

        // 8. Directional Muzzle Flashes (Voxel Sheet Row 1 / Procedural Fallback)
        val muzzleSprites = PixelWorldAndVfxSprites.muzzleFlash16
        for (m in snap.muzzleFlashes) {
            val t = (m.age / m.duration).coerceIn(0f, 1f)
            val mScale = if (m.size >= 7f) 2 else 1
            if (vfxVoxel != null) {
                val frame = (t * 5f).toInt().coerceIn(0, 4)
                grid.blitRgbaSprite(vfxVoxel.muzzleFlash[frame], gx(m.x), gy(m.y), flipX = m.dirX < 0f, scale = mScale)
            } else {
                val frame = (t * muzzleSprites.size).toInt().coerceIn(0, muzzleSprites.size - 1)
                grid.blitSprite(muzzleSprites[frame], gx(m.x), gy(m.y), vfxLut, flipX = m.dirX < 0f, scale = mScale)
            }
        }

        // 9. Voxel / Handcrafted Pixel-Art Munitions (All 8 Types)
        val torpFrame = ((snap.timeSec * 12f).toInt() and 1)
        val rocketFrame = ((snap.timeSec * 18f).toInt() and 1)
        val mortarFrame = ((snap.timeSec * 10f).toInt() and 1)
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
                    grid.blendLine(pxPrev, pyPrev, x, y, fireOrange, 0.72f)
                    if (voxelOrd != null) {
                        grid.blitRgbaSprite(voxelOrd.sprite, x, y, flipX = voxelOrd.flipX)
                    } else {
                        grid.blitSprite(PixelAircraftAndOrdnanceSprites.apShell16[angIdx], x, y, vfxLut, flipX = flipX)
                    }
                }
                MunitionKind.HE_SALVO -> {
                    grid.blendLine(pxPrev, pyPrev, x, y, fireCrimson, 0.78f)
                    if (voxelOrd != null) {
                        grid.blitRgbaSprite(voxelOrd.sprite, x, y, flipX = voxelOrd.flipX)
                    } else {
                        grid.blitSprite(PixelAircraftAndOrdnanceSprites.heSalvo16[angIdx], x, y, vfxLut, flipX = flipX)
                    }
                }
                MunitionKind.TORPEDO -> {
                    val dir = if (p.vx >= 0f) 1 else -1
                    grid.blendRect(x - dir * 16, y, 8, 1, seaFoam, 0.55f)
                    if (voxelOrd != null) {
                        grid.blitRgbaSprite(voxelOrd.sprite, x, y, flipX = voxelOrd.flipX)
                    } else {
                        grid.blitSprite(PixelAircraftAndOrdnanceSprites.torpedo16[torpFrame], x, y, vfxLut, flipX = flipX)
                    }
                }
                MunitionKind.ROCKET -> {
                    grid.blendLine(pxPrev, pyPrev, x, y, vfxLut[PixelSpriteKit.IDX_GLASS], 0.78f)
                    if (voxelOrd != null) {
                        grid.blitRgbaSprite(voxelOrd.sprite, x, y, flipX = voxelOrd.flipX)
                    } else {
                        grid.blitSprite(PixelAircraftAndOrdnanceSprites.rocket16[angIdx][rocketFrame], x, y, vfxLut, flipX = flipX)
                    }
                }
                MunitionKind.MORTAR -> {
                    grid.blendPixel(pxPrev, pyPrev, fireOrange, 0.75f)
                    if (voxelOrd != null) {
                        grid.blitRgbaSprite(voxelOrd.sprite, x, y, flipX = voxelOrd.flipX)
                    } else {
                        grid.blitSprite(PixelAircraftAndOrdnanceSprites.mortar16[mortarFrame], x, y, vfxLut)
                    }
                }
                MunitionKind.BOMB -> {
                    grid.blitSprite(PixelAircraftAndOrdnanceSprites.bomb16, x, y, vfxLut)
                }
                MunitionKind.AA_FLAK -> {
                    grid.drawLine(pxPrev, pyPrev, x, y, tracerBright)
                    grid.setPixel(x, y, flashCore)
                }
                MunitionKind.AIR_TRACER -> {
                    grid.drawLine(pxPrev, pyPrev, x, y, fireGold)
                    grid.setPixel(x, y, flashCore)
                }
            }
        }

        // 10. Foreground Rolling Handcrafted Wave Crest Strip
        val fgY = gy(snap.horizonY + 41f)
        if (fgY < gridH + 4) {
            seaLut[PixelSpriteKit.IDX_DARK] = seaDeep
            seaLut[PixelSpriteKit.IDX_MID] = seaMid
            seaLut[PixelSpriteKit.IDX_LIGHT] = seaLight
            seaLut[PixelSpriteKit.IDX_RIM] = seaFoam
            val fgScroll = PixelGrid.snapToGrid(snap.timeSec * 22f)
            val fgPhase = ((-fgScroll % 16) + 16) % 16
            val fgSprites = PixelWorldAndVfxSprites.fgWave16
            var x = -16 + fgPhase
            var tileIdx = 0
            while (x < gridW + 16) {
                val wave = sin((x + fgScroll) * 0.05f + 4.1f)
                val off = PixelGrid.snapToGrid(wave * (1.4f + snap.stormFactor * 1.0f))
                grid.blitSprite(fgSprites[(tileIdx + (snap.timeSec * 3f).toInt()) and 1], x + 8, fgY + off, seaLut)
                x += 16
                tileIdx++
            }
        }

        // 11. Cascading Water Geysers (Voxel Sheet Row 0 / Procedural Fallback)
        val plumeSprites = PixelWorldAndVfxSprites.waterPlume16
        val nightTint = 0x1E3C66
        val nightAmt = (snap.nightFactor * 0.30f).coerceIn(0f, 0.32f)
        val waterBright = (1f - snap.nightFactor * 0.32f).coerceIn(0.65f, 1f)
        for (w in snap.waterPlumes) {
            val t = (w.age / w.duration).coerceIn(0f, 1f)
            val pScale = if (gs(w.maxHeight) >= 18) 2 else 1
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
                grid.blitSprite(plumeSprites[frame], gx(w.x), gy(w.y), seaLut, scale = pScale)
            }
        }

        // 12. Voxel / Handcrafted Pixel Explosions, Magazine Pillars & AA Flak
        for (e in snap.explosions) {
            drawNoitaExplosion(grid, e, gx(e.x), gy(e.y), scale, fireGold, flakBlack, sootMid, white, vfxVoxel)
        }

        // 13. Storm Rain (drawn BEFORE dynamic light pass so firelight illuminates nearby rain!)
        if (snap.stormFactor > 0.35f) {
            val count = (snap.rain.size * ((snap.stormFactor - 0.3f) / 0.7f)).toInt().coerceIn(0, snap.rain.size)
            for (i in 0 until count) {
                val r = snap.rain[i]
                grid.blendLine(gx(r.x), gy(r.y), gx(r.x - r.length * 0.32f), gy(r.y + r.length), rainCol, 0.52f)
            }
        }

        // 14. NOITA DYNAMIC PIXEL-GRID LIGHTING PASS
        val nightBoost = 0.72f + snap.nightFactor * 0.45f
        for (m in snap.muzzleFlashes) {
            val t = (m.age / m.duration).coerceIn(0f, 1f)
            grid.addRadialLight(gx(m.x), gy(m.y), (gs(m.size) * 4.5f).roundToInt().coerceIn(14, 42), 0xFFAA40, (1f - t) * 0.65f * nightBoost)
        }
        for (e in snap.explosions) {
            if (e.isFlak) continue
            val t = (e.age / e.duration).coerceIn(0f, 1f)
            val rad = (gs(e.maxRadius) * (if (e.isMagazineBlast) 5.2f else 3.8f)).roundToInt().coerceIn(16, 95)
            val power = (1f - t * t) * (if (e.isMagazineBlast) 0.92f else 0.62f) * nightBoost
            grid.addRadialLight(gx(e.x), gy(e.y), rad, 0xFF9030, power)
        }
        for (f in snap.starShells) {
            if (!f.deployed) continue
            val rem = (1f - f.age / f.duration).coerceIn(0.1f, 1f)
            grid.addRadialLight(gx(f.x), gy(f.y), 52, 0xFFE290, rem * 0.45f * nightBoost)
        }
        for (ship in snap.ships) {
            val dir = if (ship.side == Side.LEFT) 1f else -1f
            val baseWater = snap.horizonY + ship.waterlineOffsetY
            for (fire in ship.fires) {
                val flicker = 0.85f + 0.15f * sin(snap.timeSec * 16f + fire.phase)
                val fx = gx(ship.x + fire.offsetX * dir * ship.effectiveScale)
                val fy = gy(baseWater + fire.offsetY * ship.effectiveScale - 2f)
                grid.addRadialLight(fx, fy, 16, 0xFF6818, 0.42f * flicker * nightBoost)
            }
        }
        for (p in snap.projectiles) {
            if (p.kind == MunitionKind.AP_SHELL || p.kind == MunitionKind.ROCKET || p.kind == MunitionKind.HE_SALVO) {
                val lightCol = if (p.kind == MunitionKind.ROCKET) 0x70D8FF else 0xFFA848
                grid.addRadialLight(gx(p.x), gy(p.y), 11, lightCol, 0.32f * nightBoost)
            }
        }

        // 15. Granular Falling Sparks, Embers, Charred Debris & Water Spray
        particles.render(grid, scaleX, scaleY, seaFoam, seaLight)
    }

    private fun drawNoitaExplosion(
        grid: PixelGrid,
        e: ExplosionBurst,
        cx: Int,
        cy: Int,
        scale: Float,
        fireGold: Int,
        flakBlack: Int,
        sootMid: Int,
        white: Int,
        vfxVoxel: VoxelSpriteBank.TierAssets?
    ) {
        val t = (e.age / e.duration).coerceIn(0f, 1f)
        val rad = (e.maxRadius * scale * sin(t * PI.toFloat() * 0.85f + 0.25f)).roundToInt().coerceAtLeast(2)

        if (e.isFlak) {
            if (vfxVoxel != null) {
                val frame = (3 + t * 5f).toInt().coerceIn(3, 7)
                grid.blitRgbaSprite(vfxVoxel.muzzleFlash[frame], cx, cy, alpha = (1f - t * 0.45f).coerceIn(0.30f, 0.95f))
                return
            }
            val flakSheet = PixelWorldAndVfxSprites.flakPuff16
            val frame = (t * flakSheet.size).toInt().coerceIn(0, flakSheet.size - 1)
            val savedOutline = vfxLut[PixelSpriteKit.IDX_OUTLINE]
            val savedChar = vfxLut[PixelSpriteKit.IDX_CHAR]
            vfxLut[PixelSpriteKit.IDX_OUTLINE] = flakBlack
            vfxLut[PixelSpriteKit.IDX_CHAR] = sootMid
            val fScale = if (e.maxRadius * scale >= 7f) 2 else 1
            grid.blitSpriteBlended(flakSheet[frame], cx, cy, vfxLut, alpha = (1f - t * 0.55f).coerceIn(0.30f, 0.95f), scale = fScale)
            vfxLut[PixelSpriteKit.IDX_OUTLINE] = savedOutline
            vfxLut[PixelSpriteKit.IDX_CHAR] = savedChar
            return
        }

        val alpha = (1f - t * t * 0.55f).coerceIn(0.30f, 1f)
        if (vfxVoxel != null) {
            if (e.isMagazineBlast) {
                val frame = (t * vfxVoxel.magazineBlast.size).toInt().coerceIn(0, vfxVoxel.magazineBlast.size - 1)
                val mScale = if (e.maxRadius * scale >= 22f) 2 else 1
                if (t < 0.50f) {
                    grid.drawCircleOutline(cx, cy, (rad * (1.25f + t)).roundToInt(), white)
                }
                val magAlpha = if (t < 0.80f) 1f else (1f - (t - 0.80f) * 2.5f).coerceIn(0.45f, 1f)
                grid.blitRgbaSprite(vfxVoxel.magazineBlast[frame], cx, cy + 4, alpha = magAlpha, scale = mScale)
                return
            }
            val frame = (t * vfxVoxel.shellExplosion.size).toInt().coerceIn(0, vfxVoxel.shellExplosion.size - 1)
            val eScale = if (e.maxRadius * scale >= 15f) 2 else 1
            if (t < 0.45f) {
                grid.drawCircleOutline(cx, cy, (rad * (1.05f + t * 0.6f)).roundToInt(), fireGold)
            }
            grid.blitRgbaSprite(vfxVoxel.shellExplosion[frame], cx, cy, alpha = alpha, scale = eScale)
            return
        }

        if (e.isMagazineBlast) {
            val pillarSheet = PixelWorldAndVfxSprites.magazinePillar16
            val pFrame = (t * pillarSheet.size).toInt().coerceIn(0, pillarSheet.size - 1)
            val pScale = (e.maxRadius * scale / 8f).roundToInt().coerceIn(2, 3)
            if (t < 0.55f) {
                grid.drawCircleOutline(cx, cy, (rad * (1.35f + t * 1.15f)).roundToInt(), white)
            }
            grid.blitSpriteBlended(pillarSheet[pFrame], cx, cy + 2, vfxLut, alpha = alpha, scale = pScale)
        }

        if (t < 0.58f) {
            grid.drawCircleOutline(cx, cy, (rad * (1.12f + t * 0.72f)).roundToInt(), fireGold)
        }

        val expSheet = PixelWorldAndVfxSprites.explosion16
        val frame = (t * expSheet.size).toInt().coerceIn(0, expSheet.size - 1)
        val eScale = (e.maxRadius * scale / 7.5f).roundToInt().coerceIn(1, 3)
        grid.blitSpriteBlended(expSheet[frame], cx, cy, vfxLut, alpha = alpha, scale = eScale)
    }
}
