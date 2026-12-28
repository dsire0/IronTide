package com.example.ui

import com.example.battle.AircraftKind
import com.example.ui.PixelSpriteKit.parseAscii
import com.example.ui.PixelSpriteKit.parseAsciiCentered
import kotlin.math.atan2
import kotlin.math.roundToInt

/**
 * Handcrafted palette-indexed ASCII pixel-art sprite sheets for:
 * - All 4 aircraft types × 5 smooth pitch angles × 2 spinning propeller frames + detachable ordnance
 * - All 8 naval/air munition types (angled shells, torpedoes, plasma rockets, mortars, finned bombs, tracers)
 * - 2-frame swaying parachute star-shell flares & 3-variant floating wreckage/oil slicks
 *
 * Distinct high-detail 16-Bit (270p) and compact classic 8-Bit (180p) sprite sets preserve
 * each rendering engine's visual identity.
 */
internal object PixelAircraftAndOrdnanceSprites {

    const val PITCH_ANGLE_COUNT = 5 // 0=steep climb, 1=climb, 2=level, 3=dive, 4=steep dive

    /** Maps continuous aircraft pitchAngle (negative=climb, positive=dive) to [0..4]. */
    fun pitchToFrameIndex(pitchAngle: Float): Int {
        // pitchAngle typically ranges in [-0.55 .. +0.65]
        return when {
            pitchAngle < -0.28f -> 0
            pitchAngle < -0.10f -> 1
            pitchAngle <= 0.10f -> 2
            pitchAngle <= 0.30f -> 3
            else -> 4
        }
    }

    /** Maps projectile velocity vector (vx, vy) to 5 pitch frames [0..4] (facing +X before flipX). */
    fun velocityToAngleIndex(vx: Float, vy: Float): Int {
        val absVx = kotlin.math.abs(vx).coerceAtLeast(0.01f)
        val ang = atan2(vy, absVx) // negative = rising, positive = diving
        return when {
            ang < -0.58f -> 0
            ang < -0.18f -> 1
            ang <= 0.18f -> 2
            ang <= 0.58f -> 3
            else -> 4
        }
    }

    // -------------------------------------------------------------------------
    // AIRCRAFT SPRITE SHEETS: [pitchIndex 0..4][propFrame 0..1]
    // Legend: o=outline, k=deep, d=dark body, m=mid body, l=light bevel,
    //         h=specular rim, g=cockpit glass, a=faction insignia, p=propeller blur
    // -------------------------------------------------------------------------

    private val heavyBomber16: Array<Array<PixelSprite>> by lazy { buildHeavyBomber16() }
    private val diveBomber16: Array<Array<PixelSprite>> by lazy { buildDiveBomber16() }
    private val torpedoBomber16: Array<Array<PixelSprite>> by lazy { buildTorpedoBomber16() }
    private val fighter16: Array<Array<PixelSprite>> by lazy { buildFighter16() }

    private val heavyBomber8: Array<Array<PixelSprite>> by lazy { buildHeavyBomber8() }
    private val diveBomber8: Array<Array<PixelSprite>> by lazy { buildDiveBomber8() }
    private val torpedoBomber8: Array<Array<PixelSprite>> by lazy { buildTorpedoBomber8() }
    private val fighter8: Array<Array<PixelSprite>> by lazy { buildFighter8() }

    val slungBomb16: PixelSprite by lazy {
        parseAscii(2, 0, arrayOf(
            ".oooo.",
            "occcro",
            ".oooo."
        ))
    }
    val slungBomb8: PixelSprite by lazy {
        parseAscii(2, 0, arrayOf("occro"))
    }
    val slungTorpedo16: PixelSprite by lazy {
        parseAscii(4, 0, arrayOf(
            ".oooooooo.",
            "opmmmmllro",
            ".oooooooo."
        ))
    }
    val slungTorpedo8: PixelSprite by lazy {
        parseAscii(3, 0, arrayOf("opmllro"))
    }

