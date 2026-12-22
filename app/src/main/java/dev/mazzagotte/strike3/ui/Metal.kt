package dev.mazzagotte.strike3.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Paid
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.math.max

/*
 * The app's look, taken from the III bars: the same slant, brushed silver and gold.
 * Gold is kept for one-of-ones, what's selected, and the main button on a screen.
 */

val OnGold = Color(0xFF2A1D04)

/** The bars' lean: 7 across for every 32 up. */
const val SLANT = 7f / 32f

val SlantShape = GenericShape { size, _ ->
    val d = size.height * SLANT
    moveTo(d, 0f)
    lineTo(size.width, 0f)
    lineTo(size.width - d, size.height)
    lineTo(0f, size.height)
    close()
}

val GoldBrush = Brush.linearGradient(*GOLD_STOPS)
val SilverBrush = Brush.linearGradient(*SILVER_STOPS)
private val SteelBrush = Brush.linearGradient(listOf(Color(0xFF2F353C), Color(0xFF181B1F)))
private val DarkSilver = Brush.linearGradient(
    0f to Color(0xFF8E949C), .45f to Color(0xFF50565E), .58f to Color(0xFF7B828B), 1f to Color(0xFF3A3F46),
)

/** Dark background with a soft light near the top. */
fun Modifier.spotlight() = drawBehind {
    drawRect(Ink)
    drawRect(
        Brush.radialGradient(
            0f to Color(0xFF272C33), .5f to Color(0xFF14171B), 1f to Ink,
            center = Offset(size.width / 2, size.height * .14f), radius = max(size.width, size.height) * .72f,
        ),
    )
}

@Composable
fun MetalScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = modifier.spotlight(),
        topBar = topBar,
        bottomBar = bottomBar,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MetalTopBar(
    title: @Composable () -> Unit,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = title,
        navigationIcon = navigationIcon,
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
    )
}

/** Light on the top and left edges, shade on the bottom and right, like the bars. */
private fun DrawScope.bevel(light: Color, shade: Color) {
    val d = size.height * SLANT
    val w = 1.5.dp.toPx()
    val h = w / 2
    drawLine(light, Offset(d, h), Offset(size.width, h), w)
    drawLine(light, Offset(d + h, 0f), Offset(h, size.height), w)
    drawLine(shade, Offset(0f, size.height - h), Offset(size.width - d, size.height - h), w)
    drawLine(shade, Offset(size.width - h, 0f), Offset(size.width - d - h, size.height), w)
}

/** Main button: a gold bar. */
@Composable
fun MetalButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    SlantButton(onClick, modifier, enabled, gold = true, content)

/** Second button: dark steel. */
@Composable
fun SteelButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    SlantButton(onClick, modifier, enabled, gold = false, content)

@Composable
private fun SlantButton(onClick: () -> Unit, modifier: Modifier, enabled: Boolean, gold: Boolean, content: @Composable RowScope.() -> Unit) {
    val ink = when {
        !enabled -> Color(0xFF7E858E)
        gold -> OnGold
        else -> Color(0xFFF1F3F5)
    }
    CompositionLocalProvider(LocalContentColor provides ink) {
        ProvideTextStyle(TextStyle(fontFamily = Bebas, fontSize = 21.sp, lineHeight = 24.sp, letterSpacing = 1.sp)) {
            Row(
                modifier
                    .defaultMinSize(minHeight = 50.dp)
                    .clip(SlantShape)
                    .background(if (gold && enabled) GoldBrush else SteelBrush)
                    .drawBehind {
                        if (gold && enabled) bevel(Color.White.copy(alpha = .6f), Color(0x8C503405))
                        else bevel(Color.White.copy(alpha = if (enabled) .35f else .12f), Color.Black.copy(alpha = .5f))
                    }
                    .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}

/** Filter chip in the bars' shape: gold when on. */
@Composable
fun SlantChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, trailingIcon: (@Composable () -> Unit)? = null) {
    SlantPill(selected, onClick, GoldBrush, OnGold) {
        label()
        trailingIcon?.invoke()
    }
}

/** A row of choices, one on at a time: silver when on. */
@Composable
fun <T> SlantTabs(options: List<T>, selected: T, label: (T) -> String, modifier: Modifier = Modifier, onPick: (T) -> Unit) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
        options.forEach { o -> SlantPill(o == selected, { onPick(o) }, SilverBrush, Color(0xFF15181C)) { Text(label(o)) } }
    }
}

@Composable
private fun SlantPill(on: Boolean, onClick: () -> Unit, fill: Brush, ink: Color, content: @Composable RowScope.() -> Unit) {
    // 48dp to tap, 36dp to look at
    Box(
        Modifier.height(48.dp).semantics { selected = on }.clickable(role = Role.Button, onClick = onClick, interactionSource = null, indication = null),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides if (on) ink else Silver) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge) {
                Row(
                    Modifier
                        .height(36.dp)
                        .clip(SlantShape)
                        .background(if (on) fill else SteelBrush)
                        .drawBehind { bevel(Color.White.copy(alpha = if (on) .6f else .25f), Color.Black.copy(alpha = if (on) .25f else .5f)) }
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = content,
                )
            }
        }
    }
}

/** Small slanted tag for a serial number. */
@Composable
fun SerialTag(text: String, gold: Boolean, modifier: Modifier = Modifier) {
    Text(
        text,
        color = if (gold) OnGold else Color(0xFFE9ECEF),
        fontFamily = Oswald,
        fontSize = 13.sp,
        lineHeight = 16.sp,
        modifier = modifier
            .clip(SlantShape)
            .then(if (gold) Modifier.background(GoldBrush) else Modifier.background(Color(0xF20B0C0E)))
            .drawBehind { if (!gold) bevel(Color(0xFF555B64), Color(0xFF555B64)) }
            .padding(horizontal = 11.dp, vertical = 3.dp),
    )
}

