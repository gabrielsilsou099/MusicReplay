package com.musicreplay.app

import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun TrackArtwork(uri: Uri?, modifier: Modifier = Modifier, size: Dp = 58.dp) {
    val context = LocalContext.current
    var bitmap by remember(uri) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(uri) {
        bitmap = withContext(Dispatchers.IO) {
            if (uri == null) null else runCatching {
                MediaMetadataRetriever().let { retriever ->
                    try {
                        retriever.setDataSource(context, uri)
                        retriever.embeddedPicture?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                    } finally { retriever.release() }
                }
            }.getOrNull()
        }
    }
    Box(modifier.size(size).clip(RoundedCornerShape(10.dp)).background(Color(0xFF302943)), contentAlignment = Alignment.Center) {
        val art = bitmap
        if (art != null) Image(bitmap = art.asImageBitmap(), contentDescription = "Capa da música", contentScale = ContentScale.Crop, modifier = Modifier.size(size))
        else Icon(Icons.Default.MusicNote, contentDescription = "Sem capa", tint = Color(0xFFB69CFF), modifier = Modifier.size(size * 0.48f))
    }
}
