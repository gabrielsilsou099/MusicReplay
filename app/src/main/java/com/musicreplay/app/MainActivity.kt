
package com.musicreplay.app

import android.os.Bundle
import android.media.MediaPlayer
import android.net.Uri
import androidx.activity.ComponentActivity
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

private val Background = Color(0xFF101014)
private val Surface = Color(0xFF1C1C24)
private val Accent = Color(0xFFB69CFF)
private val Muted = Color(0xFFAAA8B5)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MusicReplayApp() }
    }
}

@Composable
fun MusicReplayApp() {
    var selected by remember { mutableStateOf(0) }
    val titles = listOf("Início", "Biblioteca", "Estatísticas", "Retrospectiva")
    Scaffold(
        containerColor = Background,
        bottomBar = {
            NavigationBar(containerColor = Surface, contentColor = Muted) {
                val icons = listOf(Icons.Default.Home, Icons.Default.LibraryMusic,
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
                0 -> HomeScreen()
                1 -> LibraryScreen()
                2 -> StatsScreen()
                else -> RecapScreen()
            }
        }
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
fun HomeScreen() {
    LazyColumn {
        item {
            ScreenHeader("Sua música em um só lugar", "Music Replay", "Sua biblioteca, do seu jeito.")
            Panel {
                Text("Conecte sua música", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("Conecte sua conta Spotify para importar playlists e começar a reunir suas estatísticas.", color = Muted)
                Spacer(Modifier.height(14.dp))
                Button(onClick = { }, colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black)) {
                    Icon(Icons.Default.Link, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Conectar Spotify")
                }
                Text("A integração será ativada na próxima etapa, após configurar as credenciais de desenvolvedor.", color = Muted, fontSize = 11.sp)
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
fun LibraryScreen() {
    val context = LocalContext.current
    var tracks by remember { mutableStateOf(listOf<Pair<Uri, String>>()) }
    var playingUri by remember { mutableStateOf<Uri?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        uris.forEach { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
        tracks = (tracks + uris.map { uri ->
            val name = runCatching {
                context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            }.getOrNull() ?: "Arquivo de áudio"
            uri to name
        }).distinctBy { it.first }
    }
    DisposableEffect(Unit) {
        onDispose { player?.release() }
    }
    Column {
        ScreenHeader("Coleção", "Biblioteca", "Seus arquivos de áudio locais.")
        Panel {
            Text("Arquivos do celular", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Spacer(Modifier.height(8.dp))
            Text("Selecione músicas armazenadas no aparelho para ouvi-las aqui.", color = Muted)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { picker.launch(arrayOf("audio/*")) },
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black)) {
                Icon(Icons.Default.FolderOpen, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Adicionar músicas")
            }
        }
        if (tracks.isEmpty()) {
            Panel { Text("Nenhum arquivo selecionado ainda.", color = Muted) }
        } else {
            LazyColumn {
                items(tracks.size) { index ->
                    val track = tracks[index]
                    Panel {
                        Text(track.second, color = Color.White, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                if (playingUri == track.first && player?.isPlaying == true) {
                                    player?.pause()
                                } else {
                                    player?.release()
                                    player = MediaPlayer().apply {
                                        setDataSource(context, track.first)
                                        setOnCompletionListener { playingUri = null }
                                        prepare()
                                        start()
                                    }
                                    playingUri = track.first
                                }
                            }) {
                                Text(if (playingUri == track.first && player?.isPlaying == true) "Pausar" else "Reproduzir")
                            }
                            TextButton(onClick = {
                                if (playingUri == track.first) {
                                    player?.release()
                                    player = null
                                    playingUri = null
                                }
                                tracks = tracks.filterNot { it.first == track.first }
                            }) { Text("Remover") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StatsScreen() {
    Column {
        ScreenHeader("Visão geral", "Estatísticas", "Os dados mais importantes, sem complicação.")
        Panel {
            Text("Este mês", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Metric("—", "tempo ouvindo")
            Spacer(Modifier.height(8.dp))
            Metric("—", "música mais tocada")
            Spacer(Modifier.height(8.dp))
            Metric("—", "artista mais ouvido")
        }
        Panel {
            Text("Rankings", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("Top músicas, artistas e álbuns serão calculados a partir do histórico importado.", color = Muted)
        }
    }
}

@Composable
fun RecapScreen() {
    Column {
        ScreenHeader("Sua história musical", "Retrospectiva", "Um resumo do que marcou cada período.")
        Panel {
            Text("Retrospectiva mensal", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("Veja como seu gosto musical mudou de um mês para o outro.", color = Muted)
        }
        Panel {
            Text("Retrospectiva anual", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("Seu artista do ano, suas músicas favoritas e o total de tempo ouvindo.", color = Muted)
            Spacer(Modifier.height(12.dp))
            Text("Ainda sem dados", color = Accent, fontWeight = FontWeight.SemiBold)
        }
    }
}
