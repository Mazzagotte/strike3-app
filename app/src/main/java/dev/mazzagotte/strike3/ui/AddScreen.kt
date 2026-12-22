package dev.mazzagotte.strike3.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropPortrait
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.atan

private const val LEAN = .15f
private val BarShape = GenericShape { size, _ ->
    val d = size.height * LEAN
    moveTo(d, 0f)
    lineTo(size.width, 0f)
    lineTo(size.width - d, size.height)
    lineTo(0f, size.height)
    close()
}

/** The III bars as a menu: silver for cataloging, gold for a post. */
@Composable
fun AddScreen(onOne: () -> Unit, onStack: () -> Unit, onPost: () -> Unit, onBack: () -> Unit) {
    MetalScaffold(
        topBar = {
            MetalTopBar(
                title = { Text("What are we adding?") },
                actions = { IconButton(onClick = onBack) { Icon(Icons.Filled.Close, "Close") } },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(28.dp)) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val lean = maxHeight * LEAN
                val gap = 14.dp
                val bar = (maxWidth - lean - gap * 2) / 3
                Bar(0, "One card", Icons.Filled.CropPortrait, false, (bar + gap) * 0, bar + lean, maxHeight, onOne)
                Bar(1, "Whole stack", Icons.Filled.LibraryAdd, false, (bar + gap) * 1, bar + lean, maxHeight, onStack)
                Bar(2, "New post", Icons.Filled.PhotoCamera, true, (bar + gap) * 2, bar + lean, maxHeight, onPost)
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Line("One card:", "front, back, then check the details.")
                Line("Whole stack:", "shoot them all, finish the details later.")
                Line("New post:", "make an Instagram post right now.")
            }
        }
    }
}

@Composable
private fun Line(name: String, text: String) = Text(
    buildAnnotatedString {
        withStyle(SpanStyle(color = Color(0xFFF1F3F5), fontWeight = FontWeight.Bold)) { append(name) }
        append(" $text")
    },
    color = Color(0xFFC3C8CF), fontSize = 14.sp, lineHeight = 20.sp,
)

@Composable
private fun Bar(i: Int, label: String, icon: ImageVector, gold: Boolean, x: Dp, w: Dp, h: Dp, onClick: () -> Unit) {
    // Drops in one, two, three
    val drop = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        delay(i * 70L)
        drop.animateTo(0f, tween(260, easing = FastOutSlowInEasing))
    }
    val ink = if (gold) OnGold else Color(0xFF15181C)
    val lean = h * LEAN
    Box(
        Modifier
            .offset(x = x)
            .size(w, h)
            .graphicsLayer {
                translationY = -size.height * 1.3f * drop.value
                translationX = size.height * 1.3f * LEAN * drop.value
            }
            .clip(BarShape)
            .background(if (gold) GoldBrush else SilverBrush)
            .drawBehind {
                val d = size.height * LEAN
                val s = 2.dp.toPx()
                val shade = if (gold) Color(0x99503405) else Color(0x8C282E38)
                drawLine(Color.White.copy(alpha = .75f), Offset(d, s / 2), Offset(size.width, s / 2), s)
                drawLine(Color.White.copy(alpha = .75f), Offset(d + s / 2, 0f), Offset(s / 2, size.height), s)
                drawLine(shade, Offset(0f, size.height - s / 2), Offset(size.width - d, size.height - s / 2), s)
                drawLine(shade, Offset(size.width - s / 2, 0f), Offset(size.width - d - s / 2, size.height), s)
            }
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
    ) {
        // The bar's middle moves left on the way down, so the icon and the words follow it
        val mid = w / 2
        Icon(icon, null, tint = ink, modifier = Modifier.offset(x = mid + lean / 2 - 26.dp - 6.dp, y = 24.dp).size(36.dp))
        Box(Modifier.align(Alignment.BottomStart).padding(bottom = 30.dp).size(w - lean + 44.dp, h * .6f), contentAlignment = Alignment.BottomCenter) {
            Text(
                label, color = ink, fontFamily = Bebas, fontSize = 50.sp, letterSpacing = 1.5.sp, maxLines = 1, softWrap = false,
                modifier = Modifier.upTheBar(),
            )
        }
    }
}

/** Turns text to read upward along the bar's lean. */
private fun Modifier.upTheBar() = layout { m, _ ->
    val p = m.measure(Constraints())
    layout(p.height, p.width) {
        p.placeWithLayer((p.height - p.width) / 2, (p.width - p.height) / 2) {
            rotationZ = -90f + Math.toDegrees(atan(LEAN.toDouble())).toFloat()
        }
    }
}
