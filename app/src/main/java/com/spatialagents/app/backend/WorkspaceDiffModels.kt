package com.spatialagents.app.backend

enum class DiffLineKind {
    HEADER,
    HUNK,
    ADDED,
    REMOVED,
    CONTEXT,
}

data class DiffLine(
    val kind: DiffLineKind,
    val text: String,
)

data class DiffFileChange(
    val path: String,
    val statusCode: String,
    val addedLines: Int,
    val removedLines: Int,
    val patchLines: List<DiffLine> = emptyList(),
)

data class WorkspaceDiffSnapshot(
    val workspacePath: String,
    val branch: String,
    val files: List<DiffFileChange>,
    val totalAdded: Int = files.sumOf { it.addedLines },
    val totalRemoved: Int = files.sumOf { it.removedLines },
    val summaryNote: String? = null,
)

enum class ActivityStepKind {
    USER,
    TOOL,
    SUCCESS,
    APPROVAL,
    ERROR,
    INFO,
}

data class ActivityStepEntry(
    val id: Long,
    val kind: ActivityStepKind,
    val badge: String,
    val title: String,
    val detail: String? = null,
)

/**
 * Pure-Kotlin parser for combined `git status --porcelain=v1` + `git diff --unified=3` output.
 */
object GitDiffParser {
    private const val MAX_PATCH_LINES_PER_FILE = 120

    fun parse(
        workspacePath: String,
        branch: String,
        porcelainStatus: String,
        unifiedDiff: String,
    ): WorkspaceDiffSnapshot {
        val statusByPath = LinkedHashMap<String, String>()
        for (raw in porcelainStatus.lineSequence()) {
            val line = raw.trimEnd('\r')
            if (line.length < 4) continue
            val code = line.substring(0, 2).trim().ifEmpty { "M" }
            val rawPath = line.substring(3).trim()
            val cleanPath = rawPath.substringAfter(" -> ", rawPath).trim('"')
            if (cleanPath.isNotEmpty()) {
                statusByPath[cleanPath] = code
            }
        }

        val patchByPath = LinkedHashMap<String, MutableList<DiffLine>>()
        val addedByPath = LinkedHashMap<String, Int>()
        val removedByPath = LinkedHashMap<String, Int>()
        var currentPath: String? = null

        for (raw in unifiedDiff.lineSequence()) {
            val line = raw.trimEnd('\r')
            when {
                line.startsWith("diff --git ") -> {
                    val bIdx = line.indexOf(" b/")
                    val parsedPath = if (bIdx >= 0) {
                        line.substring(bIdx + 3).trim()
                    } else {
                        line.substringAfterLast(' ').removePrefix("b/").trim()
                    }
                    currentPath = parsedPath.takeIf { it.isNotEmpty() }
                    if (currentPath != null) {
                        patchByPath.putIfAbsent(currentPath, mutableListOf())
                    }
                }
                line.startsWith("+++ ") -> {
                    val p = line.removePrefix("+++ ").trim()
                    if (p != "/dev/null" && p.startsWith("b/")) {
                        currentPath = p.removePrefix("b/")
                        patchByPath.putIfAbsent(currentPath!!, mutableListOf())
                    }
                }
                line.startsWith("--- ") || line.startsWith("index ") -> Unit
                currentPath != null -> {
                    val target = patchByPath.getOrPut(currentPath) { mutableListOf() }
                    val kind = when {
                        line.startsWith("@@") -> DiffLineKind.HUNK
                        line.startsWith("+") -> {
                            addedByPath[currentPath] = (addedByPath[currentPath] ?: 0) + 1
                            DiffLineKind.ADDED
                        }
                        line.startsWith("-") -> {
                            removedByPath[currentPath] = (removedByPath[currentPath] ?: 0) + 1
                            DiffLineKind.REMOVED
                        }
                        else -> DiffLineKind.CONTEXT
                    }
                    if (target.size < MAX_PATCH_LINES_PER_FILE) {
                        target.add(DiffLine(kind = kind, text = line))
                    }
                }
            }
        }

        val allPaths = LinkedHashSet<String>()
        allPaths.addAll(patchByPath.keys)
        allPaths.addAll(statusByPath.keys)

        val files = allPaths.map { path ->
            DiffFileChange(
                path = path,
                statusCode = statusByPath[path] ?: "M",
                addedLines = addedByPath[path] ?: 0,
                removedLines = removedByPath[path] ?: 0,
                patchLines = patchByPath[path]?.toList().orEmpty(),
            )
        }

        return WorkspaceDiffSnapshot(
            workspacePath = workspacePath,
            branch = branch.ifBlank { "HEAD" },
            files = files,
            totalAdded = files.sumOf { it.addedLines },
            totalRemoved = files.sumOf { it.removedLines },
        )
    }
}

/**
 * Collapses raw agent log lines + live session state into a clean, outcome-first Activity Timeline.
 */
object ActivityTimelineBuilder {
    fun build(logs: List<AgentLogEntry>, agent: AgentSession?): List<ActivityStepEntry> {
        val steps = mutableListOf<ActivityStepEntry>()

        for (entry in logs.takeLast(60)) {
            val msg = entry.message.trim()
            if (msg.isEmpty()) continue
            val lower = msg.lowercase()
            val (kind, badge) = when {
                entry.level == LogLevel.ERROR || lower.contains("failed") || lower.contains("exception") ->
                    ActivityStepKind.ERROR to "ERR"
                entry.level == LogLevel.WARN || lower.contains("approval") || lower.contains("paused") ->
                    ActivityStepKind.APPROVAL to "GATE"
                entry.level == LogLevel.USER || msg.startsWith("> ") || msg.startsWith("Mission:") ->
                    ActivityStepKind.USER to "YOU"
                entry.level == LogLevel.TOOL || msg.startsWith("$ ") || msg.startsWith("./") || msg.startsWith("git ") || msg.startsWith("cargo ") ->
                    ActivityStepKind.TOOL to "CMD"
                msg.contains("✓") || lower.contains("passed") || lower.contains("build successful") || lower.contains("green") ->
                    ActivityStepKind.SUCCESS to "PASS"
                else ->
                    ActivityStepKind.INFO to "STEP"
            }
            steps.add(
                ActivityStepEntry(
                    id = entry.id,
                    kind = kind,
                    badge = badge,
                    title = msg.removePrefix("> ").removePrefix("$ "),
                )
            )
        }

        agent?.pendingApproval?.let { approval ->
            steps.add(
                ActivityStepEntry(
                    id = Long.MAX_VALUE - 2L,
                    kind = ActivityStepKind.APPROVAL,
                    badge = approval.riskLevel,
                    title = approval.summary,
                    detail = approval.command,
                )
            )
        }
        agent?.lastError?.let { err ->
            steps.add(
                ActivityStepEntry(
                    id = Long.MAX_VALUE - 1L,
                    kind = ActivityStepKind.ERROR,
                    badge = "ERR",
                    title = err,
                )
            )
        }
        return steps
    }
}
