# Mapa de implementación — ruta viable + cómo exprimir cada función

> Las reglas generales vigentes están en `PROJECT_RULES.md`; este mapa es histórico y no sobrescribe las decisiones del 31-dic-2026.

**Fecha:** 21-dic-2026 (revisión 26-dic-2026: ver “Plan revisado 26-dic-2026” al final, con `docs/research/08-inventario-ampliado-usuario.md` y `09-matriz-interconexiones.md`). **Fuente de verdad de estado:** `FEATURE_INVENTORY.md`. Este documento responde *cómo* implementar y *cómo maximizar* cada función.
**Regla:** cada función tiene su ruta más eficiente (investigada 21-dic-2026) y una lista de mejoras para sacarle el mayor provecho.
**Leyenda esfuerzo:** 🟢 bajo · 🟡 medio · 🔴 alto. **Prioridad:** P1 (núcleo TagFlow) · P2 (alto valor) · P3 (complemento).
**Referencia de capturas AutomaTag:** `docs/research/10-automatag-capturas.md`.
**Texto a playlist y transferencias:** `docs/research/12-texto-a-playlist.md`.
**Privacidad en superficies externas:** `docs/research/13-privacidad-superficies.md`.

**Actualización de editor/IA:** las sugerencias NVIDIA son opt-in y revisables; las candidatas se enriquecen con portada/género/año, las portadas múltiples tienen snapshot binario y el lote cubre ReplayGain/copyright. **Identificación:** AudD es la ruta principal opt-in con token y consentimiento; AcoustID queda como legado explícito; la búsqueda textual Deezer/iTunes es una ruta separada de metadatos/previews, no fallback de C1. **N18** ya incluye UI offline de revisión, adaptador de biblioteca, selección manual, exclusión, diff y guardado local confirmado; OAuth para servicios externos sigue pendiente. **N17** agrega contexto DJ en memoria y política de permisos; la privacidad del baúl se extiende a letras, Glide, menús, ficha técnica, historial y logs. Todos estos cambios requieren build y tests de CI.

---

## Roadmap (de lo más difícil a lo más fácil, según lo pedido)

| # | Función | Sección | Ruta viable | Esfuerzo |
|---|---|---|---|---|
| 1 | IA audio (género/mood) | C2 | YAMNet TFLite (Java, sin NDK) | 🔴 |
| 2 | Huella acústica | C1 | fpcalc-android (Chromaprint) + AcoustID | 🔴 |
| 3 | Dedup por huella | C4 | Chromaprint + distancia Hamming | 🟡 |
| 4 | Editor tags + búsqueda online | A4/A2/A3 | jaudiotagger + MusicBrainz/Deezer/iTunes | 🟡 |
| 5 | Portadas | A5 | CAA → Deezer → iTunes | 🟡 |
| 6 | Letras online | B3 | LRCLIB (`/api/get` + duration) | 🟢 |
| 7 | Reproducción privada baúl | F3 | VaultDataSource + VaultPlaybackOrigin | 🟡 |
| 8 | Stats tipo Wrapped + UI | D2/D5 | Room + métricas Spotify-like | 🟡 |
| 9 | Scrobbling nativo | E2/E3 | ListenBrainz + Last.fm | 🟡 |
| 10 | SAF / renombrado / temas | A8/H3/G3 | DocumentFile / patrones / appthemehelper | 🟢 |
| 11 | Núcleo DJ IA 100 % en APK | DJ-A1–A4, B1–B6, C2, D1–D4 | Plan C determinista: Room + escaneo + tags + crossfade + loudness + Smart Mixes + Radar + Cápsula; reutiliza J1–J5, G1, B1/B2 | 🟡 |
| 12 | Clasificador local DJ IA | DJ-C1 | MediaPipe Tasks Audio + YAMNet (no `tflite-task-audio`); degradar a heurística si minSdk < 28 | 🔴 |
| 13 | Gestor de Pack DJ-LLM | DJ-PACK | `filesDir/models/`, barra de progreso, tamaño + checksum, borrado con confirmación; Plan C ya activo | 🟡 |
| 14 | LLM local A/B con fallback | DJ-LLM-A/B | GGUF 1.5B Q4_K_M (~1 GB) → 0.5B (~400 MB) → C; carga *lazy*, liberación en background, JSON estricto | 🔴 |
| 15 | Voz + STT opcional | DJ-V-A–E, DJ-V-STT | Silencio/Nota del DJ/stingers primero; Piper/Kokoro solo si compila limpio; nube desactivada; push-to-talk o texto | 🟡 |

**Apéndice DJ IA (filas 11–15):** se agrega al final del roadmap, pero **su orden de ejecución no es el de dificultad**: se rige por `docs/DJ_IA_PLAN.md` §4 — primero el núcleo dentro del APK, luego el Gestor del LLM (con Plan C desde el día 1) y por último la voz.

---

## A. Tag editor y metadatos

**Base existente:** `TagWriter.kt` (jaudiotagger, punto único de escritura), `AbsTagEditorActivity`, `AudioTagInfo` (`Map<FieldKey,String>`).

