package com.osesantos.bobiverse.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

@Serializable
data class KnownStar(val designation: String, val x: Double, val y: Double, val explored: Boolean = false)

/**
 * Every star the API has ever listed, in one file. The API lists only the stars near a replicant, so
 * without this the map forgets a sector as soon as you leave it.
 */
class StarMemory(private val file: File) {
    private val serializer = ListSerializer(KnownStar.serializer())

    /** Adds [stars] to the remembered ones (explored sticks once set), saves on change, returns all by name. */
    @Synchronized
    fun merge(stars: List<KnownStar>): List<KnownStar> {
        val old = runCatching { json.decodeFromString(serializer, file.readText()) }.getOrDefault(emptyList())
        val byName = old.associateBy { it.designation }.toMutableMap()
        var changed = false
        for (s in stars) {
            val merged = s.copy(explored = s.explored || byName[s.designation]?.explored == true)
            if (byName[s.designation] != merged) {
                byName[s.designation] = merged
                changed = true
            }
        }
        val all = byName.values.sortedBy { it.designation }
        if (changed) {
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(serializer, all))
        }
        return all
    }
}
