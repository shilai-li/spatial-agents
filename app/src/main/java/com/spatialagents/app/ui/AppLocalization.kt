package com.spatialagents.app.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import com.spatialagents.app.backend.AgentRolePreset
import com.spatialagents.app.backend.AgentStatus
import com.spatialagents.app.backend.DemoTourPhase
import com.spatialagents.app.backend.LowQuotaPolicy
import com.spatialagents.app.spatial.BotStyleOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Supported in-app UI languages (English and Simplified Chinese), matching the live bilingual
 * switcher in `design/presentation.html`.
 */
enum class AppLanguage(
    val code: String,
    val displayLabel: String,
) {
    ENGLISH("en", "EN"),
    CHINESE("zh", "中文");

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: ENGLISH
    }
}

/**
 * Process-wide language state shared across all PICO OS 6.3 WindowContainers (Main Hub,
 * Account Quota, Live Terminal, 3D Pods, Desk Orbit, and MR Room Mode), persisted on-device
 * in SharedPreferences.
 */
object AppLanguageController {
    private const val PREFS_NAME = "spatial_agents_prefs"
    private const val KEY_LANGUAGE = "app_language"

    private val _language = MutableStateFlow(AppLanguage.ENGLISH)
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        val ctx = context.applicationContext ?: context
        appContext = ctx
        val sharedPrefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sharedPrefs
        val saved = sharedPrefs.getString(KEY_LANGUAGE, AppLanguage.ENGLISH.code)
        _language.value = AppLanguage.fromCode(saved)
    }

    fun setLanguage(lang: AppLanguage) {
        _language.value = lang
        val targetPrefs = prefs
            ?: appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        targetPrefs?.edit()?.putString(KEY_LANGUAGE, lang.code)?.apply()
    }

    fun toggle(): AppLanguage {
        val next = when (_language.value) {
            AppLanguage.ENGLISH -> AppLanguage.CHINESE
            AppLanguage.CHINESE -> AppLanguage.ENGLISH
        }
        setLanguage(next)
        return next
    }
}

@Composable
fun currentAppLanguage(): AppLanguage = AppLanguageController.language.collectAsState().value

@Composable
fun tr(en: String, zh: String): String = tr(currentAppLanguage(), en, zh)

fun tr(lang: AppLanguage, en: String, zh: String): String =
    if (lang == AppLanguage.CHINESE) zh else en

/**
 * Pure bilingual string resolvers for domain enums, 3D bot styles, guided demo captions,
 * and quota labels — kept 1:1 with `design/presentation.html`.
 */
object AppStrings {
    private val RESET_DURATION_REGEX = Regex(
        pattern = "^resets(?:\\s+in)?\\s+(?:(\\d+)\\s*d)?\\s*(?:(\\d+)\\s*h)?\\s*(?:(\\d+)\\s*m)?$",
        option = RegexOption.IGNORE_CASE,
    )
    private val NUMBER_PREFIX_REGEX = Regex("^\\d+\\.\\s*")

    fun roleName(lang: AppLanguage, role: AgentRolePreset): String = when (role) {
        AgentRolePreset.ARCHITECT -> tr(lang, "Architect", "架构师")
        AgentRolePreset.BUILDER -> tr(lang, "Builder", "开发者")
        AgentRolePreset.QA -> tr(lang, "QA Tester", "测试员")
        AgentRolePreset.REVIEWER -> tr(lang, "Reviewer", "审查员")
        AgentRolePreset.RESEARCHER -> tr(lang, "Researcher", "研究员")
    }

    fun roleDescription(lang: AppLanguage, role: AgentRolePreset): String = when (role) {
        AgentRolePreset.ARCHITECT -> tr(lang, "Designs plan & coordinates tasks", "规划方案与协调任务")
        AgentRolePreset.BUILDER -> tr(lang, "Implements features & edits code", "编写功能与修改代码")
        AgentRolePreset.QA -> tr(lang, "Runs tests & verifies builds", "运行测试与验证构建")
        AgentRolePreset.REVIEWER -> tr(lang, "Audits diff, safety & spatial UX", "审查代码、安全与空间体验")
        AgentRolePreset.RESEARCHER -> tr(lang, "Inspects SDK APIs & references", "查阅 SDK 接口与文档")
    }