| ID | Función | Ruta viable (más eficiente) | Cómo exprimirla / completarla | Estado · Esfuerzo |
|---|---|---|---|---|
| A1 | Limpieza de títulos | jaudiotagger batch + regex (`TitleCleaner`, quita `(Official Video)`, `[LYRICS]`, `320kbps`, `HD`, `Official Audio`) | **Implementado**: botón «Limpiar títulos» en `BatchTagEditorActivity` con preview y undo por snapshot; patrones configurables queda como mejora | ✅ · 🟢 |
| A2 | Corregir artista | AcoustID fingerprint + coincidencia exacta del título y score ≥85% | Aviso revisable en el editor y revisión en lote con Aplicar/Descartar; los rechazos persisten en `ArtistMismatchDismissStore` y se filtran en escaneos posteriores. Sin escritura automática | ✅ · 🟡 |
| A3 | Álbum/año/track/disco | MusicBrainz release-group por MBID; fallback Deezer/iTunes | Auto-rellenar campos vacíos desde el mejor match; normalizar año/track | ✅/🟡 |
| A4 | **Editor avanzado** | jaudiotagger: campos existentes + ReplayGain (`TXXX:replaygain_track_gain`), BPM (`TXXX:TBPM`/`TBPM`), comment, custom (`FieldKey` extra) | **Batch + diff/preview + undo implementados** (`BatchTagEditorActivity`); el lote cubre título, artista, álbum, género, año, BPM, tonalidad (KEY), comentario y CUSTOM1–5. ReplayGain está en el editor individual; el lote agrega total de pistas/discos, discográfica y letrista, vaciado explícito y snapshots persistentes. Derechos de autor y ReplayGain de pista/álbum están disponibles en individual y lote, con limpieza explícita, preview y snapshots. La automatización tiene filtros, progreso, Saltar, cola de pendientes y sugerencias IA revisables | 🚧 · 🟡 |
| A5 | Portadas máxima calidad | CAA `coverartarchive.org/release/{mbid}/front-500` → Deezer `cover_xl` (1000px) → iTunes (600/1000px) | Cadena de fallback automática; resize; seleccionar imágenes incrustadas para eliminar; desde galería; snapshots binarios para restaurarla; cache disco TTL (pendiente, I5) | ✅ · 🟡 |
| A6 | Portadas artista/fondos/logos | Fanart.tv `webservice.fanart.tv/v3/music/{mbid}` (key gratis) | Requiere MBID; opcional; TheAudioDB respaldo | 💡 · 🟡 |
| A7 | Backup/undo de tags | Snapshot de tags antes de escribir en `BatchTagEditorActivity` | **Undo persistente implementado**: `TagSnapshotStore` (`filesDir/tag_undo.json`, JSON atómico) conserva campos, ausencias, ReplayGain y extras; se integra en backup, lote, automatización y editor individual; también incluye portadas binarias y está expuesto en Ajustes | ✅ · 🟢 |
| A8 | SAF Android 10+ | `TagWriter.writeTagsToFilesR` (`MediaStore.createWriteRequest` en R+); `SAFUtil` existe | Escribir por SAF cuando el path no es accesible (hoy solo el editor de letras usa SAF); plan B: fork `jaudiotagger-kt` | 🚧 · 🟡 |
| A9 | Previews de audio | Deezer `preview` 30s / iTunes `previewUrl` | Reproducir preview para confirmar el match antes de aplicar; reutilizado por recomendaciones online | ✅ · 🟢 |
| N15 | Recomendaciones online | Deezer/iTunes candidates + `OnlineRecommendationPlanner` | Semilla desde la canción actual, scoring por artista/título/duración y preview de 30 s; fallback local. Excluye baúl de seeds/candidatos/acciones online y respeta la preferencia de metadatos online. Full streaming y cuentas requieren proveedor oficial, SDK/OAuth y autorización | 🚧 · 🟡 |
| N16 | Transferencia de playlists | `PlaylistTransferPlanner` + `providerId` | Implementado en código: `ConnectorSyncService` (buildPlan solo lectura + execute dry-run/real), `PlaylistTransferProtocol` (matching 0.72, chunks Deezer/TIDAL 50, YouTube max 5), `TransferHttpClient`, `YouTubeDataClient`, `DeezerApiClient`, `TidalApiClient`, `ConnectorTokenStore` (Keystore AES/GCM), `ConnectorOAuthProtocol` + `ConnectorAuthServiceImpls` (Google/TIDAL PKCE, Deezer implícito), `ConnectorOAuthRouter`. Spotify Plan A (`SpotifyPlaylistProtocol`, `SpotifyWebApi`, `SpotifyPlaylistSyncService`, `SpotifySyncUi`) con scopes read/write y dry-run. UI: `PlaylistConnectorUi`, `PlaylistDetailsFragment`, `menu_playlist_detail.xml`, `pref_advanced.xml`. **Bloqueado externamente:** requiere credenciales/registro oficial (`RETRO_SPOTIFY_CLIENT_ID`, `RETRO_GOOGLE_CLIENT_ID`, `RETRO_DEEZER_APP_ID`, `RETRO_TIDAL_CLIENT_ID`); no se activa sin ellas. | 🚧 · 🔴 |
| N17 | Asistente/DJ transversal | `DjAssistantContextStore` + `DjAssistantPolicy` + integración en Main/editor/identificación/baúl/sesiones | Contexto en memoria, permisos por superficie, pista actualizada por MusicService y reinicio de privilegios al salir. `MainActivity` centraliza `OPEN_VAULT`, las sesiones delegan ahí y `StatsFragment` usa la misma política; la política respeta autorización de red. Falta completar acciones y validación CI/dispositivo | 🚧 · 🟡 |
| N18 | Playlists desde texto/CSV/JSON | `PlaylistDraftImportActivity` + `PlaylistDraftParser` + `PlaylistDraftMatcher` + `PlaylistDraftLibraryAdapter` | UI offline con edición, selección manual, exclusión, diff y guardado local confirmado; el adaptador excluye baúl/IDs sintéticos y el matcher envía ambigüedades a revisión. Falta validación CI/dispositivo y escritura remota con OAuth | 🚧 · 🟡 |

