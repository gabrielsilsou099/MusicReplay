
package com.musicreplay.app

import android.os.Bundle
import android.net.Uri
import android.content.Intent
import android.content.Context
import android.net.Uri as AndroidUri
import android.util.Base64
import org.json.JSONObject
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import androidx.activity.ComponentActivity
import android.content.ComponentName
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Background = Color(0xFF101014)
val Surface = Color(0xFF1C1C24)
val Accent = Color(0xFFB69CFF)
val Muted = Color(0xFFAAA8B5)

private const val SPOTIFY_REDIRECT = "musicreplay://callback"
private const val SPOTIFY_AUTH = "https://accounts.spotify.com/authorize"
private const val SPOTIFY_TOKEN = "https://accounts.spotify.com/api/token"

private fun loadSavedTracks(context: Context): List<Pair<Uri, String>> {
    val raw = context.getSharedPreferences("music_replay", Context.MODE_PRIVATE)
        .getString("local_tracks", null) ?: return emptyList()
    return runCatching {
        val array = JSONArray(raw)
        (0 until array.length()).mapNotNull { index ->
            val item = array.getJSONObject(index)
            val uri = item.optString("uri")
            val name = item.optString("name", "Arquivo de áudio")
            if (uri.isBlank()) null else Uri.parse(uri) to name
        }
    }.getOrDefault(emptyList())
}

private fun saveTracks(context: Context, tracks: List<Pair<Uri, String>>) {
    val array = JSONArray()
    tracks.forEach { (uri, name) ->
        array.put(JSONObject().put("uri", uri.toString()).put("name", name))
    }
    context.getSharedPreferences("music_replay", Context.MODE_PRIVATE)
        .edit().putString("local_tracks", array.toString()).apply()
}

