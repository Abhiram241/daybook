package com.daybook.app.ui.theme

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.invalidatePlacement
import kotlin.math.cos
import kotlin.math.sin

// ------------------------------------------------------------------ background

/** The theme's background colour behind every page (blends into the next theme while switching); Glass adds its room light, Aurora its sky. */
@Composable
fun ThemeBackdrop(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().drawBehind {
        when (T.style) {
            Style.Glass -> glassLight(T.bg, T.accent, T.accent2, T.glow3, T.light)
            Style.Aurora -> auroraSky(T.bg, T.accent, T.accent2, T.glow3, T.light)
            else -> drawRect(T.bg)
        }
    })
}

/**
 * Glass: the light behind the frosted panels. Three wide, soft pools of the theme's colours (top left, right,
 * bottom left) and a faint sheen from the top. Still, so it costs nothing while scrolling; without something
 * behind it, glass is only grey cards.
 */
fun DrawScope.glassLight(bg: Color, a: Color, b: Color, c: Color, light: Boolean) {
    drawRect(bg)
    val w = size.width; val h = size.height
    val u = maxOf(minOf(w, h * 0.8f), 1f)
    fun pool(col: Color, cx: Float, cy: Float, r: Float, al: Float) =
        drawRect(Brush.radialGradient(0f to col.copy(alpha = al), 0.45f to col.copy(alpha = al * 0.4f), 1f to Color.Transparent, center = Offset(cx, cy), radius = r))
    pool(a, w * 0.05f, h * 0.0f, u * 1.1f, if (light) 0.16f else 0.18f)
    pool(b, w * 1.02f, h * 0.42f, u * 0.95f, if (light) 0.12f else 0.12f)
    pool(c, w * 0.12f, h * 1.0f, u * 1.05f, if (light) 0.12f else 0.11f)
    drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = if (light) 0.40f else 0.03f), 1f to Color.Transparent, endY = h * 0.32f))
}

/** Glass's rim: brightest at the top-left corner, fading across, catching a little light again at the bottom right. */
fun glassRim(light: Boolean, ink: Color, strong: Boolean = false): Brush = if (light)
    Brush.linearGradient(listOf(Color.White, Color.White.copy(alpha = 0.55f), ink.copy(alpha = if (strong) 0.12f else 0.08f)))
else Brush.linearGradient(listOf(Color.White.copy(alpha = if (strong) 0.32f else 0.24f), Color.White.copy(alpha = 0.04f), Color.White.copy(alpha = if (strong) 0.14f else 0.10f)))

/** Glass's sheen: light on the upper half of a pane. */
fun glassSheen(light: Boolean, k: Float = 1f): Brush =
    Brush.verticalGradient(0f to Color.White.copy(alpha = (if (light) 0.40f else 0.06f) * k), 0.55f to Color.Transparent)

/** Glass: a picked tab / rail item, a bubble of tinted glass. */
fun Modifier.glassBubble(shape: Shape): Modifier = run {
    val acc = T.accent
    if (T.light) this.clip(shape).background(Brush.verticalGradient(listOf(acc.copy(alpha = 0.16f), acc.copy(alpha = 0.07f))))
        .border(1.dp, Brush.linearGradient(listOf(Color.White, acc.copy(alpha = 0.28f))), shape)
    else this.clip(shape).background(Brush.verticalGradient(listOf(lerp(Color.White, acc, 0.55f).copy(alpha = 0.20f), acc.copy(alpha = 0.07f))))
        .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.34f), acc.copy(alpha = 0.22f), Color.White.copy(alpha = 0.10f))), shape)
}

// ------------------------------------------------------------------ Aurora: a still night sky behind midnight glass

/**
 * Aurora: the sky behind the panes. A deep ground darkening toward the top, and one quiet curtain of light low
 * across the top third: wide, flattened pools of the three colours side by side, so they read as a single band
 * rather than three spots, with a faint horizon glow under it. Still (nothing moves while scrolling).
 */
fun DrawScope.auroraSky(bg: Color, a: Color, b: Color, c: Color, light: Boolean) {
    drawRect(bg)
    val w = size.width; val h = size.height
    val u = maxOf(minOf(w, h * 0.8f), 1f)
    // the zenith a touch deeper than the ground (dark themes), a cool wash on light ones
    drawRect(Brush.verticalGradient(0f to (if (light) lerp(bg, b, 0.06f) else lerp(bg, Color.Black, 0.35f)), 0.5f to Color.Transparent, endY = h * 0.6f))
    val k = if (light) 0.55f else 1f
    // a flattened pool: a radial light squashed vertically, so the curtain lies along the sky
    fun band(col: Color, cx: Float, cy: Float, rx: Float, al: Float) {
        val sy = 0.38f
        scale(1f, sy, Offset(cx, cy)) {
            drawCircle(Brush.radialGradient(0f to col.copy(alpha = al * k), 0.5f to col.copy(alpha = al * k * 0.35f), 1f to Color.Transparent, center = Offset(cx, cy), radius = rx), rx, Offset(cx, cy))
        }
    }
    band(a, w * 0.18f, h * 0.06f, u * 0.95f, 0.19f)
    band(b, w * 0.62f, h * 0.02f, u * 0.85f, 0.15f)
    band(c, w * 1.02f, h * 0.10f, u * 0.80f, 0.12f)
    // the glow the curtain leaves on the ground below it
    drawRect(Brush.radialGradient(0f to lerp(a, b, 0.5f).copy(alpha = 0.07f * k), 1f to Color.Transparent, center = Offset(w * 0.5f, h * 0.05f), radius = u * 1.4f))
}