    fun getAircraftSprite(kind: AircraftKind, pitchAngle: Float, propPhase: Float, hiRes: Boolean): PixelSprite {
        val pitchIdx = pitchToFrameIndex(pitchAngle)
        val propIdx = ((propPhase.roundToInt()) and 1)
        val sheet = when {
            hiRes && kind == AircraftKind.HEAVY_BOMBER -> heavyBomber16
            hiRes && kind == AircraftKind.DIVE_BOMBER -> diveBomber16
            hiRes && kind == AircraftKind.TORPEDO_BOMBER -> torpedoBomber16
            hiRes -> fighter16
            kind == AircraftKind.HEAVY_BOMBER -> heavyBomber8
            kind == AircraftKind.DIVE_BOMBER -> diveBomber8
            kind == AircraftKind.TORPEDO_BOMBER -> torpedoBomber8
            else -> fighter8
        }
        return sheet[pitchIdx][propIdx]
    }

    // --- 16-BIT HEAVY BOMBER (B-17 / He-111 Twin-Engine Silhouette, 25x11) ---
    private fun buildHeavyBomber16(): Array<Array<PixelSprite>> {
        val level0 = arrayOf(
            ".ooo........................",
            "ohllo.......................",
            "ommlo...............ooo.....",
            "odmmo......oooooooogggho..p.",
            "odmmmooooohhhllllllllllmo.p.",
            "oammmmmmmmmmmmmmmmmmmmmmmop.",
            "okddddddddmmmmmmmmmmddddkop.",
            ".ooooooooohllmmmmlhooooo..p.",
            ".........odmmmmmmmdo......p.",
            ".........okddddddkpo........",
            "..........oooooooo.........."
        )
        val level1 = level0.mapIndexed { idx, row ->
            if (idx == 3 || idx == 9) row.replace('p', '.') else row
        }.toTypedArray()

        val climb0 = arrayOf(
            "..........................p.",
            ".....................ooo..p.",
            "..............ooooogggho..p.",
            ".ooo.....oooohhhlllllllmo.p.",
            "ohllo..oohllmmmmmmmmmmmmmop.",
            "ommlooommmmmmmmmmmmmmddddko.",
            "odmmammmmmmmmmmddddkooooo...",
            "okdddddddmmllmmmmlho........",
            ".oooooooodmmmmmmmdo.........",
            ".........okddddddko.........",
            "..........oooooooo.........."
        )
        val climb1 = climb0.mapIndexed { idx, row -> if (idx == 0) row.replace('p', '.') else row }.toTypedArray()

        val dive0 = arrayOf(
            ".ooo........................",
            "ohllo.......................",
            "ommlooo.....................",
            "odmmmoooooooo...............",
            "oammmmmmmmmmmoooooo.........",
            "okddddmmmmmmmmmmmmmoooo.....",
            ".ooooooodmmmmmmmmggghhlo..p.",
            "........ohllmmmmlmmmmmmmo.p.",
            "........odmmmmmmmmmmddddkop.",
            "........okddddddkoooooooo.p.",
            ".........oooooooo.........p."
        )
        val dive1 = dive0.mapIndexed { idx, row -> if (idx == 10) row.replace('p', '.') else row }.toTypedArray()

        val steepClimb0 = arrayOf(
            ".......................oo.p.",
            "...................ooggghop.",
            "..............oooohhhlllmo..",
            ".........oooohllmmmmmmmmmo..",
            ".ooo..oohllmmmmmmmmmddddko..",
            "ohllooommmmmmmmmdddkooooo...",
            "ommlammmmmmddddko...........",
            "okdddddmmmmmmlho............",
            ".ooooooodmmmmmdo............",
            "........okddddko............",
            ".........oooooo............."
        )
        val steepClimb1 = steepClimb0.mapIndexed { idx, row -> if (idx == 0) row.replace('p', '.') else row }.toTypedArray()

        val steepDive0 = arrayOf(
            ".ooo........................",
            "ohllo.......................",
            "ommlooo.....................",
            "odmmmooooo..................",
            ".oammmmmmmmoooo.............",
            "..okdddmmmmmmmmoooo.........",
            "...oooooodmmmmmmmmmoooo.....",
            ".........ohllmmmmmmgggho..p.",
            ".........odmmmmmmmmmmmmmo.p.",
            ".........okdddddkmmddddkop..",
            "..........ooooooooooooooo..."
        )
        val steepDive1 = steepDive0.mapIndexed { idx, row -> if (idx == 7) row.replace('p', '.') else row }.toTypedArray()

        return arrayOf(
            arrayOf(parseAsciiCentered(steepClimb0), parseAsciiCentered(steepClimb1)),
            arrayOf(parseAsciiCentered(climb0), parseAsciiCentered(climb1)),
            arrayOf(parseAsciiCentered(level0), parseAsciiCentered(level1)),
            arrayOf(parseAsciiCentered(dive0), parseAsciiCentered(dive1)),
            arrayOf(parseAsciiCentered(steepDive0), parseAsciiCentered(steepDive1))
        )
    }

