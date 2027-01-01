package com.example.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.example.battle.Aircraft
import com.example.battle.AircraftKind
import com.example.battle.BattleShipState
import com.example.battle.BattleSnapshot
import com.example.battle.HardpointType
import com.example.battle.MunitionKind
import com.example.battle.ShipPhase
import com.example.battle.Side
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Zero-allocation fixed-capacity granular pixel particle pool for the 16-Bit Noita-inspired engine.
 * Simulates incandescent explosion sparks, buoyant embers drifting off deck fires, tumbling
 * charred steel debris, and ocean spray droplets strictly in pixel-art visual space.
 */
internal class NoitaParticlePool(private val capacity: Int = 360) {

    companion object {
        const val KIND_SPARK = 0
        const val KIND_EMBER = 1
        const val KIND_DEBRIS = 2
        const val KIND_SPRAY = 3
    }

    private val alive = BooleanArray(capacity)
    private val kind = IntArray(capacity)
    private val x = FloatArray(capacity)
    private val y = FloatArray(capacity)
    private val vx = FloatArray(capacity)
    private val vy = FloatArray(capacity)
    private val age = FloatArray(capacity)
    private val life = FloatArray(capacity)
    private val waterLimitY = FloatArray(capacity)

    private var cursor = 0
    private var lastTimeSec = -1f
    private var rngState = 0x5EED16B1
    var activeCount: Int = 0
        private set

    fun reset() {
        alive.fill(false)
        lastTimeSec = -1f
        activeCount = 0
    }

    private fun nextRand(): Float {
        // Fast deterministic xorshift32 (0 allocs)
        var s = rngState
        s = s xor (s shl 13)
        s = s xor (s ushr 17)
        s = s xor (s shl 5)
        rngState = s
        return ((s ushr 1) and 0x7FFFFFFF) / 2147483647f
    }

    private fun spawn(px: Float, py: Float, pvx: Float, pvy: Float, pLife: Float, pKind: Int, pWaterY: Float) {
        val i = cursor
        cursor = (cursor + 1) % capacity
        alive[i] = true
        kind[i] = pKind
        x[i] = px
        y[i] = py
        vx[i] = pvx
        vy[i] = pvy
        age[i] = 0f
        life[i] = pLife
        waterLimitY[i] = pWaterY
    }

