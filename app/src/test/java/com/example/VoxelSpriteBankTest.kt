package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.battle.MunitionKind
import com.example.battle.NavalBattleEngine
import com.example.battle.ShipClass
import com.example.ui.EightBitRenderer
import com.example.ui.PixelGrid
import com.example.ui.SixteenBitRenderer
import com.example.ui.VoxelSpriteBank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VoxelSpriteBankTest {

    @Test
    fun chromaKeyStripsMagentaAndDespillsSmokeWithoutCorruptingShipColors() {
        // Pure magenta background -> fully transparent
        assertEquals(0, VoxelSpriteBank.chromaKeyDespillPixel(0xFFFF00FF.toInt(), opaqueCutout = true))
        assertEquals(0, VoxelSpriteBank.chromaKeyDespillPixel(0xFFFF00FF.toInt(), opaqueCutout = false))

        // Neutral steel grey & anti-fouling red hull stay opaque
        val steel = VoxelSpriteBank.chromaKeyDespillPixel(0xFF828A94.toInt(), opaqueCutout = true)
        assertEquals(0xFF, (steel ushr 24) and 0xFF)
        val redHull = VoxelSpriteBank.chromaKeyDespillPixel(0xFFA8282A.toInt(), opaqueCutout = true)
        assertEquals(0xFF, (redHull ushr 24) and 0xFF)

        // 50% dark grey smoke blended over #FF00FF recovers neutral grey with partial alpha
        val smokeOverMagenta = 0xFF8E0F8E.toInt()
        val cleaned = VoxelSpriteBank.chromaKeyDespillPixel(smokeOverMagenta, opaqueCutout = false)
        val a = (cleaned ushr 24) and 0xFF
        val r = (cleaned ushr 16) and 0xFF
        val g = (cleaned ushr 8) and 0xFF
        val b = cleaned and 0xFF
        assertTrue("Expected partial alpha for smoke, got $a", a in 90..165)
        assertTrue("Expected despilled smoke without pink tint (r=$r g=$g b=$b)", kotlin.math.abs(r - g) < 20 && kotlin.math.abs(b - g) < 20)
    }

    @Test
    fun turretIndexNeverSelectsStrayDuplicateCellAndHullCoversAllQuadrants() {
        val hullSeen = HashSet<Int>()
        for (deg in 0 until 360 step 5) {
            val rad = deg * (PI.toFloat() / 180f)
            hullSeen.add(VoxelSpriteBank.hullGridIndex(rad))
            val tIdx = VoxelSpriteBank.turretGridIndex(rad)
            assertNotEquals("Turret index must skip anomalous row 3 col 0 cell", 24, tIdx)
            assertTrue("Turret index out of range: $tIdx", tIdx in 0..31)
        }
        assertTrue("Expected hull lookup to span >= 24 distinct angles, got ${hullSeen.size}", hullSeen.size >= 24)
    }

    @Test
    fun allSixAttachedSheetsDecodeAndRenderInBothRetroModes() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertTrue("Expected VoxelSpriteBank.loadSync to load all 6 attached sheets", VoxelSpriteBank.loadSync(context))
        assertTrue(VoxelSpriteBank.isLoaded)
        assertTrue(VoxelSpriteBank.hasVoxelHull(ShipClass.COUNTY_CRUISER))

        for (hiRes in listOf(true, false)) {
            val tier = VoxelSpriteBank.tier(hiRes)
            assertNotNull("Expected tier(hiRes=$hiRes) to be loaded", tier)
            tier!!
            assertTrue("Hull sprite should have opaque pixels", tier.hullForYaw(0f).pixels.any { (it ushr 24) > 0 })
            assertTrue("Turret sprite should have opaque pixels", tier.turretForAzimuth(0.4f).pixels.any { (it ushr 24) > 0 })
            assertTrue("Barrel sprite should have opaque pixels", tier.barrelForAzimuth(0.4f).pixels.any { (it ushr 24) > 0 })
            assertTrue("Sinking sprite should have opaque pixels", tier.sinkingFrame(true, 0, 0.35f).pixels.any { (it ushr 24) > 0 })
            assertNotNull(tier.munitionForVelocity(MunitionKind.AP_SHELL, 50f, -10f))
            assertNotNull(tier.munitionForVelocity(MunitionKind.HE_SALVO, -50f, 10f))
            assertNotNull(tier.munitionForVelocity(MunitionKind.TORPEDO, 30f, 0f))
            assertNotNull(tier.munitionForVelocity(MunitionKind.ROCKET, 40f, -30f))
            assertTrue("Water plume should have visible pixels", tier.waterPlume[3].pixels.any { (it ushr 24) > 0 })
            assertTrue("Explosion should have visible pixels", tier.shellExplosion[3].pixels.any { (it ushr 24) > 0 })
            assertEquals("Expected 64-frame updated magazine blast spritesheet", 64, tier.magazineBlast.size)
            assertTrue("Magazine blast early frame should have visible pixels", tier.magazineBlast[0].pixels.any { (it ushr 24) > 0 })
            assertTrue("Magazine blast mushroom frame should have visible pixels", tier.magazineBlast[28].pixels.any { (it ushr 24) > 0 })
            assertTrue("Magazine blast late smoke frame should have visible pixels", tier.magazineBlast[63].pixels.any { (it ushr 24) > 0 })
        }

        // Render a live battle snapshot containing COUNTY_CRUISER in both 16-bit and 8-bit modes
        val engine = NavalBattleEngine(Random(11))
        repeat(80) { engine.step(0.05f) }
        val snap = engine.snapshot()
        assertTrue("Expected COUNTY_CRUISER in active fleet", snap.ships.any { it.shipClass == ShipClass.COUNTY_CRUISER })

        val grid16 = PixelGrid(480, 270)
        SixteenBitRenderer.renderToGrid(grid16, snap)
        assertTrue(grid16.pixels.any { it != 0 })

        val grid8 = PixelGrid(320, 180)
        EightBitRenderer.renderToGrid(grid8, snap)
        assertTrue(grid8.pixels.any { it != 0 })
    }
}