    // --- 16-BIT DIVE BOMBER (Stuka / Dauntless Cranked Gull-Wing Silhouette, 19x9) ---
    private fun buildDiveBomber16(): Array<Array<PixelSprite>> {
        val level0 = arrayOf(
            ".oo...................",
            "ohlo......ooooo.......",
            "omlo....ooggggho....p.",
            "odmoooohhhlllllloo..p.",
            "oammmmmmmmmmmmmmmmo.p.",
            "okddddmmmmmmdddddkop..",
            ".ooooohllmmlhooooo..p.",
            "......odmmmmdo......p.",
            ".......oooooo........."
        )
        val level1 = level0.mapIndexed { idx, row -> if (idx == 2 || idx == 7) row.replace('p', '.') else row }.toTypedArray()

        val climb0 = arrayOf(
            "...................p.",
            ".............oooo..p.",
            ".oo......oooggggho.p.",
            "ohlo..oohhhlllllmmo..",
            "omlooammmmmmmmmmdko..",
            "okdddmmmmmmddddkoo...",
            ".oooohllmmlhoooo.....",
            ".....odmmmmdo........",
            "......oooooo........."
        )
        val climb1 = climb0.mapIndexed { idx, row -> if (idx == 0) row.replace('p', '.') else row }.toTypedArray()

        val dive0 = arrayOf(
            ".oo..................",
            "ohlo.................",
            "omloooo..............",
            "oammmmmoooooo........",
            "okdddmmmmggggho....p.",
            ".oooohllmmmmmmmo...p.",
            ".....odmmmmddddko..p.",
            "......okddkooooo...p.",
            ".......oooo.........."
        )
        val dive1 = dive0.mapIndexed { idx, row -> if (idx == 7) row.replace('p', '.') else row }.toTypedArray()

        val steepClimb0 = arrayOf(
            ".................p...",
            ".............oooghp..",
            ".........oohhhlllmop.",
            ".oo...oohllmmmmmdko..",
            "ohlooammmmmmmddkoo...",
            "okdddmmmmmmddko......",
            ".oooohllmmlho........",
            ".....odmmmmdo........",
            "......oooooo........."
        )
        val steepClimb1 = steepClimb0.mapIndexed { idx, row -> if (idx == 0) row.replace('p', '.') else row }.toTypedArray()

        val steepDive0 = arrayOf(
            ".oo..................",
            "ohloo................",
            "omlmmooo.............",
            ".oammmmmooo..........",
            "..okdddmmmmoooo......",
            "...ooooohllggggho..p.",
            "........odmmmmmmmo.p.",
            "........okddmddddkop.",
            ".........oooooooooo.."
        )
        val steepDive1 = steepDive0.mapIndexed { idx, row -> if (idx == 5) row.replace('p', '.') else row }.toTypedArray()

        return arrayOf(
            arrayOf(parseAsciiCentered(steepClimb0), parseAsciiCentered(steepClimb1)),
            arrayOf(parseAsciiCentered(climb0), parseAsciiCentered(climb1)),
            arrayOf(parseAsciiCentered(level0), parseAsciiCentered(level1)),
            arrayOf(parseAsciiCentered(dive0), parseAsciiCentered(dive1)),
            arrayOf(parseAsciiCentered(steepDive0), parseAsciiCentered(steepDive1))
        )
    }

