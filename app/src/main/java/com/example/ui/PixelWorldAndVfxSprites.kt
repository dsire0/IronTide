package com.example.ui

import com.example.ui.PixelSpriteKit.parseAscii
import com.example.ui.PixelSpriteKit.parseAsciiBottomCenter
import com.example.ui.PixelSpriteKit.parseAsciiCentered

/**
 * Handcrafted palette-indexed ASCII pixel-art sprite sheets for IronTide's world, sea, and VFX:
 * - Curling ocean wave crests, foreground swells, bow waves, and stern prop-wash wakes
 * - Sculpted multi-tone cumulus clouds, cratered pixel moon, and horizon dusk sun
 * - 6-frame billowing explosions, 6-frame magazine detonation fire pillars, 4-frame AA flak bursts
 * - 5-frame cascading water splash geysers, 3-frame directional muzzle flashes
 * - 4-frame billowing smoke clouds and 4-frame flickering deck fires
 */
internal object PixelWorldAndVfxSprites {

    // -------------------------------------------------------------------------
    // OCEAN WAVE CRESTS, FOREGROUND SWELLS & SHIP WAKES
    // Legend (sea LUT): d=seaDeep, m=seaMid, l=seaLight, h=seaFoam
    // -------------------------------------------------------------------------

    val waveCrest16: Array<PixelSprite> by lazy {
        arrayOf(
            // 0: Building swell
            parseAsciiCentered(arrayOf(
                ".....llll.....",
                "..lllmmmmlll..",
                "ddmmmmmmmmmmdd"
            )),
            // 1: Curling whitecap tip
            parseAsciiCentered(arrayOf(
                "....hhhl......",
                "..hhlmmll.....",
                ".llmmmmmmlll..",
                "ddmmmmmmmmmmdd"
            )),
            // 2: Breaking crest foam
            parseAsciiCentered(arrayOf(
                "...h.hhhhl....",
                "..hhlmmmmll...",
                ".llmmmmmmmll..",
                "ddmmmmmmmmmmdd"
            )),
            // 3: Settling foam trail
            parseAsciiCentered(arrayOf(
                "..h..hl..h....",
                ".lllmmmmlll...",
                "ddmmmmmmmmmmdd"
            ))
        )
    }

    val waveCrest8: Array<PixelSprite> by lazy {
        arrayOf(
            parseAsciiCentered(arrayOf("..llll..", "mmmmmmmm")),
            parseAsciiCentered(arrayOf(".hhhl...", "lmmmmll.")),
            parseAsciiCentered(arrayOf("h.hhl...", "lmmmmll."))
        )
    }

    val fgWave16: Array<PixelSprite> by lazy {
        arrayOf(
            parseAsciiBottomCenter(arrayOf(
                ".....hhhhh......",
                "...hhlllllhh....",
                ".llmmmmmmmmmll..",
                "mmmmmmmmmmmmmmmm",
                "ddmmmmmmmmmmmmdd"
            )),
            parseAsciiBottomCenter(arrayOf(
                "....h.hhhhh.....",
                "..hhlllllllhh...",
                ".llmmmmmmmmmll..",
                "mmmmmmmmmmmmmmmm",
                "ddmmmmmmmmmmmmdd"
            ))
        )
    }

    val fgWave8: Array<PixelSprite> by lazy {
        arrayOf(
            parseAsciiBottomCenter(arrayOf(
                "...hhhh...",
                ".llmmmmll.",
                "mmmmmmmmmm"
            )),
            parseAsciiBottomCenter(arrayOf(
                "..h.hhh...",
                ".llmmmmll.",
                "mmmmmmmmmm"
            ))
        )
    }

    val bowWake16: Array<PixelSprite> by lazy {
        arrayOf(
            parseAscii(6, 4, arrayOf(
                "....h.......",
                "...hlh......",
                "..hlllh..h..",
                ".hlllllhhhl.",
                "hllllllllllh"
            )),
            parseAscii(6, 4, arrayOf(
                "...h.h......",
                "..hllh......",
                ".hllllh.h...",
                "hllllllhhll.",
                "hllllllllllh"
            )),
            parseAscii(6, 4, arrayOf(
                ".....h......",
                "...hhlh.....",
                "..hllllh....",
                ".hllllllh.h.",
                "hlllllllllhh"
            ))
        )
    }

