package com.osesantos.bobiverse.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The catalogue is bobctl's own export; every example request bobctl built must come out the same here. */
class CommandsTest {
    private val file = File("src/main/assets/commands.json").readText()
    private val catalogue = Catalogue.parse(file)
    private val examples = json.parseToJsonElement(file).obj().objs("examples")

    /** JSON equality that treats 1 and 1.0 alike, as the API does. */
    private fun same(a: JsonElement?, b: JsonElement?): Boolean = when {
        a is JsonObject && b is JsonObject -> a.keys == b.keys && a.keys.all { same(a[it], b[it]) }
        a is JsonArray && b is JsonArray -> a.size == b.size && a.indices.all { same(a[it], b[it]) }
        a is JsonPrimitive && b is JsonPrimitive && !a.isString && !b.isString && a.doubleOrNull != null -> a.doubleOrNull == b.doubleOrNull
        else -> a == b
    }

    @Test
    fun everyBobctlExampleBuildsTheSameRequest() {
        assertEquals(catalogue.commands.size, examples.size)
        for (ex in examples) {
            val spec = catalogue.commands[ex.num("command")!!.toInt()]
            val args = ex.o("args").mapValues { (_, v) -> scalar(v).orEmpty() }
            val got = spec.build(ex.str("target"), args)
            val want = ex.o("request")
            assertEquals(spec.title, want.str("method"), got.method)
            assertEquals(spec.title, want.str("path"), got.path)
            assertTrue("${spec.title}: ${got.body} vs ${want.o("body")}", same(got.body, want.o("body")))
            val preview = spec.buildPreview(ex.str("target"), args)
            assertEquals("${spec.title} preview", ex["preview"] != null, preview != null)
            preview?.let { assertTrue("${spec.title} preview", same(it.body, ex.o("preview").o("body"))) }
        }
    }

    @Test
    fun badInputIsRefusedBeforeAnythingIsSent() {
        val collect = catalogue.find("device", "collect_resources")
        assertEquals("resources is required", assertThrows(CommandError::class.java) { collect.build("X", emptyMap()) }.message)
        assertEquals("unknown resource \"gold\"", assertThrows(CommandError::class.java) { collect.build("X", mapOf("resources" to "250 gold")) }.message)
        assertEquals(mapOf("conductive" to 250, "silicates" to 100, "rares" to 5), parseResources("250 conductive, silicates 100, rares:5"))
    }

    @Test
    fun devicesGetOnlyWhatTheyCanDoAndTheirOwnDirectives() {
        val titles = catalogue.forDevice("ami_mining_controller", listOf("set_directive", "launch")).map { it.title }
        assertTrue("directive gather_evenly" in titles && "launch" in titles && "directive delivery" !in titles)
        assertEquals(listOf("directive patrol"), catalogue.forDevice("maintenance_drone", listOf("set_directive")).map { it.title })
        assertEquals(listOf("retarget"), catalogue.forDevice("mining_drone", listOf("retarget", "self_destruct")).map { it.title })
    }

    @Test
    fun aSendInvalidatesWhatBobctlInvalidates() {
        val keys = catalogue.find("device", "collect_resources").invalidates("46B758F7")
        assertEquals(listOf("devices", "events", "replicants/46B758F7", "inventory"), keys)
        assertEquals(listOf("devices", "events"), catalogue.find("device", "scan").invalidates(""))
    }

    @Test
    fun settingsChangesAreOfferedByTypeAndSentAsPatch() {
        val plate = catalogue.forDevice("surge_plate", listOf("travel", "attach")).map { it.name }
        assertTrue(plate.toString(), "taxi_on" in plate && "taxi_off" in plate && "attach" in plate)
        assertTrue("other types do not get them", catalogue.forDevice("surge_carrier", null).none { it.name.startsWith("taxi") })
        val r = catalogue.find("device", "taxi_on").build("7FE981A0", emptyMap())
        assertEquals("PATCH", r.method)
        assertEquals("""{"configuration":{"add_tags":["taxi"]}}""", r.body.toString())
    }

    @Test
    fun endpointsAreOfferedByTypeAndBadNumbersAreNamed() {
        assertEquals(listOf("research", "upload", "simulate", "abandon_simulation"), catalogue.forDevice("replicant_interface", emptyList()).map { it.name })
        assertEquals(listOf("retrieve"), catalogue.forDevice("equipment_locker", emptyList()).map { it.name })
        val e = assertThrows(CommandError::class.java) { catalogue.find("device", "dequeue_print").build("AF01", mapOf("index" to "first")) }
        assertEquals("index must be a number, got \"first\"", e.message)
        assertEquals("exactly bobctl's 16 irreversible commands", 16, catalogue.commands.count { it.tier == "irreversible" })
    }
}
