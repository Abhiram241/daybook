package com.daybook.app.ui.workout.beast

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import com.daybook.app.ui.theme.LocalDaybookColors
import com.daybook.app.ui.theme.LocalIsDark
import com.daybook.app.ui.theme.LocalThemeId
import com.daybook.app.ui.theme.fromHsl
import com.daybook.app.ui.theme.harmonize
import com.daybook.app.ui.theme.toHsl
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Plan §4.5 — dominant hue of an image, hand-rolled (no Palette dependency). The image is
 * downsampled to a tiny grid; each sufficiently colourful pixel votes for a 30-degree hue bin
 * weighted by saturation; the winning bin's circular-mean hue is returned. Feeds
 * [com.daybook.app.ui.theme.harmonize], which clamps tone and gates contrast.
 */
object DominantHue {
    private const val BINS = 12
    private const val MIN_SAT = 0.22f
    private const val MIN_L = 0.12f
    private const val MAX_L = 0.90f
    /** A winning bin must carry at least this share of all pixels, else the image has no real hue. */
    private const val MIN_SHARE = 0.04f

    /** Pure: [argb] pixels -> a saturated colour carrying the dominant hue, or null when none. */
    fun fromPixels(argb: IntArray): Color? {
        if (argb.isEmpty()) return null
        val weight = FloatArray(BINS)
        val sx = FloatArray(BINS)
        val sy = FloatArray(BINS)
        for (p in argb) {
            if ((p ushr 24) < 0x80) continue
            val c = Color(p)
            val hsl = toHsl(c)
            if (hsl[1] < MIN_SAT || hsl[2] < MIN_L || hsl[2] > MAX_L) continue
            val bin = ((hsl[0] / 360f) * BINS).toInt().coerceIn(0, BINS - 1)
            val w = hsl[1]
            weight[bin] += w
            val rad = Math.toRadians(hsl[0].toDouble())
            sx[bin] += (cos(rad) * w).toFloat()
            sy[bin] += (sin(rad) * w).toFloat()
        }
        var best = 0
        for (i in 1 until BINS) if (weight[i] > weight[best]) best = i
        // Votes are saturation-weighted (<= 1 each), so count threshold against pixel count.
        if (weight[best] < argb.size * MIN_SHARE) return null
        val deg = ((Math.toDegrees(atan2(sy[best].toDouble(), sx[best].toDouble())) + 360.0) % 360.0).toFloat()
        return fromHsl(deg, 0.6f, 0.5f)
    }

    /** Decodes [path] at a tiny size and samples it. Blocking: call off the main thread. */
    fun fromFile(path: String): Color? = runCatching {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 64 && bounds.outHeight / (sample * 2) >= 64) sample *= 2
        val bmp = android.graphics.BitmapFactory.decodeFile(
            path, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return@runCatching null
        val small = android.graphics.Bitmap.createScaledBitmap(bmp, 24, 24, true)
        val px = IntArray(24 * 24)
        small.getPixels(px, 0, 24, 0, 0, 24, 24)
        if (small !== bmp) small.recycle()
        bmp.recycle()
        fromPixels(px)
    }.getOrNull()
}

/**
 * The ONE content-aware accent for a Beast screen: [imagePath]'s dominant hue harmonised with
 * [themeAccent] (contrast-gated against the surface), or [themeAccent] itself for LEGACY, a null
 * path, a grey image, or while sampling.
 */
@Composable
fun rememberContentAccent(imagePath: String?, themeAccent: Color): Color {
    if (LocalThemeId.current == com.daybook.app.ui.theme.ThemeIdCompat.LEGACY || imagePath == null) return themeAccent
    val hue by produceState<Color?>(null, imagePath) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { DominantHue.fromFile(imagePath) }
    }
    val h = hue ?: return themeAccent
    return harmonize(h, themeAccent, LocalIsDark.current, LocalDaybookColors.current.surface)
}
