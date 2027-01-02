package com.spatialagents.app.ui

import com.spatialagents.app.backend.AgentRolePreset
import com.spatialagents.app.backend.AgentStatus
import com.spatialagents.app.backend.DemoTourPhase
import com.spatialagents.app.backend.LowQuotaPolicy
import com.spatialagents.app.spatial.BotStyleOption
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLocalizationTest {

    @After
    fun tearDown() {
        AppLanguageController.setLanguage(AppLanguage.ENGLISH)
    }

    private fun String.containsCjk(): Boolean =
        any { ch -> Character.UnicodeScript.of(ch.code) == Character.UnicodeScript.HAN }

    @Test
    fun appLanguageFromCodeParsesKnownAndDefaultsToChinese() {
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromCode("en"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromCode("EN"))
        assertEquals(AppLanguage.CHINESE, AppLanguage.fromCode("zh"))
        assertEquals(AppLanguage.CHINESE, AppLanguage.fromCode("ZH"))
        assertEquals(AppLanguage.CHINESE, AppLanguage.fromCode(null))
        assertEquals(AppLanguage.CHINESE, AppLanguage.fromCode(""))
        assertEquals(AppLanguage.CHINESE, AppLanguage.fromCode("fr"))
    }

    @Test
    fun controllerSetLanguageAndToggleRoundTrip() {
        AppLanguageController.setLanguage(AppLanguage.ENGLISH)
        assertEquals(AppLanguage.ENGLISH, AppLanguageController.language.value)

        val toZh = AppLanguageController.toggle()
        assertEquals(AppLanguage.CHINESE, toZh)
        assertEquals(AppLanguage.CHINESE, AppLanguageController.language.value)

        val backToEn = AppLanguageController.toggle()
        assertEquals(AppLanguage.ENGLISH, backToEn)
        assertEquals(AppLanguage.ENGLISH, AppLanguageController.language.value)

        AppLanguageController.setLanguage(AppLanguage.CHINESE)
        assertEquals(AppLanguage.CHINESE, AppLanguageController.language.value)
        AppLanguageController.setLanguage(AppLanguage.ENGLISH)
        assertEquals(AppLanguage.ENGLISH, AppLanguageController.language.value)
    }

    @Test
    fun pureTrHelperSelectsByLanguage() {
        assertEquals("Hello", tr(AppLanguage.ENGLISH, "Hello", "你好"))
        assertEquals("你好", tr(AppLanguage.CHINESE, "Hello", "你好"))
    }

    @Test
    fun allBotStylesHaveDistinctNonBlankBilingualLabelsAndSubtitles() {
        assertTrue(BotStyleOption.entries.size >= 27)
        for (option in BotStyleOption.entries) {
            val enLabel = AppStrings.botLabel(AppLanguage.ENGLISH, option)
            val zhLabel = AppStrings.botLabel(AppLanguage.CHINESE, option)
            assertTrue("EN botLabel blank for $option", enLabel.isNotBlank())
            assertTrue("ZH botLabel blank for $option", zhLabel.isNotBlank())
            assertNotEquals("botLabel identical for $option", enLabel, zhLabel)
            assertTrue("ZH botLabel missing CJK for $option: $zhLabel", zhLabel.containsCjk())

            val enShort = AppStrings.botShortLabel(AppLanguage.ENGLISH, option)
            val zhShort = AppStrings.botShortLabel(AppLanguage.CHINESE, option)
            assertTrue("EN botShortLabel blank for $option", enShort.isNotBlank())
            assertTrue("ZH botShortLabel blank for $option", zhShort.isNotBlank())
            assertNotEquals("botShortLabel identical for $option", enShort, zhShort)
            assertTrue("ZH botShortLabel missing CJK for $option: $zhShort", zhShort.containsCjk())

            val enSub = AppStrings.botSubtitle(AppLanguage.ENGLISH, option)
            val zhSub = AppStrings.botSubtitle(AppLanguage.CHINESE, option)
            assertTrue("EN botSubtitle blank for $option", enSub.isNotBlank())
            assertTrue("ZH botSubtitle blank for $option", zhSub.isNotBlank())
            assertNotEquals("botSubtitle identical for $option", enSub, zhSub)
            assertTrue("ZH botSubtitle missing CJK for $option: $zhSub", zhSub.containsCjk())
        }
    }

    @Test
    fun allRolesStatusesPoliciesAndGuidedDemoPhasesHaveBilingualStrings() {
        for (role in AgentRolePreset.entries) {
            val enName = AppStrings.roleName(AppLanguage.ENGLISH, role)
            val zhName = AppStrings.roleName(AppLanguage.CHINESE, role)
            assertTrue(enName.isNotBlank())
            assertTrue(zhName.isNotBlank())
            assertNotEquals(enName, zhName)
            assertTrue(zhName.containsCjk())

            val enDesc = AppStrings.roleDescription(AppLanguage.ENGLISH, role)
            val zhDesc = AppStrings.roleDescription(AppLanguage.CHINESE, role)
            assertTrue(enDesc.isNotBlank())
            assertTrue(zhDesc.isNotBlank())
            assertNotEquals(enDesc, zhDesc)
            assertTrue(zhDesc.containsCjk())
        }

        for (status in AgentStatus.entries) {
            val en = AppStrings.statusLabel(AppLanguage.ENGLISH, status)
            val zh = AppStrings.statusLabel(AppLanguage.CHINESE, status)
            assertTrue(en.isNotBlank())
            assertTrue(zh.isNotBlank())
            assertNotEquals(en, zh)
            assertTrue(zh.containsCjk())
        }

        for (policy in LowQuotaPolicy.entries) {
            val en = AppStrings.policyLabel(AppLanguage.ENGLISH, policy)
            val zh = AppStrings.policyLabel(AppLanguage.CHINESE, policy)
            assertTrue(en.isNotBlank())
            assertTrue(zh.isNotBlank())
            assertNotEquals(en, zh)
            assertTrue(zh.containsCjk())
        }

        for (phase in DemoTourPhase.entries) {
            val en = AppStrings.guidedDemoCaption(AppLanguage.ENGLISH, phase)
            val zh = AppStrings.guidedDemoCaption(AppLanguage.CHINESE, phase)
            assertTrue(en.isNotBlank())
            assertTrue(zh.isNotBlank())
            assertNotEquals(en, zh)
            assertTrue(zh.containsCjk())
        }
    }

    @Test
    fun quotaResetLabelTranslatesDurationsAndFallsBackCleanly() {
        assertEquals(
            "Resets in 2h 18m",
            AppStrings.quotaResetLabel(AppLanguage.ENGLISH, "Resets in 2h 18m"),
        )
        assertEquals(
            "2小时18分后重置",
            AppStrings.quotaResetLabel(AppLanguage.CHINESE, "Resets in 2h 18m"),
        )
        assertEquals(
            "2小时18分后重置",
            AppStrings.quotaResetLabel(AppLanguage.CHINESE, "resets 2h 18m"),
        )
        assertEquals(
            "42分钟后重置",
            AppStrings.quotaResetLabel(AppLanguage.CHINESE, "Resets in 42m"),
        )
        assertEquals(
            "42分钟后重置",
            AppStrings.quotaResetLabel(AppLanguage.CHINESE, "resets 42m"),
        )
        assertEquals(
            "12天后重置",
            AppStrings.quotaResetLabel(AppLanguage.CHINESE, "Resets in 12d"),
        )
        assertEquals(
            "12天后重置",
            AppStrings.quotaResetLabel(AppLanguage.CHINESE, "resets 12d"),
        )
        assertEquals(
            "本地 / 无限制",
            AppStrings.quotaResetLabel(AppLanguage.CHINESE, "Local / unlimited"),
        )
        assertEquals(
            "Custom window",
            AppStrings.quotaResetLabel(AppLanguage.CHINESE, "Custom window"),
        )
    }

    @Test
    fun quotaWindowLabelTranslatesKnownWindowsAndFallsBackCleanly() {
        assertEquals(
            "5-hour window",
            AppStrings.quotaWindowLabel(AppLanguage.ENGLISH, "5-hour window"),
        )
        assertEquals(
            "5小时窗口",
            AppStrings.quotaWindowLabel(AppLanguage.CHINESE, "5-hour window"),
        )
        assertEquals(
            "5小时会话",
            AppStrings.quotaWindowLabel(AppLanguage.CHINESE, "5h Session"),
        )
        assertEquals(
            "会话额度",
            AppStrings.quotaWindowLabel(AppLanguage.CHINESE, "Session quota"),
        )
        assertEquals(
            "月度上限",
            AppStrings.quotaWindowLabel(AppLanguage.CHINESE, "Monthly cap"),
        )
        assertEquals(
            "每周额度",
            AppStrings.quotaWindowLabel(AppLanguage.CHINESE, "Weekly"),
        )
        assertEquals(
            "Enterprise tier",
            AppStrings.quotaWindowLabel(AppLanguage.CHINESE, "Enterprise tier"),
        )
    }
}