    val bowWake8: Array<PixelSprite> by lazy {
        arrayOf(
            parseAscii(4, 2, arrayOf("..hh....", ".hllh.h.", "hllllllh")),
            parseAscii(4, 2, arrayOf(".h.h....", "hlllh...", "hllllllh")),
            parseAscii(4, 2, arrayOf("...h....", ".hllhh..", "hllllllh"))
        )
    }

    val sternWake16: Array<PixelSprite> by lazy {
        arrayOf(
            parseAscii(14, 1, arrayOf(
                "h..hh..hhh.hhhhh",
                ".ll..ll.lllllll."
            )),
            parseAscii(14, 1, arrayOf(
                ".h..hh.hh.hhhhhh",
                "l..ll.ll.llllll."
            )),
            parseAscii(14, 1, arrayOf(
                "..hh..hhh.hhhhh.",
                ".ll.ll..lllllll."
            ))
        )
    }

    val sternWake8: Array<PixelSprite> by lazy {
        arrayOf(
            parseAscii(9, 1, arrayOf("h.hh.hhhhh", ".l..lllll.")),
            parseAscii(9, 1, arrayOf(".h.hh.hhhh", "l.ll.llll.")),
            parseAscii(9, 1, arrayOf("h..hh.hhhh", ".l..lllll."))
        )
    }

    // -------------------------------------------------------------------------
    // SCULPTED PIXEL CLOUDS, CRATERED MOON & HORIZON DUSK SUN
    // Legend (cloud LUT): d=cloudDark, m=cloudMid, l=cloudLight, h=cloudRim
    // -------------------------------------------------------------------------

    val clouds16: Array<PixelSprite> by lazy {
        arrayOf(
            // 0: Tall towering cumulus bank
            parseAsciiCentered(arrayOf(
                "..........hhhhhh..............",
                "........hhllllllhh............",
                ".......hllllllllllh....hhh....",
                "....hhhhlllllllllllhhhllllh...",
                "..hhlllllllllllllllllllllllh..",
                ".hlllllmmmmmmmmllllllmmlllllh.",
                "hllllmmmmmmmmmmmmmmmmmmmmmlllh",
                "lllmmmmmmmmmmmmmmmmmmmmmmmmmll",
                ".mmmmmmmmddmmmmmmmmmddmmmmmmm.",
                "..dddddddddddddddddddddddddd.."
            )),
            // 1: Long streaky maritime stratocumulus
            parseAsciiCentered(arrayOf(
                ".......hhhhh.........hhhh...........",
                ".....hhlllllhh.....hhllllhh.........",
                "...hhlllllllllhhhhhllllllllhh.......",
                ".hhllllmmmmmmmmlllllllmmmmlllhh.....",
                "hllllmmmmmmmmmmmmmmmmmmmmmmmmllh....",
                ".mmmmmmmmmddmmmmmmmmmmddmmmmmmmm....",
                "..dddddddddddddddddddddddddddddd...."
            )),
            // 2: Compact puff cumulus
            parseAsciiCentered(arrayOf(
                "......hhhhh......",
                "....hhlllllhh....",
                "..hhlllllllllhh..",
                ".hlllmmmmmmmlllh.",
                "lllmmmmmmmmmmmlll",
                ".mmmmmdddddmmmmm.",
                "..ddddddddddddd.."
            ))
        )
    }

    val clouds8: Array<PixelSprite> by lazy {
        arrayOf(
            parseAsciiCentered(arrayOf(
                "......hhhh........",
                "....hhllllhh..hh..",
                "..hhllllllllhhllh.",
                ".hlllmmmmmmmmlllh.",
                "lllmmmmmmmmmmmmlll",
                ".dddddddddddddddd."
            )),
            parseAsciiCentered(arrayOf(
                "....hhhh.....hhh....",
                "..hhllllhhhhhlllhh..",
                ".hlllmmmmmmmmmmlllh.",
                "mmmmmmmmmmmmmmmmmmmm",
                ".dddddddddddddddddd."
            )),
            parseAsciiCentered(arrayOf(
                "....hhhh....",
                "..hhllllhh..",
                ".hllmmmmllh.",
                "mmmmmmmmmmmm",
                ".dddddddddd."
            ))
        )
    }

