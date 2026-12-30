package com.osesantos.bobiverse.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URLEncoder

@Serializable
data class ArgSpec(
    val name: String,
    val kind: String,
    val required: Boolean = false,
    val hint: String = "",
    val key: String = "",
    val choices: List<String> = emptyList(),
)

/**
 * One game command as bobctl's catalogue describes it (assets/commands.json, exported by bobctl's golden test).
 * The app adds no commands of its own: copying a newer file is how it learns new ones.
 */
@Serializable
data class CommandSpec(
    val name: String,
    val title: String,
    val summary: String,
    val scope: String,
    val tier: String,
    val preview: Boolean = false,
    val directive: String = "",
    val controller: String = "",
    val invalidates: List<String> = emptyList(),
    val args: List<ArgSpec> = emptyList(),
    /** A settings change: this body is sent as PATCH /v1/devices/{code} instead of a command. */
    val patch: JsonObject? = null,
    /** The device types a settings change or REST call is offered on; it is not in available_commands. */
    val types: List<String> = emptyList(),
    /** A REST call instead of a device command: this method on [path], with {code} the target and {arg} any argument. */
    val method: String = "",
    val path: String = "",
) {
    /** The cache keys a send changes; "{replicant}" is the owner's code, dropped when unknown. */
    fun invalidates(replicant: String): List<String> =
        invalidates.mapNotNull { if ("{replicant}" in it) replicant.takeIf { r -> r.isNotEmpty() }?.let { r -> it.replace("{replicant}", r) } else it }
}

data class CommandRequest(val method: String, val path: String, val body: JsonObject) {
    /** "POST /v1/devices/X {"command": "stow"}", as bobctl's review shows it. */
    override fun toString() =
        if (body.isEmpty()) "$method $path" else "$method $path {" + body.keys.sorted().joinToString(", ") { "\"$it\": ${body[it]}" } + "}"
}

class CommandError(message: String) : Exception(message)

@Serializable
data class Catalogue(val commands: List<CommandSpec>, val resources: List<String> = RESOURCES) {
    fun forReplicant() = commands.filter { it.scope == "replicant" }

    /** Device commands the server says it can do now (all when unknown), keeping only the directives its type runs. */
    fun forDevice(type: String, available: List<String>?) = commands.filter {
        it.scope == "device" && it.patch == null && it.path.isEmpty() && (available == null || it.name in available) && (it.directive.isEmpty() || it.controller in type)
    } + commands.filter { (it.patch != null || it.path.isNotEmpty()) && type in it.types }

    fun find(scope: String, name: String) = commands.first { it.scope == scope && it.name == name }

    companion object {
        fun parse(text: String): Catalogue = json.decodeFromString(serializer(), text)
    }
}

/** Builds the request for [target] (a replicant or device code, or LOCATION/DESIGNATION for events), like bobctl's Build. */
fun CommandSpec.build(target: String, args: Map<String, String>): CommandRequest {
    patch?.let { return CommandRequest("PATCH", "/v1/devices/${esc(target)}", it) }
    val body = mutableMapOf<String, JsonElement>()
    var url = path
    for (a in this.args) {
        val v = args[a.name].orEmpty().trim()
        val hole = "{${a.name}}"
        if (hole in url) {
            if (v.isEmpty()) throw CommandError("${a.name} is required")
            url = url.replace(hole, esc(v))
            continue
        }
        when {
            v.isEmpty() && a.required -> throw CommandError("${a.name} is required")
            v.isEmpty() && a.kind == "resource_names" -> put(body, a.key.ifEmpty { a.name }, JsonArray(emptyList()))
            v.isEmpty() -> {}
            a.kind == "resource" && v !in RESOURCES -> throw CommandError("unknown resource \"$v\"")
            else -> put(body, a.key.ifEmpty { a.name }, value(a.kind, v, a.name))
        }
    }
    if (directive.isNotEmpty()) body["directive"] = JsonPrimitive(directive)
    if (url.isNotEmpty()) return CommandRequest(method.ifEmpty { "POST" }, url.replace("{code}", esc(target)), JsonObject(body))
    return when (scope) {
        "event" -> {
            val (loc, designation) = target.split("/", limit = 2).let { it.getOrElse(0) { "" } to it.getOrElse(1) { "" } }
            if (loc.isEmpty() || designation.isEmpty()) throw CommandError("event target must be LOCATION/DESIGNATION, got \"$target\"")
            CommandRequest("POST", "/v1/locations/${esc(loc)}/events/${esc(designation)}", JsonObject(body))
        }
        "device" -> {
            body["command"] = JsonPrimitive(name)
            CommandRequest("POST", "/v1/devices/${esc(target)}", JsonObject(body))
        }
        else -> CommandRequest("POST", "/v1/replicants/${esc(target)}/$name", JsonObject(body))
    }
}

