package com.spatialagents.app.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCommandRouterTest {

    @Test
    fun parsesBilingualApproveRejectAndRetryCommands() {
        assertEquals(VoiceIntent.Approve, VoiceCommandRouter.parse("Approve"))
        assertEquals(VoiceIntent.Approve, VoiceCommandRouter.parse("go ahead!"))
        assertEquals(VoiceIntent.Approve, VoiceCommandRouter.parse("批准。"))
        assertEquals(VoiceIntent.Approve, VoiceCommandRouter.parse("同意"))

        assertEquals(VoiceIntent.Reject(null), VoiceCommandRouter.parse("reject"))
        assertEquals(VoiceIntent.Reject("too risky"), VoiceCommandRouter.parse("reject too risky"))
        assertEquals(VoiceIntent.Reject("先别部署"), VoiceCommandRouter.parse("拒绝：先别部署"))

        assertEquals(VoiceIntent.Retry, VoiceCommandRouter.parse("Retry!"))
        assertEquals(VoiceIntent.Retry, VoiceCommandRouter.parse("重试"))
    }

    @Test
    fun parsesDiffTerminalTeamAndPromptIntents() {
        assertEquals(VoiceIntent.ShowDiff, VoiceCommandRouter.parse("Show diff"))
        assertEquals(VoiceIntent.ShowDiff, VoiceCommandRouter.parse("查看差异"))
        assertEquals(VoiceIntent.OpenTerminal, VoiceCommandRouter.parse("open terminal"))
        assertEquals(VoiceIntent.OpenTerminal, VoiceCommandRouter.parse("打开终端"))

        assertEquals(
            VoiceIntent.DispatchTeam("run gradle tests"),
            VoiceCommandRouter.parse("Team run gradle tests."),
        )
        assertEquals(
            VoiceIntent.DispatchTeam("重构空间布局"),
            VoiceCommandRouter.parse("团队：重构空间布局。"),
        )
        assertEquals(
            VoiceIntent.Prompt("Add unit tests for SSH reconnect"),
            VoiceCommandRouter.parse("Add unit tests for SSH reconnect."),
        )
        assertNull(VoiceCommandRouter.parse("   "))
    }

    @Test
    fun quickPromptCatalogShipsBilingualCommands() {
        assertTrue(QuickPromptCatalog.commands.size >= 5)
        assertTrue(QuickPromptCatalog.commands.any { it.chip == "/diff" })
        assertTrue(QuickPromptCatalog.commands.all { it.promptEn.isNotBlank() && it.promptZh.isNotBlank() })
    }
}
