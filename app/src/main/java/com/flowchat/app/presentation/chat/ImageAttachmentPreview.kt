package com.flowchat.app.presentation.chat

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.flowchat.app.R
import com.flowchat.app.data.attachment.ImageAttachmentStore
import com.flowchat.app.presentation.common.FlowIconButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun ImageAttachmentPreview(name: String, path: String, thumbnail: Boolean = false, onRemove: (() -> Unit)? = null) {
    var expanded by remember(path) { mutableStateOf(false) }
    val previewDescription = stringResource(R.string.preview_image, name)
    if (thumbnail) {
        Box(Modifier.size(76.dp)) {
            StoredImage(path, previewDescription, Modifier.align(Alignment.Center).size(68.dp)
                .clip(RoundedCornerShape(12.dp)).clickable { expanded = true }, crop = true)
            if (onRemove != null) {
                FlowIconButton(onClick = onRemove, modifier = Modifier.align(Alignment.TopEnd).size(34.dp)) {
                    Icon(Icons.Default.Close, stringResource(R.string.remove_attachment),
                        Modifier.size(22.dp).background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
                            .padding(3.dp), tint = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    } else Column(Modifier.padding(4.dp)) {
        StoredImage(path, previewDescription, Modifier.widthIn(max = 240.dp).height(156.dp)
            .clip(RoundedCornerShape(12.dp)).clickable { expanded = true })
        Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.widthIn(max = 240.dp).padding(top = 4.dp))
    }
    if (expanded) Dialog(onDismissRequest = { expanded = false }) {
        Surface(shape = RoundedCornerShape(20.dp), tonalElevation = 6.dp) {
            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    FlowIconButton(onClick = { expanded = false }) {
                        Icon(Icons.Default.Close, stringResource(R.string.close_image_preview))
                    }
                }
                StoredImage(path, name, Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 480.dp), large = true)
            }
        }
    }
}

@Composable
private fun StoredImage(path: String, description: String, modifier: Modifier, large: Boolean = false, crop: Boolean = false) {
    val context = LocalContext.current.applicationContext
    var state by remember(path, large) { mutableStateOf<Pair<Boolean, ImageBitmap?>>(false to null) }
    LaunchedEffect(path, large) {
        val bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val file = ImageAttachmentStore.resolve(context, path)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, bounds)
                var sample = 1
                val maxEdge = if (large) 1600 else 512
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxEdge * 2) sample *= 2
                BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            }.getOrNull()
        }
        state = true to bitmap
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
        state.second?.let { bitmap ->
            Image(bitmap, description, Modifier.fillMaxSize(), contentScale = if (crop) ContentScale.Crop else ContentScale.Fit)
        } ?: if (state.first) Text(stringResource(R.string.image_unavailable), style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(12.dp)) else CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
    }
}
