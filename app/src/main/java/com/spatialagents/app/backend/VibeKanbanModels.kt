package com.spatialagents.app.backend

/**
 * Four-lane Vibe Kanban workflow with physical stereo Z-depth stepping in PICO OS 6.3:
 * - [PLAN]: flat backlog (`0dp`) — clean 2D cards waiting for a 3D bot from the top bench
 * - [CODING]: active worktrees (`+12dp`) — 3D bot perched on the card shoulder
 * - [REVIEW]: decision gate (`+28dp`) — lifted closest to the user; 3D bot steps forward with beacon
 * - [SHIPPED]: merged/completed (`0dp`) — settled flat 2D history with zero 3D clutter
 */
enum class KanbanColumn(
    val id: String,
    val zElevationDp: Int,
) {
    PLAN("plan", 0),
    CODING("coding", 12),
    REVIEW("review", 28),
    SHIPPED("shipped", 0),
}

/**
 * Single worktree task card on the 3D Spatial Vibe Kanban board.
 */
data class KanbanTicket(
    val id: String,
    val title: String,
    val workspacePath: String,
    val worktreeLabel: String,
    val column: KanbanColumn,
    val assignedSlotIndex: Int? = null,
    val assignedRole: AgentRolePreset? = null,
    val assignedRuntime: AgentRuntimeOption? = null,
    val boundAgentId: String? = null,
    val diffStatLabel: String = "Queued",
    val progressPercent: Int = 0,
    val isError: Boolean = false,
    val pendingCommand: String? = null,
    val isManualSeed: Boolean = false,
    val updatedAtMs: Long = 0L,
)

/**
 * Snapshot summary of Kanban column counts for the Desk Kanban Totem and HUD badges.
 */
data class KanbanStageCounts(
    val planCount: Int = 0,
    val codingCount: Int = 0,
    val reviewCount: Int = 0,
    val shippedCount: Int = 0,
) {
    val activeBotCards: Int get() = codingCount + reviewCount
}

/**
 * Pure-Kotlin state engine backing the 3D Spatial Vibe Kanban board.
 *
 * Bridges both offline [DemoAgentBackend] and live SSH [HerdrCoreBackend] sessions into the
 * 4-lane Vibe Kanban workflow while maintaining a clean 1:1 relationship between specialist
 * 3D bots (slots 0..3) and active [KanbanColumn.CODING] / [KanbanColumn.REVIEW] cards.
 */
object VibeKanbanEngine {

    /**
     * Maps a live [AgentStatus] into its natural Vibe Kanban lane.
     */
    fun columnForAgentStatus(status: AgentStatus): KanbanColumn = when (status) {
        AgentStatus.NEEDS_APPROVAL,
        AgentStatus.ERROR,
        -> KanbanColumn.REVIEW
        AgentStatus.RUNNING -> KanbanColumn.CODING
        AgentStatus.IDLE -> KanbanColumn.PLAN
    }

    /**
     * Builds a crisp git-worktree branch slug from a user-entered or voice-spoken ticket title.
     */
    fun worktreeSlugFromTitle(title: String, fallbackIndex: Int = 1): String {
        val clean = title.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(20)
            .trimEnd('-')
        return if (clean.isNotEmpty()) "wt/$clean" else "wt/task-$fallbackIndex"
    }

