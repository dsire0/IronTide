package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.battle.MunitionKind
import com.example.battle.ShipClass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Runtime loader, magenta chroma-keyer, and angle-indexed bank for the pre-rendered
 * 6-sheet voxel warship asset pack (hull 360°, turrets 360°, barrels 360°, munitions 360°,
 * combat VFX states, and sinking/wreck sequences).
 *
 * Currently bound to [ShipClass.COUNTY_CRUISER] (3-funnel cruiser) for ship hull/turrets/sinking,
 * plus shared voxel munitions and combat VFX across both 16-Bit (270p) and 8-Bit (180p) grids.
 */
internal object VoxelSpriteBank {

    const val ASSET_HULL = "aistudio/01_ship_hull_360_a5190fc4.jpg"
    const val ASSET_TURRETS = "aistudio/02_ship_turrets_360_4d5a07c2.jpg"
    const val ASSET_BARRELS = "aistudio/03_ship_barrels_360_3d3c14f5.jpg"
    const val ASSET_MUNITIONS = "aistudio/04_munitions_360_7d4fcf1a.jpg"
    const val ASSET_VFX = "aistudio/05_vfx_combat_states_94808354.jpg"
    const val ASSET_MAGAZINE_BLAST = "aistudio/33bfc11f-9379-47ac-840e-bdb5a90ffc6d_f0f13e1d.webp"
    const val ASSET_SINKING = "aistudio/06_ship_sinking_wreck_a31d4b4e.jpg"

    // Isometric vertical foreshortening factor matching the pre-rendered 3D voxel camera
    const val ISO_TILT = 0.76f
    private const val TWO_PI = (PI * 2.0).toFloat()
    private const val HALF_PI = (PI * 0.5).toFloat()

    data class DirectionalSprite(val sprite: RgbaSprite, val flipX: Boolean)

    class TierAssets(
        val hullCellPx: Int,
        val turretCellPx: Int,
        val barrelCellPx: Int,
        // 4 rows x 8 cols (32 cells) matching 01_ship_hull_360
        val hull360: Array<RgbaSprite>,
        // 4 rows x 8 cols (rows 0..3 triple turret & barrels)
        val turret360: Array<RgbaSprite>,
        val barrel360: Array<RgbaSprite>,
        // 4 quadrants per munition type: [0]=DOWN-LEFT, [1]=UP-LEFT, [2]=UP-RIGHT, [3]=DOWN-RIGHT
        val apShell: Array<DirectionalSprite>,
        val heShell: Array<DirectionalSprite>,
        val torpedo: Array<DirectionalSprite>,
        val tracer: Array<DirectionalSprite>,
        // 8-frame animations from 05_vfx_combat_states
        val waterPlume: Array<RgbaSprite>,
        val muzzleFlash: Array<RgbaSprite>,
        val shellExplosion: Array<RgbaSprite>,
        val magazineBlast: Array<RgbaSprite>,
        val smallFire: Array<RgbaSprite>,
        val largeFire: Array<RgbaSprite>,
        val craterFire: Array<RgbaSprite>,
        val smokePlume: Array<RgbaSprite>,
        // 4 rows x 8 cols from 06_ship_sinking_wreck
        val sinking: Array<RgbaSprite>
    ) {
        fun hullForYaw(worldYaw: Float): RgbaSprite {
            val idx = hullGridIndex(worldYaw)
            return hull360[idx]
        }

        fun turretForAzimuth(azimuthRad: Float): RgbaSprite =
            turret360[turretGridIndex(azimuthRad)]

        fun barrelForAzimuth(azimuthRad: Float): RgbaSprite =
            barrel360[turretGridIndex(azimuthRad)]

        fun sinkingFrame(bowFacingRight: Boolean, variantBit: Int, sinkProgress: Float): RgbaSprite {
            val row = if (bowFacingRight) {
                if ((variantBit and 1) == 0) 1 else 3
            } else {
                if ((variantBit and 1) == 0) 0 else 2
            }
            val col = (sinkProgress.coerceIn(0f, 0.999f) * 7f).toInt().coerceIn(0, 6)
            return sinking[row * 8 + col]
        }

        fun munitionForVelocity(kind: MunitionKind, vx: Float, vy: Float): DirectionalSprite? {
            val quad = when {
                vx < 0f && vy >= 0f -> 0 // DOWN-LEFT
                vx < 0f && vy < 0f -> 1  // UP-LEFT
                vx >= 0f && vy < 0f -> 2 // UP-RIGHT
                else -> 3                // DOWN-RIGHT
            }
            return when (kind) {
                MunitionKind.AP_SHELL -> apShell[quad]
                MunitionKind.HE_SALVO, MunitionKind.MORTAR -> heShell[quad]
                MunitionKind.TORPEDO -> torpedo[quad]
                MunitionKind.ROCKET -> tracer[quad]
                else -> null
            }
        }
    }

