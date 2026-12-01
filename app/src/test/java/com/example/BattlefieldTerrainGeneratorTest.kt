package com.example

import com.example.model.ArenaCatalog
import com.example.model.ArenaId
import com.example.model.EnvironmentQuality
import com.example.model.PlayerSettings
import com.example.ui.components.BattlefieldTerrainGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class BattlefieldTerrainGeneratorTest {

    @Test
    fun `environment quality presets expose LOW MEDIUM HIGH ULTRA with valid parameters`() {
        val labels = EnvironmentQuality.entries.map { it.label }
        assertEquals(listOf("LOW", "MEDIUM", "HIGH", "ULTRA"), labels)

        assertEquals(512, EnvironmentQuality.LOW.terrainTexSize)
        assertEquals(768, EnvironmentQuality.MEDIUM.terrainTexSize)
        assertEquals(1024, EnvironmentQuality.HIGH.terrainTexSize)
        assertEquals(1408, EnvironmentQuality.ULTRA.terrainTexSize)

        assertFalse(EnvironmentQuality.LOW.enableBloom)
        assertFalse(EnvironmentQuality.LOW.enableFog)
        assertTrue(EnvironmentQuality.MEDIUM.enableBloom)
        assertFalse(EnvironmentQuality.MEDIUM.enableFog)
        assertTrue(EnvironmentQuality.HIGH.enableBloom)
        assertTrue(EnvironmentQuality.HIGH.enableFog)
        assertTrue(EnvironmentQuality.ULTRA.enableBloom)
        assertTrue(EnvironmentQuality.ULTRA.enableFog)

        assertEquals(EnvironmentQuality.HIGH, PlayerSettings().environmentQuality)
    }

    @Test
    fun `all 10 arenas generate valid deterministic heightmaps and shaded pixels`() {
        for (arenaId in ArenaId.entries) {
            val arena = ArenaCatalog.get(arenaId)
            val data1 = BattlefieldTerrainGenerator.generateRawTerrainData(arena, 128)
            val data2 = BattlefieldTerrainGenerator.generateRawTerrainData(arena, 128)

            assertEquals(128 * 128, data1.heights.size)
            assertEquals(128 * 128, data1.shadows.size)
            assertEquals(128 * 128, data1.pixels.size)

            var minH = Float.POSITIVE_INFINITY
            var maxH = Float.NEGATIVE_INFINITY
            var minShadow = Float.POSITIVE_INFINITY
            val uniqueColors = HashSet<Int>()
            for (i in data1.heights.indices) {
                val h = data1.heights[i]
                val sh = data1.shadows[i]
                assertTrue("Height out of bounds for $arenaId: $h", h in 0f..1f)
                assertTrue("Shadow out of bounds for $arenaId: $sh", sh in 0f..1f)
                assertEquals("Non-deterministic height at $i for $arenaId", h, data2.heights[i], 0.0001f)
                assertEquals("Non-deterministic pixel at $i for $arenaId", data1.pixels[i], data2.pixels[i])
                assertEquals("Pixel must be opaque for $arenaId", 0xFF, (data1.pixels[i] ushr 24) and 0xFF)
                if (h < minH) minH = h
                if (h > maxH) maxH = h
                if (sh < minShadow) minShadow = sh
                uniqueColors.add(data1.pixels[i])
            }

            assertTrue("Expected terrain relief variation for $arenaId (min=$minH, max=$maxH)", maxH - minH > 0.12f)
            assertTrue("Expected ray-marched cast shadows for $arenaId (minShadow=$minShadow)", minShadow < 0.85f)
            assertTrue("Expected rich palette shading for $arenaId (${uniqueColors.size} colors)", uniqueColors.size > 40)
            assertTrue("TERRAIN_VERSION should be upgraded", BattlefieldTerrainGenerator.TERRAIN_VERSION >= 4)
        }
    }

    @Test
    fun `arena collision geometry remains intact across all maps`() {
        for (arenaId in ArenaId.entries) {
            val arena = ArenaCatalog.get(arenaId)
            assertTrue("Arena $arenaId must have obstacles", arena.obstacles.isNotEmpty())
            val obs = arena.obstacles.first()
            assertTrue(arena.isInsideObstacle(obs.x, obs.y))
            val (rx, ry) = arena.resolveCircleCollision(obs.x + 2f, obs.y, 18f)
            val dist = kotlin.math.hypot(rx - obs.x, ry - obs.y)
            assertTrue("Collision resolution failed on $arenaId", dist >= obs.radius + 17.5f)
            assertTrue(arena.segmentHitsObstacle(obs.x - obs.radius - 20f, obs.y, obs.x + obs.radius + 20f, obs.y))
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BattlefieldTerrainBitmapRobolectricTest {

    @Test
    fun `bitmap generation and cache work for all arenas at LOW quality`() {
        for (arenaId in ArenaId.entries) {
            val arena = ArenaCatalog.get(arenaId)
            val bundle = BattlefieldTerrainGenerator.generate(arena, EnvironmentQuality.LOW)
            assertEquals(arenaId, bundle.arenaId)
            assertEquals(EnvironmentQuality.LOW, bundle.quality)
            assertEquals(512, bundle.texSize)
            assertEquals(512, bundle.imageBitmap.width)
            assertEquals(512, bundle.imageBitmap.height)
            assertEquals(bundle, BattlefieldTerrainGenerator.getCached(arenaId, EnvironmentQuality.LOW))
        }
    }
}
