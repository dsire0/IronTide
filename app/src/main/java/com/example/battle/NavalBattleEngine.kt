package com.example.battle

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Autonomous fixed-timestep WW2 grand naval fleet battle simulation.
 * Deliberately paced so massive battleships, cruisers, destroyers, and frigates
 * trade stately sweeping broadsides, torpedoes, mortars, rockets, and aerial sorties
 * (dogfighting fighters, diving bombers dropping real iron bombs, torpedo bombers,
 * and high-altitude heavy bombers) without frantic arcade pacing.
 */
class NavalBattleEngine(
    private val rng: Random = Random.Default
) {
    companion object {
        const val AUTO_SWITCH_INTERVAL_SEC = 15f * 60f // 15 minutes
        private const val DYNAMIC_CYCLE_PERIOD_SEC = 240f
        const val SHIPS_PER_SIDE = 3
    }

    private data class SlotSpec(
        val xNormLeft: Float,
        val waterlineOffsetY: Float,
        val minWaterY: Float,
        val maxWaterY: Float,
        val depthScale: Float,
        val alliedClasses: List<ShipClass>,
        val axisClasses: List<ShipClass>
    ) {
        fun classesFor(side: Side): List<ShipClass> =
            if (side == Side.LEFT) alliedClasses else axisClasses
    }

    // Back-to-front grand fleet formation with non-overlapping horizon-safe sea lanes:
    // Left = Allies (USN / Royal Navy), Right = Axis (Kriegsmarine / IJN)
    private val formationSlots = listOf(
        SlotSpec(
            xNormLeft = 0.14f,
            waterlineOffsetY = 6f,
            minWaterY = 3f,
            maxWaterY = 10f,
            depthScale = 0.74f,
            alliedClasses = listOf(ShipClass.FRIGATE, ShipClass.CORVETTE, ShipClass.FLETCHER_DESTROYER),
            axisClasses = listOf(ShipClass.KAGERO_DESTROYER, ShipClass.Z_DESTROYER)
        ),
        SlotSpec(
            xNormLeft = 0.28f,
            waterlineOffsetY = 18f,
            minWaterY = 14f,
            maxWaterY = 22f,
            depthScale = 0.88f,
            alliedClasses = listOf(ShipClass.HEAVY_CRUISER, ShipClass.COUNTY_CRUISER, ShipClass.FLETCHER_DESTROYER),
            axisClasses = listOf(ShipClass.SCHARNHORST, ShipClass.TAKAO)
        ),
        SlotSpec(
            xNormLeft = 0.20f,
            waterlineOffsetY = 32f,
            minWaterY = 27f,
            maxWaterY = 38f,
            depthScale = 1.04f,
            alliedClasses = listOf(ShipClass.IOWA, ShipClass.KING_GEORGE_V),
            axisClasses = listOf(ShipClass.BISMARCK, ShipClass.YAMATO)
        )
    )

    private var worldW = 426f
    private var worldH = 240f
    private var horizonY = 144f

    private var timeSec = 0.0
    private var visualAudioMode = VisualAudioMode.EIGHT_BIT_RETRO
    private var atmosphereMode = AtmosphereMode.DYNAMIC_CYCLE
    private var dynamicCyclePhase = 0.08f
    private var modeSwitchCountdown = AUTO_SWITCH_INTERVAL_SEC.toDouble()

    private var nightFactor = 0.05f
    private var duskFactor = 0f
    private var stormFactor = 0.25f
    private var lightningFlash = 0f
    private var lightningBoltX = 213f
    private var nextLightningCooldown = 8f

    private var nextEntityId = 1
    private var aircraftSpawnCooldown = 3.5f
    private var starShellCooldown = 5.0f
    private var shipWaveCounter = 0

    private val ships = ArrayList<BattleShipState>(SHIPS_PER_SIDE * 2)
    private val projectiles = ArrayList<Projectile>(80)
    private val aircraft = ArrayList<Aircraft>(12)
    private val starShells = ArrayList<StarShell>(6)
    private val wreckage = ArrayList<WreckagePiece>(28)
    private val explosions = ArrayList<ExplosionBurst>(44)
    private val waterPlumes = ArrayList<WaterPlume>(32)
    private val smoke = ArrayList<SmokeParticle>(150)
    private val muzzleFlashes = ArrayList<MuzzleFlash>(24)
    private val clouds = ArrayList<CloudBlock>(14)
    private val rain = ArrayList<RainStreak>(54)
    private val pendingEvents = ArrayList<BattleEvent>(32)

    init {
        initFleets()
        seedEnvironment()
    }

    private fun initFleets() {
        ships.clear()
        val leftInitial = listOf(ShipClass.FRIGATE, ShipClass.COUNTY_CRUISER, ShipClass.IOWA)
        val rightInitial = listOf(ShipClass.KAGERO_DESTROYER, ShipClass.TAKAO, ShipClass.BISMARCK)
        for (slotIdx in 0 until SHIPS_PER_SIDE) {
            ships.add(createShip(Side.LEFT, slotIdx, leftInitial[slotIdx], entering = false))
            ships.add(createShip(Side.RIGHT, slotIdx, rightInitial[slotIdx], entering = false))
        }
    }

    fun updateViewport(pixelWidth: Float, pixelHeight: Float) {
        if (pixelWidth <= 1f || pixelHeight <= 1f) return
        val newH: Float
        val newW: Float
        if (pixelWidth >= pixelHeight) {
            newH = 240f
            newW = (240f * (pixelWidth / pixelHeight)).coerceIn(360f, 540f)
        } else {
            newW = 340f
            newH = (340f * (pixelHeight / pixelWidth)).coerceIn(340f, 620f)
        }
        if (abs(newW - worldW) > 1f || abs(newH - worldH) > 1f) {
            val ratioX = newW / worldW
            worldW = newW
            worldH = newH
            horizonY = (worldH * 0.60f).toInt().toFloat()
            for (i in ships.indices) {
                val s = ships[i]
                val target = stationX(s.side, s.slotIndex, s.shipClass, s.depthScale)
                val (minX, maxX) = shipXBounds(s.side, s.shipClass, s.effectiveScale, s.headingAngle)
                val scaledX = s.x * ratioX
                ships[i] = s.copy(
                    x = if (s.phase == ShipPhase.ENTERING) scaledX else scaledX.coerceIn(minX, maxX),
                    targetX = target
                )
            }
            seedEnvironment()
        }
    }

    fun setVisualAudioMode(mode: VisualAudioMode) {
        visualAudioMode = mode
    }

    /** Cycles between 8-Bit Retro, 16-Bit Retro, and OLED rendering/audio engines. */
    fun cycleVisualAudioMode(): BattleEvent.ModeSwitched {
        visualAudioMode = visualAudioMode.next()
        val ev = BattleEvent.ModeSwitched(visualAudioMode)
        pendingEvents.add(ev)
        return ev
    }

    fun toggleAtmosphereMode(): BattleEvent.WeatherSwitched {
        atmosphereMode = if (atmosphereMode == AtmosphereMode.DYNAMIC_CYCLE) {
            AtmosphereMode.STORMY_NIGHT
        } else {
            dynamicCyclePhase = 0.08f
            AtmosphereMode.DYNAMIC_CYCLE
        }
        modeSwitchCountdown = AUTO_SWITCH_INTERVAL_SEC.toDouble()
        val ev = BattleEvent.WeatherSwitched(atmosphereMode)
        pendingEvents.add(ev)
        return ev
    }

    fun step(dtRaw: Float): List<BattleEvent> {
        val dt = dtRaw.coerceIn(0f, 0.05f)
        pendingEvents.clear()
        timeSec += dt.toDouble()

        stepAtmosphere(dt)
        for (i in ships.indices) {
            stepShipAt(i, dt)
        }
        stepAircraft(dt)
        stepProjectiles(dt)
        stepStarShells(dt)
        stepVfx(dt)
        stepWeatherParticles(dt)

        return if (pendingEvents.isEmpty()) emptyList() else ArrayList(pendingEvents)
    }

    fun snapshot(): BattleSnapshot {
        // Doppler audio is strictly for flying munitions (never aircraft or AA/MG tracers).
        val doppler = ArrayList<DopplerCue>(projectiles.size)
        for (p in projectiles) {
            if (p.kind == MunitionKind.AP_SHELL || p.kind == MunitionKind.HE_SALVO ||
                p.kind == MunitionKind.ROCKET || p.kind == MunitionKind.MORTAR ||
                p.kind == MunitionKind.BOMB
            ) {
                val xNorm = xNormOf(p.x)
                val speed = sqrt(p.vx * p.vx + p.vy * p.vy)
                doppler.add(
                    DopplerCue(
                        id = p.id,
                        kind = p.kind,
                        xNorm = xNorm,
                        vxNorm = p.vx / worldW,
                        speedNorm = (speed / 120f).coerceIn(0.18f, 1.5f)
                    )
                )
            }
        }

        var totalFlare = 0f
        for (f in starShells) {
            if (f.deployed) {
                val rem = (1f - f.age / f.duration).coerceIn(0f, 1f)
                totalFlare += rem * 0.48f
            }
        }

        return BattleSnapshot(
            worldWidth = worldW,
            worldHeight = worldH,
            horizonY = horizonY,
            timeSec = timeSec.toFloat(),
            visualAudioMode = visualAudioMode,
            atmosphereMode = atmosphereMode,
            nightFactor = nightFactor,
            duskFactor = duskFactor,
            stormFactor = stormFactor,
            flareGlow = totalFlare.coerceIn(0f, 0.72f),
            lightningFlash = lightningFlash,
            lightningBoltX = lightningBoltX,
            ships = ArrayList(ships),
            projectiles = ArrayList(projectiles),
            aircraft = ArrayList(aircraft),
            starShells = ArrayList(starShells),
            wreckage = ArrayList(wreckage),
            explosions = ArrayList(explosions),
            waterPlumes = ArrayList(waterPlumes),
            smoke = ArrayList(smoke),
            muzzleFlashes = ArrayList(muzzleFlashes),
            clouds = ArrayList(clouds),
            rain = ArrayList(rain),
            dopplerCues = doppler,
            modeTimerRemainingSec = modeSwitchCountdown.toFloat()
        )
    }

    private fun xNormOf(x: Float): Float = (x / worldW).coerceIn(0f, 1f)

    private fun shipXBounds(side: Side, shipClass: ShipClass, effScale: Float, headingAngle: Float): Pair<Float, Float> {
        val hullHalfX = (shipClass.halfLength * abs(cos(headingAngle)) + 10f * abs(kotlin.math.sin(headingAngle))) * effScale
        val edgePad = maxOf(worldW * 0.06f, hullHalfX + 8f)
        val centerPad = maxOf(worldW * 0.06f, hullHalfX + 8f)
        val rawMin = if (side == Side.LEFT) edgePad else worldW * 0.5f + centerPad
        val rawMax = if (side == Side.LEFT) worldW * 0.5f - centerPad else worldW - edgePad
        return if (rawMin <= rawMax) rawMin to rawMax else {
            val mid = (rawMin + rawMax) * 0.5f
            mid to mid
        }
    }

    private fun stationX(side: Side, slotIndex: Int, shipClass: ShipClass, depthScale: Float): Float {
        val spec = formationSlots[slotIndex % formationSlots.size]
        val raw = if (side == Side.LEFT) worldW * spec.xNormLeft else worldW * (1f - spec.xNormLeft)
        val (minX, maxX) = shipXBounds(side, shipClass, depthScale * shipClass.lengthScale, 1.0f)
        return raw.coerceIn(minX, maxX)
    }

    private fun createHardpoints(shipClass: ShipClass): List<HardpointState> {
        val a = shipClass.armorScale
        return listOf(
            HardpointState(HardpointType.FORE_TURRET, localX = 24f, localY = -10f, hp = 36f * a, maxHp = 36f * a),
            HardpointState(HardpointType.BRIDGE, localX = 3f, localY = -19f, hp = 42f * a, maxHp = 42f * a),
            HardpointState(HardpointType.FUNNEL, localX = -12f, localY = -16f, hp = 30f * a, maxHp = 30f * a),
            HardpointState(HardpointType.AFT_TURRET, localX = -29f, localY = -10f, hp = 34f * a, maxHp = 34f * a)
        )
    }

    private fun createShip(side: Side, slotIndex: Int, shipClass: ShipClass, entering: Boolean): BattleShipState {
        shipWaveCounter += 1
        val spec = formationSlots[slotIndex % formationSlots.size]
        val target = stationX(side, slotIndex, shipClass, spec.depthScale)
        val effHalfW = shipClass.halfLength * spec.depthScale * shipClass.lengthScale
        val startX = when {
            !entering -> target
            side == Side.LEFT -> -effHalfW - 20f
            else -> worldW + effHalfW + 20f
        }
        // Initial fighting ships already hold a tactical 48°-68° broadside angle; reinforcements steam in bow-on then turn!
        val initialBroadside = (0.86f + rng.nextFloat() * 0.34f) * if ((slotIndex + if (side == Side.LEFT) 0 else 1) % 2 == 0) 1f else -1f
        return BattleShipState(
            id = nextEntityId++,
            side = side,
            slotIndex = slotIndex,
            shipClass = shipClass,
            x = startX,
            targetX = target,
            waterlineOffsetY = spec.waterlineOffsetY,
            depthScale = spec.depthScale,
            hp = shipClass.baseHp,
            maxHp = shipClass.baseHp,
            phase = if (entering) ShipPhase.ENTERING else ShipPhase.FIGHTING,
            capsizeSign = if (rng.nextBoolean()) 1f else -1f,
            bobPhase = slotIndex * 1.9f + if (side == Side.LEFT) 0f else 1.2f,
            rollAngle = 0f,
            headingAngle = if (entering) 0f else initialBroadside,
            targetHeading = initialBroadside,
            maneuverTimer = 4.5f + rng.nextFloat() * 4.5f,
            searchlightAngle = -0.35f - slotIndex * 0.12f,
            foreTurretYaw = 1.15f,
            foreTurretElevation = 0.22f,
            aftTurretYaw = 1.55f,
            aftTurretElevation = 0.24f,
            cannonCooldown = rng.nextFloat() * 3.5f + 1.2f + slotIndex * 1.0f,
            rocketCooldown = rng.nextFloat() * 10f + 5.5f + slotIndex * 2.0f,
            mortarCooldown = rng.nextFloat() * 9f + 4.5f + slotIndex * 1.8f,
            torpedoCooldown = rng.nextFloat() * 11f + 6.0f,
            aaCooldown = 1.0f + rng.nextFloat() * 0.9f,
            hardpoints = createHardpoints(shipClass),
            hullNumber = shipWaveCounter
        )
    }

    private fun pickEnemyShip(forSide: Side): BattleShipState? {
        val candidates = ships.filter { it.side != forSide && it.phase != ShipPhase.SINKING }
        if (candidates.isEmpty()) return null
        return candidates[rng.nextInt(candidates.size)]
    }

    private fun seedEnvironment() {
        clouds.clear()
        val skySpan = (horizonY - 24f).coerceAtLeast(40f)
        repeat(12) { i ->
            clouds.add(
                CloudBlock(
                    x = rng.nextFloat() * worldW,
                    y = 8f + rng.nextFloat() * (skySpan * 0.66f),
                    width = 34f + rng.nextFloat() * 52f,
                    height = 8f + rng.nextFloat() * 9f,
                    speed = (1.1f + rng.nextFloat() * 1.8f) * if (i % 2 == 0) 1f else 0.65f,
                    layer = i % 2
                )
            )
        }
        rain.clear()
        repeat(50) {
            rain.add(
                RainStreak(
                    x = rng.nextFloat() * worldW,
                    y = rng.nextFloat() * worldH,
                    speed = 82f + rng.nextFloat() * 38f,
                    length = 5f + rng.nextFloat() * 5f
                )
            )
        }
    }

    private fun stepAtmosphere(dt: Float) {
        modeSwitchCountdown -= dt.toDouble()
        if (modeSwitchCountdown <= 0.0) {
            toggleAtmosphereMode()
        }

        val targetNight: Float
        val targetDusk: Float
        val targetStorm: Float

        if (atmosphereMode == AtmosphereMode.STORMY_NIGHT) {
            targetNight = 1f
            targetDusk = 0f
            targetStorm = 0.95f
        } else {
            dynamicCyclePhase = (dynamicCyclePhase + dt / DYNAMIC_CYCLE_PERIOD_SEC) % 1f
            val wave = (1f - cos(dynamicCyclePhase * 2f * PI.toFloat())) * 0.5f
            targetNight = ((wave - 0.15f) / 0.85f).coerceIn(0f, 1f)
            val duskPeak1 = (1f - abs(dynamicCyclePhase - 0.43f) / 0.11f).coerceIn(0f, 1f)
            val duskPeak2 = (1f - abs(dynamicCyclePhase - 0.91f) / 0.09f).coerceIn(0f, 1f)
            targetDusk = maxOf(duskPeak1, duskPeak2 * 0.75f)
            targetStorm = (0.22f + targetNight * 0.62f).coerceIn(0f, 1f)
        }

        val blend = (dt * 0.9f).coerceAtMost(1f)
        nightFactor += (targetNight - nightFactor) * blend
        duskFactor += (targetDusk - duskFactor) * blend
        stormFactor += (targetStorm - stormFactor) * blend

        lightningFlash = (lightningFlash - dt * 2.2f).coerceAtLeast(0f)
        if (stormFactor > 0.55f) {
            nextLightningCooldown -= dt
            if (nextLightningCooldown <= 0f) {
                lightningFlash = 0.75f + rng.nextFloat() * 0.25f
                lightningBoltX = worldW * (0.14f + rng.nextFloat() * 0.72f)
                nextLightningCooldown = 6.5f + rng.nextFloat() * 9.5f
                pendingEvents.add(BattleEvent.ThunderRumble(0.55f + stormFactor * 0.45f, xNormOf(lightningBoltX)))
            }
        }
    }

    private fun stepShipAt(index: Int, dt: Float) {
        var ship = ships[index]
        val shipWaterY = horizonY + ship.waterlineOffsetY
        val shipDir = if (ship.side == Side.LEFT) 1f else -1f
        val effScale = ship.effectiveScale

        // Sweep night searchlights across the sky or track enemy aircraft overhead
        val desiredBeamAngle = if (ship.phase == ShipPhase.FIGHTING && !ship.isHardpointDestroyed(HardpointType.BRIDGE)) {
            val foePlane = aircraft.firstOrNull { it.owner != ship.side && !it.damaged }
            if (foePlane != null) {
                val dx = (foePlane.x - ship.x) * shipDir
                val dy = foePlane.y - (shipWaterY - 18f * effScale)
                if (dx > 12f) {
                    atan2(dy, dx).coerceIn(-1.15f, -0.05f)
                } else {
                    -0.42f + kotlin.math.sin(timeSec.toFloat() * 0.45f + ship.bobPhase) * 0.34f
                }
            } else {
                -0.36f + kotlin.math.sin(timeSec.toFloat() * 0.38f + ship.bobPhase) * 0.32f
            }
        } else {
            ship.searchlightAngle
        }
        val nextBeamAngle = ship.searchlightAngle + (desiredBeamAngle - ship.searchlightAngle) * (dt * 1.4f).coerceAtMost(1f)
        val nextBobPhase = ship.bobPhase + dt * (0.95f + stormFactor * 0.35f)

        // Smooth shortest-arc rudder turn helper
        fun wrapAngle(a: Float): Float {
            var r = a
            val twoPi = (PI * 2.0).toFloat()
            while (r > PI.toFloat()) r -= twoPi
            while (r < -PI.toFloat()) r += twoPi
            return r
        }

        fun slewAngle(cur: Float, target: Float, maxDelta: Float): Float {
            val diff = wrapAngle(target - cur)
            return when {
                diff > maxDelta -> wrapAngle(cur + maxDelta)
                diff < -maxDelta -> wrapAngle(cur - maxDelta)
                else -> wrapAngle(target)
            }
        }

        val turnRate = when (ship.shipClass.role) {
            ShipRole.BATTLESHIP -> 0.34f
            ShipRole.CRUISER -> 0.48f
            ShipRole.DESTROYER -> 0.68f
            ShipRole.FRIGATE -> 0.62f
        }
        val nextHeading = if (ship.phase == ShipPhase.SINKING) {
            ship.headingAngle
        } else {
            slewAngle(ship.headingAngle, ship.targetHeading, turnRate * dt)
        }
        // Warships bank visibly into rudder turns in addition to sea-swell roll
        val turnBank = (wrapAngle(ship.targetHeading - ship.headingAngle) * 0.85f).coerceIn(-0.65f, 0.65f)
        val nextRollAngle = (
            kotlin.math.sin(nextBobPhase * 0.68f + ship.slotIndex * 0.9f) * (0.55f + stormFactor * 0.30f) + turnBank
            ).coerceIn(-1f, 1f)

        // Smooth, rate-limited turret yaw & elevation (zero snap flipping!)
        // When the hull turns >= 45° broadside, BOTH fore and aft turrets swing smoothly onto the beam!
        val slewRate = when (ship.shipClass.role) {
            ShipRole.BATTLESHIP -> 0.85f
            ShipRole.CRUISER -> 1.15f
            ShipRole.DESTROYER, ShipRole.FRIGATE -> 1.45f
        }
        val elevRate = 0.45f
        fun slew(cur: Float, target: Float, maxDelta: Float): Float {
            val diff = target - cur
            return when {
                diff > maxDelta -> cur + maxDelta
                diff < -maxDelta -> cur - maxDelta
                else -> target
            }
        }

        val foreBrokenNow = ship.isHardpointDestroyed(HardpointType.FORE_TURRET)
        val aftBrokenNow = ship.isHardpointDestroyed(HardpointType.AFT_TURRET)
        val patrolWave = kotlin.math.sin(timeSec.toFloat() * 0.42f + ship.hullNumber * 1.37f)
        // Broadside bearing relative to hull bow: when heading is ~55°..125°, enemy lies squarely on the beam!
        val enemyRelativeYaw = abs(nextHeading).coerceIn(0.18f, PI.toFloat() - 0.18f)
        val desiredForeYaw = when {
            ship.phase == ShipPhase.ENTERING -> 0.14f
            ship.phase == ShipPhase.SINKING || foreBrokenNow -> ship.foreTurretYaw
            ship.cannonCooldown < 3.2f || ship.cannonRecoil > 0.05f ->
                (enemyRelativeYaw + patrolWave * 0.10f).coerceIn(0.12f, 2.35f)
            else ->
                (enemyRelativeYaw * 0.85f + patrolWave * 0.35f).coerceIn(0.14f, 2.10f)
        }
        val desiredForeElev = when {
            ship.phase == ShipPhase.ENTERING -> 0.14f
            ship.phase == ShipPhase.SINKING || foreBrokenNow -> ship.foreTurretElevation
            ship.cannonCooldown < 2.2f || ship.cannonRecoil > 0.15f -> 0.44f + ship.slotIndex * 0.05f
            else -> 0.16f + (patrolWave + 1f) * 0.06f
        }
        val desiredAftYaw = when {
            ship.phase == ShipPhase.ENTERING -> 2.88f
            ship.phase == ShipPhase.SINKING || aftBrokenNow -> ship.aftTurretYaw
            ship.cannonCooldown < 3.6f || ship.cannonRecoil > 0.05f ->
                (enemyRelativeYaw + 0.12f + patrolWave * 0.08f).coerceIn(0.55f, 2.75f)
            ship.mortarCooldown < 2.8f || ship.mortarRecoil > 0.05f ->
                (enemyRelativeYaw + 0.25f).coerceIn(0.85f, 2.50f)
            else ->
                (enemyRelativeYaw * 1.15f + patrolWave * 0.45f).coerceIn(0.90f, 2.90f)
        }
        val desiredAftElev = when {
            ship.phase == ShipPhase.ENTERING -> 0.14f
            ship.phase == ShipPhase.SINKING || aftBrokenNow -> ship.aftTurretElevation
            ship.mortarCooldown < 2.5f || ship.mortarRecoil > 0.10f -> 0.72f
            ship.cannonCooldown < 2.5f || ship.cannonRecoil > 0.10f -> 0.42f
            else -> 0.16f
        }

        ship = ship.copy(
            bobPhase = nextBobPhase,
            rollAngle = nextRollAngle,
            headingAngle = nextHeading,
            searchlightAngle = nextBeamAngle,
            foreTurretYaw = slew(ship.foreTurretYaw, desiredForeYaw, slewRate * dt),
            foreTurretElevation = slew(ship.foreTurretElevation, desiredForeElev, elevRate * dt),
            aftTurretYaw = slew(ship.aftTurretYaw, desiredAftYaw, slewRate * dt),
            aftTurretElevation = slew(ship.aftTurretElevation, desiredAftElev, elevRate * dt),
            cannonRecoil = (ship.cannonRecoil - dt * 2.4f).coerceAtLeast(0f),
            rocketRecoil = (ship.rocketRecoil - dt * 2.8f).coerceAtLeast(0f),
            mortarRecoil = (ship.mortarRecoil - dt * 2.2f).coerceAtLeast(0f)
        )

        when (ship.phase) {
            ShipPhase.ENTERING -> {
                // Slow, stately heavy ship steaming into battle line bow-first, then swinging >=45° into broadside!
                val steamSpeed = when (ship.shipClass.role) {
                    ShipRole.BATTLESHIP -> 9.5f
                    ShipRole.CRUISER -> 12.0f
                    ShipRole.DESTROYER -> 15.0f
                    ShipRole.FRIGATE -> 13.5f
                }
                val distToStation = abs(ship.targetX - ship.x)
                val enteringTargetHeading = if (distToStation < 26f) {
                    // Begin turning rudder hard over into broadside before reaching station!
                    val sign = if (ship.targetHeading >= 0f) 1f else -1f
                    sign * (0.88f + (ship.slotIndex % 2) * 0.22f)
                } else {
                    0f
                }
                val nextX = ship.x + shipDir * steamSpeed * dt
                val arrived = (ship.side == Side.LEFT && nextX >= ship.targetX) ||
                    (ship.side == Side.RIGHT && nextX <= ship.targetX)
                ship = ship.copy(
                    x = if (arrived) ship.targetX else nextX,
                    targetHeading = if (arrived) {
                        val sign = if (ship.targetHeading >= 0f) 1f else -1f
                        sign * (0.90f + rng.nextFloat() * 0.35f)
                    } else {
                        enteringTargetHeading
                    },
                    phase = if (arrived) ShipPhase.FIGHTING else ShipPhase.ENTERING
                )
                if (rng.nextFloat() < dt * 3.5f) {
                    spawnSmoke(ship.x - shipDir * 10f * effScale, shipWaterY - 17f * effScale, -shipDir * 4.5f, -5.5f, 3.0f, dark = false)
                }
            }

            ShipPhase.FIGHTING -> {
                // Active 2D naval combat maneuvering: maintain headway & weave on >=45° broadside tacks!
                val slotSpec = formationSlots[ship.slotIndex % formationSlots.size]
                val combatSpeed = when (ship.shipClass.role) {
                    ShipRole.BATTLESHIP -> 5.2f
                    ShipRole.CRUISER -> 7.0f
                    ShipRole.DESTROYER -> 9.4f
                    ShipRole.FRIGATE -> 8.2f
                }
                val (minX, maxX) = shipXBounds(ship.side, ship.shipClass, effScale, ship.headingAngle)
                val minWaterY = slotSpec.minWaterY
                val maxWaterY = slotSpec.maxWaterY

                val cosH = cos(ship.headingAngle)
                val sinH = kotlin.math.sin(ship.headingAngle)
                val nextX = (ship.x + shipDir * cosH * combatSpeed * dt).coerceIn(minX, maxX)
                val nextWaterY = (ship.waterlineOffsetY + sinH * combatSpeed * 0.36f * dt).coerceIn(minWaterY, maxWaterY)
                val nextDepthScale = (0.70f + nextWaterY * 0.0106f).coerceIn(0.70f, 1.12f)

                var nextManTimer = ship.maneuverTimer - dt
                var nextTargetHeading = ship.targetHeading

                // Start turning early inside a soft buffer, and only issue a new helm order when
                // the current targetHeading is still pointed toward that boundary (prevents wall jitter).
                val turnBufX = ((maxX - minX) * 0.18f).coerceIn(4f, 16f)
                val turnBufY = ((maxWaterY - minWaterY) * 0.22f).coerceIn(1.2f, 2.5f)
                val nearOuterX = (ship.side == Side.LEFT && nextX <= minX + turnBufX) ||
                    (ship.side == Side.RIGHT && nextX >= maxX - turnBufX)
                val nearInnerX = (ship.side == Side.LEFT && nextX >= maxX - turnBufX) ||
                    (ship.side == Side.RIGHT && nextX <= minX + turnBufX)
                val nearTopY = nextWaterY <= minWaterY + turnBufY
                val nearBotY = nextWaterY >= maxWaterY - turnBufY

                val targetCos = cos(ship.targetHeading)
                val targetSin = kotlin.math.sin(ship.targetHeading)
                val needTurnFromOuter = nearOuterX && targetCos <= 0.18f
                val needTurnFromInner = nearInnerX && targetCos >= -0.18f
                val needTurnFromTop = nearTopY && targetSin <= 0.18f
                val needTurnFromBot = nearBotY && targetSin >= -0.18f

                if (needTurnFromOuter || needTurnFromInner || needTurnFromTop || needTurnFromBot || nextManTimer <= 0f) {
                    // Choose a fresh oblique broadside angle (48°-72° closing OR 108°-132° kiting)
                    val wantClosing = when {
                        nearOuterX -> true
                        nearInnerX -> false
                        else -> rng.nextFloat() < 0.55f
                    }
                    val wantTowardCamera = when {
                        nearTopY -> true
                        nearBotY -> false
                        else -> if (ship.targetHeading >= 0f) rng.nextFloat() < 0.35f else rng.nextFloat() < 0.65f
                    }
                    val absAngle = if (wantClosing) {
                        0.84f + rng.nextFloat() * 0.42f // 48° .. 72° oblique bow broadside
                    } else {
                        1.88f + rng.nextFloat() * 0.42f // 108° .. 132° oblique stern broadside (crossing/kiting)
                    }
                    nextTargetHeading = if (wantTowardCamera) absAngle else -absAngle
                    nextManTimer = 5.0f + rng.nextFloat() * 5.0f
                }

                ship = ship.copy(
                    x = nextX,
                    waterlineOffsetY = nextWaterY,
                    depthScale = nextDepthScale,
                    targetHeading = nextTargetHeading,
                    maneuverTimer = nextManTimer
                )

                val funnelBroken = ship.isHardpointDestroyed(HardpointType.FUNNEL)
                if (rng.nextFloat() < dt * (if (funnelBroken) 4.5f else 1.8f)) {
                    val windX = -3.5f - stormFactor * 5f
                    val funnelLocalX = -12.5f * effScale
                    spawnSmoke(
                        ship.x + funnelLocalX * shipDir * cosH,
                        (horizonY + nextWaterY) + funnelLocalX * sinH * BATTLE_CAMERA_TILT - (if (funnelBroken) 12f else 19f) * effScale,
                        windX,
                        -5.5f - rng.nextFloat() * 2.5f,
                        if (funnelBroken) 4.2f else 3.0f,
                        dark = funnelBroken
                    )
                }

                for (hp in ship.hardpoints) {
                    if (hp.destroyed && rng.nextFloat() < dt * 2.8f) {
                        val hx = hp.localX * effScale
                        spawnSmoke(
                            ship.x + hx * shipDir * cosH,
                            (horizonY + nextWaterY) + hx * sinH * BATTLE_CAMERA_TILT + hp.localY * effScale - 1f,
                            -3.5f - stormFactor * 5f,
                            -6.5f - rng.nextFloat() * 4f,
                            3.6f,
                            dark = true
                        )
                    }
                }
                for (fire in ship.fires) {
                    if (rng.nextFloat() < dt * 2.4f) {
                        val fx = fire.offsetX * effScale
                        spawnSmoke(
                            ship.x + fx * shipDir * cosH,
                            (horizonY + nextWaterY) + fx * sinH * BATTLE_CAMERA_TILT + fire.offsetY * effScale - 2f,
                            -3f - stormFactor * 4.5f,
                            -6.5f - rng.nextFloat() * 3.5f,
                            3.2f,
                            dark = true
                        )
                    }
                }

                val targetEnemy = pickEnemyShip(ship.side)
                if (targetEnemy != null) {
                    val foreOut = ship.isHardpointDestroyed(HardpointType.FORE_TURRET)
                    val aftOut = ship.isHardpointDestroyed(HardpointType.AFT_TURRET)
                    val bridgeOut = ship.isHardpointDestroyed(HardpointType.BRIDGE)
                    val funnelOut = ship.isHardpointDestroyed(HardpointType.FUNNEL)
                    val reloadPenalty = if (bridgeOut) 1.38f else 1f

                    var cCd = ship.cannonCooldown - dt
                    var rCd = ship.rocketCooldown - dt
                    var mCd = ship.mortarCooldown - dt
                    var tCd = ship.torpedoCooldown - dt
                    var aCd = ship.aaCooldown - dt

                    // Main battery broadside (AP for Battleships, HE for Cruisers/Destroyers/Frigates)
                    if (cCd <= 0f && !(foreOut && aftOut)) {
                        fireMainBattery(ship, targetEnemy, foreOut, aftOut)
                        ship = ship.copy(cannonRecoil = 1f)
                        val baseReload = when (ship.shipClass.role) {
                            ShipRole.BATTLESHIP -> 6.4f + rng.nextFloat() * 3.8f
                            ShipRole.CRUISER -> 5.4f + rng.nextFloat() * 3.2f
                            ShipRole.DESTROYER -> 4.6f + rng.nextFloat() * 2.8f
                            ShipRole.FRIGATE -> 5.8f + rng.nextFloat() * 3.4f
                        }
                        cCd = baseReload * reloadPenalty
                    }

                    // Surface Torpedoes launched by Destroyers & Heavy Cruisers
                    if (tCd <= 0f && !funnelOut &&
                        (ship.shipClass.role == ShipRole.DESTROYER || ship.shipClass.role == ShipRole.CRUISER)
                    ) {
                        launchSurfaceTorpedo(ship, targetEnemy)
                        tCd = (14.5f + rng.nextFloat() * 9.0f) * reloadPenalty
                    }

                    // Naval Rocket Barrages (Battleships, Cruisers, Corvettes)
                    if (rCd <= 0f && !funnelOut && ship.shipClass != ShipClass.FRIGATE) {
                        fireRocketBarrage(ship, targetEnemy)
                        ship = ship.copy(rocketRecoil = 1f)
                        rCd = (14.0f + rng.nextFloat() * 8.5f) * reloadPenalty
                    }

                    // High-Arc Heavy Mortars / Hedgehog (Battleships & Frigates)
                    if (mCd <= 0f && !aftOut &&
                        (ship.shipClass.role == ShipRole.BATTLESHIP || ship.shipClass.role == ShipRole.FRIGATE)
                    ) {
                        fireMortarLob(ship, targetEnemy)
                        ship = ship.copy(mortarRecoil = 1f)
                        mCd = (11.5f + rng.nextFloat() * 7.5f) * reloadPenalty
                    }

                    // Anti-Aircraft Flak bursts
                    if (aCd <= 0f && !bridgeOut) {
                        val threat = aircraft.firstOrNull { it.owner != ship.side && !it.damaged }
                        if (threat != null) {
                            fireAaFlak(ship, threat)
                            aCd = 1.45f + rng.nextFloat() * 1.15f
                        }
                    }

                    ship = ship.copy(
                        cannonCooldown = cCd,
                        rocketCooldown = rCd,
                        mortarCooldown = mCd,
                        torpedoCooldown = tCd,
                        aaCooldown = aCd
                    )
                }
            }

            ShipPhase.SINKING -> {
                // Slow, dramatic WW2 capital ship capsize (~10.5 seconds) with magazine blast & wreckage
                val nextSink = ship.sinkProgress + dt * 0.095f
                var blastCd = ship.sinkBlastTimer - dt
                var magDetonated = ship.magazineDetonated

                // Catastrophic mid-sink magazine detonation on capital ships & cruisers
                if (!magDetonated && nextSink >= 0.34f) {
                    magDetonated = true
                    val mx = ship.x + shipDir * (8f * effScale)
                    val my = shipWaterY - 8f * effScale
                    explosions.add(
                        ExplosionBurst(
                            x = mx,
                            y = my,
                            age = 0f,
                            duration = 1.45f,
                            maxRadius = 28f * effScale,
                            isMagazineBlast = true
                        )
                    )
                    waterPlumes.add(WaterPlume(mx - 12f * effScale, shipWaterY + 1f, 0f, 1.25f, 30f * effScale))
                    waterPlumes.add(WaterPlume(mx + 12f * effScale, shipWaterY + 1f, 0f, 1.20f, 26f * effScale))
                    repeat(8) {
                        spawnSmoke(
                            mx + (rng.nextFloat() - 0.5f) * 16f,
                            my - 3f,
                            (rng.nextFloat() - 0.5f) * 16f,
                            -14f - rng.nextFloat() * 10f,
                            5.2f,
                            dark = true
                        )
                    }
                    spawnWreckageField(ship.x, shipWaterY, ship.halfWidth, count = 4)
                    pendingEvents.add(BattleEvent.MagazineDetonation(xNormOf(mx)))
                }

                if (blastCd <= 0f && nextSink < 0.88f) {
                    val bx = ship.x + (rng.nextFloat() * 2f - 1f) * (ship.halfWidth * 0.72f)
                    val by = shipWaterY - 3f * effScale + nextSink * 5f
                    val isFinal = nextSink > 0.65f
                    val radius = (if (isFinal) 19f else 13f) * effScale
                    explosions.add(ExplosionBurst(bx, by, 0f, if (isFinal) 1.05f else 0.75f, radius))
                    repeat(4) {
                        spawnSmoke(bx, by - 2f, (rng.nextFloat() - 0.5f) * 10f, -10f - rng.nextFloat() * 7f, 4.2f, dark = true)
                    }
                    pendingEvents.add(BattleEvent.ShipSinkingBlast(finalBlast = isFinal, xNorm = xNormOf(bx)))
                    blastCd = 1.25f + rng.nextFloat() * 0.65f
                }

                if (nextSink >= 1.08f) {
                    spawnWreckageField(ship.x, shipWaterY, ship.halfWidth, count = 3)
                    val pool = formationSlots[ship.slotIndex % formationSlots.size].classesFor(ship.side)
                    val activeSameSide = ships.filter { it.side == ship.side && it.id != ship.id }.map { it.shipClass }.toSet()
                    val choices = pool.filter { it != ship.shipClass && it !in activeSameSide }
                        .ifEmpty { pool.filter { it != ship.shipClass } }
                        .ifEmpty { pool }
                    val nextClass = choices[rng.nextInt(choices.size)]
                    ship = createShip(ship.side, ship.slotIndex, nextClass, entering = true)
                } else {
                    ship = ship.copy(
                        sinkProgress = nextSink,
                        sinkBlastTimer = blastCd,
                        magazineDetonated = magDetonated
                    )
                }
            }
        }

        ships[index] = ship
    }

    private fun fireMainBattery(shooter: BattleShipState, target: BattleShipState, foreOut: Boolean, aftOut: Boolean) {
        val dir = if (shooter.side == Side.LEFT) 1f else -1f
        val effScale = shooter.effectiveScale
        val shooterWaterY = horizonY + shooter.waterlineOffsetY
        val targetWaterY = horizonY + target.waterlineOffsetY

        val isHeavyBattleship = shooter.shipClass.role == ShipRole.BATTLESHIP
        val munitionKind = if (isHeavyBattleship || rng.nextFloat() < 0.45f) {
            MunitionKind.AP_SHELL
        } else {
            MunitionKind.HE_SALVO
        }

        val turretOffsets = ArrayList<Float>(2)
        if (!foreOut) turretOffsets.add(26f)
        if (!aftOut && shooter.shipClass != ShipClass.CORVETTE) turretOffsets.add(-26f)
        if (turretOffsets.isEmpty()) return

        pendingEvents.add(BattleEvent.CannonFired(shooter.side, heavy = isHeavyBattleship, xNorm = xNormOf(shooter.x)))
        val shellsPerTurret = if (isHeavyBattleship) 2 else 1

        val cosH = cos(shooter.headingAngle)
        val sinH = kotlin.math.sin(shooter.headingAngle)
        for (tOff in turretOffsets) {
            val muzzleX = shooter.x + tOff * dir * cosH * effScale
            val muzzleY = shooterWaterY - 12f * effScale + tOff * sinH * BATTLE_CAMERA_TILT * effScale
            muzzleFlashes.add(MuzzleFlash(muzzleX, muzzleY, dir, 0f, 0.28f, (if (isHeavyBattleship) 8.5f else 5.5f) * effScale))

            repeat(shellsPerTurret) { i ->
                val aimX = target.x + (rng.nextFloat() * 2f - 1f) * (target.halfWidth * 1.15f)
                val dx = aimX - muzzleX
                val dy = (targetWaterY - 5f * target.effectiveScale) - muzzleY
                // Slow, stately long-range naval ballistic arc (2.5s - 3.6s flight)
                val flightTime = (if (isHeavyBattleship) 2.75f else 2.25f) + rng.nextFloat() * 0.75f + i * 0.14f
                val gravity = if (isHeavyBattleship) 28f else 32f
                val vx = dx / flightTime
                val vy = (dy - 0.5f * gravity * flightTime * flightTime) / flightTime - rng.nextFloat() * 2.5f
                projectiles.add(
                    Projectile(
                        id = nextEntityId++,
                        kind = munitionKind,
                        owner = shooter.side,
                        x = muzzleX + dir * (i * 2.5f),
                        y = muzzleY - i * 1.2f,
                        vx = vx,
                        vy = vy,
                        gravity = gravity,
                        targetWaterlineY = targetWaterY
                    )
                )
            }
        }
    }

    private fun launchSurfaceTorpedo(shooter: BattleShipState, target: BattleShipState) {
        val dir = if (shooter.side == Side.LEFT) 1f else -1f
        val effScale = shooter.effectiveScale
        val launchX = shooter.x + dir * (10f * effScale)
        val laneY = horizonY + target.waterlineOffsetY
        val speedX = (27f + rng.nextFloat() * 8f) * dir

        pendingEvents.add(BattleEvent.TorpedoLaunched(shooter.side, xNormOf(launchX)))
        waterPlumes.add(WaterPlume(launchX, horizonY + shooter.waterlineOffsetY + 1f, 0f, 0.65f, 8f))

        projectiles.add(
            Projectile(
                id = nextEntityId++,
                kind = MunitionKind.TORPEDO,
                owner = shooter.side,
                x = launchX,
                y = horizonY + shooter.waterlineOffsetY + 0.5f,
                vx = speedX,
                vy = (laneY - (horizonY + shooter.waterlineOffsetY)) / 6.5f,
                gravity = 0f,
                maxAge = 16f,
                targetWaterlineY = laneY
            )
        )
    }

    private fun fireRocketBarrage(shooter: BattleShipState, target: BattleShipState) {
        val dir = if (shooter.side == Side.LEFT) 1f else -1f
        val effScale = shooter.effectiveScale
        val shooterWaterY = horizonY + shooter.waterlineOffsetY
        val targetWaterY = horizonY + target.waterlineOffsetY
        val launchX = shooter.x + dir * (8f * effScale)
        val launchY = shooterWaterY - 12f * effScale
        val count = 2 + rng.nextInt(2)

        muzzleFlashes.add(MuzzleFlash(launchX, launchY, dir, 0f, 0.28f, 6.5f * effScale))
        pendingEvents.add(BattleEvent.RocketLaunched(shooter.side, xNormOf(launchX)))

        repeat(count) { i ->
            val aimX = target.x + (rng.nextFloat() * 2f - 1f) * (target.halfWidth * 1.25f)
            val dx = aimX - launchX
            val dy = (targetWaterY - 4f * target.effectiveScale) - launchY
            // Slower, dramatic visible rocket streak across the ocean
            val speedX = (78f + rng.nextFloat() * 20f) * dir
            val flightTime = (abs(dx) / abs(speedX)).coerceIn(1.6f, 3.8f)
            val gravity = 9f
            val vy = (dy - 0.5f * gravity * flightTime * flightTime) / flightTime + ((i - 1f) * 2.2f)
            projectiles.add(
                Projectile(
                    id = nextEntityId++,
                    kind = MunitionKind.ROCKET,
                    owner = shooter.side,
                    x = launchX - dir * (i * 4f),
                    y = launchY - i * 1.5f,
                    vx = speedX,
                    vy = vy,
                    gravity = gravity,
                    targetWaterlineY = targetWaterY
                )
            )
        }
    }

    private fun fireMortarLob(shooter: BattleShipState, target: BattleShipState) {
        val dir = if (shooter.side == Side.LEFT) 1f else -1f
        val effScale = shooter.effectiveScale
        val shooterWaterY = horizonY + shooter.waterlineOffsetY
        val targetWaterY = horizonY + target.waterlineOffsetY
        val launchX = shooter.x - dir * (14f * effScale)
        val launchY = shooterWaterY - 12f * effScale

        muzzleFlashes.add(MuzzleFlash(launchX, launchY - 2f, dir * 0.35f, 0f, 0.28f, 6.5f * effScale))
        pendingEvents.add(BattleEvent.MortarFired(shooter.side, xNormOf(launchX)))

        val aimX = target.x + (rng.nextFloat() * 2f - 1f) * (target.halfWidth * 1.1f)
        val dx = aimX - launchX
        val dy = (targetWaterY - 4f * target.effectiveScale) - launchY
        // High towering slow naval mortar parabola (4.2s - 5.1s hang time!)
        val flightTime = 4.2f + rng.nextFloat() * 0.9f
        val gravity = 34f
        val vx = dx / flightTime
        val vy = (dy - 0.5f * gravity * flightTime * flightTime) / flightTime
        projectiles.add(
            Projectile(
                id = nextEntityId++,
                kind = MunitionKind.MORTAR,
                owner = shooter.side,
                x = launchX,
                y = launchY,
                vx = vx,
                vy = vy,
                gravity = gravity,
                targetWaterlineY = targetWaterY
            )
        )
    }

    private fun fireAaFlak(shooter: BattleShipState, targetPlane: Aircraft) {
        val launchX = shooter.x
        val launchY = horizonY + shooter.waterlineOffsetY - 14f * shooter.effectiveScale
        val leadX = targetPlane.x + targetPlane.vx * 0.85f + (rng.nextFloat() - 0.5f) * 24f
        val leadY = targetPlane.y + (rng.nextFloat() - 0.5f) * 16f
        val dx = leadX - launchX
        val dy = leadY - launchY
        val dist = sqrt(dx * dx + dy * dy).coerceAtLeast(12f)
        val speed = 115f
        projectiles.add(
            Projectile(
                id = nextEntityId++,
                kind = MunitionKind.AA_FLAK,
                owner = shooter.side,
                x = launchX,
                y = launchY,
                vx = (dx / dist) * speed,
                vy = (dy / dist) * speed,
                gravity = 3f,
                maxAge = (dist / speed).coerceIn(0.4f, 2.2f),
                targetAltitudeY = leadY,
                targetWaterlineY = horizonY
            )
        )
        pendingEvents.add(BattleEvent.AaFired(shooter.side, xNormOf(launchX)))
    }

    private fun stepAircraft(dt: Float) {
        aircraftSpawnCooldown -= dt
        if (aircraftSpawnCooldown <= 0f && aircraft.size < 6) {
            val side = if (rng.nextBoolean()) Side.LEFT else Side.RIGHT
            val dir = if (side == Side.LEFT) 1f else -1f
            val roll = rng.nextFloat()
            val kind = when {
                roll < 0.36f -> AircraftKind.FIGHTER
                roll < 0.64f -> AircraftKind.DIVE_BOMBER
                roll < 0.84f -> AircraftKind.TORPEDO_BOMBER
                else -> AircraftKind.HEAVY_BOMBER
            }
            val baseY = when (kind) {
                AircraftKind.HEAVY_BOMBER -> (horizonY * (0.12f + rng.nextFloat() * 0.12f)).coerceAtLeast(18f)
                AircraftKind.DIVE_BOMBER -> (horizonY * (0.16f + rng.nextFloat() * 0.16f)).coerceAtLeast(22f)
                AircraftKind.FIGHTER -> (horizonY * (0.20f + rng.nextFloat() * 0.28f)).coerceAtLeast(24f)
                AircraftKind.TORPEDO_BOMBER -> (horizonY * (0.48f + rng.nextFloat() * 0.14f)).coerceAtLeast(48f)
            }
            val speed = when (kind) {
                AircraftKind.FIGHTER -> 36f
                AircraftKind.DIVE_BOMBER -> 28f
                AircraftKind.TORPEDO_BOMBER -> 25f
                AircraftKind.HEAVY_BOMBER -> 19f
            }
            val payload = when (kind) {
                AircraftKind.DIVE_BOMBER -> 1
                AircraftKind.TORPEDO_BOMBER -> 1
                AircraftKind.HEAVY_BOMBER -> 3
                AircraftKind.FIGHTER -> 0
            }
            val mission = when (kind) {
                AircraftKind.FIGHTER -> AircraftMission.PATROL
                AircraftKind.DIVE_BOMBER -> AircraftMission.PATROL
                AircraftKind.TORPEDO_BOMBER -> AircraftMission.TORPEDO_RUN
                AircraftKind.HEAVY_BOMBER -> AircraftMission.BOMBING_RUN
            }
            val formationCount = if (kind == AircraftKind.FIGHTER) (1 + rng.nextInt(2)) else 1
            repeat(formationCount) { idx ->
                aircraft.add(
                    Aircraft(
                        id = nextEntityId++,
                        kind = kind,
                        owner = side,
                        x = if (side == Side.LEFT) -20f - idx * 22f else worldW + 20f + idx * 22f,
                        y = baseY + idx * 10f,
                        vx = dir * speed,
                        vy = 0f,
                        cruiseY = baseY + idx * 10f,
                        mission = mission,
                        payloadRemaining = payload
                    )
                )
            }
            aircraftSpawnCooldown = 5.5f + rng.nextFloat() * 5.0f
        }

        val iter = aircraft.listIterator()
        while (iter.hasNext()) {
            var plane = iter.next()
            var vx = plane.vx
            var vy = plane.vy
            var mission = plane.mission
            var payloadLeft = plane.payloadRemaining
            var payloadCd = (plane.payloadCooldown - dt).coerceAtLeast(0f)
            var gunCd = (plane.gunCooldown - dt).coerceAtLeast(0f)

            if (plane.damaged) {
                vy += 20f * dt
                val sTimer = plane.smokeTimer - dt
                if (sTimer <= 0f) {
                    spawnSmoke(plane.x, plane.y, -vx * 0.14f, -3.5f, 2.8f, dark = true)
                    plane = plane.copy(smokeTimer = 0.10f)
                } else {
                    plane = plane.copy(smokeTimer = sTimer)
                }
            } else {
                when (plane.kind) {
                    AircraftKind.FIGHTER -> {
                        // Actively hunt and dogfight opposing planes in the sky!
                        val foe = aircraft.firstOrNull { it.owner != plane.owner && !it.damaged }
                        if (foe != null) {
                            mission = AircraftMission.DOGFIGHT
                            val dy = foe.y - plane.y
                            vy += (dy.coerceIn(-24f, 24f) - vy) * (dt * 2.2f)
                            val dir = if (vx >= 0f) 1f else -1f
                            val ahead = (foe.x - plane.x) * dir
                            if (ahead in 14f..135f && abs(dy) < 24f && gunCd <= 0f) {
                                // Fire machine gun tracer burst at enemy aircraft!
                                val dist = sqrt(ahead * ahead + dy * dy).coerceAtLeast(10f)
                                val bulletSpeed = 145f
                                projectiles.add(
                                    Projectile(
                                        id = nextEntityId++,
                                        kind = MunitionKind.AIR_TRACER,
                                        owner = plane.owner,
                                        x = plane.x + dir * 7f,
                                        y = plane.y,
                                        vx = dir * (ahead / dist) * bulletSpeed,
                                        vy = (dy / dist) * bulletSpeed,
                                        gravity = 2f,
                                        maxAge = 1.25f,
                                        targetWaterlineY = horizonY
                                    )
                                )
                                pendingEvents.add(BattleEvent.AaFired(plane.owner, xNormOf(plane.x)))
                                gunCd = 0.28f + rng.nextFloat() * 0.22f
                            }
                        } else {
                            mission = AircraftMission.PATROL
                            vy += ((plane.cruiseY - plane.y).coerceIn(-12f, 12f) - vy) * (dt * 1.5f)
                        }
                    }

                    AircraftKind.DIVE_BOMBER -> {
                        val dir = if (vx >= 0f) 1f else -1f
                        val targetShip = ships.firstOrNull { it.side != plane.owner && it.phase == ShipPhase.FIGHTING }
                        when (mission) {
                            AircraftMission.PATROL -> {
                                if (payloadLeft > 0 && targetShip != null) {
                                    val leadDist = (targetShip.x - plane.x) * dir
                                    if (leadDist in 34f..78f) {
                                        mission = AircraftMission.DIVING
                                    }
                                }
                            }
                            AircraftMission.DIVING -> {
                                // Pitch into a dramatic 40-degree dive toward enemy warship!
                                vy += (28f - vy) * (dt * 3.0f)
                                if (payloadLeft > 0 && targetShip != null &&
                                    (plane.y >= horizonY * 0.56f || abs(plane.x - targetShip.x) < 26f)
                                ) {
                                    // Drop actual iron gravity bomb mid-dive!
                                    projectiles.add(
                                        Projectile(
                                            id = nextEntityId++,
                                            kind = MunitionKind.BOMB,
                                            owner = plane.owner,
                                            x = plane.x,
                                            y = plane.y + 4f,
                                            vx = vx * 0.72f,
                                            vy = vy + 10f,
                                            gravity = 32f,
                                            targetWaterlineY = horizonY + targetShip.waterlineOffsetY
                                        )
                                    )
                                    payloadLeft -= 1
                                    mission = AircraftMission.PULLING_UP
                                } else if (plane.y >= horizonY - 22f) {
                                    mission = AircraftMission.PULLING_UP
                                }
                            }
                            AircraftMission.PULLING_UP -> {
                                vy += (-18f - vy) * (dt * 2.4f)
                                if (plane.y <= plane.cruiseY + 6f) {
                                    vy *= 0.6f
                                    mission = AircraftMission.PATROL
                                }
                            }
                            else -> Unit
                        }
                    }

                    AircraftKind.TORPEDO_BOMBER -> {
                        val dir = if (vx >= 0f) 1f else -1f
                        val targetShip = ships.firstOrNull { it.side != plane.owner && it.phase == ShipPhase.FIGHTING }
                        val lowRunY = horizonY - 14f
                        if (payloadLeft > 0) {
                            // Descend low over the wave tops for torpedo drop
                            vy += ((lowRunY - plane.y).coerceIn(-16f, 16f) - vy) * (dt * 1.8f)
                            if (targetShip != null && abs(plane.y - lowRunY) < 8f) {
                                val distToTarget = (targetShip.x - plane.x) * dir
                                if (distToTarget in 75f..150f) {
                                    // Release aerial torpedo onto water surface!
                                    val targetLaneY = horizonY + targetShip.waterlineOffsetY
                                    projectiles.add(
                                        Projectile(
                                            id = nextEntityId++,
                                            kind = MunitionKind.TORPEDO,
                                            owner = plane.owner,
                                            x = plane.x + dir * 4f,
                                            y = plane.y + 4f,
                                            vx = dir * 32f,
                                            vy = 14f, // Drops cleanly to water then skims surface
                                            gravity = 26f,
                                            maxAge = 16f,
                                            targetWaterlineY = targetLaneY
                                        )
                                    )
                                    pendingEvents.add(BattleEvent.TorpedoLaunched(plane.owner, xNormOf(plane.x)))
                                    payloadLeft -= 1
                                    mission = AircraftMission.PULLING_UP
                                }
                            }
                        } else {
                            // Climb safely away after torpedo release
                            vy += (-14f - vy) * (dt * 1.6f)
                        }
                    }

                    AircraftKind.HEAVY_BOMBER -> {
                        // High-altitude level carpet-bombing stick of 3 bombs over enemy fleet!
                        val targetShip = ships.firstOrNull { it.side != plane.owner && it.phase == ShipPhase.FIGHTING }
                        if (payloadLeft > 0 && payloadCd <= 0f && targetShip != null && abs(plane.x - targetShip.x) < 48f) {
                            projectiles.add(
                                Projectile(
                                    id = nextEntityId++,
                                    kind = MunitionKind.BOMB,
                                    owner = plane.owner,
                                    x = plane.x,
                                    y = plane.y + 4f,
                                    vx = vx * 0.80f,
                                    vy = 4f,
                                    gravity = 26f,
                                    targetWaterlineY = horizonY + targetShip.waterlineOffsetY
                                )
                            )
                            payloadLeft -= 1
                            payloadCd = 0.55f
                        }
                    }
                }
            }

            val nx = plane.x + vx * dt
            val ny = (plane.y + vy * dt).coerceAtLeast(10f)
            val pitch = atan2(vy, abs(vx).coerceAtLeast(1f)).coerceIn(-0.65f, 0.75f)

            if (ny >= horizonY + 6f) {
                explosions.add(ExplosionBurst(nx, horizonY + 4f, 0f, 0.72f, 14f))
                waterPlumes.add(WaterPlume(nx, horizonY + 6f, 0f, 0.85f, 20f))
                pendingEvents.add(BattleEvent.ImpactExplosion(0.75f, false, (nx / worldW).coerceIn(0f, 1f)))
                iter.remove()
            } else if (nx < -52f || nx > worldW + 52f) {
                iter.remove()
            } else {
                iter.set(
                    plane.copy(
                        x = nx,
                        y = ny,
                        vx = vx,
                        vy = vy,
                        pitchAngle = pitch,
                        mission = mission,
                        propPhase = plane.propPhase + dt * 20f,
                        payloadRemaining = payloadLeft,
                        payloadCooldown = payloadCd,
                        gunCooldown = gunCd
                    )
                )
            }
        }
    }

    private fun stepProjectiles(dt: Float) {
        val iter = projectiles.listIterator()
        while (iter.hasNext()) {
            var p = iter.next()
            val nAge = p.age + dt
            var nVy = p.vy + p.gravity * dt
            val nX = p.x + p.vx * dt
            var nY = p.y + nVy * dt

            // Rocket exhaust smoke trail
            if (p.kind == MunitionKind.ROCKET && rng.nextFloat() < dt * 14f) {
                spawnSmoke(p.x, p.y, -p.vx * 0.08f, -2.5f, 2.2f, dark = false)
            }

            // Surface Torpedo: once it touches water, lock onto ocean surface and leave bubble wake!
            if (p.kind == MunitionKind.TORPEDO) {
                val laneY = if (p.targetWaterlineY > 0f) p.targetWaterlineY else horizonY + 8f
                if (nY >= laneY - 0.5f && p.gravity > 0f) {
                    // Aerial torpedo just splashed in!
                    waterPlumes.add(WaterPlume(nX, laneY, 0f, 0.55f, 9f))
                    pendingEvents.add(BattleEvent.WaterSplash(0.45f, xNormOf(nX)))
                    p = p.copy(gravity = 0f, vy = 0f)
                    nY = laneY
                    nVy = 0f
                } else if (p.gravity == 0f) {
                    // Gently track toward target depth lane along ocean surface
                    val dy = laneY - nY
                    nVy = dy.coerceIn(-4f, 4f)
                    if (rng.nextFloat() < dt * 10f) {
                        spawnSmoke(nX, nY + 0.5f, -p.vx * 0.12f, -0.5f, 1.4f, dark = false)
                    }
                }
            }

            when (p.kind) {
                MunitionKind.AA_FLAK -> {
                    if (nAge >= p.maxAge || nY <= p.targetAltitudeY) {
                        explosions.add(ExplosionBurst(nX, nY, 0f, 0.52f, 8.5f, isFlak = true))
                        for (i in aircraft.indices) {
                            val a = aircraft[i]
                            if (a.owner != p.owner && !a.damaged) {
                                val dx = a.x - nX
                                val dy = a.y - nY
                                if (dx * dx + dy * dy < 220f && rng.nextFloat() < 0.34f) {
                                    aircraft[i] = a.copy(damaged = true)
                                }
                            }
                        }
                        iter.remove()
                        continue
                    }
                }

                MunitionKind.AIR_TRACER -> {
                    // Check dogfight hit against opposing aircraft
                    var hitPlane = false
                    for (i in aircraft.indices) {
                        val a = aircraft[i]
                        if (a.owner != p.owner && !a.damaged) {
                            val dx = a.x - nX
                            val dy = a.y - nY
                            if (dx * dx + dy * dy < 95f) {
                                val nextHp = a.hp - 36f
                                aircraft[i] = if (nextHp <= 0f) a.copy(hp = 0f, damaged = true) else a.copy(hp = nextHp)
                                explosions.add(ExplosionBurst(nX, nY, 0f, 0.32f, 5.5f))
                                hitPlane = true
                                break
                            }
                        }
                    }
                    if (hitPlane || nY >= horizonY) {
                        iter.remove()
                        continue
                    }
                }

                else -> {
                    val splashLineY = if (p.targetWaterlineY > 0f) p.targetWaterlineY else horizonY
                    var hitIndex = -1
                    for (i in ships.indices) {
                        val s = ships[i]
                        if (s.side == p.owner || s.phase == ShipPhase.SINKING) continue
                        val shipWaterY = horizonY + s.waterlineOffsetY
                        val yHitOk = if (p.kind == MunitionKind.TORPEDO) {
                            abs(shipWaterY - nY) <= 5f
                        } else {
                            abs(shipWaterY - splashLineY) <= 6f &&
                                nY >= shipWaterY - 19f * s.effectiveScale &&
                                nY <= shipWaterY + 3f
                        }
                        if (yHitOk && abs(nX - s.x) <= s.halfWidth * 0.88f) {
                            hitIndex = i
                            break
                        }
                    }

                    if (hitIndex >= 0) {
                        val targetShip = ships[hitIndex]
                        val hullDmg = when (p.kind) {
                            MunitionKind.TORPEDO -> 28f
                            MunitionKind.MORTAR -> 22f
                            MunitionKind.BOMB -> 21f
                            MunitionKind.AP_SHELL -> 17f
                            MunitionKind.HE_SALVO -> 11f
                            MunitionKind.ROCKET -> 9f
                            MunitionKind.AA_FLAK, MunitionKind.AIR_TRACER -> 0f
                        }
                        val hardpointMult = when (p.kind) {
                            MunitionKind.AP_SHELL -> 1.45f
                            MunitionKind.BOMB, MunitionKind.MORTAR -> 1.35f
                            MunitionKind.TORPEDO -> 0.55f // Waterline hull flooding
                            else -> 1.0f
                        }
                        val fireChance = when (p.kind) {
                            MunitionKind.HE_SALVO -> 0.80f
                            MunitionKind.BOMB, MunitionKind.ROCKET -> 0.55f
                            else -> 0.30f
                        }
                        applyShipDamage(hitIndex, hullDmg, hardpointMult, fireChance, nX, nY)

                        val isTorpedo = p.kind == MunitionKind.TORPEDO
                        val radius = (when (p.kind) {
                            MunitionKind.TORPEDO -> 18f
                            MunitionKind.MORTAR, MunitionKind.BOMB -> 16f
                            MunitionKind.AP_SHELL -> 13f
                            else -> 10.5f
                        }) * targetShip.effectiveScale
                        explosions.add(ExplosionBurst(nX, nY - 2f, 0f, 0.72f, radius, isWaterHit = isTorpedo))
                        if (isTorpedo) {
                            waterPlumes.add(WaterPlume(nX, horizonY + targetShip.waterlineOffsetY + 1f, 0f, 1.05f, 28f))
                        }
                        repeat(3) {
                            spawnSmoke(nX, nY - 2f, (rng.nextFloat() - 0.5f) * 10f, -9f - rng.nextFloat() * 6f, 3.6f, dark = true)
                        }
                        val intensity = (hullDmg / 24f).coerceIn(0.45f, 1f)
                        pendingEvents.add(BattleEvent.ImpactExplosion(intensity, true, xNormOf(nX)))
                        iter.remove()
                        continue
                    }

                    if (p.kind != MunitionKind.TORPEDO && nY >= splashLineY + 1f) {
                        val isHeavy = p.kind == MunitionKind.MORTAR || p.kind == MunitionKind.BOMB || p.kind == MunitionKind.AP_SHELL
                        waterPlumes.add(WaterPlume(nX, splashLineY + 1f, 0f, if (isHeavy) 1.05f else 0.78f, if (isHeavy) 23f else 14f))
                        explosions.add(ExplosionBurst(nX, splashLineY, 0f, 0.36f, if (isHeavy) 8f else 5.5f, isWaterHit = true))
                        pendingEvents.add(BattleEvent.WaterSplash(if (isHeavy) 0.85f else 0.48f, xNormOf(nX)))
                        iter.remove()
                        continue
                    }
                }
            }

            if (nAge > p.maxAge || nX < -55f || nX > worldW + 55f || nY < -200f) {
                iter.remove()
            } else {
                iter.set(p.copy(prevX = p.x, prevY = p.y, x = nX, y = nY, vy = nVy, age = nAge))
            }
        }
    }

    private fun applyShipDamage(
        shipIndex: Int,
        damage: Float,
        hardpointMult: Float,
        fireChance: Float,
        hitX: Float,
        hitY: Float
    ) {
        val ship = ships[shipIndex]
        if (ship.phase == ShipPhase.SINKING) return

        val shipWaterY = horizonY + ship.waterlineOffsetY
        val dir = if (ship.side == Side.LEFT) 1f else -1f
        val effScale = ship.effectiveScale
        val cosH = cos(ship.headingAngle)
        val sinH = kotlin.math.sin(ship.headingAngle)
        val projCos = if (abs(cosH) >= 0.25f) cosH else if (cosH >= 0f) 0.25f else -0.25f
        val localHitX = ((hitX - ship.x) * dir / (effScale * projCos)).coerceIn(-42f, 42f)
        val localHitY = ((hitY - shipWaterY - localHitX * sinH * BATTLE_CAMERA_TILT * effScale) / effScale).coerceIn(-18f, -3f)

        val updatedHardpoints = ship.hardpoints.toMutableList()
        var nearestIdx = -1
        var bestDist = Float.MAX_VALUE
        for (i in updatedHardpoints.indices) {
            val hp = updatedHardpoints[i]
            if (hp.destroyed) continue
            val d = abs(hp.localX - localHitX)
            if (d < bestDist) {
                bestDist = d
                nearestIdx = i
            }
        }

        var bonusHullDmg = 0f
        if (nearestIdx >= 0 && bestDist < 26f) {
            val targetHp = updatedHardpoints[nearestIdx]
            val nextPartHp = (targetHp.hp - damage * hardpointMult).coerceAtLeast(0f)
            updatedHardpoints[nearestIdx] = targetHp.copy(hp = nextPartHp)
            if (nextPartHp <= 0f) {
                bonusHullDmg = 14f
                val worldHpX = ship.x + targetHp.localX * dir * cosH * effScale
                val worldHpY = shipWaterY + targetHp.localX * sinH * BATTLE_CAMERA_TILT * effScale + targetHp.localY * effScale
                explosions.add(ExplosionBurst(worldHpX, worldHpY, 0f, 0.92f, 18f * effScale))
                repeat(5) {
                    spawnSmoke(worldHpX, worldHpY - 2f, (rng.nextFloat() - 0.5f) * 12f, -12f - rng.nextFloat() * 7f, 4.0f, dark = true)
                }
                spawnWreckageField(worldHpX, shipWaterY, 14f * effScale, count = 1)
                pendingEvents.add(BattleEvent.HardpointDestroyed(targetHp.type, xNormOf(worldHpX)))
            }
        }

        val allHardpointsLost = updatedHardpoints.all { it.destroyed }
        val nextHp = if (allHardpointsLost) 0f else (ship.hp - damage - bonusHullDmg).coerceAtLeast(0f)

        val fires = ship.fires.toMutableList()
        if (fires.size < 4 && (nextHp < ship.maxHp * 0.78f || rng.nextFloat() < fireChance)) {
            fires.add(FireSpot(localHitX.coerceIn(-34f, 34f), localHitY.coerceIn(-14f, -3f), rng.nextFloat() * 6f))
        }

        ships[shipIndex] = if (nextHp <= 0f) {
            pendingEvents.add(BattleEvent.ShipSinkingBlast(finalBlast = false, xNorm = xNormOf(ship.x)))
            ship.copy(
                hp = 0f,
                phase = ShipPhase.SINKING,
                sinkProgress = 0f,
                sinkBlastTimer = 0.25f,
                hardpoints = updatedHardpoints,
                fires = fires
            )
        } else {
            ship.copy(hp = nextHp, hardpoints = updatedHardpoints, fires = fires)
        }
    }

    private fun stepStarShells(dt: Float) {
        if (nightFactor > 0.38f || visualAudioMode == VisualAudioMode.OLED) {
            starShellCooldown -= dt
            if (starShellCooldown <= 0f && starShells.size < 2) {
                val shooters = ships.filter {
                    it.phase == ShipPhase.FIGHTING &&
                        (it.shipClass.role == ShipRole.BATTLESHIP || it.shipClass.role == ShipRole.CRUISER)
                }
                if (shooters.isNotEmpty()) {
                    val shooter = shooters[rng.nextInt(shooters.size)]
                    val dir = if (shooter.side == Side.LEFT) 1f else -1f
                    val launchX = shooter.x + dir * (12f * shooter.effectiveScale)
                    val launchY = horizonY + shooter.waterlineOffsetY - 14f * shooter.effectiveScale
                    val targetX = worldW * (0.30f + rng.nextFloat() * 0.40f)
                    val ascentSec = 2.0f + rng.nextFloat() * 0.5f
                    starShells.add(
                        StarShell(
                            id = nextEntityId++,
                            x = launchX,
                            y = launchY,
                            vx = (targetX - launchX) / ascentSec,
                            vy = -(horizonY * 0.72f) / ascentSec - 28f,
                            age = 0f,
                            duration = 12.5f + rng.nextFloat() * 3.5f,
                            deployed = false
                        )
                    )
                    muzzleFlashes.add(MuzzleFlash(launchX, launchY, dir * 0.3f, 0f, 0.24f, 5f))
                    pendingEvents.add(BattleEvent.MortarFired(shooter.side, xNormOf(launchX)))
                }
                starShellCooldown = 10.5f + rng.nextFloat() * 8.5f
            }
        }

        val fIter = starShells.listIterator()
        while (fIter.hasNext()) {
            var f = fIter.next()
            val na = f.age + dt
            if (na >= f.duration || f.y >= horizonY + 4f) {
                fIter.remove()
                continue
            }
            if (!f.deployed) {
                val nvy = f.vy + 34f * dt
                val nx = f.x + f.vx * dt
                val ny = (f.y + nvy * dt).coerceAtLeast(16f)
                val deployNow = nvy >= -2f || ny <= 22f
                f = f.copy(
                    x = nx,
                    y = ny,
                    vx = if (deployNow) -2.2f - stormFactor * 3.5f else f.vx,
                    vy = if (deployNow) 6.5f else nvy,
                    age = na,
                    deployed = deployNow
                )
            } else {
                // Slow parachute flare descent with faint glowing smoke trail
                val nx = f.x + f.vx * dt
                val ny = f.y + f.vy * dt
                if (rng.nextFloat() < dt * 3.5f) {
                    spawnSmoke(nx, ny - 2f, f.vx * 0.4f, -3f, 2.4f, dark = false)
                }
                f = f.copy(x = nx, y = ny, age = na)
            }
            fIter.set(f)
        }
    }

    private fun spawnWreckageField(centerX: Float, waterlineY: Float, spread: Float, count: Int) {
        repeat(count) { idx ->
            if (wreckage.size >= 26) wreckage.removeAt(0)
            val isOil = idx == 0 && count >= 3
            wreckage.add(
                WreckagePiece(
                    x = (centerX + (rng.nextFloat() * 2f - 1f) * spread * 0.85f).coerceIn(16f, worldW - 16f),
                    waterlineY = (waterlineY + (rng.nextFloat() - 0.5f) * 3f).coerceAtLeast(horizonY + 1.5f),
                    vx = (rng.nextFloat() - 0.5f) * 2.2f - 0.5f,
                    width = if (isOil) 16f + rng.nextFloat() * 14f else 4.5f + rng.nextFloat() * 6.5f,
                    height = if (isOil) 2.2f else 2.0f + rng.nextFloat() * 2.2f,
                    age = 0f,
                    duration = if (isOil) 24f + rng.nextFloat() * 10f else 18f + rng.nextFloat() * 12f,
                    burning = !isOil && rng.nextFloat() < 0.45f,
                    isOilSlick = isOil,
                    bobPhase = rng.nextFloat() * 6.28f
                )
            )
        }
    }

    private fun stepVfx(dt: Float) {
        val eIter = explosions.listIterator()
        while (eIter.hasNext()) {
            val e = eIter.next()
            val na = e.age + dt
            if (na >= e.duration) eIter.remove() else eIter.set(e.copy(age = na))
        }

        val wIter = waterPlumes.listIterator()
        while (wIter.hasNext()) {
            val w = wIter.next()
            val na = w.age + dt
            if (na >= w.duration) wIter.remove() else wIter.set(w.copy(age = na))
        }

        val wrIter = wreckage.listIterator()
        while (wrIter.hasNext()) {
            val wr = wrIter.next()
            val na = wr.age + dt
            val nx = wr.x + wr.vx * dt
            if (na >= wr.duration || nx < -wr.width || nx > worldW + wr.width) {
                wrIter.remove()
            } else {
                if (wr.burning && rng.nextFloat() < dt * 1.4f) {
                    spawnSmoke(nx, wr.waterlineY - 2f, -2.5f - stormFactor * 3f, -5f, 2.5f, dark = true)
                }
                wrIter.set(wr.copy(x = nx, age = na, bobPhase = wr.bobPhase + dt * 1.3f))
            }
        }

        val sIter = smoke.listIterator()
        while (sIter.hasNext()) {
            val s = sIter.next()
            val na = s.age + dt
            if (na >= s.duration) {
                sIter.remove()
            } else {
                sIter.set(s.copy(x = s.x + s.vx * dt, y = s.y + s.vy * dt, age = na))
            }
        }

        val mIter = muzzleFlashes.listIterator()
        while (mIter.hasNext()) {
            val m = mIter.next()
            val na = m.age + dt
            if (na >= m.duration) mIter.remove() else mIter.set(m.copy(age = na))
        }
    }

    private fun stepWeatherParticles(dt: Float) {
        for (i in clouds.indices) {
            val c = clouds[i]
            var nx = c.x + c.speed * (1f + stormFactor * 1.1f) * dt
            if (nx - c.width > worldW) nx = -c.width
            clouds[i] = c.copy(x = nx)
        }
        if (stormFactor > 0.35f) {
            for (i in rain.indices) {
                val r = rain[i]
                var nx = r.x - r.speed * 0.26f * dt
                var ny = r.y + r.speed * dt
                if (ny > worldH) {
                    ny = -r.length
                    nx = rng.nextFloat() * (worldW + 30f)
                }
                if (nx < -10f) nx += worldW + 20f
                rain[i] = r.copy(x = nx, y = ny)
            }
        }
    }

    private fun spawnSmoke(x: Float, y: Float, vx: Float, vy: Float, duration: Float, dark: Boolean) {
        if (smoke.size >= 140) return
        smoke.add(SmokeParticle(x, y, vx, vy, 0f, duration, 2.2f + rng.nextFloat() * 3.0f, dark))
    }
}
