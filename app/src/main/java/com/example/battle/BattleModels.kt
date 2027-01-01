package com.example.battle

enum class Side { LEFT, RIGHT }

enum class VisualAudioMode {
    EIGHT_BIT_RETRO,
    SIXTEEN_BIT_RETRO,
    OLED;

    fun next(): VisualAudioMode = when (this) {
        EIGHT_BIT_RETRO -> SIXTEEN_BIT_RETRO
        SIXTEEN_BIT_RETRO -> OLED
        OLED -> EIGHT_BIT_RETRO
    }
}

enum class AtmosphereMode {
    DYNAMIC_CYCLE,
    STORMY_NIGHT
}

enum class ShipPhase {
    ENTERING,
    FIGHTING,
    SINKING
}

enum class ShipRole {
    BATTLESHIP,
    CRUISER,
    DESTROYER,
    FRIGATE
}

enum class Faction {
    ALLIES,
    AXIS
}

const val BATTLE_CAMERA_TILT = 0.24f

enum class ShipClass(
    val faction: Faction,
    val role: ShipRole,
    val lengthScale: Float,
    val baseHp: Float,
    val armorScale: Float,
    val halfLength: Float
) {
    // ALLIES (Side.LEFT): USN & Royal Navy
    IOWA(Faction.ALLIES, ShipRole.BATTLESHIP, 1.20f, 180f, 1.18f, 52f),
    KING_GEORGE_V(Faction.ALLIES, ShipRole.BATTLESHIP, 1.12f, 178f, 1.24f, 48f),
    HEAVY_CRUISER(Faction.ALLIES, ShipRole.CRUISER, 0.88f, 128f, 0.92f, 40f),
    COUNTY_CRUISER(Faction.ALLIES, ShipRole.CRUISER, 0.92f, 132f, 0.94f, 42f),
    FLETCHER_DESTROYER(Faction.ALLIES, ShipRole.DESTROYER, 0.68f, 88f, 0.72f, 32f),
    FRIGATE(Faction.ALLIES, ShipRole.FRIGATE, 0.58f, 74f, 0.65f, 30f),
    CORVETTE(Faction.ALLIES, ShipRole.FRIGATE, 0.50f, 64f, 0.60f, 26f),

    // AXIS (Side.RIGHT): Kriegsmarine & Imperial Japanese Navy
    BISMARCK(Faction.AXIS, ShipRole.BATTLESHIP, 1.16f, 188f, 1.26f, 49f),
    YAMATO(Faction.AXIS, ShipRole.BATTLESHIP, 1.24f, 205f, 1.35f, 53f),
    SCHARNHORST(Faction.AXIS, ShipRole.CRUISER, 0.96f, 142f, 1.02f, 43f),
    TAKAO(Faction.AXIS, ShipRole.CRUISER, 0.90f, 130f, 0.92f, 41f),
    KAGERO_DESTROYER(Faction.AXIS, ShipRole.DESTROYER, 0.67f, 86f, 0.70f, 32f),
    Z_DESTROYER(Faction.AXIS, ShipRole.DESTROYER, 0.70f, 92f, 0.75f, 33f)
}

enum class HardpointType {
    FORE_TURRET,
    BRIDGE,
    FUNNEL,
    AFT_TURRET
}

enum class MunitionKind {
    AP_SHELL,
    HE_SALVO,
    TORPEDO,
    MORTAR,
    ROCKET,
    BOMB,
    AA_FLAK,
    AIR_TRACER
}

enum class AircraftKind {
    FIGHTER,
    DIVE_BOMBER,
    TORPEDO_BOMBER,
    HEAVY_BOMBER
}

enum class AircraftMission {
    PATROL,
    DOGFIGHT,
    DIVING,
    PULLING_UP,
    TORPEDO_RUN,
    BOMBING_RUN
}

data class HardpointState(
    val type: HardpointType,
    val localX: Float, // Unscaled ship-local X (+ = toward bow)
    val localY: Float, // Unscaled ship-local Y (- = above waterline)
    val hp: Float,
    val maxHp: Float
) {
    val destroyed: Boolean get() = hp <= 0f
}