    // --- 16-BIT TORPEDO BOMBER (Avenger / Swordfish Deep-Bellied Silhouette, 21x9) ---
    private fun buildTorpedoBomber16(): Array<Array<PixelSprite>> {
        val level0 = arrayOf(
            ".oo....................",
            "ohlo.......oooooo......",
            "omlo.....ooggggggho..p.",
            "odmoooohhhllllllllmo.p.",
            "oammmmmmmmmmmmmmmmmmo.p",
            "okddddddmmmmmmdddddkop.",
            ".ooooooohllmmmlhoooo.p.",
            "........okddddko.......",
            ".........oooooo........"
        )
        val level1 = level0.mapIndexed { idx, row -> if (idx == 2 || idx == 6) row.replace('p', '.') else row }.toTypedArray()

        val climb0 = arrayOf(
            "....................p..",
            ".............ooooo..p..",
            ".oo......ooogggggghop..",
            "ohlo..oohhhllllllllmo..",
            "omlooammmmmmmmmmmmmdko.",
            "okdddmmmmmmmmddddkooo..",
            ".ooooohllmmmlhooo......",
            "......okddddko.........",
            ".......oooooo.........."
        )
        val climb1 = climb0.mapIndexed { idx, row -> if (idx == 0) row.replace('p', '.') else row }.toTypedArray()

        val dive0 = arrayOf(
            ".oo....................",
            "ohlo...................",
            "omloooo................",
            "oammmmmooooooo.........",
            "okdddmmmmggggggho....p.",
            ".ooooohllmmmmmmmmo...p.",
            "......odmmmmmddddko..p.",
            ".......okddkoooooo...p.",
            "........oooo..........."
        )
        val dive1 = dive0.mapIndexed { idx, row -> if (idx == 7) row.replace('p', '.') else row }.toTypedArray()

        return arrayOf(
            arrayOf(parseAsciiCentered(climb0), parseAsciiCentered(climb1)),
            arrayOf(parseAsciiCentered(climb0), parseAsciiCentered(climb1)),
            arrayOf(parseAsciiCentered(level0), parseAsciiCentered(level1)),
            arrayOf(parseAsciiCentered(dive0), parseAsciiCentered(dive1)),
            arrayOf(parseAsciiCentered(dive0), parseAsciiCentered(dive1))
        )
    }

    // --- 16-BIT FIGHTER (Spitfire / Zero / Bf-109 Sleek Interceptor, 15x7) ---
    private fun buildFighter16(): Array<Array<PixelSprite>> {
        val level0 = arrayOf(
            ".oo.............",
            "ohlo...oooo...p.",
            "odmooogggghoo.p.",
            "oammmlllllllmo.p",
            "okdddmmmmdddkop.",
            ".oooohllmlhoo.p.",
            ".....oooooo....."
        )
        val level1 = level0.mapIndexed { idx, row -> if (idx == 1 || idx == 5) row.replace('p', '.') else row }.toTypedArray()

        val climb0 = arrayOf(
            ".............p..",
            "........oooghp..",
            ".oo..oohglllmo..",
            "ohlooammmmmmdko.",
            "okdddmmmddkooo..",
            ".oooohllho......",
            ".....oooo......."
        )
        val climb1 = climb0.mapIndexed { idx, row -> if (idx == 0) row.replace('p', '.') else row }.toTypedArray()

        val dive0 = arrayOf(
            ".oo.............",
            "ohloo...........",
            "oammmoooo.......",
            "okddmmgggho...p.",
            ".ooohllmmmmo..p.",
            "....okdmdddko.p.",
            ".....ooooooo...."
        )
        val dive1 = dive0.mapIndexed { idx, row -> if (idx == 5) row.replace('p', '.') else row }.toTypedArray()

        val steepClimb0 = arrayOf(
            "............p...",
            "........ooghp...",
            ".....oohgllmo...",
            ".oo.oammmmdko...",
            "ohloammmddko....",
            "okddmmddko......",
            ".ooooooo........"
        )
        val steepClimb1 = steepClimb0.mapIndexed { idx, row -> if (idx == 0) row.replace('p', '.') else row }.toTypedArray()

        val steepDive0 = arrayOf(
            ".oo.............",
            "ohloo...........",
            ".oammmooo.......",
            "..okddmmgggo..p.",
            "...ooohllmmmo.p.",
            "......okmdddko..",
            ".......oooooo..."
        )
        val steepDive1 = steepDive0.mapIndexed { idx, row -> if (idx == 3) row.replace('p', '.') else row }.toTypedArray()

        return arrayOf(
            arrayOf(parseAsciiCentered(steepClimb0), parseAsciiCentered(steepClimb1)),
            arrayOf(parseAsciiCentered(climb0), parseAsciiCentered(climb1)),
            arrayOf(parseAsciiCentered(level0), parseAsciiCentered(level1)),
            arrayOf(parseAsciiCentered(dive0), parseAsciiCentered(dive1)),
            arrayOf(parseAsciiCentered(steepDive0), parseAsciiCentered(steepDive1))
        )
    }

