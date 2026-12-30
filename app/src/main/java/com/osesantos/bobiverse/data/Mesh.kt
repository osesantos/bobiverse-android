package com.osesantos.bobiverse.data

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** A point in model space; the nose of a device points along +x. */
data class V3(val x: Double, val y: Double, val z: Double)

/** A wireframe: points and the edges between them. Ported from bobctl's wire.go. */
data class Mesh(val v: List<V3> = emptyList(), val e: List<Pair<Int, Int>> = emptyList()) {
    fun add(o: Mesh) = Mesh(v + o.v, e + o.e.map { (a, b) -> a + v.size to b + v.size })
}

private val O = V3(0.0, 0.0, 0.0)

private fun box(c: V3, s: V3): Mesh {
    val v = buildList { for (dx in listOf(-1, 1)) for (dy in listOf(-1, 1)) for (dz in listOf(-1, 1)) add(V3(c.x + dx * s.x / 2, c.y + dy * s.y / 2, c.z + dz * s.z / 2)) }
    return Mesh(v, listOf(0 to 1, 2 to 3, 4 to 5, 6 to 7, 0 to 2, 1 to 3, 4 to 6, 5 to 7, 0 to 4, 1 to 5, 2 to 6, 3 to 7))
}

/** A circle of [n] points around axis 'x', 'y' or 'z'. */
private fun ring(c: V3, r: Double, axis: Char, n: Int): Mesh {
    val v = (0 until n).map { i ->
        val a = 2 * PI * i / n
        val p = when (axis) {
            'x' -> V3(0.0, r * cos(a), r * sin(a))
            'y' -> V3(r * cos(a), 0.0, r * sin(a))
            else -> V3(r * cos(a), r * sin(a), 0.0)
        }
        V3(c.x + p.x, c.y + p.y, c.z + p.z)
    }
    return Mesh(v, (0 until n).map { it to (it + 1) % n })
}

/** Points along +x from base [c] to its tip, with a ring base. */
private fun cone(c: V3, r: Double, length: Double): Mesh {
    val base = ring(c, r, 'x', 8)
    return Mesh(base.v + V3(c.x + length, c.y, c.z), base.e + (0 until 8 step 2).map { it to 8 })
}

private fun line(a: V3, b: V3) = Mesh(listOf(a, b), listOf(0 to 1))

/** A tube along +x from [c], with struts between its end rings. */
private fun cyl(c: V3, r: Double, length: Double, n: Int): Mesh {
    val m = ring(c, r, 'x', n).add(ring(V3(c.x + length, c.y, c.z), r, 'x', n))
    return m.copy(e = m.e + (0 until n step 2).map { it to it + n })
}

/** Three crossed rings: a sphere squashed to [sy] vertically. */
private fun orb(c: V3, r: Double, sy: Double): Mesh =
    listOf('x', 'z').fold(ring(c, r, 'y', 12)) { m, a ->
        val o = ring(O, r, a, 12)
        m.add(o.copy(v = o.v.map { V3(c.x + it.x, c.y + it.y * sy, c.z + it.z) }))
    }

private fun join(vararg ms: Mesh) = ms.fold(Mesh()) { acc, m -> acc.add(m) }

private fun spread(at: List<V3>, part: (V3) -> Mesh) = at.fold(Mesh()) { acc, p -> acc.add(part(p)) }

private fun around(x: Double, r: Double, n: Int, phase: Double) = (0 until n).map { val a = phase + 2 * PI * it / n; V3(x, r * cos(a), r * sin(a)) }

private fun grid(xs: List<Double>, zs: List<Double>, y: Double) = xs.flatMap { x -> zs.map { z -> V3(x, y, z) } }

private fun drive(r: Double): (V3) -> Mesh = { cone(it, r, -r * 1.2) }

private fun post(h: Double): (V3) -> Mesh = { line(it, V3(it.x, it.y + h, it.z)) }

private fun matrixCube() = join(box(O, V3(1.0, 1.0, 1.0)), box(O, V3(0.5, 0.5, 0.5)), orb(O, 0.15, 1.0))

