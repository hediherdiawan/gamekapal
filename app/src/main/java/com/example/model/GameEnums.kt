package com.example.model

enum class AircraftType(
    val id: Int,
    val displayName: String,
    val tagline: String,
    val speedStat: Int,
    val agilityStat: Int,
    val durabilityStat: Int,
    val maxHp: Float,
    val maxSpeed: Float,
    val accel: Float,
    val turnRateRad: Float,
    val abilityName: String,
    val abilityDesc: String,
    val abilityCooldownSec: Float,
    val hullHex: Long,
    val accentHex: Long
) {
    KESTREL(
        id = 0,
        displayName = "Kestrel",
        tagline = "Sayap sapuan, ekor kembar",
        speedStat = 8,
        agilityStat = 8,
        durabilityStat = 7,
        maxHp = 110f,
        maxSpeed = 415f,
        accel = 780f,
        turnRateRad = 7.4f,
        abilityName = "Burst Dash",
        abilityDesc = "Dorongan kecepatan tinggi sesaat ke arah hadap pesawat.",
        abilityCooldownSec = 6.5f,
        hullHex = 0xFF1982FC,
        accentHex = 0xFF56F0FF
    ),
    GARUDA_VX(
        id = 1,
        displayName = "Garuda VX",
        tagline = "Sayap lebar berlapis baja",
        speedStat = 6,
        agilityStat = 6,
        durabilityStat = 10,
        maxHp = 145f,
        maxSpeed = 365f,
        accel = 650f,
        turnRateRad = 6.0f,
        abilityName = "Guard Wing",
        abilityDesc = "Mengaktifkan pelindung frontal sementara yang menahan tembakan.",
        abilityCooldownSec = 9.0f,
        hullHex = 0xFF202736,
        accentHex = 0xFFFFB703
    ),
    SEMBILU(
        id = 2,
        displayName = "Sembilu",
        tagline = "Rangka ramping ultra lincah",
        speedStat = 9,
        agilityStat = 10,
        durabilityStat = 5,
        maxHp = 95f,
        maxSpeed = 445f,
        accel = 920f,
        turnRateRad = 10.5f,
        abilityName = "Phase Turn",
        abilityDesc = "Membalik dan mengunci arah hadap ke tujuan secara instan.",
        abilityCooldownSec = 5.5f,
        hullHex = 0xFF8338EC,
        accentHex = 0xFFE2EAFF
    ),
    KARANG(
        id = 3,
        displayName = "Karang",
        tagline = "Pesawat amfibi kokpit lebar",
        speedStat = 7,
        agilityStat = 7,
        durabilityStat = 8,
        maxHp = 125f,
        maxSpeed = 385f,
        accel = 720f,
        turnRateRad = 6.8f,
        abilityName = "Supply Pulse",
        abilityDesc = "Memancarkan gelombang penarik drop biasa dari jarak dekat.",
        abilityCooldownSec = 8.0f,
        hullHex = 0xFF00B4A6,
        accentHex = 0xFFA6FFF6
    ),
    KOMODO(
        id = 4,
        displayName = "Komodo",
        tagline = "Badan kokoh jarak dekat",
        speedStat = 7,
        agilityStat = 7,
        durabilityStat = 9,
        maxHp = 135f,
        maxSpeed = 380f,
        accel = 740f,
        turnRateRad = 7.0f,
        abilityName = "Overdrive",
        abilityDesc = "Meningkatkan laju tembakan senjata secara drastis sementara.",
        abilityCooldownSec = 8.5f,
        hullHex = 0xFF22242E,
        accentHex = 0xFFFF4D6D
    );

    companion object {
        fun fromId(id: Int): AircraftType = entries.getOrElse(id) { KESTREL }
    }
}

enum class AnomalyType(
    val id: Int,
    val displayName: String,
    val durationSec: Float,
    val description: String,
    val accentHex: Long
) {
    NONE(0, "Normal", 0f, "", 0xFFFFFFFF),
    JET_BOAT(1, "Perahu Jet", 15f, "Melaju kencang di jalur air dan menembakkan bola gelombang.", 0xFF29D8FF),
    UFO(2, "UFO", 12f, "Meluncur menyamping dan melepaskan pulsa pembelok proyektil.", 0xFFC074FF),
    FLYING_FISH(3, "Ikan Terbang", 10f, "Lincah di atas air dengan bayangan ganda saat boost.", 0xFF42F5C5),
    BATTLE_BALLOON(4, "Balon Tempur", 12f, "Bantalan perisai tebal dan gelembung proyektil pecah.", 0xFFFFAE42);

    companion object {
        fun fromId(id: Int): AnomalyType = entries.getOrElse(id) { NONE }
    }
}

