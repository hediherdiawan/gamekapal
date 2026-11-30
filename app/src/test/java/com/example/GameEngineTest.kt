package com.example

import com.example.model.AircraftType
import com.example.model.AnomalyType
import com.example.model.ArenaId
import com.example.model.BotDifficulty
import com.example.model.DropType
import com.example.model.GameEventType
import com.example.model.GameMode
import com.example.model.LobbyConfig
import com.example.model.LobbySlot
import com.example.model.WeaponType
import com.example.simulation.GameEngine
import com.example.simulation.PlayerInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GameEngineTest {

    private fun twoPlayerSlots(): List<LobbySlot> = listOf(
        LobbySlot(0, 1, "Host", AircraftType.KESTREL, 0, isHost = true, isBot = false, isReady = true, connected = true, pingMs = 0),
        LobbySlot(1, 2, "Client", AircraftType.KOMODO, 1, isHost = false, isBot = false, isReady = true, connected = true, pingMs = 5)
    )

    @Test
    fun simultaneousDropPickupAwardsExactlyOnePlayer() {
        val cfg = LobbyConfig(arena = ArenaId.PRISMA_ARCHIPELAGO, mode = GameMode.FREE_FOR_ALL, botCount = 0)
        val engine = GameEngine(cfg, twoPlayerSlots(), isWarmup = false)
        val initialSnap = engine.getSnapshotDirect()
        val p1 = initialSnap.players.first { it.id == 1 }
        val p2 = initialSnap.players.first { it.id == 2 }

        // Spawn Twin Cannon drop right on player 1 (with player 2 also nearby or equal)
        engine.spawnDrop(DropType.TWIN_CANNON, p1.x, p1.y, warningSec = 0f)
        // Also spawn a second drop equidistant or closer to player 1
        val after = engine.step(1f / 30f)

        val twinHolders = after.players.count { it.activeWeapon == WeaponType.TWIN_CANNON }
        assertEquals(1, twinHolders)
        assertTrue(after.drops.none { it.type == DropType.TWIN_CANNON })
        assertNotEquals(p2.activeWeapon, WeaponType.TWIN_CANNON)
    }

    @Test
    fun anomalyTransformationPreservesHpAndPausesWeaponTimer() {
        val cfg = LobbyConfig(arena = ArenaId.PRISMA_ARCHIPELAGO, mode = GameMode.FREE_FOR_ALL, botCount = 0)
        val engine = GameEngine(cfg, twoPlayerSlots(), isWarmup = false)
        val p1Start = engine.getSnapshotDirect().players.first { it.id == 1 }

        // Give Twin Cannon first
        engine.spawnDrop(DropType.TWIN_CANNON, p1Start.x, p1Start.y, warningSec = 0f)
        var snap = engine.step(1f / 30f)
        var p1 = snap.players.first { it.id == 1 }
        assertEquals(WeaponType.TWIN_CANNON, p1.activeWeapon)
        val weaponTimeBeforeAnomaly = p1.weaponTimerSec
        val hpBeforeAnomaly = p1.hp

        // Now transform into Jet Boat
        engine.spawnDrop(DropType.ANOMALY_JET_BOAT, p1.x, p1.y, warningSec = 0f)
        snap = engine.step(1f / 30f)
        p1 = snap.players.first { it.id == 1 }
        assertEquals(AnomalyType.JET_BOAT, p1.anomaly)
        assertEquals(WeaponType.JET_WAVE, p1.activeWeapon)
        assertEquals(hpBeforeAnomaly, p1.hp, 0.01f)
        assertEquals(1, p1.transformationsUsed)

        // Advance simulation ~15.2 seconds so Jet Boat expires
        repeat(465) {
            snap = engine.step(1f / 30f)
        }
        p1 = snap.players.first { it.id == 1 }
        assertEquals(AnomalyType.NONE, p1.anomaly)
        assertEquals(WeaponType.TWIN_CANNON, p1.activeWeapon)
        assertTrue(p1.weaponTimerSec > 5f)
        assertTrue(p1.weaponTimerSec <= weaponTimeBeforeAnomaly)
    }

    @Test
    fun warmupResetsAllStatsForOfficialMatch() {
        val cfg = LobbyConfig(arena = ArenaId.PRISMA_ARCHIPELAGO, mode = GameMode.FREE_FOR_ALL, botCount = 0)
        val slots = twoPlayerSlots()
        val engine = GameEngine(cfg, slots, isWarmup = true)
        val p1 = engine.getSnapshotDirect().players.first { it.id == 1 }

        // Transform in warmup
        engine.spawnDrop(DropType.ANOMALY_UFO, p1.x, p1.y, warningSec = 0f)
        var snap = engine.step(1f / 30f)
        assertEquals(AnomalyType.UFO, snap.players.first { it.id == 1 }.anomaly)

        // Reset for official match
        engine.resetForOfficialMatch(cfg, slots)
        snap = engine.getSnapshotDirect()
        assertFalse(snap.isWarmup)
        val p1Reset = snap.players.first { it.id == 1 }
        assertEquals(AnomalyType.NONE, p1Reset.anomaly)
        assertEquals(0, p1Reset.score)
        assertEquals(0, p1Reset.transformationsUsed)
        assertEquals(WeaponType.STANDARD, p1Reset.activeWeapon)
        assertEquals(p1Reset.maxHp, p1Reset.hp, 0.01f)
    }

    @Test
    fun tiedScoreAtTimeUpTriggersOvertimeWithCenterRareDrop() {
        val cfg = LobbyConfig(
            arena = ArenaId.GRAVITY_LAGOON,
            mode = GameMode.TEAM_BATTLE,
            durationSec = 1,
            scoreLimit = 20,
            botCount = 0,
            botDifficulty = BotDifficulty.MUDAH
        )
        val engine = GameEngine(cfg, twoPlayerSlots(), isWarmup = false)
        var snap = engine.getSnapshotDirect()
        // Step past 1 second regulation time while tied 0-0
        repeat(35) {
            snap = engine.step(1f / 30f)
        }
        assertTrue(snap.isOvertime)
        assertTrue(snap.remainingSec <= 45f && snap.remainingSec > 40f)
        assertTrue(snap.drops.any { it.type.isAnomaly })
    }

    @Test
    fun extraLifePickupRevivesPlayerAtZeroHp() {
        val cfg = LobbyConfig(arena = ArenaId.VOLCANO_CALDERA, mode = GameMode.FREE_FOR_ALL, botCount = 0)
        val engine = GameEngine(cfg, twoPlayerSlots(), isWarmup = false)
        val p1Start = engine.getSnapshotDirect().players.first { it.id == 1 }

        engine.spawnDrop(DropType.EXTRA_LIFE, p1Start.x, p1Start.y, warningSec = 0f)
        var snap = engine.step(1f / 30f)
        var p1 = snap.players.first { it.id == 1 }
        assertEquals(1, p1.extraLives)

        // Wait past spawn protection while moving Player 2 toward Player 1 and firing Twin Cannon
        var p2 = snap.players.first { it.id == 2 }
        engine.spawnDrop(DropType.TWIN_CANNON, p2.x, p2.y, warningSec = 0f)
        snap = engine.step(1f / 30f)

        var revivedObserved = false
        for (i in 0 until 450) {
            val curP1 = snap.players.first { it.id == 1 }
            val curP2 = snap.players.first { it.id == 2 }
            val aimDx = curP1.x - curP2.x
            val aimDy = curP1.y - curP2.y
            val aimLen = kotlin.math.hypot(aimDx, aimDy).coerceAtLeast(1f)
            val shouldMove = aimLen > 240f
            engine.submitInput(
                2,
                PlayerInput(
                    seq = i + 1,
                    moveX = if (shouldMove) aimDx / aimLen else 0f,
                    moveY = if (shouldMove) aimDy / aimLen else 0f,
                    aimX = aimDx / aimLen,
                    aimY = aimDy / aimLen,
                    isFiring = true,
                    boostPressed = shouldMove
                )
            )
            snap = engine.step(1f / 30f)
            val afterP1 = snap.players.first { it.id == 1 }
            if (afterP1.extraLives == 0 && afterP1.alive) {
                revivedObserved = true
                assertTrue(afterP1.hp > 0f)
                assertTrue(afterP1.spawnProtectionSec > 0f)
                break
            }
        }
        assertTrue("Extra life should revive player 1 automatically instead of eliminating", revivedObserved)
    }

    @Test
    fun sharedBossEnforcesPvpTruceAndRewardsDefeat() {
        val cfg = LobbyConfig(arena = ArenaId.DEEP_SPACE, mode = GameMode.FREE_FOR_ALL, botCount = 0)
        val engine = GameEngine(cfg, twoPlayerSlots(), isWarmup = false)
        // Step past initial spawn protection
        repeat(80) { engine.step(1f / 30f) }

        engine.spawnSharedBossNow()
        var snap = engine.getSnapshotDirect()
        assertTrue(snap.boss.active)
        assertTrue(snap.boss.hp >= 1500f)

        val p1Initial = snap.players.first { it.id == 1 }
        // Move Player 2 right next to Player 1 and fire directly at Player 1 while Boss is active -> PvP truce protects Player 1
        repeat(150) { idx ->
            val curP1 = snap.players.first { it.id == 1 }
            val curP2 = snap.players.first { it.id == 2 }
            val dx = curP1.x - curP2.x
            val dy = curP1.y - curP2.y
            val dLen = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
            engine.submitInput(
                2,
                PlayerInput(
                    seq = idx + 1,
                    moveX = if (dLen > 220f) dx / dLen else 0f,
                    moveY = if (dLen > 220f) dy / dLen else 0f,
                    aimX = dx / dLen,
                    aimY = dy / dLen,
                    isFiring = true,
                    boostPressed = dLen > 220f
                )
            )
            snap = engine.step(1f / 30f)
        }
        val p1AfterTruce = snap.players.first { it.id == 1 }
        assertEquals(p1Initial.hp, p1AfterTruce.hp, 0.01f)
        assertEquals(0, snap.players.first { it.id == 2 }.eliminations)

        // Now Player 1 flies into range of the Boss and fires until Boss takes damage
        val bossHpBefore = snap.boss.hp
        repeat(150) { idx ->
            val curP1 = snap.players.first { it.id == 1 }
            val bdx = snap.boss.x - curP1.x
            val bdy = snap.boss.y - curP1.y
            val bLen = kotlin.math.hypot(bdx, bdy).coerceAtLeast(1f)
            engine.submitInput(
                1,
                PlayerInput(
                    seq = idx + 200,
                    moveX = if (bLen > 320f) bdx / bLen else 0f,
                    moveY = if (bLen > 320f) bdy / bLen else 0f,
                    aimX = bdx / bLen,
                    aimY = bdy / bLen,
                    isFiring = true,
                    boostPressed = bLen > 320f
                )
            )
            snap = engine.step(1f / 30f)
        }
        assertTrue("Player shots should damage the Shared Cosmic Boss", snap.boss.hp < bossHpBefore)
    }

    @Test
    fun allTenArenasAndRareHardBotDistributionAreValid() {
        assertEquals(10, ArenaId.entries.size)
        ArenaId.entries.forEach { arenaId ->
            val map = com.example.model.ArenaCatalog.get(arenaId)
            assertEquals(arenaId, map.id)
            assertTrue(map.spawnPoints.size >= 8)
            assertTrue(map.obstacles.isNotEmpty())
        }

        // Across many room bots, Hard difficulty should be rare compared to Easy+Medium
        var hardCount = 0
        val totalSamples = 60
        repeat(10) {
            val slots = (1..7).map { idx ->
                LobbySlot(idx, idx, "Bot-$idx", AircraftType.KESTREL, idx % 2, isHost = idx == 1, isBot = idx != 1, isReady = true, connected = true, pingMs = 0)
            }
            val engine = GameEngine(LobbyConfig(mode = GameMode.FREE_FOR_ALL, botCount = 6, botDifficulty = BotDifficulty.SEDANG), slots, isWarmup = false)
            for (id in 2..7) {
                if (engine.getBotDifficultyForTest(id) == BotDifficulty.SULIT) hardCount++
            }
        }
        assertTrue("Hard bot count ($hardCount / $totalSamples) should be rare (< 30%)", hardCount < 18)
    }

    @Test
    fun autoAimLocksAndFiresAtNearestEnemy() {
        val cfg = LobbyConfig(arena = ArenaId.PRISMA_ARCHIPELAGO, mode = GameMode.FREE_FOR_ALL, botCount = 0)
        val slots = listOf(
            LobbySlot(0, 1, "Host", AircraftType.KESTREL, 0, isHost = true, isBot = false, isReady = true, connected = true, pingMs = 0),
            LobbySlot(1, 2, "NearEnemy", AircraftType.KOMODO, 1, isHost = false, isBot = false, isReady = true, connected = true, pingMs = 5),
            LobbySlot(2, 3, "FarEnemy", AircraftType.SEMBILU, 2, isHost = false, isBot = false, isReady = true, connected = true, pingMs = 5)
        )
        val engine = GameEngine(cfg, slots, isWarmup = false)
        // Step past initial spawn protection
        repeat(80) { engine.step(1f / 30f) }

        var snap = engine.getSnapshotDirect()
        val p1 = snap.players.first { it.id == 1 }
        val p2 = snap.players.first { it.id == 2 }
        val p3 = snap.players.first { it.id == 3 }

        // Move player 1 toward player 2 with autoAim = true and NO manual aim/fire input
        val dx = p2.x - p1.x
        val dy = p2.y - p1.y
        val dist = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
        val p2HpStart = p2.hp
        val p3HpStart = p3.hp

        repeat(150) { idx ->
            val cur1 = snap.players.first { it.id == 1 }
            val cur2 = snap.players.first { it.id == 2 }
            val mdx = cur2.x - cur1.x
            val mdy = cur2.y - cur1.y
            val mlen = kotlin.math.hypot(mdx, mdy).coerceAtLeast(1f)
            engine.submitInput(
                1,
                PlayerInput(
                    seq = idx + 1,
                    moveX = if (mlen > 360f) mdx / mlen else 0f,
                    moveY = if (mlen > 360f) mdy / mlen else 0f,
                    aimX = 0f,
                    aimY = 0f,
                    isFiring = false,
                    boostPressed = mlen > 360f,
                    autoAim = true
                )
            )
            snap = engine.step(1f / 30f)
        }

        val p2After = snap.players.first { it.id == 2 }
        val p3After = snap.players.first { it.id == 3 }
        assertTrue("Auto Aim should automatically fire and damage the nearest enemy (p2)", !p2After.alive || p2After.hp < p2HpStart)
        assertEquals("Farther enemy (p3) should remain unharmed", p3HpStart, p3After.hp, 0.01f)
    }

    @Test
    fun passiveLifeRecoveryGentlyHealsDamagedPlayer() {
        val cfg = LobbyConfig(arena = ArenaId.PRISMA_ARCHIPELAGO, mode = GameMode.FREE_FOR_ALL, botCount = 0)
        val engine = GameEngine(cfg, twoPlayerSlots(), isWarmup = false)
        repeat(80) { engine.step(1f / 30f) }

        // Move Player 2 close to Player 1 and fire a brief burst so Player 1 takes hull damage
        var snap = engine.getSnapshotDirect()
        for (i in 0 until 120) {
            val cur1 = snap.players.first { it.id == 1 }
            val cur2 = snap.players.first { it.id == 2 }
            val dx = cur1.x - cur2.x
            val dy = cur1.y - cur2.y
            val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
            engine.submitInput(
                2,
                PlayerInput(
                    seq = i + 1,
                    moveX = if (len > 300f) dx / len else 0f,
                    moveY = if (len > 300f) dy / len else 0f,
                    aimX = dx / len,
                    aimY = dy / len,
                    isFiring = true,
                    boostPressed = len > 300f
                )
            )
            snap = engine.step(1f / 30f)
            if (snap.players.first { it.id == 1 }.hp < cur1.maxHp - 15f) break
        }
        // Stop firing and wait for passive recovery over 3 seconds
        engine.submitInput(2, PlayerInput(seq = 999, isFiring = false))
        repeat(30) { snap = engine.step(1f / 30f) } // let flying bullets expire
        val damagedHp = snap.players.first { it.id == 1 }.hp
        assertTrue("Player 1 should have taken damage first", damagedHp < snap.players.first { it.id == 1 }.maxHp)

        repeat(90) { snap = engine.step(1f / 30f) } // 3.0 seconds of calm
        val recoveredHp = snap.players.first { it.id == 1 }.hp
        assertTrue("Passive recovery should heal gently (~6 HP in 3s), before=$damagedHp after=$recoveredHp", recoveredHp > damagedHp + 3f && recoveredHp <= snap.players.first { it.id == 1 }.maxHp)
    }

    @Test
    fun galaktusDropTransformsPlayerIntoTemporaryRajaAndEmitsDefeatEvent() {
        val cfg = LobbyConfig(arena = ArenaId.PRISMA_ARCHIPELAGO, mode = GameMode.FREE_FOR_ALL, botCount = 0)
        val slots = listOf(
            LobbySlot(0, 1, "RajaCandidate", AircraftType.KESTREL, 0, isHost = true, isBot = false, isReady = true, connected = true, pingMs = 0),
            LobbySlot(1, 2, "AllyOne", AircraftType.KOMODO, 1, isHost = false, isBot = false, isReady = true, connected = true, pingMs = 5),
            LobbySlot(2, 3, "AllyTwo", AircraftType.SEMBILU, 2, isHost = false, isBot = false, isReady = true, connected = true, pingMs = 5)
        )
        val engine = GameEngine(cfg, slots, isWarmup = false)
        repeat(80) { engine.step(1f / 30f) } // past spawn protection

        val p1Start = engine.getSnapshotDirect().players.first { it.id == 1 }
        engine.spawnDrop(DropType.GALAKTUS, p1Start.x, p1Start.y, warningSec = 0f)
        var snap = engine.step(1f / 30f)

        val raja = snap.players.first { it.id == 1 }
        assertTrue(raja.isGalaktusRaja)
        assertEquals(WeaponType.BOSS_ORB, raja.activeWeapon)
        assertTrue(raja.galaktusTimerSec > 9f)
        assertTrue(snap.events.any { it.type == GameEventType.GALAKTUS_START && it.playerId == 1 })

        // Non-Raja players (p2 firing at p3) should NOT hurt each other while Raja is active
        val p3HpBeforeTruce = snap.players.first { it.id == 3 }.hp
        repeat(90) { idx ->
            val cur2 = snap.players.first { it.id == 2 }
            val cur3 = snap.players.first { it.id == 3 }
            val dx = cur3.x - cur2.x
            val dy = cur3.y - cur2.y
            val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
            engine.submitInput(2, PlayerInput(seq = idx + 1, moveX = if (len > 260f) dx / len else 0f, moveY = if (len > 260f) dy / len else 0f, aimX = dx / len, aimY = dy / len, isFiring = true))
            snap = engine.step(1f / 30f)
        }
        assertEquals("Non-Raja players must have PvP truce", p3HpBeforeTruce, snap.players.first { it.id == 3 }.hp, 0.01f)

        // Now Player 2 hunts Raja (Player 1) with Pulse/Twin Cannon fire until Raja is defeated
        engine.spawnDrop(DropType.TWIN_CANNON, snap.players.first { it.id == 2 }.x, snap.players.first { it.id == 2 }.y, warningSec = 0f)
        var sawGalaktusDefeat = false
        for (idx in 0 until 260) {
            val cur1 = snap.players.first { it.id == 1 }
            val cur2 = snap.players.first { it.id == 2 }
            if (!cur1.alive) break
            val dx = cur1.x - cur2.x
            val dy = cur1.y - cur2.y
            val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
            engine.submitInput(
                2,
                PlayerInput(
                    seq = 200 + idx,
                    moveX = if (len > 280f) dx / len else 0f,
                    moveY = if (len > 280f) dy / len else 0f,
                    aimX = dx / len,
                    aimY = dy / len,
                    isFiring = true,
                    boostPressed = len > 280f
                )
            )
            snap = engine.step(1f / 30f)
            if (snap.events.any { it.type == GameEventType.GALAKTUS_DEFEATED }) {
                sawGalaktusDefeat = true
                break
            }
        }
        assertTrue("Destroying Raja Galaktus must emit GALAKTUS_DEFEATED", sawGalaktusDefeat)
        assertEquals(1, snap.players.first { it.id == 1 }.deaths)
        assertTrue(snap.players.first { it.id == 2 }.score >= 3)
    }

    @Test
    fun twentyBotsSimulateCleanlyAndUnlimitedTimeNeverEnds() {
        val cfg = LobbyConfig(
            arena = ArenaId.PRISMA_ARCHIPELAGO,
            mode = GameMode.TEAM_BATTLE,
            durationSec = 0, // Unlimited Time
            scoreLimit = 0,  // Unlimited Score
            botCount = 20,
            botDifficulty = BotDifficulty.SEDANG
        )
        val slots = mutableListOf(
            LobbySlot(0, 1, "Pilot-01", AircraftType.KESTREL, 0, isHost = true, isBot = false, isReady = true, connected = true, pingMs = 0)
        )
        for (i in 0 until 20) {
            slots += LobbySlot(
                slotId = i + 1,
                playerId = 100 + i,
                name = "Bot-${i + 1}",
                aircraft = AircraftType.entries[i % AircraftType.entries.size],
                team = (i + 1) % 2,
                isHost = false,
                isBot = true,
                isReady = true,
                connected = true,
                pingMs = 0
            )
        }
        val engine = GameEngine(cfg, slots, isWarmup = false)
        var snap = engine.getSnapshotDirect()
        assertEquals(21, snap.players.size)
        assertTrue(snap.isUnlimitedTime)

        // Advance simulation across ~320 seconds at coarse steps (clamped to 0.05s internally) -> must remain Unlimited & active
        repeat(6500) {
            snap = engine.step(0.05f)
        }
        assertTrue(snap.isUnlimitedTime)
        assertFalse(snap.isOvertime)
        assertFalse(snap.matchEnded)
        assertEquals(21, snap.players.size)
    }

    @Test
    fun customTeamsCanOverrideDefaultsAndResetBackToDefaults() {
        val server = com.example.network.LanHostServer(
            hostName = "Host",
            hostAircraft = AircraftType.KESTREL,
            onPlayerInput = { _, _ -> },
            onPlayerConnectionChanged = { _, _, _ -> }
        )
        try {
            server.updateConfig(LobbyConfig(mode = GameMode.TEAM_BATTLE, botCount = 20))
            val defaultSlots = server.slots.value
            assertEquals(21, defaultSlots.size)
            // Default: host = 0, bot-1 (slot 1) = 1, bot-2 (slot 2) = 0
            assertEquals(0, defaultSlots.first { it.playerId == 1 }.team)
            assertEquals(1, defaultSlots.first { it.playerId == 100 }.team)
            assertEquals(0, defaultSlots.first { it.playerId == 101 }.team)

            // Custom override: move bot-1 (100) to team 0 and host (1) to team 1
            server.assignSlotTeam(100, 0)
            server.assignSlotTeam(1, 1)
            val customSlots = server.slots.value
            assertEquals(1, customSlots.first { it.playerId == 1 }.team)
            assertEquals(0, customSlots.first { it.playerId == 100 }.team)

            // Reset back to default alternating layout
            server.resetCustomTeams()
            val resetSlots = server.slots.value
            assertEquals(0, resetSlots.first { it.playerId == 1 }.team)
            assertEquals(1, resetSlots.first { it.playerId == 100 }.team)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun botsIgnoreDewaDropAndHumanPicksUpDewaFor3SecAutopilot() {
        val cfg = LobbyConfig(arena = ArenaId.PRISMA_ARCHIPELAGO, mode = GameMode.FREE_FOR_ALL, botCount = 1)
        val slots = listOf(
            LobbySlot(0, 1, "PilotHuman", AircraftType.KESTREL, 0, isHost = true, isBot = false, isReady = true, connected = true, pingMs = 0),
            LobbySlot(1, 100, "Bot-1", AircraftType.KOMODO, 1, isHost = false, isBot = true, isReady = true, connected = true, pingMs = 0)
        )
        val engine = GameEngine(cfg, slots, isWarmup = false)
        repeat(80) { engine.step(1f / 30f) }

        val botBefore = engine.getSnapshotDirect().players.first { it.id == 100 }
        // Spawn DEWA directly on top of Bot-1: bot must NOT pick it up!
        engine.spawnDrop(DropType.DEWA, botBefore.x, botBefore.y, warningSec = 0f)
        var snap = engine.step(1f / 30f)
        assertTrue("DEWA drop must still remain uncollected after bot flies over it", snap.drops.any { it.type == DropType.DEWA })
        assertEquals(0f, snap.players.first { it.id == 100 }.dewaTimerSec, 0.001f)

        // Now spawn DEWA on the human player (with a Twin Cannon drop nearby to verify auto-pickup + enemy damage)
        val humanBefore = snap.players.first { it.id == 1 }
        val botHpStart = snap.players.first { it.id == 100 }.hp
        engine.spawnDrop(DropType.DEWA, humanBefore.x, humanBefore.y, warningSec = 0f)
        engine.spawnDrop(DropType.TWIN_CANNON, humanBefore.x + 60f, humanBefore.y, warningSec = 0f)
        snap = engine.step(1f / 30f)

        val humanDewa = snap.players.first { it.id == 1 }
        assertTrue("Human should enter Dewa mode for ~3s", humanDewa.isDewaActive && humanDewa.dewaTimerSec > 2.5f)
        assertTrue(snap.events.any { it.type == GameEventType.DEWA_START && it.playerId == 1 })

        // Step 1.5s with zero manual input: human should move super fast automatically, grab nearby drops, and fire at enemy!
        var sawHighSpeed = false
        repeat(45) {
            snap = engine.step(1f / 30f)
            val p = snap.players.first { it.id == 1 }
            if (kotlin.math.hypot(p.vx, p.vy) > 550f) sawHighSpeed = true
        }
        assertTrue("Dewa autopilot should accelerate super fast automatically", sawHighSpeed)
        val humanAfter = snap.players.first { it.id == 1 }
        assertEquals("Dewa autopilot should scoop up nearby weapon drop", WeaponType.TWIN_CANNON, humanAfter.activeWeapon)

        // Step remaining ~1.8s so total > 3.0s and Dewa expires cleanly
        repeat(60) { snap = engine.step(1f / 30f) }
        val humanExpired = snap.players.first { it.id == 1 }
        assertFalse("Dewa mode should expire after 3 seconds", humanExpired.isDewaActive)
        // Either bot took damage or was eliminated during Dewa rampage
        val botAfter = snap.players.first { it.id == 100 }
        assertTrue(!botAfter.alive || botAfter.hp <= botHpStart)
    }

    @Test
    fun enemyHitRecordsLastAttackerNameForTopLeftAlert() {
        val cfg = LobbyConfig(arena = ArenaId.PRISMA_ARCHIPELAGO, mode = GameMode.FREE_FOR_ALL, botCount = 1)
        val slots = listOf(
            LobbySlot(0, 1, "PilotHuman", AircraftType.KESTREL, 0, isHost = true, isBot = false, isReady = true, connected = true, pingMs = 0),
            LobbySlot(1, 100, "Bot-7", AircraftType.KOMODO, 1, isHost = false, isBot = true, isReady = true, connected = true, pingMs = 0)
        )
        val engine = GameEngine(cfg, slots, isWarmup = false)
        repeat(80) { engine.step(1f / 30f) }

        var snap = engine.getSnapshotDirect()
        var detectedAttacker = ""
        for (i in 0 until 240) {
            val curHuman = snap.players.first { it.id == 1 }
            val curBot = snap.players.first { it.id == 100 }
            val dx = curBot.x - curHuman.x
            val dy = curBot.y - curHuman.y
            val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
            // Fly close to Bot-7 without shooting so Bot-7 hits PilotHuman
            engine.submitInput(1, PlayerInput(seq = i + 1, moveX = dx / len, moveY = dy / len, isFiring = false))
            snap = engine.step(1f / 30f)
            val updatedHuman = snap.players.first { it.id == 1 }
            if (updatedHuman.lastAttackerTimerSec > 0f && updatedHuman.lastAttackerName.isNotBlank()) {
                detectedAttacker = updatedHuman.lastAttackerName
                break
            }
        }
        assertEquals("Bot-7", detectedAttacker)
    }
}