/** Each known device type drawn from its blueprint description (bobctl f608620); the nose points along +x. */
private val TYPE_MESHES: Map<String, () -> Mesh> = mapOf(
    "heaven_vessel" to {
        join(cyl(V3(-1.6, 0.0, 0.0), 0.35, 3.2, 8), cone(V3(-1.6, 0.0, 0.0), 0.45, -0.6), orb(O, 0.5, 1.0),
            spread(listOf(V3(2.4, 0.3, 0.0), V3(2.4, -0.3, 0.0), V3(2.4, 0.0, 0.3), V3(2.4, 0.0, -0.3))) { line(V3(1.6, 0.0, 0.0), it) })
    },
    "racing_vessel" to {
        join(cyl(V3(-1.4, 0.0, 0.0), 0.25, 2.4, 8), cone(V3(1.0, 0.0, 0.0), 0.25, 1.0), spread(around(-1.4, 0.3, 3, 0.0), drive(0.18)),
            spread(listOf(V3(0.0, 0.5, 0.0), V3(0.0, -0.5, 0.0), V3(0.0, 0.0, 0.5), V3(0.0, 0.0, -0.5))) { line(O, it) })
    },
    "cargo_vessel" to {
        join(box(V3(-0.2, 0.0, 0.0), V3(2.2, 1.1, 1.3)), ring(V3(0.9, 0.0, 0.0), 0.55, 'x', 12), ring(V3(1.2, 0.0, 0.0), 0.4, 'x', 10),
            ring(V3(1.4, 0.0, 0.0), 0.2, 'x', 8), ring(V3(-1.3, 0.0, 0.0), 0.3, 'x', 10), spread(around(-1.3, 0.45, 6, 0.0), drive(0.14)))
    },
    "cargo_freighter" to {
        join(box(O, V3(3.0, 0.8, 1.6)), box(V3(-0.5, 0.0, 0.0), V3(1.0, 0.8, 1.6)), box(V3(0.5, 0.0, 0.0), V3(1.0, 0.8, 1.6)),
            spread(grid(listOf(-1.5), listOf(-0.5, 0.0, 0.5), 0.0), drive(0.2)),
            spread(grid(listOf(-0.8, 0.0, 0.8), listOf(-0.8, 0.8), 0.4)) { line(it, V3(it.x, it.y + 0.4, it.z * 1.6)) })
    },
    "autofactory" to {
        join(box(O, V3(3.2, 0.2, 0.2)), spread(grid(listOf(-1.1, 0.0, 1.1), listOf(-0.5, 0.5), 0.0)) { box(it, V3(0.6, 0.5, 0.5)) },
            line(V3(0.5, 0.1, 0.0), V3(1.2, 0.9, 0.3)), line(V3(-0.6, 0.1, 0.0), V3(-1.4, 0.8, -0.3)), box(V3(1.7, 0.0, 0.0), V3(0.2, 0.7, 0.7)))
    },
    "ami_mining_controller" to {
        join(box(O, V3(1.2, 0.9, 0.9)), box(V3(0.0, 0.55, 0.0), V3(0.9, 0.05, 0.7)), box(V3(0.0, -0.55, 0.0), V3(0.9, 0.05, 0.7)),
            spread(grid(listOf(-0.6, 0.6), listOf(-0.45, 0.45), 0.2)) { line(it, V3(it.x * 1.6, it.y, it.z * 1.6)) })
    },
    "ami_transport_controller" to {
        join(box(O, V3(1.2, 0.7, 0.7)), cyl(V3(0.6, 0.0, 0.0), 0.12, 0.9, 6), ring(V3(1.5, 0.0, 0.0), 0.2, 'x', 8),
            line(V3(0.0, 0.35, 0.35), V3(-0.4, 1.0, 0.9)), ring(V3(-0.4, 1.0, 0.9), 0.15, 'y', 8))
    },
    "compute_core" to { spread(listOf(-0.3, -0.1, 0.1, 0.3).map { V3(0.0, it, 0.0) }) { box(it, V3(1.4, 0.08, 1.0)) } },
    "empty_replicant_matrix" to ::matrixCube,
    "replicant_matrix" to ::matrixCube,
    "ftl_beacon" to {
        join(orb(O, 0.3, 1.0), spread(listOf(V3(0.6, 0.6, 0.0), V3(-0.6, 0.6, 0.0), V3(0.0, 0.6, 0.6), V3(0.0, 0.6, -0.6), V3(0.0, -0.7, 0.0))) { line(O, it) })
    },
    "ftl_relay" to {
        join(box(O, V3(0.8, 1.6, 0.8)), spread(listOf(-0.4, 0.0, 0.4).map { V3(0.0, it, 0.0) }) { box(it, V3(0.8, 0.01, 0.8)) },
            spread(listOf(V3(0.3, 0.8, 0.3), V3(-0.3, 0.8, -0.3), V3(0.3, 0.8, -0.3)), post(0.6)))
    },
    "hull_plate" to { join(box(O, V3(1.6, 0.12, 1.2)), box(V3(0.85, 0.08, 0.0), V3(0.1, 0.12, 1.2)), box(V3(0.0, 0.08, 0.65), V3(1.6, 0.12, 0.1))) },
    "maintenance_drone" to {
        fun arm(z: Double) = join(line(V3(0.0, 0.0, z), V3(0.3, -0.1, z * 1.8)), line(V3(0.3, -0.1, z * 1.8), V3(0.7, -0.3, z * 1.6)))
        join(box(O, V3(0.8, 0.8, 0.8)), spread(listOf(V3(0.2, 0.4, 0.15), V3(0.2, 0.4, -0.15)), post(0.25)),
            ring(V3(0.2, 0.7, 0.15), 0.1, 'x', 6), ring(V3(0.2, 0.7, -0.15), 0.1, 'x', 6), arm(0.4), arm(-0.4))
    },
    "matrix_container" to {
        join(orb(O, 0.9, 0.55), ring(V3(0.0, 0.35, 0.0), 0.65, 'y', 12), ring(V3(0.0, -0.35, 0.0), 0.45, 'y', 10), cone(V3(0.0, -0.55, 0.0), 0.15, -0.3))
    },
    "mining_drone" to {
        join(ring(V3(-0.5, 0.0, 0.0), 0.5, 'x', 12), ring(V3(-0.7, 0.0, 0.0), 0.3, 'x', 8),
            spread(around(-0.5, 0.5, 6, 0.0)) { p -> val tip = V3(p.x + 0.9, p.y * 1.4, p.z * 1.4); join(line(p, tip), cone(tip, 0.06, 0.2)) })
    },
    "mobile_fleet" to {
        join(box(O, V3(2.6, 1.4, 1.4)), box(O, V3(0.9, 1.4, 1.4)),
            line(V3(-1.3, -0.7, -0.7), V3(1.3, 0.7, 0.7)), line(V3(-1.3, 0.7, -0.7), V3(1.3, -0.7, 0.7)),
            spread(grid(listOf(-1.3), listOf(-0.4, 0.4), 0.35), drive(0.25)), spread(grid(listOf(-1.3), listOf(-0.4, 0.4), -0.35), drive(0.25)))
    },
    "surge_carrier" to {
        join(box(O, V3(2.2, 0.5, 1.4)), spread(grid(listOf(-0.6, 0.0, 0.6), listOf(-0.45, 0.0, 0.45), 0.25), post(0.3)),
            spread(listOf(V3(-1.1, 0.0, 0.35), V3(-1.1, 0.0, -0.35)), drive(0.2)), box(V3(0.0, 0.0, 1.0), V3(1.6, 0.05, 0.5)), box(V3(0.0, 0.0, -1.0), V3(1.6, 0.05, 0.5)))
    },
    "surge_plate" to {
        join(box(O, V3(1.6, 0.12, 0.7)), post(0.3)(V3(0.0, 0.06, 0.0)), ring(V3(0.0, 0.4, 0.0), 0.15, 'y', 8), cone(V3(-0.6, -0.15, 0.0), 0.12, -0.3))
    },
    "surge_platform" to {
        join(box(O, V3(1.6, 0.3, 1.6)), cyl(V3(-0.3, 0.0, 0.0), 0.25, 0.6, 8), spread(grid(listOf(-0.55, 0.55), listOf(-0.55, 0.55), 0.15), post(0.35)),
            box(V3(0.0, 0.0, 1.05), V3(1.2, 0.04, 0.5)), box(V3(0.0, 0.0, -1.05), V3(1.2, 0.04, 0.5)))
    },
    "survey_drone" to {
        join(box(O, V3(0.6, 0.3, 0.6)), ring(V3(0.4, 0.0, 0.0), 0.22, 'x', 10), ring(V3(0.5, 0.0, 0.0), 0.12, 'x', 8), orb(V3(0.0, 0.35, 0.0), 0.15, 1.0),
            spread(around(-0.3, 0.3, 3, PI / 2), drive(0.08)))
    },
    "transport_drone" to {
        val xs = (0 until 10).map { -1 + it * 0.22 }
        join(cyl(V3(-1.2, 0.0, 0.0), 0.12, 2.4, 6), spread(grid(xs, listOf(-0.22, 0.22), 0.0)) { ring(it, 0.1, 'y', 4) },
            line(V3(1.2, 0.0, 0.0), V3(2.0, 0.0, 0.0)), cone(V3(-1.2, 0.0, 0.0), 0.15, -0.3))
    },
    "transport_hauler" to {
        val hoppers = (0 until 40).map { val a = it * 0.55; V3(-1.2 + it * 0.06, 0.55 * cos(a), 0.55 * sin(a)) }
        join(cyl(V3(-1.3, 0.0, 0.0), 0.3, 2.6, 8), spread(hoppers) { ring(it, 0.07, 'x', 4) }, spread(listOf(V3(-1.3, 0.0, 0.25), V3(-1.3, 0.0, -0.25)), drive(0.18)))
    },
)

