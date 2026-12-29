package com.daybook.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch

/**
 * Reusable drag-to-reorder (R / DragReorder). Works for [androidx.compose.foundation.lazy.LazyColumn]
 * AND plain vertical `Column` lists. Items must have stable, unique keys.
 *
 * LazyColumn usage:
 * ```
 * val listState = rememberLazyListState()
 * val drag = rememberDragReorder(keys = items.map { it.id }, listState = listState) { from, to -> vm.move(from, to) }
 * LazyColumn(state = listState) {
 *     itemsIndexed(items, key = { _, it -> it.id }) { _, item ->
 *         Row(Modifier.dragItem(drag, item.id)) {          // before background/padding
 *             DragHandle(drag, item.id)                     // grip; immediate drag
 *             ...
 *         }
 *     }
 * }
 * ```
 * Column usage: same, without `listState`; call `Modifier.dragItem(drag, key)` on each row inside the Column
 * (rows animate to their new slot; not for very long lists, use LazyColumn for those).
 *
 * - `onMove(from, to)` fires on every index crossing (list indices at call time); apply it to your list
 *   immediately (the list order must change before the next drag event). Same semantics as `moveInList`.
 * - Handle options: `DragHandle(state, key)` (grip icon, drag starts on touch), or
 *   `Modifier.dragHandle(state, key, longPress = true)` on any element/whole row (drag starts after long-press).
 * - Dragged item is lifted (scale, alpha, z-index); other items slide (animated, off under reduced motion).
 * - Haptic tick on start and on each swap. Edge auto-scroll in LazyColumn mode.
 * - `state.isDragging`, `state.draggedKey` for styling (e.g. elevate the dragged card).
 */
