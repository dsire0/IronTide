package com.example.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Exact integer-scaled virtual pixel grid geometry so every virtual pixel maps
 * to an identical N x N block of physical screen pixels (zero shimmer or stretching).
 */
data class GridMetrics(
    val gridW: Int,
    val gridH: Int,
    val pixelSizePx: Int,
    val dstWidthPx: Int,
    val dstHeightPx: Int,
    val dstOffsetX: Int = 0,
    val dstOffsetY: Int = 0
) {
    companion object {
        fun compute(
            canvasWidthPx: Float,
            canvasHeightPx: Float,
            targetHeightPx: Int,
            minPixelScale: Int
        ): GridMetrics {
            val safeW = canvasWidthPx.coerceAtLeast(1f)
            val safeH = canvasHeightPx.coerceAtLeast(1f)
            val pixelSize = (safeH / targetHeightPx.toFloat()).roundToInt().coerceAtLeast(minPixelScale)
            val gw = ceil(safeW / pixelSize.toFloat()).toInt().coerceAtLeast(64)
            val gh = ceil(safeH / pixelSize.toFloat()).toInt().coerceAtLeast(48)
            val dstW = gw * pixelSize
            val dstH = gh * pixelSize
            // Center any overscan on exact integer physical pixels to eliminate edge bias
            val offX = -((dstW - safeW.roundToInt()).coerceAtLeast(0) / 2)
            val offY = -((dstH - safeH.roundToInt()).coerceAtLeast(0) / 2)
            return GridMetrics(
                gridW = gw,
                gridH = gh,
                pixelSizePx = pixelSize,
                dstWidthPx = dstW,
                dstHeightPx = dstH,
                dstOffsetX = offX,
                dstOffsetY = offY
            )
        }
    }
}

/**
 * Reusable offscreen integer pixel framebuffer supporting:
 * - Strict integer-gridlocked solid pixel fills (rects, discs)
 * - Crisp Bresenham lines & Midpoint circles (zero vector anti-aliasing)
 * - Clean pixel-locked integer Porter-Duff alpha compositing (zero crawling dither static)
 * - Fast bounded additive radial pixel lighting (for Noita-style dynamic illumination)
 */
class PixelGrid(val width: Int, val height: Int) {

    val pixels: IntArray = IntArray(width * height)

