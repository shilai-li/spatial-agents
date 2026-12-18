package com.spatialagents.app.spatial

import android.content.Context
import com.spatialagents.app.backend.AgentRolePreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

/**
 * Available 3D Bot styles bundled in the APK:
 * - [SWARM_BLOBS]: Grok-style role-matched squishy 3D shapes (Cloud, Pink Orb, Orange Tri, Violet Star, Silver Drop, etc.)
 * - [CUTE_DOT]: Original pearl Cute Dot orb (`models/agent_pod.glb`)
 * - 25 individual Grok-style squishy 3D bot shapes (`models/bots/bot_01_*.glb` .. `bot_25_*.glb`)
 */
enum class BotStyleOption(
    val id: String,
    val displayName: String,
    val shortLabel: String,
    val subtitle: String,
    val assetPath: String?,
    val accentHex: Long,
) {
    SWARM_BLOBS(
        id = "swarm_blobs",
        displayName = "Swarm Blobs (Mix)",
        shortLabel = "Swarm Blobs",
        subtitle = "Each role gets its own Grok-style squishy shape",
        assetPath = null,
        accentHex = 0xFFFF1478L,
    ),
    CUTE_DOT(
        id = "cute_dot",
        displayName = "Cute Dot",
        shortLabel = "Cute Dot",
        subtitle = "Classic pearl orb with visor, blush & top halo",
        assetPath = AgentPod3D.DEFAULT_GLB_ASSET_PATH,
        accentHex = 0xFF38BDF8L,
    ),
    PINK_ORB(
        id = "bot_01_pink_orb",
        displayName = "1. Pink Orb",
        shortLabel = "Pink Orb",
        subtitle = "Plump hot-pink mochi sphere · pill eyes",
        assetPath = "models/bots/bot_01_pink_orb.glb",
        accentHex = 0xFFFF1478L,
    ),
    BLUE_CLOUD(
        id = "bot_02_blue_cloud",
        displayName = "2. Blue Cloud",
        shortLabel = "Blue Cloud",
        subtitle = "Fluffy scalloped azure cloud · pill eyes",
        assetPath = "models/bots/bot_02_blue_cloud.glb",
        accentHex = 0xFF1688FFL,
    ),
    VIOLET_STAR(
        id = "bot_03_violet_star",
        displayName = "3. Violet Star",
        shortLabel = "Violet Star",
        subtitle = "Puffy 4-point clover star · happy ^ ^ eyes",
        assetPath = "models/bots/bot_03_violet_star.glb",
        accentHex = 0xFF9B70FFL,
    ),
    ORANGE_TRI(
        id = "bot_04_orange_tri",
        displayName = "4. Orange Triangle",
        shortLabel = "Orange Tri",
        subtitle = "Chubby rounded tangerine triangle · pill eyes",
        assetPath = "models/bots/bot_04_orange_tri.glb",
        accentHex = 0xFFFF780AL,
    ),
    SILVER_DROP(
        id = "bot_05_silver_drop",
        displayName = "5. Silver Drop",
        shortLabel = "Silver Drop",
        subtitle = "Smooth cool-slate teardrop · sleepy - - eyes",
        assetPath = "models/bots/bot_05_silver_drop.glb",
        accentHex = 0xFF858B94L,
    ),
    MINT_HEART(
        id = "bot_06_mint_heart",
        displayName = "6. Mint Heart",
        shortLabel = "Mint Heart",
        subtitle = "Plump fresh-mint heart · happy ^ ^ eyes",
        assetPath = "models/bots/bot_06_mint_heart.glb",
        accentHex = 0xFF1AD99AL,
    ),
    SUNNY_DAISY(
        id = "bot_07_sunny_flower",
        displayName = "7. Sunny Daisy",
        shortLabel = "Sunny Daisy",
        subtitle = "Warm buttercup 5-petal blossom · pill eyes",
        assetPath = "models/bots/bot_07_sunny_flower.glb",
        accentHex = 0xFFFFC414L,
    ),
    CORAL_BEAN(
        id = "bot_08_coral_bean",
        displayName = "8. Coral Bean",
        shortLabel = "Coral Bean",
        subtitle = "Squishy coral jelly bean · tilted pill eyes",
        assetPath = "models/bots/bot_08_coral_bean.glb",
        accentHex = 0xFFFF5C58L,
    ),
    CYAN_HEX(
        id = "bot_09_cyan_hexagon",
        displayName = "9. Cyan Hexagon",
        shortLabel = "Cyan Hex",
        subtitle = "Inflated electric-aqua gem cushion · pill eyes",
        assetPath = "models/bots/bot_09_cyan_hexagon.glb",
        accentHex = 0xFF00C8E8L,
    ),
    INDIGO_MOON(
        id = "bot_10_indigo_moon",
        displayName = "10. Indigo Moon",
        shortLabel = "Indigo Moon",
        subtitle = "Dreamy periwinkle crescent + star orb · sleepy eyes",
        assetPath = "models/bots/bot_10_indigo_moon.glb",
        accentHex = 0xFF5B6BFFL,
    ),
    PEACH_DUMPLING(
        id = "bot_11_peach_dumpling",
        displayName = "11. Peach Dumpling",
        shortLabel = "Peach Dumpling",
        subtitle = "Plump warm-peach mochi bao bun · happy ^ ^ eyes",
        assetPath = "models/bots/bot_11_peach_dumpling.glb",
        accentHex = 0xFFFF9E7DL,
    ),
    LIME_CLOVER(
        id = "bot_12_lime_clover",
        displayName = "12. Lime Clover",
        shortLabel = "Lime Clover",
        subtitle = "Chubby 3-leaf lucky lime clover · pill eyes",
        assetPath = "models/bots/bot_12_lime_clover.glb",
        accentHex = 0xFF4ADE80L,
    ),
    BERRY_GHOST(
        id = "bot_13_berry_ghost",
        displayName = "13. Berry Ghost",
        shortLabel = "Berry Ghost",
        subtitle = "Scalloped-hem lavender-berry ghostie · pill eyes",
        assetPath = "models/bots/bot_13_berry_ghost.glb",
        accentHex = 0xFFC084FCL,
    ),
    LEMON_STARFISH(
        id = "bot_14_lemon_starfish",
        displayName = "14. Lemon Starfish",
        shortLabel = "Lemon Starfish",
        subtitle = "Plump 5-arm lemon-yellow starfish · happy ^ ^ eyes",
        assetPath = "models/bots/bot_14_lemon_starfish.glb",
        accentHex = 0xFFFDE047L,
    ),
    SKY_WHALE(
        id = "bot_15_sky_whale",
        displayName = "15. Sky Whale",
        shortLabel = "Sky Whale",
        subtitle = "Chubby sky-blue baby whale-pebble · pill eyes",
        assetPath = "models/bots/bot_15_sky_whale.glb",
        accentHex = 0xFF38BDF8L,
    ),
    ROSE_TULIP(
        id = "bot_16_rose_tulip",
        displayName = "16. Rose Tulip",
        shortLabel = "Rose Tulip",
        subtitle = "Soft rose-pink 3-petal tulip puff · pill eyes",
        assetPath = "models/bots/bot_16_rose_tulip.glb",
        accentHex = 0xFFFB7185L,
    ),
    TEAL_DIAMOND(
        id = "bot_17_teal_diamond",
        displayName = "17. Teal Diamond",
        shortLabel = "Teal Diamond",
        subtitle = "Squishy aqua-teal rounded lozenge · tilted pill eyes",
        assetPath = "models/bots/bot_17_teal_diamond.glb",
        accentHex = 0xFF2DD4BFL,
    ),
    APRICOT_CAT(
        id = "bot_18_apricot_cat",
        displayName = "18. Apricot Cat",
        shortLabel = "Apricot Cat",
        subtitle = "Round apricot mochi orb with cat ears · happy ^ ^ eyes",
        assetPath = "models/bots/bot_18_apricot_cat.glb",
        accentHex = 0xFFFB923CL,
    ),
    PERIWINKLE_PILL(
        id = "bot_19_periwinkle_pill",
        displayName = "19. Periwinkle Pill",
        shortLabel = "Periwinkle Pill",
        subtitle = "Chubby marshmallow periwinkle capsule · sleepy - - eyes",
        assetPath = "models/bots/bot_19_periwinkle_pill.glb",
        accentHex = 0xFF818CF8L,
    ),
    EMERALD_SPROUT(
        id = "bot_20_emerald_sprout",
        displayName = "20. Emerald Sprout",
        shortLabel = "Emerald Sprout",
        subtitle = "Plump emerald pebble with tiny top sprout · pill eyes",
        assetPath = "models/bots/bot_20_emerald_sprout.glb",
        accentHex = 0xFF10B981L,
    ),
    MAGENTA_BUTTERFLY(
        id = "bot_21_magenta_butterfly",
        displayName = "21. Magenta Butterfly",
        shortLabel = "Butterfly",
        subtitle = "Puffy magenta 2-wing butterfly cushion · happy ^ ^ eyes",
        assetPath = "models/bots/bot_21_magenta_butterfly.glb",
        accentHex = 0xFFE879F9L,
    ),
    GOLD_CROWN(
        id = "bot_22_gold_crown",
        displayName = "22. Gold Crown",
        shortLabel = "Gold Crown",
        subtitle = "Chubby golden-amber 3-peak crown puff · pill eyes",
        assetPath = "models/bots/bot_22_gold_crown.glb",
        accentHex = 0xFFFBBF24L,
    ),
    ICE_PENGUIN(
        id = "bot_23_ice_penguin",
        displayName = "23. Ice Penguin",
        shortLabel = "Ice Penguin",
        subtitle = "Glacier-ice pear pebble with flipper nubs · pill eyes",
        assetPath = "models/bots/bot_23_ice_penguin.glb",
        accentHex = 0xFF67E8F9L,
    ),
    CRIMSON_APPLE(
        id = "bot_24_crimson_apple",
        displayName = "24. Crimson Apple",
        shortLabel = "Crimson Apple",
        subtitle = "Plump dimpled candy-apple red cushion · happy ^ ^ eyes",
        assetPath = "models/bots/bot_24_crimson_apple.glb",
        accentHex = 0xFFF43F5EL,
    ),
    PLUM_OWL(
        id = "bot_25_plum_owl",
        displayName = "25. Plum Owl",
        shortLabel = "Plum Owl",
        subtitle = "Rounded plum-purple cushion with ear tufts · sleepy - - eyes",
        assetPath = "models/bots/bot_25_plum_owl.glb",
        accentHex = 0xFFA855F7L,
    );

    companion object {
        val TEN_BLOB_STYLES: List<BotStyleOption> = listOf(
            PINK_ORB,
            BLUE_CLOUD,
            VIOLET_STAR,
            ORANGE_TRI,
            SILVER_DROP,
            MINT_HEART,
            SUNNY_DAISY,
            CORAL_BEAN,
            CYAN_HEX,
            INDIGO_MOON,
        )

        val ALL_BLOB_STYLES: List<BotStyleOption> = TEN_BLOB_STYLES + listOf(
            PEACH_DUMPLING,
            LIME_CLOVER,
            BERRY_GHOST,
            LEMON_STARFISH,
            SKY_WHALE,
            ROSE_TULIP,
            TEAL_DIAMOND,
            APRICOT_CAT,
            PERIWINKLE_PILL,
            EMERALD_SPROUT,
            MAGENTA_BUTTERFLY,
            GOLD_CROWN,
            ICE_PENGUIN,
            CRIMSON_APPLE,
            PLUM_OWL,
        )

        fun fromId(id: String?): BotStyleOption =
            entries.firstOrNull { it.id == id } ?: SWARM_BLOBS
    }
}

