package com.spatialagents.app.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.spatialagents.app.spatial.SpatialPermissionHelper
import com.spatialagents.app.ui.AppLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Structured intent parsed from a natural spoken utterance in EN or Simplified Chinese.
 */
sealed class VoiceIntent {
    data object Approve : VoiceIntent()
    data class Reject(val reason: String? = null) : VoiceIntent()
    data object Retry : VoiceIntent()
    data object OpenTerminal : VoiceIntent()
    data object ShowDiff : VoiceIntent()
    data class DispatchTeam(val goal: String) : VoiceIntent()
    data class Prompt(val text: String) : VoiceIntent()
}

data class QuickSlashCommand(
    val chip: String,
    val labelEn: String,
    val labelZh: String,
    val promptEn: String,
    val promptZh: String,
)

/**
 * 1-tap XR slash-command chips that eliminate virtual keyboard friction for the 5 most common
 * multi-agent coding supervision operations.
 */
object QuickPromptCatalog {
    val commands: List<QuickSlashCommand> = listOf(
        QuickSlashCommand(
            chip = "/diff",
            labelEn = "Diff",
            labelZh = "差异",
            promptEn = "Summarize git diff, modified files, and any risky changes.",
            promptZh = "总结当前 git diff 修改文件列表及潜在风险。",
        ),
        QuickSlashCommand(
            chip = "/test",
            labelEn = "Test",
            labelZh = "测试",
            promptEn = "Run the full unit test suite and report any failures.",
            promptZh = "运行全部单元测试并汇报任何失败项。",
        ),
        QuickSlashCommand(
            chip = "/fix",
            labelEn = "Fix",
            labelZh = "修复",
            promptEn = "Diagnose the latest error, patch the root cause, and re-verify.",
            promptZh = "定位最新报错根因、提交修复并重新验证。",
        ),
        QuickSlashCommand(
            chip = "/review",
            labelEn = "Review",
            labelZh = "审查",
            promptEn = "Audit the current patch for security, edge cases, and PICO 6.3 spatial UX.",
            promptZh = "审查当前补丁的安全性、边界条件与 PICO 6.3 空间体验。",
        ),
        QuickSlashCommand(
            chip = "/plan",
            labelEn = "Plan",
            labelZh = "方案",
            promptEn = "Propose a concise step-by-step plan before modifying any files.",
            promptZh = "在修改文件前先给出简洁清晰的分步实施方案。",
        ),
    )
}

/**
 * Pure-Kotlin bilingual voice intent parser (JVM unit-testable).
 * Routes short control commands hands-free (`Approve`, `Reject`, `Retry`, `Show Diff`, `Open Terminal`)
 * and forwards richer utterances as either team missions or direct agent prompts.
 */
object VoiceCommandRouter {
    private val approveTokens = setOf(
        "approve", "approved", "yes", "confirm", "go ahead", "ship it", "lgtm", "accept",
        "批准", "同意", "通过", "确认", "允许", "好的", "可以",
    )
    private val rejectExactTokens = setOf(
        "reject", "rejected", "deny", "cancel", "no", "abort", "stop that",
        "拒绝", "驳回", "取消", "不同意", "不通过",
    )
    private val retryTokens = setOf(
        "retry", "try again", "rerun", "re-run", "recover",
        "重试", "重新运行", "再试一次", "恢复",
    )
    private val diffTokens = setOf(
        "show diff", "open diff", "view diff", "diff", "changes", "show changes",
        "查看差异", "看差异", "查看代码变更", "代码变更", "差异",
    )
    private val terminalTokens = setOf(
        "open terminal", "show terminal", "terminal", "inspect",
        "打开终端", "查看终端", "终端",
    )
    private val teamPrefixes = listOf(
        "team ", "swarm ", "all agents ", "dispatch ", "everyone ",
        "团队", "蜂群", "所有人", "派发", "全部代理",
    )

    fun parse(rawTranscript: String): VoiceIntent? {
        val clean = rawTranscript.trim()
            .trimEnd('.', '!', '?', '。', '！', '？')
            .trim()
        if (clean.isEmpty()) return null
        val lower = clean.lowercase()

        if (lower in approveTokens) return VoiceIntent.Approve
        if (lower in rejectExactTokens) return VoiceIntent.Reject()
        if (lower.startsWith("reject ") || lower.startsWith("deny ")) {
            val reason = clean.substringAfter(' ').trim().takeIf { it.isNotEmpty() }
            return VoiceIntent.Reject(reason)
        }
        if (clean.startsWith("拒绝") && clean.length > 2) {
            return VoiceIntent.Reject(clean.removePrefix("拒绝").trimStart('：', ':', ' '))
        }
        if (lower in retryTokens) return VoiceIntent.Retry
        if (lower in diffTokens) return VoiceIntent.ShowDiff
        if (lower in terminalTokens) return VoiceIntent.OpenTerminal

        for (prefix in teamPrefixes) {
            if (lower.startsWith(prefix)) {
                val remainder = clean.substring(prefix.length).trimStart(':', '：', ',', '，', ' ')
                if (remainder.isNotEmpty()) {
                    return VoiceIntent.DispatchTeam(remainder)
                }
            }
        }
        return VoiceIntent.Prompt(clean)
    }
}

data class VoiceListenState(
    val isListening: Boolean = false,
    val partialTranscript: String = "",
    val rmsLevel: Float = 0f,
    val statusNote: String? = null,
    val simulatedMode: Boolean = false,
)

/**
 * Spatial voice input driver wrapping Android [SpeechRecognizer] with graceful fallback
 * for standalone headsets or Demo Mode where cloud/system speech services may be absent.
 */