    /**
     * Seeds an immediately vivid, showcase-ready 4-column Demo board for a workspace so
     * judges and users immediately see:
     * - 1 Backlog ticket ready for drag-or-tap 3D bot assignment
     * - Active Coding & Needs Review tickets bound to live demo agents with perched 3D bots
     * - 1 clean settled Shipped card showing completed history
     */
    fun seedInitialWorkspaceTickets(
        workspacePath: String,
        slots: List<OrbitSlotAssignment?>,
        workspaceAgents: List<AgentSession>,
        isDemoMode: Boolean,
        isChinese: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
    ): List<KanbanTicket> {
        val normWs = TeamOrbitHelper.normalizePath(workspacePath.ifBlank { "~/Projects/spatial-agents" })
        val agentsById = workspaceAgents.associateBy { it.id }
        val result = mutableListOf<KanbanTicket>()

        if (isDemoMode) {
            result += KanbanTicket(
                id = "kb_plan_${normWs.hashCode().toUInt().toString(16)}",
                title = if (isChinese) {
                    "新增 gliff-server 实时桌面接管按钮"
                } else {
                    "Add gliff-server live screen takeover button"
                },
                workspacePath = normWs,
                worktreeLabel = "wt/live-screen",
                column = KanbanColumn.PLAN,
                assignedSlotIndex = null,
                diffStatLabel = if (isChinese) "待指派" else "Queued",
                progressPercent = 0,
                isManualSeed = true,
                updatedAtMs = nowMs,
            )
        }

        // Convert active specialist slots into active Coding / Needs Review cards.
        // In Demo Mode keep 1–2 specialist bots standing by on the Top 3D Agent Bench so the user
        // immediately sees standby bots ready to drag onto Backlog!
        val activeSlots = slots.mapIndexedNotNull { idx, slot ->
            if (slot == null) null else idx to slot
        }
        var demoActiveCount = 0
        for ((slotIdx, slot) in activeSlots) {
            val agent = slot.boundAgentId?.let { agentsById[it] } ?: continue
            val naturalCol = columnForAgentStatus(agent.status)
            if (naturalCol == KanbanColumn.PLAN) continue
            if (isDemoMode && naturalCol == KanbanColumn.CODING && demoActiveCount >= 2) {
                // Leave extra running demo bots standing by on the top bench for drag/tap demo
                continue
            }
            if (naturalCol == KanbanColumn.CODING) demoActiveCount++
            result += ticketFromBoundAgent(
                workspacePath = normWs,
                slotIndex = slotIdx,
                slot = slot,
                agent = agent,
                nowMs = nowMs,
            )
        }

        if (isDemoMode) {
            // Ensure Demo Mode opens with an immediate one-tap Approval Gate card (✓ Approve)
            // in Needs Review so users can experience the 360° celebration flip right away!
            val hasApprovalGate = result.any { it.column == KanbanColumn.REVIEW && !it.isError }
            if (!hasApprovalGate) {
                val deployedNow = deployedSlotIndices(result)
                val gateSlotIdx = slots.indices.firstOrNull { i ->
                    slots[i]?.role == AgentRolePreset.BUILDER && i !in deployedNow
                } ?: slots.indices.firstOrNull { i -> slots[i] != null && i !in deployedNow }
                if (gateSlotIdx != null) {
                    val gateSlot = slots[gateSlotIdx]!!
                    result.add(
                        0,
                        KanbanTicket(
                            id = "kb_review_${normWs.hashCode().toUInt().toString(16)}",
                            title = if (isChinese) {
                                "单机器人 3D 注视高亮与空间音效"
                            } else {
                                "Per-bot 3D HoverEffect & Spatial Audio"
                            },
                            workspacePath = normWs,
                            worktreeLabel = "wt/tactile-3d",
                            column = KanbanColumn.REVIEW,
                            assignedSlotIndex = gateSlotIdx,
                            assignedRole = gateSlot.role,
                            assignedRuntime = gateSlot.runtime,
                            boundAgentId = gateSlot.boundAgentId ?: workspaceAgents.firstOrNull()?.id,
                            diffStatLabel = "+136 -9",
                            progressPercent = 94,
                            isError = false,
                            pendingCommand = "git merge --ff-only wt/tactile-3d",
                            isManualSeed = true,
                            updatedAtMs = nowMs,
                        ),
                    )
                }
            }

            result += KanbanTicket(
                id = "kb_shipped_${normWs.hashCode().toUInt().toString(16)}",
                title = if (isChinese) {
                    "纯混合现实共享空间（移除房间模式）"
                } else {
                    "Pure Shared Space MR (Removed Room Mode)"
                },
                workspacePath = normWs,
                worktreeLabel = "main · merged",
                column = KanbanColumn.SHIPPED,
                assignedSlotIndex = null,
                diffStatLabel = "Merged ✓",
                progressPercent = 100,
                isManualSeed = true,
                updatedAtMs = nowMs - 10_000L,
            )
        }

        return result
    }