**Pipeline A (orden):** tags locales → si faltan, huella (C1) → MusicBrainz por MBID → CAA → confirmar usuario → `TagWriter.writeTagsToFiles` + `MediaScannerConnection.scanFile`.

---

## B. Letras

**Base existente:** `LyricsFragment` + `LrcView` (LRC sync), `LyricUtil` (tag embebido + archivo `.lrc`), `LrclibService` (activo) y `LyricsService.kt` (código muerto).

| ID | Función | Ruta viable | Cómo exprimirla / completarla | Estado · Esfuerzo |
|---|---|---|---|---|
| B1 | Letras embebidas | Leer `FieldKey.LYRICS` (USLT/©lyr) | Ya funciona; mostrar origen (tag vs archivo vs online) | ✅ · 🟢 |
| B2 | Sincronizadas | LRC/SYLT vía `LrcView` | Ya funciona; resaltar línea actual + click para seek | ✅/🚧 · 🟢 |
| B3 | **Descarga online** | **LRCLIB** `GET /api/get?artist_name&track_name&album_name&duration` (duration = desambiguador ±2s); fallback `/api/search`. Header `User-Agent` para más límite | **Implementado**: `LrclibService` + `MetadataRepository.fetchLyrics` + botón «Buscar metadatos» en el editor; quedan `lyricsfile` YAML con `hasWordSync` (karaoke) y la caché | ✅ · 🟢 |
| B4 | Edición manual | Ya existe (normal + sync) | Pegar desde portapapeles; editar LRC | ✅ · 🟢 |
| B5 | Traducciones | Experimental (NetEase) — **legalidad dudosa** | Marcar experimental o excluir; no bloquear | 💡 · 🟢 |

**Notas LRCLIB:** sin key; ~45/min genérico, ~90/min con User-Agent, ~180/min con `Lrclib-App-Id` (registrar app es opcional y el ID no es secreto). `429` + `Retry-After` (esperar + jitter). `instrumental=true` es respuesta válida.

---

## C. Identificación de audio (el núcleo "WAU" de TagFlow)

| ID | Función | Ruta viable | Cómo exprimirla / completarla | Estado · Esfuerzo |
|---|---|---|---|---|
| C1 | **Identificación por audio** | **`AuddService`** (`api.audd.io`, multipart con token y consentimiento) → metadatos; **AcoustID** queda solo como proveedor legado explícito | Subida opt-in, límite 10 MB, sin reintentos automáticos y bloqueo del baúl antes de red. Sin configuración se pide AudD o AcoustID; no hay fallback textual en C1. Toda coincidencia requiere revisión antes de escribir. Falta prueba con token y dispositivo | 🚧 · 🔴 |
| C2 | **IA (género/mood/instrumentos)** | **MediaPipe Tasks Audio** `com.google.mediapipe:tasks-audio:1.5.0` + YAMNet `yamnet.tflite` (~4 MB, 521 clases AudioSet). Modelo **descargable** (`AudioModelDownloader` → `filesDir/models/`, SHA-256 verificado; no va en el APK) | **Implementado**: `AudioTagService` + `YamnetLabelMap` + botón «Analizar audio con IA» en el editor y descarga en Ajustes → DJ IA; minSdk 28 (degrada con aviso en <28) | ✅ · 🔴 |
| C3 | Reconocimiento del entorno | `AudioRecord` (mic) o `AudioPlaybackCapture` (API 29+) | Botón "reconocer" que graba ~10s; permiso `RECORD_AUDIO`; opt-in | 💡 · 🔴 |
| C4 | Dedup por huella | Chromaprint (C1) + **distancia Hamming** entre fingerprints (`FingerprintDecoder`, umbral 0.30) | **Implementado**: `DuplicateScanRepository` + `DuplicateScanActivity` (menú ⋮), cancelación cooperativa; nunca borra ni mueve (Regla 9) | ✅ · 🟡 |
| C5 | Archivos sin metadata | Flujo C1→AcoustID→MB para "no match" | **Implementado**: `AudioIdentifyActivity` encola los "sin coincidencia" en `PendingTagQueueRepository` (JSON atómico, tope 500), muestra la bandeja persistente y abre el editor; mantener presionada quita con confirmación. **Automatización cableada**: `TagAutomationActivity` desde Identify, con candidatas, umbral, filtros, progreso, Saltar, backup y deshacer; las no coincidencias quedan en la cola C5; la automatización permite abrir pendientes y pedir una sugerencia IA revisable por fila. **Escritura automática opt-in**: `TagAutoWritePolicy` + `TagAutoWriteSettingsStore` + `PendingTagRetryWorker` completan solo campos vacíos con coincidencias ≥ umbral (piso 85 %, tope por corrida), excluyen IA y baúl, guardan backup/undo y derivan fallos a revisión manual; switch con confirmación y estado de última corrida en `TagAutomationActivity` | ✅ · 🚧 · 🟡 |
| C6 | Artista erróneo | AcoustID identifica por huella; discrepancia de artista solo si coincide título y score ≥85% | Sugerir artista alternativo en el editor y esperar confirmación; el Apply automático bloquea discrepancias claras y las deriva a pendientes | 🚧 · 🟡 |