/**
 * Pure-Kotlin resolver mapping [BotStyleOption] + role/agent metadata to the exact bundled `.glb`
 * asset path so all selection logic is JVM unit-testable.
 */
object BotStyleCatalog {

    fun optionForAssetPath(assetPath: String): BotStyleOption? =
        BotStyleOption.entries.firstOrNull { it.assetPath == assetPath }

    fun cleanBotDisplayName(option: BotStyleOption): String =
        option.displayName.replace(Regex("^\\d+\\.\\s*"), "").trim().ifEmpty { option.shortLabel }

    /**
     * Resolves a [BotStyleOption] by its clean display name (e.g. `"Blue Cloud"` or `"2. Blue Cloud"`).
     */
    fun optionForBotDisplayName(botName: String): BotStyleOption? {
        val clean = botName.trim().replace(Regex("^\\d+\\.\\s*"), "")
        if (clean.isEmpty()) return null
        return BotStyleOption.ALL_BLOB_STYLES.firstOrNull { opt ->
            cleanBotDisplayName(opt).equals(clean, ignoreCase = true)
        }
    }

    /**
     * Resolves a [BotStyleOption] from a sanitized `herdr-core` pane name (e.g. `"blue-cloud"`,
     * `"orange-triangle-2"`), returning `null` for plain shells or non-bot terminals.
     */
    fun optionForPaneName(paneName: String): BotStyleOption? {
        val normalized = paneName.trim().lowercase()
        if (normalized.isEmpty()) return null
        val baseSlug = normalized.replace(Regex("-\\d+$"), "")
        return BotStyleOption.ALL_BLOB_STYLES.firstOrNull { opt ->
            val slug = com.spatialagents.app.backend.TeamOrbitHelper.sanitizeBotPaneName(cleanBotDisplayName(opt))
            slug == normalized || slug == baseSlug
        }
    }

