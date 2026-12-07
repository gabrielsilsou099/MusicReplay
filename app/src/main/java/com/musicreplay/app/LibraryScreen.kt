package com.musicreplay.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import org.json.JSONArray
import org.json.JSONObject

private fun libraryPlaylists(raw: String?): Map<String, List<String>> = runCatching {
    val json = JSONObject(raw ?: "{}")
    buildMap { val keys = json.keys(); while (keys.hasNext()) { val key = keys.next(); val a = json.optJSONArray(key) ?: JSONArray(); put(key, (0 until a.length()).map { a.optString(it) }) } }
}.getOrDefault(emptyMap())

private fun libraryQueue(context: Context): MutableList<String> = runCatching {
    val a = JSONArray(context.getSharedPreferences("music_replay", Context.MODE_PRIVATE).getString("playback_queue", "[]") ?: "[]")
    MutableList(a.length()) { a.optString(it) }
}.getOrDefault(mutableListOf())

@Composable
fun LibraryScreen(tracks: List<Pair<Uri, String>>, onTracksChange: (List<Pair<Uri, String>>) -> Unit, controller: MediaController?) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("music_replay", Context.MODE_PRIVATE) }
    var playlists by remember { mutableStateOf(libraryPlaylists(prefs.getString("music_playlists", "{}"))) }
    var selected by remember { mutableStateOf("Todas") }
    var newName by remember { mutableStateOf("") }
    var showNewPlaylist by remember { mutableStateOf(false) }
    var selectedTrack by remember { mutableStateOf<Pair<Uri, String>?>(null) }
    var moveTrack by remember { mutableStateOf<Pair<Uri, String>?>(null) }
    var favorites by remember { mutableStateOf(prefs.getStringSet("favorite_tracks", emptySet())?.toSet() ?: emptySet()) }
    var currentUri by remember(controller) { mutableStateOf(controller?.currentMediaItem?.localConfiguration?.uri) }
    var isPlaying by remember(controller) { mutableStateOf(controller?.isPlaying == true) }

    fun persistPlaylists() {
        val json = JSONObject().apply { playlists.forEach { (name, list) -> put(name, JSONArray(list)) } }
        prefs.edit().putString("music_playlists", json.toString()).apply()
    }
    fun addQueue(track: Pair<Uri, String>) {
        val queue = libraryQueue(context)
        if (queue.none { it == track.first.toString() }) {
            queue.add(track.first.toString())
            val json = JSONArray(); queue.forEach { json.put(it) }
            prefs.edit().putString("playback_queue", json.toString()).apply()
            val item = MediaItem.Builder().setUri(track.first).setMediaMetadata(MediaMetadata.Builder().setTitle(track.second).build()).build()
            controller?.addMediaItem(item)
        }
    }
    DisposableEffect(controller) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { currentUri = mediaItem?.localConfiguration?.uri; isPlaying = controller?.isPlaying == true }
            override fun onPlaybackStateChanged(playbackState: Int) { currentUri = controller?.currentMediaItem?.localConfiguration?.uri; isPlaying = controller?.isPlaying == true }
        }
        controller?.addListener(listener)
        onDispose { controller?.removeListener(listener) }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { uri -> runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        val added = uris.map { uri ->
            val name = runCatching { context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() ?: "Arquivo de áudio"
            uri to name
        }
        onTracksChange((tracks + added).distinctBy { it.first })
    }
    val visibleTracks = when (selected) {
        "Favoritas" -> tracks.filter { favorites.contains(it.first.toString()) }
        "Todas" -> tracks
        else -> tracks.filter { playlists[selected]?.contains(it.first.toString()) == true }
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
            Text("SUA COLEÇÃO", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text("Biblioteca", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text("${tracks.size} músicas • ${playlists.size} playlists", color = Muted, fontSize = 13.sp)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { picker.launch(arrayOf("audio/*")) }, colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black)) {
                Icon(Icons.Default.Add, null); Text("Adicionar")
            }
            OutlinedButton(onClick = { newName = ""; showNewPlaylist = true }) { Icon(Icons.Default.QueueMusic, null); Text("Playlist") }
        }
        androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item { FilterChip(selected == "Todas", { selected = "Todas" }, label = { Text("Todas") }) }
            item { FilterChip(selected == "Favoritas", { selected = "Favoritas" }, label = { Text("♥ Favoritas") }) }
            items(playlists.keys.sorted()) { name -> FilterChip(selected == name, { selected = name }, label = { Text(name, maxLines = 1) }) }
        }
        if (selected !in listOf("Todas", "Favoritas")) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(selected, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = { playlists = playlists - selected; persistPlaylists(); selected = "Todas" }) { Text("Excluir playlist") }
            }
        }
        if (visibleTracks.isEmpty()) Panel { Text(if (tracks.isEmpty()) "Adicione suas músicas para começar." else "Nenhuma música nesta seleção ainda.", color = Muted) }
        LazyColumn(Modifier.weight(1f)) {
            items(visibleTracks, key = { it.first.toString() }) { track ->
                val current = currentUri == track.first
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp)
                    .background(Surface, RoundedCornerShape(14.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    TrackArtwork(track.first, size = 52.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f).clickable {
                        val player = controller ?: return@clickable
                        val sequence = (listOf(track) + visibleTracks.filter { it.first != track.first }).map {
                            MediaItem.Builder().setUri(it.first).setMediaMetadata(MediaMetadata.Builder().setTitle(it.second).build()).build()
                        }
                        player.setMediaItems(sequence, 0, 0L); player.prepare(); player.play()
                        currentUri = track.first
                        recordMusicPlay(context, track.second)
                    }) {
                        Text(track.second, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(if (current) if (isPlaying) "Tocando agora" else "Pausada" else "Áudio local", color = Muted, fontSize = 11.sp)
                    }
                    IconButton(onClick = { selectedTrack = track }) {
                        Text("⋮", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
    if (showNewPlaylist) AlertDialog(onDismissRequest = { showNewPlaylist = false }, title = { Text("Nova playlist") },
        text = { OutlinedTextField(newName, { newName = it }, label = { Text("Nome da playlist") }, singleLine = true) },
        confirmButton = { TextButton(onClick = {
            val name = newName.trim()
            if (name.isNotBlank() && name !in playlists) { playlists = playlists + (name to emptyList()); persistPlaylists(); selected = name }
            showNewPlaylist = false
        }) { Text("Criar") } },
        dismissButton = { TextButton(onClick = { showNewPlaylist = false }) { Text("Cancelar") } })

    selectedTrack?.let { track ->
        val key = track.first.toString()
        AlertDialog(onDismissRequest = { selectedTrack = null }, title = { Text(track.second, maxLines = 2) },
            text = { Column {
                TextButton(onClick = { addQueue(track); selectedTrack = null }) { Icon(Icons.Default.QueueMusic, null); Spacer(Modifier.width(8.dp)); Text("Adicionar à fila") }
                TextButton(onClick = {
                    favorites = if (favorites.contains(key)) favorites - key else favorites + key
                    prefs.edit().putStringSet("favorite_tracks", favorites).apply(); selectedTrack = null
                }) { Icon(Icons.Default.Favorite, null); Spacer(Modifier.width(8.dp)); Text(if (favorites.contains(key)) "Desfavoritar" else "Favoritar") }
                TextButton(onClick = { moveTrack = track; selectedTrack = null }) { Icon(Icons.Default.PlaylistAdd, null); Spacer(Modifier.width(8.dp)); Text("Adicionar a outra playlist") }
                if (selected !in listOf("Todas", "Favoritas")) TextButton(onClick = {
                    playlists = playlists + (selected to (playlists[selected] ?: emptyList()).filterNot { it == key })
                    persistPlaylists(); selectedTrack = null
                }) { Icon(Icons.Default.RemoveCircleOutline, null); Spacer(Modifier.width(8.dp)); Text("Tirar desta playlist") }
                TextButton(onClick = {
                    if (currentUri == track.first) controller?.stop()
                    onTracksChange(tracks.filterNot { it.first == track.first })
                    favorites = favorites - key
                    prefs.edit().putStringSet("favorite_tracks", favorites).apply()
                    playlists = playlists.mapValues { (_, list) -> list.filterNot { it == key } }
                    persistPlaylists(); selectedTrack = null
                }) { Icon(Icons.Default.DeleteOutline, null); Spacer(Modifier.width(8.dp)); Text("Excluir da biblioteca") }
            } }, confirmButton = { TextButton(onClick = { selectedTrack = null }) { Text("Fechar") } })
    }
    moveTrack?.let { track ->
        AlertDialog(onDismissRequest = { moveTrack = null }, title = { Text("Adicionar a uma playlist") },
            text = { if (playlists.isEmpty()) Text("Crie uma playlist primeiro.") else Column {
                playlists.keys.sorted().forEach { name ->
                    TextButton(onClick = {
                        playlists = playlists + (name to ((playlists[name] ?: emptyList()) + track.first.toString()).distinct())
                        persistPlaylists(); moveTrack = null
                    }) { Icon(Icons.Default.PlaylistAdd, null); Spacer(Modifier.width(8.dp)); Text(name) }
                }
            } }, confirmButton = { TextButton(onClick = { moveTrack = null }) { Text("Fechar") } })
    }
}
