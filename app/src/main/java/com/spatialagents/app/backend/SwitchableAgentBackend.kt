package com.spatialagents.app.backend

import com.spatialagents.app.ssh.HostProfile
import com.spatialagents.app.ssh.HostProfileStore
import com.spatialagents.app.ssh.NativeSshClient
import com.spatialagents.app.ssh.SshClientFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Delegating [AgentBackend] that lets the user switch seamlessly at runtime between
 * Offline Demo Mode ([DemoAgentBackend], the default) and Live SSH (`herdr-core`)
 * across all open Spatial [com.pico.spatial.ui.foundation.dsl.WindowContainer]s.
 */
class SwitchableAgentBackend(
    private val profileStore: HostProfileStore? = null,
    private val sshFactory: SshClientFactory = NativeSshClient,
    private val demoFactory: () -> AgentBackend = { DemoAgentBackend() },
) : AgentBackend {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var activeBackend: AgentBackend = demoFactory()
    private var collectorJobs = mutableListOf<Job>()
    private val logRelayJobs = ConcurrentHashMap<String, Job>()
    private val logFlows = ConcurrentHashMap<String, MutableStateFlow<List<AgentLogEntry>>>()

    private val _connectionState = MutableStateFlow(activeBackend.connectionState.value)
    override val connectionState: StateFlow<BackendConnectionState> = _connectionState.asStateFlow()

    private val _agents = MutableStateFlow(activeBackend.agents.value)
    override val agents: StateFlow<List<AgentSession>> = _agents.asStateFlow()

    private val _savedProfiles = MutableStateFlow(profileStore?.loadAll().orEmpty())
    val savedProfiles: StateFlow<List<HostProfile>> = _savedProfiles.asStateFlow()

    private val _activeProfile = MutableStateFlow(profileStore?.loadActiveProfile())
    val activeProfile: StateFlow<HostProfile?> = _activeProfile.asStateFlow()

    init {
        attachCollectors(activeBackend)
    }

    fun switchToDemo() {
        val next = demoFactory()
        swapBackend(next)
    }

    fun saveAndConnectLive(profile: HostProfile) {
        val updated = profileStore?.save(profile)
        if (updated != null) {
            _savedProfiles.value = updated
        }
        _activeProfile.value = profile
        connectLive(profile)
    }

    fun connectLive(profile: HostProfile) {
        _activeProfile.value = profile
        profileStore?.setActiveProfileId(profile.id)
        val live = HerdrCoreBackend(
            profile = profile,
            sshFactory = sshFactory,
            onFingerprintObserved = { fp ->
                profileStore?.updateFingerprint(profile.id, fp)
                _savedProfiles.value = profileStore?.loadAll().orEmpty()
                _activeProfile.value = profile.copy(hostKeyFingerprint = fp)
            },
        )
        swapBackend(live)
    }

    fun deleteProfile(profileId: String) {
        val updated = profileStore?.delete(profileId).orEmpty()
        _savedProfiles.value = updated
        if (_activeProfile.value?.id == profileId) {
            _activeProfile.value = updated.firstOrNull()
        }
    }

    private fun swapBackend(next: AgentBackend) {
        synchronized(this) {
            val previous = activeBackend
            collectorJobs.forEach { it.cancel() }
            collectorJobs.clear()
            logRelayJobs.values.forEach { it.cancel() }
            logRelayJobs.clear()

            activeBackend = next
            _connectionState.value = next.connectionState.value
            _agents.value = next.agents.value
            attachCollectors(next)

            for (agentId in logFlows.keys) {
                relayLogsFor(agentId, next)
            }
            previous.close()
        }
    }

    private fun attachCollectors(target: AgentBackend) {
        collectorJobs += scope.launch {
            target.connectionState.collect { _connectionState.value = it }
        }
        collectorJobs += scope.launch {
            target.agents.collect { _agents.value = it }
        }
    }

    private fun relayLogsFor(agentId: String, target: AgentBackend) {
        val flow = logFlows.computeIfAbsent(agentId) { MutableStateFlow(emptyList()) }
        logRelayJobs[agentId]?.cancel()
        logRelayJobs[agentId] = scope.launch {
            target.observeLogs(agentId).collect { flow.value = it }
        }
    }

    override fun observeLogs(agentId: String): StateFlow<List<AgentLogEntry>> {
        val flow = logFlows.computeIfAbsent(agentId) { MutableStateFlow(emptyList()) }
        if (!logRelayJobs.containsKey(agentId)) {
            relayLogsFor(agentId, activeBackend)
        }
        return flow.asStateFlow()
    }

    override fun attachTerminal(
        agentId: String,
        cols: Int,
        rows: Int,
        onData: (ByteArray) -> Unit,
        onClosed: (String?) -> Unit,
    ): TerminalAttachment? =
        activeBackend.attachTerminal(agentId, cols, rows, onData, onClosed)

    override suspend fun readFullHistory(agentId: String, lines: Int): Result<String> =
        activeBackend.readFullHistory(agentId, lines)

    override suspend fun ensureOrchestratorPane(
        workspacePath: String,
        runtime: AgentRuntimeOption,
        provider: String?,
        model: String?,
        botDisplayName: String,
    ): Result<AgentSession> =
        activeBackend.ensureOrchestratorPane(workspacePath, runtime, provider, model, botDisplayName)

    override suspend fun ensureAgentPane(
        workspacePath: String,
        slot: OrbitSlotAssignment,
        paneName: String,
        botDisplayName: String,
    ): Result<AgentSession> =
        activeBackend.ensureAgentPane(workspacePath, slot, paneName, botDisplayName)

    override suspend fun closeOrbitSubagentPanes(
        workspacePath: String,
        boundAgentIds: List<String>,
    ): Result<Int> =
        activeBackend.closeOrbitSubagentPanes(workspacePath, boundAgentIds)

    override suspend fun closeAgentPane(agentId: String): Result<Boolean> =
        activeBackend.closeAgentPane(agentId)

    override suspend fun closeWorkspace(workspacePath: String): Result<Int> =
        activeBackend.closeWorkspace(workspacePath)

    override suspend fun launchTeam(
        workspacePath: String,
        slots: List<OrbitSlotAssignment>,
        sharedGoal: String,
    ): Result<List<AgentSession>> =
        activeBackend.launchTeam(workspacePath, slots, sharedGoal)

    override suspend fun listFolders(
        path: String?,
        includeHidden: Boolean,
    ): Result<RemoteFolderListing> =
        activeBackend.listFolders(path, includeHidden)

    override suspend fun readWorkspaceDiff(workspacePath: String): Result<WorkspaceDiffSnapshot> =
        activeBackend.readWorkspaceDiff(workspacePath)

    override suspend fun listModels(runtime: AgentRuntimeOption): Result<List<RuntimeModelOption>> =
        activeBackend.listModels(runtime)

    override suspend fun sendPrompt(agentId: String, prompt: String): Result<Unit> =
        activeBackend.sendPrompt(agentId, prompt)

    override suspend fun approve(agentId: String): Result<Unit> =
        activeBackend.approve(agentId)

    override suspend fun reject(agentId: String, reason: String?): Result<Unit> =
        activeBackend.reject(agentId, reason)

    override suspend fun retry(agentId: String): Result<Unit> =
        activeBackend.retry(agentId)

    override suspend fun stop(agentId: String): Result<Unit> =
        activeBackend.stop(agentId)

    override suspend fun start(agentId: String): Result<Unit> =
        activeBackend.start(agentId)

    /**
     * Triggers an interactive approval gate on the active demo agent during Demo Mode.
     * No-op returning `null` when connected to a live SSH backend.
     */
    fun triggerDemoApproval(agentId: String? = null): String? =
        (activeBackend as? DemoAgentBackend)?.triggerDemoApproval(agentId)

    /**
     * Triggers an interactive error state on a demo agent during Demo Mode so the user can
     * observe the coral-red error step-forward and test one-tap `Retry` recovery.
     */
    fun triggerDemoError(agentId: String? = null): String? =
        (activeBackend as? DemoAgentBackend)?.triggerDemoError(agentId)

    /**
     * Restores the initial offline Demo Mode swarm & logs. No-op in Live SSH mode.
     */
    fun resetDemoSwarm() {
        (activeBackend as? DemoAgentBackend)?.resetDemoSwarm()
    }

    override fun close() {
        collectorJobs.forEach { it.cancel() }
        logRelayJobs.values.forEach { it.cancel() }
        activeBackend.close()
    }
}
