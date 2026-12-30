package com.osesantos.bobiverse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** gruvbox-material, the palette bobctl falls back to; every colour in the app comes from here. */
object Pal {
    val Bg = Color(0xFF1D2021)
    val Panel = Color(0xFF32302F)
    val Border = Color(0xFF5A524C)
    val Fg = Color(0xFFD4BE98)
    val Muted = Color(0xFF928374)
    val Primary = Color(0xFFCAA264)
    val Green = Color(0xFFA9B665)
    val Aqua = Color(0xFF89B482)
    val Blue = Color(0xFF7DAEA3)
    val Orange = Color(0xFFE78A4E)
    val Red = Color(0xFFEA6962)
    val Purple = Color(0xFFD3869B)

    /** Good above two thirds, warning above a third, bad below: the same levels bobctl colours by. */
    fun level(v: Double) = when {
        v >= 0.66 -> Green
        v >= 0.35 -> Orange
        else -> Red
    }
}

/** Sized for thumbs: 15 sp body, 14 sp secondary, 13 sp for the densest labels. */
val Mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 15.sp, color = Pal.Fg)
val Small = 14.sp
val Tiny = 13.sp

/** The label column of detail rows. */
val LabelW = 116.dp

/** At least Android's 48 dp touch target, with the content centred in it. Apply after the click handler. */
fun Modifier.touchTarget() = sizeIn(minWidth = 48.dp, minHeight = 48.dp).wrapContentSize(Alignment.Center)

/** A tappable element: the click and test tag cover the whole 48 dp target, not just the content inside it. */
fun Modifier.tap(tag: String, onClick: () -> Unit) = clickable(onClick = onClick).testTag(tag).touchTarget()

/** A small outlined HUD button with a full-size touch target. */
@Composable
fun HudButton(label: String, tag: String, onClick: () -> Unit) = Box(
    Modifier.padding(end = 8.dp).tap(tag, onClick),
    contentAlignment = Alignment.Center,
) {
    Text(
        label, Modifier.border(1.dp, Pal.Primary, RoundedCornerShape(4.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
        style = Mono.copy(color = Pal.Primary, fontWeight = FontWeight.Bold),
    )
}

@Composable
fun BobTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        background = Pal.Bg, surface = Pal.Bg, primary = Pal.Primary, onPrimary = Pal.Bg,
        onBackground = Pal.Fg, onSurface = Pal.Fg, surfaceVariant = Pal.Panel, outline = Pal.Border, error = Pal.Red,
    ),
    content = content,
)

/** A bobctl panel: rounded border with its UPPERCASE title set into it; the focused one in the primary colour. */
@Composable
fun HudPanel(title: String, modifier: Modifier = Modifier, focused: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val edge = if (focused) Pal.Primary else Pal.Border
    Box(modifier.padding(horizontal = 2.dp, vertical = 4.dp).padding(top = 8.dp)) {
        Column(
            Modifier.fillMaxWidth().border(1.dp, edge, RoundedCornerShape(8.dp)).padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 10.dp),
            content = content,
        )
        Text(
            " $title ",
            Modifier.padding(start = 12.dp).offset(y = (-8).dp).background(Pal.Bg),
            style = Mono.copy(color = edge, fontWeight = FontWeight.Bold, fontSize = Small),
        )
    }
}

/** "▰▰▰▱▱ 62%": the bobctl level gauge, coloured by level; "·····  —" when unknown. */
@Composable
fun Gauge(v: Double?, cells: Int = 5) {
    if (v == null) {
        Text("·".repeat(cells) + "    —", style = Mono.copy(color = Pal.Muted))
        return
    }
    val n = kotlin.math.ceil(v * cells).toInt().coerceIn(0, cells)
    Row {
        Text("▰".repeat(n), style = Mono.copy(color = Pal.level(v)))
        Text("▱".repeat(cells - n) + " %3d%%".format((v * 100).toInt()), style = Mono.copy(color = Pal.Muted))
    }
}

/** A label column and a value, like bobctl's detail rows. */
@Composable
fun Fact(label: String, value: String, color: Color = Pal.Fg) = Row(Modifier.padding(vertical = 1.dp)) {
    Text(label, Modifier.width(LabelW), style = Mono.copy(color = Pal.Muted))
    Spacer(Modifier.width(4.dp))
    Text(value, style = Mono.copy(color = color))
}