    // Moon LUT: d=craterDark, m=craterMid, l=moonGlow, h=moonRim
    val moon16: PixelSprite by lazy {
        parseAsciiCentered(arrayOf(
            "....hhhhh....",
            "..hhlllllhh..",
            ".hlllmmllllh.",
            ".hllmmlllllh.",
            "hlllllllmmllh",
            "hllmllddmmllh",
            "hllmmlllllllh",
            "hllllllmmlllh",
            ".hlllmmllllh.",
            ".hllmmlllllh.",
            "..hhlllllhh..",
            "....lllll...."
        ))
    }

    val moon8: PixelSprite by lazy {
        parseAsciiCentered(arrayOf(
            "..hhhh..",
            ".hllll..",
            "hlll....",
            "hll.....",
            "hll.....",
            "hlll....",
            ".hllll..",
            "..llll.."
        ))
    }

    // Dusk Sun LUT: k=crimson, d=orange, m=gold, l=yellow, h=core
    val duskSun16: PixelSprite by lazy {
        parseAsciiBottomCenter(arrayOf(
            "......hhhhhh......",
            "....hhllllllhh....",
            "...hllllllllllh...",
            "..hlllmmmmmmlllh..",
            ".hllmmmmmmmmmmllh.",
            ".hmmmmmmmmmmmmmmh.",
            "dmmmmddddddddmmmmd",
            "dddddddddddddddddd",
            "kddddkkkkkkkkddddk"
        ))
    }

    val duskSun8: PixelSprite by lazy {
        parseAsciiBottomCenter(arrayOf(
            "....hhhh....",
            "..hhllllhh..",
            ".hllmmmmllh.",
            "dmmmmmmmmmd.",
            "dddddddddddd",
            "kddkkkkkkddk"
        ))
    }

    // -------------------------------------------------------------------------
    // 6-FRAME EXPLOSION SPRITE SHEETS
    // Legend (fire LUT): o=sootOutline, k=fireCrimson, d=fireOrange, m=fireGold,
    //                    l=fireYellow, h=flashCore, c=charSmoke
    // -------------------------------------------------------------------------

    val explosion16: Array<PixelSprite> by lazy {
        arrayOf(
            // Frame 0: Blinding starburst flash
            parseAsciiCentered(arrayOf(
                "........h........",
                "........l........",
                "....l...h...l....",
                ".....l.hhl.l.....",
                "......hlhlh......",
                "....lhhhlhhhl....",
                "..llhhhhhhhhhll..",
                "hlhhhhhhhhhhhhhlh",
                "..llhhhhhhhhhll..",
                "....lhhhlhhhl....",
                "......hlhlh......",
                ".....l.hhl.l.....",
                "....l...h...l....",
                "........l........",
                "........h........"
            )),
            // Frame 1: Expanding lobed fireball with incandescent core
            parseAsciiCentered(arrayOf(
                "......ddd........",
                "....ddmmmdd......",
                "...dmmlllmmdd....",
                "..dmllhhhllmdk...",
                ".dmlhhhhhhhlmdk..",
                "kdmhhhhhhhhhlmdk.",
                "kdmlhhhhhhhhmlmdk",
                "kdmlhhhhhhhhmlmdk",
                ".kdmllhhhhllmmddk",
                "..kdmllllllmmddk.",
                "...kdmmmmmmmddk..",
                "....kkddddddkk...",
                "......kkkkkk....."
            )),
            // Frame 2: Billowing multi-lobe arcade blast
            parseAsciiCentered(arrayOf(
                "......kkkk.......",
                "....kkddddkk..kk.",
                "..kkddmmmmddkkddk",
                ".kddmmllllmmdmmdk",
                ".kdmllhhhhllmllmk",
                "kddmlhhhhhhlmllmk",
                "kddmllhhhhllmmddk",
                "kdddmmllllmmdddk.",
                ".kkddmmmmmmddddk.",
                "..kdddmmmmdddkk..",
                "..kkddddddddkk...",
                "....kkkkkkkk.....",
                "......kkkk......."
            )),
            // Frame 3: Churning crimson fire with curling soot lobes
            parseAsciiCentered(arrayOf(
                "....cccc..kkk....",
                "..cckkkkkkdddk...",
                ".ckkddddkddmmdk..",
                "ckddmmmmddmllmdk.",
                "ckdmmllmmddmmdkc.",
                "ckddmmmmddkddkkc.",
                ".ckkddddkkkddkcc.",
                ".cckkddkkddmmkcc.",
                "..cckkkkkdddkcc..",
                "...ccckkkkkccc...",
                ".....ccccccc....."
            )),
            // Frame 4: Dark curling smoke rimmed with dying embers
            parseAsciiCentered(arrayOf(
                "....cccc....cc...",
                "..ccoooccc.cooc..",
                ".cookkkkoocookoc.",
                "cookdddkkoookkkoc",
                "cookdkkoooocckkoc",
                ".cookkoocccookoc.",
                ".ccooocckkcooocc.",
                "..cccoookkcoocc..",
                "....cccccccc....."
            )),
            // Frame 5: Dissipating soot wisps
            parseAsciiCentered(arrayOf(
                "...ccc.....cc....",
                "..cooc....cooc...",
                ".cooc......coc...",
                "..cc...cc...c....",
                "......cooc.......",
                ".......cc........"
            ))
        )
    }

