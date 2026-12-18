package com.spatialagents.app.spatial

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class PinnedAgentAnchor(
    val agentId: String,
    val anchorUuid: String,
    val surfaceLabel: String = PinSurfaceKind.WALL.displayLabel,
    val pinnedAtMs: Long = System.currentTimeMillis(),
)

/**
 * Persists `agentId <-> WorldAnchor UUID` mappings in app-private storage so wall/desk-pinned
 * agents relocalize automatically when re-entering Full Space MR Room Mode.
 */
class PinnedAnchorStore(private val storageFile: File) {

    constructor(context: Context) : this(File(context.filesDir, "pinned_anchors.json"))

    @Synchronized
    fun loadAll(): List<PinnedAgentAnchor> {
        if (!storageFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(storageFile.readText())
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val agentId = o.optString("agentId", "")
                    val anchorUuid = o.optString("anchorUuid", "")
                    if (agentId.isNotBlank() && anchorUuid.isNotBlank()) {
                        add(
                            PinnedAgentAnchor(
                                agentId = agentId,
                                anchorUuid = anchorUuid,
                                surfaceLabel = o.optString("surfaceLabel", PinSurfaceKind.WALL.displayLabel),
                                pinnedAtMs = o.optLong("pinnedAtMs", 0L),
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun pin(record: PinnedAgentAnchor): List<PinnedAgentAnchor> {
        val current = loadAll().filterNot {
            it.agentId == record.agentId || it.anchorUuid == record.anchorUuid
        } + record
        persist(current)
        return current
    }

    @Synchronized
    fun unpinAgent(agentId: String): Pair<PinnedAgentAnchor?, List<PinnedAgentAnchor>> {
        val current = loadAll()
        val removed = current.firstOrNull { it.agentId == agentId }
        val remaining = current.filterNot { it.agentId == agentId }
        persist(remaining)
        return removed to remaining
    }

    @Synchronized
    fun unpinAnchor(anchorUuid: String): List<PinnedAgentAnchor> {
        val remaining = loadAll().filterNot { it.anchorUuid == anchorUuid }
        persist(remaining)
        return remaining
    }

    @Synchronized
    fun clearAll(): List<PinnedAgentAnchor> {
        val previous = loadAll()
        persist(emptyList())
        return previous
    }

    @Synchronized
    fun findByAgent(agentId: String): PinnedAgentAnchor? =
        loadAll().firstOrNull { it.agentId == agentId }

    @Synchronized
    fun findByUuid(anchorUuid: String): PinnedAgentAnchor? =
        loadAll().firstOrNull { it.anchorUuid == anchorUuid }

    private fun persist(records: List<PinnedAgentAnchor>) {
        storageFile.parentFile?.mkdirs()
        val arr = JSONArray()
        for (r in records) {
            arr.put(
                JSONObject()
                    .put("agentId", r.agentId)
                    .put("anchorUuid", r.anchorUuid)
                    .put("surfaceLabel", r.surfaceLabel)
                    .put("pinnedAtMs", r.pinnedAtMs)
            )
        }
        val tmp = File(storageFile.parentFile, "${storageFile.name}.tmp")
        tmp.writeText(arr.toString(2))
        tmp.renameTo(storageFile)
    }
}