/**
 * How the phone is tilted, for the shine on one-of-ones. The sensor only runs while something
 * that uses it is on screen.
 */
object Tilt : SensorEventListener {
    /** About -1..1 left/right and front/back; eased so it glides. */
    var now by mutableStateOf(Offset.Zero)
        private set
    private var users = 0

    fun start(context: Context) {
        if (users++ > 0) return
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val s = sm.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        sm.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop(context: Context) {
        if (--users > 0) return
        users = 0
        (context.getSystemService(Context.SENSOR_SERVICE) as SensorManager).unregisterListener(this)
    }

    override fun onSensorChanged(e: SensorEvent) {
        val x = (e.values[0] / 9.81f).coerceIn(-1f, 1f)
        val y = (e.values[1] / 9.81f).coerceIn(-1f, 1f)
        val next = Offset(now.x + (x - now.x) * .15f, now.y + (y - now.y) * .15f)
        // Skip tiny wobbles, so a phone lying still doesn't keep redrawing
        if ((next - now).getDistance() > .0015f) now = next
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

/** The holder around a card: silver, or gold with a shine that moves as you tilt the phone. */
@Composable
fun CardFrame(gold: Boolean, modifier: Modifier = Modifier, edge: Dp = 2.dp, corner: Dp = 12.dp, content: @Composable BoxScope.() -> Unit) {
    if (gold) {
        val context = LocalContext.current.applicationContext
        LifecycleResumeEffect(Unit) {
            Tilt.start(context)
            onPauseOrDispose { Tilt.stop(context) }
        }
    }
    val rim = if (gold) edge * 1.5f else edge
    Box(
        modifier
            .drawBehind {
                val r = CornerRadius(corner.toPx())
                if (gold) {
                    drawRoundRect(GoldBrush, cornerRadius = r)
                    drawRoundRect(shine(1f), cornerRadius = r)
                } else {
                    drawRoundRect(DarkSilver, cornerRadius = r)
                }
            }
            .padding(rim)
            .clip(RoundedCornerShape(corner - rim))
            .background(Color(0xFF101215))
            .drawWithContent {
                drawContent()
                if (gold) drawRect(shine(.26f))
            },
        content = content,
    )
}

/** A soft diagonal band of light whose place follows the tilt. */
private fun DrawScope.shine(strength: Float): Brush {
    val t = Tilt.now
    val span = size.width + size.height
    val at = span * (.5f + t.x * 1.1f + (t.y - .6f) * .5f)
    val half = span * .16f
    val white = Color(0xFFFFFBEE)
    // Direction (1, SLANT) scaled so distances along it match "span"
    fun p(d: Float) = Offset(d * .8f, d * .45f)
    return Brush.linearGradient(
        0f to white.copy(alpha = 0f), .5f to white.copy(alpha = strength), 1f to white.copy(alpha = 0f),
        start = p(at - half), end = p(at + half),
    )
}

/** The III mark. */
@Composable
fun BarsMark(modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val u = size.height / 32f
        for (i in 0..2) {
            translate(left = i * 9 * u) {
                val p = androidx.compose.ui.graphics.Path().apply {
                    moveTo(7 * u, 0f); lineTo(14 * u, 0f); lineTo(7 * u, 32 * u); lineTo(0f, 32 * u); close()
                }
                drawPath(p, Brush.linearGradient(*(if (i == 2) GOLD_STOPS else SILVER_STOPS), start = Offset.Zero, end = Offset(14 * u, 32 * u)))
            }
        }
    }
}

enum class Tab(val label: String, val icon: ImageVector) {
    CARDS("Cards", Icons.Filled.Style),
    VALUE("Value", Icons.Filled.Paid),
    STATS("Stats", Icons.Filled.BarChart),
    GOT_IT("Got it?", Icons.Filled.ImageSearch),
}

/** Cards, Value, +, Stats, Got it? */
@Composable
fun BottomBar(current: Tab, onTab: (Tab) -> Unit, onAdd: () -> Unit) {
    Column(Modifier.background(Brush.verticalGradient(listOf(Color(0xFF1C2025), Color(0xFF101215))))) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF3A3F46)))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(68.dp), verticalAlignment = Alignment.CenterVertically) {
            BarItem(Tab.CARDS, current, onTab)
            BarItem(Tab.VALUE, current, onTab)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(62.dp, 52.dp)
                        .clip(SlantShape)
                        .background(GoldBrush)
                        .drawBehind { bevel(Color.White.copy(alpha = .6f), Color(0x99503405)) }
                        .clickable(role = Role.Button, onClick = onAdd)
                        .semantics { contentDescription = "Add" },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.Add, null, tint = OnGold, modifier = Modifier.size(32.dp)) }
            }
            BarItem(Tab.STATS, current, onTab)
            BarItem(Tab.GOT_IT, current, onTab)
        }
    }
}

@Composable
private fun RowScope.BarItem(tab: Tab, current: Tab, onTab: (Tab) -> Unit) {
    val color = if (tab == current) Color(0xFFF2C14E) else Muted
    Column(
        Modifier.weight(1f).height(68.dp).semantics { selected = tab == current }.clickable(role = Role.Tab) { onTab(tab) },
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(tab.icon, null, tint = color, modifier = Modifier.size(25.dp))
        Text(tab.label, color = color, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 3.dp))
    }
}