**Dependencias C (a agregar):**
- `implementation("com.github.QuickLyric:fpcalc-android:1.0.1")` — **integrado** (JitPack ya está en `settings.gradle.kts`).
- `implementation("com.google.mediapipe:tasks-audio:1.5.0")` — **integrado** (reemplaza al obsoleto `tensorflow-lite-task-audio:0.4.4`, estancado desde jul-2023).
- Modelo `yamnet.tflite` **descargable en runtime** (`AudioModelDownloader` → `filesDir/models/`, verificado SHA-256; NO va en assets del APK), con `androidResources { noCompress("tflite") }` por si se empaqueta.
- ABI: filtrar a `arm64-v8a` (+`armeabi-v7a`) para no inflar el APK.

---

## D. Estadísticas / Wrapped (exprimir al máximo)

**Base:** `play_events` (J1-J5 hechos). **Metricas a sumar inspiradas en Spotify Wrapped 2024/2025:**

| Métrica | Cómo se mide (Spotify) | En nuestro caso |
|---|---|---|
| Top canciones | listens >30s, sin ponderar duración | `play_events` completed/ms_played ≥30s |
| Top artistas | **streams ponderados** (primario > feat.) | ponderar por posición en artista |
| Top álbumes | escuchó ≥70% de pistas + uniformidad | agrupar por album, % de pistas |
| Top géneros | score por género (tags) | `play_events.genre` ya se guarda al abrir el evento (`PlayEventRecorder` + MediaMetadataRetriever; auditoría 21-dic); usar C2 IA o MusicBrainz como fallback |
| Minutos | tiempo real (en minutos + días) | ya existe; mostrar también en días |
| Rachas (streak) | días consecutivos | calcular de `started_at` |
| Días notables | "Archive": día más escuchado, más descubrimiento | detectar picos por día |
| Evolución musical | fases por género/década | distribución por año/década de los audios |
| Novedades | artistas/álbumes nuevos del año | first-play por artista |
| Heatmap | hora/día de más escucha | histograma por hora |

| ID | Función | Ruta viable | Mejoras | Estado · Esfuerzo |
|---|---|---|---|---|
| D2 | Wrapped completo | Room SQL sobre `play_events` + tarjetas Material3 | **Implementado** (selector de período, tops, top géneros, transiciones); sumar rachas, heatmap, novelty, álbumes (70%), minutos-en-días; **armonizar UI con tema RetroMusicPlayer** (no injertado) | ✅ · 🟡 |
| D5 | Exportar | `StatsCardExporter` (PNG) + `StatsDataExporter` (CSV/JSON) implementados | Varias tarjetas (story vertical) | ✅ · 🟢 |
| D6 | Stats desde ListenBrainz | `api.listenbrainz.org/1/stats/user/{u}/artists?range=month` | Combinar local + LB si conecta cuenta | 💡 · 🟡 |

**UI/estética (pediste armonizar):** usar los mismos `?attr/` y componentes que el resto de RetroMusicPlayer (MaterialCardView, colores del tema, `appthemehelper`). Evitar looks "pegados". Investigar patrones Spotify/Apple Music: tarjetas grandes, tipografía display, color por álbum, transiciones suaves.

---

## E. Scrobbling

