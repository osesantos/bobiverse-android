package com.osesantos.bobiverse.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.osesantos.bobiverse.data.Snapshot
import com.osesantos.bobiverse.data.Star
import com.osesantos.bobiverse.data.along
import com.osesantos.bobiverse.data.destStar
import com.osesantos.bobiverse.data.referenceStar
import com.osesantos.bobiverse.data.routes
import com.osesantos.bobiverse.data.starList
import java.time.Instant

@Composable
fun StarmapScreen(s: Snapshot, now: Instant, onOpenSystem: (String) -> Unit, onTravel: (String, String) -> Unit = { _, _ -> }) {
    val rows = starList(s.stars, referenceStar(s.replicants.firstOrNull()))
    var selected by rememberSaveable { mutableStateOf("") }
    val target = selected.ifEmpty { rows.firstOrNull()?.star?.designation.orEmpty() }
    Column(Modifier.fillMaxSize()) {
        HudPanel("GALACTIC MAP · ${s.stars.size} known", Modifier.weight(1.3f), focused = true) {
            Galaxy(s, now, target, Modifier.fillMaxSize())
        }
        HudPanel("SYSTEMS · nearest first", Modifier.weight(1f)) {
            LazyColumn(Modifier.testTag("stars")) {
                items(rows, key = { it.star.designation }) { row ->
                    val st = row.star
                    val on = st.designation == target
                    Row(Modifier.fillMaxWidth().clickable { selected = st.designation }.padding(vertical = 4.dp)) {
                        Text(if (on) "▸ " else "  ", style = Mono.copy(color = Pal.Primary))
                        Text(glyph(st), style = Mono.copy(color = starColor(st)))
                        Text(" ${st.designation}", Modifier.width(150.dp), style = Mono.copy(color = if (on) Pal.Primary else Pal.Fg, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal))
                        Text("%6.1f ly".format(row.dist), style = Mono.copy(color = Pal.Muted))
                        Spacer(Modifier.weight(1f))
                        val here = s.replicants.filter { it.star == st.designation || it.star.isEmpty() && it.from == st.designation }
                        if (here.isNotEmpty()) Text(
                            "▲ " + here.joinToString { r -> if (r.star.isEmpty()) "${r.name} → ${destStar(s.stars, r.destination).ifEmpty { r.destination }}" else r.name },
                            style = Mono.copy(color = Pal.Blue, fontSize = 12.sp),
                        )
                    }
                    if (on) Row(Modifier.padding(start = 24.dp, bottom = 6.dp)) {
                        if (st.explored || st.visited) Button("OPEN SYSTEM ›", "open-${st.designation}") { onOpenSystem(st.designation) }
                        else Text("uncharted · scan it when you arrive  ", Modifier.padding(top = 4.dp), style = Mono.copy(color = Pal.Muted, fontSize = 12.sp))
                        if (row.dist > 0) Button("TRAVEL HERE ›", "travel-${st.designation}") { onTravel(st.designation, "%.1f ly".format(row.dist)) }
                    }
                }
            }
        }
    }
}

/** A small outlined HUD button. */
@Composable
fun Button(label: String, tag: String, onClick: () -> Unit) = Text(
    label, Modifier.padding(end = 8.dp).border(1.dp, Pal.Primary, RoundedCornerShape(4.dp)).clickable(onClick = onClick)
        .padding(horizontal = 10.dp, vertical = 4.dp).testTag(tag),
    style = Mono.copy(color = Pal.Primary, fontWeight = FontWeight.Bold),
)

private fun glyph(s: Star) = when {
    s.visited -> "◉"
    s.explored -> "✦"
    else -> "·"
}

private fun starColor(s: Star) = when {
    s.visited -> Pal.Primary
    s.explored -> Pal.Aqua
    else -> Pal.Muted
}

/** Every remembered star at its real relative position; pinch to zoom, drag to pan. */
@Composable
private fun Galaxy(s: Snapshot, now: Instant, target: String, modifier: Modifier) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val text = rememberTextMeasurer()
    Canvas(
        modifier.testTag("galaxy").pointerInput(Unit) {
            detectTransformGestures { _, p, z, _ ->
                zoom = (zoom * z).coerceIn(0.5f, 12f)
                pan += p
            }
        },
    ) {
        fun at(x: Double, y: Double) = Offset(
            (center.x + (x.toFloat() - 0.5f) * size.width * zoom) + pan.x,
            (center.y + (y.toFloat() - 0.5f) * size.height * zoom) + pan.y,
        )
        val occupied = s.replicants.filter { it.star.isNotEmpty() }.map { it.star }.toSet()
        for ((_, route) in routes(s, now)) {
            drawLine(Pal.Muted, at(route.from.x, route.from.y), at(route.to.x, route.to.y), 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))
            val (x, y) = along(route)
            label(text, "▲", at(x, y) + Offset(-8f, -14f), Pal.Blue, 16)
        }
        for (st in s.stars) {
            val p = at(st.x, st.y)
            val on = st.designation == target
            drawCircle(starColor(st), radius = if (st.visited || on) 6f else if (st.explored) 4.5f else 3f, center = p)
            if (on) drawCircle(Pal.Primary, radius = 13f, center = p, style = androidx.compose.ui.graphics.drawscope.Stroke(2f))
            if (st.designation in occupied) label(text, "▲", p + Offset(8f, -14f), Pal.Blue, 13)
            if (st.visited || st.explored || on) label(text, st.designation, p + Offset(14f, -8f), if (on) Pal.Primary else Pal.Muted, 11)
        }
    }
}

/** Draws [s] at [at]; skipped when off the canvas, where drawText would get no room and throw. */
private fun DrawScope.label(text: TextMeasurer, s: String, at: Offset, color: androidx.compose.ui.graphics.Color, sp: Int) {
    if (at.x < 0 || at.y < 0 || at.x > size.width - 24 || at.y > size.height - 16) return
    drawText(text, s, at, Mono.copy(color = color, fontSize = sp.sp))
}
