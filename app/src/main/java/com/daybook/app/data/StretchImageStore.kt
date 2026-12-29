package com.daybook.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local images per library stretch: `filesDir/stretch_images/<stretchId>/<sha256-16>.img`. The file
 * name is a hash of the SOURCE bytes, so adding the same image twice is a no-op (duplicate skip).
 * Not synced; user images travel in the full export. [version] ticks on every change so UI re-reads.
 */
@Singleton
class StretchImageStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    private fun root() = File(context.filesDir, SUBDIR)
    private fun dirOf(stretchId: String) = File(root(), safe(stretchId))

    fun list(stretchId: String): List<File> =
        dirOf(stretchId).listFiles { f -> f.isFile && f.name.endsWith(SUFFIX) }
            ?.sortedWith(compareBy({ it.lastModified() }, { it.name })).orEmpty()

    fun first(stretchId: String): File? = list(stretchId).firstOrNull()

    /** Ids that have at least one image (library list thumbnails). */
    fun idsWithImages(): Set<String> =
        root().listFiles { f -> f.isDirectory }?.filter { d -> d.list()?.any { it.endsWith(SUFFIX) } == true }
            ?.map { it.name }?.toSet().orEmpty()

    /** Adds raw image bytes as-is (bundled assets). False when the same image is already there. */
    suspend fun addRaw(stretchId: String, bytes: ByteArray, stamp: Long = System.currentTimeMillis()): Boolean =
        withContext(Dispatchers.IO) {
            val dir = dirOf(stretchId).apply { mkdirs() }
            val target = File(dir, hash(bytes) + SUFFIX)
            if (target.exists()) return@withContext false
            target.writeBytes(bytes)
            target.setLastModified(stamp)
            bump()
            true
        }

    /** Adds a picked image: downscaled to [MAX_EDGE] and stored as JPEG. False when duplicate or unreadable. */
    suspend fun addFromUri(stretchId: String, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val src = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            ?: return@withContext false
        if (src.isEmpty() || src.size > MAX_SOURCE_BYTES) return@withContext false
        val dir = dirOf(stretchId).apply { mkdirs() }
        val target = File(dir, hash(src) + SUFFIX)
        if (target.exists()) return@withContext false
        val out = downscale(src) ?: return@withContext false
        target.writeBytes(out)
        bump()
        true
    }

    /** Restores a full-export image blob (already processed bytes). */
    suspend fun addImported(stretchId: String, bytes: ByteArray): Boolean = addRaw(stretchId, bytes)

    fun remove(file: File) {
        if (file.delete()) bump()
    }

    fun deleteAll(stretchId: String) {
        dirOf(stretchId).deleteRecursively()
        bump()
    }

    fun clearAll() {
        root().deleteRecursively()
        bump()
    }

    /** (stretchId, bytes) for every stored image, for the full export. */
    suspend fun readAll(): List<Pair<String, ByteArray>> = withContext(Dispatchers.IO) {
        root().listFiles { f -> f.isDirectory }.orEmpty().flatMap { d ->
            d.listFiles { f -> f.name.endsWith(SUFFIX) }.orEmpty().mapNotNull { f ->
                runCatching { d.name to f.readBytes() }.getOrNull()
            }
        }
    }

    private fun bump() { _version.value = _version.value + 1 }

    private fun downscale(src: ByteArray): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(src, 0, src.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_EDGE) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(src, 0, src.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val scale = MAX_EDGE.toFloat() / maxOf(bmp.width, bmp.height)
        val scaled = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt().coerceAtLeast(1), (bmp.height * scale).toInt().coerceAtLeast(1), true) else bmp
        val bos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, bos)
        if (scaled !== bmp) scaled.recycle()
        bmp.recycle()
        return bos.toByteArray()
    }

    private fun hash(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }.take(16)

    private fun safe(id: String) = id.replace(Regex("[^A-Za-z0-9_-]"), "_")

    private companion object {
        const val SUBDIR = "stretch_images"
        const val SUFFIX = ".img"
        const val MAX_EDGE = 1024
        const val JPEG_QUALITY = 85
        const val MAX_SOURCE_BYTES = 30 * 1024 * 1024
    }
}
