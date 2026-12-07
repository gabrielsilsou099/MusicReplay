package com.musicreplay.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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

private const val DEFAULT_FOLDER = "Músicas baixadas"

@Composable
fun LibraryScreen(tracks: List<Pair<Uri, String>>, onTracksChange: (List<Pair<Uri, String>>) -> Unit, controller: MediaController?) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("music_replay", Context.MODE_PRIVATE) }
    var folderMap by remember { mutableStateOf(readStringMap(prefs.getString("track_folders", "{}"))) }
    var folders by remember { mutableStateOf((prefs.getStringSet("music_folders", emptySet())?.toSet() ?: emptySet()) + DEFAULT_FOLDER) }
    var playlists by remember { mutableStateOf(readPlaylists(prefs.getString("music_playlists", "{}"))) }
    var selected by remember { mutableStateOf(DEFAULT_FOLDER) }
    var newName by remember { mutableStateOf("") }
    var showNewFolder by remember { mutableStateOf(false) }
    var showNewPlaylist by remember { mutableStateOf(false) }
    var addToPlaylist by remember { mutableStateOf<Pair<Uri, String>?>(null) }
    var isPlaying by remember(controller) { mutableStateOf(controller?.isPlaying ?: false) }
    var currentUri by remember(controller) { mutableStateOf(controller?.currentMediaItem?.localConfiguration?.uri) }

    fun persist() {
        val folderJson = JSONObject().apply { folderMap.forEach { (k, v) -> put(k, v) } }
        val playlistJson = JSONObject().apply { playlists.forEach { (name, uris) -> put(name, JSONArray(uris)) } }
        prefs.edit().putString("track_folders", folderJson.toString()).putStringSet("music_folders", folders).putString("music_playlists", playlistJson.toString()).apply()
    }
    LaunchedEffect(tracks) {
        var changed = false
        val next = folderMap.toMutableMap()
        tracks.forEach { (uri, _) -> if (next[uri.toString()].isNullOrBlank()) { next[uri.toString()] = DEFAULT_FOLDER; changed = true } }
        if (changed) { folderMap = next; persist() }
    }
    DisposableEffect(controller) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { currentUri = mediaItem?.localConfiguration?.uri; isPlaying = controller?.isPlaying == true }
            override fun onPlaybackStateChanged(playbackState: Int) { isPlaying = controller?.isPlaying == true; currentUri = controller?.currentMediaItem?.localConfiguration?.uri }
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
        val next = folderMap.toMutableMap()
        added.forEach { next.putIfAbsent(it.first.toString(), DEFAULT_FOLDER) }
        folderMap = next
        persist()
    }
    val visibleTracks = when {
        selected == DEFAULT_FOLDER || folders.contains(selected) -> tracks.filter { (uri, _) -> folderMap[uri.toString()] == selected }
        selected.startsWith("playlist:") -> tracks.filter { (uri, _) -> playlists[selected.removePrefix("playlist:")]?.contains(uri.toString()) == true }
        else -> tracks
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
            Text("SUA COLEÇÃO", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text("Biblioteca", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text("${tracks.size} músicas • ${playlists.size} playlists", color = Muted, fontSize = 13.sp)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { picker.launch(arrayOf("audio/*")) }, colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black)) {
                Icon(Icons.Default.Add, contentDescription = null); Text("Adicionar")
            }
            OutlinedButton(onClick = { newName = ""; showNewPlaylist = true }) { Icon(Icons.Default.QueueMusic, contentDescription = null); Text("Playlist") }
            OutlinedButton(onClick = { newName = ""; showNewFolder = true }) { Icon(Icons.Default.CreateNewFolder, contentDescription = null); Text("Pasta") }
        }
        androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item { FilterChip(selected == DEFAULT_FOLDER, { selected = DEFAULT_FOLDER }, label = { Text(DEFAULT_FOLDER, maxLines = 1) }) }
            items(folders.filter { it != DEFAULT_FOLDER }.sorted().size) { index ->
                val folder = folders.filter { it != DEFAULT_FOLDER }.sorted()[index]
                FilterChip(selected == folder, { selected = folder }, label = { Text(folder, maxLines = 1) })
            }
            items(playlists.keys.sorted().size) { index ->
                val name = playlists.keys.sorted()[index]
                FilterChip(selected == "playlist:$name", { selected = "playlist:$name" }, label = { Text(name, maxLines = 1) })
            }
        }
        Text(if (selected.startsWith("playlist:")) selected.removePrefix("playlist:") else selected, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp))
        if (visibleTracks.isEmpty()) Panel { Text(if (tracks.isEmpty()) "Adicione suas músicas para começar." else "Ainda não há músicas nesta coleção.", color = Muted) }
        LazyColumn(Modifier.weight(1f)) {
            items(visibleTracks.size) { index ->
                val track = visibleTracks[index]
                val current = currentUri == track.first
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp).background(Surface, RoundedCornerShape(14.dp)).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TrackArtwork(track.first, size = 58.dp)
                    Column(Modifier.weight(1f)) {
                        Text(track.second, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(folderMap[track.first.toString()] ?: DEFAULT_FOLDER, color = Muted, fontSize = 10.sp, maxLines = 1)
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            IconButton(onClick = {
                                val player = controller ?: return@IconButton
                                if (current) { if (player.isPlaying) player.pause() else player.play() }
                                else {
                                    val item = MediaItem.Builder().setUri(track.first).setMediaMetadata(MediaMetadata.Builder().setTitle(track.second).build()).build()
                                    player.setMediaItem(item); player.prepare(); player.play(); currentUri = track.first; recordMusicPlay(context, track.second)
                                }
                            }, enabled = controller != null) { Icon(if (current && isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = "Reproduzir", tint = Accent) }
                            IconButton(onClick = { addToPlaylist = track }) { Icon(Icons.Default.PlaylistAdd, contentDescription = "Adicionar à playlist", tint = Muted) }
                            IconButton(onClick = { folderMap = folderMap + (track.first.toString() to DEFAULT_FOLDER); persist() }) { Icon(Icons.Default.Folder, contentDescription = "Mover para Músicas baixadas", tint = Muted) }
                            IconButton(onClick = {
                                if (selected.startsWith("playlist:")) {
                                    val playlistName = selected.removePrefix("playlist:")
                                    playlists = playlists + (playlistName to (playlists[playlistName] ?: emptyList()).filterNot { it == track.first.toString() })
                                } else {
                                    if (current) controller?.stop()
                                    onTracksChange(tracks.filterNot { it.first == track.first })
                                    folderMap = folderMap - track.first.toString()
                                    playlists = playlists.mapValues { (_, list) -> list - track.first.toString() }
                                }
                                persist()
                            }) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = if (selected.startsWith("playlist:")) "Remover da playlist" else "Excluir música da biblioteca",
                                    tint = Muted
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    if (showNewFolder) AlertDialog(onDismissRequest = { showNewFolder = false }, title = { Text("Criar pasta") }, text = { OutlinedTextField(newName, { newName = it }, label = { Text("Nome da pasta") }, singleLine = true) }, confirmButton = { TextButton(onClick = { val name = newName.trim(); if (name.isNotBlank() && name != DEFAULT_FOLDER) { folders = folders + name; selected = name; persist() }; showNewFolder = false }) { Text("Criar") } }, dismissButton = { TextButton(onClick = { showNewFolder = false }) { Text("Cancelar") } })
    if (showNewPlaylist) AlertDialog(onDismissRequest = { showNewPlaylist = false }, title = { Text("Nova playlist") }, text = { OutlinedTextField(newName, { newName = it }, label = { Text("Nome da playlist") }, singleLine = true) }, confirmButton = { TextButton(onClick = { val name = newName.trim(); if (name.isNotBlank()) { playlists = playlists + (name to (playlists[name] ?: emptyList())); selected = "playlist:$name"; persist() }; showNewPlaylist = false }) { Text("Criar") } }, dismissButton = { TextButton(onClick = { showNewPlaylist = false }) { Text("Cancelar") } })
    addToPlaylist?.let { track ->
        AlertDialog(onDismissRequest = { addToPlaylist = null }, title = { Text("Adicionar à playlist") },
            text = { if (playlists.isEmpty()) Text("Crie uma playlist primeiro.") else Column { playlists.keys.sorted().forEach { name ->
                TextButton(onClick = { playlists = playlists + (name to ((playlists[name] ?: emptyList()) + track.first.toString()).distinct()); persist(); addToPlaylist = null }) {
                    Icon(Icons.Default.PlaylistAdd, contentDescription = null); Spacer(Modifier.width(8.dp)); Text(name)
                }
            } } }, confirmButton = { TextButton(onClick = { addToPlaylist = null }) { Text("Fechar") } })
    }
}

private fun readStringMap(raw: String?): Map<String, String> = runCatching {
    val json = JSONObject(raw ?: "{}")
    buildMap { val keys = json.keys(); while (keys.hasNext()) { val key = keys.next(); put(key, json.optString(key)) } }
}.getOrDefault(emptyMap())

private fun readPlaylists(raw: String?): Map<String, List<String>> = runCatching {
    val json = JSONObject(raw ?: "{}")
    buildMap { val keys = json.keys(); while (keys.hasNext()) { val key = keys.next(); val array = json.optJSONArray(key) ?: JSONArray(); put(key, (0 until array.length()).map { array.optString(it) }) } }
}.getOrDefault(emptyMap())