class SpatialVoiceController(private val context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var activeCallback: ((String) -> Unit)? = null
    private var simulatedDemoCursor = 0

    private val _state = MutableStateFlow(VoiceListenState())
    val state: StateFlow<VoiceListenState> = _state.asStateFlow()

    private val demoSimulatedUtterancesEn = listOf(
        "Team run unit tests and verify PICO 6.3 spatial hover capsules",
        "Show diff",
        "Approve",
        "Diagnose the SSH keepalive timeout and propose a minimal fix",
    )
    private val demoSimulatedUtterancesZh = listOf(
        "团队运行单元测试并验证 PICO 6.3 空间注视高亮交互",
        "查看差异",
        "批准",
        "排查 SSH 保活超时问题并给出最小化修复方案",
    )

    fun startListening(
        language: AppLanguage,
        isDemoMode: Boolean,
        onFinalTranscript: (String) -> Unit,
    ) {
        if (_state.value.isListening) {
            stopListening()
            return
        }
        activeCallback = onFinalTranscript

        val hasAudioPerm = SpatialPermissionHelper.refreshAudio(context)
        val hasRecognizer = runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)

        if (!hasAudioPerm && !isDemoMode) {
            SpatialPermissionHelper.requestAudioPermission(context)
            _state.value = VoiceListenState(
                isListening = false,
                statusNote = if (language == AppLanguage.CHINESE) {
                    "请授予麦克风权限后再试"
                } else {
                    "Grant microphone permission, then tap Voice again"
                },
            )
            return
        }

        if (!hasRecognizer || !hasAudioPerm) {
            // Graceful simulated dictation preview when running offline/without system ASR
            runSimulatedDictation(language, onFinalTranscript)
            return
        }

        mainHandler.post {
            runCatching {
                recognizer?.destroy()
                val sr = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
                recognizer = sr
                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        _state.value = VoiceListenState(
                            isListening = true,
                            partialTranscript = "",
                            rmsLevel = 0.25f,
                            statusNote = if (language == AppLanguage.CHINESE) "正在聆听…" else "Listening…",
                        )
                    }

                    override fun onBeginningOfSpeech() = Unit

                    override fun onRmsChanged(rmsdB: Float) {
                        val norm = ((rmsdB + 2f) / 12f).coerceIn(0.08f, 1.0f)
                        _state.value = _state.value.copy(rmsLevel = norm)
                    }

                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() {
                        _state.value = _state.value.copy(
                            statusNote = if (language == AppLanguage.CHINESE) "正在识别…" else "Transcribing…",
                        )
                    }

                    override fun onError(error: Int) {
                        if (isDemoMode && (error == SpeechRecognizer.ERROR_CLIENT ||
                                error == SpeechRecognizer.ERROR_NO_MATCH ||
                                error == SpeechRecognizer.ERROR_NETWORK ||
                                error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY)
                        ) {
                            runSimulatedDictation(language, onFinalTranscript)
                            return
                        }
                        _state.value = VoiceListenState(
                            isListening = false,
                            statusNote = if (language == AppLanguage.CHINESE) {
                                "未检测到语音（错误码 $error）"
                            } else {
                                "No speech captured (code $error)"
                            },
                        )
                    }

                    override fun onResults(results: Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val best = matches?.firstOrNull()?.trim().orEmpty()
                        _state.value = VoiceListenState(
                            isListening = false,
                            partialTranscript = best,
                            statusNote = null,
                        )
                        if (best.isNotEmpty()) {
                            activeCallback?.invoke(best)
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            .orEmpty()
                        if (partial.isNotEmpty()) {
                            _state.value = _state.value.copy(partialTranscript = partial)
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                    )
                    val localeTag = if (language == AppLanguage.CHINESE) "zh-CN" else "en-US"
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                }
                _state.value = VoiceListenState(
                    isListening = true,
                    rmsLevel = 0.2f,
                    statusNote = if (language == AppLanguage.CHINESE) "正在聆听…" else "Listening…",
                )
                sr.startListening(intent)
            }.onFailure {
                runSimulatedDictation(language, onFinalTranscript)
            }
        }
    }

    private fun runSimulatedDictation(
        language: AppLanguage,
        onFinalTranscript: (String) -> Unit,
    ) {
        val pool = if (language == AppLanguage.CHINESE) demoSimulatedUtterancesZh else demoSimulatedUtterancesEn
        val target = pool[simulatedDemoCursor % pool.size]
        simulatedDemoCursor++
        val halfLen = (target.length / 2).coerceAtLeast(1)

        _state.value = VoiceListenState(
            isListening = true,
            partialTranscript = target.substring(0, halfLen) + "…",
            rmsLevel = 0.72f,
            statusNote = if (language == AppLanguage.CHINESE) "语音预览（离线）…" else "Voice preview (offline)…",
            simulatedMode = true,
        )
        mainHandler.postDelayed({
            if (!_state.value.isListening) return@postDelayed
            _state.value = VoiceListenState(
                isListening = false,
                partialTranscript = target,
                rmsLevel = 0f,
                statusNote = null,
                simulatedMode = true,
            )
            onFinalTranscript(target)
        }, 780L)
    }

    fun stopListening() {
        mainHandler.post {
            runCatching { recognizer?.stopListening() }
            runCatching { recognizer?.cancel() }
            _state.value = VoiceListenState(isListening = false)
        }
    }

    fun release() {
        mainHandler.post {
            runCatching { recognizer?.destroy() }
            recognizer = null
        }
    }
}