/** The rim of a glassy pane: Glass's neutral one, Aurora's cooled by its colours. */
fun paneRim(strong: Boolean = false): Brush =
    if (T.style == Style.Aurora) auroraRim(T.light, T.accent, T.accent2, strong) else glassRim(T.light, T.textPrimary, strong)

/** Aurora's rim: a white catch-light at the top-left that cools into the theme's colours and fades out. */
fun auroraRim(light: Boolean, a: Color, b: Color, strong: Boolean = false): Brush = if (light)
    Brush.linearGradient(listOf(Color.White, a.copy(alpha = if (strong) 0.30f else 0.22f), b.copy(alpha = 0.14f)))
else Brush.linearGradient(listOf(Color.White.copy(alpha = if (strong) 0.30f else 0.22f), a.copy(alpha = if (strong) 0.22f else 0.14f), b.copy(alpha = 0.06f)))

/** Aurora: a picked tab / rail item, glass tinted from the first colour into the second, with a lit rim. */
fun Modifier.auroraBubble(shape: Shape): Modifier = run {
    val a = T.accent; val b = T.accent2
    if (T.light) this.clip(shape).background(Brush.linearGradient(listOf(a.copy(alpha = 0.16f), b.copy(alpha = 0.08f))))
        .border(1.dp, Brush.linearGradient(listOf(Color.White, a.copy(alpha = 0.30f), b.copy(alpha = 0.18f))), shape)
    else this.clip(shape).background(Brush.linearGradient(listOf(lerp(Color.White, a, 0.6f).copy(alpha = 0.18f), b.copy(alpha = 0.08f))))
        .background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.06f), 0.6f to Color.Transparent))
        .border(1.dp, auroraRim(false, a, b, strong = true), shape)
}

/**
 * Aurora's titles: pearlescent ink, the text colour lit from the left by the first colour and from the right by the
 * second. Reads as text first, colour second (full-strength gradients looked like a toy).
 */
fun auroraInk(text: Color = T.textPrimary): Brush {
    val m = if (T.light) 0.55f else 0.42f
    return Brush.linearGradient(listOf(lerp(text, T.accent, m), lerp(text, T.accent2, m * 0.6f), lerp(text, T.glow3, m)), Offset(0f, 0f), Offset(900f, 60f))
}

// ------------------------------------------------------------------ panels: cards, menus, bars

/**
 * A surface drawn the theme's way: frosted glass (see-through, bright edge, top sheen), raised (soft shadow),
 * outlined (hairline, Neon's glows), or solid. [level] 2 = menus and sheets (more opaque, so text over busy
 * backdrops stays readable). [glow] 0..1 adds Neon's pulse.
 */
fun Modifier.panel(shape: Shape, level: Int = 1, glow: Float = 0f): Modifier = run {
    val s = T.style
    val light = T.light
    when {
        s.glassy -> {
            // see-through enough to show the room light (Glass) behind, opaque enough that text never fights it
            // (Aurora's panes are glass cooled by the sky: frosted toward the second colour, not plain white)
            val frost = if (s == Style.Aurora) lerp(Color.White, T.accent2, 0.35f) else Color.White
            val fill = if (light) Color.White.copy(alpha = if (level > 1) 0.90f else 0.62f)
            else lerp(T.bg, frost, if (level > 1) 0.10f else 0.06f).copy(alpha = if (level > 1) 0.95f else 0.74f)
            // neutral shadows (a hint of the accent on light glass): coloured glows read cheap
            val shade = if (light) lerp(Color.Black, T.accent, 0.35f).copy(alpha = if (level > 1) 0.22f else 0.14f) else Color.Black.copy(alpha = 0.55f)
            this.then(if (light || level > 1) Modifier.shadow(if (level > 1) 18.dp else 8.dp, shape, ambientColor = shade, spotColor = shade) else Modifier)
                .background(fill, shape)
                .background(glassSheen(light), shape)
                .border(if (light) 1.dp else 0.8.dp, paneRim(strong = level > 1), shape)
        }
        // Reading: a sheet of paper on a fine hairline; cards barely lift (a whisper of shadow on light paper), menus
        // and sheets float on a soft neutral shadow (heavy black drop shadows read dated)
        s == Style.Reading -> {
            val shade = Color.Black.copy(alpha = if (light) (if (level > 1) 0.16f else 0.07f) else (if (level > 1) 0.55f else 0f))
            this.then(if (level > 1 || light) Modifier.shadow(if (level > 1) 18.dp else 2.dp, shape, ambientColor = shade, spotColor = shade) else Modifier)
                .background(if (level > 1) T.surface2 else T.surface1, shape)
                .border(0.75.dp, T.divider.copy(alpha = if (light) 0.7f else 0.55f), shape)
        }
        // Soft: a tonal card on diffuse, accent-breathed light (full-colour shadows read toy-like), a whisper of an edge
        s == Style.Soft -> {
            val shade = softShade(light, T.accent, if (level > 1) 1f else 0.6f)
            this.shadow(if (level > 1) 20.dp else if (light) 6.dp else 3.dp, shape, ambientColor = shade, spotColor = shade)
                .background(lerp(if (level > 1) T.surface2 else T.surface1, T.accent, if (light) 0.03f else 0.05f), shape)
                .border(0.75.dp, softEdge(light), shape)
        }
        // Neon: smoked glass in a dark bar: a deep surface barely tinted by the light, edged by a fine tube that's dim
        // at rest and lights up while playing ([glow]); cards cast no coloured glow (only menus float, on a soft halo)
        s == Style.Neon -> {
            val a = 0.22f + 0.5f * glow
            val fill = lerp(if (level > 1) T.surface2 else T.surface1, T.accent, if (level > 1) 0.04f else 0.025f)
            this.then(if (level > 1 || glow > 0f) Modifier.shadow(if (level > 1) 20.dp else (10 * glow).dp, shape, ambientColor = T.halo, spotColor = if (level > 1) Color.Black.copy(alpha = 0.6f) else T.halo) else Modifier)
                .background(fill.copy(alpha = if (level > 1) 0.97f else 0.9f), shape)
                .background(Brush.verticalGradient(listOf(T.accent.copy(alpha = 0.05f), Color.Transparent)), shape)
                .border(0.75.dp, neonTube(a), shape)
        }
        // Minimal: a fine hairline on the page; things that float (menus, dialogs) lift on a soft neutral shadow, no colour
        s == Style.Minimal -> {
            val shade = Color.Black.copy(alpha = if (light) 0.10f else 0.6f)
            this.then(if (level > 1) Modifier.shadow(if (light) 20.dp else 14.dp, shape, ambientColor = shade, spotColor = shade) else Modifier)
                .background(if (level > 1) (if (light) T.bg else T.surface1) else T.bg, shape)
                .border(0.75.dp, T.divider, shape)
        }
        s.lined -> this.background(if (level > 1) T.surface1 else T.bg, shape).border(1.dp, T.divider, shape)
        // Classic: flat cards; menus and sheets lift on a soft neutral shadow with a whisper of an edge, so they read
        // as floating above the page instead of a grey block pasted on it
        s == Style.Classic && level > 1 -> this.classicFloat(shape)
        else -> this.background(if (level > 1) T.surface2 else T.surface1, shape)
    }
}

