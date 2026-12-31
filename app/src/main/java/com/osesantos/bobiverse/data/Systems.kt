package com.osesantos.bobiverse.data

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.math.BigDecimal
import java.math.RoundingMode

enum class BodyKind { PLANET, BELT, KUIPER, OORT, OBJECT }

/** Anything on the orbit line; belts span [au] to [auOuter], the rest sit at [au]. */
data class Body(
    val designation: String,
    val kind: BodyKind,
    val type: String,
    val au: Double,
    val auOuter: Double = 0.0,
    val name: String = "",
    val moons: Int = 0,
    val habitable: Boolean = false,
    val scanned: Boolean = false,
    val density: String = "",
    /** Resource and level from the system scan, such as "structural" to "high". */
    val resources: List<Pair<String, String>> = emptyList(),
    val salvage: Int = 0,
    /** Salvage site designations the API names, such as "SOL-4-SAL-1". */
    val salvageSites: List<String> = emptyList(),
    /** Inbound asteroids and launched rocks (system_objects). */
    val obj: SpaceObject? = null,
)

/** An inbound asteroid or launched Kuiper object (docs: asteroids; the location's `object`). */
data class SpaceObject(
    val designation: String,
    val type: String = "",
    val status: String = "",
    val target: String = "",
    val eta: java.time.Instant? = null,
    val likelihood: Double? = null,
    val required: Double? = null,
    val thrustPerHour: Double? = null,
    val propulsors: Int = 0,
    val angle: Double? = null,
    val speed: Double? = null,
    val composition: String = "",
    val mass: String = "",
    val au: Double = 0.0,
)

fun objectFrom(o: JsonObject) = SpaceObject(
    o.str("designation"), o.str("object_type"), o.str("status"), o.str("impact_target"), parseTime(o.str("impact_eta")),
    o.num("impact_likelihood"), o.num("required_strength"), o.num("current_thrust_per_hour"), o.num("active_propulsors")?.toInt() ?: 0,
    o.num("approach_angle"), o.num("approach_speed"), o.str("composition"), o.str("mass_class"), o.num("orbital_distance_au") ?: 0.0,
)

/** A Kuiper object found by detect_object; it stays reachable for 24 hours after discovery. */
data class KuiperObject(val designation: String, val composition: String, val mass: String, val discovered: java.time.Instant?) {
    val until: java.time.Instant? get() = discovered?.plusSeconds(24 * 3600)
}

data class StarSystem(
    val star: String,
    val spectral: String = "",
    val tempK: Int = 0,
    val habInner: Double = 0.0,
    val habOuter: Double = 0.0,
    val scanned: Boolean = true,
    val entryPoint: String = "",
    val life: Boolean = false,
    val miningBonus: Double = 0.0,
    /** Outwards from the star. */
    val bodies: List<Body> = emptyList(),
    val events: List<String> = emptyList(),
)

data class SiteResource(val resource: String, val amount: String, /** 0..1, null when unknown. */ val left: Double?)

data class Site(val code: String, val kind: String, val resources: List<SiteResource>)

/** What GET /v1/locations/{body} adds for one body, already labelled for display. */
data class BodyDetails(
    val code: String,
    val facts: List<Pair<String, String>> = emptyList(),
    val lifeStage: String = "",
    val tags: List<String> = emptyList(),
    val density: String = "",
    /** Belts: resource and scarcity word, scarce → rich. */
    val scarcity: List<Pair<String, String>> = emptyList(),
    val moons: List<String> = emptyList(),
    val sites: List<Site> = emptyList(),
    val devices: List<Device> = emptyList(),
    val stock: Map<String, Int> = emptyMap(),
    val mission: String = "",
    val obj: SpaceObject? = null,
    val kuiper: List<KuiperObject> = emptyList(),
    val mega: Megastructure? = null,
)

