# Inventario de funcionalidades — RetroMusicPlayer + TagFlow

**Fecha:** 20-dic-2026 (mapa de implementación: 21-dic-2026; auditoría funcional: 21-dic-2026 → `docs/AUDIT_FEATURES.md`)
**Estado:** vivo. Toda idea nueva se agrega acá antes de implementarse.
**Ruta viable + cómo exprimir cada función:** ver `docs/IMPLEMENTATION_MAP.md` (investigación 21-dic-2026, roadmap de lo más difícil a lo más fácil).
**APK de referencia localizado:** `/public/projects/TagFlow/AutomaTag.apk (2)` — ver `docs/APK_NOTES.md` (package `com.fillobotto.mp3tagger`, v2.2.4.16).
**Leyenda de estado:** 💡 idea · 📐 diseño · 🚧 en curso · ✅ hecho · ⛔ bloqueado · 🅿️ parking (excluido por ahora)

---

## A. Tag editor y metadatos

| ID | Función | Descripción | Estado | Principal | Alternativas | Notas |
|---|---|---|---|---|---|---|
| A1 | Limpieza de títulos | Quitar “Official Video”, “320K”, “HD”, sufijos basura | ✅ | `TitleCleaner` (lote) | jaudiotagger batch | **Auditado y completado 21-dic**: limpieza automática en el editor por lotes (botón «Limpiar títulos», preview + undo, `util/TitleCleaner.kt`). Los 606 cambios de Music2 se habían hecho con scripts TagFlow externos |
| A2 | Corrección de artista | Detectar artista equivocado y corregir | 🚧 | AcoustID + MusicBrainz | IA de audio | **Avance**: el editor marca una posible discrepancia si AcoustID devuelve ≥85% y coincide el título; requiere confirmación, no guarda tags y registra solo un aviso genérico en Actividad. Falta la revisión en lote. 47 conflictos en Music2 |
| A3 | Corrección de álbum/año/track/disco | Completar y normalizar | ✅ | MusicBrainz | Deezer/iTunes | **Auditado 21-dic**: edición manual en `SongTagEditorActivity`/`AlbumTagEditorActivity` + año desde MusicBrainz (`MetadataRepository`). 654 metadatos seguros aplicados |
| A4 | Editor de tags avanzado | Batch, diff/preview, undo, ReplayGain, BPM, comment, custom | ✅ | jaudiotagger (`TagWriter.kt`) | — | Batch + preview + undo cubren título, artista, álbum, género, año, BPM, comentario y cinco slots `CUSTOM1`–`CUSTOM5`, también disponibles en el editor individual. Metadatos, huella y análisis IA tienen botones visibles en el editor. **ReplayGain implementado en el editor individual (23-dic)**: campos `replayGainTrackGain`/`replayGainTrackPeak` (`AbsTagEditorActivity`/`SongTagEditorActivity`), 2 `TextInputLayout` en `activity_song_tag_editor.xml`, `strings_replaygain.xml`, `util/ReplayGainFormatter.kt` (`Locale.ROOT`, preserva el signo), `AudioTagInfo.replayGainExtraValues`, `TagWriter.escribirCamposReplayGain` (frame TXXX con descripción en ID3v2 + comentario Vorbis; valor vacío no escribe ni borra; MP4/WAV no se toca) y lectura por descripción en `readTagFieldString` (recorre frames `TXXX`). Tests `ReplayGainFormatterTest` (17 casos). **Verificación CI**: run `51228422033` (commit `013aeb26`), build debug + tests unitarios en verde; APK `RetroMusicPlayer-replaygain-sylt-debug-013aeb26.apk`. «Editar tags de varios» accesible desde la selección múltiple |
| A5 | Portadas en máxima calidad | Cover Art Archive → Deezer → iTunes → Fanart.tv | ✅ | CAA | Deezer 1000px, iTunes 1000px | **Cableado 21-dic**: `CoverArtService.fetchBestCover` (CAA `front-500` → Deezer `cover_xl` → iTunes `1000x1000bb`, valida con HEAD/GET sin cargar la imagen) y el botón «Buscar metadatos» la carga al editor con el pipeline Glide+paleta existente. Fanart.tv/TheAudioDB (A6) sigue pendiente |
| A6 | Portadas de artista/fondos/logos | Fanart.tv, TheAudioDB | 💡 | Fanart.tv | TheAudioDB | Requiere MBID |
| A7 | Backup/undo de tags | Snapshot antes de escribir; restaurar | 🚧 | Snapshot en editores y lote | JSON backups TagFlow | Undo por archivo en lote y en el editor individual (`AbsTagEditorActivity` + menú «Deshacer»). El backup externo/restauración portátil de solo tags sigue pendiente |
| A8 | SAF para Android 10+ | Escribir tags en archivos no accesibles por path | 🚧 | DocumentFile/SAF | MediaStore | `writeTagsToFilesR` soporta origen físico o URI mediante `AudioTagInfo.fileUris`, cache privado con nombre único y copia confirmada al URI. Queda validar SAF directo fuera de MediaStore y DocumentFile en dispositivo |
| A9 | Previews de audio | 30 s Deezer/iTunes | 💡 | Deezer | iTunes | Útil para confirmar match |

## B. Letras

| ID | Función | Descripción | Estado | Principal | Alternativas | Notas |
|---|---|---|---|---|---|---|
| B1 | Letras embebidas | USLT / `©lyr` | ✅ | TagFlow scripts | jaudiotagger | 928/1270 |
| B2 | Letras sincronizadas | SYLT / LRC | ✅/🚧 | LRCLIB + parseo ID3 SYLT | Megalobiz, Musixmatch | Archivos `.lrc` y `FieldKey.LYRICS` funcionan. `LyricUtil.getEmbeddedSyncedLyrics` lee frames `SYLT`, decodifica encoding y convierte timestamps a LRC. **SYLT escritura (23-dic)**: `TagWriter.actualizarSylt` solo actúa si `FieldKey.LYRICS` cambió y el tag es ID3v2 — con timestamps LRC escribe via `SyltTagCodec.write` (v2.4 UTF-8, v2.3 UTF-16 con BOM por línea, `contentType=1`, `timestampFormat=2`, idioma 3 letras default `und`); sin timestamps borra el SYLT previo. Nuevos `util/SyltEncoder.kt` (`parsePayload`/`encodeLrc`) y `util/SyltTagCodec.kt`; tests `SyltEncoderTest` (9 casos) y `SyltTagCodecTest` (8 casos). Queda validar con MP3 reales v2.3/v2.4. **Verificación CI**: run `51228422033` (commit `013aeb26`), verde; APK `RetroMusicPlayer-replaygain-sylt-debug-013aeb26.apk` |
| B3 | Descarga online | `LyricsService.kt` sin usar | ✅ | LRCLIB | lyrics.ovh, Megalobiz | **Cableado 21-dic**: `LrclibService` + `MetadataRepository.fetchLyrics` + botón «Buscar metadatos» en `SongTagEditorActivity` (llena el campo de letra, distingue sincronizada/común, instrumental → `[Instrumental]`). **Auditado 21-dic**: `LyricsRestService` (makeitpersonal) existe sin inyectar en Koin; se usa `LrclibService` |
| B4 | Edición manual | Letra normal y sincronizada | ✅ | Repo | — | Ya existe en RetroMusicPlayer. **Ampliado 23-dic**: switch «Auto-scroll de letras» en Ajustes → Pantalla «Ahora suena» (`lyrics_auto_scroll`, **activado por defecto** para conservar el comportamiento previo; al desactivarlo la letra queda fija) y pausa de 3 s del desplazamiento al tocar/arrastrar (`CoverLrcView.updateTime` + `isAutoScrollPaused`) |
| B5 | Traducciones | LRC con traducción | 💡 | NetEase (experimental) | — | Legalidad dudosa |

