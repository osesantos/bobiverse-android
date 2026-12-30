package com.osesantos.bobiverse.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** bobctl's model tests: known types drawn from their descriptions, others from features, fitted for a whole turn. */
class MeshTest {
    @Test
    fun knownTypesHaveTheirOwnModelAndOthersFollowTheirFeatures() {
        val miner = deviceMesh(Device("A", "mining_drone"))
        assertNotEquals(featureMesh(Device("A", "mining_drone")), miner)
        val plain = deviceMesh(Device("X", "mystery_box"))
        val drill = deviceMesh(Device("X", "mystery_box", features = listOf("mine")))
        assertTrue("mine should add a drill", drill.v.size > plain.v.size)
        assertTrue("every edge joins two real points", miner.e.all { (a, b) -> a in miner.v.indices && b in miner.v.indices })
    }

    @Test
    fun theModelStaysInsideTheCanvasThroughAWholeTurn() {
        for (type in listOf("heaven_vessel", "transport_hauler", "autofactory", "mystery")) {
            val m = deviceMesh(Device("X", type, features = listOf("cruise", "surge", "mine")))
            val (w, h) = 340.0 to 180.0
            val s = fitScale(m, w, h)
            for (i in 0 until 64) for (p in m.v) {
                val (x, y) = project(p, i * 0.1)
                assertTrue("$type frame $i", abs(x * s) <= w / 2 && abs(y * s) <= h / 2)
            }
        }
    }

    @Test
    fun meshesJoinWithShiftedEdges() {
        val a = Mesh(listOf(V3(0.0, 0.0, 0.0), V3(1.0, 0.0, 0.0)), listOf(0 to 1))
        assertEquals(listOf(0 to 1, 2 to 3), a.add(a).e)
    }
}
