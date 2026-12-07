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
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray

private data class RichTrack(val uri: Uri, val title: String, val artist: String, val album: String)

private fun savedStringSet(context: Context, key: String): Set<String> =
    context.getSharedPreferences("music_replay", Context.MODE_PRIVATE).getStringSet(key, emptySet())?.toSet() ?: emptySet()

private fun saveStringSet(context: Context, key: String, values: Set<String>) {
    context.getSharedPreferences("music_replay", Context.MODE_PRIVATE).edit().putStringSet(key, values).apply()
}

private fun savedQueue(context: Context): List<String> = runCatching {
    val raw = context.getSharedPreferences("music_replay", Context.MODE_PRIVATE).getString("playback_queue", "[]") ?: "[]"
    val json = JSONArray(raw)
    (0 until json.length()).map { json.optString(it) }.filter { it.isNotBlank() }
}.getOrDefault(emptyList())

private fun saveQueue(context: Context, values: List<String>) {
    val json = JSONArray()
    values.forEach { json.put(it) }
    context.getSharedPreferences("music_replay", Context.MODE_PRIVATE).edit().putString("playback_queue", json.toString()).apply()
}

private suspend fun readTrackDetails(context: Context, tracks: List<Pair<Uri, String>>): List<RichTrack> =
    withContext(Dispatchers.IO) {
        tracks.map { (uri, name) ->
            val metadata = runCatching {
                MediaMetadataRetriever().let { retriever ->
                    try {
                        retriever.setDataSource(context, uri)
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty() to
                            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty()
                    } finally { retriever.release() }
                }
            }.getOrDefault("" to "")
            RichTrack(uri, name.substringBeforeLast('.', name), metadata.first.ifBlank { "Artista desconhecido" }, metadata.second.ifBlank { "Álbum desconhecido" })
        }
    }