| ID | Función | Ruta viable | Mejoras | Estado · Esfuerzo |
|---|---|---|---|---|
| E1 | Pano Scrobbler | Broadcasts `com.android.music.*` (ya pasivos) | Verificar en dispositivo; agregar extras (albumArtist, trackNumber) | ✅/📐 · 🟢 |
| E2 | Last.fm nativo | `auth.getMobileSession` + `track.scrobble` (api_sig MD5) | Requiere API key + login usuario; session en Keystore | ✅ · 🟢 |
| E3 | ListenBrainz | `POST api.listenbrainz.org/1/submit-listens` (Token) | **Recomendado** (gratis, stats); token del usuario | ✅ · 🟢 |
| E4 | Cola offline | JSON atómico en `filesDir` (tmp+rename), sin WorkManager; tope 500, 14 días, backoff 60 s→30 min | Implementado (`ScrobbleQueueRepository` + `ScrobbleDispatcher`) | ✅ · 🟢 |
| E5 | Privacidad baúl | `ScrobbleDispatcher` consulta `shouldScrobble` antes de encolar | Opt-in reforzado en Ajustes → Scrobbling | ✅ · 🟢 |

---

## F. Baúl privado

| ID | Función | Ruta viable | Mejoras | Estado · Esfuerzo |
|---|---|---|---|---|
| F1 | Importar | SAF + `VaultRepository.addToVault` (hecho; árbol + multi-archivo) | Mover (no solo copiar) con confirmación; progreso | ✅ · 🟢 |
| F2 | Ocultar | `filesDir/vault` (hecho) | **Cifrado at-rest** Jetpack Security/Tink + Keystore (fase 2) | 🚧 · 🟡 |
| F3 | **Reproducción privada** | Implementado: `VaultSong` + `VaultPlaybackOrigin` + `Song.playbackUri()` en `RetroExoPlayer`/`CrossFadePlayer`/`MusicService`; cola desde `vault_items`; picker con reproducir todo/aleatorio | Falta metadata genérica en notificación/MediaSession/lockscreen (fase 2, con cifrado F2); widgets/recents limpios | ✅ · 🟡 |
| F4 | Acceso oculto | 3 toques (modo privado stats) + long-press (baúl) (hecho) | — | ✅ · 🟢 |
| F5 | Stats separadas | `includeVault` (hecho) | — | ✅ · 🟢 |
| F6 | Backup/export | Export cifrado | Riesgo al desinstalar; documentar | 💡 · 🟡 |
| N12 | Fugas del baúl en superficies externas | `VaultPresentationPolicy` + `Song.isVaultContent()` + presentación genérica | MediaService, Android Auto, notificaciones, lockscreen, Drive Mode, widgets, recents, letras, Glide, menús y ficha técnica usan presentación sanitizada o bloqueo; historial/play count/salud excluyen IDs sintéticos. Se agregaron filtros en duplicados/clusters, purga de cachés con rutas privadas, guards canónicos en editors/writer, logs sin rutas, rechazo/purga de la cola de etiquetas y exclusión de bases/cachés sensibles en backup/data extraction. `IdentifyRepository`, los overloads tipados de `MetadataRepository` y `LyricsFragment`/`LyricsOrchestrator` detectan rutas canónicas y fallan cerrados cuando no pueden verificar el contexto. `Song.isVaultContent(context)` centraliza la policy y también protege player, diálogos de detalle/compartir, `ShareInstagramStory`, recomendaciones, importación de playlists y `DjSessionActivity`. Caché/logs de terceros y validación en dispositivo siguen pendientes | 🚧 · 🔴 |
| N13 | Centro de tareas único | `TaskCenter` + `TaskHandle.awaitActive()` | Pausa/reanudación sin bloqueos al finalizar; `CancellationException` detiene el trabajo si la tarea se completa o falla externamente. Regresiones locales agregadas, pendientes de CI/dispositivo | 🚧 · 🟡 |
| N14 | Privacidad y corte de red | `NetworkPolicy` + `NetworkPolicyInterceptor` + `OkHttpClient.Builder.withNetworkPolicy()` | `network_metadata_enabled` (default `true`) bloquea antes de la red los clientes HTTP de la app fuera del POC de YouTube, incluidos scrobbling, IA, modelos, letras, portadas y Glide; `LrcUtils` cubre `HttpURLConnection`. Fallo cerrado si no se puede leer la preferencia. Pendiente CI/JUnit/dispositivo, SDKs de terceros y POC de YouTube | 🚧 · 🟡 |

---

## G/H/I (resumen)

- **G (reproductor/biblioteca existentes):** no romper. G5 EQ interno = oportunidad (`android.media.audiofx.Equalizer` + `audioSessionId`).
- **H3 renombrado:** patrones estilo AutomaTag (`%track% - %title%`), no destructivo, con preview.
- **G3/temas:** RetroMusicPlayer usa `appthemehelper` (26 estilos Now Playing + Material You). **Última opción:** crear temas nuevos basados en los existentes o nuevos; el sistema ya soporta accent color + dynamic color.
- **I4 rate limiter:** interceptor OkHttp con backoff + jitter (AcoustID 3/s, MB 1/s, LRCLIB ~45-90/min). **I5 cache:** disco con TTL (letras/portadas/MBID).

---

## Y. YouTube (POC opt-in, aislado por flavor)