enum class WeaponType(
    val id: Int,
    val displayName: String,
    val fireIntervalSec: Float,
    val damage: Float,
    val projectileSpeed: Float
) {
    STANDARD(0, "Meriam Standar", 0.20f, 12f, 880f),
    TWIN_CANNON(1, "Cannon Twin", 0.17f, 10f, 940f),
    SCATTER_BURST(2, "Scatter Burst", 0.42f, 9f, 780f),
    PULSE_BEAM(3, "Pulse Beam", 0.72f, 34f, 1600f),
    HOMING_MISSILE(4, "Peluru Kendali", 0.56f, 26f, 640f),
    JET_WAVE(5, "Bola Gelombang", 0.24f, 18f, 820f),
    UFO_RING(6, "Pulsa Energi", 0.30f, 17f, 760f),
    FISH_DART(7, "Jarum Sirip", 0.16f, 13f, 920f),
    BALLOON_BUBBLE(8, "Gelembung Pecah", 0.48f, 20f, 540f),
    BOSS_ORB(9, "Orb Semesta", 0.90f, 18f, 520f);

    companion object {
        fun fromId(id: Int): WeaponType = entries.getOrElse(id) { STANDARD }
    }
}

enum class DropType(
    val id: Int,
    val displayName: String,
    val isAnomaly: Boolean,
    val isWeapon: Boolean,
    val durationSec: Float,
    val accentHex: Long
) {
    TWIN_CANNON(0, "Cannon Twin", false, true, 16f, 0xFF4ADFFF),
    SCATTER_BURST(1, "Scatter Burst", false, true, 14f, 0xFFFF9F1C),
    PULSE_BEAM(2, "Pulse Beam", false, true, 12f, 0xFF66FFE3),
    HOMING_MISSILE(3, "Peluru Kendali", false, true, 14f, 0xFFFF5964),
    GUARD_DRONE(4, "Drone Pengawal", false, false, 14f, 0xFF8BE9FD),
    SHIELD(5, "Perisai", false, false, 12f, 0xFF4EA8DE),
    REPAIR(6, "Perbaikan", false, false, 0f, 0xFF2CE69B),
    NITRO(7, "Nitro", false, false, 8f, 0xFFFF7A2F),
    MAGNET(8, "Magnet", false, false, 12f, 0xFFE9C46A),
    ANOMALY_JET_BOAT(9, "Anomali: Perahu Jet", true, false, 15f, 0xFF29D8FF),
    ANOMALY_UFO(10, "Anomali: UFO", true, false, 12f, 0xFFC074FF),
    ANOMALY_FLYING_FISH(11, "Anomali: Ikan Terbang", true, false, 10f, 0xFF42F5C5),
    ANOMALY_BATTLE_BALLOON(12, "Anomali: Balon Tempur", true, false, 12f, 0xFFFFAE42),
    EXTRA_LIFE(13, "Tambahan Nyawa", false, false, 0f, 0xFFFF5E99),
    GALAKTUS(14, "Galaktus (Raja)", false, false, 10.5f, 0xFFFFD166),
    DEWA(15, "Dewa", false, false, 3.0f, 0xFFFFF066);

    fun toWeapon(): WeaponType? = when (this) {
        TWIN_CANNON -> WeaponType.TWIN_CANNON
        SCATTER_BURST -> WeaponType.SCATTER_BURST
        PULSE_BEAM -> WeaponType.PULSE_BEAM
        HOMING_MISSILE -> WeaponType.HOMING_MISSILE
        else -> null
    }

    fun toAnomaly(): AnomalyType? = when (this) {
        ANOMALY_JET_BOAT -> AnomalyType.JET_BOAT
        ANOMALY_UFO -> AnomalyType.UFO
        ANOMALY_FLYING_FISH -> AnomalyType.FLYING_FISH
        ANOMALY_BATTLE_BALLOON -> AnomalyType.BATTLE_BALLOON
        else -> null
    }

    companion object {
        fun fromId(id: Int): DropType = entries.getOrElse(id) { REPAIR }
    }
}

enum class ArenaId(
    val id: Int,
    val displayName: String,
    val subtitle: String,
    val themeColorHex: Long
) {
    PRISMA_ARCHIPELAGO(0, "Kepulauan Prisma", "Pulau karang, laguna jernih, jalur air sempit", 0xFF19B5FE),
    FLOODED_CITY(1, "Kota Tergenang", "Atap gedung, kanal lebar, lampu neon, hujan tipis", 0xFF7B61FF),
    GRAVITY_LAGOON(2, "Laguna Gravitasi", "Pulau terapung, arus angin, lingkar anomali", 0xFF2CE69B),
    VOLCANO_CALDERA(3, "Gunung Berapi", "Kawah magma menyala, cahaya lava & abu vulkanik", 0xFFFF5722),
    SCORCHED_DESERT(4, "Gurun Pasir", "Bukit pasir keemasan, oasis biru & reruntuhan kuno", 0xFFF4A261),
    FROZEN_TUNDRA(5, "Padang Salju", "Gletser kristal, danau beku & badai salju", 0xFFA5F3FC),
    EMERALD_MEADOW(6, "Padang Rumput", "Lembah hijau subur, sungai berkelok & bayangan awan", 0xFF4ADE80),
    DEEP_SPACE(7, "Luar Angkasa", "Nebula galaksi, asteroid & medan energi kosmik", 0xFFA855F7),
    HIGH_MOUNTAIN(8, "Puncak Pegunungan", "Punggung gunung terjal, kabut lembah & sungai es", 0xFF60A5FA),
    MOVING_OCEAN(9, "Samudra Bergerak", "Lautan luas bergelombang dinamis & pusaran arus", 0xFF00D2FF);

    companion object {
        fun fromId(id: Int): ArenaId = entries.getOrElse(id) { PRISMA_ARCHIPELAGO }
    }
}