/** The system part of GET /v1/locations/{star} (the same shape as a system scan). */
fun systemFrom(star: String, r: JsonObject): StarSystem {
    val s = r.o("star")
    val hz = s.o("habitable_zone")
    val planets = r.objs("planets").map {
        Body(
            it.str("designation"), BodyKind.PLANET, it.str("type"), it.num("orbital_distance_au") ?: 0.0, name = it.str("name"),
            moons = it.num("moon_count")?.toInt() ?: 0, habitable = it.bool("in_habitable_zone"), scanned = it.bool("scanned"),
            salvage = it.arr("salvage").size,
            salvageSites = it.arr("salvage").mapNotNull { e -> ((e as? JsonObject)?.let { o -> o.str("designation").ifEmpty { o.str("site") } } ?: (e as? JsonPrimitive)?.takeIf { p -> p.isString }?.content)?.ifEmpty { null } },
        )
    }
    val belts = r.o("asteroid_belt").objs("belts").map { b ->
        val res = b.o("resources")
        Body(
            b.str("designation"), BodyKind.BELT, "asteroid belt", b.num("inner_radius_au") ?: 0.0, b.num("outer_radius_au") ?: 0.0,
            scanned = true, density = b.str("density"), resources = resourceOrder(res.keys).map { it to scalar(res[it]).orEmpty() },
        )
    }
    val outer = listOf(BodyKind.KUIPER to r.o("outer_system").o("kuiper"), BodyKind.OORT to r.o("outer_system").o("oort"))
        .filter { it.second.isNotEmpty() }
        .map { (kind, d) -> Body(d.str("designation"), kind, kind.name.lowercase(), d.num("distance_au") ?: 0.0) }
    val objects = r.objs("system_objects").map(::objectFrom).filter { it.designation.isNotEmpty() }
        .map { Body(it.designation, BodyKind.OBJECT, it.type.replace('_', ' ').ifEmpty { "object" }, it.au, obj = it) }
    return StarSystem(
        star = s.str("designation").ifEmpty { star }, spectral = s.str("spectral_type"), tempK = s.num("temperature_k")?.toInt() ?: 0,
        habInner = hz.num("inner_au") ?: 0.0, habOuter = hz.num("outer_au") ?: 0.0,
        scanned = (r["system_scanned"] as? JsonPrimitive)?.content != "false", entryPoint = r.str("entry_point"),
        life = r.bool("life_detected"), miningBonus = r.num("mining_bonus_pct") ?: 0.0,
        bodies = (planets + belts + outer + objects).sortedBy { it.au },
        events = r.objs("active_location_events").map { it.str("title") },
    )
}

private val AVAILABILITY = mapOf("scarce" to 0.2, "low" to 0.4, "moderate" to 0.6, "high" to 0.8, "rich" to 1.0)

fun detailsFrom(code: String, r: JsonObject): BodyDetails {
    val body = (r["planet"] as? JsonObject) ?: (r["moon"] as? JsonObject)
    val belt = r["belt"] as? JsonObject
    val scarcity = belt?.o("resources")?.let { res -> resourceOrder(res.keys).map { it to scalar(res[it]).orEmpty() } }.orEmpty()
    val stock = r.objs("inventory").groupBy { it.str("resource_type").ifEmpty { it.str("resource") } }
        .mapValues { (_, items) -> items.sumOf { it.num("quantity")?.toInt() ?: 0 } }
    return BodyDetails(
        code = r.str("location").ifEmpty { code },
        facts = body?.let(::bodyFacts).orEmpty(),
        lifeStage = body?.str("life_stage").orEmpty(),
        tags = body?.strings("tags").orEmpty(),
        density = belt?.str("density").orEmpty(),
        scarcity = scarcity,
        moons = r.objs("moons").map { m -> m.str("designation") + " " + m.str("type").ifEmpty { m.str("category") }.ifEmpty { m.str("location_type") } },
        sites = (belt?.objs("resource_sites").orEmpty() + r.objs("resource_sites")).map(::siteFrom),
        devices = r.objs("devices").map { Device(it.str("device_code"), it.str("device_type"), status = it.str("status")) },
        stock = stock,
        mission = r.o("location_event").str("title"),
        obj = (r["object"] as? JsonObject)?.let(::objectFrom),
        mega = (r["megastructure"] as? JsonObject)?.let(::megastructureFrom),
        kuiper = (r.objs("kuiper_objects") + r.o("kuiper").objs("kuiper_objects")).map {
            KuiperObject(it.str("designation"), it.str("composition"), it.str("mass_class"), parseTime(it.str("discovered_at")))
        },
    )
}