    val explosion8: Array<PixelSprite> by lazy {
        arrayOf(
            // Frame 0: Classic NES/GBA starburst flash
            parseAsciiCentered(arrayOf(
                ".....h.....",
                "..l..h..l..",
                "...lhlhl...",
                "..lhhhhhl..",
                "hhlhhhhhlhh",
                "..lhhhhhl..",
                "...lhlhl...",
                "..l..h..l..",
                ".....h....."
            )),
            // Frame 1: Bright yellow-gold core + orange rim
            parseAsciiCentered(arrayOf(
                "...ddd...",
                ".ddmmmdd.",
                "dmmlllmm.",
                "dmlhhhlmd",
                "dmlhhhlmd",
                "dmmlllmm.",
                ".ddmmmdd.",
                "...ddd..."
            )),
            // Frame 2: Bold crimson-orange billowing lobes
            parseAsciiCentered(arrayOf(
                "...kkk...",
                ".kkdddkk.",
                "kddmmmddk",
                "kdmlllmkd",
                "kddmmmddk",
                ".kkdddkk.",
                "...kkk..."
            )),
            // Frame 3: Soot-rimmed crimson puff
            parseAsciiCentered(arrayOf(
                "..cckk...",
                ".ckdddk..",
                "ckdmmkdc.",
                "ckdddkcc.",
                ".cckkcc.."
            )),
            // Frame 4: Dying ember smoke
            parseAsciiCentered(arrayOf(
                "..cc.cc..",
                ".cokkkoc.",
                ".cookooc.",
                "..cc.cc.."
            )),
            // Frame 5: Last smoke specks
            parseAsciiCentered(arrayOf(
                ".cc...c..",
                "..c..cc..",
                "...c....."
            ))
        )
    }

    // -------------------------------------------------------------------------
    // 6-FRAME MAGAZINE DETONATION FIRE PILLARS (BOTTOM-ANCHORED)
    // -------------------------------------------------------------------------