/** Classic's floating surface (menus, popups): a soft neutral shadow, the raised grey and a faint hairline edge. */
fun Modifier.classicFloat(shape: Shape): Modifier = run {
    val shade = Color.Black.copy(alpha = if (T.light) 0.14f else 0.6f)
    this.shadow(if (T.light) 16.dp else 12.dp, shape, ambientColor = shade, spotColor = shade)
        .background(if (T.light) T.bg else T.surface2, shape)
        .border(0.5.dp, if (T.light) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.07f), shape)
}

/** A plain surface: Classic's flat [fallback] fill, or the category's panel (glass, raised, glowing, outlined) elsewhere. */
fun Modifier.themedSurface(shape: Shape, fallback: Color): Modifier = run {
    if (T.style == Style.Classic) this.background(fallback, shape) else this.panel(shape)
}

/**
 * The bottom bar's own surface, always set apart from the page: a floating pill (Glass: frosted; Soft: a tonal
 * pill lit softly from above on a diffuse shadow, a fine edge), a status line (Terminal), a faintly lit strip (Neon), paper (Reading).
 */
fun Modifier.barSurface(shape: Shape): Modifier = run {
    val s = T.style
    val light = T.light
    when {
        s.glassy -> {
            val shade = if (light) lerp(Color.Black, T.accent, 0.4f).copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.7f)
            this.shadow(22.dp, shape, ambientColor = shade, spotColor = shade)
                .background(if (light) Color.White.copy(alpha = 0.90f) else lerp(T.bg, if (s == Style.Aurora) lerp(Color.White, T.accent2, 0.35f) else Color.White, 0.11f).copy(alpha = 0.94f), shape)
                .background(glassSheen(light, 1.4f), shape)
                .border(1.dp, paneRim(strong = true), shape)
        }
        s == Style.Soft -> {
            val shade = softShade(light, T.accent, 1.2f)
            this.shadow(22.dp, shape, ambientColor = shade, spotColor = shade)
                .background(if (light) lerp(Color.White, T.accent, 0.04f) else lerp(T.surface2, T.accent, 0.07f), shape)
                .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (light) 0.5f else 0.04f), Color.Transparent)), shape)
                .border(0.75.dp, softEdge(light, strong = true), shape)
        }
        else -> this.background(T.surface1, shape)
    }
}

/** Soft's diffuse shadow: neutral with a breath of the accent ([a] scales its strength). */
fun softShade(light: Boolean, acc: Color, a: Float = 1f): Color =
    lerp(Color.Black, acc, if (light) 0.35f else 0.18f).copy(alpha = ((if (light) 0.16f else 0.5f) * a).coerceAtMost(1f))

/** Soft's fine edge: a whisper of light on dark grounds, of ink on light ones. */
fun softEdge(light: Boolean, strong: Boolean = false): Color =
    if (light) Color.Black.copy(alpha = if (strong) 0.07f else 0.05f) else Color.White.copy(alpha = if (strong) 0.09f else 0.06f)

/** The theme's corner for cards, menus and sheets. */
val T.shape: RoundedCornerShape get() = RoundedCornerShape(style.radius)
val T.smallShape: RoundedCornerShape get() = RoundedCornerShape(style.small)