@Composable
fun AdvancedMusicScreen(tracks: List<Pair<Uri, String>>, controller: MediaController?) {
    val context = LocalContext.current
    var details by remember { mutableStateOf(emptyList<RichTrack>()) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("Todas") }
    var favorites by remember { mutableStateOf(savedStringSet(context, "favorite_tracks")) }
    var queue by remember { mutableStateOf(savedQueue(context)) }
    var revision by remember { mutableIntStateOf(0) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var repeatMode by remember { mutableIntStateOf(controller?.repeatMode ?: Player.REPEAT_MODE_OFF) }
    var shuffle by remember { mutableStateOf(controller?.shuffleModeEnabled ?: false) }

    LaunchedEffect(tracks) { details = readTrackDetails(context, tracks) }
    DisposableEffect(controller) {
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { revision++ }
            override fun onIsPlayingChanged(isPlaying: Boolean) { revision++ }
            override fun onRepeatModeChanged(mode: Int) { repeatMode = mode; revision++ }
            override fun onShuffleModeEnabledChanged(enabled: Boolean) { shuffle = enabled; revision++ }
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) { revision++ }
        }
        controller?.addListener(listener)
        onDispose { controller?.removeListener(listener) }
    }
    LaunchedEffect(controller, revision) {
        while (controller != null) {
            position = controller.currentPosition.coerceAtLeast(0L)
            duration = controller.duration.coerceAtLeast(0L)
            delay(700)
        }
    }

    val current = details.firstOrNull { it.uri == controller?.currentMediaItem?.localConfiguration?.uri }
    val filtered = details.filter { track ->
        val matches = query.isBlank() || track.title.contains(query, true) || track.artist.contains(query, true) || track.album.contains(query, true)
        matches && (filter != "Favoritas" || favorites.contains(track.uri.toString()))
    }
    val topArtist = details.filter { favorites.contains(it.uri.toString()) }.groupingBy { it.artist }.eachCount().maxByOrNull { it.value }?.key

    fun playTrack(track: RichTrack) {
        val player = controller ?: return
        val ordered = (listOf(track.uri.toString()) + queue.filter { it != track.uri.toString() }).distinct()
        queue = ordered
        saveQueue(context, ordered)
        val items = ordered.mapNotNull { raw ->
            val found = details.firstOrNull { it.uri.toString() == raw } ?: return@mapNotNull null
            MediaItem.Builder().setUri(found.uri).setMediaMetadata(
                MediaMetadata.Builder().setTitle(found.title).setArtist(found.artist).setAlbumTitle(found.album).build()
            ).build()
        }
        if (items.isNotEmpty()) {
            player.setMediaItems(items, 0, 0L)
            player.prepare()
            player.play()
        }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            ScreenHeader("Controle total", "Minha música", "Sua coleção, seus favoritos e sua próxima sequência.")
            Panel {
                Text("Tocando agora", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                if (current != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TrackArtwork(current.uri, size = 68.dp)
                        Column(Modifier.weight(1f)) {
                            Text(current.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(current.artist, color = Muted, fontSize = 12.sp, maxLines = 1)
                            Text(current.album, color = Muted, fontSize = 11.sp, maxLines = 1)
                        }
                        IconButton(onClick = {
                            val key = current.uri.toString()
                            favorites = if (favorites.contains(key)) favorites - key else favorites + key
                            saveStringSet(context, "favorite_tracks", favorites)
                        }) {
                            Icon(if (favorites.contains(current.uri.toString())) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = "Favoritar", tint = Accent)
                        }
                    }
                    Slider(
                        value = if (duration > 0) position.coerceAtMost(duration).toFloat() else 0f,
                        onValueChange = { position = it.toLong() },
                        onValueChangeFinished = { controller?.seekTo(position) },
                        valueRange = 0f..(duration.coerceAtLeast(1L).toFloat())
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatTime(position), color = Muted, fontSize = 10.sp)
                        Text(formatTime(duration), color = Muted, fontSize = 10.sp)
                    }
                } else Text("Escolha uma faixa da sua biblioteca para começar.", color = Muted)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        val next = repeatMode == Player.REPEAT_MODE_OFF
                        controller?.repeatMode = if (next) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
                        repeatMode = controller?.repeatMode ?: Player.REPEAT_MODE_OFF
                    }) { Icon(Icons.Default.Repeat, contentDescription = "Repetir", tint = if (repeatMode != Player.REPEAT_MODE_OFF) Accent else Muted) }
                    IconButton(onClick = { controller?.seekToPreviousMediaItem() }) { Icon(Icons.Default.SkipPrevious, contentDescription = "Anterior", tint = Color.White) }
                    FilledIconButton(onClick = { if (controller?.isPlaying == true) controller.pause() else controller?.play() }) {
                        Icon(if (controller?.isPlaying == true) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = "Reproduzir")
                    }
                    IconButton(onClick = { controller?.seekToNextMediaItem() }) { Icon(Icons.Default.SkipNext, contentDescription = "Próxima", tint = Color.White) }
                    IconButton(onClick = { controller?.shuffleModeEnabled = !shuffle; shuffle = controller?.shuffleModeEnabled ?: false }) {
                        Icon(Icons.Default.Shuffle, contentDescription = "Aleatório", tint = if (shuffle) Accent else Muted)
                    }
                }
            }
            Panel {
                Text("Descobrir na sua coleção", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("Pesquise por faixa, artista ou álbum.", color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Buscar música, artista ou álbum") }, singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Todas", "Favoritas").forEach { option ->
                        FilterChip(selected = filter == option, onClick = { filter = option }, label = { Text(option) })
                    }
                }
                Text("${filtered.size} faixas encontradas", color = Muted, fontSize = 11.sp)
            }
            Panel {
                Text("Sua mistura", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (topArtist != null) "Você tem mais faixas favoritas de $topArtist. Experimente ouvi-las em sequência."
                    else "Favorite músicas para começar a criar uma seleção baseada no seu gosto.",
                    color = Muted, fontSize = 12.sp
                )
                val suggestions = details.filter { favorites.contains(it.uri.toString()) }.take(5)
                if (suggestions.isNotEmpty()) {
                    suggestions.forEach { track ->
                        Row(Modifier.fillMaxWidth().clickable { playTrack(track) }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            TrackArtwork(track.uri, size = 38.dp)
                            Spacer(Modifier.width(9.dp))
                            Column(Modifier.weight(1f)) {
                                Text(track.title, color = Color.White, maxLines = 1)
                                Text(track.artist, color = Muted, fontSize = 11.sp)
                            }
                            Icon(Icons.Default.PlayArrow, contentDescription = "Tocar", tint = Accent)
                        }
                    }
                }
            }
            Panel {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Fila de reprodução", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text("${queue.size} músicas na fila", color = Muted, fontSize = 11.sp)
                    }
                    TextButton(onClick = { queue = emptyList(); saveQueue(context, queue) }) { Text("Limpar") }
                }
                if (queue.isEmpty()) Text("Adicione faixas à fila usando o botão + ao lado de cada música.", color = Muted, fontSize = 12.sp)
                queue.forEachIndexed { index, raw ->
                    val track = details.firstOrNull { it.uri.toString() == raw }
                    if (track != null) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            TrackArtwork(track.uri, size = 40.dp)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(track.title, color = Color.White, maxLines = 1)
                                Text(track.artist, color = Muted, fontSize = 10.sp)
                            }
                            IconButton(onClick = {
                                if (index > 0) {
                                    val changed = queue.toMutableList()
                                    val item = changed.removeAt(index)
                                    changed.add(index - 1, item)
                                    queue = changed
                                    saveQueue(context, queue)
                                }
                            }, enabled = index > 0) { Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Mover para cima", tint = Muted) }
                            IconButton(onClick = { queue = queue.filterIndexed { i, _ -> i != index }; saveQueue(context, queue) }) {
                                Icon(Icons.Default.Close, contentDescription = "Remover da fila", tint = Muted)
                            }
                        }
                    }
                }
            }
        }
        itemsIndexed(filtered) { _, track ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                .background(Surface, RoundedCornerShape(13.dp)).clickable { playTrack(track) }.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                TrackArtwork(track.uri, size = 48.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(track.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text("${track.artist} • ${track.album}", color = Muted, fontSize = 10.sp, maxLines = 1)
                }
                IconButton(onClick = {
                    val key = track.uri.toString()
                    favorites = if (favorites.contains(key)) favorites - key else favorites + key
                    saveStringSet(context, "favorite_tracks", favorites)
                }) { Icon(if (favorites.contains(track.uri.toString())) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = "Favoritar", tint = if (favorites.contains(track.uri.toString())) Accent else Muted) }
                IconButton(onClick = {
                    queue = (queue + track.uri.toString()).distinct()
                    saveQueue(context, queue)
                }) { Icon(Icons.Default.Add, contentDescription = "Adicionar à fila", tint = Accent) }
            }
        }
    }
}

private fun formatTime(milliseconds: Long): String {
    val seconds = (milliseconds / 1000).coerceAtLeast(0)
    return "%d:%02d".format(seconds / 60, seconds % 60)
}