    private class LoadedBundle(
        val hiRes: TierAssets,
        val lowRes: TierAssets
    )

    @Volatile
    private var bundle: LoadedBundle? = null

    @Volatile
    private var loadingStarted = false

    val isLoaded: Boolean
        get() = bundle != null

    /** True for ship classes that render using this attached voxel ship asset pack. */
    fun hasVoxelHull(shipClass: ShipClass): Boolean = shipClass == ShipClass.COUNTY_CRUISER

    fun tier(hiRes: Boolean): TierAssets? = bundle?.let { if (hiRes) it.hiRes else it.lowRes }

    /**
     * Maps continuous [worldYaw] (0=+X right, +PI/2=down/toward camera, PI=-X left, -PI/2=up/away)
     * to the exact (row * 8 + col) cell in `01_ship_hull_360`.
     */
    fun hullGridIndex(worldYaw: Float): Int {
        val a = ((worldYaw % TWO_PI) + TWO_PI) % TWO_PI
        val quadrant = (a / HALF_PI).toInt().coerceIn(0, 3)
        val frac = ((a - quadrant * HALF_PI) / HALF_PI).coerceIn(0f, 1f)
        val col = (frac * 7f).roundToInt().coerceIn(0, 7)
        val row = when (quadrant) {
            0 -> 3 // RIGHT -> DOWN
            1 -> 0 // DOWN -> LEFT
            2 -> 1 // LEFT -> UP
            else -> 2 // UP -> RIGHT
        }
        return row * 8 + col
    }

    /**
     * Maps continuous screen-space [azimuthRad] to the exact (row * 8 + col) cell in rows 0..3
     * of `02_ship_turrets_360` and `03_ship_barrels_360` (skipping the stray UP frame at row 3 col 0).
     */
    fun turretGridIndex(azimuthRad: Float): Int {
        val a = ((azimuthRad % TWO_PI) + TWO_PI) % TWO_PI
        val quadrant = (a / HALF_PI).toInt().coerceIn(0, 3)
        val frac = ((a - quadrant * HALF_PI) / HALF_PI).coerceIn(0f, 1f)
        return when (quadrant) {
            0 -> {
                // RIGHT -> DOWN uses row 3 cols 1..7 and wraps cleanly to row 0 col 0 at +PI/2
                val step = (frac * 7f).roundToInt().coerceIn(0, 7)
                if (step >= 7) 0 else (3 * 8 + 1 + step)
            }
            1 -> {
                val col = (frac * 7f).roundToInt().coerceIn(0, 7)
                col // row 0
            }
            2 -> {
                val col = (frac * 7f).roundToInt().coerceIn(0, 7)
                8 + col // row 1
            }
            else -> {
                val col = (frac * 7f).roundToInt().coerceIn(0, 7)
                16 + col // row 2
            }
        }
    }

    /** Projects a centerline station [distPx] (+ = fore, - = aft) on the voxel hull at [worldYaw]. */
    fun projectHullStationX(worldYaw: Float, distPx: Float): Int =
        (cos(worldYaw) * distPx).roundToInt()

    fun projectHullStationY(worldYaw: Float, distPx: Float, deckLiftPx: Float): Int =
        (deckLiftPx + sin(worldYaw) * distPx * ISO_TILT).roundToInt()

    /** Launches one-time background decoding & chroma-keying so app startup never drops frames. */
    fun preloadAsync(context: Context, scope: CoroutineScope) {
        if (bundle != null || loadingStarted) return
        loadingStarted = true
        val appContext = context.applicationContext
        scope.launch(Dispatchers.Default) {
            if (!loadSync(appContext)) {
                loadingStarted = false
            }
        }
    }