/** Background for bottom sheets (glass: frosted but readable). */
val T.sheetColor: Color get() = when {
    style.glassy -> if (light) Color.White.copy(alpha = 0.95f) else lerp(bg, if (style == Style.Aurora) lerp(Color.White, accent2, 0.35f) else Color.White, 0.09f).copy(alpha = 0.97f)
    style == Style.Neon -> lerp(surface1, accent, 0.04f)
    style == Style.Soft -> if (light) lerp(bg, accent, 0.02f) else lerp(surface2, accent, 0.04f)
    else -> surface2
}

// ------------------------------------------------------------------ touch: each category presses differently

/**
 * Press feedback by category: Classic / Reading shrink a touch; Soft springs (a bouncy squish); Minimal dims;
 * Terminal flashes the accent; Neon brightens; Glass shrinks and a glint sweeps across. [strong] for small
 * things (chips) that may squish more.
 */
fun Modifier.pressFx(pressed: Boolean, shape: Shape? = null, strong: Boolean = false): Modifier =
    this then PressFxElement(pressed, shape, strong, T.style, T.light, T.textPrimary, T.accent)

/**
 * [pressFx] as a modifier node: one per card, so it's kept cheap. No composition of its own (the old `composed`
 * version ran four animation states, an effect and two layers on every card each time a row recomposed); the
 * animations run in the node and are read only while placing the layer / drawing, so a press redraws the card
 * without recomposing it.
 */
private data class PressFxElement(
    val pressed: Boolean, val shape: Shape?, val strong: Boolean,
    val style: Style, val light: Boolean, val ink: Color, val accent: Color,
) : androidx.compose.ui.node.ModifierNodeElement<PressFxNode>() {
    override fun create() = PressFxNode(this)
    override fun update(node: PressFxNode) = node.update(this)
}

private class PressFxNode(var e: PressFxElement) : Modifier.Node(),
    androidx.compose.ui.node.LayoutModifierNode, androidx.compose.ui.node.DrawModifierNode {
    private val scale = Animatable(1f)
    private val dim = Animatable(1f)
    private val flash = Animatable(0f)
    private val hl = Animatable(0f)
    private val glint = Animatable(-1f)
    private var outline: androidx.compose.ui.graphics.Outline? = null
    private var outlineFor = Size.Unspecified

    override val shouldAutoInvalidate get() = false

    // a list reusing this card while it was pressed: start at rest
    override fun onAttach() {
        if (scale.value != 1f || dim.value != 1f || flash.value != 0f || hl.value != 0f || glint.value != -1f) coroutineScope.launch {
            scale.snapTo(1f); dim.snapTo(1f); flash.snapTo(0f); hl.snapTo(0f); glint.snapTo(-1f)
        }
    }

    fun update(n: PressFxElement) {
        val was = e.pressed
        val redraw = n.shape != e.shape || n.light != e.light || n.ink != e.ink || n.accent != e.accent
        e = n
        if (n.shape != null && redraw) outlineFor = Size.Unspecified
        if (n.pressed != was && isAttached) animate()
        if (redraw) invalidateDraw()
    }

    private fun animate() {
        val s = e.style; val p = e.pressed; val strong = e.strong
        val target = when {
            !p -> 1f
            s == Style.Soft -> if (strong) 0.95f else 0.975f
            s == Style.Terminal -> if (strong) 0.97f else 0.985f
            s == Style.Minimal || s == Style.Reading -> if (strong) 0.97f else 0.985f
            s.glassy -> if (strong) 0.94f else 0.975f
            s == Style.Classic -> if (strong) 0.96f else 0.985f
            else -> if (strong) 0.95f else 0.97f
        }
        val ease = T.emphasizedDecelerate
        coroutineScope.launch {
            scale.animateTo(target, if (s == Style.Soft) spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium) else spring(stiffness = Spring.StiffnessMediumLow))
        }
        if (s == Style.Minimal || dim.value != 1f) coroutineScope.launch { dim.animateTo(if (p && s == Style.Minimal) 0.72f else 1f, tween(if (p) 80 else 260, easing = ease)) }
        if (s == Style.Terminal || s == Style.Neon || flash.value != 0f) coroutineScope.launch { flash.animateTo(if (p && (s == Style.Terminal || s == Style.Neon)) 1f else 0f, tween(if (p) 30 else 260)) }
        // Classic: a soft neutral highlight that lingers a moment after the finger lifts
        if (s == Style.Classic || hl.value != 0f) coroutineScope.launch { hl.animateTo(if (p && s == Style.Classic) 1f else 0f, tween(if (p) 60 else 320, easing = ease)) }
        // Glass: a diagonal glint that runs once per press
        if (p && s.glassy) coroutineScope.launch { glint.snapTo(-0.4f); glint.animateTo(1.4f, tween(560, easing = ease)) }
    }

    private val layer: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit = {
        val k = scale.value
        scaleX = k; scaleY = k; alpha = dim.value
    }

    override fun androidx.compose.ui.layout.MeasureScope.measure(
        measurable: androidx.compose.ui.layout.Measurable, constraints: androidx.compose.ui.unit.Constraints,
    ): androidx.compose.ui.layout.MeasureResult {
        val p = measurable.measure(constraints)
        return layout(p.width, p.height) { p.placeWithLayer(0, 0, layerBlock = layer) }
    }

    override fun androidx.compose.ui.graphics.drawscope.ContentDrawScope.draw() {
        drawContent()
        val h = hl.value; val f = flash.value; val g = glint.value
        val glinting = g > -0.4f && g < 1.4f
        if (h <= 0f && f <= 0f && !glinting) return
        val shape = e.shape
        val o = if (shape == null) null else {
            if (outlineFor != size) { outline = shape.createOutline(size, layoutDirection, this); outlineFor = size }
            outline
        }
        fun fill(b: Brush, a: Float) { if (o != null) drawOutline(o, b, alpha = a) else drawRect(b, alpha = a) }
        if (h > 0f) fill(androidx.compose.ui.graphics.SolidColor(e.ink), (if (e.light) 0.05f else 0.07f) * h)
        if (f > 0f) fill(androidx.compose.ui.graphics.SolidColor(e.accent), (if (e.style == Style.Terminal) 0.08f else 0.10f) * f)
        if (glinting) {
            val x = size.width * g
            fill(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.15f), Color.Transparent), Offset(x - size.width * 0.3f, 0f), Offset(x + size.width * 0.3f, size.height)), 1f)
        }
    }
}