## C. Identificación de audio

| ID | Función | Descripción | Estado | Principal | Alternativas | Notas |
|---|---|---|---|---|---|---|
| C1 | Huella acústica | Chromaprint/fpcalc → AcoustID → MBID | 🚧 | Chromaprint + AcoustID + diagnóstico de ABI | ACRCloud, AudD | Implementado globalmente y con mensajes de diagnóstico; falta validación real en dispositivo y una alternativa nativa moderna si fpcalc no carga |
| C2 | Reconocimiento con IA | Identificar canción/artista/género/mood con modelos | ✅ | PANNs/YAMNet local | MERT, CLAP, ACRCloud, AudD | **Auditado 21-dic (completo y cableado)**: MediaPipe `tasks-audio:1.5.0` + `AudioTagService` + `YamnetLabelMap` + **descargador del modelo** (`AudioModelDownloader`, `yamnet.tflite` 4 126 810 B, SHA-256 `4d8b4a53…84faf` recalculado y verificado, magia `TFL3`) con botón en Ajustes → DJ IA. **Botón de análisis cableado**: «Analizar audio con IA» en el editor de canciones, con progreso real y «Usar el género sugerido». El modelo NO va en el APK (se descarga); sin modelo el análisis degrada con aviso |
| C3 | Reconocimiento del entorno | Micrófono/AudioPlaybackCapture | 💡 | AudioRecord | MediaProjection | Requiere permiso RECORD_AUDIO |
| C4 | Deduplicación por huella | Detectar duplicados no exactos | ✅ | Comparación Hamming | Recording ID AcoustID | **Cableado 21-dic**: `FingerprintDecoder` + `DuplicateScanRepository` + `DuplicateModels`. Escáner offline con caché JSON atómico, umbral Hamming 0.30 configurable, cancelable. **UI cableada 21-dic**: `DuplicateScanActivity` lista grupos de duplicados, acceso desde Herramientas musicales de Home y menú ⋮. La cancelación se propaga al repositorio (`Job` cooperativo). Regla 9: nunca borra ni mueve |
| C5 | Identificación de archivos sin metadata | Flujo para “no match” | ✅ | AcoustID + MB + editor dedicado | IA audio | `AudioIdentifyActivity` ofrece selección SAF, escaneo de metadatos incompletos, cancelación y apertura del editor; no modifica etiquetas automáticamente |
| C6 | Detección de artista erróneo | Ej. “Juan Luis Albornoz” vs Pedro Mateo | 🚧 | AcoustID + coincidencia exacta de título | IA de audio, búsqueda manual | Detecta discrepancias de alta confianza desde el editor y ofrece aplicar la sugerencia; no corrige ni guarda automáticamente. Falta el análisis de biblioteca/lote. |

## D. Estadísticas y Wrapped

| ID | Función | Descripción | Estado | Principal | Alternativas | Notas |
|---|---|---|---|---|---|---|
| D1 | Registro de eventos | `play_events` con timestamp, ms_played, completed | ✅ | Room v25 | HistoryStore legado | `PlayEventRecorder` + 3 hooks en `MusicService` |
| D2 | Wrapped diario/semanal/mensual/anual | Tarjetas, transiciones, top artists/songs/albums/genres/minutes | ✅ | Room + UI XML | — | **Cableado 21-dic**: selector de período (hoy/semana/mes/año), top géneros con `genreAggregate` en Room (sin migración), transiciones entre tarjetas con `ViewPropertyAnimator` respetando "reducir movimiento". **Auditado 21-dic**: `play_events.genre` no se poblaba (`genre=""` fijo) y `durationMs` quedaba en 0; corregido en `PlayEventRecorder` (lee género con MediaMetadataRetriever y guarda `song.duration`), así «Top géneros» y el mapeo género→emoción tienen datos |
| D3 | Emociones/mood | Tags de mood con IA | ✅ | `DjIaEngine.analyzeLyrics` + diccionario género→emoción | — | **Cableado 21-dic**: distribución de emociones determinista y local (sin red, sin LLM). Combina género del evento + análisis de título con `DjIaEngine`. Respeta `includeVault` (baúl excluido en modo público). **Auditado 21-dic**: funciona también el camino género→emoción desde que `play_events.genre` se llena |
| D4 | Stats públicas vs baúl | Flag `in_vault`; vista privada con 3 toques | ✅ | Room + UI | — | `includeVault` + gesto 3 toques (J5) |
| D5 | Exportar Wrapped | Imagen/CSV/JSON | ✅ | Canvas/Bitmap | Share Instagram Story | PNG (`StatsCardExporter`, FAB) + **CSV y JSON (`StatsDataExporter`, overflow de stats)** vía FileProvider+ShareCompat. El CSV lleva una fila por reproducción con género/duración/completada/saltada/origen; el JSON agrega resumen y tops. Respeta `includeVault`: en modo público nunca exporta el baúl |
| D5b | Salud de la biblioteca (Stats) | Panel con análisis manual en Estadísticas: total, sin año, duplicados, sin metadatos completos, sin género, sin BPM, sin letra, sin portada, no legibles, títulos basura, duplicados por título limpio y posibles versiones | ✅ | `util/LibraryHealthScanner.kt` (solo lectura, IO, excluye baúl) + `StatsFragment`/`fragment_stats.xml` | — | **Cableado 23-dic**: botón «Analizar» (`btn_analyze_health`) a pedido (nunca automático), `viewLifecycleOwner.lifecycleScope` + `Dispatchers.IO`, strings en `strings_stats_health.xml`. Lee tags con `AudioFileIO.read(file).tag` (nunca `tagOrCreateDefault`) y excluye el baúl. Métricas de tags (sin metadatos/género/BPM/letra/portada/no legibles) verificadas en CI run `51233536002` (commit `ac351f7a`), 107 tests verdes. Títulos sucios (`TitleCleaner`), duplicados por título limpio y versiones (`DjIaEngine.detectVersion`) verificados en CI run `51234341406` (commit `b786b9d4`), 107 tests verdes. Ejemplos concretos (hasta 10 por categoría, botón «Ver ejemplos» con diálogo `MaterialAlertDialogBuilder`) verificados en CI run `51237080818` (commit `1d1b833c`), 107 tests verdes; APK `RetroMusicPlayer-radar-ejemplos-debug-1d1b833c.apk` (sha256 `9cf6646f3e2a7b886eb1d57b50108c9f01a6b65422641d510024974baba3de01`) |
| D6 | Stats desde ListenBrainz/Last.fm | Historial y agregados | 💡 | ListenBrainz | Last.fm (Pro) | Ver `alternatives.md` |