    fun assetPathForRole(role: AgentRolePreset): String = when (role) {
        AgentRolePreset.ARCHITECT -> BotStyleOption.BLUE_CLOUD.assetPath!!
        AgentRolePreset.BUILDER -> BotStyleOption.PINK_ORB.assetPath!!
        AgentRolePreset.QA -> BotStyleOption.ORANGE_TRI.assetPath!!
        AgentRolePreset.REVIEWER -> BotStyleOption.VIOLET_STAR.assetPath!!
        AgentRolePreset.RESEARCHER -> BotStyleOption.SILVER_DROP.assetPath!!
    }

    fun resolveAssetPath(
        selectedStyle: BotStyleOption,
        role: AgentRolePreset? = null,
        agentId: String? = null,
        agentName: String? = null,
        agentRole: String? = null,
    ): String {
        // Direct single-style choice (Cute Dot or any of the 25 individual bots)
        selectedStyle.assetPath?.let { return it }

        // SWARM_BLOBS role-matched mix
        if (role != null) {
            return assetPathForRole(role)
        }
        val text = "${agentName.orEmpty()} ${agentRole.orEmpty()}".lowercase()
        return when {
            text.contains("review") || text.contains("doc") || text.contains("audit") ->
                BotStyleOption.VIOLET_STAR.assetPath!!
            text.contains("qa") || text.contains("test") || text.contains("verify") ->
                BotStyleOption.ORANGE_TRI.assetPath!!
            text.contains("architect") || text.contains("refactor") || text.contains("plan") ->
                BotStyleOption.BLUE_CLOUD.assetPath!!
            text.contains("research") || text.contains("explore") ->
                BotStyleOption.SILVER_DROP.assetPath!!
            text.contains("build") || text.contains("release") || text.contains("deploy") ->
                BotStyleOption.PINK_ORB.assetPath!!
            !agentId.isNullOrBlank() -> {
                val idx = abs(agentId.hashCode()) % BotStyleOption.ALL_BLOB_STYLES.size
                BotStyleOption.ALL_BLOB_STYLES[idx].assetPath!!
            }
            else -> BotStyleOption.PINK_ORB.assetPath!!
        }
    }