    // --- 8-BIT CLASSIC CONSOLE AIRCRAFT SHEETS (bold compact silhouettes) ---
    private fun buildHeavyBomber8(): Array<Array<PixelSprite>> {
        val level0 = arrayOf(
            "oo..................",
            "olo.......oooggo..p.",
            "omoooohhhllllllmo.p.",
            "oammmmmmmmmmmmmmmop.",
            "okddddmmmmmmddddkop.",
            ".ooooohllmlhoooo..p.",
            "......oooooo........"
        )
        val level1 = level0.mapIndexed { idx, row -> if (idx == 1 || idx == 5) row.replace('p', '.') else row }.toTypedArray()

        val climb0 = arrayOf(
            ".................p..",
            ".........oooggho.p..",
            "oo...oohhhlllllmo...",
            "olo.oammmmmmmmmdko..",
            "okddmmmmmmddddkoo...",
            ".ooohllmlhoooo......",
            "....oooooo.........."
        )
        val climb1 = climb0.mapIndexed { idx, row -> if (idx == 0) row.replace('p', '.') else row }.toTypedArray()

        val dive0 = arrayOf(
            "oo..................",
            "olooo...............",
            "oammmooooo..........",
            "okddmmmmgggho.....p.",
            ".ooohllmmmmmmo....p.",
            "....okdmmddddko...p.",
            ".....ooooooooo......"
        )
        val dive1 = dive0.mapIndexed { idx, row -> if (idx == 5) row.replace('p', '.') else row }.toTypedArray()

        return arrayOf(
            arrayOf(parseAsciiCentered(climb0), parseAsciiCentered(climb1)),
            arrayOf(parseAsciiCentered(climb0), parseAsciiCentered(climb1)),
            arrayOf(parseAsciiCentered(level0), parseAsciiCentered(level1)),
            arrayOf(parseAsciiCentered(dive0), parseAsciiCentered(dive1)),
            arrayOf(parseAsciiCentered(dive0), parseAsciiCentered(dive1))
        )
    }

    private fun buildDiveBomber8(): Array<Array<PixelSprite>> {
        val level0 = arrayOf(
            "oo.............",
            "olo...oggo...p.",
            "omoohlllllo..p.",
            "oammmmmmmmmo.p.",
            "okddmmddddkop..",
            ".ooohlmhooo...."
        )
        val level1 = level0.mapIndexed { idx, row -> if (idx == 1) row.replace('p', '.') else row }.toTypedArray()

        val climb0 = arrayOf(
            "............p..",
            ".......ogghop..",
            "oo..ohllllmo...",
            "oloammmmmmdko..",
            "okddmmddkooo...",
            ".ooohlmho......"
        )
        val climb1 = climb0.mapIndexed { idx, row -> if (idx == 0) row.replace('p', '.') else row }.toTypedArray()

        val dive0 = arrayOf(
            "oo.............",
            "oloo...........",
            "oammooo........",
            "okdmmgggo...p..",
            ".oohlmmmmo..p..",
            "...okmdddko...."
        )
        val dive1 = dive0.mapIndexed { idx, row -> if (idx == 3) row.replace('p', '.') else row }.toTypedArray()

        return arrayOf(
            arrayOf(parseAsciiCentered(climb0), parseAsciiCentered(climb1)),
            arrayOf(parseAsciiCentered(climb0), parseAsciiCentered(climb1)),
            arrayOf(parseAsciiCentered(level0), parseAsciiCentered(level1)),
            arrayOf(parseAsciiCentered(dive0), parseAsciiCentered(dive1)),
            arrayOf(parseAsciiCentered(dive0), parseAsciiCentered(dive1))
        )
    }