## E. Scrobbling

| ID | Función | Descripción | Estado | Principal | Alternativas | Notas |
|---|---|---|---|---|---|---|
| E1 | Compatibilidad Pano Scrobbler | Broadcasts `com.android.music.*` + MediaSession | ✅/📐 | Repo | — | Ya pasivo; verificar en dispositivo |
| E2 | Scrobbling nativo Last.fm | Auth + `track.scrobble` | ✅ | Last.fm API | — | **Cableado 21-dic**: `LastFmScrobbleService` (firma `api_sig` MD5 verificada contra el endpoint real: con secret falso devuelve error 13, no el gate 400) + login `auth.getMobileSession` + UI en Ajustes → Scrobbling. Scrobblear es gratis; las lecturas siguen siendo Pro (no se usan) |
| E3 | Scrobbling ListenBrainz | `submit-listens` | ✅ | ListenBrainz API | Libre.fm | **Cableado 21-dic**: `ListenBrainzService` (`POST 1/submit-listens`, `single`/`import`, epoch en segundos, User-Agent obligatorio). Endpoint verificado con curl (401 sin token) |
| E4 | Cola offline de scrobbles | Room + WorkManager + backoff | ✅ | WorkManager | — | **Decisión**: JSON atómico en `filesDir` (tmp+rename), **sin tabla Room ni migración** y sin WorkManager (no está en el gradle): tope 500 items, expiración 14 días, backoff exponencial 60 s→30 min + jitter, respeta `X-RateLimit-Reset-In` (LB) y el error 29 (LF). Push desde `PlayEventRecorder.trackCompleted` + pull de backlog por watermark |
| E5 | Privacidad del baúl en scrobbling | No scrobblear canciones del baúl | ✅ | Flag `in_vault` | — | **Auditado 21-dic**: `ScrobbleDispatcher.ingestEvent()` consulta `ScrobbleRepository.shouldScrobble()` antes de encolar (bloquea `in_vault` salvo opt-in reforzado en Ajustes → Scrobbling) y envía a ListenBrainz/Last.fm reales |

## F. Baúl privado

| ID | Función | Descripción | Estado | Principal | Alternativas | Notas |
|---|---|---|---|---|---|---|
| F1 | Importar carpetas/archivos al baúl | SAF `ACTION_OPEN_DOCUMENT_TREE` + copia | ✅ | SAF + app storage | MediaStore IS_PENDING | `VaultPickerFragment` (árbol SAF + multi-archivo) + `VaultRepository.addToVault` (copia + sha256). Alcanzable vía J8 (long-press en la zona de gestos). **Auditado 21-dic**: completo y cableado |
| F2 | Ocultar de otras apps/gestor | Almacenamiento privado | ✅ | AES-GCM + Android Keystore | — | blobs cifrados en `filesDir/vault/`; los archivos legados se migran de forma atómica al primer acceso. Reproducción usa copias descifradas temporales en `cacheDir/vault-playback/`, excluidas de backup/transferencia y eliminadas al cerrar el datasource/player |
| F3 | Reproducción privada | ExoPlayer desde almacenamiento privado | ✅ | Media3 (`VaultDataSource`) | — | `VaultSong` (id sintético ≥ 1e12) + `VaultSongMapper`; ExoPlayer y CrossFade descifran a caché privada seekable, sin alterar los blobs cifrados. `in_vault` lo pone `VaultPlaybackOrigin` según el **tipo** del ítem, nunca el path. `sendPublicIntent` no emite broadcast para pistas del baúl. API: `MusicPlayerRemote.playFromVault(id)` / `playVaultQueue(ids, shuffle)`. **UI cableada 21-dic**: lista privada, borrar con confirmación, reproducir todo y aleatorio. Privacidad visual: modos Discreto/Equilibrado/Completo y Favorito; Pano obtiene metadatos de MediaSession solo con opt-in separado. Falta validar en dispositivo |
| F4 | Acceso oculto | Zona designada + ventana temporal | ✅ | GestureDetector | — | Triple-toque = modo privado stats; long-press en misma zona = abrir baúl. Oculto de menús. **Auditado 21-dic**: `view_gesture_zone` + `action_stats_to_vault` cableados |
| F5 | Stats separadas | Público vs baúl | ✅ | Room `in_vault` | — | Filtro `includeVault` en `StatsRepository`/`PlayEventDao` |
| F6 | Edición de tags protegida | No editar/corromper archivos cifrados del baúl | ✅ | Guard `VaultCryptoStore` | — | **Agregado 23-dic**: `TagWriter` salta paths del baúl (y nulos/vacíos) antes de abrir con jaudiotagger; `AbsTagEditorActivity` (guardar, undo y escritura directa) y `BatchTagEditorActivity` (aplicar, SAF, undo) filtran y avisan con `tag_editor_vault_blocked` / `tag_editor_vault_mixed`. En lote mixto se escriben solo los archivos fuera del baúl. Verificado en CI `51224770991` (build + 51 tests; APK `RetroMusicPlayer-baul-guard-debug-913cc7ac.apk`) |
| F6 | Backup/export del baúl | Exportar/restaurar cifrado | ✅ | AES-GCM con contraseña | — | Archivo `.rmvault` con PBKDF2 + AES-GCM, incluye audio y metadatos privados pero no URIs de origen. SAF permite exportar/importar; restaurar combina y omite hashes duplicados |

## G. Reproductor / biblioteca (existente, no romper)

