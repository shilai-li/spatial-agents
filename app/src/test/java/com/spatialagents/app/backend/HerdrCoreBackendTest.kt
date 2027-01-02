package com.spatialagents.app.backend

import com.spatialagents.app.ssh.HostProfile
import com.spatialagents.app.ssh.SshClient
import com.spatialagents.app.ssh.SshClientFactory
import com.spatialagents.app.ssh.SshExecResult
import com.spatialagents.app.ssh.SshLineListener
import com.spatialagents.app.ssh.SshPtyHandle
import com.spatialagents.app.ssh.SshPtyListener
import com.spatialagents.app.ssh.SshStreamHandle
import com.spatialagents.app.terminal.TerminalKey
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HerdrCoreBackendTest {

    private class FakeSshClient(
        override val hostFingerprint: String? = "SHA256:testfingerprint123",
    ) : SshClient {
        val executedCommands = mutableListOf<String>()
        var streamStartedCommand: String? = null
        var ptyStartedCommand: String? = null
        val ptyWritten = mutableListOf<String>()
        var disconnected = false

        var lsJson: String = """
            {
              "hidden_finished": 0,
              "machines": [],
              "terminals": [
                {
                  "address": "t7",
                  "name": "Agent Alpha",
                  "cwd": "/srv/dev/app",
                  "state": "live",
                  "status": {"state": "blocked", "kind": "permission", "title": "Run migration", "msg": "Apply SQL?"}
                }
              ]
            }
        """.trimIndent()

        var readJson: String = """
            {"complete": true, "how": "screen", "text": "$ hc run claude\nWaiting for approval...\n"}
        """.trimIndent()

        override suspend fun exec(command: String, timeoutMs: Long): Result<SshExecResult> {
            executedCommands.add(command)
            return when {
                command.contains("command -v herdr-core") -> Result.success(
                    SshExecResult(0, "/srv/dev/.local/bin/herdr-core\n", "")
                )
                command.contains(" ls --json") -> Result.success(
                    SshExecResult(0, lsJson, "")
                )
                command.contains(" read ") -> Result.success(
                    SshExecResult(0, readJson, "")
                )
                else -> Result.success(SshExecResult(0, "{}", ""))
            }
        }

        override fun startStream(command: String, listener: SshLineListener): SshStreamHandle {
            streamStartedCommand = command
            return object : SshStreamHandle {
                override fun stop() {}
            }
        }

        override fun startPty(
            command: String,
            cols: Int,
            rows: Int,
            listener: SshPtyListener,
        ): SshPtyHandle {
            ptyStartedCommand = command
            listener.onData("hello from pty\r\n".toByteArray())
            return object : SshPtyHandle {
                override fun write(data: ByteArray): Boolean {
                    ptyWritten.add(String(data))
                    return true
                }

                override fun resize(cols: Int, rows: Int): Boolean = true
                override fun stop() {}
            }
        }

        override fun disconnect() {
            disconnected = true
        }
    }

    @Test
    fun connectResolvesBinaryLoadsAgentsAndWiresControlCommands() = runTest {
        val fakeClient = FakeSshClient()
        var observedFp: String? = null
        val factory = object : SshClientFactory {
            override suspend fun connect(profile: HostProfile): Result<SshClient> =
                Result.success(fakeClient)
        }

        val backend = HerdrCoreBackend(
            profile = HostProfile(name = "DevBox", host = "10.0.0.2", port = 22, username = "dev"),
            sshFactory = factory,
            onFingerprintObserved = { observedFp = it },
            autoConnect = false,
        )

        val connectRes = backend.connectNow()
        assertTrue(connectRes.isSuccess)
        assertEquals("SHA256:testfingerprint123", observedFp)
        assertTrue(backend.connectionState.value.connected)
        assertEquals(1, backend.agents.value.size)
        assertEquals(AgentStatus.NEEDS_APPROVAL, backend.agents.value.first().status)
        assertEquals("'/srv/dev/.local/bin/herdr-core' events --json", fakeClient.streamStartedCommand)

        // Read logs
        val logsRes = backend.refreshLogs("t7")
        assertTrue(logsRes.isSuccess)
        assertEquals(2, backend.observeLogs("t7").value.size)

        // Approve -> keys t7 y enter
        assertTrue(backend.approve("t7").isSuccess)
        assertTrue(fakeClient.executedCommands.any { it.contains("keys 't7' y enter --json") })

        // Reject -> keys t7 n enter
        assertTrue(backend.reject("t7").isSuccess)
        assertTrue(fakeClient.executedCommands.any { it.contains("keys 't7' n enter --json") })

        // Send prompt while blocked -> uses --force
        assertTrue(backend.sendPrompt("t7", "yes proceed").isSuccess)
        assertTrue(fakeClient.executedCommands.any { it.contains("send --force 't7' 'yes proceed' --json") })

        // Pause -> interrupt
        assertTrue(backend.stop("t7").isSuccess)
        assertTrue(fakeClient.executedCommands.any { it.contains("interrupt 't7' --json") })

        // Resume -> send continue
        assertTrue(backend.start("t7").isSuccess)
        assertTrue(fakeClient.executedCommands.any { it.contains("send 't7' 'continue' --json") })

        // Live PTY attach + full history read
        var receivedPty = ""
        val pty = backend.attachTerminal("t7", onData = { receivedPty += String(it) })
        assertTrue(pty != null)
        assertEquals("'/srv/dev/.local/bin/herdr-core' attach --history 500 't7'", fakeClient.ptyStartedCommand)
        assertTrue(receivedPty.contains("hello from pty"))
        pty!!.writeText("status\r")
        pty.sendKey(TerminalKey.CTRL_C)
        assertEquals(listOf("status\r", "\u0003"), fakeClient.ptyWritten)
        pty.close()

        val hist = backend.readFullHistory("t7", lines = 500)
        assertTrue(hist.isSuccess)
        assertTrue(fakeClient.executedCommands.any { it.contains("read 't7' --lines 500 --json") })

        backend.close()
        assertTrue(fakeClient.disconnected)
    }
}