data class FireSpot(
    val offsetX: Float,
    val offsetY: Float,
    val phase: Float
)

data class BattleShipState(
    val id: Int,
    val side: Side,
    val slotIndex: Int,
    val shipClass: ShipClass,
    val x: Float,
    val targetX: Float,
    val waterlineOffsetY: Float = 0f,
    val depthScale: Float = 1f,
    val hp: Float = 160f,
    val maxHp: Float = 160f,
    val phase: ShipPhase = ShipPhase.FIGHTING,
    val sinkProgress: Float = 0f,
    val sinkBlastTimer: Float = 0f,
    val capsizeSign: Float = 1f, // +1 = bow-down plunge, -1 = stern-down plunge
    val magazineDetonated: Boolean = false,
    val bobPhase: Float = 0f,
    val rollAngle: Float = 0f, // Continuous sea-swell + turn heel in [-1..+1] driving multi-frame hull sprites
    val headingAngle: Float = 0f, // Radians relative to faction forward (0=head-on, +-PI/4..+-3PI/4=broadside, PI=retreating)
    val targetHeading: Float = 0f, // Commanded helm heading for smooth rudder turns
    val maneuverTimer: Float = 4f, // Countdown until next tactical broadside tack order
    val searchlightAngle: Float = -0.45f, // Radians above horizontal toward enemy
    val foreTurretYaw: Float = 0.18f, // Azimuth in [0..PI]: 0=bow, PI/2=broadside, PI=stern
    val foreTurretElevation: Float = 0.22f, // Barrel pitch in radians
    val aftTurretYaw: Float = 2.65f, // Smoothly slews through broadside toward target without snap flipping
    val aftTurretElevation: Float = 0.24f,
    val cannonRecoil: Float = 0f,
    val rocketRecoil: Float = 0f,
    val mortarRecoil: Float = 0f,
    val cannonCooldown: Float = 2.4f,
    val rocketCooldown: Float = 9.0f,
    val mortarCooldown: Float = 7.5f,
    val torpedoCooldown: Float = 12.0f,
    val aaCooldown: Float = 1.2f,
    val hardpoints: List<HardpointState> = emptyList(),
    val fires: List<FireSpot> = emptyList(),
    val hullNumber: Int = 1
) {
    val damageRatio: Float get() = (1f - (hp / maxHp)).coerceIn(0f, 1f)
    val effectiveScale: Float get() = depthScale * shipClass.lengthScale
    val halfWidth: Float get() = shipClass.halfLength * effectiveScale * (0.48f + 0.52f * kotlin.math.abs(kotlin.math.cos(headingAngle)))

    fun isHardpointDestroyed(type: HardpointType): Boolean =
        hardpoints.firstOrNull { it.type == type }?.destroyed == true
}

data class Projectile(
    val id: Int,
    val kind: MunitionKind,
    val owner: Side,
    val x: Float,
    val y: Float,
    val vx: Float,
    val vy: Float,
    val gravity: Float,
    val age: Float = 0f,
    val maxAge: Float = 16f,
    val targetAltitudeY: Float = 0f,
    val targetWaterlineY: Float = 0f,
    val prevX: Float = x,
    val prevY: Float = y
)

data class Aircraft(
    val id: Int,
    val kind: AircraftKind,
    val owner: Side,
    val x: Float,
    val y: Float,
    val vx: Float,
    val vy: Float,
    val cruiseY: Float = y,
    val pitchAngle: Float = 0f, // Radians: positive = nose down in flight direction
    val mission: AircraftMission = AircraftMission.PATROL,
    val propPhase: Float = 0f,
    val payloadRemaining: Int = 0,
    val payloadCooldown: Float = 0f,
    val gunCooldown: Float = 0.6f,
    val hp: Float = 100f,
    val damaged: Boolean = false,
    val smokeTimer: Float = 0f
)

data class StarShell(
    val id: Int,
    val x: Float,
    val y: Float,
    val vx: Float,
    val vy: Float,
    val age: Float,
    val duration: Float,
    val deployed: Boolean = false // Parachute flare ignited at apex
)