    /**
     * Keeps existing board tickets cleanly synchronized with live [AgentSession] updates
     * (from Demo ticks or Live SSH `herdr-core` status changes) without clobbering manual
     * Backlog or Shipped tickets.
     */
    fun syncWithLiveAgents(
        currentTickets: List<KanbanTicket>,
        workspacePath: String,
        slots: List<OrbitSlotAssignment?>,
        workspaceAgents: List<AgentSession>,
        nowMs: Long = System.currentTimeMillis(),
    ): List<KanbanTicket> {
        val normWs = TeamOrbitHelper.normalizePath(workspacePath.ifBlank { "~/Projects/spatial-agents" })
        val agentsById = workspaceAgents.associateBy { it.id }
        val slotIndexByAgentId = slots.mapIndexedNotNull { idx, slot ->
            slot?.boundAgentId?.let { it to idx }
        }.toMap()

        val updated = currentTickets.map { ticket ->
            val boundId = ticket.boundAgentId
            val liveAgent = boundId?.let { agentsById[it] }
            if (ticket.column == KanbanColumn.SHIPPED || ticket.column == KanbanColumn.PLAN) {
                ticket
            } else if (liveAgent == null) {
                // Keep manual/pending cards intact even before SSH pane binds
                ticket
            } else {
                val nextCol = when (liveAgent.status) {
                    AgentStatus.NEEDS_APPROVAL,
                    AgentStatus.ERROR,
                    -> KanbanColumn.REVIEW
                    AgentStatus.RUNNING -> if (ticket.column == KanbanColumn.REVIEW && ticket.pendingCommand != null && liveAgent.pendingApproval == null && liveAgent.lastError == null) {
                        // Agent was approved/retried and resumed running
                        KanbanColumn.CODING
                    } else {
                        ticket.column
                    }
                    AgentStatus.IDLE -> ticket.column
                }
                val liveSlotIdx = slotIndexByAgentId[liveAgent.id] ?: ticket.assignedSlotIndex
                val liveSlot = liveSlotIdx?.let { slots.getOrNull(it) }
                ticket.copy(
                    column = nextCol,
                    assignedSlotIndex = liveSlotIdx,
                    assignedRole = liveSlot?.role ?: ticket.assignedRole,
                    assignedRuntime = liveSlot?.runtime ?: ticket.assignedRuntime,
                    isError = liveAgent.status == AgentStatus.ERROR,
                    pendingCommand = liveAgent.pendingApproval?.command ?: liveAgent.lastError,
                    progressPercent = when {
                        nextCol == KanbanColumn.REVIEW -> ticket.progressPercent.coerceAtLeast(92)
                        liveAgent.status == AgentStatus.RUNNING -> ticket.progressPercent.coerceIn(32, 86)
                        else -> ticket.progressPercent
                    },
                    updatedAtMs = nowMs,
                )
            }
        }.toMutableList()

        // Surface any newly urgent live agent (NEEDS_APPROVAL or ERROR) that does not yet have a card!
        val representedAgentIds = updated.mapNotNull { it.boundAgentId }.toSet()
        for ((slotIdx, slot) in slots.withIndex()) {
            val boundId = slot?.boundAgentId ?: continue
            if (boundId in representedAgentIds) continue
            val agent = agentsById[boundId] ?: continue
            if (agent.status == AgentStatus.NEEDS_APPROVAL || agent.status == AgentStatus.ERROR) {
                updated += ticketFromBoundAgent(
                    workspacePath = normWs,
                    slotIndex = slotIdx,
                    slot = slot,
                    agent = agent,
                    nowMs = nowMs,
                )
            }
        }

        return updated
    }

    /**
     * Returns the set of specialist slot indices (`0..3`) currently deployed onto an active
     * [KanbanColumn.CODING] or [KanbanColumn.REVIEW] card. Any configured slot NOT in this set
     * rests cleanly on the open-air Top 3D Agent Bench.
     */
    fun deployedSlotIndices(tickets: List<KanbanTicket>): Set<Int> =
        tickets.mapNotNull { ticket ->
            if (ticket.column == KanbanColumn.CODING || ticket.column == KanbanColumn.REVIEW) {
                ticket.assignedSlotIndex
            } else {
                null
            }
        }.toSet()