    private fun buildTorpedoBomber8(): Array<Array<PixelSprite>> {
        val level0 = arrayOf(
            "oo...............",
            "olo....ogggo...p.",
            "omooohllllllo..p.",
            "oammmmmmmmmmmop..",
            "okdddmmmddddkop..",
            ".oooohllmhooo...."
        )
        val level1 = level0.mapIndexed { idx, row -> if (idx == 1) row.replace('p', '.') else row }.toTypedArray()

        val climb0 = arrayOf(
            "..............p..",
            "........ogggo.p..",
            "oo..oohllllllo...",
            "olooammmmmmmmdko.",
            "okdddmmmddddkoo..",
            ".oooohllmhooo...."
        )
        val climb1 = climb0.mapIndexed { idx, row -> if (idx == 0) row.replace('p', '.') else row }.toTypedArray()

        val dive0 = arrayOf(
            "oo...............",
            "oloo.............",
            "oammmooo.........",
            "okddmmgggo....p..",
            ".ooohlmmmmmo..p..",
            "....okmmdddko...."
        )
        val dive1 = dive0.mapIndexed { idx, row -> if (idx == 3) row.replace('p', '.') else row }.toTypedArray()

        return arrayOf(
            arrayOf(parseAsciiCentered(climb0), parseAsciiCentered(climb1)),
            arrayOf(parseAsciiCentered(climb0), parseAsciiCentered(climb1)),
            arrayOf(parseAsciiCentered(level0), parseAsciiCentered(level1)),
            arrayOf(parseAsciiCentered(dive0), parseAsciiCentered(dive1)),
            arrayOf(parseAsciiCentered(dive0), parseAsciiCentered(dive1))
        )
    }

    private fun buildFighter8(): Array<Array<PixelSprite>> {
        val level0 = arrayOf(
            "o...........",
            "olo.ogo...p.",
            "oamllllmo.p.",
            "okddmddkop..",
            ".ooohloo...."
        )
        val level1 = level0.mapIndexed { idx, row -> if (idx == 1) row.replace('p', '.') else row }.toTypedArray()

        val climb0 = arrayOf(
            ".........p..",
            ".....oghop..",
            "o..ohllmo...",
            "olammmddko..",
            "okddmddko..."
        )
        val climb1 = climb0.mapIndexed { idx, row -> if (idx == 0) row.replace('p', '.') else row }.toTypedArray()

        val dive0 = arrayOf(
            "o...........",
            "oloo........",
            "oammgo...p..",
            ".okdmmmo.p..",
            "...okddko..."
        )
        val dive1 = dive0.mapIndexed { idx, row -> if (idx == 2) row.replace('p', '.') else row }.toTypedArray()

        return arrayOf(
            arrayOf(parseAsciiCentered(climb0), parseAsciiCentered(climb1)),
            arrayOf(parseAsciiCentered(climb0), parseAsciiCentered(climb1)),
            arrayOf(parseAsciiCentered(level0), parseAsciiCentered(level1)),
            arrayOf(parseAsciiCentered(dive0), parseAsciiCentered(dive1)),
            arrayOf(parseAsciiCentered(dive0), parseAsciiCentered(dive1))
        )
    }

    // -------------------------------------------------------------------------
    // HANDCRAFTED MUNITION SPRITES (ALL 8 TYPES, 16-BIT & 8-BIT)
    // Legend for ordnance LUT:
    //   o=outline, k=fireCrimson, d=fireOrange, m=fireGold, l=fireCore/white,
    //   c=ironDark, p=steelFin, g=rocketPlasmaCyan, h=foamWhite
    // -------------------------------------------------------------------------

    val apShell16: Array<PixelSprite> by lazy {
        arrayOf(
            // 0: steep climb
            parseAsciiCentered(arrayOf("...lh", "..mlo", ".dmo.", "kd...", "k....")),
            // 1: climb
            parseAsciiCentered(arrayOf("....lh", "..dmlo", "kdmmo.", "kk....")),
            // 2: level
            parseAsciiCentered(arrayOf("..oooo.", "kdmllho", "..oooo.")),
            // 3: dive
            parseAsciiCentered(arrayOf("kk....", "kdmmo.", "..dmlo", "....lh")),
            // 4: steep dive
            parseAsciiCentered(arrayOf("k....", "kd...", ".dmo.", "..mlo", "...lh"))
        )
    }