    companion object {
        // Curated high-contrast 8-bit console palette (vivid day/dusk + clean nocturnal separation)
        private val CONSOLE_8BIT_PALETTE = intArrayOf(
            0xFF06080E.toInt(), 0xFF0A1020.toInt(), 0xFF101B34.toInt(), 0xFF18294C.toInt(),
            0xFF1F3864.toInt(), 0xFF2B5288.toInt(), 0xFF3E72B4.toInt(), 0xFF5C98DC.toInt(),
            0xFF8CC4F4.toInt(), 0xFFC4E8FC.toInt(), 0xFFECF6FF.toInt(), 0xFFFCFCFC.toInt(),
            // Cool Atlantic steel blues & naval greys
            0xFF1A222E.toInt(), 0xFF283444.toInt(), 0xFF3C4D62.toInt(), 0xFF566C84.toInt(),
            0xFF7690AA.toInt(), 0xFFA0B8D0.toInt(), 0xFFC8DCEE.toInt(),
            // Axis gunmetal iron & warm ivory dazzle
            0xFF181A20.toInt(), 0xFF2B2E36.toInt(), 0xFF464A54.toInt(), 0xFF686D78.toInt(),
            0xFF9297A0.toInt(), 0xFFC0C4CC.toInt(), 0xFFE4E6EC.toInt(),
            // Deep oceanic teals & foam
            0xFF071628.toInt(), 0xFF0E2844.toInt(), 0xFF163C64.toInt(), 0xFF225686.toInt(),
            0xFF3878AC.toInt(), 0xFF6AA4CC.toInt(), 0xFFB4DCF4.toInt(),
            // Dusk violets, crimson horizons & golden sunsets
            0xFF261C4C.toInt(), 0xFF4C2658.toInt(), 0xFF7E3458.toInt(), 0xFFB84C42.toInt(),
            0xFFDC7434.toInt(), 0xFFF4A850.toInt(), 0xFFFCD874.toInt(),
            // Incandescent ordnance, fire & dark soot
            0xFF5C1414.toInt(), 0xFF9E1C16.toInt(), 0xFFD82818.toInt(), 0xFFFF6818.toInt(),
            0xFFFFB424.toInt(), 0xFFFFE854.toInt(), 0xFFFFFCE0.toInt(),
            // Warm teak & muted brass
            0xFF48382A.toInt(), 0xFF785E42.toInt(), 0xFFB2946C.toInt(),
            // Crisp cyan highlights & cockpit glass
            0xFF64B8E4.toInt(), 0xFF9CE0FC.toInt()
        )

        fun quantize8Bit(color: Color): Int = quantize8Bit(color.toArgb())

        fun quantize8Bit(argb: Int): Int {
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF
            var best = CONSOLE_8BIT_PALETTE[0]
            var bestDist = Int.MAX_VALUE
            for (c in CONSOLE_8BIT_PALETTE) {
                val cr = (c ushr 16) and 0xFF
                val cg = (c ushr 8) and 0xFF
                val cb = c and 0xFF
                val dr = r - cr
                val dg = g - cg
                val db = b - cb
                val dist = dr * dr * 2 + dg * dg * 4 + db * db * 3
                if (dist < bestDist) {
                    bestDist = dist
                    best = c
                }
            }
            return (0xFF shl 24) or (best and 0x00FFFFFF)
        }

        /** Authentic idempotent 15-bit RGB555 hardware quantization. */
        fun quantize16Bit(color: Color): Int = quantize16Bit(color.toArgb())

        fun quantize16Bit(argb: Int): Int {
            val r5 = (((argb ushr 16) and 0xFF) * 31 + 127) / 255
            val g5 = (((argb ushr 8) and 0xFF) * 31 + 127) / 255
            val b5 = ((argb and 0xFF) * 31 + 127) / 255
            val r = (r5 shl 3) or (r5 ushr 2)
            val g = (g5 shl 3) or (g5 ushr 2)
            val b = (b5 shl 3) or (b5 ushr 2)
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        fun lerpArgb(a: Int, b: Int, t: Float, sixteenBit: Boolean): Int {
            val k = t.coerceIn(0f, 1f)
            val ar = (a ushr 16) and 0xFF
            val ag = (a ushr 8) and 0xFF
            val ab = a and 0xFF
            val br = (b ushr 16) and 0xFF
            val bg = (b ushr 8) and 0xFF
            val bb = b and 0xFF
            val r = (ar + (br - ar) * k).roundToInt().coerceIn(0, 255)
            val g = (ag + (bg - ag) * k).roundToInt().coerceIn(0, 255)
            val bl = (ab + (bb - ab) * k).roundToInt().coerceIn(0, 255)
            val raw = (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
            return if (sixteenBit) quantize16Bit(raw) else quantize8Bit(raw)
        }

        /** Deterministic integer hash for per-pixel Noita material grain (zero allocations). */
        fun grainHash(x: Int, y: Int, seed: Int = 0): Int {
            var h = x * 374761393 + y * 668265263 + seed * 1442695041
            h = (h xor (h ushr 13)) * 1274126177
            return h xor (h ushr 16)
        }

        /** Consistent half-up pixel-center snapping (avoids banker's-rounding flicker near 0.5). */
        fun snapToGrid(value: Float): Int = floor(value + 0.5f).toInt()

        /** Adjusts pixel brightness by signed delta (-60..+60) cleanly. */
        fun shadeArgb(argb: Int, delta: Int): Int {
            val r = (((argb ushr 16) and 0xFF) + delta).coerceIn(0, 255)
            val g = (((argb ushr 8) and 0xFF) + delta).coerceIn(0, 255)
            val b = ((argb and 0xFF) + delta).coerceIn(0, 255)
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        fun blendArgb(dst: Int, src: Int, alpha255: Int): Int {
            val a = alpha255.coerceIn(0, 255)
            if (a == 0) return dst
            if (a == 255) return (0xFF shl 24) or (src and 0x00FFFFFF)
            val inv = 255 - a
            val dr = (dst ushr 16) and 0xFF
            val dg = (dst ushr 8) and 0xFF
            val db = dst and 0xFF
            val sr = (src ushr 16) and 0xFF
            val sg = (src ushr 8) and 0xFF
            val sb = src and 0xFF
            val r = (sr * a + dr * inv) / 255
            val g = (sg * a + dg * inv) / 255
            val b = (sb * a + db * inv) / 255
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    fun clear(argb: Int) {
        pixels.fill(argb)
    }

    fun setPixel(x: Int, y: Int, argb: Int) {
        if (x !in 0 until width || y !in 0 until height) return
        pixels[y * width + x] = argb
    }

    fun blendPixel(x: Int, y: Int, argb: Int, alpha: Float) {
        if (alpha <= 0.004f || x !in 0 until width || y !in 0 until height) return
        val a255 = (alpha * 255f).roundToInt().coerceIn(0, 255)
        val idx = y * width + x
        pixels[idx] = blendArgb(pixels[idx], argb, a255)
    }

    fun fillRect(x: Int, y: Int, w: Int, h: Int, argb: Int) {
        if (w <= 0 || h <= 0) return
        val x0 = max(0, x)
        val y0 = max(0, y)
        val x1 = min(width, x + w)
        val y1 = min(height, y + h)
        if (x0 >= x1 || y0 >= y1) return
        for (row in y0 until y1) {
            val off = row * width
            pixels.fill(argb, off + x0, off + x1)
        }
    }

    fun blendRect(x: Int, y: Int, w: Int, h: Int, argb: Int, alpha: Float) {
        if (w <= 0 || h <= 0 || alpha <= 0.004f) return
        if (alpha >= 0.995f) {
            fillRect(x, y, w, h, argb)
            return
        }
        val a255 = (alpha * 255f).roundToInt().coerceIn(0, 255)
        val x0 = max(0, x)
        val y0 = max(0, y)
        val x1 = min(width, x + w)
        val y1 = min(height, y + h)
        if (x0 >= x1 || y0 >= y1) return
        for (py in y0 until y1) {
            val rowOff = py * width
            for (px in x0 until x1) {
                pixels[rowOff + px] = blendArgb(pixels[rowOff + px], argb, a255)
            }
        }
    }

    /** Clean stepped vertical band fill with zero noisy dithering. */
    fun fillBands(yStart: Int, yEnd: Int, bandColors: IntArray) {
        val top = max(0, yStart)
        val bottom = min(height, yEnd)
        val totalH = (yEnd - yStart).coerceAtLeast(1)
        val count = bandColors.size
        if (count == 0 || top >= bottom) return
        for (py in top until bottom) {
            val idx = (((py - yStart) * count) / totalH).coerceIn(0, count - 1)
            val off = py * width
            pixels.fill(bandColors[idx], off, off + width)
        }
    }

    /** Crisp integer Bresenham line rasterizer (zero anti-aliasing). */
    fun drawLine(x0: Int, y0: Int, x1: Int, y1: Int, argb: Int, thickness: Int = 1) {
        var cx = x0
        var cy = y0
        val dx = abs(x1 - x0)
        val dy = -abs(y1 - y0)
        val sx = if (x0 < x1) 1 else -1
        val sy = if (y0 < y1) 1 else -1
        var err = dx + dy
        val half = thickness / 2
        while (true) {
            if (thickness <= 1) {
                setPixel(cx, cy, argb)
            } else {
                fillRect(cx - half, cy - half, thickness, thickness, argb)
            }
            if (cx == x1 && cy == y1) break
            val e2 = err shl 1
            if (e2 >= dy) {
                err += dy
                cx += sx
            }
            if (e2 <= dx) {
                err += dx
                cy += sy
            }
        }
    }

    fun blendLine(x0: Int, y0: Int, x1: Int, y1: Int, argb: Int, alpha: Float) {
        var cx = x0
        var cy = y0
        val dx = abs(x1 - x0)
        val dy = -abs(y1 - y0)
        val sx = if (x0 < x1) 1 else -1
        val sy = if (y0 < y1) 1 else -1
        var err = dx + dy
        while (true) {
            blendPixel(cx, cy, argb, alpha)
            if (cx == x1 && cy == y1) break
            val e2 = err shl 1
            if (e2 >= dy) {
                err += dy
                cx += sx
            }
            if (e2 <= dx) {
                err += dx
                cy += sy
            }
        }
    }

    fun fillDisc(cx: Int, cy: Int, r: Int, argb: Int) {
        if (r <= 0) {
            setPixel(cx, cy, argb)
            return
        }
        val r2 = r * r
        val y0 = max(0, cy - r)
        val y1 = min(height - 1, cy + r)
        for (py in y0..y1) {
            val dy = py - cy
            val span = sqrt((r2 - dy * dy).coerceAtLeast(0).toFloat()).toInt()
            val x0 = max(0, cx - span)
            val x1 = min(width - 1, cx + span)
            if (x0 <= x1) {
                fillRect(x0, py, x1 - x0 + 1, 1, argb)
            }
        }
    }

    /** Clean pixel-locked soft radial disc (no checkerboard dot shimmer). */
    fun blendDisc(cx: Int, cy: Int, r: Int, argb: Int, maxAlpha: Float) {
        if (r <= 0 || maxAlpha <= 0.01f) return
        val rF = r.toFloat()
        val y0 = max(0, cy - r)
        val y1 = min(height - 1, cy + r)
        val x0 = max(0, cx - r)
        val x1 = min(width - 1, cx + r)
        for (py in y0..y1) {
            val dy = (py - cy).toFloat()
            val rowOff = py * width
            for (px in x0..x1) {
                val dx = (px - cx).toFloat()
                val d = sqrt(dx * dx + dy * dy)
                if (d <= rF) {
                    val falloff = 1f - d / rF
                    val a = (falloff * falloff * maxAlpha * 255f).roundToInt()
                    if (a > 0) {
                        pixels[rowOff + px] = blendArgb(pixels[rowOff + px], argb, a)
                    }
                }
            }
        }
    }

    /** Midpoint circle algorithm for crisp 1px pixel-art shockwave rings. */
    fun drawCircleOutline(cx: Int, cy: Int, r: Int, argb: Int) {
        if (r <= 0) return
        var x = r
        var y = 0
        var err = 1 - r
        while (x >= y) {
            setPixel(cx + x, cy + y, argb)
            setPixel(cx + y, cy + x, argb)
            setPixel(cx - y, cy + x, argb)
            setPixel(cx - x, cy + y, argb)
            setPixel(cx - x, cy - y, argb)
            setPixel(cx - y, cy - x, argb)
            setPixel(cx + y, cy - x, argb)
            setPixel(cx + x, cy - y, argb)
            y++
            if (err < 0) {
                err += (y shl 1) + 1
            } else {
                x--
                err += ((y - x) shl 1) + 1
            }
        }
    }

    /**
     * Clean pixel-locked volumetric searchlight cone using integer alpha blending
     * (stays 100% locked to the integer pixel grid with zero checkerboard dot crawl).
     */
    fun blendSearchlightCone(
        ox: Int,
        oy: Int,
        dirSign: Float,
        angleRad: Float,
        lengthPx: Float,
        halfSpreadRad: Float,
        argb: Int,
        maxAlpha: Float
    ) {
        if (lengthPx <= 2f || maxAlpha <= 0.01f) return
        val a1 = angleRad - halfSpreadRad
        val a2 = angleRad + halfSpreadRad
        val p1x = ox + cos(a1) * dirSign * lengthPx
        val p1y = oy + sin(a1) * lengthPx
        val p2x = ox + cos(a2) * dirSign * lengthPx
        val p2y = oy + sin(a2) * lengthPx

        val minX = max(0, min(ox, min(p1x.toInt(), p2x.toInt())))
        val maxX = min(width - 1, max(ox, max(p1x.toInt(), p2x.toInt())))
        val minY = max(0, min(oy, min(p1y.toInt(), p2y.toInt())))
        val maxY = min(height - 1, max(oy, max(p1y.toInt(), p2y.toInt())))
        if (minX > maxX || minY > maxY) return

        val axisX = cos(angleRad) * dirSign
        val axisY = sin(angleRad)
        val invLen = 1f / lengthPx
        val invSpread = 1f / halfSpreadRad.coerceAtLeast(0.01f)
        val cosMin = cos(halfSpreadRad)

        for (py in minY..maxY) {
            val dy = (py - oy).toFloat()
            val rowOff = py * width
            for (px in minX..maxX) {
                val dx = (px - ox).toFloat()
                val distSq = dx * dx + dy * dy
                if (distSq < 1f || distSq > lengthPx * lengthPx) continue
                val dist = sqrt(distSq)
                val dot = (dx * axisX + dy * axisY) / dist
                if (dot < cosMin) continue
                val angDiff = abs(atan2(dx * axisY - dy * axisX, dx * axisX + dy * axisY))
                val edgeFade = (1f - angDiff * invSpread).coerceIn(0f, 1f)
                val distFade = (1f - dist * invLen).coerceIn(0f, 1f)
                val a = (maxAlpha * distFade * (0.35f + 0.65f * edgeFade) * 255f).roundToInt()
                if (a > 0) {
                    pixels[rowOff + px] = blendArgb(pixels[rowOff + px], argb, a)
                }
            }
        }
    }

    /**
     * Noita-style dynamic additive pixel-grid illumination: warm fire/flare/muzzle/blast
     * light physically illuminates surrounding hull steel, smoke, clouds, and waves.
     */
    fun addRadialLight(cx: Int, cy: Int, radius: Int, lightRgb: Int, intensity: Float) {
        if (radius <= 1 || intensity <= 0.02f) return
        val lr = ((lightRgb ushr 16) and 0xFF) * intensity
        val lg = ((lightRgb ushr 8) and 0xFF) * intensity
        val lb = (lightRgb and 0xFF) * intensity
        val rF = radius.toFloat()
        val r2 = radius * radius

        val y0 = max(0, cy - radius)
        val y1 = min(height - 1, cy + radius)
        val x0 = max(0, cx - radius)
        val x1 = min(width - 1, cx + radius)
        if (x0 > x1 || y0 > y1) return

        for (py in y0..y1) {
            val dy = py - cy
            val dy2 = dy * dy
            val rowOff = py * width
            for (px in x0..x1) {
                val dx = px - cx
                val d2 = dx * dx + dy2
                if (d2 >= r2) continue
                val falloff = 1f - sqrt(d2.toFloat()) / rF
                val w = falloff * falloff
                val dst = pixels[rowOff + px]
                val r = min(255, ((dst ushr 16) and 0xFF) + (lr * w).toInt())
                val g = min(255, ((dst ushr 8) and 0xFF) + (lg * w).toInt())
                val b = min(255, (dst and 0xFF) + (lb * w).toInt())
                pixels[rowOff + px] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }

    /**
     * Blits a handcrafted palette-indexed [PixelSprite] onto the framebuffer using exact
     * integer pixel replication (zero anti-aliasing, zero paper-cutout polygon artifacts).
     */
    fun blitSprite(
        sprite: PixelSprite,
        dstAnchorX: Int,
        dstAnchorY: Int,
        paletteLut: IntArray,
        flipX: Boolean = false,
        clipMaxY: Int = height,
        scale: Int = 1,
        clipMinY: Int = 0
    ) {
        val sc = scale.coerceAtLeast(1)
        val minY = clipMinY.coerceAtLeast(0)
        val sw = sprite.width
        val sh = sprite.height
        val data = sprite.pixels
        val lutSize = paletteLut.size
        for (sy in 0 until sh) {
            val baseY = dstAnchorY + (sy - sprite.anchorY) * sc
            if (baseY >= clipMaxY || baseY + sc <= minY) continue
            val rowOff = sy * sw
            for (sx in 0 until sw) {
                val idx = data[rowOff + sx].toInt() and 0xFF
                if (idx == 0 || idx >= lutSize) continue
                val col = paletteLut[idx]
                val localX = if (flipX) (sprite.anchorX - sx) else (sx - sprite.anchorX)
                val baseX = dstAnchorX + localX * sc
                if (sc == 1) {
                    if (baseX in 0 until width && baseY in minY until clipMaxY) {
                        setPixel(baseX, baseY, col)
                    }
                } else {
                    val yStart = max(minY, baseY)
                    val yEnd = min(clipMaxY, baseY + sc)
                    if (yEnd > yStart) {
                        fillRect(baseX, yStart, sc, yEnd - yStart, col)
                    }
                }
            }
        }
    }

    /**
     * Blits a handcrafted palette-indexed [PixelSprite] with uniform alpha blending for fading
     * smoke clouds, sea wakes, distant clouds, and dissipating blast puffs (zero allocations).
     */
    fun blitSpriteBlended(
        sprite: PixelSprite,
        dstAnchorX: Int,
        dstAnchorY: Int,
        paletteLut: IntArray,
        alpha: Float,
        flipX: Boolean = false,
        clipMaxY: Int = height,
        scale: Int = 1,
        clipMinY: Int = 0
    ) {
        if (alpha <= 0.01f) return
        if (alpha >= 0.985f) {
            blitSprite(sprite, dstAnchorX, dstAnchorY, paletteLut, flipX, clipMaxY, scale, clipMinY)
            return
        }
        val a255 = (alpha * 255f).roundToInt().coerceIn(1, 255)
        val sc = scale.coerceAtLeast(1)
        val minY = clipMinY.coerceAtLeast(0)
        val maxY = min(height, clipMaxY)
        val sw = sprite.width
        val sh = sprite.height
        val data = sprite.pixels
        val lutSize = paletteLut.size
        for (sy in 0 until sh) {
            val baseY = dstAnchorY + (sy - sprite.anchorY) * sc
            if (baseY >= maxY || baseY + sc <= minY) continue
            val rowOff = sy * sw
            for (sx in 0 until sw) {
                val idx = data[rowOff + sx].toInt() and 0xFF
                if (idx == 0 || idx >= lutSize) continue
                val col = paletteLut[idx]
                val localX = if (flipX) (sprite.anchorX - sx) else (sx - sprite.anchorX)
                val baseX = dstAnchorX + localX * sc
                if (sc == 1) {
                    if (baseX in 0 until width && baseY in minY until maxY) {
                        val pIdx = baseY * width + baseX
                        pixels[pIdx] = blendArgb(pixels[pIdx], col, a255)
                    }
                } else {
                    val x0 = max(0, baseX)
                    val x1 = min(width, baseX + sc)
                    val y0 = max(minY, baseY)
                    val y1 = min(maxY, baseY + sc)
                    if (x0 >= x1 || y0 >= y1) continue
                    for (py in y0 until y1) {
                        val pRow = py * width
                        for (px in x0 until x1) {
                            pixels[pRow + px] = blendArgb(pixels[pRow + px], col, a255)
                        }
                    }
                }
            }
        }
    }

    /**
     * Clean inverse-mapped nearest-neighbor rotated sprite blitter (quantized to crisp angle steps)
     * for sinking ship capsize plunges without polygonal tearing or holes.
     */
    fun blitSpriteTilted(
        sprite: PixelSprite,
        dstAnchorX: Int,
        dstAnchorY: Int,
        paletteLut: IntArray,
        angleRad: Float,
        flipX: Boolean = false,
        clipMaxY: Int = height,
        scale: Int = 1
    ) {
        if (abs(angleRad) < 0.03f) {
            blitSprite(sprite, dstAnchorX, dstAnchorY, paletteLut, flipX, clipMaxY, scale)
            return
        }
        val sc = scale.coerceAtLeast(1)
        val cosA = cos(angleRad)
        val sinA = sin(angleRad)
        val sw = sprite.width
        val sh = sprite.height
        val data = sprite.pixels
        val lutSize = paletteLut.size
        val maxExtent = ((max(sw, sh) + 2) * sc)
        val minX = max(0, dstAnchorX - maxExtent)
        val maxX = min(width - 1, dstAnchorX + maxExtent)
        val minY = max(0, dstAnchorY - maxExtent)
        val maxY = min(min(height, clipMaxY) - 1, dstAnchorY + maxExtent)
        if (minX > maxX || minY > maxY) return

        val invSc = 1f / sc.toFloat()
        for (py in minY..maxY) {
            val dy = (py - dstAnchorY) * invSc
            for (px in minX..maxX) {
                val dx = (px - dstAnchorX) * invSc
                val rx = dx * cosA + dy * sinA
                val ry = -dx * sinA + dy * cosA
                val sx = if (flipX) snapToGrid(sprite.anchorX - rx) else snapToGrid(sprite.anchorX + rx)
                val sy = snapToGrid(sprite.anchorY + ry)
                if (sx !in 0 until sw || sy !in 0 until sh) continue
                val idx = data[sy * sw + sx].toInt() and 0xFF
                if (idx == 0 || idx >= lutSize) continue
                setPixel(px, py, paletteLut[idx])
            }
        }
    }

    /**
     * Blits a pre-sliced ARGB_8888 [RgbaSprite] onto the integer pixel framebuffer with
     * zero per-frame allocations, supporting ambient lighting tint/brightness, alpha fade,
     * horizontal mirroring, and vertical horizon/waterline clipping.
     */
    fun blitRgbaSprite(
        sprite: RgbaSprite,
        dstAnchorX: Int,
        dstAnchorY: Int,
        flipX: Boolean = false,
        alpha: Float = 1f,
        clipMaxY: Int = height,
        scale: Int = 1,
        clipMinY: Int = 0,
        brightness: Float = 1f,
        tintRgb: Int = 0,
        tintAmount: Float = 0f
    ) {
        if (alpha <= 0.01f) return
        val sc = scale.coerceAtLeast(1)
        val minY = clipMinY.coerceAtLeast(0)
        val maxY = min(height, clipMaxY)
        val sw = sprite.width
        val sh = sprite.height
        val data = sprite.pixels
        val hasGrade = brightness < 0.99f || brightness > 1.01f || tintAmount > 0.01f
        val tr = (tintRgb ushr 16) and 0xFF
        val tg = (tintRgb ushr 8) and 0xFF
        val tb = tintRgb and 0xFF
        val tAmt = tintAmount.coerceIn(0f, 1f)
        val invTint = 1f - tAmt
        val alphaScale = alpha.coerceIn(0f, 1f)

        for (sy in 0 until sh) {
            val baseY = dstAnchorY + (sy - sprite.anchorY) * sc
            if (baseY >= maxY || baseY + sc <= minY) continue
            val rowOff = sy * sw
            for (sx in 0 until sw) {
                val px = data[rowOff + sx]
                val srcA = (px ushr 24) and 0xFF
                if (srcA == 0) continue

                val col = if (hasGrade) {
                    val r0 = ((px ushr 16) and 0xFF) * brightness
                    val g0 = ((px ushr 8) and 0xFF) * brightness
                    val b0 = (px and 0xFF) * brightness
                    val r = (r0 * invTint + tr * tAmt).roundToInt().coerceIn(0, 255)
                    val g = (g0 * invTint + tg * tAmt).roundToInt().coerceIn(0, 255)
                    val b = (b0 * invTint + tb * tAmt).roundToInt().coerceIn(0, 255)
                    (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                } else {
                    px
                }

                val effA = if (alphaScale >= 0.995f) srcA else (srcA * alphaScale).roundToInt().coerceIn(0, 255)
                if (effA == 0) continue

                val localX = if (flipX) (sprite.anchorX - sx) else (sx - sprite.anchorX)
                val baseX = dstAnchorX + localX * sc
                if (sc == 1) {
                    if (baseX in 0 until width && baseY in minY until maxY) {
                        val pIdx = baseY * width + baseX
                        pixels[pIdx] = if (effA >= 254) {
                            (0xFF shl 24) or (col and 0x00FFFFFF)
                        } else {
                            blendArgb(pixels[pIdx], col, effA)
                        }
                    }
                } else {
                    val x0 = max(0, baseX)
                    val x1 = min(width, baseX + sc)
                    val y0 = max(minY, baseY)
                    val y1 = min(maxY, baseY + sc)
                    if (x0 >= x1 || y0 >= y1) continue
                    if (effA >= 254) {
                        val opaque = (0xFF shl 24) or (col and 0x00FFFFFF)
                        for (py in y0 until y1) {
                            pixels.fill(opaque, py * width + x0, py * width + x1)
                        }
                    } else {
                        for (py in y0 until y1) {
                            val pRow = py * width
                            for (dx in x0 until x1) {
                                pixels[pRow + dx] = blendArgb(pixels[pRow + dx], col, effA)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Handcrafted palette-indexed pixel-art sprite (index 0 = transparent).
 */
class PixelSprite(
    val width: Int,
    val height: Int,
    val anchorX: Int,
    val anchorY: Int,
    val pixels: ByteArray
)

/**
 * Full-color ARGB_8888 voxel sprite extracted from pre-rendered sprite sheets.
 */
class RgbaSprite(
    val width: Int,
    val height: Int,
    val anchorX: Int,
    val anchorY: Int,
    val pixels: IntArray
)

/**
 * Reusable zero-per-frame-allocation Android Bitmap surface that uploads a [PixelGrid]
 * and blits it onto a Compose [DrawScope] with strict [FilterQuality.None] nearest-neighbor scaling.
 */
class PixelSurface {
    private var grid: PixelGrid? = null
    // Ping-pong bitmaps so setPixels() never mutates the buffer RenderThread is drawing;
    // never call recycle() on replaced bitmaps so in-flight GPU frames cannot crash.
    private val bitmaps = arrayOfNulls<Bitmap>(2)
    private var writeSlot = 0

    fun obtain(metrics: GridMetrics): PixelGrid {
        val existing = grid
        if (existing != null && existing.width == metrics.gridW && existing.height == metrics.gridH) {
            return existing
        }
        val fresh = PixelGrid(metrics.gridW, metrics.gridH)
        grid = fresh
        bitmaps[0] = Bitmap.createBitmap(metrics.gridW, metrics.gridH, Bitmap.Config.ARGB_8888)
        bitmaps[1] = Bitmap.createBitmap(metrics.gridW, metrics.gridH, Bitmap.Config.ARGB_8888)
        writeSlot = 0
        return fresh
    }

    fun DrawScope.blit(metrics: GridMetrics) {
        val g = grid ?: return
        val bmp = bitmaps[writeSlot] ?: return
        writeSlot = writeSlot xor 1
        bmp.setPixels(g.pixels, 0, g.width, 0, 0, g.width, g.height)
        drawImage(
            image = bmp.asImageBitmap(),
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(g.width, g.height),
            dstOffset = IntOffset(metrics.dstOffsetX, metrics.dstOffsetY),
            dstSize = IntSize(metrics.dstWidthPx, metrics.dstHeightPx),
            filterQuality = FilterQuality.None
        )
    }
}