| ID | Función | Ruta viable (más eficiente) | Cómo exprimirla / completarla | Estado · Esfuerzo |
|---|---|---|---|---|
| Y1 | Descarga de música desde YouTube | NewPipe Extractor v0.27.1 (JitPack, sin API key) solo en flavor `normal`; `fdroid` sin código ni dependencia (hooks `isYouTubeDownloadAvailable()`/`launchYouTubeDownload()` no-op y stubs en `donottranslate.xml`) | POC aislado por flavor: `YouTubeDownloadActivity`, `YouTubeDownloadService` (foreground `dataSync`, notificación de progreso), `YouTubeSearch`, `YouTubeInputParser` (texto, `watch?v=`, `youtu.be`, `/shorts/`, `/embed/`, `/live/`, `music.youtube.com`), `YouTubeLibraryScanner` (`.part` → MediaStore/biblioteca), cola secuencial con reintentos y backoff (403/PoToken no se reintenta), calidades best/high/medium/low/opus, compartir por ACTION_SEND y opt-in en Ajustes › Avanzado (`youtubeDownloadEnabled`). El workflow `build-apk.yml` compila `normal` y `fdroid` y corre `testNormalDebugUnitTest` (tests JVM puros del parser, nombres y política de reintentos en `app/src/testNormal`). Motor real: NewPipe (yt-dlp/ffmpeg solo README). Pendiente: validación en dispositivo (T10) y permiso POST_NOTIFICATIONS | 🚧 · 🟡 |

---

## J. DJ IA — ruta de implementación

**Fuente de verdad de estado:** `FEATURE_INVENTORY.md` → «J. DJ IA». **Diseño completo y matrices A/B/C:** `docs/DJ_IA_PLAN.md`.
**Hardware objetivo:** 8 GB RAM física (swap = red de seguridad, **no** RAM de cómputo), ~50 GB libres, offline-first.
**Regla de orden:** núcleo 100 % dentro del APK → Gestor del LLM → voz (ver §4 del plan).

| ID | Función | Ruta viable (más eficiente) | Cómo exprimirla / completarla | Estado · Esfuerzo |
|---|---|---|---|---|
| DJ-A1 | Crossfade | C: `fadeOut`/`fadeIn` sobre Media3 existente (G1); A: doble instancia + rampa; B: `AudioProcessor` con *skip silence* | Crossfade fijo ya existe (`CrossFadePlayer`); falta adaptar por silencios; no tocar notificación/MediaSession; B evita segunda instancia | 🚧 · 🟡/🔴 |
| DJ-A2 | BPM / key / LUFS | C: tags ID3/Vorbis + energía por densidad/pico; B: ventana 30–45 s; A: DSP en background | Tabla `dj_audio_features` creada (migración 26→27, vacía); falta el cálculo y persistir al escanear; muestrear para bibliotecas grandes | 🚧 · 🟡 |
| DJ-A3 | Álbumes continuos | Regla por `album`+`disc`: sin crossfade dentro del álbum | Añadir heurística para Live/DJ set/conceptual | 💡 · 🟢 |
| DJ-A4 | Silencios e intro/outro | Umbrales fijos como default; marcadores en metadata, nunca borrar audio | A/B: umbrales configurables y marcadores editables | 💡 · 🟢 |
| DJ-B1–B2 | Bloques + Smart Mixes | Bloques locales y scoring ponderado; metadata desconocida neutral | `DjSessionActivity`: perfiles gym/madrugada/enfoque/fiesta, filtros de género/década/BPM/mood; idioma pendiente. Enriquecimiento manual: MusicBrainz→iTunes→Deezer, AcoustID, YAMNet local y NVIDIA AI opt-in; build pendiente | 🚧 · 🟡 |
| DJ-B3–B4 | Similitud + anti-fatiga | B: scoring ponderado; C: aleatorio inteligente; anti-fatiga como filtro final | Scoring básico por energía y regla anti-fatiga en `DjIaEngine.buildMix`; faltan vectores y UI; no repetir artista/álbum seguido, balancear duración | 🚧 · 🟡 |
| DJ-B5–B6 | Controles en vivo + curaduría temporal | Cuatro botones deterministas; planificador de duración y momento del día | `DjIaEngine.applyLiveCommand` y `maxMinutes` en el motor; faltan botones UI y planificador por momento del día; texto libre solo con LLM | 🚧 · 🟢 |
| DJ-C1 | Clasificador local | MediaPipe Tasks Audio + YAMNet (4,13 MB, log-mel interno) | **Implementado y cableado**: `AudioTagService` + `AudioModelDownloader` + botón «Analizar audio con IA» en el editor y descarga en Ajustes → DJ IA; minSdk 28 → degrada con aviso en <28; mood = beta | ✅ · 🔴 |
| DJ-C2 | Versiones/duplicados | Regex Live/Acoustic/Remix + bitrate; reutilizar huella C1/C4 si ya está cableada | `DjIaEngine.detectVersion` + dedup C4 (`DuplicateScanRepository`); falta clustering de audio; cuarentena/informe, jamás borrado automático (Regla 9) | 🚧 · 🟢 |
| DJ-D1–D3 | Perfil + Radar + Rescate | Room sobre `play_events` (J1/J2), `StatsRepository` (J3); radar solo reporta | Perfil: eventos y stats listos (`play_events` guarda género y duración; auditado 21-dic), faltan pesos aprendidos; radar y sesión de rescate no implementados; `in_vault` respetado | 🚧 · 🟡 |
| DJ-D4 | Modo Cápsula | ZIP/JSON local con Antes vs Después, playlists DJ, reglas de renombrado, perfil | Reutilizar patrón de backup (A7/F6) sin nube | 💡 · 🟢 |
| DJ-PACK | Gestor de Pack DJ-LLM | Descarga a `context.filesDir/models/` con progreso, tamaño + SHA-256 y borrado confirmado | **Implementado** (`LlmPackManager` + `DjIaSettingsFragment`); modelo **no quemado en APK**; conservar versión anterior hasta validar | ✅ · 🟡 |
| DJ-LLM-A/B | LLM descargable | Qwen2.5-1.5B / Gemma 3 1B-it Q4_K_M (~1 GB) → 0.5B (~400 MB) → C | **Implementado** (`LlmDjAdapter` + `llama-android 0.1.1`, arm64-v8a, gate 2,5 GB, fallback 0.5B y C); modelos se descargan; carga *lazy*, JSON estricto en B; falta UI de curaduría | ✅ · 🔴 |
| DJ-V-A–E / STT | Voz | E (silencio) + D (Nota del DJ) + A (stingers) primero; B solo si compila limpio; C desactivada con key del usuario | Regla estricta: 0 % robótica por defecto; push-to-talk o campo de texto, nunca escucha continua | 💡 · 🟡 |