    /** Synchronous loader (safe to call from background threads or Robolectric unit tests). */
    fun loadSync(context: Context): Boolean {
        if (bundle != null) return true
        return try {
            // Decode one sheet at a time so peak RAM stays ~8 MB instead of holding all 6 sheets (~47 MB) at once.
            val (hullHi, hullLo) = loadSheetPixels(context, ASSET_HULL) { pixels, w, h ->
                fun extract(hiRes: Boolean): Array<RgbaSprite> {
                    val sz = if (hiRes) 96 else 64
                    return Array(32) { idx ->
                        extractCell(pixels, w, h, 8, 4, idx % 8, idx / 8, sz, 0.50f, 0.54f, true, hiRes)
                    }
                }
                extract(true) to extract(false)
            } ?: return false

            val (turretHi, turretLo) = loadSheetPixels(context, ASSET_TURRETS) { pixels, w, h ->
                fun extract(hiRes: Boolean): Array<RgbaSprite> {
                    val sz = if (hiRes) 22 else 15
                    return Array(32) { idx ->
                        extractCell(pixels, w, h, 8, 8, idx % 8, idx / 8, sz, 0.50f, 0.52f, true, hiRes)
                    }
                }
                extract(true) to extract(false)
            } ?: return false

            val (barrelHi, barrelLo) = loadSheetPixels(context, ASSET_BARRELS) { pixels, w, h ->
                fun extract(hiRes: Boolean): Array<RgbaSprite> {
                    val sz = if (hiRes) 24 else 16
                    return Array(32) { idx ->
                        extractCell(pixels, w, h, 8, 8, idx % 8, idx / 8, sz, 0.50f, 0.50f, true, hiRes)
                    }
                }
                extract(true) to extract(false)
            } ?: return false

            val (munHi, munLo) = loadSheetPixels(context, ASSET_MUNITIONS) { pixels, w, h ->
                fun extractAll(hiRes: Boolean): Array<Array<DirectionalSprite>> {
                    val shellPx = if (hiRes) 11 else 8
                    val torpPx = if (hiRes) 15 else 10
                    fun quads(baseRow: Int, targetPx: Int, mirrorUpRight: Boolean = false): Array<DirectionalSprite> {
                        val dl = extractCell(pixels, w, h, 8, 16, 3, baseRow + 0, targetPx, 0.50f, 0.50f, true, hiRes)
                        val ul = extractCell(pixels, w, h, 8, 16, 4, baseRow + 1, targetPx, 0.50f, 0.50f, true, hiRes)
                        val ur = if (mirrorUpRight) {
                            DirectionalSprite(ul, flipX = true)
                        } else {
                            DirectionalSprite(
                                extractCell(pixels, w, h, 8, 16, 3, baseRow + 2, targetPx, 0.50f, 0.50f, true, hiRes),
                                flipX = false
                            )
                        }
                        val drRow = if (mirrorUpRight) baseRow + 2 else baseRow + 3
                        val drCol = if (mirrorUpRight) 3 else 2
                        val dr = extractCell(pixels, w, h, 8, 16, drCol, drRow, targetPx, 0.50f, 0.50f, true, hiRes)
                        return arrayOf(
                            DirectionalSprite(dl, flipX = false),
                            DirectionalSprite(ul, flipX = false),
                            ur,
                            DirectionalSprite(dr, flipX = false)
                        )
                    }
                    return arrayOf(
                        quads(0, shellPx),
                        quads(4, shellPx),
                        quads(8, torpPx),
                        quads(12, shellPx, mirrorUpRight = true)
                    )
                }
                extractAll(true) to extractAll(false)
            } ?: return false

            val (vfxHi, vfxLo) = loadSheetPixels(context, ASSET_VFX) { pixels, w, h ->
                fun extractAll(hiRes: Boolean): Array<Array<RgbaSprite>> {
                    fun row(r: Int, targetPx: Int, anchorY: Float): Array<RgbaSprite> =
                        Array(8) { col ->
                            extractCell(pixels, w, h, 8, 8, col, r, targetPx, 0.50f, anchorY, false, hiRes)
                        }
                    return arrayOf(
                        row(0, if (hiRes) 28 else 19, 0.78f),
                        row(1, if (hiRes) 18 else 12, 0.50f),
                        row(2, if (hiRes) 30 else 20, 0.54f),
                        row(4, if (hiRes) 13 else 9, 0.78f),
                        row(5, if (hiRes) 17 else 12, 0.78f),
                        row(6, if (hiRes) 19 else 13, 0.72f),
                        row(7, if (hiRes) 17 else 12, 0.76f)
                    )
                }
                extractAll(true) to extractAll(false)
            } ?: return false

            val (magHi, magLo) = loadSheetPixels(context, ASSET_MAGAZINE_BLAST) { pixels, w, h ->
                fun extract(hiRes: Boolean): Array<RgbaSprite> {
                    val sz = if (hiRes) 54 else 36
                    return Array(64) { idx ->
                        extractCell(pixels, w, h, 8, 8, idx % 8, idx / 8, sz, 0.50f, 0.80f, false, hiRes)
                    }
                }
                extract(true) to extract(false)
            } ?: return false

            val (sinkHi, sinkLo) = loadSheetPixels(context, ASSET_SINKING) { pixels, w, h ->
                fun extract(hiRes: Boolean): Array<RgbaSprite> {
                    val sz = if (hiRes) 96 else 64
                    return Array(32) { idx ->
                        extractCell(pixels, w, h, 8, 4, idx % 8, idx / 8, sz, 0.50f, 0.55f, true, hiRes)
                    }
                }
                extract(true) to extract(false)
            } ?: return false

            bundle = LoadedBundle(
                hiRes = TierAssets(
                    hullCellPx = 96, turretCellPx = 22, barrelCellPx = 24,
                    hull360 = hullHi, turret360 = turretHi, barrel360 = barrelHi,
                    apShell = munHi[0], heShell = munHi[1], torpedo = munHi[2], tracer = munHi[3],
                    waterPlume = vfxHi[0], muzzleFlash = vfxHi[1], shellExplosion = vfxHi[2],
                    magazineBlast = magHi, smallFire = vfxHi[3], largeFire = vfxHi[4],
                    craterFire = vfxHi[5], smokePlume = vfxHi[6], sinking = sinkHi
                ),
                lowRes = TierAssets(
                    hullCellPx = 64, turretCellPx = 15, barrelCellPx = 16,
                    hull360 = hullLo, turret360 = turretLo, barrel360 = barrelLo,
                    apShell = munLo[0], heShell = munLo[1], torpedo = munLo[2], tracer = munLo[3],
                    waterPlume = vfxLo[0], muzzleFlash = vfxLo[1], shellExplosion = vfxLo[2],
                    magazineBlast = magLo, smallFire = vfxLo[3], largeFire = vfxLo[4],
                    craterFire = vfxLo[5], smokePlume = vfxLo[6], sinking = sinkLo
                )
            )
            true
        } catch (_: Throwable) {
            false
        }
    }