/** A resource site in each documented shape: plain amounts, {original, remaining}, availability words, or percent left. */
fun siteFrom(s: JsonObject): Site {
    val kind = if (s.str("site_type") == "salvage") s.str("name").ifEmpty { s.str("salvage_type") } else s.str("salvage_type")
    val res = s.o("resources")
    val amounts = resourceOrder(res.keys).map { k ->
        val o = res[k] as? JsonObject
        val left = o?.num("remaining")
        val start = o?.num("original")
        when {
            o == null -> SiteResource(k, scalar(res[k]).orEmpty(), null)
            left != null && start != null && start > 0 -> SiteResource(k, "${left.toLong()}/${start.toLong()}", left / start)
            left != null -> SiteResource(k, scalar(o["remaining"]).orEmpty(), null)
            o.str("availability") in AVAILABILITY -> SiteResource(k, o.str("availability"), AVAILABILITY[o.str("availability")])
            else -> SiteResource(k, "", null)
        }
    }
    val pct = s.o("resources_remaining_pct")
    val percents = resourceOrder(pct.keys).map { k -> (pct.num(k) ?: 0.0).let { SiteResource(k, trim(it, 0) + "%", it / 100) } }
    return Site(s.str("designation").ifEmpty { s.str("site") }.ifEmpty { s.str("name") }, kind.replace("_", " "), amounts + percents)
}

/** The physical facts of a planet or moon the API reported, labelled and in reading order. */
fun bodyFacts(b: JsonObject): List<Pair<String, String>> = buildList {
    listOf(b.str("type"), b.str("category")).filter { it.isNotEmpty() }.joinToString(" · ").takeIf { it.isNotEmpty() }
        ?.let { add("kind" to it.replace("_", " ")) }
    b.num("mass_earth")?.let { add("mass" to trim(it, 3) + " Earths") }
    b.num("radius_earth")?.let { add("radius" to trim(it, 2) + " Earths") }
    b.num("surface_gravity")?.let { add("gravity" to trim(it, 2) + " g") }
    b.num("surface_temp_c")?.let { add("surface" to trim(it, 0) + " °C") }
    when {
        b.bool("atmosphere") -> add(
            "atmosphere" to listOfNotNull(
                "yes",
                b.num("atmo_pressure_atm")?.let { trim(it, 2) + " atm" },
                b.num("atmo_o2_pct")?.let { "O₂ " + trim(it, 0) + "%" },
                scalar(b["atmo_toxicity"])?.takeIf { it.isNotEmpty() }?.let { "toxicity $it" },
            ).joinToString(" · "),
        )
        b["atmosphere"] != null -> add("atmosphere" to "none")
    }
    b.num("hydrosphere_pct")?.let { add("water" to trim(it, 0) + "% of the surface") }
    if (b.bool("has_subsurface_ocean")) add("ocean" to "subsurface ocean")
    b.num("orbital_period_hours")?.let { add("orbit" to trim(it, 1) + " h" + if (b.bool("tidally_locked")) " · tidally locked" else "") }
}

/** At most [digits] decimals, no trailing zeros, and a real minus sign. */
fun trim(v: Double, digits: Int): String {
    val s = BigDecimal(v).setScale(digits, RoundingMode.HALF_EVEN).stripTrailingZeros().toPlainString()
    return if (s == "-0") "0" else s.replaceFirst("-", "−")
}