    fun statusLabel(lang: AppLanguage, status: AgentStatus): String = when (status) {
        AgentStatus.RUNNING -> tr(lang, "Running", "运行中")
        AgentStatus.IDLE -> tr(lang, "Idle", "空闲")
        AgentStatus.NEEDS_APPROVAL -> tr(lang, "Needs Approval", "待审批")
        AgentStatus.ERROR -> tr(lang, "Error", "错误")
    }

    fun policyLabel(lang: AppLanguage, policy: LowQuotaPolicy): String = when (policy) {
        LowQuotaPolicy.PAUSE_AND_ASK -> tr(lang, "Pause & Ask", "暂停并询问")
        LowQuotaPolicy.WARN_ONLY -> tr(lang, "Warn Only", "仅提示")
        LowQuotaPolicy.AUTO_FALLBACK -> tr(lang, "Auto-Fallback", "自动切换")
    }

    fun guidedDemoCaption(lang: AppLanguage, phase: DemoTourPhase): String = when (phase) {
        DemoTourPhase.LAUNCH_AND_DELEGATE -> tr(
            lang,
            "1/6 · Spatial launch — Orchestrator wiring specialists",
            "1/6 · 空间启动 — 调度核心正在连线各专职代理",
        )
        DemoTourPhase.TRIGGER_APPROVAL -> tr(
            lang,
            "2/6 · Builder needs approval — 3D bot swims closer",
            "2/6 · 开发者需要审批 — 3D 机器人主动游近提示",
        )
        DemoTourPhase.OPEN_QUOTA_LOW -> tr(
            lang,
            "3/6 · Account Quota (right, 72 dp) — Claude 0% drains 3D capsule",
            "3/6 · 账号额度（右侧 72 dp）— Claude 0% 排空 3D 玻璃胶囊",
        )
        DemoTourPhase.OPEN_TERMINAL -> tr(
            lang,
            "4/6 · Live Terminal chains 72 dp right of Quota",
            "4/6 · 实时终端在额度窗口右侧 72 dp 顺延展开",
        )
        DemoTourPhase.APPROVE_CELEBRATE -> tr(
            lang,
            "5/6 · Approved — emerald celebration jump & shockwave",
            "5/6 · 已批准 — 翡翠庆祝跳跃与冲击波扩散",
        )
        DemoTourPhase.OPEN_DESK_ORBIT -> tr(
            lang,
            "6/6 · Desk Orbit opens 128 dp below — grab to place on desk",
            "6/6 · 桌面轨道在下方 128 dp 展开 — 可拖放至实体桌面",
        )
        DemoTourPhase.COMPLETE -> tr(
            lang,
            "Tour complete — drag the orbit, open Terminal, or try Room Mode",
            "导览完成 — 可拖动 3D 轨道、打开终端或体验房间模式",
        )
    }