/** A known type drawn from its description, anything else from its features. */
fun deviceMesh(d: Device): Mesh = TYPE_MESHES[d.type]?.invoke() ?: featureMesh(d)

/** A model built from the device's features, so every type, even new ones, gets a fitting shape. */
fun featureMesh(d: Device): Mesh {
    val big = d.host || "vessel" in d.type || "factory" in d.type
    val size = if (big) V3(2.4, 1.0, 1.2) else V3(1.2, 0.6, 0.8)
    val (hx, hy, hz) = Triple(size.x / 2, size.y / 2, size.z / 2)
    fun has(f: String) = f in d.features
    var m = box(O, size)
    if (has("mine")) m = m.add(cone(V3(hx, 0.0, 0.0), hy * 0.8, 0.8))
    if (has("cruise")) m = m.add(ring(V3(-hx - 0.1, 0.0, hz * 0.5), hy * 0.35, 'x', 8)).add(ring(V3(-hx - 0.1, 0.0, -hz * 0.5), hy * 0.35, 'x', 8))
    if (has("surge")) m = m.add(ring(O, maxOf(hy, hz) * 1.6, 'x', 16))
    if (has("survey") || has("system_scan") || has("census")) m = m.add(line(V3(0.0, hy, 0.0), V3(0.0, hy + 0.4, 0.0))).add(ring(V3(0.0, hy + 0.5, 0.0), 0.35, 'y', 10))
    if (has("print")) m = m.add(line(V3(hx * 0.4, hy, hz), V3(hx * 0.4, hy + 0.5, hz + 0.3))).add(line(V3(hx * 0.4, hy + 0.5, hz + 0.3), V3(hx * 0.9, hy + 0.3, hz + 0.5)))
    if (has("cradle")) V3(-hx * 0.3, -hy - 0.35, 0.0).let { c -> m = m.add(ring(c, 0.35, 'x', 10)).add(ring(c, 0.35, 'y', 10)).add(ring(c, 0.35, 'z', 10)) }
    if (has("stow")) m = m.add(box(V3(-hx * 0.2, hy + 0.01, 0.0), V3(size.x * 0.4, 0.02, size.z * 0.6)))
    if (has("ami") || has("relay")) m = m.add(line(V3(-hx * 0.6, hy, -hz * 0.6), V3(-hx * 0.6, hy + 0.9, -hz * 0.6)))
    return m
}

private const val TILT = 0.45
private const val DIST = 9.0

/** Rotates [p] around the vertical axis by [angle], tilts it towards the viewer, and returns unit-scale screen coordinates. */
fun project(p: V3, angle: Double): Pair<Double, Double> {
    val (sa, ca) = sin(angle) to cos(angle)
    val (st, ct) = sin(TILT) to cos(TILT)
    val x = p.x * ca - p.z * sa
    val z1 = p.x * sa + p.z * ca
    val y = p.y * ct - z1 * st
    val z = p.y * st + z1 * ct
    return x / (z + DIST) to y / (z + DIST)
}

/** The scale that fits the model's widest reach over a whole turn into [w]×[h], so it does not pulse as it spins. */
fun fitScale(m: Mesh, w: Double, h: Double): Double {
    var rx = 1e-6
    var ry = 1e-6
    for (i in 0 until 16) for (p in m.v) {
        val (x, y) = project(p, i * PI / 8)
        rx = maxOf(rx, abs(x))
        ry = maxOf(ry, abs(y))
    }
    return minOf(0.95 * w / 2 / rx, 0.95 * h / 2 / ry)
}
