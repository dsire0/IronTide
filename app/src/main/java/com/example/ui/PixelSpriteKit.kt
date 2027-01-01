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

}