    private inline fun <T> loadSheetPixels(
        context: Context,
        path: String,
        extract: (pixels: IntArray, width: Int, height: Int) -> T
    ): T? {
        val bmp = decodeAsset(context, path) ?: return null
        val w = bmp.width
        val h = bmp.height
        val pixels = try {
            IntArray(w * h).also { bmp.getPixels(it, 0, w, 0, 0, w, h) }
        } finally {
            bmp.recycle()
        }
        return extract(pixels, w, h)
    }

    private fun decodeAsset(context: Context, path: String): Bitmap? {
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        return context.assets.open(path).use { stream ->
            BitmapFactory.decodeStream(stream, null, opts)
        }
    }

    /**
     * Slices cell ([col], [row]) from an uncompressed ARGB sheet array, strips and despills
     * `#FF00FF` magenta background (including JPEG compression halos & semi-transparent smoke),
     * downsamples cleanly with alpha-weighted box filtering, quantizes to 16-bit/8-bit palette,
     * and tight-crops transparent margins while preserving the exact cell-relative anchor.
     */
    internal fun extractCell(
        sheet: IntArray,
        sheetW: Int,
        sheetH: Int,
        cols: Int,
        rows: Int,
        col: Int,
        row: Int,
        targetSize: Int,
        anchorNormX: Float,
        anchorNormY: Float,
        opaqueCutout: Boolean,
        hiRes: Boolean
    ): RgbaSprite {
        val sx0 = (col * sheetW) / cols
        val sx1 = ((col + 1) * sheetW) / cols
        val sy0 = (row * sheetH) / rows
        val sy1 = ((row + 1) * sheetH) / rows
        val cellW = (sx1 - sx0).coerceAtLeast(1)
        val cellH = (sy1 - sy0).coerceAtLeast(1)

        val dstW = targetSize.coerceAtLeast(4)
        val dstH = ((targetSize.toFloat() * cellH / cellW).roundToInt()).coerceAtLeast(4)
        val raw = IntArray(dstW * dstH)

        var minX = dstW
        var minY = dstH
        var maxX = -1
        var maxY = -1

        for (dy in 0 until dstH) {
            val yStart = sy0 + (dy * cellH) / dstH
            val yEnd = max(yStart + 1, sy0 + ((dy + 1) * cellH) / dstH)
            for (dx in 0 until dstW) {
                val xStart = sx0 + (dx * cellW) / dstW
                val xEnd = max(xStart + 1, sx0 + ((dx + 1) * cellW) / dstW)

                var rSum = 0f
                var gSum = 0f
                var bSum = 0f
                var aSum = 0f
                var sampleCount = 0

                for (py in yStart until min(yEnd, sy1)) {
                    val rowOff = py * sheetW
                    for (px in xStart until min(xEnd, sx1)) {
                        sampleCount++
                        val cleaned = chromaKeyDespillPixel(sheet[rowOff + px], opaqueCutout)
                        val a = (cleaned ushr 24) and 0xFF
                        if (a > 0) {
                            val af = a / 255f
                            rSum += ((cleaned ushr 16) and 0xFF) * af
                            gSum += ((cleaned ushr 8) and 0xFF) * af
                            bSum += (cleaned and 0xFF) * af
                            aSum += af
                        }
                    }
                }

                if (sampleCount == 0 || aSum <= 0.001f) continue
                val coverage = aSum / sampleCount.toFloat()
                val outA = if (opaqueCutout) {
                    if (coverage >= 0.36f) 255 else 0
                } else {
                    (coverage * 255f).roundToInt().coerceIn(0, 255)
                }
                if (outA < 10) continue

                val r = (rSum / aSum).roundToInt().coerceIn(0, 255)
                val g = (gSum / aSum).roundToInt().coerceIn(0, 255)
                val b = (bSum / aSum).roundToInt().coerceIn(0, 255)
                val rgb = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                val qRgb = if (hiRes) PixelGrid.quantize16Bit(rgb) else PixelGrid.quantize8Bit(rgb)
                raw[dy * dstW + dx] = (outA shl 24) or (qRgb and 0x00FFFFFF)

                if (dx < minX) minX = dx
                if (dx > maxX) maxX = dx
                if (dy < minY) minY = dy
                if (dy > maxY) maxY = dy
            }
        }

        if (maxX < minX || maxY < minY) {
            return RgbaSprite(1, 1, 0, 0, IntArray(1))
        }

        val cropW = maxX - minX + 1
        val cropH = maxY - minY + 1
        val cropped = IntArray(cropW * cropH)
        for (y in 0 until cropH) {
            System.arraycopy(raw, (minY + y) * dstW + minX, cropped, y * cropW, cropW)
        }
        val anchorX = (dstW * anchorNormX).roundToInt() - minX
        val anchorY = (dstH * anchorNormY).roundToInt() - minY
        return RgbaSprite(cropW, cropH, anchorX, anchorY, cropped)
    }