// ------------------------------------------------------------------ entrance: cards rise in the first time they show

/** Keys that have already animated in (scrolling back doesn't replay it). */
private val entered = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())

/**
 * The first time [key] shows: fades in and rises (Soft overshoots; Terminal snaps in, its title types itself;
 * Neon lights up: a soft ignition, or a tube's flicker with its quirk on). [order] staggers a screenful.
 *
 * A modifier node: it starts when the card is first placed on screen (not when the list composes it ahead of time
 * while scrolling, which used to play the rise off-screen and pop the card in half-done), and a card that has
 * already been seen gets no layer and no animation at all.
 */
fun Modifier.enter(key: String, order: Int = 0): Modifier = this then EnterElement(key, order, T.style)

private data class EnterElement(val key: String, val order: Int, val style: Style) : androidx.compose.ui.node.ModifierNodeElement<EnterNode>() {
    override fun create() = EnterNode(this)
    override fun update(node: EnterNode) = node.update(this)
}

private class EnterNode(var e: EnterElement) : Modifier.Node(),
    androidx.compose.ui.node.LayoutModifierNode, androidx.compose.ui.node.LayoutAwareModifierNode {
    /** 0 → 1 while it enters; state, so the layer updates without recomposing (set at once, so frame 1 is already hidden). */
    private var v by androidx.compose.runtime.mutableFloatStateOf(1f)
    /** Waiting for its first placement to play. */
    private var pending = false
    /** A layer is only placed while the entrance runs. */
    private var live = false
    private var job: kotlinx.coroutines.Job? = null

    override val shouldAutoInvalidate get() = false

    override fun onAttach() = arm()

    // scrolled away mid-entrance: it was seen, so it comes back settled
    override fun onDetach() { job = null; live = false; pending = false; v = 1f }

    fun update(n: EnterElement) {
        val changed = n.key != e.key
        e = n
        // a list reusing this card for another item: that item gets its own entrance (or none)
        if (changed && isAttached) { job?.cancel(); arm(); invalidatePlacement() }
    }

    private fun arm() {
        val first = entered.add(e.key)
        pending = first
        live = first
        v = if (first) 0f else 1f
    }

    override fun onPlaced(coordinates: androidx.compose.ui.layout.LayoutCoordinates) {
        if (!pending) return
        pending = false
        val s = e.style; val order = e.order
        job = coroutineScope.launch {
            delay((order.coerceIn(0, 8) * 45).toLong())
            val ease = T.emphasizedDecelerate
            val spec: androidx.compose.animation.core.AnimationSpec<Float> = when (s) {
                Style.Neon -> if (Quirk.NeonFlicker.on) keyframes { durationMillis = 420; 0.9f at 60; 0.2f at 110; 1f at 170; 0.5f at 230; 1f at 300 }
                    else tween(420, easing = ease)
                Style.Terminal -> tween(220, easing = ease)
                Style.Reading -> tween(460, easing = ease) // ink settling, unhurried
                Style.Soft -> spring(dampingRatio = 0.8f, stiffness = 220f) // a soft settle, barely past
                Style.Classic -> tween(320, easing = ease)
                else -> tween(380, easing = ease)
            }
            androidx.compose.animation.core.animate(0f, 1f, animationSpec = spec) { x, _ -> v = x }
            v = 1f
            // done: drop the layer
            live = false
            this@EnterNode.invalidatePlacement()
        }
    }

    private val layer: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit = {
        val k = v
        val s = e.style
        val rise = when (s) { Style.Neon -> if (Quirk.NeonFlicker.on) 0f else 8f; Style.Terminal -> 6f; Style.Minimal, Style.Reading, Style.Classic -> 10f; Style.Soft -> 12f; else -> 18f }
        alpha = k.coerceIn(0f, 1f)
        translationY = (1f - k) * rise * density
        if (s == Style.Glass || s == Style.Aurora) { val sc = 0.96f + 0.04f * k; scaleX = sc; scaleY = sc }
        else if (s == Style.Soft) { val sc = 0.98f + 0.02f * k; scaleX = sc; scaleY = sc }
    }

    override fun androidx.compose.ui.layout.MeasureScope.measure(
        measurable: androidx.compose.ui.layout.Measurable, constraints: androidx.compose.ui.unit.Constraints,
    ): androidx.compose.ui.layout.MeasureResult {
        val p = measurable.measure(constraints)
        return layout(p.width, p.height) { if (live) p.placeWithLayer(0, 0, layerBlock = layer) else p.place(0, 0) }
    }
}

