package com.spatialagents.app.spatial

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

/**
 * Kinetic abstract 3D workspace core sculptures displayed at the heart of the Spatial Agents orbit.
 * - [AUTO_WORKSPACE]: Each workspace automatically gets its own signature abstract sculpture
 * - Or lock any individual sculpture: [TORUS_KNOT], [CRYSTAL_PRISM], [GYRO_RINGS], [MONOLITHS]
 */
enum class CoreSculptureOption(
    val id: String,
    val displayName: String,
    val shortLabel: String,
    val subtitle: String,
) {
    AUTO_WORKSPACE(
        id = "auto_workspace",
        displayName = "Auto per Workspace",
        shortLabel = "Auto",
        subtitle = "Each project workspace displays its own unique abstract sculpture",
    ),
    TORUS_KNOT(
        id = "torus_knot",
        displayName = "Torus Knot",
        shortLabel = "Torus Knot",
        subtitle = "Iridescent frosted-porcelain (2,3) trefoil knot + luminous pearl",
    ),
    CRYSTAL_PRISM(
        id = "crystal_prism",
        displayName = "Crystal Prism",
        shortLabel = "Crystal",
        subtitle = "Flat-shaded glacier crystal cluster with 3 orbiting micro-shards",
    ),
    GYRO_RINGS(
        id = "gyro_rings",
        displayName = "Gyro Rings",
        shortLabel = "Gyro Rings",
        subtitle = "Precision nested gimbal rings counter-rotating around a glowing core",
    ),
    MONOLITHS(
        id = "monoliths",
        displayName = "Monoliths",
        shortLabel = "Monoliths",
        subtitle = "5 undulating chamfered porcelain slabs twisting in a kinetic helix",
    );

    companion object {
        val CONCRETE_SCULPTURES: List<CoreSculptureOption> = listOf(
            TORUS_KNOT,
            CRYSTAL_PRISM,
            GYRO_RINGS,
            MONOLITHS,
        )

        fun fromId(id: String?): CoreSculptureOption =
            entries.firstOrNull { it.id == id } ?: AUTO_WORKSPACE
    }
}

object AbstractSculptureCatalog {
    const val ASSET_TORUS_KNOT = "models/sculptures/core_torus_knot.glb"
    const val ASSET_CRYSTAL_PRISM = "models/sculptures/core_crystal_prism.glb"
    const val ASSET_MONOLITH_SLAB = "models/sculptures/monolith_slab.glb"
    const val ASSET_THOUGHT_SHARD = "models/sculptures/thought_shard.glb"
    const val ASSET_RIPPLE_BASE = "models/sculptures/ripple_base.glb"

    fun resolveConcreteSculpture(
        selected: CoreSculptureOption,
        workspacePath: String,
    ): CoreSculptureOption {
        if (selected != CoreSculptureOption.AUTO_WORKSPACE) return selected
        val normalized = workspacePath.trim().lowercase()
        return when {
            normalized.contains("spatial-agents") -> CoreSculptureOption.TORUS_KNOT
            normalized.contains("herdr") -> CoreSculptureOption.CRYSTAL_PRISM
            normalized.isBlank() -> CoreSculptureOption.TORUS_KNOT
            else -> {
                val idx = abs(normalized.hashCode()) % CoreSculptureOption.CONCRETE_SCULPTURES.size
                CoreSculptureOption.CONCRETE_SCULPTURES[idx]
            }
        }
    }
}

/**
 * Process-wide controller for the abstract 3D workspace sculpture & ambient layers
 * (Thought Shards, Role Halos, Cloud Crystal Ripple Base), persisted on-device.
 */
object CoreSculptureController {
    private const val PREFS_NAME = "spatial_agents_abstract_3d"
    private const val KEY_CORE_ID = "core_sculpture_id"
    private const val KEY_SHARDS = "show_thought_shards"
    private const val KEY_HALOS = "show_role_halos"
    private const val KEY_BASE = "show_ripple_base"

    private val _coreStyle = MutableStateFlow(CoreSculptureOption.AUTO_WORKSPACE)
    val coreStyle: StateFlow<CoreSculptureOption> = _coreStyle.asStateFlow()

    private val _showThoughtShards = MutableStateFlow(true)
    val showThoughtShards: StateFlow<Boolean> = _showThoughtShards.asStateFlow()

    private val _showRoleHalos = MutableStateFlow(true)
    val showRoleHalos: StateFlow<Boolean> = _showRoleHalos.asStateFlow()

    private val _showRippleBase = MutableStateFlow(true)
    val showRippleBase: StateFlow<Boolean> = _showRippleBase.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _coreStyle.value = CoreSculptureOption.fromId(prefs.getString(KEY_CORE_ID, CoreSculptureOption.AUTO_WORKSPACE.id))
        _showThoughtShards.value = prefs.getBoolean(KEY_SHARDS, true)
        _showRoleHalos.value = prefs.getBoolean(KEY_HALOS, true)
        _showRippleBase.value = prefs.getBoolean(KEY_BASE, true)
    }

    fun selectCore(option: CoreSculptureOption) {
        _coreStyle.value = option
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putString(KEY_CORE_ID, option.id)?.apply()
    }

    fun toggleThoughtShards() {
        val next = !_showThoughtShards.value
        _showThoughtShards.value = next
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(KEY_SHARDS, next)?.apply()
    }

    fun toggleRoleHalos() {
        val next = !_showRoleHalos.value
        _showRoleHalos.value = next
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(KEY_HALOS, next)?.apply()
    }

    fun toggleRippleBase() {
        val next = !_showRippleBase.value
        _showRippleBase.value = next
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(KEY_BASE, next)?.apply()
    }
}