    /**
     * Returns specialist slots (`0..3`) currently waiting on the Top 3D Agent Bench.
     */
    fun standbySlotIndices(
        slots: List<OrbitSlotAssignment?>,
        tickets: List<KanbanTicket>,
    ): List<Int> {
        val deployed = deployedSlotIndices(tickets)
        return slots.indices.filter { idx -> slots[idx] != null && idx !in deployed }
    }

    /**
     * Picks the first free specialist slot on the bench, or falls back to the least-urgent slot.
     */
    fun pickAvailableSlotForAssignment(
        slots: List<OrbitSlotAssignment?>,
        tickets: List<KanbanTicket>,
    ): Int? {
        val standby = standbySlotIndices(slots, tickets)
        if (standby.isNotEmpty()) return standby.first()
        return slots.indexOfFirst { it != null }.takeIf { it >= 0 }
    }

    /**
     * Creates a new Backlog ticket in [KanbanColumn.PLAN].
     */
    fun createBacklogTicket(
        workspacePath: String,
        title: String,
        existingTickets: List<KanbanTicket>,
        nowMs: Long = System.currentTimeMillis(),
    ): KanbanTicket {
        val cleanTitle = title.trim().ifBlank { "Implement spatial workflow improvement" }
        val nextNum = existingTickets.size + 1
        return KanbanTicket(
            id = "kb_${nowMs}_$nextNum",
            title = cleanTitle,
            workspacePath = TeamOrbitHelper.normalizePath(workspacePath.ifBlank { "~/Projects/spatial-agents" }),
            worktreeLabel = worktreeSlugFromTitle(cleanTitle, nextNum),
            column = KanbanColumn.PLAN,
            assignedSlotIndex = null,
            diffStatLabel = "Queued",
            progressPercent = 0,
            isManualSeed = true,
            updatedAtMs = nowMs,
        )
    }

    /**
     * Assigns specialist [slotIndex] from the Top 3D Agent Bench to [ticketId] and moves the
     * ticket into [KanbanColumn.CODING]. If that bot was previously on another active card,
     * the previous card releases it cleanly.
     */
    fun assignBotToTicket(
        tickets: List<KanbanTicket>,
        slots: List<OrbitSlotAssignment?>,
        slotIndex: Int,
        ticketId: String,
        nowMs: Long = System.currentTimeMillis(),
    ): List<KanbanTicket> {
        val slot = slots.getOrNull(slotIndex) ?: return tickets
        return tickets.map { ticket ->
            when {
                ticket.id == ticketId -> ticket.copy(
                    column = KanbanColumn.CODING,
                    assignedSlotIndex = slotIndex,
                    assignedRole = slot.role,
                    assignedRuntime = slot.runtime,
                    boundAgentId = slot.boundAgentId ?: ticket.boundAgentId,
                    diffStatLabel = if (ticket.diffStatLabel == "Queued" || ticket.diffStatLabel == "待指派") {
                        "+18 -2"
                    } else {
                        ticket.diffStatLabel
                    },
                    progressPercent = ticket.progressPercent.coerceAtLeast(36),
                    isError = false,
                    updatedAtMs = nowMs,
                )
                ticket.assignedSlotIndex == slotIndex && ticket.column == KanbanColumn.CODING -> {
                    // One physical 3D bot stands on one card at a time; release the older coding card
                    ticket.copy(assignedSlotIndex = null)
                }
                else -> ticket
            }
        }
    }