| ID | Función | Estado | Notas |
|---|---|---|---|
| G1 | Reproducción Media3/ExoPlayer | ✅ | `MusicService`, `RetroExoPlayer` |
| G2 | Notificación/lockscreen/Android Auto/widgets | ✅ | No modificar estética. **Ampliado 23-dic**: tinte opt-in de la notificación con el color dominante de la portada (`notification_accent_from_album` en Ajustes → Personalización → Notificaciones; `Palette` local, fallback al tema, reset por pista y en modo discreto del baúl). **Estilo compacto opt-in**: `NOTIFICATION_COMPACT_STYLE` en `Constants.kt`, switch en `res/xml/pref_ui.xml`, `PreferenceUtil.notificationCompactStyle` (default `false`); `PlayingNotification.kt` en modo compacto oculta `largeIcon` y salta la carga de Glide. Los layouts custom `layout_notification_collapsed/expanded.xml` existen en `res/layout` pero PlayingNotification no los infla (no están cableados) |
| G3 | Temas/apariencia (26 estilos) | ✅ | No modificar |
| G4 | Playlists, favoritos, historial, play counts | ✅ | Base para Wrapped |
| G5 | Ecualizador | ⛔/💡 | Hoy delega en panel externo (`AudioSettings` → `stockEqualizer`); EQ interno pendiente. Auditado 21-dic |
| G6 | Búsqueda por voz | ✅ | `RecognizerIntent` |
| G7 | Backup/restore de biblioteca | ✅ | `BackupFragment` |
| G8 | Blacklist/filtros | ✅ | `BlacklistStore` activo (`providers/BlacklistStore.java`, `blacklist.db`, usado por `SongRepository`/menús). Auditado 21-dic: `db/BlackListStoreEntity` quedó obsoleta (la migración 23→24 la dropea) |
| G9 | Carátula grande en Tiny player (opt-in) | ✅ | `NOW_PLAYING_COVER_BIG` en `Constants.kt`; switch en `pref_now_playing_screen.xml`; `PreferenceUtil.nowPlayingCoverBig` (default `false`); strings en `strings_tiny.xml` (`tiny_cover_big_title`/`tiny_cover_big_summary`). `TinyPlayerFragment.applyCoverSize()` agranda el contenedor de la carátula a un cuadrado de ~82 % del ancho de pantalla (tope ~66 % del alto, centrado) solo si está ON; OFF no toca nada y el layout queda idéntico. **Verificado en CI** run `51232131847` (commit `1c24ad72`), build + 107 tests en verde; APK `RetroMusicPlayer-idioma-similar-lowram-stats-debug-1c24ad72.apk` |
| G10 | Tinte de acento en widgets (opt-in) | ✅ | `WIDGET_ACCENT_TINT` en `Constants.kt`; switch en `pref_ui.xml`; `PreferenceUtil.widgetAccentTint` (default `false`); strings en `strings_widgets.xml`. Con OFF los 7 widgets quedan idénticos; con ON usan `RetroColorUtil.getMD3AccentColor` en textos/íconos (`AppWidgetBig/Small/MD3/Classic/Card/Circle/Text`). **Verificado en CI** run `51235371958` (commit `8f017df5`), build + 107 tests en verde; APK `RetroMusicPlayer-widgets-tinte-debug-8f017df5.apk` (sha256 `039bdead80fa551d777aaf802150f12e2d38c8bc924488bfd95ef19fc548c67b`) |

## H. Agrupación y organización

| ID | Función | Estado | Notas |
|---|---|---|---|
| H1 | Agrupación física por álbum/edición | 🅿️ | Excluida por el usuario en esta fase |
| H2 | Orden y tags de edición | 🅿️ | Depende de H1 |
| H3 | Renombrado de archivos por patrón | ✅ | No destructivo, con preview. **Cableado 21-dic**: `RenameService` + `RenameFilesActivity` + `RenamePreviewAdapter`. Preview de cambios antes de aplicar, colisiones detectadas, baúl excluido, MediaStore actualizado. **Entrada de menú cableada 21-dic**: "Renombrar archivos" en el menú de selección múltiple de canciones. **Auditado 21-dic**: también en la selección múltiple general (listas, álbumes, artistas, carpetas) vía `menu_media_selection` |

## I. Infraestructura / verificación