class MainActivity : ComponentActivity() {
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private val mediaController = mutableStateOf<MediaController?>(null)

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, MusicPlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync().also { future ->
            future.addListener({
                runCatching { future.get() }.onSuccess { mediaController.value = it }
            }, mainExecutor)
        }
    }

    override fun onStop() {
        mediaController.value = null
        controllerFuture?.let { future ->
            MediaController.releaseFuture(future)
        }
        controllerFuture = null
        super.onStop()
    }
    private val spotifyStatus = mutableStateOf("Spotify não conectado")
    private val spotifyName = mutableStateOf("")
    private val clientId = mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("music_replay", MODE_PRIVATE)
        clientId.value = prefs.getString("spotify_client_id", "c7e87c389f5544c0a51c1e44c3585f39") ?: "c7e87c389f5544c0a51c1e44c3585f39"
        spotifyName.value = prefs.getString("spotify_name", "") ?: ""
        if (spotifyName.value.isNotBlank()) spotifyStatus.value = "Conectado"
        handleSpotifyRedirect(intent)
        setContent {
            MusicReplayApp(
                spotifyStatus = spotifyStatus.value,
                spotifyName = spotifyName.value,
                clientId = clientId.value,
                mediaController = mediaController.value,
                onSaveClientId = {
                    clientId.value = it.trim()
                    prefs.edit().putString("spotify_client_id", clientId.value).apply()
                },
                onConnectSpotify = { connectSpotify() }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleSpotifyRedirect(intent)
    }

    private fun connectSpotify() {
        if (clientId.value.isBlank()) {
            spotifyStatus.value = "Adicione o Client ID do Spotify primeiro"
            return
        }
        val verifierBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val verifier = Base64.encodeToString(verifierBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        val stateBytes = ByteArray(24).also { SecureRandom().nextBytes(it) }
        val state = Base64.encodeToString(stateBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        getSharedPreferences("music_replay", MODE_PRIVATE).edit()
            .putString("spotify_verifier", verifier)
            .putString("spotify_state", state)
            .apply()
        val url = AndroidUri.parse(SPOTIFY_AUTH).buildUpon()
            .appendQueryParameter("client_id", clientId.value)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", SPOTIFY_REDIRECT)
            .appendQueryParameter("scope", "user-read-private user-read-email playlist-read-private playlist-read-collaborative")
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .build()
        spotifyStatus.value = "Aguardando autorização no Spotify..."
        startActivity(Intent(Intent.ACTION_VIEW, url))
    }

    private fun handleSpotifyRedirect(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme != "musicreplay" || uri.host != "callback") return
        val prefs = getSharedPreferences("music_replay", MODE_PRIVATE)
        val returnedState = uri.getQueryParameter("state")
        val expectedState = prefs.getString("spotify_state", null)
        val code = uri.getQueryParameter("code")
        if (returnedState == null || returnedState != expectedState || code == null) {
            spotifyStatus.value = "Autorização cancelada ou inválida"
            return
        }
        val verifier = prefs.getString("spotify_verifier", null) ?: return
        spotifyStatus.value = "Finalizando conexão..."
        Thread {
            try {
                val body = "grant_type=authorization_code" +
                    "&client_id=" + enc(clientId.value) +
                    "&code=" + enc(code) +
                    "&redirect_uri=" + enc(SPOTIFY_REDIRECT) +
                    "&code_verifier=" + enc(verifier)
                val connection = (URL(SPOTIFY_TOKEN).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    connectTimeout = 15000
                    readTimeout = 15000
                }
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val responseCode = connection.responseCode
                val responseText = (if (responseCode in 200..299) connection.inputStream else connection.errorStream)
                    .bufferedReader().use { it.readText() }
                if (responseCode !in 200..299) throw IllegalStateException("Token recusado ($responseCode)")
                val token = JSONObject(responseText)
                val accessToken = token.getString("access_token")
                val refreshToken = token.optString("refresh_token", "")
                val expiresAt = System.currentTimeMillis() + token.optLong("expires_in", 3600) * 1000
                // Preserve the valid authorization even if Spotify blocks the profile endpoint.
                prefs.edit()
                    .putString("spotify_access_token", accessToken)
                    .putString("spotify_refresh_token", refreshToken)
                    .putLong("spotify_expires_at", expiresAt)
                    .apply()
                val profileConnection = (URL("https://api.spotify.com/v1/me").openConnection() as HttpURLConnection).apply {
                    setRequestProperty("Authorization", "Bearer $accessToken")
                    connectTimeout = 15000
                    readTimeout = 15000
                }
                val profileCode = profileConnection.responseCode
                val profileText = (if (profileCode in 200..299) profileConnection.inputStream else profileConnection.errorStream)
                    .bufferedReader().use { it.readText() }
                if (profileCode !in 200..299) {
                    val details = runCatching {
                        JSONObject(profileText).optJSONObject("error")?.optString("message")
                    }.getOrNull().orEmpty()
                    val suffix = if (details.isNotBlank()) ": $details" else ""
                    throw IllegalStateException("Spotify recusou o perfil (HTTP $profileCode)$suffix")
                }
                val profile = JSONObject(profileText)
                val displayName = profile.optString("display_name").ifBlank { profile.optString("id", "Usuário Spotify") }
                prefs.edit()
                    .putString("spotify_name", displayName)
                    .remove("spotify_verifier")
                    .remove("spotify_state")
                    .apply()
                runOnUiThread {
                    spotifyName.value = displayName
                    spotifyStatus.value = "Conectado"
                }
            } catch (e: Exception) {
                runOnUiThread { spotifyStatus.value = "Falha na conexão: " + (e.message ?: "tente novamente") }
            }
        }.start()
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}

@Composable
fun MusicReplayApp(
    spotifyStatus: String,
    spotifyName: String,
    clientId: String,
    mediaController: MediaController?,
    onSaveClientId: (String) -> Unit,
    onConnectSpotify: () -> Unit
) {
    val context = LocalContext.current
    var localTracks by remember { mutableStateOf(loadSavedTracks(context)) }
    LaunchedEffect(localTracks) { saveTracks(context, localTracks) }
    var showClientDialog by remember { mutableStateOf(false) }
    var editedClientId by remember { mutableStateOf(clientId) }
    var selected by remember { mutableStateOf(0) }
    val titles = listOf("Início", "Recomendadas", "Biblioteca", "Estatísticas", "Retrospectiva")
    Scaffold(
        containerColor = Background,
        bottomBar = {
            NavigationBar(containerColor = Surface, contentColor = Muted) {
                val icons = listOf(Icons.Default.Home, Icons.Default.Recommend, Icons.Default.LibraryMusic,
                    Icons.Default.BarChart, Icons.Default.CalendarMonth)
                titles.forEachIndexed { index, title ->
                    NavigationBarItem(
                        selected = selected == index,
                        onClick = { selected = index },
                        icon = { Icon(icons[index], contentDescription = title) },
                        label = { Text(title, fontSize = 10.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Accent,
                            selectedTextColor = Accent,
                            indicatorColor = Color(0xFF302943),
                            unselectedIconColor = Muted,
                            unselectedTextColor = Muted
                        )
                    )
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when (selected) {
                0 -> HomeScreen(
                    spotifyStatus = spotifyStatus,
                    spotifyName = spotifyName,
                    onConnect = {
                        if (clientId.isBlank()) {
                            editedClientId = clientId
                            showClientDialog = true
                        } else onConnectSpotify()
                    },
                    onConfigure = {
                        editedClientId = clientId
                        showClientDialog = true
                    }
                )
                1 -> RecommendationsScreen(tracks = localTracks)
                2 -> LibraryScreen(tracks = localTracks, onTracksChange = { localTracks = it }, controller = mediaController)
                3 -> StatsScreen()
                else -> RecapScreen()
            }
        }
    }
    if (showClientDialog) {
        AlertDialog(
            onDismissRequest = { showClientDialog = false },
            title = { Text("Configurar Spotify") },
            text = {
                Column {
                    Text("Cole aqui o Client ID público do aplicativo criado no Spotify for Developers. Não cole o Client Secret.", color = Muted)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = editedClientId,
                        onValueChange = { editedClientId = it },
                        label = { Text("Spotify Client ID") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onSaveClientId(editedClientId)
                    showClientDialog = false
                    onConnectSpotify()
                }) { Text("Salvar e conectar") }
            },
            dismissButton = {
                TextButton(onClick = { showClientDialog = false }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
fun ScreenHeader(eyebrow: String, title: String, subtitle: String) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 22.dp)) {
        Text(eyebrow.uppercase(), color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(7.dp))
        Text(title, color = Color.White, fontSize = 29.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(5.dp))
        Text(subtitle, color = Muted, fontSize = 13.sp)
    }
}

@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp)
            .background(Surface, RoundedCornerShape(18.dp)).padding(16.dp),
        content = content
    )
}

@Composable
fun HomeScreen(
    spotifyStatus: String,
    spotifyName: String,
    onConnect: () -> Unit,
    onConfigure: () -> Unit
) {
    LazyColumn {
        item {
            ScreenHeader("Sua música em um só lugar", "Music Replay", "Sua biblioteca, do seu jeito.")
            Panel {
                Text("Conecte sua música", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("Conecte sua conta Spotify para importar playlists e começar a reunir suas estatísticas.", color = Muted)
                Spacer(Modifier.height(14.dp))
                Button(onClick = onConnect, colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black)) {
                    Icon(Icons.Default.Link, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (spotifyStatus == "Conectado") "Spotify conectado" else "Conectar Spotify")
                }
                Text(spotifyStatus + if (spotifyName.isNotBlank()) " • $spotifyName" else "", color = if (spotifyStatus == "Conectado") Accent else Muted, fontSize = 12.sp)
                TextButton(onClick = onConfigure) { Text("Configurar Client ID", color = Muted) }
            }
            Panel {
                Text("Seu resumo", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Metric("0", "reproduções")
                    Metric("0", "artistas")
                    Metric("0h", "ouvindo")
                }
                Spacer(Modifier.height(8.dp))
                Text("Os números aparecerão quando você importar seu histórico.", color = Muted, fontSize = 11.sp)
            }
            Panel {
                Text("Continue de onde parou", color = Color.White, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("Suas músicas recentes aparecerão aqui.", color = Muted)
            }
        }
    }
}

@Composable
fun Metric(value: String, label: String) {
    Column {
        Text(value, color = Accent, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Muted, fontSize = 11.sp)
    }
}

@Composable
fun LibraryScreen(tracks: List<Pair<Uri, String>>, onTracksChange: (List<Pair<Uri, String>>) -> Unit, controller: MediaController?) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("music_replay", Context.MODE_PRIVATE) }
    var folderMap by remember { mutableStateOf(runCatching {
        val json = JSONObject(prefs.getString("track_folders", "{}") ?: "{}")
        buildMap { val keys = json.keys(); while (keys.hasNext()) { val key = keys.next(); put(key, json.optString(key)) } }
    }.getOrDefault(emptyMap())) }
    var folders by remember { mutableStateOf(prefs.getStringSet("music_folders", emptySet())?.toSet() ?: emptySet()) }
    var selectedFolder by remember { mutableStateOf("Todas") }
    var newFolder by remember { mutableStateOf("") }
    var showNewFolder by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf<Pair<Uri, String>?>(null) }
    var isPlaying by remember(controller) { mutableStateOf(controller?.isPlaying ?: false) }
    var currentUri by remember(controller) { mutableStateOf(controller?.currentMediaItem?.localConfiguration?.uri) }
    fun persistFolders() {
        val json = JSONObject(); folderMap.forEach { (key, value) -> json.put(key, value) }
        prefs.edit().putString("track_folders", json.toString()).putStringSet("music_folders", folders).apply()
    }
    DisposableEffect(controller) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { currentUri = mediaItem?.localConfiguration?.uri; isPlaying = controller?.isPlaying == true }
            override fun onPlaybackStateChanged(playbackState: Int) { isPlaying = controller?.isPlaying == true; currentUri = controller?.currentMediaItem?.localConfiguration?.uri }
        }
        controller?.addListener(listener); onDispose { controller?.removeListener(listener) }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { uri -> runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        onTracksChange((tracks + uris.map { uri ->
            val name = runCatching { context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() ?: "Arquivo de áudio"
            uri to name
        }).distinctBy { it.first })
    }
    val visible = tracks.filter { selectedFolder == "Todas" || (folderMap[it.first.toString()] ?: "Sem pasta") == selectedFolder }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Sua coleção", "Biblioteca", "Organize e encontre suas músicas facilmente.")
        Panel {
            Text("Sua coleção", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("${tracks.size} música(s) • ${folders.size} pasta(s)", color = Muted, fontSize = 12.sp)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { picker.launch(arrayOf("audio/*")) }, colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black)) { Icon(Icons.Default.LibraryAdd, contentDescription = null); Text("Adicionar") }
                OutlinedButton(onClick = { newFolder = ""; showNewFolder = true }) { Icon(Icons.Default.CreateNewFolder, contentDescription = null); Text("Nova pasta") }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (listOf("Todas", "Sem pasta") + folders.sorted()).forEach { folder -> FilterChip(selected = selectedFolder == folder, onClick = { selectedFolder = folder }, label = { Text(folder) }) }
        }
        if (visible.isEmpty()) Panel { Text(if (tracks.isEmpty()) "Adicione músicas para começar." else "Esta pasta está vazia.", color = Muted) }
        LazyColumn(Modifier.weight(1f)) {
            items(visible.size) { index ->
                val track = visible[index]; val current = currentUri == track.first
                Panel {
                    Text(track.second, color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text(folderMap[track.first.toString()] ?: "Sem pasta", color = Muted, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(enabled = controller != null, onClick = {
                            val player = controller ?: return@Button
                            if (current) { if (player.isPlaying) player.pause() else player.play() } else {
                                val item = MediaItem.Builder().setUri(track.first).setMediaMetadata(MediaMetadata.Builder().setTitle(track.second).build()).build()
                                player.setMediaItem(item); player.prepare(); player.play(); currentUri = track.first; recordMusicPlay(context, track.second)
                            }
                        }) { Text(if (current && isPlaying) "Pausar" else if (current) "Retomar" else "Reproduzir") }
                        TextButton(onClick = { moving = track }) { Text("Mover") }
                        TextButton(onClick = { if (current) controller?.stop(); onTracksChange(tracks.filterNot { it.first == track.first }); folderMap = folderMap - track.first.toString(); persistFolders() }) { Text("Remover") }
                    }
                }
            }
        }
    }
    if (showNewFolder) AlertDialog(onDismissRequest = { showNewFolder = false }, title = { Text("Nova pasta") }, text = { OutlinedTextField(value = newFolder, onValueChange = { newFolder = it }, label = { Text("Nome") }, singleLine = true) }, confirmButton = { TextButton(onClick = { val name = newFolder.trim(); if (name.isNotBlank()) { folders = folders + name; persistFolders(); selectedFolder = name }; showNewFolder = false }) { Text("Criar") } }, dismissButton = { TextButton(onClick = { showNewFolder = false }) { Text("Cancelar") } })
    moving?.let { track -> AlertDialog(onDismissRequest = { moving = null }, title = { Text("Mover música") }, text = { Column { (listOf("Sem pasta") + folders.sorted()).forEach { folder -> TextButton(onClick = { folderMap = if (folder == "Sem pasta") folderMap - track.first.toString() else folderMap + (track.first.toString() to folder); persistFolders(); moving = null }) { Text(folder) } } } }, confirmButton = { TextButton(onClick = { moving = null }) { Text("Fechar") } }) }
}
@Composable
fun StatsScreen() {
    val context = LocalContext.current
    val history = remember { loadMusicHistory(context) }
    val counts = history.groupingBy { it.title }.eachCount().entries.sortedByDescending { it.value }
    Column {
        ScreenHeader("Visão geral", "Estatísticas", "Dados das músicas reproduzidas neste aparelho.")
        Panel {
            Text("Seu histórico", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Metric(history.size.toString(), "reproduções registradas")
            Spacer(Modifier.height(8.dp))
            Metric(counts.size.toString(), "músicas diferentes")
            Spacer(Modifier.height(8.dp))
            Metric(counts.firstOrNull()?.key ?: "—", "música mais reproduzida")
        }
        Panel {
            Text("Mais ouvidas", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            counts.take(5).forEachIndexed { index, item -> Text("${index + 1}. ${item.key} • ${item.value} vez(es)", color = Muted, modifier = Modifier.padding(vertical = 4.dp)) }
            if (history.isEmpty()) Text("Reproduza músicas da biblioteca para começar a montar suas estatísticas.", color = Muted)
        }
    }
}

@Composable
fun RecapScreen() {
    val context = LocalContext.current
    val history = remember { loadMusicHistory(context) }
    val now = java.time.LocalDate.now()
    val month = now.monthValue
    val year = now.year
    val monthly = history.filter { val date = java.time.Instant.ofEpochMilli(it.time).atZone(java.time.ZoneId.systemDefault()); date.monthValue == month && date.year == year }
    val yearly = history.filter { java.time.Instant.ofEpochMilli(it.time).atZone(java.time.ZoneId.systemDefault()).year == year }
    val favorite = monthly.groupingBy { it.title }.eachCount().maxByOrNull { it.value }
    Column {
        ScreenHeader("Sua história musical", "Retrospectiva", "Um resumo construído com suas reproduções.")
        Panel {
            Text("Este mês", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Metric(monthly.size.toString(), "reproduções")
            Spacer(Modifier.height(8.dp))
            Text("Faixa destaque: ${favorite?.key ?: "Ainda sem dados"}", color = Muted)
        }
        Panel {
            Text("Retrospectiva de $year", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Metric(yearly.size.toString(), "reproduções no ano")
            Text("Músicas diferentes: ${yearly.map { it.title }.distinct().size}", color = Muted)
            Spacer(Modifier.height(8.dp))
            Text(if (yearly.isEmpty()) "Sua retrospectiva começa quando você ouvir músicas pela biblioteca." else "Seu resumo anual será atualizado conforme você ouvir música.", color = Accent)
        }
    }
}
