package com.spatialagents.app.backend

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceDiffTest {

    @Test
    fun gitDiffParserExtractsStatusLineCountsAndPatchHunks() {
        val status = """
             M app/src/Main.kt
            A  app/src/Voice.kt
            R  old/Old.kt -> new/New.kt
        """.trimIndent()
        val diff = """
            diff --git a/app/src/Main.kt b/app/src/Main.kt
            index 1111111..2222222 100644
            --- a/app/src/Main.kt
            +++ b/app/src/Main.kt
            @@ -10,4 +10,5 @@ fun main() {
             val ok = true
            -val old = 1
            +val next = 2
            +val extra = 3
        """.trimIndent()

        val snap = GitDiffParser.parse(
            workspacePath = "~/Projects/spatial-agents",
            branch = "main",
            porcelainStatus = status,
            unifiedDiff = diff,
        )

        assertEquals("main", snap.branch)
        assertEquals(3, snap.files.size)
        assertEquals(2, snap.totalAdded)
        assertEquals(1, snap.totalRemoved)

        val mainFile = snap.files.first { it.path == "app/src/Main.kt" }
        assertEquals("M", mainFile.statusCode)
        assertEquals(2, mainFile.addedLines)
        assertEquals(1, mainFile.removedLines)
        assertTrue(mainFile.patchLines.any { it.kind == DiffLineKind.HUNK })
        assertTrue(mainFile.patchLines.any { it.kind == DiffLineKind.ADDED && it.text.contains("extra = 3") })
        assertTrue(mainFile.patchLines.any { it.kind == DiffLineKind.REMOVED && it.text.contains("old = 1") })

        val renamed = snap.files.first { it.path == "new/New.kt" }
        assertEquals("R", renamed.statusCode)
    }

    @Test
    fun activityTimelineBuilderClassifiesLogsAndAppendsPendingApproval() {
        val logs = listOf(
            AgentLogEntry(1L, 1000L, LogLevel.USER, "> Run tests"),
            AgentLogEntry(2L, 1001L, LogLevel.TOOL, "./gradlew testDebugUnitTest"),
            AgentLogEntry(3L, 1002L, LogLevel.STDOUT, "117 tests passed ✓"),
            AgentLogEntry(4L, 1003L, LogLevel.ERROR, "TimeoutException: keepalive failed"),
        )
        val agent = AgentSession(
            id = "a1",
            name = "Builder",
            role = "Builder",
            workspace = "~/Projects/spatial-agents",
            branch = "main",
            model = "claude",
            status = AgentStatus.NEEDS_APPROVAL,
            currentTask = "Waiting",
            pendingApproval = PendingApproval("p1", "Deploy migration", "db migrate", "HIGH"),
        )

        val steps = ActivityTimelineBuilder.build(logs, agent)
        assertEquals(5, steps.size)
        assertEquals(ActivityStepKind.USER, steps[0].kind)
        assertEquals(ActivityStepKind.TOOL, steps[1].kind)
        assertEquals(ActivityStepKind.SUCCESS, steps[2].kind)
        assertEquals(ActivityStepKind.ERROR, steps[3].kind)
        assertEquals(ActivityStepKind.APPROVAL, steps[4].kind)
        assertEquals("db migrate", steps[4].detail)
    }

    @Test
    fun demoBackendProvidesRichDiffSnapshotsOffline() = runTest {
        val demo = DemoAgentBackend(autoTick = false)
        try {
            val spatialDiff = demo.readWorkspaceDiff("~/Projects/spatial-agents").getOrThrow()
            assertTrue(spatialDiff.files.size >= 2)
            assertTrue(spatialDiff.totalAdded > 0)

            val herdrDiff = demo.readWorkspaceDiff("~/Projects/herdr-core").getOrThrow()
            assertTrue(herdrDiff.files.any { it.path.endsWith(".rs") })
        } finally {
            demo.close()
        }
    }
}