    /**
     * Promotes a [KanbanColumn.CODING] card into [KanbanColumn.REVIEW] so the card lifts to
     * `+28dp` and its 3D bot steps forward with a spinning amber review beacon.
     */
    fun promoteToReview(
        tickets: List<KanbanTicket>,
        ticketId: String,
        nowMs: Long = System.currentTimeMillis(),
    ): List<KanbanTicket> = tickets.map { ticket ->
        if (ticket.id != ticketId) {
            ticket
        } else {
            ticket.copy(
                column = KanbanColumn.REVIEW,
                progressPercent = 95,
                diffStatLabel = if (ticket.diffStatLabel == "Queued") "+64 -8" else ticket.diffStatLabel,
                isError = false,
                pendingCommand = ticket.pendingCommand ?: "git merge --ff-only ${ticket.worktreeLabel}",
                updatedAtMs = nowMs,
            )
        }
    }

    /**
     * Approves & ships a [KanbanColumn.REVIEW] card into [KanbanColumn.SHIPPED], freeing its
     * 3D bot so it performs a 360° celebration flip back onto the Top 3D Agent Bench.
     */
    fun approveAndShip(
        tickets: List<KanbanTicket>,
        ticketId: String,
        nowMs: Long = System.currentTimeMillis(),
    ): Pair<List<KanbanTicket>, Int?> {
        var releasedSlot: Int? = null
        val updated = tickets.map { ticket ->
            if (ticket.id != ticketId) {
                ticket
            } else {
                releasedSlot = ticket.assignedSlotIndex
                ticket.copy(
                    column = KanbanColumn.SHIPPED,
                    assignedSlotIndex = null,
                    diffStatLabel = "Merged ✓",
                    progressPercent = 100,
                    isError = false,
                    pendingCommand = null,
                    updatedAtMs = nowMs,
                )
            }
        }
        return updated to releasedSlot
    }

    /**
     * Rejects a [KanbanColumn.REVIEW] card back into [KanbanColumn.CODING] for revision.
     */
    fun rejectBackToCoding(
        tickets: List<KanbanTicket>,
        ticketId: String,
        nowMs: Long = System.currentTimeMillis(),
    ): List<KanbanTicket> = tickets.map { ticket ->
        if (ticket.id != ticketId) {
            ticket
        } else {
            ticket.copy(
                column = KanbanColumn.CODING,
                progressPercent = 58,
                isError = false,
                pendingCommand = null,
                updatedAtMs = nowMs,
            )
        }
    }

    fun countStages(tickets: List<KanbanTicket>): KanbanStageCounts = KanbanStageCounts(
        planCount = tickets.count { it.column == KanbanColumn.PLAN },
        codingCount = tickets.count { it.column == KanbanColumn.CODING },
        reviewCount = tickets.count { it.column == KanbanColumn.REVIEW },
        shippedCount = tickets.count { it.column == KanbanColumn.SHIPPED },
    )

    private fun ticketFromBoundAgent(
        workspacePath: String,
        slotIndex: Int,
        slot: OrbitSlotAssignment,
        agent: AgentSession,
        nowMs: Long,
    ): KanbanTicket {
        val col = columnForAgentStatus(agent.status)
        val defaultDiff = when (slot.role) {
            AgentRolePreset.BUILDER -> "+136 -9"
            AgentRolePreset.QA -> "+24 -4"
            AgentRolePreset.ARCHITECT -> "+52 -11"
            AgentRolePreset.REVIEWER -> "+19 -6"
            AgentRolePreset.RESEARCHER -> "+12 -0"
        }
        return KanbanTicket(
            id = "kb_agent_${agent.id}",
            title = agent.currentTask.ifBlank { "${slot.role.displayName} · ${agent.name}" },
            workspacePath = workspacePath,
            worktreeLabel = agent.branch.ifBlank { "wt/${slot.role.id}" },
            column = col,
            assignedSlotIndex = slotIndex,
            assignedRole = slot.role,
            assignedRuntime = slot.runtime,
            boundAgentId = agent.id,
            diffStatLabel = defaultDiff,
            progressPercent = when (col) {
                KanbanColumn.REVIEW -> 94
                KanbanColumn.CODING -> 68
                KanbanColumn.SHIPPED -> 100
                KanbanColumn.PLAN -> 0
            },
            isError = agent.status == AgentStatus.ERROR,
            pendingCommand = agent.pendingApproval?.command ?: agent.lastError,
            isManualSeed = false,
            updatedAtMs = nowMs,
        )
    }
}
