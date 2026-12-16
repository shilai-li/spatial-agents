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
 * - 10 individual Grok-style squishy 3D bot shapes (`models/bots/bot_01_*.glb` .. `bot_10_*.glb`)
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

        fun fromId(id: String?): BotStyleOption =
            entries.firstOrNull { it.id == id } ?: SWARM_BLOBS
    }
}

/**
 * Pure-Kotlin resolver mapping [BotStyleOption] + role/agent metadata to the exact bundled `.glb`
 * asset path so all selection logic is JVM unit-testable.
 */
object BotStyleCatalog {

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
        // Direct single-style choice (Cute Dot or any of the 10 individual bots)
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
                val idx = abs(agentId.hashCode()) % BotStyleOption.TEN_BLOB_STYLES.size
                BotStyleOption.TEN_BLOB_STYLES[idx].assetPath!!
            }
            else -> BotStyleOption.PINK_ORB.assetPath!!
        }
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