    fun update(snap: BattleSnapshot) {
        val dt = when {
            lastTimeSec < 0f || snap.timeSec < lastTimeSec || (snap.timeSec - lastTimeSec) > 1.5f -> {
                if (snap.timeSec < lastTimeSec) alive.fill(false)
                0.016f
            }
            else -> (snap.timeSec - lastTimeSec).coerceIn(0.001f, 0.05f)
        }
        lastTimeSec = snap.timeSec

        val horizon = snap.horizonY

        // 1. Emit sparks & debris from young explosions and magazine blasts
        for (e in snap.explosions) {
            if (e.isFlak) continue
            val t = e.age / e.duration
            if (t < 0.28f) {
                val burst = if (e.isMagazineBlast) 6 else 2
                repeat(burst) {
                    val ang = -0.15f - nextRand() * 2.85f
                    val spd = (if (e.isMagazineBlast) 34f else 22f) * (0.45f + nextRand() * 1.1f)
                    val isDebris = nextRand() < 0.28f
                    spawn(
                        px = e.x + (nextRand() - 0.5f) * 3f,
                        py = e.y + (nextRand() - 0.5f) * 2f,
                        pvx = cos(ang) * spd,
                        pvy = sin(ang) * spd - (if (e.isMagazineBlast) 16f else 6f),
                        pLife = if (isDebris) 1.0f + nextRand() * 0.9f else 0.55f + nextRand() * 0.85f,
                        pKind = if (isDebris) KIND_DEBRIS else KIND_SPARK,
                        pWaterY = (e.y + 18f).coerceAtLeast(horizon + 12f)
                    )
                }
            }
        }

        // 2. Emit hot powder sparks from fresh cannon muzzle flashes
        for (m in snap.muzzleFlashes) {
            if (m.age < 0.06f) {
                repeat(2) {
                    val spread = (nextRand() - 0.5f) * 14f
                    spawn(
                        px = m.x,
                        py = m.y,
                        pvx = m.dirX * (22f + nextRand() * 24f),
                        pvy = -6f + spread,
                        pLife = 0.25f + nextRand() * 0.35f,
                        pKind = KIND_SPARK,
                        pWaterY = horizon + 36f
                    )
                }
            }
        }

        // 3. Emit drifting embers from deck fires & destroyed hardpoints
        for (ship in snap.ships) {
            val worldYaw = PixelShipSprites.worldYawOf(ship.side, ship.headingAngle)
            val baseWater = horizon + ship.waterlineOffsetY
            for (fire in ship.fires) {
                if (nextRand() < dt * 7.5f) {
                    val fLocalX = fire.offsetX * ship.effectiveScale
                    val fx = ship.x + PixelShip3DBuilder.projectOffsetX(worldYaw, fLocalX)
                    val fy = baseWater + PixelShip3DBuilder.projectOffsetY(worldYaw, fLocalX, fire.offsetY * ship.effectiveScale, hiRes = true) - 3f
                    spawn(
                        px = fx + (nextRand() - 0.5f) * 2f,
                        py = fy,
                        pvx = (nextRand() - 0.35f) * 8f,
                        pvy = -10f - nextRand() * 14f,
                        pLife = 1.1f + nextRand() * 1.4f,
                        pKind = KIND_EMBER,
                        pWaterY = baseWater + 4f
                    )
                }
            }
            if (ship.isHardpointDestroyed(HardpointType.BRIDGE) || ship.isHardpointDestroyed(HardpointType.FUNNEL)) {
                if (nextRand() < dt * 5f) {
                    spawn(
                        px = ship.x + (nextRand() - 0.5f) * 16f,
                        py = baseWater - 12f * ship.effectiveScale,
                        pvx = (nextRand() - 0.4f) * 7f,
                        pvy = -12f - nextRand() * 10f,
                        pLife = 1.2f + nextRand() * 1.2f,
                        pKind = KIND_EMBER,
                        pWaterY = baseWater + 4f
                    )
                }
            }
        }

        // 4. Emit liquid water spray droplets from plumes & torpedoes
        for (w in snap.waterPlumes) {
            if (w.age < w.duration * 0.55f && nextRand() < dt * 26f) {
                spawn(
                    px = w.x + (nextRand() - 0.5f) * 4f,
                    py = w.y - w.maxHeight * (0.3f + nextRand() * 0.5f),
                    pvx = (nextRand() - 0.5f) * 16f,
                    pvy = -14f - nextRand() * 16f,
                    pLife = 0.65f + nextRand() * 0.55f,
                    pKind = KIND_SPRAY,
                    pWaterY = w.y + 1f
                )
            }
        }
        for (p in snap.projectiles) {
            if (p.kind == MunitionKind.TORPEDO && nextRand() < dt * 16f) {
                spawn(
                    px = p.x,
                    py = p.y - 0.5f,
                    pvx = -p.vx * 0.15f + (nextRand() - 0.5f) * 5f,
                    pvy = -5f - nextRand() * 6f,
                    pLife = 0.32f + nextRand() * 0.25f,
                    pKind = KIND_SPRAY,
                    pWaterY = p.y + 1f
                )
            }
        }

        // 5. Integrate active granular particles
        var count = 0
        for (i in 0 until capacity) {
            if (!alive[i]) continue
            age[i] += dt
            if (age[i] >= life[i]) {
                alive[i] = false
                continue
            }
            when (kind[i]) {
                KIND_SPARK -> {
                    vy[i] += 46f * dt
                    vx[i] *= (1f - 0.55f * dt).coerceAtLeast(0.5f)
                }
                KIND_DEBRIS -> {
                    vy[i] += 54f * dt
                    vx[i] *= (1f - 0.25f * dt).coerceAtLeast(0.5f)
                }
                KIND_EMBER -> {
                    // Buoyant turbulent rise in sea breeze
                    vx[i] += sin(snap.timeSec * 4.5f + i) * 7f * dt
                    vy[i] -= 3.5f * dt
                    vx[i] *= (1f - 0.35f * dt).coerceAtLeast(0.5f)
                }
                KIND_SPRAY -> {
                    vy[i] += 58f * dt
                }
            }
            x[i] += vx[i] * dt
            y[i] += vy[i] * dt
            if (y[i] > waterLimitY[i] && kind[i] != KIND_EMBER) {
                alive[i] = false
                continue
            }
            count++
        }
        activeCount = count
    }

