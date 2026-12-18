package com.spatialagents.app.backend

import org.json.JSONArray
import org.json.JSONObject

data class HerdrAppTab(
    val id: String,
    val name: String,
    val terminalAddresses: List<String>,
    val isUnnamedIdleShell: Boolean = false,
)

data class HerdrAppSpace(
    val id: String,
    val name: String,
    val folder: String,
    val machine: String?,
    val active: Boolean,
    val terminalAddresses: Set<String>,
    val terminalToPaneId: Map<String, String> = emptyMap(),
    val tabs: List<HerdrAppTab> = emptyList(),
)

data class TerminalLabels(
    val bot: String? = null,
    val role: String? = null,
    val provider: String? = null,
    val model: String? = null,
)

/**
 * Pure-Kotlin parser for `herdr-core` (`hc`) JSON outputs (`ls --json`, `get --json`,
 * `read --json`, and `events --json` lines) and POSIX shell argument quoting.
 */
object HerdrCoreParser {

    private val ansiEscapeRegex = Regex("\u001B\\[[0-?]*[ -/]*[@-~]|\u001B\\][^\u0007\u001B]*(\u0007|\u001B\\\\)")

    /**
     * Parses the JSON output of `herdr-core ls --json` (`ListResult`) into [AgentSession] items.
     */
    fun parseListJson(json: String, nowMs: Long = System.currentTimeMillis()): List<AgentSession> {
        val trimmed = json.trim()
        if (trimmed.isEmpty()) return emptyList()

        val terminalsArray: JSONArray = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            val root = JSONObject(trimmed)
            root.optJSONArray("terminals") ?: JSONArray()
        }