/** The dry-run form of the request, or null when the command has none. */
fun CommandSpec.buildPreview(target: String, args: Map<String, String>): CommandRequest? =
    if (!preview) null else build(target, args).let { it.copy(body = JsonObject(it.body + ("dry_run" to JsonPrimitive(true)))) }

private fun esc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

/** Sets a dotted key such as "configuration.route.collect", creating the objects on the way. */
private fun put(body: MutableMap<String, JsonElement>, key: String, v: JsonElement) {
    val head = key.substringBefore('.')
    if (head == key) {
        body[key] = v
        return
    }
    val inner = (body[head] as? JsonObject)?.toMutableMap() ?: mutableMapOf()
    put(inner, key.substringAfter('.'), v)
    body[head] = JsonObject(inner)
}

private fun value(kind: String, v: String, name: String = kind): JsonElement = when (kind) {
    "resource_list" -> JsonObject(parseResources(v).mapValues { JsonPrimitive(it.value) })
    "ratios" -> JsonObject(parseRatios(v).mapValues { JsonPrimitive(it.value) })
    "device_counts" -> JsonObject(
        v.split(",").map { it.trim().split(Regex("\\s+")) }.filter { it != listOf("") }.groupBy({ p ->
            if (p.size != 2 || (p[0].toIntOrNull() ?: 0) <= 0) throw CommandError("write devices like \"5 point_defence_array\", got \"${p.joinToString(" ")}\"")
            p[1]
        }, { it[0].toInt() }).mapValues { JsonPrimitive(it.value.sum()) },
    )
    "bool" -> JsonPrimitive(v == "yes")
    "device_code" -> JsonPrimitive(v.uppercase())
    "number" -> JsonPrimitive(v.toDoubleOrNull() ?: throw CommandError("$name must be a number, got \"$v\""))
    "vector" -> v.split(",").map { it.trim().toDoubleOrNull() }.let { xs ->
        if (xs.size != 3 || xs.any { it == null }) throw CommandError("write $name as \"x, y, z\", got \"$v\"")
        JsonArray(xs.map { JsonPrimitive(it) })
    }
    "device_list" -> JsonArray(v.uppercase().replace(",", " ").split(Regex("\\s+")).filter { it.isNotEmpty() }.map(::JsonPrimitive))
    "resource_names" -> JsonArray(
        v.replace(",", " ").split(Regex("\\s+")).filter { it.isNotEmpty() }.map {
            if (it !in RESOURCES) throw CommandError("unknown resource \"$it\"")
            JsonPrimitive(it)
        },
    )
    else -> JsonPrimitive(v)
}

/** Amounts written the way bobctl shows them: "250 conductive, silicates 100, rares:5". Blank means none. */
fun parseResources(s: String): Map<String, Int> {
    val out = linkedMapOf<String, Int>()
    for (part in s.split(",")) {
        var f = part.replace(":", " ").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (f.isEmpty()) continue
        if (f.size != 2) throw CommandError("write amounts like \"250 conductive\", got \"${part.trim()}\"")
        if (f[0].toIntOrNull() != null) f = f.reversed()
        val n = f[1].toIntOrNull()
        when {
            n == null || n <= 0 -> throw CommandError("\"${part.trim()}\" needs a positive amount")
            f[0] !in RESOURCES -> throw CommandError("unknown resource \"${f[0]}\"")
        }
        out[f[0]] = (out[f[0]] ?: 0) + n!!
    }
    return out
}

fun parseRatios(s: String): Map<String, Double> {
    val out = linkedMapOf<String, Double>()
    for (part in s.split(",")) {
        var f = part.replace(":", " ").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (f.isEmpty()) continue
        if (f.size == 2 && f[0].toDoubleOrNull() == null) f = f.reversed()
        val n = f.getOrNull(0)?.toDoubleOrNull()
        when {
            f.size != 2 || n == null || n <= 0 -> throw CommandError("write ratios like \"0.5 structural\", got \"${part.trim()}\"")
            f[1] !in RESOURCES -> throw CommandError("unknown resource \"${f[1]}\"")
        }
        out[f[1]] = n!!
    }
    return out
}