    /**
     * Removes pure `#FF00FF` chroma-key background and un-blends magenta edge/smoke spill
     * so JPEG halo pixels recover their true underlying steel/smoke RGB without purple fringes.
     */
    internal fun chromaKeyDespillPixel(argb: Int, opaqueCutout: Boolean): Int {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        val minRB = min(r, b)
        val magentaExcess = minRB - g

        if (magentaExcess >= 145 || (r > 185 && b > 185 && g < 110)) {
            return 0
        }
        if (magentaExcess <= 22) {
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        val bgFrac = (magentaExcess / 255f).coerceIn(0f, 0.94f)
        val alphaF = (1f - bgFrac).coerceIn(0.06f, 1f)
        if (opaqueCutout && alphaF < 0.58f) {
            return 0
        }

        val rClean = ((r - bgFrac * 255f) / alphaF).roundToInt().coerceIn(0, 255)
        val gClean = (g / alphaF).roundToInt().coerceIn(0, 255)
        val bClean = ((b - bgFrac * 255f) / alphaF).roundToInt().coerceIn(0, 255)
        val outA = if (opaqueCutout) 255 else (alphaF * 255f).roundToInt().coerceIn(0, 255)
        return (outA shl 24) or (rClean shl 16) or (gClean shl 8) or bClean
    }
}