        return buildList(terminalsArray.length()) {
            for (i in 0 until terminalsArray.length()) {
                val item = terminalsArray.optJSONObject(i) ?: continue
                add(parseTerminalObject(item, nowMs))
            }
        }
    }

    /**
     * Parses a single `herdr-core` Terminal JSON object (either compact `ls --json` form or
     * full `get <t> --json` / `Terminal` schema form) into an [AgentSession].
     */
    fun parseTerminalObject(
        obj: JSONObject,
        nowMs: Long = System.currentTimeMillis(),
    ): AgentSession {
        val address = obj.optString("address", "").ifBlank { "unknown" }
        val terminalState = obj.optString("state", "live").lowercase()
        val cwd = obj.optString("cwd", "")
        val where = obj.optString("where", "").takeIf { it.isNotBlank() }
        val nameField = obj.optNullableString("name")
        val titleField = obj.optNullableString("title")
        val agentField = obj.optNullableString("agent")
        val templateField = obj.optNullableString("template")
        val foregroundObj = obj.optJSONObject("foreground")
        val foregroundName = foregroundObj?.optNullableString("name")
        val labels = obj.optJSONObject("labels")

        // Parse OSC 7501 status object (or compact string fallback).
        val statusObj = obj.optJSONObject("status")
        val rawStatusState = when {
            statusObj != null -> statusObj.optNullableString("state")?.lowercase()
            else -> obj.optNullableString("status")?.lowercase()
        }
        val statusKind = statusObj?.optNullableString("kind")?.lowercase()
        val statusTitle = statusObj?.optNullableString("title")
        val statusMsg = statusObj?.optNullableString("msg")
        val statusApp = statusObj?.optNullableString("app")
        val statusProgress: Int? = if (statusObj != null && statusObj.has("progress") && !statusObj.isNull("progress")) {
            statusObj.optInt("progress", -1).takeIf { it in 0..100 }
        } else {
            null
        }

        val exitCode: Int? = if (obj.has("exit_code") && !obj.isNull("exit_code")) {
            obj.optInt("exit_code")
        } else {
            null
        }
        val signal: Int? = if (obj.has("signal") && !obj.isNull("signal")) {
            obj.optInt("signal")
        } else {
            null
        }
        val reason = obj.optNullableString("reason")
        val updatedAtMs = obj.optLong("status_ms", 0L).takeIf { it > 0L }
            ?: obj.optLong("finished_ms", 0L).takeIf { it > 0L }
            ?: obj.optLong("created_ms", 0L).takeIf { it > 0L }
            ?: nowMs

        val mappedStatus: AgentStatus
        var pendingApproval: PendingApproval? = null
        var lastError: String? = null
        val currentTask: String

        if (terminalState == "finished") {
            val failed = (exitCode != null && exitCode != 0) ||
                signal != null ||
                reason == "holder_lost" ||
                reason == "signaled"
            if (failed) {
                mappedStatus = AgentStatus.ERROR
                lastError = buildString {
                    append("Terminal finished")
                    if (exitCode != null) append(" with exit code $exitCode")
                    if (signal != null) append(" (signal $signal)")
                    if (reason != null) append(" [$reason]")
                }
                currentTask = lastError
            } else {
                mappedStatus = AgentStatus.IDLE
                currentTask = "Finished (${reason ?: "exited"})"
            }
        } else {
            when (rawStatusState) {
                "working" -> {
                    mappedStatus = AgentStatus.RUNNING
                    val base = statusMsg ?: statusTitle ?: titleField ?: "Working..."
                    currentTask = if (statusProgress != null) "$base ($statusProgress%)" else base
                }
                "blocked" -> {
                    mappedStatus = AgentStatus.NEEDS_APPROVAL
                    val riskLabel = when (statusKind) {
                        "permission" -> "PERMISSION"
                        "auth" -> "AUTH"
                        "question" -> "QUESTION"
                        else -> "BLOCKED"
                    }
                    val summary = statusTitle ?: when (statusKind) {
                        "permission" -> "Permission approval requested"
                        "auth" -> "Authentication required"
                        "question" -> "Agent is asking a question"
                        else -> "Agent blocked awaiting input"
                    }
                    val detail = statusMsg ?: summary
                    pendingApproval = PendingApproval(
                        id = "hc-$address-$updatedAtMs",
                        summary = summary,
                        command = detail,
                        riskLevel = riskLabel,
                    )
                    currentTask = if (statusProgress != null) {
                        "$detail ($statusProgress%)"
                    } else {
                        detail
                    }
                }
                "error" -> {
                    mappedStatus = AgentStatus.ERROR
                    lastError = statusMsg ?: statusTitle ?: "Agent reported an error"
                    currentTask = lastError
                }
                "done" -> {
                    mappedStatus = AgentStatus.IDLE
                    val detail = statusMsg ?: statusTitle
                    currentTask = if (detail != null) "Done: $detail" else "Done"
                }
                "idle" -> {
                    mappedStatus = AgentStatus.IDLE
                    currentTask = statusMsg ?: statusTitle ?: titleField ?: "Idle"
                }
                else -> {
                    // Live terminal with no OSC 7501 status yet.
                    mappedStatus = AgentStatus.IDLE
                    currentTask = titleField ?: where ?: "Live terminal ($address)"
                }
            }
        }

        val displayName = nameField
            ?: statusTitle?.takeIf { mappedStatus != AgentStatus.NEEDS_APPROVAL }
            ?: statusApp
            ?: templateField
            ?: foregroundName
            ?: agentField
            ?: address

        val botLabel = labels?.optNullableString("bot")
        val roleLabel = labels?.optNullableString("role")
        val providerLabel = labels?.optNullableString("provider")

        val role = roleLabel
            ?: templateField
            ?: statusApp
            ?: foregroundName
            ?: agentField
            ?: "terminal"

        val branchOrLoc = labels?.optNullableString("branch")
            ?: where
            ?: address

        val model = labels?.optNullableString("model")
            ?: statusApp
            ?: agentField
            ?: "herdr-core"

        return AgentSession(
            id = address,
            name = displayName,
            role = role,
            workspace = cwd.ifBlank { "~" },
            branch = branchOrLoc,
            model = model,
            status = mappedStatus,
            currentTask = currentTask,
            pendingApproval = pendingApproval,
            lastError = lastError,
            updatedAtMs = updatedAtMs,
            botName = botLabel,
            roleId = roleLabel,
            provider = providerLabel,
        )
    }

    /**
     * Parses `herdr-core read <t> --json` (`ReadResult`) or plain text fallback into log lines.
     */
    fun parseReadOutput(
        rawOutput: String,
        nowMs: Long = System.currentTimeMillis(),
    ): List<AgentLogEntry> {
        val text = extractReadText(rawOutput)
        val cleaned = stripAnsi(text)
        val lines = cleaned.lines().dropLastWhile { it.isBlank() }
        return lines.mapIndexed { idx, line ->
            AgentLogEntry(
                id = idx.toLong() + 1L,
                timestampMs = nowMs,
                level = classifyLogLine(line),
                message = line,
            )
        }
    }

    fun stripAnsi(input: String): String = ansiEscapeRegex.replace(input, "")

    /**
     * Parses tab-delimited folder listing output produced by [HerdrCoreBackend.listFolders]:
     * - `HOME\t<homePath>`
     * - `PWD\t<currentPath>`
     * - `DIR\t<name>\t<0|1>` (`1` = contains `.git`)
     *
     * Skips blank lines, `.` and `..`, sorts git repositories first then case-insensitive
     * alphabetical, and caps at 200 entries.
     */
    fun parseFolderListing(stdout: String): RemoteFolderListing {
        var homePath = "~"
        var currentPath = ""
        val entriesByName = LinkedHashMap<String, Boolean>()

        for (rawLine in stdout.lineSequence()) {
            val line = rawLine.trimEnd('\r')
            if (line.isBlank()) continue
            val parts = line.split('\t')
            when (parts[0]) {
                "HOME" -> {
                    val value = parts.getOrNull(1)?.trim().orEmpty()
                    if (value.isNotEmpty()) homePath = TeamOrbitHelper.normalizePath(value)
                }
                "PWD" -> {
                    val value = parts.getOrNull(1)?.trim().orEmpty()
                    if (value.isNotEmpty()) currentPath = TeamOrbitHelper.normalizePath(value)
                }
                "DIR" -> {
                    val name = parts.getOrNull(1)?.trim().orEmpty()
                    if (name.isEmpty() || name == "." || name == "..") continue
                    val isGit = parts.getOrNull(2)?.trim() == "1"
                    val prev = entriesByName[name] ?: false
                    entriesByName[name] = prev || isGit
                }
            }
        }

        val resolvedCurrent = currentPath.ifEmpty { homePath }
        val parentPath = computeParentPath(resolvedCurrent)
        val folders = entriesByName.entries
            .map { (name, isGit) ->
                val fullPath = if (resolvedCurrent == "/") "/$name" else "$resolvedCurrent/$name"
                RemoteFolderEntry(name = name, fullPath = fullPath, isGitRepo = isGit)
            }
            .sortedWith(
                compareByDescending<RemoteFolderEntry> { it.isGitRepo }
                    .thenBy { it.name.lowercase() }
                    .thenBy { it.name }
            )
            .take(200)

        return RemoteFolderListing(
            currentPath = resolvedCurrent,
            homePath = homePath,
            parentPath = parentPath,
            folders = folders,
        )
    }

    internal fun computeParentPath(path: String): String? {
        val norm = TeamOrbitHelper.normalizePath(path)
        if (norm.isEmpty() || norm == "/" || norm == "~") return null
        val slash = norm.lastIndexOf('/')
        return when {
            slash < 0 -> null
            slash == 0 -> "/"
            else -> norm.substring(0, slash)
        }
    }

    /**
     * Parses tab-separated `<id>\t<displayName>` lines from `agy models`, skipping blank lines and
     * status/header lines without tabs (such as `"Fetching available models..."`).
     */
    fun parseAgyModels(stdout: String): List<RuntimeModelOption> {
        val seen = LinkedHashSet<String>()
        return buildList {
            for (rawLine in stdout.lineSequence()) {
                val line = rawLine.trimEnd('\r')
                if (line.isBlank() || !line.contains('\t')) continue
                val parts = line.split('\t', limit = 2)
                val id = parts[0].trim()
                if (id.isEmpty() || !seen.add(id)) continue
                val displayName = parts.getOrNull(1)?.trim().orEmpty().ifEmpty { id }
                add(
                    RuntimeModelOption(
                        id = id,
                        displayName = displayName,
                        provider = ModelProviderCatalog.inferProviderForModel(id),
                    )
                )
            }
        }
    }

    /**
     * Parses `herdr-app ls` JSON into [HerdrAppSpace] records including all attached terminal addresses.
     */
    fun parseHerdrAppSpaces(json: String): List<HerdrAppSpace> {
        val trimmed = json.trim()
        if (trimmed.isEmpty()) return emptyList()
        return runCatching {
            val root = JSONObject(trimmed)
            val spacesArr = root.optJSONArray("spaces") ?: return emptyList()
            buildList {
                for (i in 0 until spacesArr.length()) {
                    val obj = spacesArr.optJSONObject(i) ?: continue
                    val id = obj.optNullableString("id") ?: continue
                    val name = obj.optNullableString("name").orEmpty()
                    val folder = obj.optNullableString("folder").orEmpty()
                    val machine = obj.optNullableString("machine")
                    val active = obj.optBoolean("active", false)
                    val addresses = LinkedHashSet<String>()
                    val terminalToPane = LinkedHashMap<String, String>()
                    val parsedTabs = mutableListOf<HerdrAppTab>()
                    val tabs = obj.optJSONArray("tabs")
                    if (tabs != null) {
                        for (t in 0 until tabs.length()) {
                            val tabObj = tabs.optJSONObject(t) ?: continue
                            val tabId = tabObj.optNullableString("id").orEmpty()
                            val tabName = tabObj.optNullableString("name").orEmpty()
                            val terminals = tabObj.optJSONArray("terminals")
                            val tabAddresses = mutableListOf<String>()
                            var unnamedIdleShell = false
                            if (terminals != null) {
                                for (k in 0 until terminals.length()) {
                                    val termObj = terminals.optJSONObject(k)
                                    val addr = termObj?.optNullableString("terminal")
                                        ?: termObj?.optNullableString("address")
                                    if (addr != null) {
                                        addresses.add(addr)
                                        tabAddresses.add(addr)
                                        val paneId = termObj.optNullableString("pane")
                                        if (paneId != null) {
                                            terminalToPane[addr] = paneId
                                        }
                                    }
                                }
                                if (terminals.length() == 1) {
                                    val sole = terminals.optJSONObject(0)
                                    val soleApp = sole?.optNullableString("app")
                                    val soleName = sole?.optNullableString("name")
                                    val soleStatus = sole?.optNullableString("status")
                                    val subAgents = sole?.optJSONArray("sub_agents")
                                    val defaultTabName = tabName.isBlank() ||
                                        tabName == "1" ||
                                        tabName.equals("bash", ignoreCase = true)
                                    unnamedIdleShell = defaultTabName &&
                                        soleApp == null &&
                                        soleName == null &&
                                        soleStatus == null &&
                                        (subAgents == null || subAgents.length() == 0)
                                }
                            }
                            if (tabId.isNotBlank()) {
                                parsedTabs.add(
                                    HerdrAppTab(
                                        id = tabId,
                                        name = tabName,
                                        terminalAddresses = tabAddresses,
                                        isUnnamedIdleShell = unnamedIdleShell,
                                    )
                                )
                            }
                        }
                    }
                    add(
                        HerdrAppSpace(
                            id = id,
                            name = name,
                            folder = folder,
                            machine = machine,
                            active = active,
                            terminalAddresses = addresses,
                            terminalToPaneId = terminalToPane,
                            tabs = parsedTabs,
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Extracts `"pane"` ID from `herdr-app do terminal.keep` JSON output, or `null` if absent.
     */
    fun parseHerdrAppKeepPaneId(json: String): String? {
        val trimmed = json.trim()
        if (trimmed.isEmpty()) return null
        return runCatching { JSONObject(trimmed).optNullableString("pane") }.getOrNull()
    }

    /**
     * Parses `labels` (`bot`, `role`, `provider`, `model`) from `herdr-core get <addr> --json`.
     */
    fun parseTerminalLabelsJson(json: String): TerminalLabels {
        val trimmed = json.trim()
        if (trimmed.isEmpty()) return TerminalLabels()
        return runCatching {
            val root = JSONObject(trimmed)
            val terminalObj = root.optJSONObject("terminal") ?: root
            val labels = terminalObj.optJSONObject("labels") ?: return@runCatching TerminalLabels()
            TerminalLabels(
                bot = labels.optNullableString("bot"),
                role = labels.optNullableString("role"),
                provider = labels.optNullableString("provider"),
                model = labels.optNullableString("model"),
            )
        }.getOrDefault(TerminalLabels())
    }

    /**
     * Parses a `herdr-core get <addr> --json` object and returns `true` ONLY when `labels.bot` is
     * non-blank AND `labels.role` is NOT `"orchestrator"` — protecting user-created unlabeled
     * terminals and orchestrator panes from ever being closed by Clear Orbit.
     */
    fun isSpatialAgentsSubagentTerminalJson(json: String): Boolean {
        val parsed = parseTerminalLabelsJson(json)
        val bot = parsed.bot ?: return false
        return bot.isNotBlank() && !parsed.role.equals("orchestrator", ignoreCase = true)
    }

    /**
     * Safely single-quotes a string for POSIX `sh`.
     */
    fun shellQuote(arg: String): String {
        return "'" + arg.replace("'", "'\"'\"'") + "'"
    }

    private fun extractReadText(rawOutput: String): String {
        val trimmed = rawOutput.trim()
        if (trimmed.startsWith("{")) {
            val parsed = runCatching { JSONObject(trimmed).optString("text", "") }.getOrNull()
            if (parsed != null) return parsed
        }
        return rawOutput
    }

    private fun classifyLogLine(line: String): LogLevel {
        val lower = line.lowercase()
        return when {
            lower.contains("error:") || lower.contains("failed") || lower.contains("exception") -> LogLevel.ERROR
            lower.contains("warn:") || lower.contains("warning") || lower.contains("approval") -> LogLevel.WARN
            line.trimStart().startsWith("$ ") || line.trimStart().startsWith("> ") -> LogLevel.TOOL
            else -> LogLevel.STDOUT
        }
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key, "").takeIf { it.isNotBlank() }
    }
}
