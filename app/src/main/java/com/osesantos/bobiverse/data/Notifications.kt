package com.osesantos.bobiverse.data

import kotlinx.serialization.json.JsonObject
import java.io.File

/**
 * The event ids already shown as a notification or banner, so neither the background check nor the app repeats one.
 * Bounded to the newest [max] ids.
 */
class NotifiedStore(private val file: File, private val max: Int = 500) {
    @Synchronized
    fun all(): Set<String>? = if (file.exists()) file.readLines().filter { it.isNotBlank() }.toSet() else null

    @Synchronized
    fun add(ids: Collection<String>) {
        val old = if (file.exists()) file.readLines().filter { it.isNotBlank() } else emptyList()
        file.parentFile?.mkdirs()
        file.writeText((old + ids.filter { it !in old }).takeLast(max).joinToString("") { "$it\n" })
    }
}

/**
 * The alerts to notify from [events] (newest first): alerting events not notified before, newest first. On the very
 * first check ([notified] null) nothing is notified, so installing the app does not replay old events.
 * Vessel arrivals are told apart with the hosted device codes /v1/accounts/me lists, so no device list is needed.
 */
fun toNotify(me: JsonObject, events: List<Event>, notified: Set<String>?): List<Alert> {
    if (notified == null) return emptyList()
    val vessels = me.objs("replicants").map { it.str("hosted_device_code") }.filter { it.isNotEmpty() }.toSet()
    return events.filter { it.id !in notified }.mapNotNull { alertOf(it, vessels) }
}
