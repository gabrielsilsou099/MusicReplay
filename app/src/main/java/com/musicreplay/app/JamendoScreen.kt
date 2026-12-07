package com.musicreplay.app

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private const val JAMENDO_TEST_CLIENT_ID = "709fa152"

private data class JamendoTrack(
    val id: String,
    val name: String,
    val artist: String,
    val duration: Int,
    val image: String,
    val streamUrl: String,
    val downloadUrl: String,
    val downloadAllowed: Boolean,
    val licenseUrl: String
)

private fun searchJamendo(query: String, clientId: String): List<JamendoTrack> {
    val params = "client_id=${URLEncoder.encode(clientId, "UTF-8")}" +
        "&format=json&limit=30&audioformat=mp32&include=licenses" +
        "&type=single+albumtrack&order=relevance" +
        "&search=${URLEncoder.encode(query, "UTF-8")}"
    val connection = (URL("https://api.jamendo.com/v3.0/tracks/?$params").openConnection() as HttpURLConnection).apply {
        connectTimeout = 15000
        readTimeout = 20000
        setRequestProperty("User-Agent", "MusicReplay/0.1")
    }
    try {
        val code = connection.responseCode
        val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
            .bufferedReader().use { it.readText() }
        if (code !in 200..299) throw IllegalStateException("Jamendo respondeu HTTP $code")
        val root = JSONObject(body)
        val headers = root.optJSONObject("headers")
        if (headers?.optString("status") != "success") {
            val apiMessage = headers?.optString("error_message").orEmpty()
            throw IllegalStateException(apiMessage.ifBlank { "A API do Jamendo não confirmou a pesquisa. Verifique o Client ID nas configurações." })
        }
        val array = root.optJSONArray("results") ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val stream = item.optString("audio")
            if (stream.isBlank()) return@mapNotNull null
            JamendoTrack(
                id = item.optString("id"),
                name = item.optString("name", "Faixa sem título"),
                artist = item.optString("artist_name", "Artista desconhecido"),
                duration = item.optInt("duration", 0),
                image = item.optString("album_image"),
                streamUrl = stream,
                downloadUrl = item.optString("audiodownload"),
                downloadAllowed = item.optBoolean("audiodownload_allowed", false),
                licenseUrl = item.optString("license_ccurl")
            )
        }
    } finally {
        connection.disconnect()
    }
}

private fun formatDuration(seconds: Int): String =
    "%d:%02d".format(seconds / 60, seconds % 60)

@Composable
fun JamendoScreen(
    controller: MediaController?,
    onDownloaded: (Pair<Uri, String>) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("music_replay", Context.MODE_PRIVATE) }
    var clientId by remember { mutableStateOf(prefs.getString("jamendo_client_id", JAMENDO_TEST_CLIENT_ID) ?: JAMENDO_TEST_CLIENT_ID) }
    var editedClientId by remember { mutableStateOf(clientId) }
    var showSettings by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<JamendoTrack>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var hasSearched by remember { mutableStateOf(false) }
    val latestOnDownloaded by rememberUpdatedState(onDownloaded)

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val id = intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) ?: -1L
                if (id < 0) return
                val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                val cursor = manager.query(DownloadManager.Query().setFilterById(id))
                cursor?.use {
                    if (it.moveToFirst()) {
                        val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                        if (status == DownloadManager.STATUS_SUCCESSFUL) {
                            val local = it.getString(it.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI))
                            val title = prefs.getString("jamendo_download_$id", "Música Jamendo") ?: "Música Jamendo"
                            if (!local.isNullOrBlank()) latestOnDownloaded(Uri.parse(local) to title)
                        }
                    }
                }
            }
        }
        val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            context.registerReceiver(receiver, filter)
        }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Descubra novos sons", "Explorar", "Músicas independentes do catálogo Jamendo.")
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                label = { Text("Música ou artista") },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = Accent,
                    unfocusedBorderColor = Muted
                )
            )
            Button(
                enabled = query.isNotBlank() && !loading,
                onClick = {
                    loading = true
                    error = ""
                    hasSearched = true
                },
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black),
                modifier = Modifier.alignByBaseline()
            ) { Text("Buscar") }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { editedClientId = clientId; showSettings = true }) {
                Text("Configurar catálogo", color = Muted, fontSize = 12.sp)
            }
        }

        LaunchedEffect(loading, query, clientId) {
            if (loading) {
                try {
                    results = withContext(Dispatchers.IO) { searchJamendo(query.trim(), clientId.trim()) }
                    if (results.isEmpty()) error = "Nenhuma música encontrada."
                } catch (e: Exception) {
                    error = e.message ?: "Não foi possível pesquisar."
                    results = emptyList()
                } finally {
                    loading = false
                }
            }
        }

        when {
            loading -> CircularProgressIndicator(Modifier.padding(24.dp), color = Accent)
            error.isNotBlank() -> Text(error, color = Muted, modifier = Modifier.padding(20.dp))
            !hasSearched -> Text("Pesquise por uma música, artista ou estilo para descobrir faixas independentes.", color = Muted, modifier = Modifier.padding(20.dp))
        }
        LazyColumn(Modifier.weight(1f)) {
            items(results, key = { it.id }) { track ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)
                        .background(Surface, RoundedCornerShape(16.dp)).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(track.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text(track.artist + " • " + formatDuration(track.duration), color = Muted, fontSize = 12.sp)
                        if (track.licenseUrl.isNotBlank()) {
                            Text("Licença: Creative Commons", color = Muted, fontSize = 10.sp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(onClick = {
                                val player = controller ?: return@TextButton
                                val item = MediaItem.Builder().setUri(track.streamUrl)
                                    .setMediaMetadata(MediaMetadata.Builder().setTitle(track.name).setArtist(track.artist).build())
                                    .build()
                                player.setMediaItem(item)
                                player.prepare()
                                player.play()
                            }, enabled = controller != null) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Text("Ouvir")
                            }
                            if (track.downloadAllowed && track.downloadUrl.isNotBlank()) {
                                TextButton(onClick = {
                                    runCatching {
                                        val request = DownloadManager.Request(Uri.parse(track.downloadUrl))
                                            .setTitle(track.name)
                                            .setDescription("Baixando de Jamendo • ${track.artist}")
                                            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_MUSIC, "Jamendo_${track.id}.mp3")
                                        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                                        val downloadId = manager.enqueue(request)
                                        prefs.edit().putString("jamendo_download_$downloadId", "${track.name} — ${track.artist}").apply()
                                    }.onFailure { error = "Não foi possível iniciar o download: ${it.message}" }
                                }) {
                                    Icon(Icons.Default.Download, contentDescription = null)
                                    Text("Baixar")
                                }
                            } else {
                                Text("Download não autorizado", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 12.dp))
                            }
                        }
                    }
                }
            }
        }
        Text("Catálogo Jamendo • Respeite a licença indicada em cada faixa.", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(12.dp))
    }

    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("Configurar Jamendo") },
            text = {
                Column {
                    Text("Use o Client ID da sua aplicação no portal de desenvolvedores Jamendo. O código preenchido é apenas para testes.", color = Muted)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = editedClientId, onValueChange = { editedClientId = it }, label = { Text("Jamendo Client ID") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    clientId = editedClientId.trim()
                    prefs.edit().putString("jamendo_client_id", clientId).apply()
                    showSettings = false
                    if (query.isNotBlank()) { loading = true; hasSearched = true }
                }) { Text("Salvar") }
            },
            dismissButton = { TextButton(onClick = { showSettings = false }) { Text("Cancelar") } }
        )
    }
}