    val apShell8: Array<PixelSprite> by lazy {
        arrayOf(
            parseAsciiCentered(arrayOf("..lh", ".dm.", "k...")),
            parseAsciiCentered(arrayOf("..lh", "kdm.")),
            parseAsciiCentered(arrayOf("kdmlh")),
            parseAsciiCentered(arrayOf("kdm.", "..lh")),
            parseAsciiCentered(arrayOf("k...", ".dm.", "..lh"))
        )
    }

    val heSalvo16: Array<PixelSprite> by lazy {
        arrayOf(
            parseAsciiCentered(arrayOf("...mo", "..dmo", ".kdk.", "kk...")),
            parseAsciiCentered(arrayOf("...mo", ".kdmo", "kkdk.")),
            parseAsciiCentered(arrayOf(".oooo.", "kkdmmo", ".oooo.")),
            parseAsciiCentered(arrayOf("kkdk.", ".kdmo", "...mo")),
            parseAsciiCentered(arrayOf("kk...", ".kdk.", "..dmo", "...mo"))
        )
    }

    val heSalvo8: Array<PixelSprite> by lazy {
        arrayOf(
            parseAsciiCentered(arrayOf("..m", ".dk", "k..")),
            parseAsciiCentered(arrayOf("..m", "kdk")),
            parseAsciiCentered(arrayOf("kdkm")),
            parseAsciiCentered(arrayOf("kdk", "..m")),
            parseAsciiCentered(arrayOf("k..", ".dk", "..m"))
        )
    }

    val torpedo16: Array<PixelSprite> by lazy {
        arrayOf(
            parseAscii(10, 1, arrayOf(
                ".......ooooo.",
                "h.hh.hhpcckko",
                ".......ooooo."
            )),
            parseAscii(10, 1, arrayOf(
                ".......ooooo.",
                ".hh.hhhpcckko",
                ".......ooooo."
            ))
        )
    }

    val torpedo8: Array<PixelSprite> by lazy {
        arrayOf(
            parseAscii(6, 0, arrayOf("h.hhpco")),
            parseAscii(6, 0, arrayOf(".hhhpco"))
        )
    }

    val rocket16: Array<Array<PixelSprite>> by lazy {
        arrayOf(
            arrayOf(
                parseAsciiCentered(arrayOf("....lo", "...glo", "..dg..", ".kd...", "d.....")),
                parseAsciiCentered(arrayOf("....lo", "...glo", "..mg..", ".dk...", "......"))
            ),
            arrayOf(
                parseAsciiCentered(arrayOf("....lo", "..gglo", "kdmg..", "k.....")),
                parseAsciiCentered(arrayOf("....lo", "..gglo", ".dmg..", "......"))
            ),
            arrayOf(
                parseAsciiCentered(arrayOf("...oooo.", "kdmggllo", "...oooo.")),
                parseAsciiCentered(arrayOf("...oooo.", ".dmggllo", "...oooo."))
            ),
            arrayOf(
                parseAsciiCentered(arrayOf("k.....", "kdmg..", "..gglo", "....lo")),
                parseAsciiCentered(arrayOf("......", ".dmg..", "..gglo", "....lo"))
            ),
            arrayOf(
                parseAsciiCentered(arrayOf("d.....", ".kd...", "..dg..", "...glo", "....lo")),
                parseAsciiCentered(arrayOf("......", ".dk...", "..mg..", "...glo", "....lo"))
            )
        )
    }

    val rocket8: Array<Array<PixelSprite>> by lazy {
        arrayOf(
            arrayOf(parseAsciiCentered(arrayOf("..l", ".g.", "d..")), parseAsciiCentered(arrayOf("..l", ".g.", "k.."))),
            arrayOf(parseAsciiCentered(arrayOf("..l", "dg.")), parseAsciiCentered(arrayOf("..l", "kg."))),
            arrayOf(parseAsciiCentered(arrayOf("dmgl")), parseAsciiCentered(arrayOf("kmgl"))),
            arrayOf(parseAsciiCentered(arrayOf("dg.", "..l")), parseAsciiCentered(arrayOf("kg.", "..l"))),
            arrayOf(parseAsciiCentered(arrayOf("d..", ".g.", "..l")), parseAsciiCentered(arrayOf("k..", ".g.", "..l")))
        )
    }

