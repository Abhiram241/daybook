package com.daybook.app.ui.stretch

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.daybook.app.data.StretchImageStore
import com.daybook.app.ui.components.CircleIconButton
import com.daybook.app.ui.components.GhostButton
import com.daybook.app.ui.theme.AppShapes
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.util.safeLaunch
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** Thin Hilt access to [StretchImageStore] for any stretch screen (edit, routine editor, runner). */
@HiltViewModel
class StretchImagesViewModel @Inject constructor(private val store: StretchImageStore) : ViewModel() {
    fun images(stretchId: String): Flow<List<File>> =
        store.version.map { store.list(stretchId) }.flowOn(Dispatchers.IO)

    fun add(stretchId: String, uris: List<Uri>, onResult: (added: Int, skipped: Int) -> Unit) {
        safeLaunch {
            var added = 0
            uris.forEach { if (store.addFromUri(stretchId, it)) added++ }
            onResult(added, uris.size - added)
        }
    }

    fun remove(file: File) = store.remove(file)
}

/**
 * Images of one library stretch with add (photo picker, duplicates skipped) and remove.
 * Safe to use while a routine runs: the run is owned by a service, the picker is a separate screen.
 */
@Composable
fun StretchImagesPanel(
    stretchId: String,
    modifier: Modifier = Modifier,
    thumb: Dp = 96.dp,
    showEmptyHint: Boolean = true,
    vm: StretchImagesViewModel = hiltViewModel(),
) {
    val flow = remember(stretchId) { vm.images(stretchId) }
    val files by flow.collectAsStateWithLifecycle(initialValue = emptyList())
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(8)) { uris ->
        if (uris.isNotEmpty()) vm.add(stretchId, uris) { added, skipped ->
            val msg = when {
                added == 0 -> "Already added, skipped"
                skipped > 0 -> "$added added, $skipped already there"
                else -> "$added image${if (added == 1) "" else "s"} added"
            }
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }
    androidx.compose.foundation.layout.Column(modifier) {
        if (files.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(files.size, key = { files[it].name }) { i ->
                    Box(Modifier.size(thumb).clip(AppShapes.card)) {
                        AsyncImage(
                            model = files[i], contentDescription = "Stretch image",
                            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                        )
                        CircleIconButton(
                            icon = Icons.Filled.Close, contentDescription = "Remove image",
                            onClick = { vm.remove(files[i]) }, modifier = Modifier.align(Alignment.TopEnd), size = 32.dp
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        } else if (showEmptyHint) {
            Text("No image yet.", style = DaybookText.Caption, color = DaybookColors.TextMuted)
            Spacer(Modifier.height(4.dp))
        }
        GhostButton(
            text = "Add image",
            onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            modifier = Modifier.fillMaxWidth()
        )
    }
}