enum class GameMode(
    val id: Int,
    val displayName: String,
    val description: String,
    val isTeamBased: Boolean
) {
    FREE_FOR_ALL(0, "Bebas", "Semua lawan semua. Skor dari eliminasi.", false),
    TEAM_BATTLE(1, "Tim", "Dua tim biru vs merah berebut skor eliminasi.", true),
    CORE_HUNT(2, "Buru Inti", "Rebut inti energi di arena dan bawa ke zona skor tim.", true),
    PRACTICE(3, "Latihan", "Mode offline melawan bot dengan tingkat kesulitan.", false);

    companion object {
        fun fromId(id: Int): GameMode = entries.getOrElse(id) { FREE_FOR_ALL }
    }
}

enum class BotDifficulty(val id: Int, val displayName: String, val aimJitter: Float, val reactionScale: Float) {
    MUDAH(0, "Mudah", 0.30f, 0.56f),
    SEDANG(1, "Sedang", 0.16f, 0.70f),
    SULIT(2, "Sulit", 0.06f, 0.84f);

    companion object {
        fun fromId(id: Int): BotDifficulty = entries.getOrElse(id) { SEDANG }
    }
}

enum class VfxPreset(
    val id: Int,
    val displayName: String,
    val particleScale: Float,
    val allowFlashes: Boolean,
    val enableUltraLighting: Boolean,
    val enableReflections: Boolean
) {
    PENUH(0, "Penuh", 1.0f, true, false, true),
    RINGAN(1, "Ringan", 0.45f, true, false, false),
    MINIM_KILATAN(2, "Minim Kilatan", 0.55f, false, false, false),
    ULTRA_REALISTIK(3, "Ultra Realistik", 1.35f, true, true, true);

    companion object {
        fun fromId(id: Int): VfxPreset = entries.getOrElse(id) { ULTRA_REALISTIK }
    }
}

enum class EnvironmentQuality(
    val id: Int,
    val label: String,
    val terrainTexSize: Int,
    val maxParticles: Int,
    val enableBloom: Boolean,
    val enableFog: Boolean,
    val detailTier: Int
) {
    LOW(0, "LOW", 512, 160, false, false, 0),
    MEDIUM(1, "MEDIUM", 768, 300, true, false, 1),
    HIGH(2, "HIGH", 1024, 450, true, true, 2),
    ULTRA(3, "ULTRA", 1408, 650, true, true, 3);

    companion object {
        fun fromId(id: Int): EnvironmentQuality = entries.getOrElse(id) { HIGH }
    }
}

enum class DamageStage {
    HEALTHY,
    LIGHT,     // 40% to <70%
    HEAVY,     // 15% to <40%
    CRITICAL;  // <15%

    companion object {
        fun fromHpRatio(ratio: Float): DamageStage = when {
            ratio < 0.15f -> CRITICAL
            ratio < 0.40f -> HEAVY
            ratio < 0.70f -> LIGHT
            else -> HEALTHY
        }
    }
}

enum class GameEventType(val id: Int) {
    SHOT_FIRED(0),
    HIT_HULL(1),
    HIT_SHIELD(2),
    SHIELD_BREAK(3),
    EXPLOSION(4),
    REPAIR(5),
    TRANSFORM_START(6),
    TRANSFORM_END(7),
    DROP_PICKUP(8),
    CORE_PICKUP(9),
    CORE_DROP(10),
    CORE_SCORE(11),
    MISSILE_WARNING(12),
    OVERTIME_START(13),
    UFO_DEFLECT(14),
    BOSS_SPAWN(15),
    BOSS_HIT(16),
    BOSS_DEFEATED(17),
    EXTRA_LIFE_REVIVE(18),
    GALAKTUS_START(19),
    GALAKTUS_DEFEATED(20),
    DEWA_START(21);

    companion object {
        fun fromId(id: Int): GameEventType = entries.getOrElse(id) { SHOT_FIRED }
    }
}
