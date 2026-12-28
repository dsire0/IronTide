package com.example.ui

/**
 * Shared palette-indexed ASCII pixel-art sprite builder kit used by every IronTide retro sprite
 * sheet (warships, rotating turrets, multi-pitch aircraft, munitions, ocean waves, clouds,
 * celestial bodies, wreckage, and multi-frame explosion/fire/smoke/splash VFX).
 */
internal object PixelSpriteKit {

    // Palette LUT indices (0 = transparent). Ship LUTs use indices 1..11; VFX/aircraft LUTs use 1..15.
    const val IDX_TRANSPARENT = 0
    const val IDX_OUTLINE = 1       // 'o' Crisp dark ink outline / deepest shadow
    const val IDX_DEEP = 2          // 'k' Deep shadow / crimson fire / dark soot / abyss blue
    const val IDX_DARK = 3          // 'd' Dark tone / orange-red / dark sea / shaded fuselage
    const val IDX_MID = 4           // 'm' Main midtone / fire orange / mid sea / main hull
    const val IDX_LIGHT = 5         // 'l' Highlight / fire gold / wave crest / sunlit bevel
    const val IDX_RIM = 6           // 'h' Specular rim / white-hot core / sea foam / crisp edge
    const val IDX_ACCENT_RED = 7    // 'r' Anti-fouling waterline / Axis emblem / hot crimson
    const val IDX_WARM_WOOD = 8     // 't' Teak weather deck / warm brass / smoke warm rim
    const val IDX_GLOW = 9          // 'w' Illuminated amber window / muzzle core / flare glow
    const val IDX_CAMO = 10         // 'a' Dazzle camo / Allied insignia / canopy highlight
    const val IDX_CHAR = 11         // 'c' Scorched soot / gun bore / dark iron bomb
    const val IDX_GLASS = 12        // 'g' Cockpit glass / cyan rocket plasma / iridescent sheen
    const val IDX_PROP = 13         // 'p' Spinning propeller blur / steel fin / parachute cord

    fun parseAscii(anchorX: Int, anchorY: Int, rows: Array<String>): PixelSprite {
        val h = rows.size
        val w = rows.maxOf { it.length }
        val buf = ByteArray(w * h)
        for (y in 0 until h) {
            val row = rows[y]
            for (x in row.indices) {
                val idx = charToIndex(row[x])
                buf[y * w + x] = idx.toByte()
            }
        }
        return PixelSprite(w, h, anchorX, anchorY, buf)
    }

    fun parseAsciiCentered(rows: Array<String>): PixelSprite {
        val h = rows.size
        val w = rows.maxOf { it.length }
        return parseAscii(w / 2, h / 2, rows)
    }

    fun parseAsciiBottomCenter(rows: Array<String>): PixelSprite {
        val h = rows.size
        val w = rows.maxOf { it.length }
        return parseAscii(w / 2, h - 1, rows)
    }

    private fun charToIndex(ch: Char): Int = when (ch) {
        'o' -> IDX_OUTLINE
        'k' -> IDX_DEEP
        'd' -> IDX_DARK
        'm' -> IDX_MID
        'l' -> IDX_LIGHT
        'h' -> IDX_RIM
        'r' -> IDX_ACCENT_RED
        't' -> IDX_WARM_WOOD
        'w' -> IDX_GLOW
        'a' -> IDX_CAMO
        'c' -> IDX_CHAR
        'g' -> IDX_GLASS
        'p' -> IDX_PROP
        else -> IDX_TRANSPARENT
    }

    /**
     * Integer pixel-art sprite composition canvas supporting pixel-by-pixel drawing,
     * stamping handcrafted ASCII sub-modules, and baking crisp 1px 4-neighbor outlines.
     */
    class SpriteCanvas(
        val width: Int,
        val height: Int,
        val anchorX: Int,
        val anchorY: Int
    ) {
        private val buf = ByteArray(width * height)

        fun put(rx: Int, ry: Int, idx: Int) {
            val x = anchorX + rx
            val y = anchorY + ry
            if (x in 0 until width && y in 0 until height) {
                buf[y * width + x] = idx.toByte()
            }
        }

        fun hLine(rx0: Int, rx1: Int, ry: Int, idx: Int) {
            val a = minOf(rx0, rx1)
            val b = maxOf(rx0, rx1)
            for (x in a..b) put(x, ry, idx)
        }

        fun vLine(rx: Int, ry0: Int, ry1: Int, idx: Int) {
            val a = minOf(ry0, ry1)
            val b = maxOf(ry0, ry1)
            for (y in a..b) put(rx, y, idx)
        }

        fun box(rx: Int, ry: Int, rw: Int, rh: Int, idx: Int) {
            for (y in ry until ry + rh) hLine(rx, rx + rw - 1, y, idx)
        }

        /** Stamps a handcrafted ASCII [PixelSprite] onto this canvas at anchor-relative (rx, ry). */
        fun stamp(sprite: PixelSprite, rx: Int, ry: Int, flipX: Boolean = false) {
            val sw = sprite.width
            val sh = sprite.height
            val src = sprite.pixels
            for (sy in 0 until sh) {
                val dy = ry + (sy - sprite.anchorY)
                val rowOff = sy * sw
                for (sx in 0 until sw) {
                    val idx = src[rowOff + sx].toInt() and 0xFF
                    if (idx == IDX_TRANSPARENT) continue
                    val dx = rx + if (flipX) (sprite.anchorX - sx) else (sx - sprite.anchorX)
                    put(dx, dy, idx)
                }
            }
        }

        fun bakeOutline(outlineIdx: Int = IDX_OUTLINE) {
            val copy = buf.copyOf()
            for (y in 0 until height) {
                val off = y * width
                for (x in 0 until width) {
                    if (copy[off + x].toInt() != 0) continue
                    val near =
                        (x > 0 && copy[off + x - 1].toInt() != 0) ||
                            (x + 1 < width && copy[off + x + 1].toInt() != 0) ||
                            (y > 0 && copy[off - width + x].toInt() != 0) ||
                            (y + 1 < height && copy[off + width + x].toInt() != 0)
                    if (near) buf[off + x] = outlineIdx.toByte()
                }
            }
        }

        fun toSprite(): PixelSprite = PixelSprite(width, height, anchorX, anchorY, buf)
    }
}
