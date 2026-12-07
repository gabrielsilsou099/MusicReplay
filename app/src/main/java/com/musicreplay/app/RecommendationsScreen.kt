package com.musicreplay.app

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private data class SuggestedTrack(val title: String, val artist: String, val link: String, val cover: String)

private fun findSimilarTracks(seed: String): List<SuggestedTrack> {
    val query = URLEncoder.encode(seed, "UTF-8")
    val connection = (URL("https://api.deezer.com/search?q=$query&limit=8").openConnection() as HttpURLConnection).apply {
        connectTimeout = 12000
        readTimeout = 15000
        setRequestProperty("User-Agent", "MusicReplay/1.0")
    }
    try {
        if (connection.responseCode !in 200..299) return emptyList()
        val data = JSONObject(connection.inputStream.bufferedReader().use { it.readText() }).optJSONArray("data") ?: return emptyList()
        return (0 until data.length()).mapNotNull { i ->
            val item = data.optJSONObject(i) ?: return@mapNotNull null
            val title = item.optString("title")
            val artist = item.optJSONObject("artist")?.optString("name").orEmpty()
            val link = item.optString("link")
            if (title.isBlank() || artist.isBlank() || link.isBlank()) null
            else SuggestedTrack(title, artist, link, item.optJSONObject("album")?.optString("cover_medium").orEmpty())
        }
    } finally {
        connection.disconnect()
    }
}

@Composable
fun RecommendationsScreen(tracks: List<Pair<Uri, String>>) {
    val context = LocalContext.current
    var suggestions by remember { mutableStateOf<List<SuggestedTrack>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var hasLoaded by remember { mutableStateOf(false) }

    LaunchedEffect(tracks) {
        if (tracks.isNotEmpty()) {
            loading = true
            message = ""
            suggestions = withContext(Dispatchers.IO) {
                tracks.take(5).flatMap { (_, name) -> findSimilarTracks(name.substringBeforeLast('.')) }
                    .distinctBy { it.link }
                    .filter { suggestion -> tracks.none { (_, localName) -> localName.contains(suggestion.title, true) } }
                    .take(25)
            }
            if (suggestions.isEmpty()) message = "Não encontrei sugestões agora. Tente novamente mais tarde."
            loading = false
            hasLoaded = true
        } else {
            suggestions = emptyList()
            message = "Adicione algumas músicas à Biblioteca para receber recomendações baseadas no seu gosto."
            hasLoaded = true
        }
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) { Text("PARA VOCÊ", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold); Text("Recomendadas", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold, maxLines = 1); Text("Faixas inspiradas na sua coleção", color = Muted, fontSize = 13.sp) }
        if (loading) {
            CircularProgressIndicator(Modifier.padding(20.dp), color = Accent)
        } else if (hasLoaded && suggestions.isEmpty()) {
            Panel { Text(message, color = Muted) }
        }
        LazyColumn(Modifier.weight(1f)) {
            items(suggestions.size) { index ->
                val track = suggestions[index]
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)
                        .background(Surface, RoundedCornerShape(16.dp)).padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TrackArtworkFromUrl(track.cover)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(track.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(track.artist, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text("Encontrada no Deezer", color = Accent, fontSize = 10.sp)
                    }
                    IconButton(onClick = {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(track.link))) }
                    }) {
                        Icon(Icons.Default.OpenInNew, contentDescription = "Abrir no Deezer", tint = Accent)
                    }
                }
            }
        }
        Text("As sugestões usam os nomes das suas músicas como referência. Os links abrem a plataforma que disponibiliza cada faixa.", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(12.dp))
    }
}


@Composable
private fun TrackArtworkFromUrl(url: String) {
    val context = LocalContext.current
    var bitmap by remember(url) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(url) {
        bitmap = withContext(Dispatchers.IO) {
            if (url.isBlank()) null else runCatching {
                val connection = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 8000 }
                try { connection.inputStream.use { android.graphics.BitmapFactory.decodeStream(it) } } finally { connection.disconnect() }
            }.getOrNull()
        }
    }
    if (bitmap != null) {
        androidx.compose.foundation.Image(bitmap = bitmap!!.asImageBitmap(), contentDescription = "Capa do álbum", modifier = Modifier.size(54.dp), contentScale = ContentScale.Crop)
    } else {
        TrackArtwork(null, size = 54.dp)
    }
}
