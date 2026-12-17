package com.spatialagents.app.backend

import com.spatialagents.app.ssh.HostProfile
import com.spatialagents.app.ssh.SshClient
import com.spatialagents.app.ssh.SshClientFactory
import com.spatialagents.app.ssh.SshExecResult
import com.spatialagents.app.ssh.SshLineListener
import com.spatialagents.app.ssh.SshPtyHandle
import com.spatialagents.app.ssh.SshPtyListener
import com.spatialagents.app.ssh.SshStreamHandle
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceFolderListingTest {

    @Test
    fun parseFolderListingSortsGitReposFirstHandlesSpacesHiddenAndParentPaths() {
        val stdout = """
            HOME	/srv/dev
            PWD	/srv/dev/Projects
            DIR	.	0
            DIR	..	0
            DIR	notes	0
            DIR	My App	1
            DIR	alpha-repo	1
            DIR	.config	0
            DIR	Beta Docs	0
        """.trimIndent()

        val listing = HerdrCoreParser.parseFolderListing(stdout)
        assertEquals("/srv/dev", listing.homePath)
        assertEquals("/srv/dev/Projects", listing.currentPath)
        assertEquals("/srv/dev", listing.parentPath)
        assertEquals(
            listOf("alpha-repo", "My App", ".config", "Beta Docs", "notes"),
            listing.folders.map { it.name },
        )
        assertTrue(listing.folders[0].isGitRepo)
        assertTrue(listing.folders[1].isGitRepo)
        assertEquals("/srv/dev/Projects/My App", listing.folders[1].fullPath)
        assertFalse(listing.folders[2].isGitRepo)
    }

    @Test
    fun parseFolderListingHandlesRootAndEmptyFolders() {
        val rootListing = HerdrCoreParser.parseFolderListing(
            """
            HOME	/srv/dev
            PWD	/
            DIR	opt	0
            """.trimIndent()
        )
        assertNull(rootListing.parentPath)
        assertEquals("/opt", rootListing.folders.single().fullPath)

        val oneLevelDown = HerdrCoreParser.parseFolderListing(
            """
            HOME	/srv/dev
            PWD	/opt
            """.trimIndent()
        )
        assertEquals("/", oneLevelDown.parentPath)
        assertTrue(oneLevelDown.folders.isEmpty())
    }

    @Test
    fun demoBackendListFoldersReturnsSimulatedHomeAndProjects() = runBlocking {
        val demo = DemoAgentBackend(autoTick = false)
        try {
            val homeDefault = demo.listFolders(path = null, includeHidden = false).getOrThrow()
            assertEquals("~", homeDefault.currentPath)
            assertEquals("~", homeDefault.homePath)
            assertNull(homeDefault.parentPath)
            assertEquals(listOf("Desktop", "Documents", "Downloads", "Projects"), homeDefault.folders.map { it.name })

            val homeHidden = demo.listFolders(path = "~", includeHidden = true).getOrThrow()
            assertTrue(homeHidden.folders.any { it.name == ".config" && it.fullPath == "~/.config" })

            val projects = demo.listFolders(path = "~/Projects", includeHidden = false).getOrThrow()
            assertEquals("~", projects.parentPath)
            assertEquals(4, projects.folders.size)
            assertTrue(projects.folders.all { it.isGitRepo })
            assertTrue(projects.folders.any { it.fullPath == "~/Projects/spatial-agents" })
        } finally {
            demo.close()
        }
    }

    @Test
    fun equivalentWorkspacePathAvoidsTildeVsAbsoluteDuplication() {
        val existing = listOf("~/Projects/spatial-agents", "/opt/shared")
        assertEquals(
            "~/Projects/spatial-agents",
            TeamOrbitHelper.resolveEquivalentWorkspacePath(
                selectedPath = "/srv/dev/Projects/spatial-agents/",
                existingPaths = existing,
                homePath = "/srv/dev",
            ),
        )
        assertEquals(
            "/srv/dev/Projects/new-app",
            TeamOrbitHelper.resolveEquivalentWorkspacePath(
                selectedPath = "/srv/dev/Projects/new-app",
                existingPaths = existing,
                homePath = "/srv/dev",
            ),
        )
    }

    @Test
    fun herdrCoreBackendListFoldersQuotesTargetSafelyAndParsesOutput() = runBlocking {
        val executed = mutableListOf<String>()
        val fakeClient = object : SshClient {
            override val hostFingerprint: String = "SHA256:fake"
            override suspend fun exec(command: String, timeoutMs: Long): Result<SshExecResult> {
                executed += command
                return when {
                    command.contains("command -v herdr-core") -> Result.success(SshExecResult(0, "/usr/bin/herdr-core\n", ""))
                    command.contains("ls --json") -> Result.success(SshExecResult(0, """{"terminals":[]}""", ""))
                    else -> Result.success(
                        SshExecResult(
                            0,
                            "HOME\t/srv/dev\nPWD\t/srv/dev/Projects\nDIR\tsample-repo\t1\n",
                            "",
                        )
                    )
                }
            }
            override fun startStream(command: String, listener: SshLineListener): SshStreamHandle =
                object : SshStreamHandle { override fun stop() = Unit }
            override fun startPty(command: String, cols: Int, rows: Int, listener: SshPtyListener): SshPtyHandle? = null
            override fun disconnect() = Unit
        }
        val factory = object : SshClientFactory {
            override suspend fun connect(profile: HostProfile): Result<SshClient> = Result.success(fakeClient)
        }
        val backend = HerdrCoreBackend(
            profile = HostProfile(id = "test", name = "Test", host = "example.invalid", username = "dev", password = "pw"),
            sshFactory = factory,
            autoConnect = false,
        )
        try {
            backend.connectNow().getOrThrow()
            val unsafeInput = "~/Projects/$(touch /tmp/pwn)'bad"
            val listing = backend.listFolders(path = unsafeInput, includeHidden = true).getOrThrow()
            assertEquals("sample-repo", listing.folders.single().name)
            assertTrue(listing.folders.single().isGitRepo)

            val listCmd = executed.last()
            assertTrue(
                "Target path must be single-quoted via shellQuote",
                listCmd.contains(HerdrCoreParser.shellQuote(unsafeInput)),
            )
            assertTrue("Command must pass hidden flag 1", listCmd.trimEnd().endsWith(" 1"))
        } finally {
            backend.close()
        }
    }
}