    fun botLabel(lang: AppLanguage, option: BotStyleOption): String = when (option) {
        BotStyleOption.SWARM_BLOBS -> tr(lang, option.displayName, "多态集群（混搭）")
        BotStyleOption.CUTE_DOT -> tr(lang, option.displayName, "珍珠圆点")
        BotStyleOption.PINK_ORB -> tr(lang, option.displayName, "1. 粉红糯米球")
        BotStyleOption.BLUE_CLOUD -> tr(lang, option.displayName, "2. 晴空蓝云朵")
        BotStyleOption.VIOLET_STAR -> tr(lang, option.displayName, "3. 紫罗兰星云")
        BotStyleOption.ORANGE_TRI -> tr(lang, option.displayName, "4. 橘子圆三角")
        BotStyleOption.SILVER_DROP -> tr(lang, option.displayName, "5. 银雾小水滴")
        BotStyleOption.MINT_HEART -> tr(lang, option.displayName, "6. 薄荷甜心")
        BotStyleOption.SUNNY_DAISY -> tr(lang, option.displayName, "7. 暖阳小雏菊")
        BotStyleOption.CORAL_BEAN -> tr(lang, option.displayName, "8. 珊瑚果冻豆")
        BotStyleOption.CYAN_HEX -> tr(lang, option.displayName, "9. 青瓷六角宝")
        BotStyleOption.INDIGO_MOON -> tr(lang, option.displayName, "10. 靛蓝弯月")
        BotStyleOption.PEACH_DUMPLING -> tr(lang, option.displayName, "11. 蜜桃小汤圆")
        BotStyleOption.LIME_CLOVER -> tr(lang, option.displayName, "12. 青柠三叶草")
        BotStyleOption.BERRY_GHOST -> tr(lang, option.displayName, "13. 莓果小幽灵")
        BotStyleOption.LEMON_STARFISH -> tr(lang, option.displayName, "14. 柠檬胖海星")
        BotStyleOption.SKY_WHALE -> tr(lang, option.displayName, "15. 天蓝小鲸鱼")
        BotStyleOption.ROSE_TULIP -> tr(lang, option.displayName, "16. 玫瑰郁金香")
        BotStyleOption.TEAL_DIAMOND -> tr(lang, option.displayName, "17. 碧玉圆菱晶")
        BotStyleOption.APRICOT_CAT -> tr(lang, option.displayName, "18. 杏仁小橘猫")
        BotStyleOption.PERIWINKLE_PILL -> tr(lang, option.displayName, "19. 蓝紫棉花糖")
        BotStyleOption.EMERALD_SPROUT -> tr(lang, option.displayName, "20. 翡翠小芽宝")
        BotStyleOption.MAGENTA_BUTTERFLY -> tr(lang, option.displayName, "21. 品红小蝴蝶")
        BotStyleOption.GOLD_CROWN -> tr(lang, option.displayName, "22. 暖金小皇冠")
        BotStyleOption.ICE_PENGUIN -> tr(lang, option.displayName, "23. 冰川小企鹅")
        BotStyleOption.CRIMSON_APPLE -> tr(lang, option.displayName, "24. 糖心红苹果")
        BotStyleOption.PLUM_OWL -> tr(lang, option.displayName, "25. 梅紫猫头鹰")
    }

    fun botShortLabel(lang: AppLanguage, option: BotStyleOption): String {
        if (lang == AppLanguage.ENGLISH) return option.shortLabel
        return when (option) {
            BotStyleOption.SWARM_BLOBS -> "多态集群"
            BotStyleOption.CUTE_DOT -> "珍珠圆点"
            else -> botLabel(AppLanguage.CHINESE, option).replace(NUMBER_PREFIX_REGEX, "").trim()
        }
    }