data class WreckagePiece(
    val x: Float,
    val waterlineY: Float,
    val vx: Float,
    val width: Float,
    val height: Float,
    val age: Float,
    val duration: Float,
    val burning: Boolean,
    val isOilSlick: Boolean,
    val bobPhase: Float
)

data class ExplosionBurst(
    val x: Float,
    val y: Float,
    val age: Float,
    val duration: Float,
    val maxRadius: Float,
    val isFlak: Boolean = false,
    val isWaterHit: Boolean = false,
    val isMagazineBlast: Boolean = false
)

data class WaterPlume(
    val x: Float,
    val y: Float,
    val age: Float,
    val duration: Float,
    val maxHeight: Float
)

data class SmokeParticle(
    val x: Float,
    val y: Float,
    val vx: Float,
    val vy: Float,
    val age: Float,
    val duration: Float,
    val size: Float,
    val dark: Boolean
)

data class MuzzleFlash(
    val x: Float,
    val y: Float,
    val dirX: Float,
    val age: Float,
    val duration: Float,
    val size: Float
)

data class CloudBlock(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val speed: Float,
    val layer: Int
)

data class RainStreak(
    val x: Float,
    val y: Float,
    val speed: Float,
    val length: Float
)

data class DopplerCue(
    val id: Int,
    val kind: MunitionKind,
    val xNorm: Float,
    val vxNorm: Float,
    val speedNorm: Float
)

sealed interface BattleEvent {
    data class CannonFired(val side: Side, val heavy: Boolean = true, val xNorm: Float = if (side == Side.LEFT) 0.18f else 0.82f) : BattleEvent
    data class RocketLaunched(val side: Side, val xNorm: Float = if (side == Side.LEFT) 0.18f else 0.82f) : BattleEvent
    data class MortarFired(val side: Side, val xNorm: Float = if (side == Side.LEFT) 0.18f else 0.82f) : BattleEvent
    data class TorpedoLaunched(val side: Side, val xNorm: Float = if (side == Side.LEFT) 0.22f else 0.78f) : BattleEvent
    data class AaFired(val side: Side, val xNorm: Float = if (side == Side.LEFT) 0.2f else 0.8f) : BattleEvent
    data class ImpactExplosion(val intensity: Float, val isShipHit: Boolean, val xNorm: Float) : BattleEvent
    data class HardpointDestroyed(val type: HardpointType, val xNorm: Float) : BattleEvent
    data class MagazineDetonation(val xNorm: Float) : BattleEvent
    data class WaterSplash(val intensity: Float, val xNorm: Float = 0.5f) : BattleEvent
    data class ShipSinkingBlast(val finalBlast: Boolean, val xNorm: Float = 0.5f) : BattleEvent
    data class ThunderRumble(val intensity: Float, val xNorm: Float = 0.5f) : BattleEvent
    data class ModeSwitched(val mode: VisualAudioMode) : BattleEvent
    data class WeatherSwitched(val mode: AtmosphereMode) : BattleEvent
}

data class BattleSnapshot(
    val worldWidth: Float,
    val worldHeight: Float,
    val horizonY: Float,
    val timeSec: Float,
    val visualAudioMode: VisualAudioMode,
    val atmosphereMode: AtmosphereMode,
    val nightFactor: Float,
    val duskFactor: Float,
    val stormFactor: Float,
    val flareGlow: Float, // Aggregate ambient sky/water illumination from active star-shell flares
    val lightningFlash: Float,
    val lightningBoltX: Float,
    val ships: List<BattleShipState>,
    val projectiles: List<Projectile>,
    val aircraft: List<Aircraft>,
    val starShells: List<StarShell>,
    val wreckage: List<WreckagePiece>,
    val explosions: List<ExplosionBurst>,
    val waterPlumes: List<WaterPlume>,
    val smoke: List<SmokeParticle>,
    val muzzleFlashes: List<MuzzleFlash>,
    val clouds: List<CloudBlock>,
    val rain: List<RainStreak>,
    val dopplerCues: List<DopplerCue>,
    val modeTimerRemainingSec: Float
)