    val magazinePillar16: Array<PixelSprite> by lazy {
        arrayOf(
            // Frame 0: Erupting column
            parseAsciiBottomCenter(arrayOf(
                ".....lll.....",
                "....lhhhl....",
                "...dlhhhld...",
                "...dmhhhmd...",
                "..kdmhhhmdk..",
                "..kdmlllmdk..",
                ".kkddmmmddkk."
            )),
            // Frame 1: Soaring incandescent fire tower
            parseAsciiBottomCenter(arrayOf(
                ".....ddmdd.....",
                "...ddmlllmdd...",
                "..dmllhhhllmd..",
                "...dmlhhhlmd...",
                "....dmlllmd....",
                "....dmhhhmd....",
                "...kdmhhhmdk...",
                "...kdmhhhmdk...",
                "..kkdmlllmdkk..",
                ".kkddmmmmmddkk."
            )),
            // Frame 2: Towering mushroom fireball cap
            parseAsciiBottomCenter(arrayOf(
                "....kkddddkk....",
                "..kkddmmmmddkk..",
                ".kddmmllllmmddk.",
                "kddmllhhhhllmddk",
                ".kddmmllllmmddk.",
                "..kkddmmmmddkk..",
                ".....kdmmdk.....",
                "....kdmllmdk....",
                "....kdmhhmdk....",
                "...kkdmllmdkk...",
                "..kkddmmmmddkk..",
                ".kkkddddddddkkk."
            )),
            // Frame 3: Billowing crimson mushroom cloud
            parseAsciiBottomCenter(arrayOf(
                "...cckkkkkkcc...",
                ".cckkddddddkkcc.",
                "ckkddmmmmmmddkkc",
                "ckddmmllllmmddkc",
                ".ckkddmmmmddkkc.",
                "..cckkddddkkcc..",
                ".....ckddkc.....",
                "....ckdmmdkc....",
                "....ckdmmdkc....",
                "...cckddddkcc...",
                "..cckkddddkkcc..",
                ".ccckkkkkkkkccc."
            )),
            // Frame 4: Dark soot pillar with ember veins
            parseAsciiBottomCenter(arrayOf(
                "..ccccoocccc....",
                ".ccookkkkoocc...",
                "cookkddddkkooc..",
                "cookddmmddkooc..",
                ".ccookkkkoocc...",
                ".....cookc......",
                "....cookdkc.....",
                "....cookkoc.....",
                "...ccookkocc....",
                "..ccccooocccc..."
            )),
            // Frame 5: Fading towering smoke stem
            parseAsciiBottomCenter(arrayOf(
                "..ccc...ccc.....",
                ".cooc...cooc....",
                "..cc..c..cc.....",
                ".....coc........",
                ".....coc........",
                "....cooc........"
            ))
        )
    }

    val magazinePillar8: Array<PixelSprite> by lazy {
        arrayOf(
            parseAsciiBottomCenter(arrayOf("..lll..", ".dhhhd.", "kdmhmdk", "kkdmdkk")),
            parseAsciiBottomCenter(arrayOf("..dmd..", ".dlhld.", "..dhd..", ".kdhdk.", "kkdmdkk")),
            parseAsciiBottomCenter(arrayOf(".kkdddkk.", "kdmlllmkd", ".kkdmdkk.", "...dhd...", "..kdmmdk.", ".kkddddkk")),
            parseAsciiBottomCenter(arrayOf(".cckkkcc.", "ckddmddkc", ".cckkkcc.", "...ckc...", "..ckddkc.", ".cckkkkcc")),
            parseAsciiBottomCenter(arrayOf(".ccooocc.", "cookkkooc", "..coocc..", "...coc...", "..cookc..")),
            parseAsciiBottomCenter(arrayOf(".cc..cc..", "..c..c...", "...cc....", "...c....."))
        )
    }

    // -------------------------------------------------------------------------
    // 4-FRAME AA FLAK PUFFS (BLACK SOOT + HOT FLASH CORE)
    // Legend: o=flakBlack, c=sootMid, d=fireOrange, l=fireYellow
    // -------------------------------------------------------------------------

    val flakPuff16: Array<PixelSprite> by lazy {
        arrayOf(
            parseAsciiCentered(arrayOf(
                "...oo...",
                ".ooddoo.",
                "oodlldoo",
                "oodlldoo",
                ".ooddoo.",
                "...oo..."
            )),
            parseAsciiCentered(arrayOf(
                "..oo.oo..",
                ".ooccooo.",
                "oocddccoo",
                "oocddccoo",
                ".oooccoo.",
                "..oo.oo.."
            )),
            parseAsciiCentered(arrayOf(
                "..oo..o..",
                ".ooccooo.",
                "ooccccooo",
                ".oocccoo.",
                "..o..oo.."
            )),
            parseAsciiCentered(arrayOf(
                ".o...o...",
                "..cco.o..",
                ".o..cc...",
                "....o...."
            ))
        )
    }

