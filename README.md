# Music Replay — Android starter

Primeiro esqueleto do aplicativo, feito em Kotlin + Jetpack Compose.

## Abrir
1. Extraia o ZIP.
2. Abra a pasta `MusicReplayAndroid` no Android Studio.
3. Aguarde a sincronização do Gradle.
4. Execute em um emulador ou aparelho Android.

## Estado atual
- Navegação inferior com quatro abas.
- Tema escuro.
- Telas iniciais para Início, Biblioteca, Estatísticas e Retrospectiva.
- Dados demonstrativos/zerados; ainda não há conexão real com Spotify nem reprodução local.

## Próximas etapas
1. Configurar autenticação Spotify com credenciais de desenvolvedor.
2. Importar playlists e metadados permitidos pela API.
3. Criar importador do histórico de reprodução exportado pelo usuário.
4. Implementar cálculos de rankings, minutos ouvidos e retrospectivas.
5. Implementar seleção e reprodução de arquivos locais com Media3.

Não coloque Client Secret do Spotify dentro do aplicativo Android. A autenticação deve seguir o fluxo recomendado pelo Spotify e qualquer segredo necessário deve ficar em um backend seguro.

## Compilação na nuvem
O arquivo `.github/workflows/android-build.yml` configura uma compilação de APK pelo GitHub Actions. Depois de enviar o projeto para um repositório GitHub, abra a aba **Actions**, execute **Build Android APK** e baixe o artefato `MusicReplay-debug` quando a compilação terminar.
