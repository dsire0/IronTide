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
 * - Strict integer-gridlocked solid & textured pixel fills (rects, convex quads, discs)
 * - Crisp Bresenham lines & Midpoint circles (zero vector anti-aliasing)
 * - Clean pixel-locked integer Porter-Duff alpha compositing (zero crawling dither static)
 * - Reusable sprite scratch buffer for automatic crisp 1px dark silhouette outlines
 * - Fast bounded additive radial pixel lighting (for Noita-style dynamic illumination)
 */
class PixelGrid(val width: Int, val height: Int) {

    val pixels: IntArray = IntArray(width * height)

    // Reusable scratch layer for crisp 1px sprite silhouette outlining (zero per-frame allocs)
    private val spriteScratch: IntArray = IntArray(width * height)
    private var spriteMinX = width
    private var spriteMinY = height
    private var spriteMaxX = -1
    private var spriteMaxY = -1
    private var writingToSprite = false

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

        /**
         * Hue-shifted 16-bit pixel shading: cools shadows slightly toward blue and warms
         * highlights slightly toward ivory/gold, then snaps cleanly to 15-bit RGB555.
         */
        fun shadeHue16Bit(argb: Int, delta: Int): Int {
            if (delta == 0) return quantize16Bit(argb)
            val dr = if (delta > 0) delta + (delta shr 2) else delta - ((-delta) shr 2)
            val dg = delta
            val db = if (delta > 0) delta - (delta shr 2) else delta + ((-delta) shr 2)
            val r = (((argb ushr 16) and 0xFF) + dr).coerceIn(0, 255)
            val g = (((argb ushr 8) and 0xFF) + dg).coerceIn(0, 255)
            val b = ((argb and 0xFF) + db).coerceIn(0, 255)
            return quantize16Bit((0xFF shl 24) or (r shl 16) or (g shl 8) or b)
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

    /** Redirects subsequent solid primitives into the scratch layer for crisp 1px outlining. */
    fun beginSpriteLayer() {
        writingToSprite = true
        spriteMinX = width
        spriteMinY = height
        spriteMaxX = -1
        spriteMaxY = -1
    }

    /**
     * Composites the recorded sprite layer onto [pixels] with a crisp 1px [outlineArgb]
     * border around every opaque sprite pixel, then clears only its dirty bounding box.
     */
    fun commitSpriteLayerWithOutline(outlineArgb: Int, clipMaxY: Int = height) {
        writingToSprite = false
        if (spriteMaxX < spriteMinX || spriteMaxY < spriteMinY) return

        val x0 = max(0, spriteMinX - 1)
        val y0 = max(0, spriteMinY - 1)
        val x1 = min(width - 1, spriteMaxX + 1)
        val y1 = min(min(height - 1, clipMaxY - 1), spriteMaxY + 1)

        // 1. Stamp 4-neighbor crisp 1px silhouette border
        for (py in y0..y1) {
            val rowOff = py * width
            for (px in x0..x1) {
                if (spriteScratch[rowOff + px] != 0) continue
                val hasNeighbor =
                    (px > 0 && spriteScratch[rowOff + px - 1] != 0) ||
                        (px + 1 < width && spriteScratch[rowOff + px + 1] != 0) ||
                        (py > 0 && spriteScratch[rowOff - width + px] != 0) ||
                        (py + 1 < height && spriteScratch[rowOff + width + px] != 0)
                if (hasNeighbor) {
                    pixels[rowOff + px] = outlineArgb
                }
            }
        }

        // 2. Copy sprite interior pixels and clear only the dirty bounding box
        val cx0 = max(0, spriteMinX)
        val cy0 = max(0, spriteMinY)
        val cx1 = min(width - 1, spriteMaxX)
        val cy1 = min(height - 1, spriteMaxY)
        for (py in cy0..cy1) {
            val rowOff = py * width
            for (px in cx0..cx1) {
                val c = spriteScratch[rowOff + px]
                if (c != 0) {
                    if (py < clipMaxY) {
                        pixels[rowOff + px] = c
                    }
                    spriteScratch[rowOff + px] = 0
                }
            }
        }
    }

    fun setPixel(x: Int, y: Int, argb: Int) {
        if (x !in 0 until width || y !in 0 until height) return
        val idx = y * width + x
        if (writingToSprite) {
            spriteScratch[idx] = argb
            if (x < spriteMinX) spriteMinX = x
            if (x > spriteMaxX) spriteMaxX = x
            if (y < spriteMinY) spriteMinY = y
            if (y > spriteMaxY) spriteMaxY = y
        } else {
            pixels[idx] = argb
        }
    }

    fun blendPixel(x: Int, y: Int, argb: Int, alpha: Float) {
        if (alpha <= 0.004f || x !in 0 until width || y !in 0 until height) return
        val a255 = (alpha * 255f).roundToInt().coerceIn(0, 255)
        val idx = y * width + x
        if (writingToSprite) {
            val existing = spriteScratch[idx]
            spriteScratch[idx] = if (existing == 0) argb else blendArgb(existing, argb, a255)
            if (x < spriteMinX) spriteMinX = x
            if (x > spriteMaxX) spriteMaxX = x
            if (y < spriteMinY) spriteMinY = y
            if (y > spriteMaxY) spriteMaxY = y
        } else {
            pixels[idx] = blendArgb(pixels[idx], argb, a255)
        }
    }

    fun fillRect(x: Int, y: Int, w: Int, h: Int, argb: Int) {
        if (w <= 0 || h <= 0) return
        val x0 = max(0, x)
        val y0 = max(0, y)
        val x1 = min(width, x + w)
        val y1 = min(height, y + h)
        if (x0 >= x1 || y0 >= y1) return
        if (writingToSprite) {
            if (x0 < spriteMinX) spriteMinX = x0
            if (x1 - 1 > spriteMaxX) spriteMaxX = x1 - 1
            if (y0 < spriteMinY) spriteMinY = y0
            if (y1 - 1 > spriteMaxY) spriteMaxY = y1 - 1
            for (row in y0 until y1) {
                val off = row * width
                spriteScratch.fill(argb, off + x0, off + x1)
            }
        } else {
            for (row in y0 until y1) {
                val off = row * width
                pixels.fill(argb, off + x0, off + x1)
            }
        }
    }

    /**
     * Fills a rectangle with clean, restrained hue-shifted 16-bit plate texture locked
     * to integer local sprite coordinates so grain moves cleanly with the sprite without static noise.
     */
    fun fillTexturedRect(
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        baseArgb: Int,
        grainAmplitude: Int,
        originX: Int,
        originY: Int,
        seed: Int = 0
    ) {
        if (w <= 0 || h <= 0) return
        val x0 = max(0, x)
        val y0 = max(0, y)
        val x1 = min(width, x + w)
        val y1 = min(height, y + h)
        if (x0 >= x1 || y0 >= y1) return
        val amp = grainAmplitude.coerceAtLeast(1)
        for (py in y0 until y1) {
            val ly = py - originY
            for (px in x0 until x1) {
                val lx = px - originX
                // Subtle horizontal armor plate seam + fine hue-shifted pixel grain
                val hash = grainHash(lx shr 1, ly, seed)
                val delta = if ((ly and 3) == 0 && (hash and 7) == 0) {
                    -amp
                } else {
                    ((hash and 7) - 3) * amp / 4
                }
                setPixel(px, py, shadeHue16Bit(baseArgb, delta))
            }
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

    /**
     * Pixel-center scanline rasterizer for convex 4-vertex polygons (clipper bows, sloped turrets,
     * tapered sterns, raked funnels) strictly locked to the integer pixel grid without vertex spikes.
     */
    fun fillQuad(
        x0: Int, y0: Int,
        x1: Int, y1: Int,
        x2: Int, y2: Int,
        x3: Int, y3: Int,
        argb: Int,
        grainAmplitude: Int = 0,
        originX: Int = 0,
        originY: Int = 0,
        seed: Int = 0
    ) {
        val minY = max(0, min(min(y0, y1), min(y2, y3)))
        val maxY = min(height - 1, max(max(y0, y1), max(y2, y3)))
        if (minY > maxY) return

        val vx = intArrayOf(x0, x1, x2, x3)
        val vy = intArrayOf(y0, y1, y2, y3)

        for (py in minY..maxY) {
            var spanMin = Int.MAX_VALUE
            var spanMax = Int.MIN_VALUE
            val sampleY = py + 0.5f
            for (i in 0 until 4) {
                val j = (i + 1) and 3
                val ay = vy[i]
                val by = vy[j]
                val ax = vx[i]
                val bx = vx[j]
                if (ay == by) {
                    if (py == ay) {
                        spanMin = min(spanMin, min(ax, bx))
                        spanMax = max(spanMax, max(ax, bx))
                    }
                } else {
                    val edgeMinY = min(ay, by)
                    val edgeMaxY = max(ay, by)
                    if (sampleY >= edgeMinY.toFloat() && sampleY < edgeMaxY.toFloat()) {
                        val t = (sampleY - ay.toFloat()) / (by - ay).toFloat()
                        val ix = snapToGrid(ax + (bx - ax) * t)
                        if (ix < spanMin) spanMin = ix
                        if (ix > spanMax) spanMax = ix
                    }
                }
            }
            if (spanMin <= spanMax) {
                val sx0 = max(0, spanMin)
                val sx1 = min(width - 1, spanMax)
                if (grainAmplitude <= 0) {
                    fillRect(sx0, py, sx1 - sx0 + 1, 1, argb)
                } else {
                    val ly = py - originY
                    for (px in sx0..sx1) {
                        val lx = px - originX
                        val h = grainHash(lx shr 1, ly, seed)
                        val delta = if ((ly and 3) == 0 && (h and 7) == 0) {
                            -grainAmplitude
                        } else {
                            ((h and 7) - 3) * grainAmplitude / 4
                        }
                        setPixel(px, py, shadeHue16Bit(argb, delta))
                    }
                }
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
        scale: Int = 1
    ) {
        val sc = scale.coerceAtLeast(1)
        val sw = sprite.width
        val sh = sprite.height
        val data = sprite.pixels
        val lutSize = paletteLut.size
        for (sy in 0 until sh) {
            val baseY = dstAnchorY + (sy - sprite.anchorY) * sc
            if (baseY >= clipMaxY || baseY + sc <= 0) continue
            val rowOff = sy * sw
            for (sx in 0 until sw) {
                val idx = data[rowOff + sx].toInt() and 0xFF
                if (idx == 0 || idx >= lutSize) continue
                val col = paletteLut[idx]
                val localX = if (flipX) (sprite.anchorX - sx) else (sx - sprite.anchorX)
                val baseX = dstAnchorX + localX * sc
                if (sc == 1) {
                    if (baseX in 0 until width && baseY in 0 until clipMaxY) {
                        setPixel(baseX, baseY, col)
                    }
                } else {
                    val yEnd = min(clipMaxY, baseY + sc)
                    if (yEnd > baseY) {
                        fillRect(baseX, baseY, sc, yEnd - baseY, col)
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
        scale: Int = 1
    ) {
        if (alpha <= 0.01f) return
        if (alpha >= 0.985f) {
            blitSprite(sprite, dstAnchorX, dstAnchorY, paletteLut, flipX, clipMaxY, scale)
            return
        }
        val a255 = (alpha * 255f).roundToInt().coerceIn(1, 255)
        val sc = scale.coerceAtLeast(1)
        val sw = sprite.width
        val sh = sprite.height
        val data = sprite.pixels
        val lutSize = paletteLut.size
        for (sy in 0 until sh) {
            val baseY = dstAnchorY + (sy - sprite.anchorY) * sc
            if (baseY >= clipMaxY || baseY + sc <= 0) continue
            val rowOff = sy * sw
            for (sx in 0 until sw) {
                val idx = data[rowOff + sx].toInt() and 0xFF
                if (idx == 0 || idx >= lutSize) continue
                val col = paletteLut[idx]
                val localX = if (flipX) (sprite.anchorX - sx) else (sx - sprite.anchorX)
                val baseX = dstAnchorX + localX * sc
                if (sc == 1) {
                    if (baseX in 0 until width && baseY in 0 until clipMaxY) {
                        val pIdx = baseY * width + baseX
                        pixels[pIdx] = blendArgb(pixels[pIdx], col, a255)
                    }
                } else {
                    val x0 = max(0, baseX)
                    val x1 = min(width, baseX + sc)
                    val y0 = max(0, baseY)
                    val y1 = min(clipMaxY, baseY + sc)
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
        val maxY = min(clipMaxY - 1, dstAnchorY + maxExtent)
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
 * Reusable zero-per-frame-allocation Android Bitmap surface that uploads a [PixelGrid]
 * and blits it onto a Compose [DrawScope] with strict [FilterQuality.None] nearest-neighbor scaling.
 */
class PixelSurface {
    private var grid: PixelGrid? = null
    private var bitmap: Bitmap? = null

    fun obtain(metrics: GridMetrics): PixelGrid {
        val existing = grid
        if (existing != null && existing.width == metrics.gridW && existing.height == metrics.gridH) {
            return existing
        }
        val fresh = PixelGrid(metrics.gridW, metrics.gridH)
        grid = fresh
        bitmap?.recycle()
        bitmap = Bitmap.createBitmap(metrics.gridW, metrics.gridH, Bitmap.Config.ARGB_8888)
        return fresh
    }

    fun DrawScope.blit(metrics: GridMetrics) {
        val g = grid ?: return
        val bmp = bitmap ?: return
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
