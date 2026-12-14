package fr.qbremote.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.qbremote.data.Torrent

/** Terminal palette: dark background, a few clear accents. */
object Tui {
    val bg = Color(0xFF1B1B19)
    val raised = Color(0xFF242422)
    val sel = Color(0xFF34342F)
    val line = Color(0xFF5F5E5A)
    val lineSoft = Color(0xFF3E3E3A)
    val text = Color(0xFFEDEBE3)
    val dim = Color(0xFFA3A198)
    val blue = Color(0xFF85B7EB)
    val teal = Color(0xFF5DCAA5)
    val amber = Color(0xFFEF9F27)
    val red = Color(0xFFF09595)
}

private val mono = FontFamily.Monospace

private fun TextStyle.mono(size: Int, line: Int) = copy(fontFamily = mono, fontSize = size.sp, lineHeight = line.sp, letterSpacing = 0.sp)

@Composable
fun TuiTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = Tui.blue, onPrimary = Tui.bg,
        primaryContainer = Tui.sel, onPrimaryContainer = Tui.text,
        secondary = Tui.teal, onSecondary = Tui.bg,
        secondaryContainer = Tui.sel, onSecondaryContainer = Tui.text,
        tertiary = Tui.teal, onTertiary = Tui.bg,
        error = Tui.red, onError = Tui.bg, errorContainer = Color(0xFF4A2222), onErrorContainer = Tui.red,
        background = Tui.bg, onBackground = Tui.text,
        surface = Tui.bg, onSurface = Tui.text,
        surfaceVariant = Tui.raised, onSurfaceVariant = Tui.dim,
        surfaceContainerLowest = Tui.bg, surfaceContainerLow = Tui.raised, surfaceContainer = Tui.raised,
        surfaceContainerHigh = Tui.raised, surfaceContainerHighest = Tui.sel,
        inverseSurface = Tui.text, inverseOnSurface = Tui.bg, inversePrimary = Color(0xFF185FA5),
        outline = Tui.line, outlineVariant = Tui.lineSoft,
    )
    val t = Typography()
    val typography = Typography(
        displayLarge = t.displayLarge.mono(34, 40), displayMedium = t.displayMedium.mono(28, 34), displaySmall = t.displaySmall.mono(24, 30),
        headlineLarge = t.headlineLarge.mono(22, 28), headlineMedium = t.headlineMedium.mono(20, 26), headlineSmall = t.headlineSmall.mono(18, 24),
        titleLarge = t.titleLarge.mono(17, 22), titleMedium = t.titleMedium.mono(15, 20), titleSmall = t.titleSmall.mono(13, 18),
        bodyLarge = t.bodyLarge.mono(14, 20), bodyMedium = t.bodyMedium.mono(13, 18), bodySmall = t.bodySmall.mono(12, 16),
        labelLarge = t.labelLarge.mono(13, 18), labelMedium = t.labelMedium.mono(12, 16), labelSmall = t.labelSmall.mono(11, 14),
    )
    val square = RoundedCornerShape(2.dp)
    MaterialTheme(
        colorScheme = scheme, typography = typography,
        shapes = Shapes(extraSmall = square, small = square, medium = square, large = square, extraLarge = RoundedCornerShape(4.dp)),
        content = content,
    )
}

/** A box drawn with a line, its title set in the top border like "┌ title ──". */
@Composable
fun TuiFrame(
    title: String?,
    modifier: Modifier = Modifier,
    color: Color = Tui.line,
    titleColor: Color = Tui.dim,
    background: Color = Tui.bg,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier.padding(top = if (title != null) 8.dp else 0.dp)) {
        Column(
            Modifier.fillMaxWidth().border(1.dp, color).padding(top = if (title != null) 8.dp else 0.dp),
            content = content,
        )
        if (title != null) Text(
            " $title ", Modifier.offset(x = 10.dp, y = (-8).dp).background(background),
            style = MaterialTheme.typography.labelMedium, color = titleColor,
        )
    }
}

/** Progress drawn in block characters, filling the width it is given. */
@Composable
fun BlockBar(progress: Float, color: Color, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodySmall) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val charPx = remember(style) { measurer.measure("█", style).size.width.coerceAtLeast(1) }
    BoxWithConstraints(modifier) {
        val chars = with(density) { (maxWidth.toPx() / charPx).toInt() }.coerceAtLeast(4)
        val p = progress.coerceIn(0f, 1f)
        val exact = p * chars
        val full = exact.toInt()
        val partials = "▏▎▍▌▋▊▉"
        val frac = ((exact - full) * 8).toInt()
        val head = if (full < chars && frac > 0) partials[frac - 1].toString() else ""
        val empty = chars - full - head.length
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = color)) { append("█".repeat(full)); append(head) }
                withStyle(SpanStyle(color = Tui.lineSoft)) { append("░".repeat(empty.coerceAtLeast(0))) }
            },
            style = style, maxLines = 1, softWrap = false,
        )
    }
}

