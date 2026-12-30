package com.osesantos.bobiverse.ui

import com.osesantos.bobiverse.data.CommandError
import com.osesantos.bobiverse.data.CommandRequest
import com.osesantos.bobiverse.data.CommandSpec
import com.osesantos.bobiverse.data.Catalogue
import com.osesantos.bobiverse.data.Snapshot
import com.osesantos.bobiverse.data.build
import com.osesantos.bobiverse.data.buildPreview
import com.osesantos.bobiverse.data.destStar

/** One line of a command menu: a command aimed at one target. */
data class CmdEntry(
    val spec: CommandSpec,
    val target: String,
    val label: String,
    /** The owning replicant, for cache invalidation. */
    val replicant: String = "",
    val note: String = "",
    /** The target's location and star, for the Place and Site pickers. */
    val location: String = "",
    val star: String = "",
    val prefill: Map<String, String> = emptyMap(),
)

enum class Stage { PICK, FORM, REVIEW, DONE }

/** A choice for an arg: the value sent and the label shown. */
data class Choice(val value: String, val label: String = value)

data class CmdState(
    val heading: String,
    val entries: List<CmdEntry>,
    val stage: Stage = Stage.PICK,
    val entry: CmdEntry? = null,
    val args: Map<String, String> = emptyMap(),
    /** Pickable values per arg; an arg without choices is typed. */
    val choices: Map<String, List<Choice>> = emptyMap(),
    val request: CommandRequest? = null,
    /** The dry-run result costly commands show before the confirm. */
    val preview: String = "",
    val busy: Boolean = false,
    val error: String = "",
    val result: String = "",
) {
    val tier get() = entry?.spec?.tier.orEmpty()

    /** True when the confirm may be pressed: a costly command needs its dry run back first. */
    val canSend get() = stage == Stage.REVIEW && !busy && request != null && (entry?.spec?.preview != true || preview.isNotEmpty())

    fun build(): CommandRequest = entry!!.spec.build(entry.target, args)

    fun buildPreview(): CommandRequest? = entry!!.spec.buildPreview(entry.target, args)
}

/** Device commands for one device, the way bobctl's FLEET menu offers them. */
fun deviceMenu(cat: Catalogue, s: Snapshot, deviceCode: String): CmdState? {
    val r = s.replicants.firstOrNull { rep -> rep.devices.any { it.code == deviceCode } } ?: return null
    val d = r.devices.first { it.code == deviceCode }
    val label = "${d.type.replace('_', ' ')} ${d.code}"
    val entries = cat.forDevice(d.type, d.commands).filter { it.name in M2_DEVICE }
        .map { CmdEntry(it, d.code, label, r.code, location = d.location, star = r.star) }
    return CmdState("Target  $label", entries)
}

/** Replicant commands (travel, scan) for one replicant. */
fun replicantMenu(cat: Catalogue, s: Snapshot, code: String): CmdState? {
    val r = s.replicants.firstOrNull { it.code == code } ?: return null
    val entries = cat.forReplicant().filter { it.name in M2_REPLICANT }
        .map { CmdEntry(it, r.code, "${r.name} $code", r.code, location = r.location, star = r.star) }
    return CmdState("Target  ${r.name} $code", entries)
}

/**
 * Travel to [dest] for every unit that can get there, the units already in its star first; between systems only
 * replicants and surge-capable devices. [scanStar] adds a scan by a replicant there when that system is unscanned.
 */
fun travelMenu(cat: Catalogue, s: Snapshot, dest: String, note: String = "", scanStar: String = ""): CmdState {
    val star = destStar(s.stars, dest).ifEmpty { dest.substringBefore('-') }
    val vesselTravel = cat.find("replicant", "travel")
    val deviceTravel = cat.find("device", "travel")
    val entries = s.replicants.flatMap { r ->
        val vessel = r.devices.firstOrNull { it.host }?.type?.replace('_', ' ') ?: "vessel"
        val here = r.star == star
        listOf(CmdEntry(vesselTravel, r.code, "${r.name} · $vessel", r.code, r.location, r.location, r.star, mapOf("destination" to dest))) +
            r.devices.filter { d -> !d.host && (here || "surge" in d.features) && (d.commands == null || "travel" in d.commands) }
                .map { d -> CmdEntry(deviceTravel, d.code, "${d.type.replace('_', ' ')} ${d.code}", r.code, d.location, d.location, r.star, mapOf("destination" to dest)) }
    }.sortedBy { if (it.star == star) 0 else 1 }
    val scan = if (scanStar.isEmpty()) emptyList() else s.replicants.filter { it.star == scanStar }
        .map { CmdEntry(cat.find("replicant", "scan"), it.code, "${it.name} (system not scanned)", it.code, star = it.star) }
    return CmdState("Destination  $dest" + if (note.isNotEmpty()) " · $note" else "", entries + scan)
}

/** The commands this milestone sends; AMI, missions and printing come later. */
val M2_DEVICE = setOf("deploy", "stow", "recall", "start_mining", "retarget", "deactivate", "travel", "scan", "search", "repair")
val M2_REPLICANT = setOf("travel", "scan")

/** Validates the args and moves to review, or keeps the form with the reason. */
fun CmdState.review(): CmdState = try {
    copy(stage = Stage.REVIEW, request = build(), error = "", preview = "")
} catch (e: CommandError) {
    copy(error = e.message.orEmpty())
}
