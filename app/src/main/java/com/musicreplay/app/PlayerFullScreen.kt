package com.musicreplay.app

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import kotlinx.coroutines.delay
import org.json.JSONArray

private fun playerQueue(context: Context): List<String> = runCatching {
    val a = JSONArray(context.getSharedPreferences("music_replay", Context.MODE_PRIVATE).getString("playback_queue", "[]") ?: "[]")
    (0 until a.length()).map { a.optString(it) }
}.getOrDefault(emptyList())

private fun storePlayerQueue(context: Context, values: List<String>) {
    val a = JSONArray(); values.forEach { a.put(it) }
    context.getSharedPreferences("music_replay", Context.MODE_PRIVATE).edit().putString("playback_queue", a.toString()).apply()
}

@Composable
fun PlayerFullScreen(tracks: List<Pair<Uri, String>>, controller: MediaController?, onClose: () -> Unit) {
    val context = LocalContext.current
    var queue by remember { mutableStateOf(playerQueue(context)) }
    var revision by remember { mutableIntStateOf(0) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var repeat by remember { mutableIntStateOf(controller?.repeatMode ?: Player.REPEAT_MODE_OFF) }
    var shuffle by remember { mutableStateOf(controller?.shuffleModeEnabled ?: false) }
    val currentUri = controller?.currentMediaItem?.localConfiguration?.uri
    val currentName = tracks.firstOrNull { it.first == currentUri }?.second
        ?: controller?.currentMediaItem?.mediaMetadata?.title?.toString().orEmpty()
    DisposableEffect(controller) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) { revision++ }
            override fun onRepeatModeChanged(repeatMode: Int) { repeat = repeatMode }
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) { shuffle = shuffleModeEnabled }
        }
        controller?.addListener(listener)
        onDispose { controller?.removeListener(listener) }
    }
    LaunchedEffect(controller, revision) {
        while (controller != null) {
            position = controller.currentPosition.coerceAtLeast(0)
            duration = controller.duration.coerceAtLeast(0)
            delay(500)
        }
    }
    val isFavorite = remember(currentUri, revision) {
        currentUri?.toString()?.let { context.getSharedPreferences("music_replay", Context.MODE_PRIVATE).getStringSet("favorite_tracks", emptySet())?.contains(it) } == true
    }
    var favorite by remember { mutableStateOf(isFavorite) }
    LaunchedEffect(currentUri) { favorite = isFavorite }

    Column(Modifier.fillMaxSize().background(Background).padding(18.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Default.KeyboardArrowDown, "Fechar", tint = Color.White) }
            Text("Tocando agora", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { queue = playerQueue(context); revision++ }) { Icon(Icons.Default.QueueMusic, "Fila", tint = Accent) }
        }
        Spacer(Modifier.height(22.dp))
        if (currentUri != null) {
            TrackArtwork(currentUri, size = 300.dp)
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(currentName.ifBlank { "Música atual" }, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                    Text(controller?.currentMediaItem?.mediaMetadata?.artist?.toString() ?: "Sua biblioteca", color = Muted)
                }
                IconButton(onClick = {
                    val key = currentUri.toString()
                    val prefs = context.getSharedPreferences("music_replay", Context.MODE_PRIVATE)
                    val set = prefs.getStringSet("favorite_tracks", emptySet())?.toMutableSet() ?: mutableSetOf()
                    if (favorite) set.remove(key) else set.add(key)
                    prefs.edit().putStringSet("favorite_tracks", set).apply()
                    favorite = !favorite
                }) { Icon(if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Favoritar", tint = if (favorite) Accent else Muted) }
            }
            Slider(value = if (duration > 0) position.coerceAtMost(duration).toFloat() else 0f,
                onValueChange = { position = it.toLong() }, onValueChangeFinished = { controller?.seekTo(position) },
                valueRange = 0f..duration.coerceAtLeast(1L).toFloat())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(playerTime(position), color = Muted, fontSize = 12.sp)
                Text(playerTime(duration), color = Muted, fontSize = 12.sp)
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { controller?.repeatMode = if (repeat == Player.REPEAT_MODE_OFF) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF }) {
                    Icon(Icons.Default.Repeat, "Repetir", tint = if (repeat != Player.REPEAT_MODE_OFF) Accent else Muted)
                }
                IconButton(onClick = { if (controller?.hasPreviousMediaItem() == true) controller.seekToPreviousMediaItem() else controller?.seekTo(0) }) {
                    Icon(Icons.Default.SkipPrevious, "Anterior", tint = Color.White)
                }
                FilledIconButton(onClick = { if (controller?.isPlaying == true) controller.pause() else controller?.play() }, modifier = Modifier.size(66.dp)) {
                    Icon(if (controller?.isPlaying == true) Icons.Default.Pause else Icons.Default.PlayArrow, "Play/Pause")
                }
                IconButton(onClick = { controller?.seekToNextMediaItem() }) { Icon(Icons.Default.SkipNext, "Próxima", tint = Color.White) }
                IconButton(onClick = { controller?.shuffleModeEnabled = !(controller?.shuffleModeEnabled ?: false) }) {
                    Icon(Icons.Default.Shuffle, "Aleatório", tint = if (shuffle) Accent else Muted)
                }
            }
        } else {
            Spacer(Modifier.height(100.dp))
            Text("Escolha uma música na biblioteca para começar.", color = Muted)
        }
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Fila de reprodução", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { queue = emptyList(); storePlayerQueue(context, queue); controller?.clearMediaItems() }) { Text("Limpar fila") }
        }
        LazyColumn(Modifier.weight(1f)) {
            itemsIndexed(queue) { index, raw ->
                val track = tracks.firstOrNull { it.first.toString() == raw }
                if (track != null) Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).background(Surface, RoundedCornerShape(12.dp)).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TrackArtwork(track.first, size = 42.dp)
                    Spacer(Modifier.width(9.dp))
                    Text(track.second, color = Color.White, modifier = Modifier.weight(1f), maxLines = 1)
                    IconButton(onClick = {
                        if (index > 0) { val list = queue.toMutableList(); val item = list.removeAt(index); list.add(index - 1, item); queue = list; storePlayerQueue(context, list) }
                    }) { Icon(Icons.Default.KeyboardArrowUp, "Mover para cima", tint = Muted) }
                    IconButton(onClick = {
                        queue = queue.filterIndexed { i, _ -> i != index }; storePlayerQueue(context, queue)
                        val player = controller
                        if (player != null) {
                            val match = (0 until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).localConfiguration?.uri?.toString() == raw }
                            if (match != null && match != player.currentMediaItemIndex) player.removeMediaItem(match)
                        }
                    }) { Icon(Icons.Default.Close, "Remover", tint = Muted) }
                }
            }
        }
    }
}

private fun playerTime(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return "%d:%02d".format(s / 60, s % 60)
}
