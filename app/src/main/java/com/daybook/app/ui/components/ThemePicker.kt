package com.daybook.app.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daybook.app.ui.theme.AppMode
import com.daybook.app.ui.theme.BEAST_FEATURED_IDS
import com.daybook.app.ui.theme.Fonts
import com.daybook.app.ui.theme.Palette
import com.daybook.app.ui.theme.SYSTEM_THEME_ID
import com.daybook.app.ui.theme.Style
import com.daybook.app.ui.theme.T
import com.daybook.app.ui.theme.THEMES
import com.daybook.app.ui.theme.auroraRim
import com.daybook.app.ui.theme.auroraSky
import com.daybook.app.ui.theme.glassLight
import com.daybook.app.ui.theme.glassRim
import com.daybook.app.ui.theme.glassSheen
import com.daybook.app.ui.theme.onColor
import com.daybook.app.ui.theme.softEdge
import com.daybook.app.ui.theme.softShade
import com.daybook.app.ui.theme.termPath
import com.daybook.app.ui.theme.themeOf

/**
 * The theme picker: a live preview of the theme, a "System" card, the categories (styles) as chips with their
 * blurb, and a carousel of that category's palettes. A palette carries its own style, so picking one sets both.
 * Taps call [onSelectTheme] straight away; the caller persists.
 *
 * [selected] is a palette id, [SYSTEM_THEME_ID], or null (the one-time sheet before the user has chosen anything).
 * [mode] is the app mode being edited: [AppMode.Beast] adds a leading "Vibrant" tab with Beast's featured palettes
 * and starts on it. [showHeader] / [showPreview] / [showSystemCard] let a host screen (ThemeSettingsScreen) draw
 * those parts itself.
 */
