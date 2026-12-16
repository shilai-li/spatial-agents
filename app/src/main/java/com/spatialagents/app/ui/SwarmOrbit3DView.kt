package com.spatialagents.app.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.layout.Box3D
import com.pico.spatial.ui.foundation.layout.requiredDepth
import com.spatialagents.app.backend.AgentSession
import com.spatialagents.app.backend.OrbitSlotAssignment
import com.spatialagents.app.spatial.AbstractSculptureCatalog
import com.spatialagents.app.spatial.BotStyleController
import com.spatialagents.app.spatial.CoreSculptureController
import com.spatialagents.app.spatial.SwarmOrbit3DScene
import kotlinx.coroutines.delay
import kotlin.math.PI

/**
 * Embedded 3D Volumetric-style orbital stage living directly inside the 2D Planar Hub window.
 * Delegates all 3D geometry & living bot animations to [SwarmOrbit3DScene] so the Hub stage,
 * freestanding Desk Orbit sculpture, and Full Space MR Room Mode stay 100% consistent.
 */
@Composable
fun SwarmOrbit3DView(
    slots: List<OrbitSlotAssignment?>,
    agentsById: Map<String, AgentSession>,
    focusedSlotIndex: Int?,
    isTeamRunning: Boolean,
    isDragHovering: Boolean,
    workspacePath: String = "",
    isOccluded: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val selectedBotStyle by BotStyleController.style.collectAsState()
    val selectedCoreStyle by CoreSculptureController.coreStyle.collectAsState()
    val showThoughtShards by CoreSculptureController.showThoughtShards.collectAsState()
    val showRoleHalos by CoreSculptureController.showRoleHalos.collectAsState()
    val showRippleBase by CoreSculptureController.showRippleBase.collectAsState()

    val activeCore = remember(selectedCoreStyle, workspacePath) {
        AbstractSculptureCatalog.resolveConcreteSculpture(selectedCoreStyle, workspacePath)
    }

    var orbitScene by remember { mutableStateOf<SwarmOrbit3DScene?>(null) }
    var orbitAngle by remember { mutableFloatStateOf(0.45f) }
    var lifeClockSec by remember { mutableFloatStateOf(0f) }

    // Immediately hide the 3D orbit whenever a 2D modal overlay (SSH Host Profile / Bot Picker) is open
    // so 3D entities extruded forward in +Z never poke through or overlap the dialog.
    LaunchedEffect(orbitScene, isOccluded) {
        orbitScene?.root?.enabled = !isOccluded
    }

    // Smooth ~30 FPS orbital motion & living eye/body animation; pauses while occluded by a modal dialog.
    LaunchedEffect(isTeamRunning, isDragHovering, isOccluded) {
        if (isOccluded) return@LaunchedEffect
        while (true) {
            delay(33L)
            val step = when {
                isDragHovering -> 0.005f
                isTeamRunning -> 0.019f
                else -> 0.0085f
            }
            orbitAngle = (orbitAngle + step) % (PI.toFloat() * 2f)
            lifeClockSec += 0.033f
        }
    }

    Box3D(modifier = modifier.requiredDepth(240.dp)) {
        val currentOrbitAngle = orbitAngle
        val currentClockSec = lifeClockSec
        val occludedNow = isOccluded
        val coreNow = activeCore
        val shardsOn = showThoughtShards
        val halosOn = showRoleHalos
        val baseOn = showRippleBase

        SpatialView(
            modifier = Modifier
                .fillMaxSize()
                .requiredDepth(240.dp),
            update = { _, _ ->
                val scene = orbitScene ?: return@SpatialView
                scene.root.enabled = !occludedNow
                if (occludedNow) return@SpatialView

                scene.update(
                    context = context,
                    orbitAngleRad = currentOrbitAngle,
                    clockSec = currentClockSec,
                    slots = slots,
                    agentsById = agentsById,
                    focusedSlotIndex = focusedSlotIndex,
                    selectedBotStyle = selectedBotStyle,
                    activeCore = coreNow,
                    isTeamRunning = isTeamRunning,
                    isDragHovering = isDragHovering,
                    showThoughtShards = shardsOn,
                    showRoleHalos = halosOn,
                    showRippleBase = baseOn,
                )
            },
        ) { content, _ ->
            val scene = SwarmOrbit3DScene.create(
                context = context,
                tabletopMode = false,
                scale = 1.0f,
                attachLights = true,
            )
            content.addEntity(scene.root)
            orbitScene = scene
        }
    }
}