| ID | Función | Estado | Notas |
|---|---|---|---|
| I1 | Build en CI (GitHub Actions) | ✅ | `FisioMirror/RetroMusicPlayer` fork + espejo público `FisioMirror/RetroMusicPlayer-build`. Workflow `build-apk.yml` → `app:assembleNormalDebug`. Auditado 21-dic: `android.yml` upstream también corre `./gradlew lint` (abortOnError) y `app:assemble` release |
| I2 | Build local aarch64 | ⛔ | `aapt2` x86-64; JDK 21 y SDK 36 ausentes |
| I6 | **APK generado** | ✅ | Run [`51062959965`](https://github.com/FisioMirror/RetroMusicPlayer-build/actions/runs/51062959965) (success, snapshot `741dd3b0` = árbol de `23764fa`): APK debug de 86 022 567 bytes, SHA-256 `e64d661e…2e47e9`, en `/public/projects/RetroMusicPlayer-APK/RetroMusicPlayer-audit-funcional-debug-741dd3b0.apk` y en Descargas. Detalle y validación en `docs/AUDIT_FEATURES.md` §6 (se regenera en cada auditoría) |
| I3 | Tests | 🚧 | JUnit local añadido para `TitleCleaner` y `DjIaEngine`; quedan instrumentación y ejecución bloqueada por la resolución del plugin Gradle |
| I4 | Rate limiter HTTP | ✅ | AcoustID 3/s, MB 1/s, LRCLIB ~45/min, iTunes/Deezer/NVIDIA AI limitados por servicio. **`network/HttpRateLimiter.kt`**: `acquire()` serializa por servicio y los catálogos iTunes/Deezer respetan sus intervalos con backoff/jitter para 429/503/502/408 y `Retry-After`; scrobbling tiene backoff propio en `ScrobbleDispatcher` |
| I5 | Cache de metadata/portadas | 🚧 | `MetadataDiskCache` guarda metadatos/letras con TTL de 30 días en `filesDir`; Glide usa caché disco automático para portadas. **Acción manual 23-dic**: «Limpiar caché de metadatos y letras» en Ajustes avanzados (`CLEAR_METADATA_CACHE`, `pref_advanced.xml`, `OtherSettingsFragment` con `MetadataDiskCache.clear()` en IO y toast de resultado; strings en `strings_cache_clean.xml`). **Verificada en CI** run `51236207988` (commit `5e95a1ea`), 107 tests; APK `RetroMusicPlayer-cache-clean-debug-5e95a1ea.apk` (sha256 `3cc51c2fab8574e88bb28505309fbb1638a0dbb6f8289945df767a692c0c4218`). Falta caché binaria dedicada y limpieza periódica automática |

---

## J. Nuevas funciones (estadísticas Wrapped + baúl privado)

| ID | Función | Estado | Notas |
|---|---|---|---|
| J1 | Room v25: `play_events` + `PlayEventDao` + `PlayEventEntity` | ✅ | `MIGRATION_24_25`; sin tocar tablas existentes. DDL == entidad (verificado) |
| J2 | `PlayEventRecorder` + hook en `MusicService` (start/pause/complete) | ✅ | 3 hooks en `META_CHANGED`/`PLAY_STATE_CHANGED`/`onTrackEnded`, todos en `serviceScope.launch(IO)`. `inVault`/`source` desde `PlaybackOrigin` (nunca del path) |
| J3 | `StatsRepository` (top canciones/artistas/álbumes, minutos, skip rate, días activos, `includeVault`) | ✅ | Vista pública por defecto; privada con flag. Filtro SQL `(in_vault=0 OR :includeVault=1)` |
| J4 | `StatsViewModel` + `StatsFragment` (MVP Wrapped: resumen, top 5, skip rate, rango año) | ✅ | ViewBinding inflado, Koin, navigation `stats_fragment`. **Entrada: menú overflow** (`action_stats` en Home/Library/AbsRecyclerView), NO bottom nav (límite 5 ítems de `TintedBottomNavigationView`) |
| J5 | Tres toques para vista privada (indicador sutil sin botón visible) | ✅ | `togglePrivateMode()` + `view_private_indicator`. Zona = overlay `view_gesture_zone` (esquina sup.der.) |
| J6 | Scrobbling excluyendo `in_vault` (Pano/ListenBrainz/Last.fm) | ✅ | `ScrobbleRepository.shouldScrobble()` con regla `in_vault` + opt-in. **Auditado 21-dic**: conectado al envío real (`ScrobbleDispatcher.ingestEvent` → `shouldScrobble` → cola JSON → ListenBrainz/Last.fm con backoff); no usa WorkManager por decisión documentada en E4 |
| J7 | Baúl privado: almacenamiento, importación, acceso oculto | 🚧 | `vault_items` (MIGRATION_25_26), importación SAF con SHA-256, AES-GCM con clave no exportable de Android Keystore, reproducción vía caché privada seekable y backup portable con contraseña (F6). Pendiente: paridad visual completa y validación en dispositivo |
| J8 | Acceso al baúl: long-press en zona designada (oculto de menús) | ✅ | `action_stats_to_vault` + `setOnLongClickListener` en `view_gesture_zone`. El triple-toque sigue siendo el toggle de modo privado (J5) |

## J. DJ IA (planes A/B/C — detalle en `docs/DJ_IA_PLAN.md`)

> **Dos secciones J:** la sección J anterior («Nuevas funciones — Wrapped + baúl», IDs `J1`–`J8`) se conserva intacta por compatibilidad con referencias ya existentes. Esta sección cubre DJ IA y usa IDs `DJ-*` para evitar colisiones.
> **Hardware objetivo:** 8 GB de RAM **física** (los +8 GB de swap son solo red de seguridad del SO, **no** RAM de cómputo); ~50 GB libres; offline-first, sin muros de pago ni anuncios.
> **Estado base (auditoría 21-dic-2026):** hay motor Plan C (`DjIaEngine`), LLM A/B (`LlmDjAdapter`), gestor del Pack (`LlmPackManager`), YAMNet (`AudioTagService` + `AudioModelDownloader`) y Room `dj_audio_features`. En `main` ya existen `DjSessionActivity`, bloques Calentamiento/Pico/Cierre y controles básicos. **Pendiente tras esta oleada:** idioma y similitud offline, radar, voz/STT; **hecho 23-dic:** cálculo DSP local de BPM/loudness/energía (`AudioDspAnalyzer` + `AudioPcmDecoder`); Smart Mix ponderado y enriquecimiento están cableados en el código actual, con build aún no verificado por resolución de plugins Gradle.
> **Orden de ejecución:** núcleo 100 % en APK → Gestor del LLM → voz. Plan rector: `docs/DJ_IA_PLAN.md`.

### J.LLM — Pack DJ-LLM y arquitectura local

| ID | Función | Descripción | Estado | Principal (Plan A) | Alternativas (Plan B / Plan C) | Notas |
|---|---|---|---|---|---|---|
| DJ-PACK | Gestor de Pack DJ-LLM | En Preferencias / DJ IA: «Descargar / Actualizar Pack DJ-LLM» con barra de progreso, verificación de tamaño y checksum, y botón para eliminar y liberar espacio | ✅ | Descarga a `context.filesDir/models/`; temporal + SHA-256; confirmación antes de borrar | B: ofrecer pack 0.5B · C: funcionar sin pack | **El modelo NO va quemado en el APK**; conservar versión anterior hasta validar la nueva (Regla 9). **Auditado 21-dic**: implementado (`LlmPackManager` + `LlmPackConfig` + `DjIaSettingsFragment`/`pref_dj_ia.xml`) |
| DJ-LLM-A | LLM local descargable | Qwen2.5-1.5B-Instruct o Gemma 3 1B-it, GGUF Q4_K_M (~1 GB); llama.cpp/JNI o MediaPipe LLM Inference | ✅ | Carga **lazy** bajo demanda: letras, nombres de sesión, explicaciones de mix; liberar memoria al terminar o al pasar a segundo plano | B si poca RAM o falla init nativa · C determinista | Sin red durante el análisis; RAM física, no swap. **Auditado 21-dic**: `LlmDjAdapter` (llama-android 0.1.1, arm64-v8a, gate 2,5 GB, release en background) |
| DJ-LLM-B | LLM 0.5B con JSON estricto | Q4_K_M (~400 MB), prompts ultracortos, salida solo `mood`/`tema` de letras y `título` de playlists | ✅ | Destino automático del fallback por RAM o init | C si el JSON no valida | Nunca mostrar salida sin validar. **Auditado 21-dic**: `LlmDjAdapter.installedFallbackPack()` + `LlmPackConfig.FALLBACK_FILE` (el pack 0.5B se descarga, no va en el APK). Descargable desde Ajustes → DJ IA con botón propio («Descargar pack compacto (0.5B)», estado, ~469 MB y SHA-256 verificados) |
| DJ-LLM-C | Motor determinista embebido | Reglas, plantillas, títulos de sesión, análisis de palabras clave de `.lrc`/`.txt`, transiciones con diccionarios locales + estadísticas de audio | ✅ | Funciona **dentro del APK desde el día 1**, sin pack ni red | A/B se montan encima, no lo reemplazan | **Auditado 21-dic**: `DjIaEngine` implementado (`analyzeLyrics`, `detectVersion`, `buildMix` anti-fatiga, `sessionTitle`, `applyLiveCommand`); usado por D3 y `LlmDjAdapter` |
| DJ-META-AI | Proveedor alternativo de metadata con IA cloud | Proponer título/artista/álbum/año/género con NVIDIA AI cuando el usuario lo elige | 🚧 | NVIDIA NIM, API key del usuario | MusicBrainz/iTunes/Deezer; YAMNet local; AcoustID | UI y flujo de revisión conectados; key cifrada con Android Keystore y confirmación por uso. Solo envía metadata, nunca audio/ruta/letras. Pendiente build y prueba en dispositivo. |
| UX1 | Bandeja de actividad dentro de la app | Historial consultable de resultados y errores de operaciones | 🚧 | Historial local acotado y avisos in-app | Snackbars/diálogos contextuales; notificaciones Android existentes | Accesible desde Herramientas musicales de Home y el menú principal; entradas genéricas sin títulos, artistas ni rutas; permite marcar leídas y borrar historial. Cableada a análisis/enriquecimiento DJ y descarga de modelos; backups, scrobbling y preferencias por categoría pendientes |

### J.A — Motor de audio y cabina (A1–A4)

| ID | Función | Descripción | Estado | Principal (Plan A) | Alternativas (Plan B / Plan C) | Notas |
|---|---|---|---|---|---|---|
| DJ-A1 | Crossfade fijo/adaptativo | Crossfade con detección de silencios para adaptar la rampa | 🚧 | Media3/ExoPlayer doble instancia + rampa | B: `AudioProcessor` custom con *skip silence* · C: `fadeOut`/`fadeIn` básico | C por defecto; A requiere medir RAM real y notificación/MediaSession. **Auditado 21-dic**: crossfade de duración fija en `CrossFadePlayer`; adaptativo pendiente |
| DJ-A2 | BPM, key y loudness | BPM, tonalidad y loudness (LUFS/ReplayGain) por pista | ✅ | DSP local ligero sobre hasta 20 s de PCM, guardado en Room al escanear | B: estimar solo primeros/centrales 30–45 s · C: leer BPM/ReplayGain de tags ID3/Vorbis o energía por densidad/pico | Cachear en Room para no recalcular en cada reproducción. **Implementado 23-dic**: `AudioTagFeatureParser` lee BPM/key/ReplayGain/R128/GENRE de tags; si falta BPM o loudness, `AudioPcmDecoder` (MediaCodec local, ≤20 s, sin red, sin tocar el archivo; salta el baúl) + `AudioDspAnalyzer` (autocorrelación de onsets → BPM, RMS → dBFS, energía 0..1) completan los campos y `dj_audio_features.source` queda `dsp`/`tags`. Tests JUnit de DSP (clics 90/120/140 BPM, silencio, seno, estéreo, bordes). Precisión en música real es estimativa |
| DJ-A3 | Regla de álbumes continuos | Desactivar crossfade dentro de álbumes Live/DJ set/conceptual | ✅ | Detectar álbum continuo por heurística | B: flag en Room · C: regla fija por `album`+`disc` | Heurística local aplicada en `CrossFadePlayer` con ajuste global activo por defecto en Audio |
| DJ-A4 | Silencios e intro/outro | Recorte de silencios y marcadores de intro/outro por umbrales | 💡 | Umbrales + marcadores persistentes editables | B: umbrales automáticos configurables · C: umbral fijo | Marcadores = metadata; **nunca borrar audio** (Regla 9) |

### J.B — Curaduría y listas estilo Spotify DJ (B1–B6)

| ID | Función | Descripción | Estado | Principal (Plan A) | Alternativas (Plan B / Plan C) | Notas |
|---|---|---|---|---|---|---|
| DJ-B1 | Sesiones por bloques | Bloques de energía arriba, cierre tranquilo, throwbacks y deep cuts | 🚧 | El LLM nombra y justifica cada bloque | B: plantillas ponderadas · C: bloques fijos | `DjSessionActivity` organiza y muestra Calentamiento/Pico/Cierre usando energía persistida; «Siguiente bloque» continúa desde el bloque posterior. Faltan narrativa LLM y selección visible de deep cuts/throwbacks |
| DJ-B2 | Smart Mixes | Mezclas por género, década, BPM, idioma y mood (gym, madrugada, enfoque, fiesta) | 🚧 | Similitud audio + tags + letras | B: scoring ponderado; C: reglas locales con datos desconocidos neutrales | `DjSessionActivity`: perfiles y filtros ponderados de género/década/BPM/mood; tags ausentes no excluyen pistas. Enriquece bajo demanda con MusicBrainz→iTunes→Deezer, AcoustID, YAMNet local y NVIDIA opcional con consentimiento. Si falla, ofrece abrir el editor; la pista permanece neutral. **Idioma y similitud offline implementados (23-dic)** en `service/djia/`: `LanguageHeuristic.kt` (stopwords es/en/pt/fr/it/de, tokens ≥6, hits ≥2, ratio ≥0.25, empate → `""` neutral), `TrackSimilarity.kt` (señales bpm/energy/mood/genre/year, ausentes = 0.5 neutral, bonus artista +0.10 y álbum +0.05, `rankSimilar` estable y determinista sin `Random`), `DjIaEngine.MixRules.targetLanguage` (default `""`) y `MixAudioFeatures.language` (default `""`), señal en `Song.mixScore` (coincide 1f / distinto 0f / desconocido 0.5f, peso de preferencia 0.4 cuando `targetLanguage` no está vacío). Tests `LanguageHeuristicTest` (11 casos), `TrackSimilarityTest` (8), 3 nuevos en `DjIaEngineTest.kt`. **Cableado (23-dic)**: Room v28 (`DjAudioFeaturesEntity.language`, `MIGRATION_27_28` en `RoomMigrations.kt` + `MainModule.kt`), `toMixAudioFeatures()` pasa `language`, `analyzeAudioTags()` detecta el idioma (letra si existe; si no título/artista/álbum) y `showMixFilters` agrega el filtro de idioma (validación 2 letras, acepta `es-AR`). **Cola similar**: botón `btnSimilarCurrent` («Similares a la actual») → `playSimilarToCurrent()` usa `TrackSimilarity.rankSimilar` (límite 25) con las features de Room. **Verificado en CI** run `51232131847` (commit `1c24ad72`), 107 tests en verde; APK `RetroMusicPlayer-idioma-similar-lowram-stats-debug-1c24ad72.apk` |
| DJ-B3 | Recomendaciones offline | Similitud sin red | 🚧 | Vectores audio+tags+letras con coseno en Room | B: scoring ponderado · C: aleatorio inteligente anti-fatiga | Todo local; sin llamadas externas. `buildMix` puntúa energía de tags persistidos; faltan vectores de similitud y recomendaciones dedicadas |
| DJ-B4 | Reglas anti-fatiga | No repetir artista/álbum seguido; balancear duración | 🚧 | Modelo con decaimiento temporal | B: reglas explícitas · C: ventana deslizante | Filtro anti-fatiga activo en `DjSessionActivity` y siempre aplicado; falta decaimiento temporal del historial |
| DJ-B5 | Controles en vivo | «Más energía», «Baja el ritmo», «Cambia de vibra», «Siguiente bloque» | 🚧 | Interpretar lenguaje natural con LLM local | B/C: los cuatro botones con efectos deterministas | Los cuatro controles están activos en `DjSessionActivity`; además hay campo visible, STT push-to-talk y reconocimiento determinista de frases. **Ampliado 23-dic**: `DjVoiceCommands` (parser puro es/en, 20 tests JUnit) ejecuta también transporte (play/pausa/siguiente/anterior), volumen (subir/bajar/N %), aleatorio, repetir, «qué está sonando», reproducción por título («poné X» → `SongRepository.songs(query)` + fallback en biblioteca) y «abrí el baúl» (extra `open_vault` en `MainActivity`). Falta validación en dispositivo y LLM para frases libres complejas |
| DJ-B6 | Curaduría temporal | Sesiones de duración exacta (ej. «45 min para correr») y por momento del día | 🚧 | LLM arma sesión con narrativa | B: planificador duración+momento · C: corte por duración acumulada | Gate: duración objetivo cumplida. **Auditado 21-dic**: `maxMinutes` respetado en `DjIaEngine.buildMix`; falta planificador por momento del día |

| DJ-B7 | Bajo consumo de RAM (opt-in) | Fuerza el modo determinista del DJ IA sin cargar el modelo LLM | ✅ | Preferencia `dj_ia_low_ram` | — | `DJ_IA_LOW_RAM` en `Constants.kt`, getter `PreferenceUtil.djIaLowRam` (default `false`), switch en `pref_dj_ia.xml`, strings en `strings_dj_lowram.xml`; `LlmDjAdapter.analyze()` va directo a `deterministic()` (mismo camino que el fallback sin RAM) sin leer RAM ni tocar el pack. Verificado en CI run `51232131847` (commit `1c24ad72`) |

### J.C — Análisis de géneros y letras (C1–C2)

| ID | Función | Descripción | Estado | Principal (Plan A) | Alternativas (Plan B / Plan C) | Notas |
|---|---|---|---|---|---|---|
| DJ-C1 | Clasificador local | Género/mood a partir de título, artista, letra y audio | ✅ | Modelo ONNX/TFLite liviano: **MediaPipe Tasks Audio + YAMNet** | B: LLM local descargado (título+artista+letra) · C: heurística offline con tags+BPM+diccionario | **No usar `tensorflow-lite-task-audio`** (estancado jul-2023); `tasks-audio` exige minSdk 28 vs minSdk 24 actual → degradar a C en <28. Mood = beta (AudioSet ≠ géneros). **Auditado 21-dic**: implementado y cableado (`AudioTagService`, `AudioModelDownloader`, `YamnetLabelMap`, botón «Analizar audio con IA» + ajuste DJ IA); el modelo se descarga |
| DJ-C2 | Versiones y duplicados | Detectar Live/Acoustic/Remix y duplicados con distinto bitrate | 🚧 | Clustering por similitud de audio (reutiliza huella C1/C4 del mapa) | B: reglas título+duración+bitrate · C: regex de versión + bitrate | Duplicados a cuarentena/informe; nunca borrado automático (Regla 9). **Auditado 21-dic**: `DjIaEngine.detectVersion` + dedup C4 (`DuplicateScanRepository`); sin clustering de audio |

### J.D — Perfil, radar de salud y respaldo (D1–D4)

| ID | Función | Descripción | Estado | Principal (Plan A) | Alternativas (Plan B / Plan C) | Notas |
|---|---|---|---|---|---|---|
| DJ-D1 | Perfil de gustos local | Reproducciones, skips rápidos con penalización suave, favoritos, horarios, rachas | ✅ | Pesos aprendidos localmente | B: tablas Room sobre eventos · C: contadores simples | Reutiliza `play_events` (J1), `PlayEventRecorder` (J2), `StatsRepository` (J3); respeta `in_vault` (Regla 8). **Auditado 21-dic**: eventos + estadísticas listos (`play_events` ya guarda género y duración real); sin pesos aprendidos. **Implementado 23-dic (opción C: contadores simples)**: `service/djia/TasteProfile.kt` (`fromEvents`: pesos +1 completa / +0.5 parcial / −0.5 skip rápido <30 s; top artistas y géneros agrupados sin mayúsculas; franjas horarias; rachas actual/máxima/días activos; ignora `in_vault` por defecto, Regla 8), 14 tests en `TasteProfileTest.kt`; tarjeta «Perfil de gustos (DJ)» en Stats (botón manual, últimos 90 días, diálogo; strings en `strings_stats_taste.xml`). **Verificado 23-dic**: CI `51239258057` (`98af3758`) verde, 127 tests (TasteProfileTest 14/14). |
| DJ-D2 | Radar de salud de biblioteca | Detectar sin portada HD, sin `.lrc`/`.txt`, bitrate bajo, nombres sucios (`%20`, `[320K]`) y archivos dañados | 🚧 | Score global priorizado | B: lista por categorías · C: escaneo que solo reporta | Visible en Sesiones DJ como escaneo solo lectura: metadatos incompletos, letra, portada y archivos no legibles; excluye el baúl. Faltan nombres sucios, HD, bitrate y score priorizado |
| DJ-D3 | Sesión de rescate | Sesión útil mientras el usuario corrige el radar | 💡 | Generada automáticamente | B: cola guiada · C: cola manual por severidad | No bloquear la reproducción normal |
| DJ-D4 | Modo Cápsula | Exportar/importar ZIP/JSON local: historial **Antes vs Después**, playlists DJ, reglas de renombrado y perfil de gustos | 💡 | ZIP con JSON y diffs explicados | B: ZIP/JSON local completo · C: JSON mínimo | Sin nube; si incluye baúl aplica Regla 8 |

### J.V — Módulo de voz (A–E) y STT

**Regla estricta:** prohibida voz robótica por defecto; si suena robótica o tarda → **silencio total** + subtítulo discreto opcional. Selector arranca en **Apagado**.

| ID | Función | Descripción | Estado | Detalle | Notas |
|---|---|---|---|---|---|
| DJ-V-A | Stingers pregrabados | Locuciones cortas en caché local | 💡 | 0 latencia, offline, 0 % robótico | Stingers personalizados requieren assets/licencias; la nota breve usa TTS del sistema |
| DJ-V-B | TTS neuronal local | Piper/Kokoro cuantizado ONNX | 🚧 | TTS del sistema opt-in como puente; fallback a subtítulo/silencio | Fallback seguro implementado; Piper/Kokoro no se descargan automáticamente. **LIMITACIÓN conocida**: `piper-jni 1.4.1` no trae binarios Android (solo debian/macos/windows, sin AAR) y no hay NDK/fork viable; se mantiene el TTS del sistema + voz DJ existente, selector en **Apagado por defecto** |
| DJ-V-C | ElevenLabs API | API de nube **opcional y DESACTIVADA por defecto** | 💡 | Solo con **API Key del usuario en Preferencias**, cachear audio, **nunca hardcodear** | Opt-in explícito; red y costo bajo responsabilidad del usuario |
| DJ-V-D | Nota del DJ | Subtítulos / tarjeta en cápsula esmerilada estilo iOS, sin audio | 🚧 | Estado visible en `tvAnalysisStatus` y texto no invasivo | Activa por defecto incluso si TTS está apagado |
| DJ-V-E | Silencio puro | Sin audio, con *ducking* preparado | ✅ | Selector en **Apagado por defecto** | TTS opt-in en Ajustes → DJ IA; STT no inicia escucha continua |
| DJ-V-STT | STT opcional | Push-to-talk manual para «más energía», «cambia de vibra», «siguiente bloque» | ✅ | Botón visible en DJ; fallback a campo de texto | Usa el reconocimiento del sistema y `DjVoiceCommands` (parser determinista, acento/mayúsculas-insensible); sin escuchar en segundo plano. **Integrado 23-dic** en `DjSessionActivity.applyTypedDjCommand()`: transporte, volumen, modos, búsqueda por título, baúl y sesión; TTS sigue opt-in (`dj_ia_voice_enabled`) y apagado por defecto |

**Referencia completa:** `docs/DJ_IA_PLAN.md` (matrices A/B/C por bloque, riesgos, roadmap «núcleo en APK → LLM → voz» y criterios de verificación).

## Referencia APK — AutomaTag (Automatic Tag Editor)

- APK: `/public/projects/TagFlow/AutomaTag.apk (2)` — package `com.fillobotto.mp3tagger`, v2.2.4.16 (771), minSdk 19, targetSdk 34.
- Análisis: `docs/APK_NOTES.md`.
- Hallazgos usados como plantilla: Chromaprint/AcoustID, TagLib nativo, modos automático/semi-automático, cola `pending_tag`, portadas iTunes/Deezer, letras, renombrado por patrones, filtros de carpetas.
- Descompilación: `jadx 1.5.0` en curso sobre 5040 clases (resultado en `/tmp/opencode/atemap/jadx-out`).

## Caso de prueba Music2 (estado al 20-dic-2026)

- 1270 audios; 1126 con portada; 841 ≥1000×1000; 928 con letra; 383 con SYLT; 1226 álbum; 1225 artista; 869 año/pista.
- Huellas: `out/music2_fingerprints_20261212-170459.csv` (1270 filas).
- Pendiente: AcoustID/MB masivo (red), sync masivo de letras, dedup por huella, baúl.

## Estado de verificación (22-dic-2026)

- **CI run `51228422033`** (commit `013aeb26`): build debug + tests unitarios en verde. Incluye ReplayGain en el editor individual y SYLT (lectura y escritura ID3v2). **APK archivado**: `RetroMusicPlayer-replaygain-sylt-debug-013aeb26.apk`.
- **CI run `51232131847`** (commit `1c24ad72`): build debug + 107 tests unitarios en verde. Incluye Tiny carátula grande (G9), idioma + similitud offline con cableado Room v28/filtro/cola similar (DJ-B2), `dj_ia_low_ram` (DJ-B7) y panel de salud en Stats (versión inicial, D5b). **APK archivado**: `RetroMusicPlayer-idioma-similar-lowram-stats-debug-1c24ad72.apk` (sha256 `e15cbd8affa61d0b9de3a12a6b5c714ec7b4f5bd242d5c99d8aeed2e538367d6`).
- **CI run `51233536002`** (commit `ac351f7a`): build debug + 107 tests en verde. Incluye el radar de salud ampliado con lectura de tags (sin metadatos completos, sin género, sin BPM, sin letra, sin portada, no legibles). **APK archivado**: `RetroMusicPlayer-radar-tags-debug-ac351f7a.apk` (sha256 `b6544f60ed5531457e3db4c694e129ea1d1aa1f633b110dbc825091d50ba668c`).
- **CI run `51234341406`** (commit `b786b9d4`): build debug + 107 tests en verde. Incluye el radar con títulos sucios (`TitleCleaner`), duplicados por título limpio y posibles versiones (`DjIaEngine.detectVersion`). **APK archivado**: `RetroMusicPlayer-radar-sucio-versiones-debug-b786b9d4.apk` (sha256 `0394e29dd6d13b6bf2440a365a844611941169d55a21abb5d783916d76235705`).
- **CI run `51235371958`** (commit `8f017df5`): build debug + 107 tests en verde. Incluye el tinte de acento opt-in en los 7 widgets (G10). **APK archivado**: `RetroMusicPlayer-widgets-tinte-debug-8f017df5.apk` (sha256 `039bdead80fa551d777aaf802150f12e2d38c8bc924488bfd95ef19fc548c67b`).
- **CI run `51236207988`** (commit `5e95a1ea`): build debug + 107 tests en verde. Incluye la acción manual «Limpiar caché de metadatos y letras» en Ajustes avanzados (I5). **APK archivado**: `RetroMusicPlayer-cache-clean-debug-5e95a1ea.apk` (sha256 `3cc51c2fab8574e88bb28505309fbb1638a0dbb6f8289945df767a692c0c4218`).
- **CI run `51237080818`** (commit `1d1b833c`): build debug + 107 tests en verde. Incluye los ejemplos concretos del radar de salud (botón «Ver ejemplos», D5b/DJ-D2). **APK archivado**: `RetroMusicPlayer-radar-ejemplos-debug-1d1b833c.apk` (sha256 `9cf6646f3e2a7b886eb1d57b50108c9f01a6b65422641d510024974baba3de01`).
- **CI run `51238053643`** (commit `83564afa`): build debug + **113 tests** en verde (4 repository + 67 djia + 42 util; incluye los 6 tests nuevos de `LibraryHealthSummaryTest`). **APK archivado**: `RetroMusicPlayer-tests-resumen-salud-debug-83564afa.apk` (sha256 `5ce9344d4ece96a5956b0ea9d09e72217d140d5ca857d363a033e4ce1d40f8cd`).
- **CI run `51239258057`** (commit `98af3758`): build debug + **127 tests** en verde (incluye `TasteProfileTest` 14/14). Implementa el perfil de gustos local DJ-D1 (contadores simples + tarjeta manual en Stats). **APK archivado**: `RetroMusicPlayer-perfil-gustos-debug-98af3758.apk` (sha256 `68d14a54143cd2bc023062d2514a9de4d10dd140256d28fc80f45f0ca4fdbd6f`).
- Nota: el «67 tests» de runs anteriores correspondía al paquete `service.djia`; corregido al total real (107 tests) en todos los runs desde `51232131847` según los reportes archivados.
