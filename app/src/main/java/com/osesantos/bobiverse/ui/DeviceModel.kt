package com.osesantos.bobiverse.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.osesantos.bobiverse.data.Device
import com.osesantos.bobiverse.data.deviceMesh
import com.osesantos.bobiverse.data.fitScale
import com.osesantos.bobiverse.data.project
import kotlin.math.PI

/** bobctl's device wireframe, drawn as lines and spun once every 12 s. */
@Composable
fun DeviceModel(d: Device, modifier: Modifier = Modifier) {
    val mesh = remember(d.type, d.features, d.host) { deviceMesh(d) }
    val angle by rememberInfiniteTransition(label = "spin").animateFloat(
        0f, (2 * PI).toFloat(), infiniteRepeatable(tween(12_000, easing = LinearEasing), RepeatMode.Restart), label = "angle",
    )
    Canvas(modifier.fillMaxWidth().height(180.dp).testTag("device-model")) {
        val s = fitScale(mesh, size.width.toDouble(), size.height.toDouble())
        val pts = mesh.v.map { p ->
            val (x, y) = project(p, angle.toDouble())
            Offset((size.width / 2 + x * s).toFloat(), (size.height / 2 - y * s).toFloat())
        }
        for ((a, b) in mesh.e) drawLine(Pal.Primary, pts[a], pts[b], strokeWidth = 2f)
    }
}