    val mortar16: Array<PixelSprite> by lazy {
        arrayOf(
            parseAsciiCentered(arrayOf("..oo..", ".ocpo.", "ocmcko", ".ocdo.", "..oo..")),
            parseAsciiCentered(arrayOf("..oo..", ".ocdo.", "ocmcko", ".ocpo.", "..oo.."))
        )
    }

    val mortar8: Array<PixelSprite> by lazy {
        arrayOf(
            parseAsciiCentered(arrayOf(".oo.", "ocmo", "ocdo")),
            parseAsciiCentered(arrayOf(".oo.", "ocdo", "ocmo"))
        )
    }

    val bomb16: PixelSprite by lazy {
        parseAsciiCentered(arrayOf(
            "p.p",
            "opo",
            "oco",
            "oco",
            "cko",
            ".d."
        ))
    }

    val bomb8: PixelSprite by lazy {
        parseAsciiCentered(arrayOf(
            "p.p",
            "oco",
            "cko",
            ".d."
        ))
    }

    // -------------------------------------------------------------------------
    // PARACHUTE STAR-SHELL FLARES (2 SWAYING FRAMES) & FLOATING WRECKAGE
    // -------------------------------------------------------------------------

    val flareCanopy16: Array<PixelSprite> by lazy {
        arrayOf(
            parseAscii(5, 8, arrayOf(
                "..ooooooo..",
                ".ohhhllllo.",
                "ohllmmmmllo",
                ".op..p..po.",
                "..p..p..p..",
                "...p.p.p...",
                "....ppp....",
                "...omlmo...",
                "...mlllm...",
                "....mlm...."
            )),
            parseAscii(5, 8, arrayOf(
                "...ooooooo.",
                "..ohhhllllo",
                ".ohllmmmmll",
                "..op..p..p.",
                "...p..p.p..",
                "...p.p.p...",
                "....ppp....",
                "...omlmo...",
                "...mlllm...",
                "....mlm...."
            ))
        )
    }

    val flareCanopy8: Array<PixelSprite> by lazy {
        arrayOf(
            parseAscii(3, 6, arrayOf(
                ".ooooo.",
                "ohlllho",
                ".p.p.p.",
                "..ppp..",
                "..mlm..",
                "..lhl.."
            )),
            parseAscii(3, 6, arrayOf(
                "..ooooo",
                ".ohlllh",
                "..p.p.p",
                "..ppp..",
                "..mlm..",
                "..lhl.."
            ))
        )
    }

    val wreckage16: Array<PixelSprite> by lazy {
        arrayOf(
            // 0: Broken hull bow section listing in swell
            parseAscii(5, 4, arrayOf(
                ".....oo....",
                "....ollo...",
                "..oohmmlo..",
                ".ohmmddkko.",
                "okddddddkko"
            )),
            // 1: Floating wooden life-raft / debris plank
            parseAscii(4, 2, arrayOf(
                ".ooooooo.",
                "ottttttto",
                "okkkkkkko"
            )),
            // 2: Jagged superstructure girder chunk
            parseAscii(4, 4, arrayOf(
                "...o.....",
                "..oho.o..",
                ".odmlodo.",
                "okdddkkko",
                "okkkkkkko"
            ))
        )
    }

    val wreckage8: Array<PixelSprite> by lazy {
        arrayOf(
            parseAscii(3, 2, arrayOf("..ooo..", "ohmmlo.", "okddkko")),
            parseAscii(3, 1, arrayOf(".ooooo.", "ottttto")),
            parseAscii(3, 2, arrayOf(".o.o...", "odmdko.", "okkkko."))
        )
    }

    val oilSlick16: PixelSprite by lazy {
        parseAsciiCentered(arrayOf(
            "....oooooooo....",
            ".oookkggggkkkoo.",
            "okkkkkkggkkkkkko",
            ".ooookkkkkkoooo."
        ))
    }

    val oilSlick8: PixelSprite by lazy {
        parseAsciiCentered(arrayOf(
            "..oooooo..",
            "ookkggkkoo",
            "..oooooo.."
        ))
    }
}