private const val sparks = "▁▂▃▄▅▆▇█"

fun sparkline(values: List<Long>, width: Int): String {
    if (values.isEmpty()) return "▁".repeat(width)
    val v = values.takeLast(width)
    val max = v.max().coerceAtLeast(1)
    return "▁".repeat(width - v.size) + v.joinToString("") { sparks[((it.toDouble() / max) * (sparks.length - 1)).toInt()].toString() }
}

/** Sparkline filling the width it is given. */
@Composable
fun Sparkline(values: List<Long>, color: Color, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.bodyMedium
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val charPx = remember(style) { measurer.measure("█", style).size.width.coerceAtLeast(1) }
    BoxWithConstraints(modifier) {
        val chars = with(density) { (maxWidth.toPx() / charPx).toInt() }.coerceAtLeast(4)
        Text(sparkline(values, chars), style = style, color = color, maxLines = 1, softWrap = false)
    }
}

/** Asks for the plain text form of symbols Android would otherwise draw as color emoji. */
fun textGlyph(s: String) = s.replace("✎", "✎\uFE0E").replace("⚡", "⚡\uFE0E")

/** State symbol and its color: ◔ downloading, ‖ paused, ✓ done, × error. */
fun stateGlyph(t: Torrent): Pair<String, Color> = when {
    t.isError -> textGlyph("×") to Tui.red
    t.isComplete && t.isPaused -> textGlyph("✓") to Tui.teal
    t.isComplete -> "↑" to Tui.teal
    t.isPaused -> "‖" to Tui.amber
    t.state.startsWith("checking") -> "↻" to Tui.amber
    t.state.startsWith("stalled") || t.state.startsWith("queued") || t.state == "metaDL" -> "◌" to Tui.dim
    else -> "◔" to Tui.blue
}

fun tuiColor(t: Torrent): Color = when {
    t.isError -> Tui.red
    t.isComplete -> Tui.teal
    t.isPaused -> Tui.dim
    else -> Tui.blue
}

@Composable
fun TuiTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    backGlyph: String = "←",
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(Modifier.fillMaxWidth().background(Tui.bg).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 4.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) TuiKey(backGlyph, null, onBack, contentDescription = if (backGlyph == "x") "Fermer" else "Retour")
            else Text("  ", style = MaterialTheme.typography.titleMedium)
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text(
                    "┌ $title", style = MaterialTheme.typography.titleMedium, color = Tui.text,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) Text("│ $subtitle", style = MaterialTheme.typography.bodySmall, color = Tui.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            actions()
        }
        Text(
            "─".repeat(200), style = MaterialTheme.typography.bodySmall, color = Tui.lineSoft,
            maxLines = 1, softWrap = false, modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** A touchable key like "[+] ajouter". */
@Composable
fun TuiKey(
    key: String,
    label: String?,
    onClick: () -> Unit,
    color: Color = Tui.blue,
    enabled: Boolean = true,
    contentDescription: String? = null,
) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = if (enabled) color else Tui.lineSoft)) { append("[${textGlyph(key)}]") }
            if (label != null) withStyle(SpanStyle(color = if (enabled) Tui.text else Tui.lineSoft)) { append(" $label") }
        },
        style = MaterialTheme.typography.bodySmall,
        maxLines = 1,
        modifier = Modifier
            .clickable(enabled = enabled, onClickLabel = contentDescription ?: label, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 14.dp),
    )
}

/** Row of keys along the bottom of the screen. */
@Composable
fun KeyBar(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Column(modifier.fillMaxWidth().background(Tui.bg).navigationBarsPadding()) {
        Text("─".repeat(200), style = MaterialTheme.typography.bodySmall, color = Tui.lineSoft, maxLines = 1, softWrap = false)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** Square button: "[ Ajouter ]". */
@Composable
fun TuiButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    color: Color = Tui.blue,
) {
    val c = if (!enabled) Tui.lineSoft else if (primary) color else Tui.line
    Box(
        modifier
            .border(1.dp, c)
            .background(if (primary && enabled) color.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "[ $text ]", style = MaterialTheme.typography.labelLarge,
            color = if (!enabled) Tui.lineSoft else if (primary) color else Tui.text, maxLines = 1,
        )
    }
}

/** Text tabs: "[Infos]  Fichiers  Trackers". */
@Composable
fun TuiTabs(tabs: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        tabs.forEachIndexed { i, label ->
            Text(
                if (i == selected) "[$label]" else " $label ",
                style = MaterialTheme.typography.bodyMedium,
                color = if (i == selected) Tui.blue else Tui.dim,
                modifier = Modifier.clickable { onSelect(i) }.padding(horizontal = 6.dp, vertical = 10.dp),
            )
        }
    }
}