    fun render(
        grid: PixelGrid,
        scaleX: Float,
        scaleY: Float,
        seaFoamCol: Int,
        seaLightCol: Int
    ) {
        val whiteHot = PixelGrid.quantize16Bit(SixteenBitPalette.fireCore)
        val goldHot = PixelGrid.quantize16Bit(SixteenBitPalette.fireGold)
        val orangeHot = PixelGrid.quantize16Bit(SixteenBitPalette.fireAmber)
        val emberRed = PixelGrid.quantize16Bit(SixteenBitPalette.fireVermilion)
        val charDark = PixelGrid.quantize16Bit(Color(0xFF1A1E24))

        for (i in 0 until capacity) {
            if (!alive[i]) continue
            val t = (age[i] / life[i]).coerceIn(0f, 1f)
            val px = PixelGrid.snapToGrid(x[i] * scaleX)
            val py = PixelGrid.snapToGrid(y[i] * scaleY)
            when (kind[i]) {
                KIND_SPARK -> {
                    val col = when {
                        t < 0.20f -> whiteHot
                        t < 0.48f -> goldHot
                        t < 0.78f -> orangeHot
                        else -> emberRed
                    }
                    grid.setPixel(px, py, col)
                    if (t < 0.45f) {
                        val tx = PixelGrid.snapToGrid((x[i] - vx[i] * 0.025f) * scaleX)
                        val ty = PixelGrid.snapToGrid((y[i] - vy[i] * 0.025f) * scaleY)
                        grid.blendPixel(tx, ty, orangeHot, 0.55f)
                    }
                }
                KIND_EMBER -> {
                    val col = if (t < 0.45f) orangeHot else emberRed
                    grid.blendPixel(px, py, col, (1f - t * 0.75f).coerceIn(0.25f, 1f))
                }
                KIND_DEBRIS -> {
                    grid.setPixel(px, py, charDark)
                    if (t < 0.45f) grid.blendPixel(px, py - 1, orangeHot, 0.5f * (1f - t * 2f))
                }
                KIND_SPRAY -> {
                    grid.blendPixel(px, py, if (t < 0.5f) seaFoamCol else seaLightCol, (1f - t * 0.8f).coerceIn(0.2f, 0.9f))
                }
            }
        }
    }
}

/**
 * Dedicated Sculpted Textured Warship & Aircraft Renderer for the 16-Bit Noita-Inspired Engine.
 * Draws per-pixel riveted steel texture, scorched blast charring around damage, angled clipper bows,
 * sloped armored turrets, elevated twin/triple gun barrels, tripod masts & rigging, and 1px shadow outlines.
 */
internal object NoitaShipRenderer {

    // Reusable palette LUTs (zero per-frame allocations)
    private val lut16 = IntArray(14)
    private val fireLut16 = IntArray(14)
    private val wakeLut16 = IntArray(14)
    private val airLut16 = IntArray(14)

    /**
     * Quantizes continuous world-to-grid sprite scale into crisp 0.25x rational steps
     * for fire/wake offsets while ship hulls, turrets, and aircraft blit at strict integer pixel scale.
     */
    internal fun quantizeSpriteScale(rawScale: Float): Float =
        (rawScale * 4f).roundToInt().coerceAtLeast(2) * 0.25f