/** Was [key] already shown (its entrance done)? */
fun seen(key: String) = key in entered

/** Terminal: text that types itself in the first time it shows (about 12 ms a letter, at most ~0.4 s). */
@Composable
fun typed(key: String, text: String): String {
    if (T.style != Style.Terminal || !Quirk.TerminalTyping.on) return text
    val first = remember(key) { entered.add(key) }
    if (!first) return text
    val n = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { n.animateTo(text.length.toFloat(), tween((text.length * 12).coerceAtMost(420))) }
    val k = n.value.toInt()
    return if (k >= text.length) text else text.take(k) + "▍"
}

// ------------------------------------------------------------------ quirks: titles, durations, cursors, progress

/** A slim cursor that breathes rather than blinks hard (Terminal): eases out, rests, eases back in. */
@Composable
fun BlinkCursor(color: Color = T.accent) {
    val on by androidx.compose.animation.core.rememberInfiniteTransition(label = "cursor").animateFloat(
        1f, 0f, androidx.compose.animation.core.infiniteRepeatable(keyframes { durationMillis = 1200; 1f at 0; 1f at 480; 0f at 700; 0f at 980 }), label = "blink",
    )
    Text("▍", color = color.copy(alpha = 0.9f * on), fontFamily = Fonts.mono)
}

/** Terminal's prompt glyph before headings and in search. */
const val PROMPT = "❯"

/** `~/home`: the path dimmed, the name in the text colour (Terminal page titles). */
fun termPath(name: String, dim: Color, ink: Color): androidx.compose.ui.text.AnnotatedString = androidx.compose.ui.text.buildAnnotatedString {
    pushStyle(androidx.compose.ui.text.SpanStyle(color = dim)); append("~/"); pop()
    pushStyle(androidx.compose.ui.text.SpanStyle(color = ink)); append(name.lowercase().replace(' ', '_')); pop()
}

/** `❯ section`: the prompt in the accent, the words in the text colour (Terminal headings). */
fun termPrompt(text: String, acc: Color, ink: Color): androidx.compose.ui.text.AnnotatedString = androidx.compose.ui.text.buildAnnotatedString {
    pushStyle(androidx.compose.ui.text.SpanStyle(color = acc)); append("$PROMPT "); pop()
    pushStyle(androidx.compose.ui.text.SpanStyle(color = ink)); append(text); pop()
}

/** The headline face of the current look: the style's own title font in Daybook, Space Grotesk in Beast (mono stays for Terminal). */
@Composable
fun themeHeadlineFamily(): androidx.compose.ui.text.font.FontFamily =
    if (LocalAppMode.current == AppMode.Beast && T.style != Style.Terminal) Grotesk else Fonts.titles(T.style)

/** A screen's title the theme's way: Terminal lower-case with a cursor; Neon crisp white in a soft halo (lighting up); else as given. */
@Composable
fun ThemedTitle(title: String, rawStyle: TextStyle, modifier: Modifier = Modifier) {
    // A style with no colour used to fall through to LocalContentColor (black outside a Surface): invisible on dark themes.
    // No family on the style: use the theme's headline face (never a pinned one, so Beast and font overrides still win).
    val base = if (rawStyle.color == androidx.compose.ui.graphics.Color.Unspecified && rawStyle.brush == null) rawStyle.copy(color = T.textPrimary) else rawStyle
    val style = if (base.fontFamily == null) base.copy(fontFamily = themeHeadlineFamily()) else base
    when (T.style) {
        Style.Terminal -> Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            Text(termPath(title, T.textSecondary, T.textPrimary), style = style.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp), maxLines = 1)
            if (Quirk.TerminalCursor.on) BlinkCursor()
        }
        Style.Neon -> {
            val a = remember(title) { Animatable(0f) }
            LaunchedEffect(title) { neonIgnite(a) }
            Text(
                title, modifier.graphicsLayer { alpha = a.value.coerceIn(0f, 1f) }, maxLines = 1,
                style = style.copy(color = T.textPrimary, shadow = neonGlow(0.5f + 0.2f * a.value, 16f), fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp),
            )
        }
        Style.Reading -> Text(title, modifier, style = style.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp), maxLines = 1)
        Style.Glass -> Text(title, modifier, style = style.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp), maxLines = 1)
        Style.Classic -> Text(title, modifier, style = style.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp), maxLines = 1)
        Style.Minimal -> Text(title, modifier, style = style.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp), maxLines = 1)
        Style.Aurora -> Text(title, modifier, style = style.copy(brush = auroraInk(), fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp), maxLines = 1)
        // Soft: Inter SemiBold, tight, with a small tonal dot after it (the accent shading into its second colour)
        Style.Soft -> Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f, fill = false), style = style.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp), maxLines = 1)
            Box(Modifier.padding(start = 5.dp, top = 6.dp).size(6.dp).background(Brush.linearGradient(listOf(T.accent, T.accent2)), androidx.compose.foundation.shape.CircleShape))
        }
        else -> Text(title, modifier, style = style, maxLines = 1)
    }
}

