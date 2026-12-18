package com.spatialagents.app.ssh

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * On-device SSH host profile for connecting to a remote Linux host running `herdr-core`.
 * Never committed to source control; persisted only in app-private storage.
 */
data class HostProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val host: String = "",
    val port: Int = 22,
    val username: String = "",
    val privateKeyPem: String = "",
    val passphrase: String = "",
    val password: String = "",
    val hostKeyFingerprint: String = "",
) {
    fun displayLabel(): String {
        if (name.isNotBlank()) return name
        return if (username.isNotBlank()) "$username@$host" else host.ifBlank { "Unnamed Host" }
    }

    fun endpointSummary(): String {
        val userPart = if (username.isNotBlank()) "$username@" else ""
        return "$userPart$host:$port"
    }

    fun isValid(): Boolean = host.isNotBlank() && username.isNotBlank() && port in 1..65535
}

class HostProfileStore(context: Context) {
    private val profilesFile = File(context.filesDir, "host_profiles.json")
    private val prefs = context.getSharedPreferences("spatial_agents_hosts", Context.MODE_PRIVATE)

    @Synchronized
    fun loadAll(): List<HostProfile> {
        if (!profilesFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(profilesFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        HostProfile(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            name = o.optString("name", ""),
                            host = o.optString("host", ""),
                            port = o.optInt("port", 22),
                            username = o.optString("username", ""),
                            privateKeyPem = o.optString("privateKeyPem", ""),
                            passphrase = o.optString("passphrase", ""),
                            password = o.optString("password", ""),
                            hostKeyFingerprint = o.optString("hostKeyFingerprint", ""),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun loadActiveProfile(): HostProfile? {
        val all = loadAll()
        if (all.isEmpty()) return null
        val activeId = prefs.getString("active_profile_id", null)
        return all.firstOrNull { it.id == activeId } ?: all.first()
    }

    @Synchronized
    fun setActiveProfileId(profileId: String) {
        prefs.edit().putString("active_profile_id", profileId).apply()
    }

    @Synchronized
    fun save(profile: HostProfile): List<HostProfile> {
        val current = loadAll().toMutableList()
        val idx = current.indexOfFirst { it.id == profile.id }
        if (idx >= 0) {
            current[idx] = profile
        } else {
            current.add(profile)
        }
        persist(current)
        setActiveProfileId(profile.id)
        return current
    }

    @Synchronized
    fun delete(profileId: String): List<HostProfile> {
        val updated = loadAll().filterNot { it.id == profileId }
        persist(updated)
        return updated
    }

    @Synchronized
    fun updateFingerprint(profileId: String, fingerprint: String) {
        if (fingerprint.isBlank()) return
        val current = loadAll().toMutableList()
        val idx = current.indexOfFirst { it.id == profileId }
        if (idx >= 0 && current[idx].hostKeyFingerprint != fingerprint) {
            current[idx] = current[idx].copy(hostKeyFingerprint = fingerprint)
            persist(current)
        }
    }

    private fun persist(profiles: List<HostProfile>) {
        val arr = JSONArray()
        for (p in profiles) {
            val o = JSONObject()
                .put("id", p.id)
                .put("name", p.name)
                .put("host", p.host)
                .put("port", p.port)
                .put("username", p.username)
                .put("privateKeyPem", p.privateKeyPem)
                .put("passphrase", p.passphrase)
                .put("password", p.password)
                .put("hostKeyFingerprint", p.hostKeyFingerprint)
            arr.put(o)
        }
        val tmp = File(profilesFile.parentFile, "${profilesFile.name}.tmp")
        tmp.writeText(arr.toString(2))
        tmp.renameTo(profilesFile)
    }
}