    val flakPuff8: Array<PixelSprite> by lazy {
        arrayOf(
            parseAsciiCentered(arrayOf(".oo.", "odlo", "odlo", ".oo.")),
            parseAsciiCentered(arrayOf(".ooo.", "ocdoo", "oocco", ".ooo.")),
            parseAsciiCentered(arrayOf(".o.o.", "occco", ".o.o.")),
            parseAsciiCentered(arrayOf("o..o", ".cc.", "..o."))
        )
    }

    // -------------------------------------------------------------------------
    // 5-FRAME CASCADING WATER GEYSERS / SPLASH COLUMNS (BOTTOM-ANCHORED)
    // Legend (sea LUT): d=seaDeep, m=seaMid, l=seaLight, h=seaFoam
    // -------------------------------------------------------------------------

    val waterPlume16: Array<PixelSprite> by lazy {
        arrayOf(
            // Frame 0: Impact crown
            parseAsciiBottomCenter(arrayOf(
                "...h...h...",
                "..h.hhh.h..",
                ".hllhhhllh.",
                "hllmmhmmllh"
            )),
            // Frame 1: Rising geyser jet
            parseAsciiBottomCenter(arrayOf(
                ".....h.....",
                "....hlh....",
                "...hlhlh...",
                "..h.lhl.h..",
                "..hllhllh..",
                ".hlmmhmmlh.",
                "hllmmhmmllh"
            )),
            // Frame 2: Towering peak with spray droplets
            parseAsciiBottomCenter(arrayOf(
                "....h.h....",
                "...hlllh...",
                "..h.lhl.h..",
                "....lhl....",
                ".h..lhl..h.",
                "..hllhllh..",
                "..hlmhmlh..",
                ".hlmmhmmlh.",
                "hllmmhmmllh",
                "dllmmmmmlld"
            )),
            // Frame 3: Collapsing waterfall curtains
            parseAsciiBottomCenter(arrayOf(
                "..h.....h..",
                "...h.h.h...",
                "..hllhllh..",
                ".hllmlmllh.",
                ".hlmmhmmlh.",
                "hllmmhmmllh",
                "dllmmmmmlld"
            )),
            // Frame 4: Settling whitecap splash ring
            parseAsciiBottomCenter(arrayOf(
                ".h.......h.",
                "..h.hhh.h..",
                "hlllllllllh"
            ))
        )
    }

    val waterPlume8: Array<PixelSprite> by lazy {
        arrayOf(
            parseAsciiBottomCenter(arrayOf(".h.h.", "hlllh")),
            parseAsciiBottomCenter(arrayOf("..h..", ".hlh.", ".lhl.", "hlllh")),
            parseAsciiBottomCenter(arrayOf("..h..", ".hlh.", "h.h.h", ".lhl.", "hlmlh", "hlllh")),
            parseAsciiBottomCenter(arrayOf("h...h", ".hlh.", "hlmlh", "hlllh")),
            parseAsciiBottomCenter(arrayOf("h.h.h", "hlllh"))
        )
    }

    // -------------------------------------------------------------------------
    // 3-FRAME DIRECTIONAL MUZZLE FLASHES (FACING +X, ANCHORED AT MUZZLE)
    // Legend (fire LUT): k=crimson, d=orange, m=gold, l=yellow, h=core
    // -------------------------------------------------------------------------

    val muzzleFlash16: Array<PixelSprite> by lazy {
        arrayOf(
            parseAscii(1, 3, arrayOf(
                "..d........",
                ".dml....d..",
                "dmlhhllmd..",
                "hlhhhhhhmlh",
                "dmlhhllmd..",
                ".dml....d..",
                "..d........"
            )),
            parseAscii(1, 3, arrayOf(
                "....d......",
                "..dml..d...",
                ".dmlhhmmd..",
                "dmlhhhhmmd.",
                ".dmlhhmmd..",
                "..dml..d...",
                "....d......"
            )),
            parseAscii(1, 2, arrayOf(
                "..k..d...",
                ".kdmmd...",
                "kdmmlmd..",
                ".kdmmd...",
                "..k..d..."
            ))
        )
    }

