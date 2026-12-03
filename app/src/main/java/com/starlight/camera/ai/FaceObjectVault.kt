package com.starlight.camera.ai

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import kotlin.math.sqrt

@Serializable
data class VaultMemoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val kind: String, // "FACE" or "OBJECT"
    val note: String = "",
    val objectLabel: String = "",
    val signature: List<Float> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis()
)

/**
 * Private on-device Face & Object Memory Vault.
 * Users can enroll any detected face or object, give it a custom name/note,
 * and receive live automatic AI recognition chips and smart auto-naming whenever it reappears.
 * Credits: Starlight.
 */
class FaceObjectVault(context: Context) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val storeFile = File(context.applicationContext.filesDir, "starlight_face_object_vault.json")
    private val _entries = MutableStateFlow(loadEntries())
    val entries: StateFlow<List<VaultMemoryEntry>> = _entries.asStateFlow()

    fun enrollFace(name: String, note: String, signature: FloatArray): VaultMemoryEntry {
        val entry = VaultMemoryEntry(
            name = name.trim().ifBlank { "Friend" },
            kind = "FACE",
            note = note.trim(),
            signature = signature.toList()
        )
        _entries.value = listOf(entry) + _entries.value
        persist()
        return entry
    }

    fun enrollObject(name: String, mlLabel: String, note: String): VaultMemoryEntry {
        val entry = VaultMemoryEntry(
            name = name.trim().ifBlank { mlLabel },
            kind = "OBJECT",
            note = note.trim(),
            objectLabel = mlLabel.lowercase()
        )
        _entries.value = listOf(entry) + _entries.value
        persist()
        return entry
    }

    fun renameEntry(id: String, newName: String, newNote: String) {
        _entries.value = _entries.value.map {
            if (it.id == id) it.copy(name = newName.trim().ifBlank { it.name }, note = newNote.trim())
            else it
        }
        persist()
    }

    fun removeEntry(id: String) {
        _entries.value = _entries.value.filterNot { it.id == id }
        persist()
    }

    fun matchFace(sig: FloatArray): VaultMemoryEntry? {
        val candidates = _entries.value.filter { it.kind == "FACE" && it.signature.size == sig.size }
        var best: VaultMemoryEntry? = null
        var bestDist = 0.24f
        for (c in candidates) {
            var sumSq = 0f
            for (i in sig.indices) {
                val d = sig[i] - c.signature[i]
                sumSq += d * d
            }
            val dist = sqrt(sumSq)
            if (dist < bestDist) {
                bestDist = dist
                best = c
            }
        }
        return best
    }

    fun matchObjectLabel(label: String): VaultMemoryEntry? {
        val low = label.lowercase()
        return _entries.value.firstOrNull {
            it.kind == "OBJECT" && it.objectLabel.isNotBlank() &&
                (low.contains(it.objectLabel) || it.objectLabel.contains(low))
        }
    }

    private fun loadEntries(): List<VaultMemoryEntry> {
        return try {
            if (!storeFile.exists()) return emptyList()
            json.decodeFromString<List<VaultMemoryEntry>>(storeFile.readText())
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun persist() {
        try {
            storeFile.writeText(json.encodeToString(_entries.value))
        } catch (_: Throwable) {
        }
    }
}