    fun drawWarship(
        grid: PixelGrid,
        ship: BattleShipState,
        horizonY: Float,
        timeSec: Float,
        scaleX: Float,
        scaleY: Float,
        palette: BattlePalette,
        nightFactor: Float
    ) {
        val isLeft = ship.side == Side.LEFT
        val worldYaw = PixelShipSprites.worldYawOf(ship.side, ship.headingAngle)
        val bowFacingRight = cos(worldYaw) >= 0f
        val sideDir = if (isLeft) 1 else -1
        val s = quantizeSpriteScale(ship.effectiveScale * scaleY)
        val spriteScale = scaleY.roundToInt().coerceIn(1, 2)
        val bobPx = PixelGrid.snapToGrid(sin(ship.bobPhase) * 1.05f * ship.depthScale * scaleY)
        val sinkPx = PixelGrid.snapToGrid(ship.sinkProgress * 29f * ship.effectiveScale * scaleY)
        val cx = PixelGrid.snapToGrid(ship.x * scaleX)
        val waterPx = PixelGrid.snapToGrid((horizonY + ship.waterlineOffsetY) * scaleY)
        val baseY = waterPx + bobPx + sinkPx

        val rawLight = if (isLeft) palette.leftHullLight else palette.rightHullLight
        val rawMid = if (isLeft) palette.leftHullMid else palette.rightHullMid
        val rawDark = if (isLeft) palette.leftHullDark else palette.rightHullDark
        val (tintCol, tintAmt) = when (ship.shipClass) {
            com.example.battle.ShipClass.IOWA, com.example.battle.ShipClass.HEAVY_CRUISER, com.example.battle.ShipClass.FLETCHER_DESTROYER ->
                Color(0xFF3E648E) to 0.24f // USN Measure-22 ocean blue-grey
            com.example.battle.ShipClass.KING_GEORGE_V, com.example.battle.ShipClass.COUNTY_CRUISER,
            com.example.battle.ShipClass.FRIGATE, com.example.battle.ShipClass.CORVETTE ->
                Color(0xFFB4CAD8) to 0.22f // Royal Navy North Atlantic pale Admiralty grey
            com.example.battle.ShipClass.YAMATO, com.example.battle.ShipClass.TAKAO, com.example.battle.ShipClass.KAGERO_DESTROYER ->
                Color(0xFF424A52) to 0.28f // IJN Kure Arsenal dark gunmetal slate
            com.example.battle.ShipClass.BISMARCK, com.example.battle.ShipClass.SCHARNHORST, com.example.battle.ShipClass.Z_DESTROYER ->
                Color(0xFFD0D4DC) to 0.20f // Kriegsmarine pale Baltic steel
        }
        val baseLight = lerp(rawLight, tintCol, tintAmt)
        val baseMid = lerp(rawMid, tintCol, tintAmt)
        val baseDark = lerp(rawDark, tintCol, tintAmt)

        lut16[PixelShipSprites.IDX_OUTLINE] = PixelGrid.quantize16Bit(Color(0xFF060A12))
        lut16[PixelShipSprites.IDX_HULL_DEEP] = PixelGrid.quantize16Bit(lerp(baseDark, Color(0xFF0A101A), 0.48f))
        lut16[PixelShipSprites.IDX_HULL_DARK] = PixelGrid.quantize16Bit(baseDark)
        lut16[PixelShipSprites.IDX_HULL_MID] = PixelGrid.quantize16Bit(baseMid)
        lut16[PixelShipSprites.IDX_HULL_LIGHT] = PixelGrid.quantize16Bit(lerp(baseLight, Color(0xFFEAF4FF), 0.14f * (1f - nightFactor)))
        lut16[PixelShipSprites.IDX_STEEL_RIM] = PixelGrid.quantize16Bit(lerp(baseLight, Color.White, 0.38f))
        lut16[PixelShipSprites.IDX_RED_HULL] = PixelGrid.quantize16Bit(lerp(Color(0xFFA22826), Color(0xFF48161B), nightFactor * 0.58f))
        lut16[PixelShipSprites.IDX_TEAK_DECK] = PixelGrid.quantize16Bit(lerp(Color(0xFFC8A67A), Color(0xFF564738), nightFactor * 0.62f))
        lut16[PixelShipSprites.IDX_WINDOW] = PixelGrid.quantize16Bit(Color(0xFFFFDE60))
        lut16[PixelShipSprites.IDX_CAMO] = PixelGrid.quantize16Bit(if (isLeft) Color(0xFFD2E2F2) else Color(0xFFECEEF4))
        lut16[PixelShipSprites.IDX_CHAR] = PixelGrid.quantize16Bit(Color(0xFF141820))

        val charDark = lut16[PixelShipSprites.IDX_CHAR]
        fireLut16[PixelSpriteKit.IDX_DEEP] = PixelGrid.quantize16Bit(SixteenBitPalette.fireVermilion)
        fireLut16[PixelSpriteKit.IDX_DARK] = PixelGrid.quantize16Bit(SixteenBitPalette.fireAmber)
        fireLut16[PixelSpriteKit.IDX_MID] = PixelGrid.quantize16Bit(SixteenBitPalette.fireGold)
        fireLut16[PixelSpriteKit.IDX_LIGHT] = PixelGrid.quantize16Bit(Color(0xFFFFF084))
        fireLut16[PixelSpriteKit.IDX_RIM] = PixelGrid.quantize16Bit(SixteenBitPalette.fireCore)

        wakeLut16[PixelSpriteKit.IDX_LIGHT] = PixelGrid.quantize16Bit(palette.seaLight)
        wakeLut16[PixelSpriteKit.IDX_RIM] = PixelGrid.quantize16Bit(palette.seaFoam)

        val foreBroken = ship.isHardpointDestroyed(HardpointType.FORE_TURRET)
        val aftBroken = ship.isHardpointDestroyed(HardpointType.AFT_TURRET)
        val bridgeBroken = ship.isHardpointDestroyed(HardpointType.BRIDGE)
        val funnelBroken = ship.isHardpointDestroyed(HardpointType.FUNNEL)

        val voxelTier = if (VoxelSpriteBank.hasVoxelHull(ship.shipClass)) VoxelSpriteBank.tier(hiRes = true) else null
        if (voxelTier != null) {
            drawVoxelWarship(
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
                wakeLut = wakeLut16,
                hiRes = true
            )
            return
        }

        val heelFrame = PixelShipSprites.rollToHeelFrame(ship.rollAngle)
        val spec = PixelShipSprites.getShipSpriteForYaw(
            shipClass = ship.shipClass,
            hiRes = true,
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

        // 1. Blit continuous 360° 3D-projected pixel-art hull & superstructure sprite (zero mirror flip!)
        val tiltRad = if (ship.phase == ShipPhase.SINKING) {
            ((ship.sinkProgress * 0.42f * ship.capsizeSign * sideDir) / 0.07f).roundToInt() * 0.07f
        } else {
            0f
        }
        if (tiltRad == 0f) {
            grid.blitSprite(spec.sprite, cx, baseY, lut16, flipX = false, clipMaxY = clipY, scale = spriteScale)
        } else {
            grid.blitSpriteTilted(spec.sprite, cx, baseY, lut16, angleRad = tiltRad, flipX = false, clipMaxY = clipY, scale = spriteScale)
        }

        // 2. Render smoothly rotating turrets using continuous screen-space azimuth across 360° hull yaw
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
                hiRes = true,
                destroyed = if (mount.isFore) foreBroken else aftBroken,
                paletteLut = lut16,
                clipMaxY = clipY,
                scale = spriteScale,
                screenAzimuthRad = azimuth
            )
        }