@Composable
fun ThemePicker(
    selected: String?,
    onSelectTheme: (String) -> Unit,
    modifier: Modifier = Modifier,
    mode: AppMode = AppMode.Daybook,
    showHeader: Boolean = true,
    showPreview: Boolean = true,
    showSystemCard: Boolean = true
) {
    val previewing: Palette = when (selected) {
        null -> T.palette
        SYSTEM_THEME_ID -> T.palette
        else -> themeOf(selected)
    }
    val beast = mode == AppMode.Beast
    // null = Beast's "Vibrant" tab (featured palettes); otherwise a style category.
    var cat by remember(mode) {
        mutableStateOf<Style?>(if (beast) null else previewing.style)
    }
    Column(modifier.fillMaxWidth().animateContentSize(tween(T.sheet, easing = T.easing))) {
        if (showHeader) Row(Modifier.padding(start = 4.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Theme", color = T.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    (if (selected == SYSTEM_THEME_ID) "System (${previewing.label})" else previewing.label) + " · " + previewing.style.label,
                    color = T.textSecondary, fontSize = 12.sp
                )
            }
            Box(Modifier.size(22.dp).clip(CircleShape).background(Brush.linearGradient(listOf(previewing.accent, previewing.accent2))))
        }
        if (showPreview) {
            ThemeLivePreview(previewing)
            Text("Live preview of the app in this theme", color = T.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
            Spacer(Modifier.height(14.dp))
        }
        if (showSystemCard) SystemCard(on = selected == SYSTEM_THEME_ID) { onSelectTheme(SYSTEM_THEME_ID) }

        Text(if (beast) "Style" else "Categories", color = T.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, top = 22.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (beast) item(key = "vibrant") { CategoryChip("Vibrant", cat == null) { cat = null } }
            items(Style.entries.toList()) { s -> CategoryChip(s.label, s == cat) { cat = s } }
        }
        Crossfade(cat, animationSpec = tween(T.standard), label = "caption") {
            Column(Modifier.padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 12.dp)) {
                Text(it?.blurb ?: "High-energy colours picked for Beast Mode, in dark and light", color = T.textSecondary, fontSize = 13.sp)
                if (it != null) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Aa", color = T.accent, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, fontFamily = Fonts.titles(it))
                    Text("  " + Fonts.name(it), color = T.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        Crossfade(cat, animationSpec = tween(T.sheet), label = "carousel") { s ->
            if (s == null) {
                val all = BEAST_FEATURED_IDS.map { themeOf(it) }
                Column {
                    for ((title, list) in listOf("Dark" to all.filter { !it.light }, "Day" to all.filter { it.light })) {
                        Text(title, color = T.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
                        PaletteRow(list, selected, onSelectTheme)
                    }
                }
            } else {
                val list = THEMES.filter { it.style == s && (!it.dynamic || android.os.Build.VERSION.SDK_INT >= 31) }
                PaletteRow(list, selected, onSelectTheme)
            }
        }
    }
}

@Composable
private fun PaletteRow(list: List<Palette>, selected: String?, onSelectTheme: (String) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(top = 8.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(list, key = { it.id }) { p -> SwatchCard(p, selected == p.id) { onSelectTheme(p.id) } }
    }
}

@Composable
private fun CategoryChip(label: String, on: Boolean, pick: () -> Unit) {
    val bg by animateColorAsState(if (on) T.selectedBg else T.surface2, tween(T.standard), label = "chipbg")
    val fg by animateColorAsState(if (on) T.selectedFg else T.textPrimary, tween(T.standard), label = "chipfg")
    Box(Modifier.heightIn(min = 48.dp).selectable(on, role = Role.Tab, onClick = pick), contentAlignment = Alignment.Center) {
        Row(Modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(bg).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = fg, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

/** A framed mini-app preview in palette [p] (independent of the theme currently on screen). */
@Composable
fun ThemeLivePreview(p: Palette, modifier: Modifier = Modifier, mode: AppMode = AppMode.Daybook) {
    val sh = RoundedCornerShape(20.dp)
    Box(modifier.fillMaxWidth().clip(sh).border(1.dp, T.divider, sh)) {
        // Palette and mode change cross-fade as one: no flash of the old mock in the new colours.
        Crossfade(p to mode, animationSpec = tween(T.sheet), label = "preview") { (pal, m) ->
            if (m == AppMode.Beast) BeastPreviewMock(pal) else PreviewMock(pal)
        }
    }
}

/** System: follows the phone's dark mode (Black or Light). Prominent, full width. */
@Composable
private fun SystemCard(on: Boolean, pick: () -> Unit) {
    val sh = RoundedCornerShape(16.dp)
    val ring by animateColorAsState(if (on) T.accent else T.divider, tween(T.standard), label = "sysring")
    val dark = themeOf("black"); val light = themeOf("light")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).clip(sh).background(if (on) lerp(T.surface1, T.accent, 0.08f) else T.surface1)
            .border(if (on) 2.dp else 1.dp, ring, sh).selectable(on, role = Role.RadioButton, onClick = pick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.size(width = 52.dp, height = 44.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, T.divider, RoundedCornerShape(10.dp))) {
            Box(Modifier.weight(1f).fillMaxHeight().background(dark.bg), contentAlignment = Alignment.Center) { Box(Modifier.size(10.dp).clip(CircleShape).background(dark.accent)) }
            Box(Modifier.weight(1f).fillMaxHeight().background(light.bg), contentAlignment = Alignment.Center) { Box(Modifier.size(10.dp).clip(CircleShape).background(light.accent)) }
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text("System", color = T.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text("Black or Light, following your phone's dark mode", color = T.textSecondary, fontSize = 13.sp)
        }
        if (on) Box(Modifier.size(24.dp).clip(CircleShape).background(T.accent), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = T.onAccent)
        }
    }
}

/** A big theme card: a mini scene in the theme's colours (background, card, accent, text), its name and a tick. */
@Composable
private fun SwatchCard(p: Palette, on: Boolean, pick: () -> Unit) {
    val sh = RoundedCornerShape(18.dp)
    val scale by animateFloatAsState(if (on) 1.04f else 1f, spring(dampingRatio = 0.6f, stiffness = 400f), label = "swscale")
    val ring by animateColorAsState(if (on) T.accent else T.divider, tween(T.standard), label = "swring")
    val ringW by animateDpAsState(if (on) 2.dp else 1.dp, tween(T.standard), label = "swringw")
    val tickScale by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 500f), label = "swtick")
    val acc = if (p.dynamic) T.accent else p.accent
    Column(
        Modifier.width(148.dp).graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(sh).background(if (on) lerp(T.surface1, T.accent, 0.08f) else T.surface1).border(ringW, ring, sh)
            .selectable(on, role = Role.RadioButton, onClick = pick).padding(8.dp),
    ) {
        val inner = RoundedCornerShape(12.dp)
        Box(Modifier.fillMaxWidth().height(96.dp).clip(inner).themeGround(p)) {
            Text("Aa", Modifier.padding(start = 10.dp, top = 4.dp), color = p.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, fontFamily = Fonts.titles(p.style), maxLines = 1)
            Box(Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 10.dp).size(10.dp).clip(CircleShape).background(acc))
            Row(
                Modifier.align(Alignment.BottomCenter).padding(8.dp).fillMaxWidth().height(44.dp)
                    .clip(RoundedCornerShape(minOf(p.style.radius, 10.dp))).background(p.surface2).padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(width = 30.dp, height = 30.dp).clip(RoundedCornerShape(5.dp)).background(Brush.linearGradient(listOf(acc, p.accent2))))
                Column(Modifier.padding(start = 8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(width = 44.dp, height = 5.dp).clip(CircleShape).background(p.textPrimary))
                    Box(Modifier.size(width = 30.dp, height = 4.dp).clip(CircleShape).background(p.textSecondary))
                }
            }
        }
        Row(Modifier.padding(start = 4.dp, end = 2.dp, top = 8.dp, bottom = 2.dp).heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(p.label, color = T.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = Fonts.titles(p.style), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(Fonts.name(p.style), color = T.textSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (c in listOf(p.bg, p.surface2, acc, p.textPrimary)) Box(Modifier.size(10.dp).clip(CircleShape).background(c).border(1.dp, T.divider, CircleShape))
                }
            }
            Box(Modifier.size(22.dp).graphicsLayer { scaleX = tickScale; scaleY = tickScale; alpha = tickScale.coerceIn(0f, 1f) }.clip(CircleShape).background(T.accent), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Check, null, Modifier.size(15.dp), tint = T.onAccent)
            }
        }
    }
}