### Hallazgos críticos para DJ IA

1. **MediaPipe Tasks Audio > `tensorflow-lite-task-audio`.** La dependencia `org.tensorflow:tensorflow-lite-task-audio:0.4.4` está estancada desde **12-jul-2023**; la ruta mantenida es `com.google.mediapipe:tasks-audio` con YAMNet oficial (4,13 MB, calcula log-mel internamente). Afecta DJ-C1. Ojo: `tasks-audio` exige **minSdk 28** mientras el APK de referencia declara **minSdk 24** (I6) → degradar a la heurística del Plan C en versiones menores, sin subir `minSdk` sin justificación.
2. **AcoustID exigirá `user key` desde 1-ene-2027** (error 21 `user_key_required`, headers `Acoustid-App-Key`/`Acoustid-User-Key`). Si DJ IA reutiliza identificación/huella (DJ-C2 o álbumes continuos), el **onboarding de keys del DJ IA** debe soportar pegar la key del usuario antes de esa fecha y guardarla fuera de logs; sin key, seguir con metadata local y Plan C.
3. **El LLM no se quema en el APK.** Va como Pack DJ-LLM descargable a `context.filesDir/models/`; el APK se mantiene ligero (~19,5 MB según I6). Toda descarga lleva barra de progreso, verificación de tamaño/checksum y botón para eliminar y liberar espacio, con confirmación (Regla 9). Plan C garantiza que la función exista desde el día 1 sin pack.
4. **PANNs CNN14 LiteRT (162 MB) queda fuera por defecto:** exige GPU delegate (XNNPACK rechaza fp16), log-mel en host y pesos CC-BY-4.0; no confundir con el pack LLM ni incluirlo en la descarga inicial.

Fuente de estos hallazgos: `docs/PLAN_BC_FUNCIONES_DIFICILES.md` (verificado 21-dic-2026).

---

## Principios transversales (aplican a todo)

1. **Solo añadir, no romper** (Regla 7): nuevas pantallas/servicios/preferencias; tocar lo existente solo si es imprescindible.
2. **Privacidad** (Regla 8): baúl nunca filtra; IA opt-in; stats pública por defecto.
3. **Nada se borra sin confirmación** (Regla 9): cuarentena/backup.
4. **Rate limits + cache** (I4/I5): interceptor central + caché por MBID/track.
5. **Verificar antes de "hecho"** (Regla 10): compilar en CI, migraciones Room probadas, probar red offline.
6. **UI armonizada:** mismos attrs/componentes/tema que RetroMusicPlayer; nada "injertado".

## K. Experiencia y personalización

| ID | Función | Ruta viable (más eficiente) | Cómo exprimirla / completarla | Estado · Esfuerzo |
|---|---|---|---|---|
| UX1 | Bandeja de actividad dentro de la app | Historial local acotado, persistido atómicamente y accesible desde el menú principal | Implementado: `AppActivityRepository`/`AppActivityKind` (`BACKUP_COMPLETED/FAILED`, `SCROBBLE_SENT/FAILED`), `AppActivityCategory` + `category()` + `AppActivityPreferences` (todas activas por defecto), `record()` no persiste categorías desactivadas y `entries()` filtra; `AppActivityDisplay`; `AppActivityActivity` preferencias multi-choice; `BackupHelper.createBackup` registra éxito/fallo; `ScrobbleDispatcher` con `activityRepository` opcional; strings `strings_ux1.xml`; tests en `AppActivityRepositoryTest`/`AppActivityDisplayTest`. | ✅ · 🟡 |