        // 3. Scorched Charring Halos & Handcrafted 4-Frame Pixel Deck Fires (3D-projected onto rotated hull)
        val fireSheet = PixelWorldAndVfxSprites.deckFire16
        val vfxTier = VoxelSpriteBank.tier(hiRes = true)
        fun drawBlaze(fx: Float, fy: Float, phase: Float) {
            val px = cx + PixelGrid.snapToGrid(PixelShip3DBuilder.projectOffsetX(worldYaw, fx * s))
            val py = baseY + PixelGrid.snapToGrid(PixelShip3DBuilder.projectOffsetY(worldYaw, fx * s, fy * s, hiRes = true))
            if (py >= clipY) return
            val scorchR = PixelGrid.snapToGrid(4.5f * s).coerceAtLeast(3)
            grid.blendDisc(px, py + 1, scorchR, charDark, 0.45f)
            if (vfxTier != null) {
                val frame = ((timeSec * 12f + phase * 3f).toInt() and 7)
                grid.blitRgbaSprite(vfxTier.smallFire[frame], px, py, clipMaxY = clipY, scale = spriteScale)
            } else {
                val frame = ((timeSec * 12f + phase * 3f).toInt() and 3)
                grid.blitSprite(fireSheet[frame], px, py, fireLut16, flipX = (frame and 1) == 1, clipMaxY = clipY, scale = spriteScale)
            }
        }
        if (bridgeBroken) drawBlaze(2f, -14f, 0.4f)
        if (funnelBroken) drawBlaze(-13f, -16f, 1.7f)
        if (foreBroken) drawBlaze(22f, -11.5f, 2.8f)
        if (aftBroken) drawBlaze(-29f, -11.5f, 3.9f)
        for (fire in ship.fires) drawBlaze(fire.offsetX, fire.offsetY, fire.phase)

