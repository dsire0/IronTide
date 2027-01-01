package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import com.example.audio.NavalAudioRouter
import com.example.battle.ExplosionBurst
import com.example.battle.NavalBattleEngine
import com.example.battle.StarShell
import com.example.battle.WaterPlume
import com.example.ui.GridMetrics
import com.example.ui.OledRenderer
import com.example.ui.PixelSurface
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CrashRegressionRobolectricTest {

    @Test
    fun pixelSurfaceHandlesViewportResizesWithoutRecycledBitmapCrash() {
        val surface = PixelSurface()
        val drawScope = CanvasDrawScope()
        val target = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888).asImageBitmap()
        val canvas = Canvas(target)

        val sizes = listOf(
            GridMetrics.compute(1280f, 720f, targetHeightPx = 180, minPixelScale = 3),
            GridMetrics.compute(2400f, 1080f, targetHeightPx = 180, minPixelScale = 3),
            GridMetrics.compute(2340f, 1080f, targetHeightPx = 270, minPixelScale = 2),
            GridMetrics.compute(1920f, 1080f, targetHeightPx = 180, minPixelScale = 3)
        )
        for (metrics in sizes) {
            val grid = surface.obtain(metrics)
            grid.clear(0xFF102030.toInt())
            repeat(3) {
                drawScope.draw(Density(1f), LayoutDirection.Ltr, canvas, Size(640f, 360f)) {
                    with(surface) { blit(metrics) }
                }
            }
        }
    }

    @Test
    fun oledRendererHandlesZeroSizeViewportAndSpawnFramePlumesSafely() {
        val engine = NavalBattleEngine(Random(17))
        repeat(60) { engine.step(0.05f) }
        val baseSnap = engine.snapshot()
        val edgeSnap = baseSnap.copy(
            waterPlumes = listOf(WaterPlume(x = 120f, y = 140f, age = 0f, duration = 0.8f, maxHeight = 24f)),
            starShells = listOf(StarShell(id = 1, x = 160f, y = 30f, vx = 0f, vy = 2f, age = 0f, duration = 4f, deployed = true)),
            explosions = listOf(ExplosionBurst(x = 180f, y = 130f, age = 0f, duration = 0.9f, maxRadius = 22f, isMagazineBlast = true))
        )

        val drawScope = CanvasDrawScope()
        val target = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888).asImageBitmap()
        val canvas = Canvas(target)

        // Zero-size and 1px transient layout passes must never throw IllegalArgumentException
        for (sz in listOf(Size.Zero, Size(0f, 180f), Size(320f, 0f), Size(1f, 1f), Size(320f, 180f))) {
            drawScope.draw(Density(1f), LayoutDirection.Ltr, canvas, sz) {
                with(OledRenderer) { render(edgeSnap) }
            }
        }
    }

    @Test
    fun audioRouterSurvivesRapidStartStopPauseResumeCycles() {
        val router = NavalAudioRouter()
        repeat(5) {
            router.start()
            Thread.sleep(15)
            router.stop()
        }
        // Idempotent extra stop must never throw
        router.stop()
    }

    @Test
    fun launcherForegroundLivesInNodpiAndDecodesWithoutHugeUpscale() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(context.resources, R.drawable.ic_irontide_foreground_1798344338658, opts)
        assertTrue(
            "Expected bounded nodpi foreground icon (<= 512px), got ${opts.outWidth}x${opts.outHeight}",
            opts.outWidth in 1..512 && opts.outHeight in 1..512
        )
    }

    @Test
    fun blitRgbaSpriteClipsScaledSpritesPastViewportEdgesSafely() {
        val grid = com.example.ui.PixelGrid(64, 32)
        val solidSprite = com.example.ui.RgbaSprite(
            width = 16,
            height = 16,
            anchorX = 8,
            anchorY = 8,
            pixels = IntArray(16 * 16) { 0xFFFFFFFF.toInt() }
        )
        // Reproduces fromIndex > toIndex when a scale=2 RgbaSprite extends past left/right/top/bottom edges
        for (ax in listOf(-20, -2, 0, 63, 66, 90)) {
            for (ay in listOf(-20, 0, 16, 31, 50)) {
                grid.blitRgbaSprite(solidSprite, ax, ay, scale = 2, alpha = 1f)
                grid.blitRgbaSprite(solidSprite, ax, ay, scale = 2, alpha = 0.5f)
            }
        }
        val indexed = com.example.ui.PixelSprite(8, 8, 4, 4, ByteArray(64) { 1 })
        val lut = intArrayOf(0, 0xFFFFFFFF.toInt())
        grid.blitSpriteBlended(indexed, 63, 31, lut, alpha = 0.5f, clipMaxY = 100, scale = 2)
    }
}