    /**
     * Resolves the exclusive hero 3D model for the **Center Orchestrator**.
     * In [BotStyleOption.SWARM_BLOBS], the Center Orchestrator uses the iconic plump Hot-Pink Orb
     * (matching the center hero silhouette), while explicit style choices assign that hero model
     * to the Orchestrator so subagents remain visually distinct.
     */
    fun resolveOrchestratorAssetPath(selectedStyle: BotStyleOption): String {
        return selectedStyle.assetPath ?: BotStyleOption.PINK_ORB.assetPath!!
    }

    /**
     * Resolves a guaranteed-unique 3D model path for an outer subagent slot, ensuring:
     * 1. No subagent ever shares the same 3D model as the **Center Orchestrator**.
     * 2. No two subagents in the same constellation ever share the same 3D model.
     *
     * Adds the chosen asset path into [usedAssets] before returning it.
     */
    fun resolveUniqueSubagentAssetPath(
        selectedStyle: BotStyleOption,
        role: AgentRolePreset,
        usedAssets: MutableSet<String>,
        agentId: String? = null,
        agentName: String? = null,
        agentRole: String? = null,
    ): String {
        val preferred = if (selectedStyle == BotStyleOption.SWARM_BLOBS) {
            resolveAssetPath(
                selectedStyle = BotStyleOption.SWARM_BLOBS,
                role = role,
                agentId = agentId,
                agentName = agentName,
                agentRole = agentRole,
            )
        } else {
            // Even when a specific hero style is selected for the Orchestrator, keep subagents
            // distinct by starting from their role-matched shape.
            assetPathForRole(role)
        }

        if (preferred !in usedAssets) {
            usedAssets.add(preferred)
            return preferred
        }

        // Deterministic distinct fallback order from our 25-bot catalog (vibrant varied shapes first)
        val fallbackPool = listOf(
            BotStyleOption.MINT_HEART,
            BotStyleOption.SUNNY_DAISY,
            BotStyleOption.CYAN_HEX,
            BotStyleOption.CORAL_BEAN,
            BotStyleOption.INDIGO_MOON,
            BotStyleOption.PEACH_DUMPLING,
            BotStyleOption.LIME_CLOVER,
            BotStyleOption.BERRY_GHOST,
            BotStyleOption.LEMON_STARFISH,
            BotStyleOption.SKY_WHALE,
            BotStyleOption.ROSE_TULIP,
            BotStyleOption.TEAL_DIAMOND,
            BotStyleOption.APRICOT_CAT,
            BotStyleOption.PERIWINKLE_PILL,
            BotStyleOption.EMERALD_SPROUT,
            BotStyleOption.MAGENTA_BUTTERFLY,
            BotStyleOption.GOLD_CROWN,
            BotStyleOption.ICE_PENGUIN,
            BotStyleOption.CRIMSON_APPLE,
            BotStyleOption.PLUM_OWL,
            BotStyleOption.BLUE_CLOUD,
            BotStyleOption.ORANGE_TRI,
            BotStyleOption.VIOLET_STAR,
            BotStyleOption.SILVER_DROP,
            BotStyleOption.PINK_ORB,
        ).mapNotNull { it.assetPath }

        val distinct = fallbackPool.firstOrNull { it !in usedAssets } ?: preferred
        usedAssets.add(distinct)
        return distinct
    }
}

/**
 * Process-wide 3D Bot Style controller shared across the 2D+3D Orbit Hub, Volumetric 3D Pods,
 * and Full Space MR Room Mode, persisted on-device in SharedPreferences.
 */
object BotStyleController {
    private const val PREFS_NAME = "spatial_agents_bot_style"
    private const val KEY_STYLE_ID = "selected_bot_style_id"

    private val _style = MutableStateFlow(BotStyleOption.SWARM_BLOBS)
    val style: StateFlow<BotStyleOption> = _style.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        val saved = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_STYLE_ID, BotStyleOption.SWARM_BLOBS.id)
        _style.value = BotStyleOption.fromId(saved)
    }

    fun select(option: BotStyleOption) {
        _style.value = option
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putString(KEY_STYLE_ID, option.id)
            ?.apply()
    }
}