    val muzzleFlash8: Array<PixelSprite> by lazy {
        arrayOf(
            parseAscii(0, 2, arrayOf(".d....", "dlhld.", "lhhhlh", "dlhld.", ".d....")),
            parseAscii(0, 2, arrayOf("..d...", ".dlmd.", "dlhhmd", ".dlmd.", "..d...")),
            parseAscii(0, 1, arrayOf(".kdd.", "kdmmd", ".kdd."))
        )
    }

    // -------------------------------------------------------------------------
    // 4-FRAME BILLOWING SMOKE PUFFS (CENTERED)
    // Legend (smoke LUT): o=deepest, d=shadow, m=body, l=litCrown
    // -------------------------------------------------------------------------

    val smokePuff16: Array<PixelSprite> by lazy {
        arrayOf(
            parseAsciiCentered(arrayOf(
                "..lll..",
                ".llmml.",
                "lmmmmmd",
                "dmmmmdd",
                ".ddddd."
            )),
            parseAsciiCentered(arrayOf(
                "...llll...",
                ".llmmmmll.",
                "llmmmmmmmd",
                "lmmmmmmmdd",
                "dmmmmmmddd",
                ".dmmddddd.",
                "..dddddd.."
            )),
            parseAsciiCentered(arrayOf(
                "...llll..ll..",
                ".llmmmmllmml.",
                "llmmmmmmmmmm.",
                "lmmmmmmmmmmdd",
                "dmmmmmmmmmddd",
                ".ddmmmmmmddd.",
                "..dddddddddd."
            )),
            parseAsciiCentered(arrayOf(
                "..ll....ll...",
                ".lmml..lmml..",
                "lmmmmdmmmmmd.",
                ".dmmddddmdd..",
                "..dd....dd..."
            ))
        )
    }

    val smokePuff8: Array<PixelSprite> by lazy {
        arrayOf(
            parseAsciiCentered(arrayOf(".ll.", "lmmd", ".dd.")),
            parseAsciiCentered(arrayOf("..lll..", ".lmmml.", "lmmmmdd", ".ddddd.")),
            parseAsciiCentered(arrayOf(".ll.ll.", "lmmmmmd", "dmmmmdd", ".dd.dd.")),
            parseAsciiCentered(arrayOf(".l...l.", "mmd.mmd", ".d...d."))
        )
    }

    // -------------------------------------------------------------------------
    // 4-FRAME FLICKERING DECK FIRE FLAMES (BOTTOM-ANCHORED)
    // Legend (fire LUT): k=crimson, d=orange, m=gold, l=yellow, h=core
    // -------------------------------------------------------------------------

    val deckFire16: Array<PixelSprite> by lazy {
        arrayOf(
            parseAsciiBottomCenter(arrayOf(
                "...k...",
                "..kdk..",
                "..dmd..",
                ".kdmdk.",
                ".dmlmd.",
                "kdlhldk",
                "kdhhhd."
            )),
            parseAsciiBottomCenter(arrayOf(
                "....k..",
                "...kdk.",
                ".k.dmd.",
                ".ddmmd.",
                "kdmlmdk",
                "kdlhldk",
                ".dhhhd."
            )),
            parseAsciiBottomCenter(arrayOf(
                "..k....",
                ".kdk.k.",
                ".dmd.d.",
                ".dmmdk.",
                "kdmlmdk",
                "kdlhldk",
                ".dhhhd."
            )),
            parseAsciiBottomCenter(arrayOf(
                "...k...",
                "..kdk..",
                ".kdmmd.",
                "kdmlmdk",
                "kdlhldk",
                "kdhhhd.",
                ".kdddk."
            ))
        )
    }

    val deckFire8: Array<PixelSprite> by lazy {
        arrayOf(
            parseAsciiBottomCenter(arrayOf("..k..", ".kdk.", "kdmdk", "dlhld")),
            parseAsciiBottomCenter(arrayOf("...k.", ".kdk.", "kdmmd", "dlhld")),
            parseAsciiBottomCenter(arrayOf(".k...", ".kdk.", "dmmdk", "dlhld")),
            parseAsciiBottomCenter(arrayOf("..k..", "kdmdk", "dlhld", ".ddd."))
        )
    }
}