private fun Modifier.themeGround(p: Palette): Modifier = when (p.style) {
    Style.Glass -> drawBehind { glassLight(p.bg, p.accent, p.accent2, p.glow3, p.light) }
    Style.Aurora -> drawBehind { auroraSky(p.bg, p.accent, p.accent2, p.glow3, p.light) }
    else -> background(p.bg)
}

private fun previewCardMod(p: Palette, shape: RoundedCornerShape): Modifier {
    val st = p.style
    val acc = p.accent
    return when {
        st.glassy -> Modifier.background(if (p.light) Color.White.copy(alpha = 0.62f) else lerp(p.bg, if (st == Style.Aurora) lerp(Color.White, p.accent2, 0.35f) else Color.White, 0.06f).copy(alpha = 0.74f), shape)
            .background(glassSheen(p.light), shape)
            .border(1.dp, if (st == Style.Aurora) auroraRim(p.light, acc, p.accent2, strong = true) else glassRim(p.light, p.textPrimary, strong = true), shape)
        st == Style.Reading -> Modifier.background(p.surface1, shape).border(0.75.dp, p.divider, shape)
        st == Style.Soft -> Modifier.shadow(3.dp, shape, ambientColor = softShade(p.light, acc, 0.6f), spotColor = softShade(p.light, acc, 0.6f)).background(lerp(p.surface1, acc, if (p.light) 0.03f else 0.05f), shape).border(0.75.dp, softEdge(p.light), shape)
        st == Style.Neon -> Modifier.background(lerp(p.surface1, acc, 0.025f), shape)
            .border(0.75.dp, Brush.linearGradient(listOf(acc.copy(alpha = 0.3f), p.accent2.copy(alpha = 0.3f))), shape)
        st.lined -> Modifier.border(if (st == Style.Terminal) 0.75.dp else 1.dp, p.divider, shape)
        else -> Modifier.background(p.surface1, shape)
    }
}