---

## Plan revisado 26-dic-2026 (investigación ampliada del usuario + matriz de alianzas)

**Fuentes:** `docs/research/08-inventario-ampliado-usuario.md` (inventario ampliado verificado) y `docs/research/09-matriz-interconexiones.md` (10 alianzas A–K + DJ-IA). **Estado de las funciones:** `FEATURE_INVENTORY.md` (anexo 26-dic con N1–N14, K1–K3, B6).

| Fase | Qué entra | IDs | Notas de arquitectura |
|---|---|---|---|
| **1. Base segura** | Tests base (TitleCleaner, anti-fatiga, scrobble, migraciones Room); **A8 restaurar original SAF (hecho + CI verde)**; **I3 suite tests (hecho + CI verde, 547 tests / 0 fallos)**; A7; **N13 centro de tareas**; **F3** metadatos genéricos; **F6** validar backup cifrado; **F1** mover al baúl con confirmación y borrado verificado; **F4** PIN/biometría/`FLAG_SECURE` | I3, A7, A8, N13, F3, F6, F1, F4, N12 | I3 y A8 completados y verificados en CI (run 52082697701). Room v29 → migración 29→30 para `origin`/`source` y `healthFlags` si aplica; `PipelineEventBus` (a crear); tests de fuga del baúl. **N2–N4 en paralelo** como módulo/flavor opcional. |
| **2. Victorias rápidas** | N3 importación asistida; “más como esta” y controles DJ en reproductor; E1 aviso doble scrobble; A2 persistir descartes; **DjAdaptiveCrossfade cableado en CrossFadePlayer** con opt-in y fallback; **AmbientSceneController implementado como clase pura, todavía sin conectar currentVolumeFactor()** | K1–K3, N3, DJ-B3, DJ-B5, E1, A2, DJ-A1 | DjAdaptiveCrossfade.kt (clase pura, testeable JVM) y AmbientSceneController.kt (clase pura) ya existen. Falta: pasar marcadores reales de SilenceDetector en crossFade, aplicar currentVolumeFactor() en AudioManagerPlayback, y validar en dispositivo. `DjSessionState` compartido entre DjSessionActivity/MusicService/CrossFadePlayer; `StagingAssetDraft` para la ingesta. N3/T2–T4: diálogo conectado al selector del baúl, dedup SHA-256 (baúl/lote/MediaStore), destino baúl o biblioteca y `LibraryImportRepository` con MediaStore Q+ + fallback pre-Q; originales conservados. Pendiente build/tests/dispositivo. |
| **3. Análisis** | Extender `dj_audio_features` con `analyzer_version`; loudness R128 (N6) aplicada al reproducir; key (libKeyFinder/beatsense); BPM; silencios; `healthFlags` y `CanonicalWorkId` | N6, DJ-A2, DJ-A4, D3, N1, C4 | `TrackAssetId` vs `CanonicalWorkId` para Wrapped/dedup; `HttpRateLimiter` + `MetadataDiskCache` con TTL. |
| **4. IA** | `LlmEngine` + Qwen3.5 0.8B/2B candidato con rollback; **B6 traducción**; N10 peticiones en texto; N8 aprendizaje local; N11 explicación | DJ-PACK, DJ-LLM, B6, N10, N8, N11 | `LyricsTranslator` con capa secundaria `lyricsSha256+targetLang+modelo`; liberar LLM en background; validación estricta de líneas/timestamps. |
| **5. Avanzado** | Embeddings (Suzu/CLAP/MERT), N9 voz del DJ (sherpa-onnx/Piper), beat-matching, C3 entorno, N5 romanización/compartir; G5 solo si se confirma | N9, C3, N5, G5 | Modelos Suzu/Essentia no comerciales: solo referencia si hay uso comercial. Audio fingerprint/entorno requiere otro servicio que AcoustID. |

**Decisiones confirmadas el 26-dic-2026:** runtime LLM en llama.cpp/GGUF con interfaz `LlmEngine` (MediaPipe LLM Inference deprecado → LiteRT-LM, verificado); Qwen2.5-1.5B/0.5B estables y Qwen3.5 0.8B/2B Apache-2.0 como pack candidato con rollback; **traducción multicapa/multimotor** (Qwen 0.5B, Qwen3.5 candidato, ML Kit fallback liviano, remoto/diccionario opcional) detrás de `LyricsTranslator`/`LlmEngine`; **G5 ecualizador reabierto el 31-dic** (se puede implementar con las reglas técnicas y de privacidad; el panel del sistema sigue como alternativa); **YouTube aislado en flavor/módulo opcional** (`full` con descarga / `foss` sin ella, fuera de tienda); B5 = letras remotas y B6 = traducción; K1–K3 = subflujo de ingesta del bloque Y; UI en Views/XML con chips/hojas inferiores, 48 dp, TalkBack, reducir movimiento y alternativa accesible a gestos ocultos.
