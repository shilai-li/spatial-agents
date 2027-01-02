package com.spatialagents.app.backend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HerdrCoreParserTest {

    @Test
    fun parsesRealCompactLsJsonOutput() {
        val raw = """
            {
              "hidden_finished": 0,
              "machines": [{"name": "tm1709", "state": "connected"}],
              "terminals": [
                {"address": "t2d", "agent": "bash", "cwd": "/srv/dev/project", "state": "live", "turn": 0, "where": "~ / 1"},
                {"address": "tm1709/t2", "agent": "claude", "cwd": "/srv/app", "state": "live", "turn": 4, "where": "app / 2"}
              ]
            }
        """.trimIndent()

        val sessions = HerdrCoreParser.parseListJson(raw, nowMs = 1_700_000_000_000L)
        assertEquals(2, sessions.size)

        assertEquals("t2d", sessions[0].id)
        assertEquals("bash", sessions[0].name)
        assertEquals("/srv/dev/project", sessions[0].workspace)
        assertEquals(AgentStatus.IDLE, sessions[0].status)

        assertEquals("tm1709/t2", sessions[1].id)
        assertEquals("claude", sessions[1].name)
        assertEquals("app / 2", sessions[1].branch)
    }

    @Test
    fun mapsOsc7501StatusStatesAndBlockedKinds() {
        val raw = """
            {
              "hidden_finished": 0,
              "machines": [],
              "terminals": [
                {
                  "address": "t1",
                  "name": "Refactor Bot",
                  "cwd": "/work/repo",
                  "state": "live",
                  "status": {"state": "working", "app": "claude", "title": "Editing", "msg": "Running gradle tests", "progress": 65},
                  "status_ms": 1700000001000
                },
                {
                  "address": "t2",
                  "name": "Deploy Bot",
                  "cwd": "/work/repo",
                  "state": "live",
                  "status": {"state": "blocked", "kind": "permission", "title": "Run shell command", "msg": "rm -rf build/cache"},
                  "status_ms": 1700000002000
                },
                {
                  "address": "t3",
                  "name": "Auth Bot",
                  "cwd": "/work/repo",
                  "state": "live",
                  "status": {"state": "blocked", "kind": "auth", "msg": "SSO token expired"}
                },
                {
                  "address": "t4",
                  "name": "Ask Bot",
                  "cwd": "/work/repo",
                  "state": "live",
                  "status": {"state": "blocked", "kind": "question", "title": "Choose DB", "msg": "Use SQLite or Postgres?"}
                },
                {
                  "address": "t5",
                  "name": "QA Bot",
                  "cwd": "/work/repo",
                  "state": "live",
                  "status": {"state": "error", "msg": "Build failed with 2 compiler errors"}
                },
                {
                  "address": "t6",
                  "name": "Docs Bot",
                  "cwd": "/work/repo",
                  "state": "live",
                  "status": {"state": "done", "msg": "Updated README.md"}
                },
                {
                  "address": "t7",
                  "name": "Crashed Task",
                  "cwd": "/work/repo",
                  "state": "finished",
                  "exit_code": 137,
                  "reason": "killed"
                }
              ]
            }
        """.trimIndent()

        val sessions = HerdrCoreParser.parseListJson(raw, nowMs = 1_700_000_000_000L)
        assertEquals(7, sessions.size)

        // working + progress
        assertEquals(AgentStatus.RUNNING, sessions[0].status)
        assertEquals("Running gradle tests (65%)", sessions[0].currentTask)

        // blocked: permission
        assertEquals(AgentStatus.NEEDS_APPROVAL, sessions[1].status)
        assertNotNull(sessions[1].pendingApproval)
        assertEquals("PERMISSION", sessions[1].pendingApproval?.riskLevel)
        assertEquals("rm -rf build/cache", sessions[1].pendingApproval?.command)

        // blocked: auth
        assertEquals(AgentStatus.NEEDS_APPROVAL, sessions[2].status)
        assertEquals("AUTH", sessions[2].pendingApproval?.riskLevel)

        // blocked: question
        assertEquals(AgentStatus.NEEDS_APPROVAL, sessions[3].status)
        assertEquals("QUESTION", sessions[3].pendingApproval?.riskLevel)

        // error
        assertEquals(AgentStatus.ERROR, sessions[4].status)
        assertEquals("Build failed with 2 compiler errors", sessions[4].lastError)

        // done -> IDLE
        assertEquals(AgentStatus.IDLE, sessions[5].status)
        assertEquals("Done: Updated README.md", sessions[5].currentTask)
        assertNull(sessions[5].lastError)

        // finished with non-zero exit_code -> ERROR
        assertEquals(AgentStatus.ERROR, sessions[6].status)
        assertTrue(sessions[6].lastError!!.contains("137"))
    }

    @Test
    fun parsesReadJsonAndStripsAnsiCodes() {
        val raw = """
            {
              "complete": true,
              "how": "screen",
              "text": "\u001b[32m$ cargo test\u001b[0m\nwarning: unused import\nerror: assertion failed\n"
            }
        """.trimIndent()

        val logs = HerdrCoreParser.parseReadOutput(raw, nowMs = 1_700_000_000_000L)
        assertEquals(3, logs.size)
        assertEquals("$ cargo test", logs[0].message)
        assertEquals(LogLevel.TOOL, logs[0].level)
        assertEquals(LogLevel.WARN, logs[1].level)
        assertEquals(LogLevel.ERROR, logs[2].level)
    }

    @Test
    fun shellQuoteEscapesSingleQuotesSafely() {
        assertEquals("'hello world'", HerdrCoreParser.shellQuote("hello world"))
        assertEquals("'it'\"'\"'s fine'", HerdrCoreParser.shellQuote("it's fine"))
    }
}