/**
 * A section heading ("Continue watching", Settings groups): Terminal `> section`; Reading a serif headline with a
 * hairline running out; Neon a lit tube mark before it; Minimal small grey caps; others as given in [color].
 */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, color: Color = T.textPrimary, size: Float = 16f) {
    val fam = themeHeadlineFamily()
    when (T.style) {
        Style.Terminal -> Text(termPrompt(text.lowercase(), T.accent, color), modifier, fontSize = (size - 2).sp, fontFamily = fam, fontWeight = FontWeight.Medium, letterSpacing = (-0.2).sp)
        // Reading: a serif headline with a fine rule running out to the edge, like a magazine's section break
        Style.Reading -> Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f, fill = false), color = color, fontSize = (size + 2).sp, letterSpacing = (-0.2).sp, fontWeight = FontWeight.SemiBold, fontFamily = fam, maxLines = 1)
            Box(Modifier.padding(start = 14.dp).weight(1f).height(0.75.dp).background(T.divider))
        }
        // Neon: a short lit tube before the heading (a sign's marker), the words in clean white
        Style.Neon -> Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            NeonMark(Modifier.padding(end = 10.dp), height = (size - 1).dp)
            Text(text, color = color, fontFamily = fam, fontSize = size.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp, maxLines = 1)
        }
        // Minimal: a small spaced-caps kicker, the way an editorial page labels its sections
        Style.Minimal -> Text(text.uppercase(), modifier, color = T.textSecondary, fontSize = (size - 5).sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.SemiBold)
        Style.Glass -> Text(text, modifier, color = color, fontFamily = fam, fontSize = (size + 1).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.25).sp)
        // Classic: shelf headings a size up in Inter with tight tracking; small group labels stay small
        Style.Classic -> Text(text, modifier, color = color, fontFamily = fam, fontSize = (if (size >= 15f) size + 2 else size).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (if (size >= 15f) -0.4 else 0.0).sp)
        Style.Aurora -> Text(text, modifier, style = TextStyle(brush = auroraInk(color), fontFamily = fam, fontSize = (size + 1).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp))
        // Soft: a slim tonal capsule before the heading, the words SemiBold and a touch tighter (small group labels stay plain)
        Style.Soft -> if (size >= 15f) Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.padding(end = 9.dp).size(3.dp, (size - 2).dp).background(Brush.verticalGradient(listOf(T.accent, T.accent2)), androidx.compose.foundation.shape.CircleShape))
            Text(text, color = color, fontFamily = fam, fontSize = (size + 1).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp, maxLines = 1)
        } else Text(text, modifier, color = color, fontSize = size.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp)
        else -> Text(text, modifier, color = color, fontFamily = fam, fontSize = size.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** A ring around channel avatars: Soft a fine tonal ring, Neon a fine lit ring, Glass bright edge, Reading a fine accent hairline; none for Classic / Minimal / Terminal. */
fun Modifier.avatarRing(): Modifier = run {
    val c = androidx.compose.foundation.shape.CircleShape
    when {
        T.style == Style.Soft -> this.border(1.25.dp, Brush.linearGradient(listOf(T.accent.copy(alpha = 0.75f), T.accent2.copy(alpha = 0.55f))), c).padding(2.5.dp)
        T.style == Style.Neon -> this.shadow(6.dp, c, ambientColor = T.halo, spotColor = T.halo).border(1.dp, neonTube(0.85f), c).padding(2.dp)
        T.style.glassy -> this.border(1.dp, paneRim(strong = true), c).padding(2.dp)
        T.style == Style.Reading -> this.border(0.75.dp, T.accent.copy(alpha = 0.45f), c).padding(2.dp)
        else -> this
    }
}

/** Under a page's title: Reading an accent lead-in on a hairline, Minimal a hairline, Neon a lit tube fading into a hairline; others nothing. */
@Composable
fun TitleRule() {
    when (T.style) {
        // a fine ink hairline led in by a short accent rule (the old double rule read like a newspaper)
        Style.Reading -> Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(28.dp).height(2.dp).background(T.accent))
            Box(Modifier.weight(1f).height(0.75.dp).background(T.textPrimary.copy(alpha = 0.18f)))
        }
        Style.Minimal -> Box(Modifier.fillMaxWidth().height(0.5.dp).background(T.divider))
        // a short lit tube that fades into a fine hairline across the page
        Style.Neon -> Box(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).drawBehind {
                drawRect(T.divider.copy(alpha = 0.6f), Offset(0f, size.height / 2 - 0.25.dp.toPx()), Size(size.width, 0.5.dp.toPx()))
                drawRect(Brush.horizontalGradient(listOf(T.accent, T.accent2.copy(alpha = 0.5f), Color.Transparent), 0f, 96.dp.toPx()), Offset.Zero, Size(96.dp.toPx(), size.height))
            },
        )
        // a hairline that starts in the prompt colour and fades out, like a pane's top edge
        Style.Terminal -> Box(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(0.75.dp)
                .background(Brush.horizontalGradient(listOf(T.accent.copy(alpha = 0.45f), T.divider, Color.Transparent))),
        )
        else -> {}
    }
}

/** A bottom-bar label (Terminal: lower case, like a command). */
fun themedTab(label: String) = if (T.style == Style.Terminal) label.lowercase() else label