/** A small mock of Daybook (Today) in the theme [p]: top bar, habit cards with progress, and the bottom bar. */
@Composable
private fun PreviewMock(p: Palette) {
    val st = p.style
    val acc = p.accent
    val cs = RoundedCornerShape(minOf(st.radius, 16.dp))
    val title = Fonts.titles(st)
    androidx.compose.material3.ProvideTextStyle(androidx.compose.ui.text.TextStyle(fontFamily = Fonts.ui(st))) {
    Column(Modifier.fillMaxWidth().themeGround(p).padding(12.dp)) {
        Row(Modifier.height(32.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (st == Style.Terminal) termPath("today", p.textSecondary, p.textPrimary) else androidx.compose.ui.text.AnnotatedString("Today"),
                Modifier.weight(1f), color = p.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = title
            )
            Icon(Icons.Filled.Settings, null, Modifier.size(20.dp), tint = p.textPrimary)
        }
        for (i in 0..1) {
            Row(
                Modifier.padding(top = 8.dp).fillMaxWidth().then(previewCardMod(p, cs)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(22.dp).clip(CircleShape).background(if (i == 0) acc else Color.Transparent).border(1.5.dp, if (i == 0) acc else p.textSecondary, CircleShape), contentAlignment = Alignment.Center) {
                    if (i == 0) Icon(Icons.Filled.Check, null, Modifier.size(14.dp), tint = onColor(acc))
                }
                Column(Modifier.padding(start = 10.dp).weight(1f)) {
                    Text(if (i == 0) "Morning stretch" else "Drink water", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (i == 0) "7:30 AM · done" else "All day · 3 of 8", color = p.textSecondary, fontSize = 11.sp, maxLines = 1)
                }
            }
        }
        Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(5.dp).clip(CircleShape).background(p.surface3)) {
            Box(Modifier.fillMaxWidth(0.6f).fillMaxHeight().background(Brush.horizontalGradient(listOf(acc, p.accent2))))
        }
        val barShape = RoundedCornerShape(if (st.floatingBar) 22.dp else 0.dp)
        val barMod = if (st.floatingBar) Modifier.shadow(6.dp, barShape, ambientColor = acc, spotColor = acc).background(lerp(p.surface2, acc, 0.10f), barShape)
            .border(1.dp, acc.copy(alpha = 0.3f), barShape) else Modifier.background(p.surface1, barShape)
        Row(Modifier.padding(top = 12.dp).fillMaxWidth().height(44.dp).then(barMod), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            listOf(Icons.Filled.Home, Icons.Filled.Star, Icons.Filled.Settings).forEachIndexed { i, ic ->
                Icon(ic, null, Modifier.size(22.dp), tint = if (i == 0) acc else p.textSecondary)
            }
        }
    }
    }
}


/** A small mock of Beast Mode (a workout) in palette [p]: hero with the accent gradient, stat tiles and a set row. */
@Composable
private fun BeastPreviewMock(p: Palette) {
    val st = p.style
    val acc = p.accent
    val cs = RoundedCornerShape(minOf(st.radius, 16.dp))
    val hero = Brush.linearGradient(listOf(acc, p.accent2))
    val ink = onColor(acc)
    // Beast's own pairing: Space Grotesk headlines over Inter (Terminal keeps mono).
    val head = if (st == Style.Terminal) Fonts.mono else Fonts.beastTitles
    val bodyF = if (st == Style.Terminal) Fonts.mono else Fonts.inter
    androidx.compose.material3.ProvideTextStyle(androidx.compose.ui.text.TextStyle(fontFamily = bodyF)) {
    Column(Modifier.fillMaxWidth().themeGround(p).padding(12.dp)) {
        Row(Modifier.height(32.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Push day", Modifier.weight(1f), color = p.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = head)
            Icon(Icons.Filled.Star, null, Modifier.size(20.dp), tint = acc)
        }
        Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(64.dp).clip(cs).background(hero).padding(12.dp)) {
            Column(Modifier.align(Alignment.CenterStart)) {
                Text("START WORKOUT", color = ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, fontFamily = head)
                Text("6 exercises · 45 min", color = ink.copy(alpha = 0.8f), fontSize = 11.sp)
            }
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((v, l) in listOf("12.4k" to "VOLUME", "5" to "STREAK", "3" to "PRs")) {
                Column(Modifier.weight(1f).then(previewCardMod(p, cs)).padding(8.dp)) {
                    Text(v, color = acc, fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFamily = head)
                    Text(l, color = p.textSecondary, fontSize = 9.sp, letterSpacing = 0.8.sp, maxLines = 1)
                }
            }
        }
        Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(5.dp).clip(CircleShape).background(p.surface3)) {
            Box(Modifier.fillMaxWidth(0.7f).fillMaxHeight().background(hero))
        }
    }
    }
}
