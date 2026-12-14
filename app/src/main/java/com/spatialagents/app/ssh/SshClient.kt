package com.spatialagents.app.ssh

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicLong

data class SshExecResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
)

interface SshLineListener {
    fun onLine(line: String)
    fun onClosed(error: String?)
}

interface SshStreamHandle {
    fun stop()
}

/**
 * Abstraction over a multiplexed SSH session so [com.spatialagents.app.backend.HerdrCoreBackend]
 * can be tested on the JVM without JNI or a live SSH server.
 */
interface SshClient {
    val hostFingerprint: String?
    suspend fun exec(command: String, timeoutMs: Long = 10_000L): Result<SshExecResult>
    fun startStream(command: String, listener: SshLineListener): SshStreamHandle?
    fun disconnect()
}

interface SshClientFactory {
    suspend fun connect(profile: HostProfile): Result<SshClient>
}

/**
 * JNI bridge to `libspatial_agents_core.so` (pure-Rust `russh` + `ring`).
 */
object NativeSshBridge {
    private val loaded: Boolean = runCatching {
        System.loadLibrary("spatial_agents_core")
        true
    }.getOrDefault(false)

    fun isAvailable(): Boolean = loaded

    @JvmStatic
    external fun nativeConnect(
        host: String,
        port: Int,
        username: String,
        privateKeyPem: String,
        passphrase: String,
        password: String,
        expectedFingerprint: String,
    ): Long

    @JvmStatic
    external fun nativeTakeLastError(): String

    @JvmStatic
    external fun nativeGetFingerprint(handle: Long): String

    @JvmStatic
    external fun nativeExec(handle: Long, command: String, timeoutMs: Long): String

    @JvmStatic
    external fun nativeStartStream(handle: Long, command: String, callback: SshLineListener): Long

    @JvmStatic
    external fun nativeStopStream(streamHandle: Long)

    @JvmStatic
    external fun nativeDisconnect(handle: Long)
}

class NativeSshClient private constructor(
    initialHandle: Long,
    override val hostFingerprint: String?,
) : SshClient {

    private val handle = AtomicLong(initialHandle)

    override suspend fun exec(command: String, timeoutMs: Long): Result<SshExecResult> =
        withContext(Dispatchers.IO) {
            val ptr = handle.get()
            if (ptr == 0L) {
                return@withContext Result.failure(IllegalStateException("SSH session disconnected"))
            }
            runCatching {
                val raw = NativeSshBridge.nativeExec(ptr, command, timeoutMs)
                val obj = JSONObject(raw)
                if (!obj.optBoolean("ok", false)) {
                    error(obj.optString("error", "SSH exec failed"))
                }
                SshExecResult(
                    exitCode = obj.optInt("exit_code", -1),
                    stdout = obj.optString("stdout", ""),
                    stderr = obj.optString("stderr", ""),
                )
            }
        }

    override fun startStream(command: String, listener: SshLineListener): SshStreamHandle? {
        val ptr = handle.get()
        if (ptr == 0L) return null
        val streamPtr = NativeSshBridge.nativeStartStream(ptr, command, listener)
        if (streamPtr == 0L) return null
        val streamRef = AtomicLong(streamPtr)
        return object : SshStreamHandle {
            override fun stop() {
                val s = streamRef.getAndSet(0L)
                if (s != 0L) {
                    NativeSshBridge.nativeStopStream(s)
                }
            }
        }
    }

    override fun disconnect() {
        val ptr = handle.getAndSet(0L)
        if (ptr != 0L) {
            NativeSshBridge.nativeDisconnect(ptr)
        }
    }

    companion object : SshClientFactory {
        override suspend fun connect(profile: HostProfile): Result<SshClient> =
            withContext(Dispatchers.IO) {
                if (!NativeSshBridge.isAvailable()) {
                    return@withContext Result.failure(
                        UnsatisfiedLinkError("libspatial_agents_core.so is not loaded")
                    )
                }
                if (!profile.isValid()) {
                    return@withContext Result.failure(
                        IllegalArgumentException("Host, port, and username are required")
                    )
                }
                val ptr = NativeSshBridge.nativeConnect(
                    host = profile.host.trim(),
                    port = profile.port,
                    username = profile.username.trim(),
                    privateKeyPem = profile.privateKeyPem,
                    passphrase = profile.passphrase,
                    password = profile.password,
                    expectedFingerprint = profile.hostKeyFingerprint,
                )
                if (ptr == 0L) {
                    val err = NativeSshBridge.nativeTakeLastError()
                        .ifBlank { "SSH connection failed" }
                    return@withContext Result.failure(IllegalStateException(err))
                }
                val fp = NativeSshBridge.nativeGetFingerprint(ptr).takeIf { it.isNotBlank() }
                Result.success(NativeSshClient(ptr, fp))
            }
    }
}