    fun botSubtitle(lang: AppLanguage, option: BotStyleOption): String = when (option) {
        BotStyleOption.SWARM_BLOBS -> tr(lang, option.subtitle, "每个角色自动匹配独特 Q 弹造型")
        BotStyleOption.CUTE_DOT -> tr(lang, option.subtitle, "经典珍珠球 · 护目镜、腮红与光环")
        BotStyleOption.PINK_ORB -> tr(lang, option.subtitle, "圆润亮粉糯米团")
        BotStyleOption.BLUE_CLOUD -> tr(lang, option.subtitle, "蓬松花瓣晴空云")
        BotStyleOption.VIOLET_STAR -> tr(lang, option.subtitle, "鼓鼓四角幸运星")
        BotStyleOption.ORANGE_TRI -> tr(lang, option.subtitle, "圆角软萌柑橘三角")
        BotStyleOption.SILVER_DROP -> tr(lang, option.subtitle, "顺滑冷灰小水滴")
        BotStyleOption.MINT_HEART -> tr(lang, option.subtitle, "清新薄荷饱满爱心")
        BotStyleOption.SUNNY_DAISY -> tr(lang, option.subtitle, "奶油暖黄小花朵")
        BotStyleOption.CORAL_BEAN -> tr(lang, option.subtitle, "软糯珊瑚糖豆")
        BotStyleOption.CYAN_HEX -> tr(lang, option.subtitle, "清透冰青宝石抱枕")
        BotStyleOption.INDIGO_MOON -> tr(lang, option.subtitle, "梦幻蓝紫弯月亮")
        BotStyleOption.PEACH_DUMPLING -> tr(lang, option.subtitle, "暖粉蜜桃糯米包")
        BotStyleOption.LIME_CLOVER -> tr(lang, option.subtitle, "鲜绿幸运三叶草")
        BotStyleOption.BERRY_GHOST -> tr(lang, option.subtitle, "波浪边薰衣草小幽灵")
        BotStyleOption.LEMON_STARFISH -> tr(lang, option.subtitle, "软萌五角柠檬海星")
        BotStyleOption.SKY_WHALE -> tr(lang, option.subtitle, "圆滚滚天蓝小鲸宝")
        BotStyleOption.ROSE_TULIP -> tr(lang, option.subtitle, "柔粉三瓣郁金香泡芙")
        BotStyleOption.TEAL_DIAMOND -> tr(lang, option.subtitle, "圆润水青软菱晶")
        BotStyleOption.APRICOT_CAT -> tr(lang, option.subtitle, "带猫耳的杏色麻薯球")
        BotStyleOption.PERIWINKLE_PILL -> tr(lang, option.subtitle, "软绵蓝紫胶囊糖")
        BotStyleOption.EMERALD_SPROUT -> tr(lang, option.subtitle, "顶着嫩芽的翡翠团子")
        BotStyleOption.MAGENTA_BUTTERFLY -> tr(lang, option.subtitle, "双翼蓬松蝴蝶抱枕")
        BotStyleOption.GOLD_CROWN -> tr(lang, option.subtitle, "琥珀暖金三峰软冠")
        BotStyleOption.ICE_PENGUIN -> tr(lang, option.subtitle, "冰蓝梨形胖企鹅")
        BotStyleOption.CRIMSON_APPLE -> tr(lang, option.subtitle, "亮泽糖果红苹果团")
        BotStyleOption.PLUM_OWL -> tr(lang, option.subtitle, "带耳簇的梅紫猫头鹰")
    }

    fun quotaResetLabel(lang: AppLanguage, rawResetLabel: String): String {
        if (lang == AppLanguage.ENGLISH) return rawResetLabel
        val trimmed = rawResetLabel.trim()
        if (trimmed.equals("Local / unlimited", ignoreCase = true)) {
            return "本地 / 无限制"
        }
        val match = RESET_DURATION_REGEX.matchEntire(trimmed) ?: return rawResetLabel
        val days = match.groupValues[1]
        val hours = match.groupValues[2]
        val mins = match.groupValues[3]
        if (days.isEmpty() && hours.isEmpty() && mins.isEmpty()) {
            return rawResetLabel
        }
        val sb = StringBuilder()
        if (days.isNotEmpty()) sb.append(days).append("天")
        if (hours.isNotEmpty()) sb.append(hours).append("小时")
        if (mins.isNotEmpty()) {
            val minuteUnit = if (days.isEmpty() && hours.isEmpty()) "分钟" else "分"
            sb.append(mins).append(minuteUnit)
        }
        sb.append("后重置")
        return sb.toString()
    }

    fun quotaWindowLabel(lang: AppLanguage, rawWindowLabel: String): String {
        if (lang == AppLanguage.ENGLISH) return rawWindowLabel
        return when (rawWindowLabel.trim().lowercase()) {
            "5-hour window", "5h window" -> "5小时窗口"
            "5h session", "5-hour session" -> "5小时会话"
            "session quota", "session" -> "会话额度"
            "monthly cap", "monthly" -> "月度上限"
            "weekly", "weekly quota", "weekly cap" -> "每周额度"
            "daily", "daily cap" -> "每日额度"
            else -> rawWindowLabel
        }
    }
}
