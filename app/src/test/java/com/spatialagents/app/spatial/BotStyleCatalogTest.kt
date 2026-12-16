package com.spatialagents.app.spatial

import com.spatialagents.app.backend.AgentRolePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BotStyleCatalogTest {

    @Test
    fun tenBlobStylesHaveUniqueIdsAndValidGlbPaths() {
        assertEquals(10, BotStyleOption.TEN_BLOB_STYLES.size)
        val ids = BotStyleOption.TEN_BLOB_STYLES.map { it.id }.toSet()
        val paths = BotStyleOption.TEN_BLOB_STYLES.mapNotNull { it.assetPath }.toSet()
        assertEquals(10, ids.size)
        assertEquals(10, paths.size)
        assertTrue(paths.all { it.startsWith("models/bots/bot_") && it.endsWith(".glb") })
    }

    @Test
    fun swarmBlobsResolvesDistinctRoleShapesAndExplicitStylesOverride() {
        assertEquals(
            "models/bots/bot_02_blue_cloud.glb",
            BotStyleCatalog.resolveAssetPath(BotStyleOption.SWARM_BLOBS, role = AgentRolePreset.ARCHITECT),
        )
        assertEquals(
            "models/bots/bot_01_pink_orb.glb",
            BotStyleCatalog.resolveAssetPath(BotStyleOption.SWARM_BLOBS, role = AgentRolePreset.BUILDER),
        )
        assertEquals(
            "models/bots/bot_04_orange_tri.glb",
            BotStyleCatalog.resolveAssetPath(BotStyleOption.SWARM_BLOBS, role = AgentRolePreset.QA),
        )
        assertEquals(
            "models/bots/bot_03_violet_star.glb",
            BotStyleCatalog.resolveAssetPath(BotStyleOption.SWARM_BLOBS, role = AgentRolePreset.REVIEWER),
        )
        assertEquals(
            "models/bots/bot_05_silver_drop.glb",
            BotStyleCatalog.resolveAssetPath(BotStyleOption.SWARM_BLOBS, role = AgentRolePreset.RESEARCHER),
        )

        // Explicit choice overrides role
        assertEquals(
            "models/bots/bot_06_mint_heart.glb",
            BotStyleCatalog.resolveAssetPath(BotStyleOption.MINT_HEART, role = AgentRolePreset.ARCHITECT),
        )
        assertEquals(
            AgentPod3D.DEFAULT_GLB_ASSET_PATH,
            BotStyleCatalog.resolveAssetPath(BotStyleOption.CUTE_DOT, role = AgentRolePreset.QA),
        )
    }

    @Test
    fun fromIdDefaultsToSwarmBlobsAndNameFallbackWorks() {
        assertEquals(BotStyleOption.SWARM_BLOBS, BotStyleOption.fromId("unknown"))
        assertEquals(BotStyleOption.INDIGO_MOON, BotStyleOption.fromId("bot_10_indigo_moon"))

        assertEquals(
            "models/bots/bot_03_violet_star.glb",
            BotStyleCatalog.resolveAssetPath(
                selectedStyle = BotStyleOption.SWARM_BLOBS,
                agentName = "Docs & Reviewer",
                agentRole = "Architecture & PR Check",
            ),
        )
    }
}
