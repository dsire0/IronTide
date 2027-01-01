package com.example

import com.example.audio.DopplerMath
import com.example.audio.EightBitSoundEngine
import com.example.audio.OledSoundEngine
import com.example.audio.SixteenBitSoundEngine
import com.example.battle.AtmosphereMode
import com.example.battle.BattleEvent
import com.example.battle.DopplerCue
import com.example.battle.MunitionKind
import com.example.battle.NavalBattleEngine
import com.example.battle.ShipRole
import com.example.battle.Side
import com.example.battle.VisualAudioMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class IronTideEngineTest {

    @Test
    fun modeCycleWeatherToggleAndFifteenMinuteAtmosphereTimerWork() {
        val engine = NavalBattleEngine(Random(42))
        assertEquals(VisualAudioMode.EIGHT_BIT_RETRO, engine.snapshot().visualAudioMode)
        engine.cycleVisualAudioMode()
        assertEquals(VisualAudioMode.SIXTEEN_BIT_RETRO, engine.snapshot().visualAudioMode)
        engine.cycleVisualAudioMode()
        assertEquals(VisualAudioMode.OLED, engine.snapshot().visualAudioMode)
        engine.cycleVisualAudioMode()
        assertEquals(VisualAudioMode.EIGHT_BIT_RETRO, engine.snapshot().visualAudioMode)

        assertEquals(AtmosphereMode.DYNAMIC_CYCLE, engine.snapshot().atmosphereMode)
        val weatherEv = engine.toggleAtmosphereMode()
        assertEquals(AtmosphereMode.STORMY_NIGHT, weatherEv.mode)
        engine.toggleAtmosphereMode()
        assertEquals(AtmosphereMode.DYNAMIC_CYCLE, engine.snapshot().atmosphereMode)

        repeat(900 * 20 + 2) { engine.step(0.05f) }
        assertEquals(AtmosphereMode.STORMY_NIGHT, engine.snapshot().atmosphereMode)
    }

    @Test
    fun dopplerFrequencyDropsAsMunitionPassesCenterHorizon() {
        val approachingHz = DopplerMath.computeFrequency(
            baseHz = 480f,
            xNorm = 0.25f,
            vxNorm = 0.5f,
            speedNorm = 1.0f
        )
        val recedingHz = DopplerMath.computeFrequency(
            baseHz = 480f,
            xNorm = 0.75f,
            vxNorm = 0.5f,
            speedNorm = 1.0f
        )
        assertTrue("Expected approaching pitch ($approachingHz) > receding pitch ($recedingHz)", approachingHz > recedingHz * 1.25f)
    }

    @Test
    fun dedicatedSoundEnginesRenderStereoSpatialAudio() {
        val engines = listOf(EightBitSoundEngine(), SixteenBitSoundEngine(), OledSoundEngine())
        val leftBuf = ShortArray(512 * 2)
        val rightBuf = ShortArray(512 * 2)

        for (soundEngine in engines) {
            // Far-left cannon + left-side Doppler shell should produce stronger Left channel energy
            soundEngine.reset()
            soundEngine.enqueue(BattleEvent.CannonFired(Side.LEFT, heavy = true, xNorm = 0.12f))
            soundEngine.enqueue(BattleEvent.MagazineDetonation(xNorm = 0.15f))
            soundEngine.renderChunk(leftBuf, 32000, listOf(DopplerCue(1, MunitionKind.AP_SHELL, 0.22f, 0.3f, 0.8f)), 0.2f)
            val leftEnergyL = channelEnergy(leftBuf, 0)
            val leftEnergyR = channelEnergy(leftBuf, 1)
            assertTrue(
                "${soundEngine::class.simpleName}: Expected left energy ($leftEnergyL) > right ($leftEnergyR) for left-side fire",
                leftEnergyL > leftEnergyR * 1.6
            )

            // Far-right cannon + right-side Doppler shell should produce stronger Right channel energy
            soundEngine.reset()
            soundEngine.enqueue(BattleEvent.CannonFired(Side.RIGHT, heavy = true, xNorm = 0.88f))
            soundEngine.enqueue(BattleEvent.MagazineDetonation(xNorm = 0.85f))
            soundEngine.renderChunk(rightBuf, 32000, listOf(DopplerCue(2, MunitionKind.ROCKET, 0.78f, -0.3f, 0.8f)), 0.2f)
            val rightEnergyL = channelEnergy(rightBuf, 0)
            val rightEnergyR = channelEnergy(rightBuf, 1)
            assertTrue(
                "${soundEngine::class.simpleName}: Expected right energy ($rightEnergyR) > left ($rightEnergyL) for right-side fire",
                rightEnergyR > rightEnergyL * 1.6
            )
        }
    }

    @Test
    fun nightFlaresMagazineDetonationsWreckageAndReinforcementsWork() {
        val engine = NavalBattleEngine(Random(7))
        engine.toggleAtmosphereMode() // Enter stormy night so star-shell flares & searchlights engage
        val initialSnap = engine.snapshot()
        val initialMaxHull = initialSnap.ships.maxOf { it.hullNumber }
        val roles = initialSnap.ships.map { it.shipClass.role }.toSet()
        assertTrue("Expected battleships, cruisers, and escorts in initial fleets", roles.contains(ShipRole.BATTLESHIP) && roles.size >= 3)

        var sawHardpointDestroyed = false
        var sawMagazineDetonation = false
        var sawStarShell = false
        var sawWreckage = false
        var sawReinforcement = false
        var sawDopplerCue = false
        val seenMunitions = HashSet<MunitionKind>()

        for (i in 0 until 9600) {
            val events = engine.step(0.05f)
            if (events.any { it is BattleEvent.HardpointDestroyed }) sawHardpointDestroyed = true
            if (events.any { it is BattleEvent.MagazineDetonation }) sawMagazineDetonation = true
            val snap = engine.snapshot()
            if (snap.starShells.any { it.deployed }) sawStarShell = true
            if (snap.wreckage.isNotEmpty()) sawWreckage = true
            for (p in snap.projectiles) seenMunitions.add(p.kind)
            for (cue in snap.dopplerCues) {
                sawDopplerCue = true
                assertTrue(cue.kind != MunitionKind.AA_FLAK && cue.kind != MunitionKind.AIR_TRACER && cue.kind != MunitionKind.TORPEDO)
            }
            if (snap.ships.any { it.hullNumber > initialMaxHull }) sawReinforcement = true
            if (sawHardpointDestroyed && sawMagazineDetonation && sawStarShell && sawWreckage &&
                sawReinforcement && sawDopplerCue && seenMunitions.size >= 5
            ) break
        }

        assertTrue("Expected munition Doppler cues", sawDopplerCue)
        assertTrue("Expected multiple munition types, saw: $seenMunitions", seenMunitions.size >= 5)
        assertTrue("Expected night star-shell flare deployment", sawStarShell)
        assertTrue("Expected hardpoint destruction during fleet combat", sawHardpointDestroyed)
        assertTrue("Expected dramatic magazine detonation during ship sinking", sawMagazineDetonation)
        assertTrue("Expected floating wreckage/oil slicks after hits and sinkings", sawWreckage)
        assertTrue("Expected battleship/escort sinking and reinforcement", sawReinforcement)
    }

    @Test
    fun eightBitAndSixteenBitRenderersEnforceIntegerPixelGridlockAndDistinctEngines() {
        val resolutions = listOf(2400f to 1080f, 1920f to 1080f, 1280f to 720f)
        for ((w, h) in resolutions) {
            val m8 = com.example.ui.GridMetrics.compute(w, h, targetHeightPx = 180, minPixelScale = 3)
            val m16 = com.example.ui.GridMetrics.compute(w, h, targetHeightPx = 270, minPixelScale = 2)
            assertEquals(m8.gridW * m8.pixelSizePx, m8.dstWidthPx)
            assertEquals(m8.gridH * m8.pixelSizePx, m8.dstHeightPx)
            assertEquals(m16.gridW * m16.pixelSizePx, m16.dstWidthPx)
            assertEquals(m16.gridH * m16.pixelSizePx, m16.dstHeightPx)
            assertTrue("Expected 8-bit macro-pixels (${m8.pixelSizePx}) > 16-bit (${m16.pixelSizePx})", m8.pixelSizePx > m16.pixelSizePx)
        }

        // Verify PixelGrid solid fill and Noita dynamic radial light pass
        val unitGrid = com.example.ui.PixelGrid(32, 32)
        unitGrid.clear(0xFF102030.toInt())
        unitGrid.fillRect(10, 10, 4, 4, 0xFF8090A0.toInt())
        assertEquals("Expected filled pixel interior preserved", 0xFF8090A0.toInt(), unitGrid.pixels[10 * 32 + 10])
        val beforeLight = unitGrid.pixels[10 * 32 + 10]
        unitGrid.addRadialLight(11, 11, 8, 0xFF8020, 0.8f)
        val afterLight = unitGrid.pixels[10 * 32 + 10]
        assertTrue(
            "Expected radial dynamic light to brighten red channel",
            ((afterLight ushr 16) and 0xFF) > ((beforeLight ushr 16) and 0xFF)
        )

        val engine = NavalBattleEngine(Random(19))
        assertEquals("8-Bit mode must be default", VisualAudioMode.EIGHT_BIT_RETRO, engine.snapshot().visualAudioMode)
        engine.updateViewport(2400f, 1080f)
        engine.toggleAtmosphereMode() // Stormy night exercises searchlights, stars, flares, rain, reflections, fires
        com.example.ui.SixteenBitRenderer.resetVisualState()
        val grid8 = com.example.ui.PixelGrid(400, 180)
        val grid16 = com.example.ui.PixelGrid(600, 270)
        var maxNoitaParticles = 0
        repeat(450) { stepIdx ->
            engine.step(0.05f)
            if (stepIdx >= 380) {
                com.example.ui.SixteenBitRenderer.renderToGrid(grid16, engine.snapshot())
                maxNoitaParticles = maxOf(maxNoitaParticles, com.example.ui.SixteenBitRenderer.activeParticleCount)
            }
        }
        val snap = engine.snapshot()
        com.example.ui.EightBitRenderer.renderToGrid(grid8, snap)

        val distinct8 = HashSet<Int>()
        for (p in grid8.pixels) {
            assertEquals("8-bit pixel must be fully opaque", 0xFF, (p ushr 24) and 0xFF)
            distinct8.add(p)
        }
        val distinct16 = HashSet<Int>()
        for (p in grid16.pixels) {
            assertEquals("16-bit pixel must be fully opaque", 0xFF, (p ushr 24) and 0xFF)
            distinct16.add(p)
        }

        assertTrue("Expected rich non-trivial 8-bit console scene colors, got ${distinct8.size}", distinct8.size >= 12)
        assertTrue(
            "Expected Noita 16-bit textured & dynamically lit scene (${distinct16.size}) to have much higher tonal richness than 8-bit (${distinct8.size})",
            distinct16.size > distinct8.size * 2
        )
        assertTrue("Expected active Noita granular sparks/embers/spray particles, saw $maxNoitaParticles", maxNoitaParticles > 0)
    }

    @Test
    fun sixteenBitPipelineEnforcesCenteredGridAlignmentQuantizedSpriteScaleAndCleanPalette() {
        // Non-divisible physical resolution must center overscan symmetrically on exact integer pixels
        val oddMetrics = com.example.ui.GridMetrics.compute(2341f, 1082f, targetHeightPx = 270, minPixelScale = 2)
        assertEquals(oddMetrics.gridW * oddMetrics.pixelSizePx, oddMetrics.dstWidthPx)
        assertEquals(oddMetrics.gridH * oddMetrics.pixelSizePx, oddMetrics.dstHeightPx)
        assertTrue("Expected centered negative/zero horizontal offset, got ${oddMetrics.dstOffsetX}", oddMetrics.dstOffsetX <= 0)
        assertTrue("Expected centered negative/zero vertical offset, got ${oddMetrics.dstOffsetY}", oddMetrics.dstOffsetY <= 0)
        assertTrue("Expected destination to fully cover width", oddMetrics.dstOffsetX + oddMetrics.dstWidthPx >= 2341)
        assertTrue("Expected destination to fully cover height", oddMetrics.dstOffsetY + oddMetrics.dstHeightPx >= 1082)

        // Quantized warship sprite scale snaps cleanly to 0.25x rational increments
        val s1 = com.example.ui.NoitaShipRenderer.quantizeSpriteScale(1.137f)
        val s2 = com.example.ui.NoitaShipRenderer.quantizeSpriteScale(0.861f)
        assertEquals(1.25f, s1, 0.0001f)
        assertEquals(0.75f, s2, 0.0001f)

        // 16-bit RGB555 quantization must be strictly idempotent
        val base = com.example.ui.PixelGrid.quantize16Bit(0xFF6E8BA8.toInt())
        assertEquals("Quantized 16-bit pixel must remain exact RGB555", com.example.ui.PixelGrid.quantize16Bit(base), base)

        // Dedicated SixteenBitPalette delivers crisp, distinct hue ramps from 8-bit PixelArtPalette
        val day16 = com.example.ui.SixteenBitPalette.resolve(nightFactor = 0f, duskFactor = 0f, lightningFlash = 0f)
        val day8 = com.example.ui.PixelArtPalette.resolve(nightFactor = 0f, duskFactor = 0f, lightningFlash = 0f)
        assertTrue("Expected dedicated 16-bit daylight sky to differ from 8-bit palette", day16.skyTop != day8.skyTop)
        assertTrue("Expected bright clean daylight clouds", day16.cloudLight.red > 0.85f)
    }

    @Test
    fun battleshipTurretsRotateSmoothlyAcrossMultiAnglePixelSprites() {
        // 1. Verify multi-angle turret sprite sheet has 9 distinct frames spanning 0..180 deg
        val sheet16 = com.example.ui.PixelShipSprites.capitalTurret16
        val sheet8 = com.example.ui.PixelShipSprites.capitalTurret8
        assertEquals(9, sheet16.size)
        assertEquals(9, sheet8.size)
        assertTrue(
            "Expected bow (0°), broadside (90°), and stern (180°) turret sprites to be visually distinct",
            !sheet16[0].pixels.contentEquals(sheet16[4].pixels) &&
                !sheet16[4].pixels.contentEquals(sheet16[8].pixels) &&
                !sheet16[0].pixels.contentEquals(sheet16[8].pixels)
        )
        assertEquals(0, com.example.ui.PixelShipSprites.yawToFrameIndex(0f))
        assertEquals(4, com.example.ui.PixelShipSprites.yawToFrameIndex(kotlin.math.PI.toFloat() * 0.5f))
        assertEquals(8, com.example.ui.PixelShipSprites.yawToFrameIndex(kotlin.math.PI.toFloat()))

        // 2. Verify handcrafted ship sprites exist in distinct 16-bit vs 8-bit banks and multi-frame heel variants
        val bb16Level = com.example.ui.PixelShipSprites.getShipSprite(
            com.example.battle.ShipClass.BISMARCK, hiRes = true, heelFrame = 0, bridgeBroken = false, funnelBroken = false
        )
        val bb16Heel = com.example.ui.PixelShipSprites.getShipSprite(
            com.example.battle.ShipClass.BISMARCK, hiRes = true, heelFrame = 1, bridgeBroken = false, funnelBroken = false
        )
        val bb8Level = com.example.ui.PixelShipSprites.getShipSprite(
            com.example.battle.ShipClass.BISMARCK, hiRes = false, heelFrame = 0, bridgeBroken = false, funnelBroken = false
        )
        assertTrue("Expected 16-bit ship sprite to be larger & higher-detail than 8-bit", bb16Level.sprite.width > bb8Level.sprite.width)
        assertTrue("Expected hull roll heel frame to differ from level keel", !bb16Level.sprite.pixels.contentEquals(bb16Heel.sprite.pixels))

        // 3. Verify turrets slew smoothly in simulation with ZERO snap flipping (bounded per-step delta)
        val engine = NavalBattleEngine(Random(11))
        val prevFore = HashMap<Int, Float>()
        val prevAft = HashMap<Int, Float>()
        val seenAftFrames = HashSet<Int>()
        var maxStepJump = 0f

        repeat(400) {
            engine.step(0.05f)
            for (s in engine.snapshot().ships) {
                if (s.shipClass.role != ShipRole.BATTLESHIP) continue
                prevFore[s.id]?.let { pf -> maxStepJump = maxOf(maxStepJump, abs(s.foreTurretYaw - pf)) }
                prevAft[s.id]?.let { pa -> maxStepJump = maxOf(maxStepJump, abs(s.aftTurretYaw - pa)) }
                prevFore[s.id] = s.foreTurretYaw
                prevAft[s.id] = s.aftTurretYaw
                seenAftFrames.add(com.example.ui.PixelShipSprites.yawToFrameIndex(s.aftTurretYaw))
            }
        }
        assertTrue("Expected smooth turret rotation without snap flipping (max jump $maxStepJump rad)", maxStepJump <= 0.08f)
        assertTrue("Expected battleship aft turrets to traverse across multiple sprite angles, saw $seenAftFrames", seenAftFrames.size >= 4)
    }

    @Test
    fun handcraftedPixelSpriteSheetsCoverAircraftMunitionsSeaAndVfx() {
        // 1. Aircraft: all 4 types have distinct climb/level/dive pixel sprites in both 16-bit and 8-bit
        for (kind in com.example.battle.AircraftKind.entries) {
            val climb16 = com.example.ui.PixelAircraftAndOrdnanceSprites.getAircraftSprite(kind, -0.4f, 0f, hiRes = true)
            val level16 = com.example.ui.PixelAircraftAndOrdnanceSprites.getAircraftSprite(kind, 0f, 0f, hiRes = true)
            val dive16 = com.example.ui.PixelAircraftAndOrdnanceSprites.getAircraftSprite(kind, 0.4f, 0f, hiRes = true)
            val propAlt16 = com.example.ui.PixelAircraftAndOrdnanceSprites.getAircraftSprite(kind, 0f, 1f, hiRes = true)
            val level8 = com.example.ui.PixelAircraftAndOrdnanceSprites.getAircraftSprite(kind, 0f, 0f, hiRes = false)
            assertTrue("$kind climb/level/dive 16-bit sprites must differ", !climb16.pixels.contentEquals(level16.pixels) && !level16.pixels.contentEquals(dive16.pixels))
            assertTrue("$kind prop frames must animate", !level16.pixels.contentEquals(propAlt16.pixels))
            assertTrue("$kind 16-bit sprite must be larger than 8-bit", level16.width > level8.width)
        }

        // 2. Munitions & trajectory angle mapping
        assertEquals(0, com.example.ui.PixelAircraftAndOrdnanceSprites.velocityToAngleIndex(10f, -12f))
        assertEquals(2, com.example.ui.PixelAircraftAndOrdnanceSprites.velocityToAngleIndex(10f, 0f))
        assertEquals(4, com.example.ui.PixelAircraftAndOrdnanceSprites.velocityToAngleIndex(10f, 12f))
        assertEquals(5, com.example.ui.PixelAircraftAndOrdnanceSprites.apShell16.size)
        assertEquals(5, com.example.ui.PixelAircraftAndOrdnanceSprites.rocket16.size)
        assertEquals(2, com.example.ui.PixelAircraftAndOrdnanceSprites.torpedo16.size)
        assertEquals(3, com.example.ui.PixelAircraftAndOrdnanceSprites.wreckage16.size)

        // 3. World & multi-frame VFX sheets have distinct animation frames
        assertEquals(6, com.example.ui.PixelWorldAndVfxSprites.explosion16.size)
        assertEquals(6, com.example.ui.PixelWorldAndVfxSprites.explosion8.size)
        assertEquals(6, com.example.ui.PixelWorldAndVfxSprites.magazinePillar16.size)
        assertEquals(4, com.example.ui.PixelWorldAndVfxSprites.flakPuff16.size)
        assertEquals(5, com.example.ui.PixelWorldAndVfxSprites.waterPlume16.size)
        assertEquals(3, com.example.ui.PixelWorldAndVfxSprites.muzzleFlash16.size)
        assertEquals(4, com.example.ui.PixelWorldAndVfxSprites.smokePuff16.size)
        assertEquals(4, com.example.ui.PixelWorldAndVfxSprites.deckFire16.size)
        assertTrue(
            "Explosion frames must progress visually from starburst to smoke",
            !com.example.ui.PixelWorldAndVfxSprites.explosion16[0].pixels.contentEquals(
                com.example.ui.PixelWorldAndVfxSprites.explosion16[3].pixels
            )
        )

        // 4. blitSpriteBlended composites cleanly and keeps alpha 0xFF
        val g = com.example.ui.PixelGrid(32, 32)
        g.clear(0xFF000000.toInt())
        val lut = IntArray(14) { 0xFFFFFFFF.toInt() }
        g.blitSpriteBlended(com.example.ui.PixelWorldAndVfxSprites.smokePuff16[0], 16, 16, lut, alpha = 0.5f)
        val center = g.pixels[16 * 32 + 16]
        assertEquals(0xFF, (center ushr 24) and 0xFF)
        val r = (center ushr 16) and 0xFF
        assertTrue("Expected blended center channel near 127, got $r", r in 100..155)
    }

    @Test
    fun warshipsTurnIntoBroadsidesAndManeuverDuringCombat() {
        // 1. Verify smooth 72-step 360° 3D pixel-art rotation with ZERO mirror flip across 90° bow-on
        assertEquals(0, com.example.ui.PixelShipSprites.headingToAspect(0f))
        assertEquals(1, com.example.ui.PixelShipSprites.headingToAspect(0.95f))
        assertEquals(2, com.example.ui.PixelShipSprites.headingToAspect(1.30f))
        assertEquals(3, com.example.ui.PixelShipSprites.headingToAspect(-0.95f))
        assertEquals(4, com.example.ui.PixelShipSprites.headingToAspect(-1.30f))
        assertEquals(36, com.example.ui.PixelShipSprites.YAW_STEP_COUNT)

        // Verify continuous turret screen azimuth stays aimed toward enemy right across the 89° -> 91° bow-on crossing!
        val leftYaw89 = com.example.ui.PixelShipSprites.worldYawOf(Side.LEFT, 1.553f)
        val leftYaw91 = com.example.ui.PixelShipSprites.worldYawOf(Side.LEFT, 1.588f)
        val leftAz89 = com.example.ui.PixelShipSprites.turretScreenAzimuth(Side.LEFT, leftYaw89, 1.553f)
        val leftAz91 = com.example.ui.PixelShipSprites.turretScreenAzimuth(Side.LEFT, leftYaw91, 1.588f)
        assertTrue("Left turret azimuth must stay aimed right across 90°", kotlin.math.cos(leftAz89) > 0.99f && kotlin.math.cos(leftAz91) > 0.99f)

        val rightYaw89 = com.example.ui.PixelShipSprites.worldYawOf(Side.RIGHT, 1.553f)
        val rightYaw91 = com.example.ui.PixelShipSprites.worldYawOf(Side.RIGHT, 1.588f)
        val rightAz89 = com.example.ui.PixelShipSprites.turretScreenAzimuth(Side.RIGHT, rightYaw89, 1.553f)
        val rightAz91 = com.example.ui.PixelShipSprites.turretScreenAzimuth(Side.RIGHT, rightYaw91, 1.588f)
        assertTrue("Right turret azimuth must stay aimed left across 90°", kotlin.math.cos(rightAz89) < -0.99f && kotlin.math.cos(rightAz91) < -0.99f)

        for (hiRes in listOf(true, false)) {
            val s0 = com.example.ui.PixelShipSprites.getShipSprite(com.example.battle.ShipClass.BISMARCK, hiRes, 0, false, false, aspectIdx = 0)
            val s1 = com.example.ui.PixelShipSprites.getShipSprite(com.example.battle.ShipClass.BISMARCK, hiRes, 0, false, false, aspectIdx = 1)
            val s2 = com.example.ui.PixelShipSprites.getShipSprite(com.example.battle.ShipClass.BISMARCK, hiRes, 0, false, false, aspectIdx = 2)
            val s3 = com.example.ui.PixelShipSprites.getShipSprite(com.example.battle.ShipClass.BISMARCK, hiRes, 0, false, false, aspectIdx = 3)
            val s4 = com.example.ui.PixelShipSprites.getShipSprite(com.example.battle.ShipClass.BISMARCK, hiRes, 0, false, false, aspectIdx = 4)
            assertTrue("Expected oblique 45° sprite narrower than profile (hiRes=$hiRes)", s1.sprite.width < s0.sprite.width)
            assertTrue("Expected deep 70° broadside sprite narrower than 45° (hiRes=$hiRes)", s2.sprite.width < s1.sprite.width)
            assertTrue("Expected bow-toward vs bow-away aspects to differ visually (hiRes=$hiRes)", !s1.sprite.pixels.contentEquals(s3.sprite.pixels))
            assertTrue("Expected deep toward vs away aspects to differ visually (hiRes=$hiRes)", !s2.sprite.pixels.contentEquals(s4.sprite.pixels))
            assertTrue("Expected bow-toward wake to sit lower than stern wake", s1.bowWakeY > s1.sternWakeY)
            assertTrue("Expected bow-away wake to sit higher than stern wake", s3.bowWakeY < s3.sternWakeY)

            // Verify smooth crossing through bow-on 90° (zero mirror flip teleport of bowWakeX!)
            val preBow = com.example.ui.PixelShipSprites.getShipSpriteForYaw(com.example.battle.ShipClass.BISMARCK, hiRes, 0, false, false, 1.48f)
            val onBow = com.example.ui.PixelShipSprites.getShipSpriteForYaw(com.example.battle.ShipClass.BISMARCK, hiRes, 0, false, false, 1.57f)
            val postBow = com.example.ui.PixelShipSprites.getShipSpriteForYaw(com.example.battle.ShipClass.BISMARCK, hiRes, 0, false, false, 1.66f)
            assertTrue("Expected bowWakeX to glide smoothly past 0 at 90° (pre=${preBow.bowWakeX}, on=${onBow.bowWakeX}, post=${postBow.bowWakeX})",
                abs(preBow.bowWakeX - onBow.bowWakeX) <= 10 && abs(postBow.bowWakeX - onBow.bowWakeX) <= 10)
            assertTrue("Expected bow-on silhouette to be narrowest", onBow.sprite.width < s2.sprite.width)
        }

        // 2. Verify ships fight at >= 45° broadside angles, continuously move in X & depth, and turn smoothly without snapping
        val engine = NavalBattleEngine(Random(29))
        val prevHeading = HashMap<Int, Float>()
        val minX = HashMap<Int, Float>()
        val maxX = HashMap<Int, Float>()
        val minY = HashMap<Int, Float>()
        val maxY = HashMap<Int, Float>()
        val seenAspects = HashSet<Int>()
        var maxHeadingStep = 0f
        var sawBroadside45Plus = false

        repeat(900) {
            engine.step(0.05f)
            for (s in engine.snapshot().ships) {
                if (s.phase != com.example.battle.ShipPhase.FIGHTING) continue
                if (abs(s.headingAngle) >= 0.78f) sawBroadside45Plus = true // >= 44.7 deg
                seenAspects.add(com.example.ui.PixelShipSprites.headingToAspect(s.headingAngle))
                prevHeading[s.id]?.let { ph ->
                    var diff = abs(s.headingAngle - ph)
                    if (diff > kotlin.math.PI.toFloat()) diff = 2f * kotlin.math.PI.toFloat() - diff
                    maxHeadingStep = maxOf(maxHeadingStep, diff)
                }
                prevHeading[s.id] = s.headingAngle
                minX[s.id] = minOf(minX[s.id] ?: s.x, s.x)
                maxX[s.id] = maxOf(maxX[s.id] ?: s.x, s.x)
                minY[s.id] = minOf(minY[s.id] ?: s.waterlineOffsetY, s.waterlineOffsetY)
                maxY[s.id] = maxOf(maxY[s.id] ?: s.waterlineOffsetY, s.waterlineOffsetY)
            }
        }

        val movedShipsX = minX.keys.count { id -> (maxX[id]!! - minX[id]!!) >= 6f }
        val movedShipsY = minY.keys.count { id -> (maxY[id]!! - minY[id]!!) >= 3f }
        assertTrue("Expected fighting ships to turn at least 45° into broadside", sawBroadside45Plus)
        assertTrue("Expected smooth rudder turns without snap-flipping (max step $maxHeadingStep rad)", maxHeadingStep <= 0.06f)
        assertTrue("Expected multiple oblique ship aspects during combat maneuvering, saw $seenAspects", seenAspects.size >= 3)
        assertTrue("Expected fighting ships to actively maneuver horizontally, moved=$movedShipsX", movedShipsX >= 2)
        assertTrue("Expected fighting ships to actively maneuver across sea depth, moved=$movedShipsY", movedShipsY >= 2)
    }

    @Test
    fun shipsStayInsideMapBoundsHorizonLanesAndAvoidWallJitter() {
        val engine = NavalBattleEngine(Random(101))
        // Test narrow 3:2 viewport where big battleships have the tightest margins
        engine.updateViewport(1500f, 1000f)
        val prevTargetHeading = HashMap<Int, Float>()
        var consecutiveRerolls = 0
        var maxConsecutiveRerolls = 0
        val prevChanged = HashMap<Int, Boolean>()

        repeat(1600) {
            engine.step(0.05f)
            val snap = engine.snapshot()
            val halfW = snap.worldWidth * 0.5f

            // Non-overlapping depth lanes per side
            for (side in Side.entries) {
                val laneY = snap.ships.filter { it.side == side }.sortedBy { it.slotIndex }.map { it.waterlineOffsetY }
                assertTrue("Expected slot 0 < slot 1 < slot 2 with separation: $laneY", laneY[0] + 3f < laneY[1] && laneY[1] + 3f < laneY[2])
            }

            for (s in snap.ships) {
                assertTrue("Ship waterline must stay below horizon, got ${s.waterlineOffsetY}", s.waterlineOffsetY >= 3f)
                if (s.phase != com.example.battle.ShipPhase.FIGHTING) continue
                val hullHalfX = (s.shipClass.halfLength * abs(kotlin.math.cos(s.headingAngle)) + 10f * abs(kotlin.math.sin(s.headingAngle))) * s.effectiveScale
                if (s.side == Side.LEFT) {
                    assertTrue("Left ship hull clipped left edge: x=${s.x}, half=$hullHalfX", s.x - hullHalfX >= 0f)
                    assertTrue("Left ship hull crossed center: x=${s.x}, half=$hullHalfX, mid=$halfW", s.x + hullHalfX <= halfW)
                } else {
                    assertTrue("Right ship hull crossed center: x=${s.x}, half=$hullHalfX, mid=$halfW", s.x - hullHalfX >= halfW)
                    assertTrue("Right ship hull clipped right edge: x=${s.x}, half=$hullHalfX, w=${snap.worldWidth}", s.x + hullHalfX <= snap.worldWidth)
                }

                val changed = prevTargetHeading[s.id]?.let { abs(it - s.targetHeading) > 0.001f } == true
                if (changed && prevChanged[s.id] == true) {
                    consecutiveRerolls++
                    maxConsecutiveRerolls = maxOf(maxConsecutiveRerolls, consecutiveRerolls)
                } else if (!changed) {
                    consecutiveRerolls = 0
                }
                prevTargetHeading[s.id] = s.targetHeading
                prevChanged[s.id] = changed
            }

            for (wr in snap.wreckage) {
                assertTrue("Wreckage must stay below horizon: ${wr.waterlineY} vs ${snap.horizonY}", wr.waterlineY >= snap.horizonY + 1.5f)
                assertTrue("Wreckage must cull off-screen: x=${wr.x}", wr.x >= -wr.width && wr.x <= snap.worldWidth + wr.width)
            }
        }
        assertTrue("Expected zero consecutive boundary targetHeading re-roll jitter, saw $maxConsecutiveRerolls", maxConsecutiveRerolls <= 1)

        // Viewport resize should scale fighting ship positions rather than snapping them back to spawn
        val beforeResize = engine.snapshot()
        val beforeNorms = beforeResize.ships.filter { it.phase == com.example.battle.ShipPhase.FIGHTING }.associate { it.id to (it.x / beforeResize.worldWidth) }
        engine.updateViewport(2400f, 1080f)
        val afterResize = engine.snapshot()
        for (s in afterResize.ships) {
            val prevNorm = beforeNorms[s.id] ?: continue
            val newNorm = s.x / afterResize.worldWidth
            assertTrue("Expected resize to preserve relative X (was $prevNorm, now $newNorm)", abs(newNorm - prevNorm) < 0.08f)
        }
    }

    @Test
    fun alliesAndAxisFleetsDeployFactionLockedDistinctWarshipClasses() {
        // 1. Every pair of distinct ShipClass entries must render distinct 3D silhouettes
        val allClasses = com.example.battle.ShipClass.entries
        for (hiRes in listOf(true, false)) {
            val rendered = allClasses.associateWith { cls ->
                com.example.ui.PixelShipSprites.getShipSpriteForYaw(
                    shipClass = cls,
                    hiRes = hiRes,
                    heelFrame = 0,
                    bridgeBroken = false,
                    funnelBroken = false,
                    worldYaw = 0.85f
                )
            }
            for (i in allClasses.indices) {
                for (j in i + 1 until allClasses.size) {
                    val a = rendered[allClasses[i]]!!
                    val b = rendered[allClasses[j]]!!
                    val same = a.sprite.width == b.sprite.width &&
                        a.sprite.height == b.sprite.height &&
                        a.sprite.pixels.contentEquals(b.sprite.pixels) &&
                        a.mounts == b.mounts
                    assertTrue(
                        "Expected ${allClasses[i]} and ${allClasses[j]} to have distinct silhouettes (hiRes=$hiRes)",
                        !same
                    )
                }
            }
        }

        // 2. Left fleet must strictly deploy ALLIES and Right fleet strictly AXIS across combat & reinforcements
        val engine = NavalBattleEngine(Random(77))
        val seenLeft = HashSet<com.example.battle.ShipClass>()
        val seenRight = HashSet<com.example.battle.ShipClass>()
        repeat(4500) {
            engine.step(0.05f)
            val snap = engine.snapshot()
            val leftActive = snap.ships.filter { it.side == Side.LEFT }
            val rightActive = snap.ships.filter { it.side == Side.RIGHT }
            assertEquals("Active Allied ships must all be distinct classes", leftActive.size, leftActive.map { it.shipClass }.toSet().size)
            assertEquals("Active Axis ships must all be distinct classes", rightActive.size, rightActive.map { it.shipClass }.toSet().size)
            for (s in leftActive) {
                assertEquals("Left fleet must be ALLIES: ${s.shipClass}", com.example.battle.Faction.ALLIES, s.shipClass.faction)
                seenLeft.add(s.shipClass)
            }
            for (s in rightActive) {
                assertEquals("Right fleet must be AXIS: ${s.shipClass}", com.example.battle.Faction.AXIS, s.shipClass.faction)
                seenRight.add(s.shipClass)
            }
        }
        assertTrue("Expected multiple Allied warship classes deployed over battle, saw $seenLeft", seenLeft.size >= 4)
        assertTrue("Expected multiple Axis warship classes deployed over battle, saw $seenRight", seenRight.size >= 4)
    }

    private fun channelEnergy(stereo: ShortArray, channelOffset: Int): Double {
        var sum = 0.0
        var i = channelOffset
        while (i < stereo.size) {
            sum += abs(stereo[i].toInt())
            i += 2
        }
        return sum
    }
}