@Stable
class DragReorderState<K : Any> internal constructor(
    private val listState: LazyListState?,
    private val keysProvider: () -> List<K>,
    private val onMoveProvider: () -> ((Int, Int) -> Unit),
    private val haptics: () -> HapticFeedback?,
) {
    var draggedKey: K? by mutableStateOf<K?>(null)
        private set
    val isDragging: Boolean get() = draggedKey != null

    /** Pixel offset of the dragged item from its layout slot. */
    val dragOffset: Float get() = offsetState.floatValue
    private val offsetState = mutableFloatStateOf(0f)

    private val tops = HashMap<K, Float>()
    private val sizes = HashMap<K, Float>()
    private var awaitingTop = Float.NaN

    internal fun report(key: K, top: Float, height: Float) { tops[key] = top; sizes[key] = height }
    internal fun forget(key: K) { tops.remove(key); sizes.remove(key) }

    private fun topOf(key: K): Float? =
        listState?.layoutInfo?.visibleItemsInfo?.firstOrNull { it.key == key }?.offset?.toFloat() ?: if (listState == null) tops[key] else null

    private fun sizeOf(key: K): Float? =
        listState?.layoutInfo?.visibleItemsInfo?.firstOrNull { it.key == key }?.size?.toFloat() ?: if (listState == null) sizes[key] else null

    internal fun begin(key: K) {
        draggedKey = key
        offsetState.floatValue = 0f
        awaitingTop = Float.NaN
        haptics()?.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    internal fun endIfDragging(key: K) { if (draggedKey == key) end() }

    internal fun end() {
        draggedKey = null
        offsetState.floatValue = 0f
        awaitingTop = Float.NaN
    }

    internal fun drag(dy: Float) {
        if (draggedKey == null) return
        offsetState.floatValue += dy
        settle()
    }

    /** Swap the dragged item past whichever neighbour its centre now sits in. */
    private fun settle() {
        val k = draggedKey ?: return
        val keys = keysProvider()
        val from = keys.indexOf(k)
        if (from < 0) return
        val myTop = topOf(k) ?: return
        val mySize = sizeOf(k) ?: return
        if (!awaitingTop.isNaN()) {
            // wait until layout reflects the previous swap (position changed)
            if (myTop == awaitingTop) return
            awaitingTop = Float.NaN
        }
        val center = myTop + mySize / 2f + offsetState.floatValue
        var target: K? = null
        var tTop = 0f
        var tSize = 0f
        for (other in keys) {
            if (other == k) continue
            val t = topOf(other) ?: continue
            val s = sizeOf(other) ?: continue
            if (center >= t && center <= t + s) { target = other; tTop = t; tSize = s; break }
        }
        val tk = target ?: return
        val to = keys.indexOf(tk)
        val newTop = if (to > from) tTop + tSize - mySize else tTop
        offsetState.floatValue += myTop - newTop
        awaitingTop = myTop
        haptics()?.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onMoveProvider()(from, to)
    }

    /** Per-frame edge auto-scroll (keeps going while the finger is held still). Called from a frame loop. */
    internal suspend fun autoScrollTick() {
        val k = draggedKey ?: return
        val ls = listState ?: return
        val info = ls.layoutInfo
        val top = topOf(k) ?: return
        val size = sizeOf(k) ?: return
        // Focus point: item centre, but for tall cards stay near the top (where the grip is) so a
        // card taller than the screen does not scroll forever.
        val focus = top + offsetState.floatValue + minOf(size / 2f, 90f)
        val edge = 120f
        val maxStep = 28f
        val startZone = info.viewportStartOffset + edge
        val endZone = info.viewportEndOffset - edge
        val delta = when {
            focus < startZone -> -maxStep * ((startZone - focus) / edge).coerceIn(0.15f, 1f)
            focus > endZone -> maxStep * ((focus - endZone) / edge).coerceIn(0.15f, 1f)
            else -> 0f
        }
        if (delta != 0f) {
            val consumed = ls.scrollBy(delta)
            offsetState.floatValue += consumed
            settle()
        }
    }
}

/** Remember a [DragReorderState]. [keys] must be the current key order; [onMove] is `(from, to)`. */
@Composable
fun <K : Any> rememberDragReorder(
    keys: List<K>,
    listState: LazyListState? = null,
    onMove: (from: Int, to: Int) -> Unit,
): DragReorderState<K> {
    val keysNow by rememberUpdatedState(keys)
    val moveNow by rememberUpdatedState(onMove)
    val haptic = LocalHapticFeedback.current
    val state = remember(listState) {
        DragReorderState(listState, { keysNow }, { moveNow }, { haptic })
    }
    if (listState != null) {
        LaunchedEffect(state.isDragging) {
            if (state.isDragging) {
                while (true) {
                    withFrameNanos { }
                    state.autoScrollTick()
                }
            }
        }
    }
    return state
}

/**
 * Apply to each row (outermost modifier). Lifts the dragged row; in Column mode also animates the
 * other rows to their new slots. In LazyColumn mode combine with `Modifier.animateItem()` for slide animation.
 */
fun <K : Any> Modifier.dragItem(state: DragReorderState<K>, key: K): Modifier = composed {
    val reduce = rememberReducedMotion()
    val scope = rememberCoroutineScope()
    val slide = remember { Animatable(0f) }
    var lastTop by remember { mutableFloatStateOf(Float.NaN) }
    val dragging = state.draggedKey == key
    androidx.compose.runtime.DisposableEffect(key) { onDispose { state.forget(key); state.endIfDragging(key) } }
    this
        .zIndex(if (dragging) 1f else 0f)
        .onGloballyPositioned { c ->
            val top = c.positionInParent().y
            state.report(key, top, c.size.height.toFloat())
            if (!reduce && !lastTop.isNaN() && top != lastTop && state.isDragging && !dragging) {
                val from = lastTop - top
                scope.launch {
                    slide.snapTo(from)
                    slide.animateTo(0f, androidx.compose.animation.core.spring(stiffness = 600f))
                }
            }
            lastTop = top
        }
        .graphicsLayer {
            if (dragging) {
                translationY = state.dragOffset
                val s = if (reduce) 1f else 1.03f
                scaleX = s; scaleY = s
                alpha = 0.95f
                shadowElevation = 12f
            } else {
                translationY = slide.value
            }
        }
}

/** Make any element a drag handle. Default: immediate drag on touch; [longPress] = start after long-press. */
fun <K : Any> Modifier.dragHandle(
    state: DragReorderState<K>,
    key: K,
    longPress: Boolean = false,
): Modifier = this.pointerInput(key, longPress) {
    if (longPress) {
        detectDragGesturesAfterLongPress(
            onDragStart = { state.begin(key) },
            onDragEnd = { state.end() },
            onDragCancel = { state.end() },
        ) { change, amount -> change.consume(); state.drag(amount.y) }
    } else {
        detectDragGestures(
            onDragStart = { state.begin(key) },
            onDragEnd = { state.end() },
            onDragCancel = { state.end() },
        ) { change, amount -> change.consume(); state.drag(amount.y) }
    }
}

/** Six-dot grip that starts a drag on touch. 44dp+ touch target. */
@Composable
fun <K : Any> DragHandle(
    state: DragReorderState<K>,
    key: K,
    modifier: Modifier = Modifier,
    tint: Color = com.daybook.app.ui.theme.DaybookColors.TextMuted,
    handleSize: Dp = 44.dp,
    contentDescription: String = "Drag to reorder",
    longPress: Boolean = false,
) {
    Box(
        modifier = modifier
            .size(handleSize)
            .semantics { this.contentDescription = contentDescription }
            .dragHandle(state, key, longPress),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(14.dp, 20.dp)) {
            val r = 1.8.dp.toPx()
            val cx = listOf(size.width * 0.25f, size.width * 0.75f)
            val cy = listOf(size.height * 0.12f, size.height * 0.5f, size.height * 0.88f)
            for (x in cx) for (y in cy) drawCircle(tint, r, Offset(x, y))
        }
    }
}