/**
 * Draws the watched part of a progress bar the theme's way: gradient (Glass, Aurora, Soft), blocks (Terminal),
 * glowing (Neon), or flat.
 */
fun DrawScope.drawWatched(width: Float, accent: Color, accent2: Color, style: Style) {
    if (width <= 0f) return
    val h = size.height
    when {
        // Terminal: a clean bar ending in a brighter cursor block
        style == Style.Terminal -> {
            drawRect(accent, Offset.Zero, Size(width, h))
            val head = minOf(3.dp.toPx(), width)
            drawRect(lerp(accent, Color.White, 0.45f), Offset(width - head, 0f), Size(head, h))
        }
        style.glassy || style == Style.Soft || style == Style.Classic -> drawRect(Brush.horizontalGradient(listOf(accent, accent2), 0f, maxOf(width, 1f)), Offset.Zero, Size(width, h))
        // a lit tube: the colours with a faint white-hot core
        style == Style.Neon -> {
            drawRect(Brush.horizontalGradient(listOf(accent, accent2), 0f, maxOf(width, 1f)), Offset.Zero, Size(width, h))
            drawRect(Color.White.copy(alpha = 0.3f), Offset(0f, h * 0.38f), Size(width, h * 0.24f))
        }
        else -> drawRect(accent, Offset.Zero, Size(width, h))
    }
}

/** Skeleton shimmer: a soft highlight that sweeps across while loading. */
fun Modifier.shimmer(): Modifier = composed {
    val x by androidx.compose.animation.core.rememberInfiniteTransition(label = "shimmer").animateFloat(
        -1f, 2f, androidx.compose.animation.core.infiniteRepeatable(tween(1300, easing = androidx.compose.animation.core.LinearEasing)), label = "sweep",
    )
    val hi = T.textPrimary.copy(alpha = if (T.light) 0.10f else 0.07f)
    drawWithContent {
        drawContent()
        val cx = size.width * x
        drawRect(Brush.linearGradient(listOf(Color.Transparent, hi, Color.Transparent), Offset(cx - size.width * 0.35f, 0f), Offset(cx + size.width * 0.35f, size.height * 0.3f)))
    }
}

/** Neon: a slow, gentle breath (0..1) for what's playing now (a sign humming, not strobing). */
@Composable
fun neonPulse(on: Boolean): Float {
    if (!on || T.style != Style.Neon) return 0f
    if (!Quirk.NeonPulse.on) return 0.5f
    val v by androidx.compose.animation.core.rememberInfiniteTransition(label = "pulse").animateFloat(
        0.35f, 0.85f, androidx.compose.animation.core.infiniteRepeatable(tween(2200, easing = androidx.compose.animation.core.FastOutSlowInEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "p",
    )
    return v
}

// ------------------------------------------------------------------ Neon: a cocktail-bar sign, not an arcade

/** Neon's coloured halo for glows: the accent at a soft strength (full-strength coloured shadows read cheap). */
val T.halo: Color get() = accent.copy(alpha = if (light) 0.24f else 0.38f)

/** A fine neon tube's colours (accent into the second), at [alpha]: for rims, frames and edges. */
fun neonTube(alpha: Float = 1f): Brush = Brush.linearGradient(listOf(T.accent.copy(alpha = alpha), T.accent2.copy(alpha = alpha)))

/** A soft text halo in the accent ([strength] 0..1): enough to read as lit, never a smear. */
fun neonGlow(strength: Float = 0.6f, blur: Float = 14f) = androidx.compose.ui.graphics.Shadow(T.accent.copy(alpha = strength.coerceIn(0f, 1f)), Offset.Zero, blur)

/** Neon titles lighting up: a calm ignition (a quick rise, then the last bit settles), or a tube's stutter with Flicker on. */
suspend fun neonIgnite(a: Animatable<Float, *>) {
    if (Quirk.NeonFlicker.on) a.animateTo(1f, keyframes { durationMillis = 600; 0.8f at 50; 0.1f at 100; 0.9f at 180; 0.3f at 240; 1f at 330; 0.7f at 420; 1f at 480 })
    else a.animateTo(1f, keyframes { durationMillis = 520; 0.75f at 160; 0.9f at 300 })
}

/** Neon's picked-tab capsule: smoked glass a touch lit by the accent, edged by a fine tube, on a soft halo. */
fun Modifier.neonCapsule(shape: Shape): Modifier = run {
    this.shadow(8.dp, shape, ambientColor = T.halo, spotColor = T.halo)
        .background(lerp(T.surface1, T.accent, 0.12f), shape)
        .border(0.75.dp, neonTube(0.55f), shape)
}

/** A short vertical lit tube (accent into the second, with a soft glow): Neon's marker before headings. */
@Composable
fun NeonMark(modifier: Modifier = Modifier, height: Dp = 14.dp) {
    val acc = T.accent; val acc2 = T.accent2
    Box(
        modifier.size(3.dp, height).drawBehind {
            val r = CornerRadius(size.width / 2)
            drawRoundRect(acc.copy(alpha = 0.22f), Offset(-size.width, -size.width), Size(size.width * 3, size.height + size.width * 2), CornerRadius(size.width * 1.5f))
            drawRoundRect(Brush.verticalGradient(listOf(acc, acc2)), cornerRadius = r)
        },
    )
}