        // 4. Handcrafted 3-Frame Animated Pixel-Art Bow Wave & Stern Foam Trail (clipped strictly below horizon)
        if (ship.phase != ShipPhase.SINKING || ship.sinkProgress < 0.9f) {
            val wakeFrame = ((timeSec * 8f + ship.id).toInt() % 3).let { if (it < 0) it + 3 else it }
            val horizonMinY = PixelGrid.snapToGrid(horizonY * scaleY)
            val bowX = cx + spec.bowWakeX * spriteScale
            val bowY = waterPx + 1 + spec.bowWakeY * spriteScale
            val sternX = cx + spec.sternWakeX * spriteScale
            val sternY = waterPx + 1 + spec.sternWakeY * spriteScale
            grid.blitSpriteBlended(
                PixelWorldAndVfxSprites.bowWake16[wakeFrame],
                bowX,
                bowY,
                wakeLut16,
                alpha = 0.90f,
                flipX = !bowFacingRight,
                scale = spriteScale,
                clipMinY = horizonMinY
            )
            grid.blitSpriteBlended(
                PixelWorldAndVfxSprites.sternWake16[wakeFrame],
                sternX,
                sternY,
                wakeLut16,
                alpha = 0.78f,
                flipX = !bowFacingRight,
                scale = spriteScale,
                clipMinY = horizonMinY
            )
        }
    }

    /**
     * Renders a voxel-asset warship (360° hull, 360° turrets + recoiling barrels, deck fires/craters,
     * and progressive sinking/wreck frames) shared by both 16-Bit and 8-Bit pixel engines.
     */
    fun drawVoxelWarship(
        grid: PixelGrid,
        tier: VoxelSpriteBank.TierAssets,
        ship: BattleShipState,
        worldYaw: Float,
        bowFacingRight: Boolean,
        cx: Int,
        waterPx: Int,
        bobPx: Int,
        horizonMinY: Int,
        timeSec: Float,
        spriteScale: Int,
        nightFactor: Float,
        foreBroken: Boolean,
        aftBroken: Boolean,
        bridgeBroken: Boolean,
        funnelBroken: Boolean,
        wakeLut: IntArray,
        hiRes: Boolean
    ) {
        val brightness = (1f - nightFactor * 0.42f).coerceIn(0.54f, 1f)
        val nightTint = 0x1A345A
        val nightAmt = (nightFactor * 0.28f).coerceIn(0f, 0.30f)
        val baseY = waterPx + bobPx
        val cellScaled = tier.hullCellPx * spriteScale.toFloat()

        // 1. Sinking sequence uses the dedicated 06_ship_sinking_wreck sheet directly
        if (ship.phase == ShipPhase.SINKING) {
            val sinkSprite = tier.sinkingFrame(bowFacingRight, ship.id, ship.sinkProgress)
            grid.blitRgbaSprite(
                sprite = sinkSprite,
                dstAnchorX = cx,
                dstAnchorY = baseY,
                scale = spriteScale,
                brightness = brightness,
                tintRgb = nightTint,
                tintAmount = nightAmt
            )
            if (ship.sinkProgress < 0.55f) {
                val fIdx = ((timeSec * 11f + ship.id).toInt() and 7)
                grid.blitRgbaSprite(tier.craterFire[fIdx], cx, baseY - (cellScaled * 0.08f).roundToInt(), scale = spriteScale)
            }
            return
        }

        // 2. Active 360° voxel hull
        val hullSprite = tier.hullForYaw(worldYaw)
        grid.blitRgbaSprite(
            sprite = hullSprite,
            dstAnchorX = cx,
            dstAnchorY = baseY,
            scale = spriteScale,
            brightness = brightness,
            tintRgb = nightTint,
            tintAmount = nightAmt
        )

        // 3. Fore & aft rotating voxel turrets + gun barrels mounted on the 3D-projected barbettes
        val foreDist = 0.24f * cellScaled
        val aftDist = -0.27f * cellScaled
        val deckLift = -0.075f * cellScaled
        val foreFirst = sin(worldYaw) * foreDist <= sin(worldYaw) * aftDist

        fun drawBarbetteMount(isFore: Boolean) {
            val dist = if (isFore) foreDist else aftDist
            val mx = cx + VoxelSpriteBank.projectHullStationX(worldYaw, dist)
            val my = baseY + VoxelSpriteBank.projectHullStationY(worldYaw, dist, deckLift)
            val broken = if (isFore) foreBroken else aftBroken
            if (broken) {
                val fIdx = ((timeSec * 11f + if (isFore) 1f else 4f).toInt() and 7)
                grid.blitRgbaSprite(tier.craterFire[fIdx], mx, my, scale = spriteScale)
                return
            }
            val yaw = if (isFore) ship.foreTurretYaw else ship.aftTurretYaw
            val recoil = if (isFore) ship.cannonRecoil else maxOf(ship.cannonRecoil * 0.7f, ship.mortarRecoil)
            val az = PixelShipSprites.turretScreenAzimuth(ship.side, worldYaw, yaw)
            val outreach = (if (hiRes) 3.4f else 2.2f) * spriteScale - recoil * (if (hiRes) 2.2f else 1.4f) * spriteScale
            val bx = mx + (cos(az) * outreach).roundToInt()
            val by = my + (sin(az) * outreach * VoxelSpriteBank.ISO_TILT).roundToInt() - spriteScale
            val turretSprite = tier.turretForAzimuth(az)
            val barrelSprite = tier.barrelForAzimuth(az)

            if (sin(az) < -0.15f) {
                grid.blitRgbaSprite(barrelSprite, bx, by, scale = spriteScale, brightness = brightness, tintRgb = nightTint, tintAmount = nightAmt)
                grid.blitRgbaSprite(turretSprite, mx, my, scale = spriteScale, brightness = brightness, tintRgb = nightTint, tintAmount = nightAmt)
            } else {
                grid.blitRgbaSprite(turretSprite, mx, my, scale = spriteScale, brightness = brightness, tintRgb = nightTint, tintAmount = nightAmt)
                grid.blitRgbaSprite(barrelSprite, bx, by, scale = spriteScale, brightness = brightness, tintRgb = nightTint, tintAmount = nightAmt)
            }
        }

        if (foreFirst) {
            drawBarbetteMount(isFore = true)
            drawBarbetteMount(isFore = false)
        } else {
            drawBarbetteMount(isFore = false)
            drawBarbetteMount(isFore = true)
        }

        // 4. Voxel deck fires & destroyed bridge/funnel breaches from 05_vfx_combat_states
        if (bridgeBroken) {
            val fIdx = ((timeSec * 12f + 1f).toInt() and 7)
            val bx = cx + VoxelSpriteBank.projectHullStationX(worldYaw, 0.08f * cellScaled)
            val by = baseY + VoxelSpriteBank.projectHullStationY(worldYaw, 0.08f * cellScaled, -0.14f * cellScaled)
            grid.blitRgbaSprite(tier.craterFire[fIdx], bx, by, scale = spriteScale)
        }
        if (funnelBroken) {
            val fIdx = ((timeSec * 10f + 3f).toInt() and 7)
            val fx = cx + VoxelSpriteBank.projectHullStationX(worldYaw, -0.06f * cellScaled)
            val fy = baseY + VoxelSpriteBank.projectHullStationY(worldYaw, -0.06f * cellScaled, -0.15f * cellScaled)
            grid.blitRgbaSprite(tier.largeFire[fIdx], fx, fy, scale = spriteScale)
            grid.blitRgbaSprite(tier.smokePlume[fIdx], fx, fy - 4 * spriteScale, alpha = 0.85f, scale = spriteScale)
        }
        for (fire in ship.fires) {
            val normStation = (fire.offsetX / 44f).coerceIn(-0.42f, 0.42f)
            val dist = normStation * cellScaled
            val fx = cx + VoxelSpriteBank.projectHullStationX(worldYaw, dist)
            val fy = baseY + VoxelSpriteBank.projectHullStationY(worldYaw, dist, -0.08f * cellScaled)
            val fIdx = ((timeSec * 12f + fire.phase * 3f).toInt() and 7)
            val fireSheet = if (ship.damageRatio > 0.55f) tier.largeFire else tier.smallFire
            grid.blitRgbaSprite(fireSheet[fIdx], fx, fy, scale = spriteScale)
        }

        // 5. Bow & stern ocean wakes anchored cleanly to the voxel hull ends
        val wakeFrame = ((timeSec * (if (hiRes) 8f else 7f) + ship.id).toInt() % 3).let { if (it < 0) it + 3 else it }
        val bowDist = 0.45f * cellScaled
        val sternDist = -0.45f * cellScaled
        val bowX = cx + VoxelSpriteBank.projectHullStationX(worldYaw, bowDist)
        val bowY = waterPx + 1 + VoxelSpriteBank.projectHullStationY(worldYaw, bowDist, 0f)
        val sternX = cx + VoxelSpriteBank.projectHullStationX(worldYaw, sternDist)
        val sternY = waterPx + 1 + VoxelSpriteBank.projectHullStationY(worldYaw, sternDist, 0f)
        val bowWake = if (hiRes) PixelWorldAndVfxSprites.bowWake16[wakeFrame] else PixelWorldAndVfxSprites.bowWake8[wakeFrame]
        val sternWake = if (hiRes) PixelWorldAndVfxSprites.sternWake16[wakeFrame] else PixelWorldAndVfxSprites.sternWake8[wakeFrame]
        grid.blitSpriteBlended(bowWake, bowX, bowY, wakeLut, alpha = 0.88f, flipX = !bowFacingRight, scale = spriteScale, clipMinY = horizonMinY)
        grid.blitSpriteBlended(sternWake, sternX, sternY, wakeLut, alpha = 0.76f, flipX = !bowFacingRight, scale = spriteScale, clipMinY = horizonMinY)
    }

    fun drawAircraft(
        grid: PixelGrid,
        plane: Aircraft,
        px: Int,
        py: Int,
        scaleY: Float,
        nightFactor: Float,
        lightningFlash: Float
    ) {
        val facingRight = plane.vx >= 0f
        val sp = scaleY.roundToInt().coerceIn(1, 2)
        val bodyColor = when {
            lightningFlash > 0.45f -> Color(0xFFDCEAFB)
            nightFactor > 0.6f -> if (plane.owner == Side.LEFT) Color(0xFF6284A8) else Color(0xFF787E8C)
            else -> if (plane.owner == Side.LEFT) Color(0xFF4E7294) else Color(0xFF666C78)
        }
        airLut16[PixelSpriteKit.IDX_OUTLINE] = PixelGrid.quantize16Bit(Color(0xFF060A12))
        airLut16[PixelSpriteKit.IDX_DEEP] = PixelGrid.quantize16Bit(lerp(bodyColor, Color(0xFF0A1018), 0.55f))
        airLut16[PixelSpriteKit.IDX_DARK] = PixelGrid.quantize16Bit(lerp(bodyColor, Color(0xFF141C28), 0.32f))
        airLut16[PixelSpriteKit.IDX_MID] = PixelGrid.quantize16Bit(bodyColor)
        airLut16[PixelSpriteKit.IDX_LIGHT] = PixelGrid.quantize16Bit(lerp(bodyColor, Color.White, 0.36f))
        airLut16[PixelSpriteKit.IDX_RIM] = PixelGrid.quantize16Bit(lerp(bodyColor, Color.White, 0.62f))
        airLut16[PixelSpriteKit.IDX_ACCENT_RED] = PixelGrid.quantize16Bit(Color(0xFFEA3A2A))
        airLut16[PixelSpriteKit.IDX_CAMO] = PixelGrid.quantize16Bit(if (plane.owner == Side.LEFT) Color(0xFFEAF6FF) else Color(0xFFEA3A2A))
        airLut16[PixelSpriteKit.IDX_CHAR] = PixelGrid.quantize16Bit(Color(0xFF1A1E26))
        airLut16[PixelSpriteKit.IDX_GLASS] = PixelGrid.quantize16Bit(Color(0xFFB0EEFF))
        airLut16[PixelSpriteKit.IDX_PROP] = PixelGrid.quantize16Bit(Color(0xFFECF4FC))

        // Slung bomb / torpedo drawn cleanly under fuselage belly before body
        if (plane.payloadRemaining > 0) {
            if (plane.kind == AircraftKind.DIVE_BOMBER) {
                grid.blitSprite(
                    PixelAircraftAndOrdnanceSprites.slungBomb16,
                    px,
                    py + 3 * sp,
                    airLut16,
                    flipX = !facingRight,
                    scale = sp
                )
            } else if (plane.kind == AircraftKind.TORPEDO_BOMBER) {
                grid.blitSprite(
                    PixelAircraftAndOrdnanceSprites.slungTorpedo16,
                    px,
                    py + 3 * sp,
                    airLut16,
                    flipX = !facingRight,
                    scale = sp
                )
            }
        }

        val sprite = PixelAircraftAndOrdnanceSprites.getAircraftSprite(
            kind = plane.kind,
            pitchAngle = plane.pitchAngle,
            propPhase = plane.propPhase,
            hiRes = true
        )
        grid.blitSprite(sprite, px, py, airLut16, flipX = !facingRight, scale = sp)
    }
}
