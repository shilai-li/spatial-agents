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
    fun all25BlobStylesHaveUniqueIdsAndValidGlbPaths() {
        assertEquals(25, BotStyleOption.ALL_BLOB_STYLES.size)
        val ids = BotStyleOption.ALL_BLOB_STYLES.map { it.id }.toSet()
        val paths = BotStyleOption.ALL_BLOB_STYLES.mapNotNull { it.assetPath }.toSet()
        assertEquals(25, ids.size)
        assertEquals(25, paths.size)
        assertTrue(paths.all { it.startsWith("models/bots/bot_") && it.endsWith(".glb") })
        assertTrue(BotStyleOption.ALL_BLOB_STYLES.containsAll(BotStyleOption.TEN_BLOB_STYLES))
        assertEquals("models/bots/bot_11_peach_dumpling.glb", BotStyleOption.PEACH_DUMPLING.assetPath)
        assertEquals("models/bots/bot_25_plum_owl.glb", BotStyleOption.PLUM_OWL.assetPath)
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
        assertEquals(BotStyleOption.PEACH_DUMPLING, BotStyleOption.fromId("bot_11_peach_dumpling"))
        assertEquals(BotStyleOption.EMERALD_SPROUT, BotStyleOption.fromId("bot_20_emerald_sprout"))
        assertEquals(BotStyleOption.PLUM_OWL, BotStyleOption.fromId("bot_25_plum_owl"))

        assertEquals(
            "models/bots/bot_03_violet_star.glb",
            BotStyleCatalog.resolveAssetPath(
                selectedStyle = BotStyleOption.SWARM_BLOBS,
                agentName = "Docs & Reviewer",
                agentRole = "Architecture & PR Check",
            ),
        )
    }

    @Test
    fun orchestratorAndAllSubagentsAlwaysReceiveDistinct3DModels() {
        val stylesToTest = listOf(
            BotStyleOption.SWARM_BLOBS,
            BotStyleOption.BLUE_CLOUD,
            BotStyleOption.CUTE_DOT,
            BotStyleOption.PEACH_DUMPLING,
            BotStyleOption.PLUM_OWL,
        )
        for (style in stylesToTest) {
            val used = mutableSetOf<String>()
            val orch = BotStyleCatalog.resolveOrchestratorAssetPath(style)
            used.add(orch)

            val subagentRoles = listOf(
                AgentRolePreset.ARCHITECT,
                AgentRolePreset.BUILDER,
                AgentRolePreset.QA,
                AgentRolePreset.REVIEWER,
            )
            val resolvedSubs = subagentRoles.map { role ->
                BotStyleCatalog.resolveUniqueSubagentAssetPath(
                    selectedStyle = style,
                    role = role,
                    usedAssets = used,
                )
            }

            assertTrue("No subagent may duplicate Orchestrator ($orch)", resolvedSubs.none { it == orch })
            assertEquals("All 4 subagents must have distinct 3D models", 4, resolvedSubs.toSet().size)
            assertEquals("Orchestrator + 4 subagents = 5 unique models", 5, used.size)
        }
    }

    @Test
    fun largeSwarmUsesAll25DistinctBlobModelsWithoutCollisions() {
        val used = mutableSetOf<String>()
        val orch = BotStyleCatalog.resolveOrchestratorAssetPath(BotStyleOption.SWARM_BLOBS)
        used.add(orch)

        val roles = AgentRolePreset.entries
        val resolvedSubs = (0 until 24).map { idx ->
            BotStyleCatalog.resolveUniqueSubagentAssetPath(
                selectedStyle = BotStyleOption.SWARM_BLOBS,
                role = roles[idx % roles.size],
                usedAssets = used,
                agentId = "agent-$idx",
            )
        }

        assertTrue("No subagent may duplicate Orchestrator ($orch)", resolvedSubs.none { it == orch })
        assertEquals("24 subagents must each have a distinct 3D model", 24, resolvedSubs.toSet().size)
        assertEquals("Orchestrator + 24 subagents = 25 unique models", 25, used.size)
    }
}
