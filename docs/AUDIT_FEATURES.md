# Auditoría funcional del inventario — 21-dic-2026

**Base auditada:** rama `dev`, commit `5fb4530` (mapa e implementación hasta esa fecha).
**Fixes de esta auditoría:** `cb7681f` (menú/duplicados + selección múltiple), `9ca7086` (limpieza de títulos A1), `4211ba0` (rate limiter I4), `af5e7d2` (género y duración en `play_events` D2/D3), `fac9984` (cancelación de duplicados C4), `bda15bf` (deshacer por archivo A7) + commits de documentación.
**Alcance:** todas las filas de `FEATURE_INVENTORY.md` (secciones A–J, incluida la sección DJ IA).
**Leyenda:** ✅ completa y cableada (accesible por UI real) · 🚧 parcial (código existe, falta UI/datos/fase) · 💡/📐/🅿️ solo planeada o diseño (no se esperaba código).

---

## 1. Cómo se auditó

- **4 auditorías en paralelo** con subagentes de solo lectura, agrupadas por bloques: A+B+H, C+D+J1–J8, E+F+I, y G+DJ IA+coherencia documental. Cada una devolvió veredicto + evidencia `archivo:línea` por ID.
- **El orquestador** revisó el cableado global (manifest, Koin `MainModule.kt`, navegación, menús, strings, migraciones Room 23→27, FileProvider) y **re-ejecutó greps/lecturas** de cada hallazgo antes de tocarlo: no se aceptó ningún "está listo" sin verlo en el árbol.
- **Sin build local** (I2: faltan SDK 36 / `aapt2` x86-64); la verificación de compilación se hizo en GitHub Actions sobre el espejo `FisioMirror/RetroMusicPlayer-build` (`build-apk.yml` → `assembleNormalDebug`).

---

## 2. Veredicto por función

### A. Tag editor y metadatos

| ID | Veredicto | Evidencia / nota |
|---|---|---|
| A1 Limpieza de títulos | ✅ | **Completado en auditoría**: `util/TitleCleaner.kt` + botón «Limpiar títulos» en `BatchTagEditorActivity` (preview + undo). Antes solo existían los scripts externos de TagFlow. |
| A2 Corrección de artista | ✅ | `SongTagEditorActivity` alerta cuando AcoustID propone otro artista con score ≥85% y el título coincide; exige revisión y solo rellena el editor al aceptar. **Revisión en lote** (`ArtistMismatchBatch` 11 tests + `ArtistMismatchScanRepository` + `ArtistMismatchActivity` Aplicar/Descartar). Verificado run `51286866890` (317 tests). |
| A3 Álbum/año/track/disco | ✅ | `SongTagEditorActivity`, `AlbumTagEditorActivity`, `MetadataRepository` (año MB). |
| A4 Editor avanzado | ✅ | Batch + preview + undo + `TagWriter.writeTagsToFiles`/`writeTagsToFilesR`; edición individual y por lotes de BPM, comentario y `CUSTOM1`–`CUSTOM5`. **ReplayGain expuesto en el editor individual**: campos `replayGainTrackGain`/`replayGainTrackPeak` con 2 `TextInputLayout` en `activity_song_tag_editor.xml`, validación con toast y no-guarda si el valor es inválido, `util/ReplayGainFormatter.kt` (`Locale.ROOT`, preserva signo), `AudioTagInfo.replayGainExtraValues`, `TagWriter.escribirCamposReplayGain` (frame TXXX con descripción en ID3v2 + comentario Vorbis; vacío no escribe ni borra; MP4/WAV no se toca) y lectura por descripción en `readTagFieldString`. Tests `ReplayGainFormatterTest` (17 casos). **Verificación CI**: run `51228422033` (commit `013aeb26`), build debug + tests unitarios en verde; APK `RetroMusicPlayer-replaygain-sylt-debug-013aeb26.apk`. |
| A5 Portadas máxima calidad | ✅ | `CoverArtService.fetchBestCover` (CAA → Deezer → iTunes) cableado a «Buscar metadatos». |
| A6 Portadas artista/fondos | ✅ | Fanart.tv → TheAudioDB → Deezer (fallback). MBID vía MusicBrainz, cacheado por artistId. CI verde run 51422314267. |
| A7 Backup/undo de tags | ✅ | Undo por archivo en lote, limpieza y editor individual (`AbsTagEditorActivity`) + **backup/restauración portátil de solo tags** (`service/tagflow/TagBackup*`, JSON versionado sin baúl, preview+confirmación, undo con snapshots, 17 tests). Verificado run `51272247837` (296 tests). |
| A8 SAF Android 10+ | 🚧 | `writeTagsToFilesR` acepta caché desde path o URI (`AudioTagInfo.fileUris`) y devuelve solo archivos preparados. Copia confirmada de vuelta al `MediaStore`/SAF URI. Falta validar DocumentFile y URIs externos reales. |
| A9 Previews de audio | ✅ | Previews 30 s Deezer/iTunes (`PreviewPicker` 10 tests + `PreviewPlayer` + botón «Preview» en `AudioIdentifyActivity`). Verificado run `51286866890` (317 tests). |

### B. Letras

| ID | Veredicto | Evidencia / nota |
|---|---|---|
| B1 Letras embebidas | ✅ | `AbsTagEditorActivity`, `LyricsFragment`, `CoverLyricsFragment` (`FieldKey.LYRICS`). |
| B2 Letras sincronizadas | ✅/🚧 | LRC completo y lectura de frames ID3 SYLT mediante `LyricUtil.getEmbeddedSyncedLyrics` (encoding + timestamp mapeado a LRC) y `TagWriter.actualizarSylt` para escritura: solo actúa si `LYRICS` cambió y el tag es ID3v2 — con timestamps LRC escribe via `SyltTagCodec.write` (v2.4 UTF-8, v2.3 UTF-16 con BOM por línea, `contentType=1`, `timestampFormat=2`, idioma `und`); sin timestamps borra el SYLT previo. Nuevos `util/SyltEncoder.kt` (`SyltEncoder.parsePayload`) y `util/SyltTagCodec.kt`; tests `SyltEncoderTest` (9 casos) y `SyltTagCodecTest` (8 casos). Falta validación con MP3 reales v2.3/v2.4. **Verificación CI**: run `51228422033` (commit `013aeb26`), verde; APK `RetroMusicPlayer-replaygain-sylt-debug-013aeb26.apk`. |
| B3 Descarga online | ✅ | `LrclibService` + `MetadataRepository.fetchLyrics` + botón en `SongTagEditorActivity`. `LyricsRestService` (makeitpersonal) quedó sin inyectar. |
| B4 Edición manual | ✅ | `LyricsFragment` (normal y sincronizada, con SAF en Android R+). |
| B5 Letras remotas | ✅ | `LyricsOrchestrator` + `LrclibLyricsProvider` + `NetEaseLyricsProvider` + `MetadataRepository.fetchLyrics`. LRCLIB primario (sin API key, `lyrics_remote_enabled` off por defecto); NetEase fallback opt-in solo si LRCLIB falló y el usuario activó `lyrics_net_ease_fallback`. Búsqueda de `songId` de NetEase por metadatos (título/artista/álbum). UI en `B5SettingsFragment` con dos switches y dependencia entre ellos. Strings en `strings_b5.xml` (archivo propio). Tests `LyricsProviderTest.kt` (LRCLIB, NetEase, orquestador, remoto desactivado). **Verificación CI**: run `51506649968` (commit `86246f4`, 471 tests, 0 fallos); APK `RetroMusicPlayer-APK/retro-debug-20261224-0020.apk`. |

### C. Identificación de audio

| ID | Veredicto | Evidencia / nota |
|---|---|---|
| C1 Huella acústica | 🚧 | `FingerprintService` (fpcalc) + `IdentifyRepository` + `AcoustidService` + `MusicBrainzService` + `IdentifyKeyProvider`; ahora hay entrada global y diagnóstico de ABI. Queda validar el `.so` en dispositivo y añadir una alternativa si fpcalc falla. |
| C2 Reconocimiento con IA | 🚧 | `AudioTagService` (MediaPipe `tasks-audio`), `AudioModelDownloader` (yamnet.tflite por SHA-256), `YamnetLabelMap`, botón «Analizar audio con IA» y ajuste DJ IA. **Crash en Poco X4 Pro (25-dic)**: `MediaPipeException` en `RFFT2D` (`fft_length` no potencia de dos) + `release()` sin `try/catch` tumbaba la app. Fix `d8878cd`: clasificación por ventanas de 15 600 muestras y `release()` blindado; CI run `51845910584` verde y APK `fe0c99d` probado en el Poco: ya no crashea, pero la clasificación todavía no devuelve resultados útiles. El modelo se descarga (no va en el APK). |
| C3 Reconocimiento del entorno | 🚧 | **Spec usuario 23-dic**: identificar la escena sonora y subir/bajar el volumen de reproducción con desvanecimiento (fade); opt-in default OFF. Requiere `RECORD_AUDIO` (no está en el manifest). |
| C4 Deduplicación por huella | ✅ | `DuplicateScanRepository` + `DuplicateScanActivity` + `FingerprintDecoder`. **Corregido en auditoría**: el ítem ⋮ no tenía handler, la cancelación no llegaba al repositorio, y las acciones de selección múltiple no incluían batch/renombrado. Regla 9: nunca borra. |
| C5 Archivos sin metadata | ✅ | `AudioIdentifyActivity`: selección de archivo, escaneo de metadatos incompletos, progreso/cancelación y apertura del editor. No aplica cambios automáticamente. |
| C6 Artista erróneo | ✅ | Detección acotada al editor por huella AcoustID, título coincidente y score ≥85%; no analiza automáticamente toda la biblioteca. |

### D. Estadísticas y Wrapped

| ID | Veredicto | Evidencia / nota |
|---|---|---|
| D1 Registro de eventos | ✅ | `PlayEventRecorder` + 3 hooks en `MusicService`. **Corregido en auditoría**: se guarda el género real y `durationMs` = duración de la canción (antes `genre=""` y duración 0). |
| D2 Wrapped | ✅ | `StatsViewModel`/`StatsFragment`, selector de período, transiciones (respeta «reducir movimiento»), top géneros con `genreAggregate`. **Corregido en auditoría** vía D1: antes «Top géneros» quedaba vacío. |
| D3 Emociones/mood | ✅ | `DjIaEngine.analyzeLyrics` + género→emoción en `StatsViewModel`; respeta `includeVault`. **Corregido** al poblarse el género. |
| D4 Stats públicas vs baúl | ✅ | `includeVault`, `PlayEventDao` con filtro SQL, triple toque en `StatsFragment`. |
| D5 Exportar Wrapped | ✅ | PNG (`StatsCardExporter`, FAB) + CSV/JSON (`StatsDataExporter`, overflow) con FileProvider; en modo público no exporta el baúl. |
| D6 Stats desde ListenBrainz/Last.fm | ✅ | Historial remoto ListenBrainz (`RemoteStatsAggregator` 12 tests + `RemoteStatsRepository` sync/cache + endpoints `getListens`/`getArtistStats` + sección manual en Stats + usuario LB en Ajustes). Verificado run `51303594180` (329 tests). |

### E. Scrobbling

| ID | Veredicto | Evidencia / nota |
|---|---|---|
| E1 Compat Pano | ✅/📐 | `sendPublicIntent` reempaqueta a `com.android.music.*` y bloquea el baúl; `MediaSessionCompat`. Queda verificarlo en un dispositivo real con Pano Scrobbler. |
| E2 Last.fm nativo | ✅ | `LastFmScrobbleService` (auth + `track.scrobble`, firma `api_sig`), Ajustes → Scrobbling, claves las pone el usuario. |
| E3 ListenBrainz | ✅ | `ListenBrainzService` (`submit-listens`, token del usuario). |
| E4 Cola offline | ✅ | `ScrobbleQueueRepository` (JSON atómico en `filesDir`, 500 ítems, 14 días) + `ScrobbleDispatcher` (backoff 60 s→30 min, jitter, `Retry-After`); sin WorkManager por decisión. |
| E5 Privacidad del baúl | ✅ | `ScrobbleRepository.shouldScrobble` invocado por `ScrobbleDispatcher` antes de encolar; opt-in reforzado en Ajustes. ANTES figuraba 📐 por error. |

### F. Baúl privado

| ID | Veredicto | Evidencia / nota |
|---|---|---|
| F1 Importar al baúl | ✅ | `VaultPickerFragment` (SAF árbol + multi-archivo) + `VaultRepository.addToVault` (copia + sha256). |
| F2 Ocultar de otras apps | ✅ | Blobs AES-GCM bajo `filesDir/vault/`, clave no exportable Android Keystore y migración atómica de archivos legados; cachés de reproducción temporales privadas y excluidas de backup. `.nomedia` no hace falta en `filesDir`. |
| F3 Reproducción privada | ✅ (fase 1) | `VaultSong`, `VaultSongMapper`, `Song.playbackUri()` en `RetroExoPlayer`/`CrossFadePlayer`/`MusicService`; `VaultPlaybackOrigin`; `sendPublicIntent` bloquea; `MusicPlayerRemote.playFromVault`/`playVaultQueue`; picker con reproducir todo/aleatorio y long-press quitar. |
| F4 Acceso oculto | ✅ | `view_gesture_zone`: long-press → baúl (`action_stats_to_vault`); triple toque → modo privado; sin entrada en menús. |
| F5 Stats separadas | ✅ | `includeVault` en `StatsRepository`/`PlayEventDao`. |
| F6 Backup/export del baúl | ✅ | Exportación/importación `.rmvault` cifrada con contraseña (PBKDF2 + AES-GCM) mediante SAF; combina contenido y omite hashes duplicados, sin incluir URIs de origen. |

### G. Reproductor / biblioteca (existente)

| ID | Veredicto | Nota |
|---|---|---|
| G1 Reproducción | ✅ | `MusicService`, `PlaybackManager`, `RetroExoPlayer`, `CrossFadePlayer`. |
| G2 Notificación/lockscreen/Auto/widgets | ✅ | `startForeground`, `CastPlayer`; sin cambios. **Estilo compacto opt-in**: `NOTIFICATION_COMPACT_STYLE` en `Constants.kt`, switch en `res/xml/pref_ui.xml`, `PreferenceUtil.notificationCompactStyle` (default `false`); `PlayingNotification.kt` en modo compacto oculta `largeIcon` y salta la carga de Glide. Los layouts custom `layout_notification_collapsed/expanded.xml` existen en `res/layout` pero PlayingNotification no los infla (no están cableados) |
| G3 Temas (26 estilos) | ✅ | Sin cambios. |
| G4 Playlists/favoritos/historial/play counts | ✅ | DAOs Room y `PlaylistsUtil`. |
| G5 Ecualizador | ⛔ | **Descartado por el usuario (23-dic)**: no se implementa EQ interno. Delega en el panel del sistema (`NavigationUtil.stockEqualizer`). |
| G6 Búsqueda por voz | ✅ | `RecognizerIntent` en `SearchFragment`. |
| G7 Backup/restore | ✅ | `BackupFragment`/`RestoreActivity`. |
| G8 Blacklist | ✅ | `providers/BlacklistStore.java` activo; `db/BlackListStoreEntity` quedó obsoleta (la migración 23→24 la dropea). |
| G9 Carátula grande en Tiny player (opt-in) | ✅ | `NOW_PLAYING_COVER_BIG` en `Constants.kt`; switch en `pref_now_playing_screen.xml`; `PreferenceUtil.nowPlayingCoverBig` (default `false`); strings en `strings_tiny.xml`. `TinyPlayerFragment.applyCoverSize()` agranda el contenedor a cuadrado de ~82 % del ancho (tope ~66 % del alto, centrado) solo si está ON; OFF deja el layout idéntico. **Verificado en CI** run `51232131847` (commit `1c24ad72`), 107 tests en verde; APK `RetroMusicPlayer-idioma-similar-lowram-stats-debug-1c24ad72.apk` |
| G10 Tinte de acento en widgets (opt-in) | ✅ | `WIDGET_ACCENT_TINT` en `Constants.kt`; switch en `pref_ui.xml`; `PreferenceUtil.widgetAccentTint` (default `false`); strings en `strings_widgets.xml`. Con OFF los 7 widgets quedan idénticos; con ON usan `RetroColorUtil.getMD3AccentColor` en textos/íconos. **Verificado en CI** run `51235371958` (commit `8f017df5`), 107 tests; APK `RetroMusicPlayer-widgets-tinte-debug-8f017df5.apk`. |

### H. Agrupación y organización

| ID | Veredicto | Nota |
|---|---|---|
| H1, H2 | 🅿️ | Excluidas definitivamente por el usuario (23-dic). |
| H3 Renombrado por patrón | ✅ | `RenameService` + `RenameFilesActivity` + `RenamePreviewAdapter`; preview, colisiones, baúl excluido, MediaStore actualizado. **Corregido en auditoría**: la acción ahora está en el menú de selección múltiple general (`menu_media_selection`), no solo dentro de playlists. |

### I. Infraestructura / verificación

| ID | Veredicto | Nota |
|---|---|---|
| I1 Build en CI | ✅ | Espejo público `FisioMirror/RetroMusicPlayer-build`, `build-apk.yml` (dispatch + push `dev`). El `android.yml` upstream también corre `./gradlew lint` y `app:assemble` release (no ejecutado en el espejo). |
| I2 Build local aarch64 | ⛔ | Faltan SDK 36/aapt2 x86-64 y JDK 21 en el dispositivo. **Descartado por el usuario (23-dic)**: solo CI de GitHub. |
| I3 Tests | 🚧 | JUnit local y tests de `TitleCleaner`/`DjIaEngine`; falta suite Android/instrumentación y ejecución debido al bloqueo de resolución del plugin Gradle. |
| I4 Rate limiter HTTP | ✅ | `HttpRateLimiter` (MB 1100 ms, LRCLIB 1500 ms, portadas 700 ms, AcoustID 500 ms; retry 429/503/502/408 con backoff+jitter). **Corregido en auditoría**: `IdentifyRepository` no lo usaba; ahora AcoustID y MusicBrainz pasan por el limitador. |
| I5 Cache metadata/portadas | ✅ | `MetadataDiskCache` guarda metadatos/letras con TTL 30 días en `filesDir`; las portadas usan Glide con caché disco automático. **Acción manual 23-dic**: «Limpiar caché de metadatos y letras» en Ajustes avanzados (`CLEAR_METADATA_CACHE`, `pref_advanced.xml`, `OtherSettingsFragment` con `MetadataDiskCache.clear()` en IO y toast de resultado; strings en `strings_cache_clean.xml`). **Verificada en CI** run `51236207988` (commit `5e95a1ea`), 107 tests; APK `RetroMusicPlayer-cache-clean-debug-5e95a1ea.apk`. Falta caché binaria dedicada y barrido periódico. |
| I6 APK generado | ✅ | Ver `docs/APK_NOTES.md` y la sección 5 de este informe. |

### J. Nuevas funciones (Wrapped + baúl)

| ID | Veredicto | Nota |
|---|---|---|
| J1 Room v25 `play_events` | ✅ | `MIGRATION_24_25`, DDL = entidad; DB en v27 con 24_25, 25_26, 26_27. |
| J2 `PlayEventRecorder` + hooks | ✅ | 3 hooks en `MusicService` (start/pause/complete) en `serviceScope.launch(IO)`. |
| J3 `StatsRepository` | ✅ | Top canciones/artistas/álbumes/géneros, minutos, skip rate, días activos, `includeVault`. |
| J4 `StatsViewModel` + `StatsFragment` | ✅ | Navegación `stats_fragment`, vista por Binding, menú overflow `action_stats`. |
| J5 Triple toque modo privado | ✅ | `view_gesture_zone` + `view_private_indicator`. |
| J6 Scrobbling excluyendo baúl | ✅ | ANTES figuraba 📐 como «placeholder»; está conectado al envío real (ver E5). |
| J7 Baúl (datos + import + UI) | 🚧 | Fase 1 y cifrado/backup implementados; queda paridad visual completa y validación en dispositivo. |
| J8 Long-press → baúl | ✅ | `action_stats_to_vault` desde `view_gesture_zone`. |

### DJ IA (sección J.LLM / J.A / J.B / J.C / J.D / J.V)

| ID | Veredicto | Nota |
|---|---|---|
| DJ-PACK | ✅ | `LlmPackManager` + `LlmPackConfig` + `DjIaSettingsFragment`/`pref_dj_ia.xml` (descarga con progreso, SHA-256, `.part` atómico; borrar con confirmación). El modelo no va en el APK. |
| DJ-LLM-A (1.5B) | ✅ (código) | `LlmDjAdapter` con llama-android 0.1.1 (arm64-v8a, gate 2,5 GB RAM, liberación en background). Modelo se descarga. |
| DJ-LLM-B (0.5B JSON) | ✅ (código) | `LlmDjAdapter.installedFallbackPack()`, `LlmPackConfig.FALLBACK_FILE`, validación de JSON. |
| DJ-LLM-C (determinista) | ✅ | `DjIaEngine`: `analyzeLyrics`, `detectVersion`, `buildMix` anti-fatiga, `sessionTitle`, `applyLiveCommand`. Usado por D3 y el adaptador LLM. |
| DJ-LLM-D (bajo RAM) | ✅ | Preferencia opt-in `dj_ia_low_ram` (`DJ_IA_LOW_RAM`, `PreferenceUtil.djIaLowRam`, switch en `pref_dj_ia.xml`, `strings_dj_lowram.xml`): `LlmDjAdapter.analyze()` va directo a `deterministic()` sin leer RAM ni cargar el modelo. Verificado en CI run `51232131847`. |
| DJ-A1 Crossfade adaptativo | 🚧 | Crossfade de duración fija en `CrossFadePlayer`; adaptativo (silencio/rampa) pendiente. |
| DJ-A2 BPM/key/loudness | 🚧 | Análisis bajo demanda lee y persiste BPM/key/ReplayGain/R128 de tags locales; falta cálculo DSP para pistas sin esos tags. |
| DJ-A3 Álbumes continuos | ✅ | `DjIaEngine.shouldCrossfade` protege álbumes Live/DJ set/conceptuales y el ajuste Audio permite desactivarlo globalmente. |
| DJ-A4 Silencios/intro-outro | ✅ | Verificado run `51260313365` (251 tests): `SilenceDetector` (20) + `SilenceEdgeMerger` (12) + Room v29 + UI completa (análisis manual en sesión, edición manual, umbrales en Ajustes DJ IA). |
| DJ-B1 Sesiones por bloques | ✅ | `DjSessionActivity` planifica Calentamiento/Pico/Cierre según energía, muestra los grupos y permite saltar al bloque siguiente. **Selección visible 23-dic**: checkboxes «Deep cuts» y «Throwbacks» en el diálogo de filtros (`strings_dj_curaduria.xml`); `buildMix` recibe `playCountBySongId` con bonus decreciente por reproducciones reales de los últimos 30 días (`play_events`, `includeVault=false`); 2 tests nuevos en `DjIaEngineTest`. Falta narrativa LLM. Verificado en CI run `51241222394` (166 tests, 0 fallos). |
| DJ-B2 Smart Mixes | 🚧 | `DjSessionActivity` aprovecha energía/mood persistidos en tags para ordenar; tags ausentes no excluyen pistas. **Idioma y similitud offline implementados (23-dic)** en `service/djia/`: `LanguageHeuristic.kt` (stopwords es/en/pt/fr/it/de, tokens ≥6, hits ≥2, ratio ≥0.25, empate → `""` neutral), `TrackSimilarity.kt` (perfil bpm/energy/mood/genre/year, ausentes = 0.5 neutral, bonus artista +0.10 y álbum +0.05, `rankSimilar` determinista sin `Random`), `DjIaEngine.MixRules.targetLanguage` (default `""`) y `MixAudioFeatures.language` (default `""`), señal en `Song.mixScore` (coincide 1f / distinto 0f / desconocido 0.5f, peso de preferencia 0.4 cuando `targetLanguage` no está vacío). Tests `LanguageHeuristicTest` (11 casos), `TrackSimilarityTest` (8), 3 nuevos en `DjIaEngineTest.kt`. **Cableado (23-dic)**: Room v28 (`DjAudioFeaturesEntity.language`, `MIGRATION_27_28`), `analyzeAudioTags()` detecta idioma (letra→título/artista/álbum), filtro de idioma en `showMixFilters` (2 letras, acepta `es-AR`) y botón `btnSimilarCurrent` («Similares a la actual») → `playSimilarToCurrent()` con `TrackSimilarity.rankSimilar` (límite 25). **Verificado en CI** run `51232131847` (commit `1c24ad72`), 107 tests en verde; APK `RetroMusicPlayer-idioma-similar-lowram-stats-debug-1c24ad72.apk` |
| DJ-B3 Recomendaciones offline | ✅ | `TrackSimilarity` offline determinista + «Similares a la actual» en `DjSessionActivity` + **recomendaciones dedicadas** (`RecommendationEngine` puro 17 tests + `RecommendationsActivity` con seed actual/gusto, anti-fatiga y motivo; entrada en menú de herramientas). Verificado run `51318912893` (346 tests). Sin vectores de audio/embeddings. |
| DJ-B4 Anti-fatiga | 🚧 | La sesión global aplica reglas anti-fatiga. **Decaimiento temporal 23-dic**: `service/djia/ArtistFatigueDecay.kt` (últimas 6 h, vida media 2 h, escala 0.25, tope 0.5; ignora skips rápidos y baúl — Regla 8) + 13 tests en `ArtistFatigueDecayTest.kt`; `artistFatigue` opcional en `DjIaEngine.buildMix` (descuenta del score sin excluir) y wiring en `DjSessionActivity.rebuild()`; 1 test nuevo en `DjIaEngineTest`. Verificado en CI run `51241222394` (166 tests, 0 fallos). |
| DJ-B5 Controles en vivo | 🚧 | Cuatro controles activos, campo de texto y STT push-to-talk. **Ampliado 23-dic**: `DjVoiceCommands` (parser puro es/en, 20 tests en `DjVoiceCommandsTest` verificado en CI run `51241222394`, 166 tests) ejecuta transporte (play/pausa/siguiente/anterior), volumen, aleatorio, repetir, «qué está sonando», reproducción por título y «abrí el baúl». Falta validación en dispositivo y LLM para frases libres complejas. |
| DJ-B6 Curaduría temporal | 🚧 | `maxMinutes` en `buildMix`. **Planificador por momento del día 23-dic**: `service/djia/DayPartMixPlanner.kt` (hora local → franja → ánimo/energía/BPM; deep cuts de madrugada, throwbacks de noche; preserva duración, filtros y anti-fatiga) + 12 tests en `DayPartMixPlannerTest.kt`; 5º perfil «Según el momento del día» en `DjSessionActivity` (strings en `strings_dj_momento.xml`). Verificado en CI run `51241222394` (166 tests, 0 fallos). |
| DJ-C1 Clasificador local | ✅ | `AudioTagService` + `AudioModelDownloader` + `YamnetLabelMap` + botón en editor y Ajustes (modelo descargable; en API<28 se oculta). |
| DJ-C2 Versiones/duplicados | ✅ | `detectVersion` + dedup C4 + **clustering de audio** (`AudioCluster.kt`, 14 tests) y sección en pantalla de duplicados. Verificado run `51254624956` (239 tests). |
| DJ-D1 Perfil de gustos | ✅ | **Contadores simples 23-dic**: `service/djia/TasteProfile.kt` (`fromEvents`: +1 completa, +0.5 parcial, −0.5 skip rápido <30 s; top artistas y géneros sin distinguir mayúsculas; franjas horarias; rachas actual/máxima/días activos; ignora `in_vault` por defecto — Regla 8) + 14 tests en `TasteProfileTest.kt`; tarjeta «Perfil de gustos (DJ)» en Stats (análisis manual de últimos 90 días, diálogo, strings en `strings_stats_taste.xml`). **Verificado CI `51239258057`** (`98af3758`): 127 tests en verde. |
| DJ-D2 Radar de salud | ✅ (base) | `Estado de biblioteca` en `DjSessionActivity` y panel «Salud de la biblioteca» en Stats (`LibraryHealthScanner.kt`, análisis manual a pedido, solo lectura, excluye el baúl): total, sin año, duplicados, sin metadatos completos, sin género, sin BPM, sin letra, sin portada, no legibles, títulos sucios (`TitleCleaner`), duplicados por título limpio y posibles versiones (`DjIaEngine.detectVersion`). Métricas de tags verificadas en CI run `51233536002` (commit `ac351f7a`), 107 tests; las 3 métricas extra (títulos sucios/duplicados limpios/versiones) verificadas en CI run `51234341406` (commit `b786b9d4`), 107 tests. Ejemplos concretos (hasta 10 por categoría, botón «Ver ejemplos» con diálogo) verificados en CI run `51237080818` (commit `1d1b833c`), 107 tests. **Score priorizado 23-dic**: `util/LibraryHealthPriority.kt` (índice 0–100 con pesos normalizados y prioridades por impacto; 11 tests en `LibraryHealthPriorityTest.kt`), línea «Índice de salud» en el resultado de Stats y sección «Prioridades» en el diálogo (strings en `strings_stats_priority.xml`). Score priorizado verificado en CI run `51241222394` (166 tests, 0 fallos). |
| DJ-D3 Sesión de rescate | ✅ | `RescueSessionPlanner.kt` (19 tests) + diálogo de oferta explícita en `DjSessionActivity`. Verificado run `51254624956` (239 tests). |
| DJ-D4 Modo Cápsula | ✅ | Implementado 23-dic (opción C, JSON mínimo local, sin nube, sin ZIP): `service/djia/CapsuleModel.kt` (`CapsuleExport` versionado: `app="RetroMusicPlayer"`, `schema=1`, `includesVault=false` siempre; `buildCapsule`, `sanitizeLastPattern`), `service/djia/CapsuleExportImport.kt` (`encode` Gson determinista; `decode` estricto sin excepciones con motivos `NOT_JSON`/`WRONG_APP`/`UNSUPPORTED_SCHEMA`/`VAULT_FORBIDDEN`/`MISSING_FIELDS`; export/import por SAF; `mergeLastPattern`), 20 tests en `CapsuleTest.kt`, 17 strings en `strings_dj_capsula.xml`, categoría «Modo Cápsula DJ» en Ajustes → DJ IA, y `PreferenceUtil.renameLastPattern` (precarga segura en `RenameFilesActivity`). `playlists` y `beforeAfter` vacíos en esta versión; el perfil importado es derivado/informativo y no recrea `play_events` ni toca el baúl (Regla 8). **Verificado en CI run `51243138633`** (186 tests, 0 fallos; fixes de compilación `JsonNull.INSTANCE`/`requireInt`/null-safety). |
| DJ-V-A…E y DJ-V-STT | 🚧 | Campo y STT push-to-talk visibles; TTS del sistema opt-in apagado por defecto. **LIMITACIÓN conocida (voz neuronal local)**: `piper-jni 1.4.1` no trae binarios Android (solo debian/macos/windows, sin AAR) y no hay NDK/fork viable; se mantiene el TTS del sistema + voz DJ existente, selector en **Apagado por defecto**. Falta validación de dispositivo. |

---

## 3. Gaps reales corregidos en esta auditoría

1. **C4 — «Duplicados por huella» en el menú ⋮ no abría nada.** `menu_main.xml` tenía `action_duplicates` con 0 referencias en Kotlin. Se agregó el handler en `HomeFragment`, `LibraryFragment` y `AbsRecyclerViewFragment` → `DuplicateScanActivity.newIntent(requireContext())`.
2. **A4/H3 — acciones de lote y renombrado poco accesibles.** «Editar tags de varios» y «Renombrar archivos» solo existían en `menu_playlists_songs_selection.xml` (playlists). Se agregaron a `menu_media_selection.xml`, que usan los adapters de canciones, álbumes, artistas y carpetas (todos derivan a `SongsMenuHelper`).
3. **D2/D3 — «Top géneros» y emociones por género nunca tenían datos.** `PlayEventRecorder.trackStarted` fijaba `genre = ""` y `durationMs = 0`, y ninguna consulta actualizaba el evento. Ahora lee el género del archivo con `MediaMetadataRetriever` (en IO) y guarda `song.duration`. Con eso `PlayEventDao.genreAggregate` y `StatsViewModel.computeEmotionDistribution` reciben datos reales; también corrige el campo `duration_ms` de las exportaciones.
4. **I4 — rate limiter incompleto.** `IdentifyRepository` llamaba a AcoustID y MusicBrainz directo. Ahora ambos pasan por `HttpRateLimiter` (AcoustID 500 ms; MusicBrainz comparte el cupo de 1100 ms con `MetadataRepository`) con reintento ante 429/503.
5. **A1 — limpieza de títulos solo existía como script externo.** Se agregó `util/TitleCleaner.kt` (quita sufijos entre paréntesis/corchetes, con separador y técnicos al final; conservador para no mutilar títulos legítimos) y el botón «Limpiar títulos» en el editor por lotes, con preview por archivo y snapshot para que «Deshacer» siga funcionando.
6. **C4 — «Cancelar» no detenía el escaneo.** `DuplicateScanActivity` no pasaba el `Job` a `scan()`. Ahora pasa `coroutineContext[Job]`, así el repositorio corta cooperativamente entre canciones.
7. **A7 — «Deshacer» del editor por lotes restauraba mal.** `performUndo` armaba un único mapa con los valores del último archivo del snapshot y lo escribía a todos: al deshacer un lote, todas las canciones quedaban con el título/artista/álbum del último archivo. Ahora recorre el snapshot y le escribe a cada archivo sus propios valores originales (también aplica a la limpieza de títulos).

Cada fix quedó en su propio commit y se verificó re-ejecutando grep/lectura de los archivos tocados.

## 4. Gaps documentados que quedan (no se implementaron en esta pasada)

- **A2/C6**: ampliar la detección de discrepancias al análisis revisable por lote; el editor individual ya ofrece sugerencias de alta confianza vía AcoustID.
- **A4**: ReplayGain expuesto en el editor individual (campos `replayGainTrackGain`/`replayGainTrackPeak`, validación con toast, `TagWriter.escribirCamposReplayGain`, `ReplayGainFormatter` con `Locale.ROOT`); quedan edición de nombres arbitrarios de campos custom; BPM, comentario y cinco slots `CUSTOM1`–`CUSTOM5` ya se editan individualmente y por lotes.
- **A7**: backup/restauración portátil de solo tags (el undo individual ya existe).
- **A8**: validación final de escritura por SAF/MediaStore en archivos reales sin path legible.
- **B2**: validación final de frames ID3 **SYLT** reales en v2.3/v2.4 y timestamp format 1/2.
- **C1**: validar fpcalc en dispositivo y sustituirlo por una alternativa moderna si la ABI antigua no carga.
- **I3**: ampliar la suite Android/instrumentación y ejecutar las pruebas locales JUnit.
- **I5**: caché binaria dedicada de portadas y barrido periódico (ya existe metadatos/letras con TTL, caché disco Glide y, desde 23-dic, limpieza manual de la caché de metadatos/letras en Ajustes avanzados).
- **DJ**: adaptativo A1, cálculo DSP A2 (la tabla existe), A3/A4, filtros por idioma y similitud offline B2/B3, clustering C2, pesos D1, radar/cápsula D2–D4 y voz/STT. La UI de sesión, perfiles, filtros ponderados disponibles y controles deterministas ya se añadieron después de esta auditoría; ver addendum §7.
- **E1**: verificar en dispositivo real que Pano Scrobbler recibe los broadcasts.
- **G5**: ecualizador interno. **G8**: la entidad Room `BlackListStoreEntity` quedó obsoleta (se puede limpiar en otra pasada).

## 5. Cómo probar lo corregido en el teléfono

1. **Duplicados**: Home → «Herramientas musicales» → «Duplicados por huella» → «Escanear duplicados». Durante el escaneo, «Cancelar» debe cortar el progreso (no sigue procesando en segundo plano).
2. **Tags avanzados**: abrir el editor individual y el editor por lotes; probar BPM, comentario y `CUSTOM1`–`CUSTOM5`, confirmar el preview, aplicar y probar «Deshacer» por archivo.
3. **Limpieza de títulos**: seleccionar varias canciones (o un álbum) → menú de selección → «Editar tags de varios» → «Limpiar títulos». Ver el preview, aplicar y probar «Deshacer».
4. **Renombrar**: seleccionar varias canciones → «Renombrar archivos» (además de playlists, ahora también en álbumes/artistas/carpetas).
5. **Wrapped**: reproducir algunas canciones con género etiquetado → Home → «Herramientas musicales» → Estadísticas → «Top géneros» debe listar géneros; la tarjeta de emociones debe moverse del vacío.
6. **Scrobbling**: Ajustes → Scrobbling, cargar token de ListenBrainz (o claves Last.fm) → reproducir una canción completa y confirmar en el perfil; una canción del baúl no debe enviarse salvo opt-in.
7. **AcoustID**: editor de una canción → botón visible «Identificar» con key cargada; la UI debe mostrar el error de límite en vez de colgarse si el servicio responde 429.
8. **Herramientas visibles**: Home → «Herramientas musicales»; abrir Identificar, Sesiones DJ, Duplicados, Estadísticas y Actividad. En el editor individual, probar los botones Buscar datos, Identificar, Análisis DJ y Analizar audio; cada uno debe abrir el mismo flujo que su opción anterior del menú ⋮.

## 6. Verificación de compilación y entrega

- **Build de auditoría (verde)**: espejo `FisioMirror/RetroMusicPlayer-build`, workflow `build-apk.yml` disparado por `workflow_dispatch`, tarea `app:assembleNormalDebug`.
  - **Run**: [`51062959965`](https://github.com/FisioMirror/RetroMusicPlayer-build/actions/runs/51062959965) (attempt 1), job `157663746869`, conclusión **success** (22-dic-2026, 12:56–13:00 UTC).
  - **Commit compilado**: snapshot `741dd3b0584a8db34ba8781c2fbb17bfcd962d91` (`audit build 23764fa`), con el árbol exacto de `23764fa2cee925331fb23d601d1e4bdd4e90550c` (rama `dev`, base `5fb4530`). Los commits posteriores a `23764fa` solo tocan documentación (`FEATURE_INVENTORY.md`, esta matriz), no el binario.
  - **Artifact**: `retro-debug-apk` (id `17548908398`, zip de 50 975 228 bytes con `normal/debug/app-normal-debug.apk`, 86 022 567 bytes).
  - **SHA-256 del APK**: `e64d661e04df78c55c965fe2d352500a30445380ff10d42413124f12942e47e9`.
  - **Copias**: `/public/projects/RetroMusicPlayer-APK/RetroMusicPlayer-audit-funcional-debug-741dd3b0.apk` y `/storage/emulated/0/Download/RetroMusicPlayer-audit-funcional-debug-741dd3b0.apk` (mismo SHA-256).
  - **Validación estática del APK** (script `/tmp/opencode/audit/validate-apk.py`, sin aapt/apksigner): ZIP íntegro (`testzip` OK, 2540 entradas), `AndroidManifest.xml` con package `code.name.monkey.retromusic`, bloque de firma APK Sig presente (par v2 `0x7109871a` + relleno verity `0x42726577`, 4088 bytes, tamaños coherentes; sin firma v1 `META-INF`, normal en debug moderno), 18 libs nativas (11 `arm64-v8a` + 7 `armeabi-v7a`, incluidas `libfpcalc.so`, `libllama.so`, `libLiteRt.so`, `libmediapipe_tasks_audio_jni.so`), y presentes en `resources.arsc`/dex los strings `batch_tag_clean_titles`, `batch_tag_cleaned`, «Limpiar títulos» y las clases `TitleCleaner`, `DuplicateScanActivity`, `PlayEventRecorder`, `BatchTagEditorActivity`.
- **Antecedentes**: los runs `50960633621` (`DuplicateScanActivity.kt:105`, argumento `Job?`) y `50961668223` (`RenameService.kt:126`, `Unresolved reference 'status'`) fallaron en `:app:compileNormalDebugKotlin` y se corrigieron en commits posteriores; `50962293650` (snapshot `35b29847`) terminó verde antes de los últimos fixes. El run `50964863435` (snapshot `2bbe6c08`) quedó encolado sin runner y su cancelación devolvió 409. El run vigente es `51062959965`.
- `./gradlew lint`, `test` y `app:assemble` release (los de `android.yml`) **no** se ejecutaron en el espejo: siguen pendientes de verificación.
- **Run `51228422033`** (commit `013aeb26`, rama `main`): `app:assembleNormalDebug` + `testNormalDebugUnitTest` en verde. Incluye **ReplayGain** en el editor individual y **SYLT** (lectura/escritura ID3v2). **APK archivado**: `RetroMusicPlayer-replaygain-sylt-debug-013aeb26.apk`.
- **Run `51232131847`** (commit `1c24ad72`): build debug + 107 tests unitarios en verde. Incluye Tiny carátula grande (G9), idioma + similitud offline con cableado Room v28/filtro/cola similar (DJ-B2/B3), `dj_ia_low_ram` (DJ-LLM-D) y panel de salud en Stats (versión inicial, DJ-D2). **APK archivado**: `RetroMusicPlayer-idioma-similar-lowram-stats-debug-1c24ad72.apk` (sha256 `e15cbd8affa61d0b9de3a12a6b5c714ec7b4f5bd242d5c99d8aeed2e538367d6`).
- **Run `51233536002`** (commit `ac351f7a`): build debug + 107 tests en verde. Incluye el radar de salud con lectura de tags (sin metadatos completos, sin género, sin BPM, sin letra, sin portada, no legibles). **APK archivado**: `RetroMusicPlayer-radar-tags-debug-ac351f7a.apk` (sha256 `b6544f60ed5531457e3db4c694e129ea1d1aa1f633b110dbc825091d50ba668c`).
- **Run `51234341406`** (commit `b786b9d4`): build debug + 107 tests en verde. Incluye radar con títulos sucios, duplicados por título limpio y posibles versiones (DJ-D2). **APK archivado**: `RetroMusicPlayer-radar-sucio-versiones-debug-b786b9d4.apk` (sha256 `0394e29dd6d13b6bf2440a365a844611941169d55a21abb5d783916d76235705`).
- **Run `51235371958`** (commit `8f017df5`): build debug + 107 tests en verde. Incluye el tinte de acento opt-in en los 7 widgets (G10). **APK archivado**: `RetroMusicPlayer-widgets-tinte-debug-8f017df5.apk` (sha256 `039bdead80fa551d777aaf802150f12e2d38c8bc924488bfd95ef19fc548c67b`).
- **Run `51236207988`** (commit `5e95a1ea`): build debug + 107 tests en verde. Incluye la acción manual «Limpiar caché de metadatos y letras» en Ajustes avanzados (I5). **APK archivado**: `RetroMusicPlayer-cache-clean-debug-5e95a1ea.apk` (sha256 `3cc51c2fab8574e88bb28505309fbb1638a0dbb6f8289945df767a692c0c4218`).
- **Run `51237080818`** (commit `1d1b833c`): build debug + 107 tests en verde. Incluye los ejemplos concretos del radar de salud (botón «Ver ejemplos», D5b/DJ-D2). **APK archivado**: `RetroMusicPlayer-radar-ejemplos-debug-1d1b833c.apk` (sha256 `9cf6646f3e2a7b886eb1d57b50108c9f01a6b65422641d510024974baba3de01`).
- **Run `51238053643`** (commit `83564afa`): build debug + **113 tests** en verde (4 repository + 67 djia + 42 util; incluye los 6 tests nuevos de `LibraryHealthSummaryTest`). **APK archivado**: `RetroMusicPlayer-tests-resumen-salud-debug-83564afa.apk` (sha256 `5ce9344d4ece96a5956b0ea9d09e72217d140d5ca857d363a033e4ce1d40f8cd`).
- **Run `51239258057`** (commit `98af3758`): build debug + **127 tests** en verde (incluye `TasteProfileTest` 14/14). Implementa el perfil de gustos local DJ-D1 (contadores simples + tarjeta manual en Stats). **APK archivado**: `RetroMusicPlayer-perfil-gustos-debug-98af3758.apk` (sha256 `68d14a54143cd2bc023062d2514a9de4d10dd140256d28fc80f45f0ca4fdbd6f`).
- **Run `51241222394`** (commit `1d12fd75`, árbol de `29a5295`): build debug + **166 tests** en verde (0 fallos, 0 ignorados; 127 previos + 12 `DayPartMixPlannerTest` + 13 `ArtistFatigueDecayTest` + 2 `DjIaEngineTest` + 11 `LibraryHealthPriorityTest`). Incluye el planificador por momento del día DJ-B6 (`DayPartMixPlanner`), el decaimiento temporal anti-fatiga DJ-B4 (`ArtistFatigueDecay` + `artistFatigue` en `buildMix`), la selección visible de deep cuts/throwbacks DJ-B1 (checkboxes + `playCountBySongId` con conteos reales de 30 días) y el índice de salud priorizado DJ-D2 (`LibraryHealthPriority` + sección «Prioridades» en Stats). **APK archivado**: `RetroMusicPlayer-dj-momento-fatiga-deepcuts-salud-debug-1d12fd75.apk` (sha256 `308eeebfd93157d3031d7a496909c8ec8507f718ac1242ddc324419c62daf749`); reportes en `test-reports-1d12fd75`.
- **Modo Cápsula DJ-D4** (`CapsuleModel` + `CapsuleExportImport` + 20 tests en `CapsuleTest`): **verificado en CI run `51243138633`** (186 tests).
- Nota: el «67 tests» de runs anteriores correspondía al paquete `service.djia`; corregido al total real (107 tests) en todos los runs desde `51232131847` según los reportes archivados.

## 7. Addendum — Smart Mixes y enriquecimiento (main)

Esta sección registra trabajo posterior a la base auditada arriba; no sustituye sus resultados ni declara la nueva oleada compilada.

- `DjSessionActivity` ofrece perfiles Gym/Madrugada/Enfoque/Fiesta, filtros de género/década/BPM/mood y orden ponderado. Las pistas con atributos ausentes reciben puntuación neutral y no se descartan.
- El enriquecimiento manual reutiliza MusicBrainz con fallback iTunes/Deezer, AcoustID y YAMNet local. NVIDIA AI es opcional: API key del usuario protegida con Android Keystore y confirmación por consulta; solo recibe los tags locales mostrados, no resultados de búsquedas, audio, rutas ni letras. Las propuestas cloud quedan explícitamente sin verificar; se revisan en el editor y nunca se escriben solas.
- Home muestra accesos directos a identificación, Sesiones DJ, duplicados, estadísticas y Actividad; el editor de canciones deja a la vista búsqueda de metadatos, identificación por huella y análisis local/DJ. Los accesos y el menú reutilizan un lanzador compartido para no divergir de destino.
- Si el enriquecimiento DJ no encuentra datos, mantiene la pista en la mezcla con scoring neutral y expone «Abrir editor de tags», desde donde se pueden probar las acciones visibles de metadata/huella/audio sin abandonar el flujo.
- DJ IA incluye campo de texto visible y botón push-to-talk para los cuatro comandos principales; reconoce frases deterministas y nunca escucha en segundo plano. El TTS usa la voz del sistema únicamente cuando se activa en Ajustes → DJ IA; de no existir voz adecuada, permanece en modo nota/silencio.
- UX1 añade una bandeja local accesible desde Home y el menú, con marcas de lectura y borrado confirmado. Guarda solo tipos de evento y marcas de tiempo en historial atómico limitado a 100 entradas; integra análisis/enriquecimiento DJ y descargas de modelos, sin conservar tags, nombres ni rutas. Falta integrar respaldos y scrobbling.
- Permanecen pendientes el eje idioma, similitud offline/vectorial y cálculo DSP de BPM/loudness no presentes en tags. Build y pruebas de esta oleada aún no están verificados por el bloqueo de resolución de plugins Gradle descrito en la sesión de implementación.

## 8. Integración del trabajo de Copilot (23-dic-2026)

- **Integración**: los 10 commits de `copilot/latest-apk-2026-12-23` (`741dd3b0..3d76ecf9`, espejo `FisioMirror/RetroMusicPlayer-build`) se aplicaron con cherry-pick sobre `dev@25d8fc9` (rama local `copilot-integracion`). El espejo es un commit raíz huérfano: no admite merge normal. El run `51211370516` (rama Copilot original) falló en `:app:compileNormalDebugKotlin`; el "Fix Kotlin compilation" de `3d76ecf9` estaba incompleto (faltaba cerrar `copyToCache` en `AudioIdentifyActivity` y 4 botones `quick*` sin safe-call en `SongTagEditorActivity`). Ambos corregidos.
- **Primer build verde del árbol integrado**: run [`51216189639`](https://github.com/FisioMirror/RetroMusicPlayer-build/actions/runs/51216189639) (commit `1558da62`, 23-dic 01:13–01:19 UTC, job `158194665021`, paso `app:assembleNormalDebug` success).
  - Artifact `retro-debug-apk` (id `17614805813`, zip 51 163 370 bytes → `normal/debug/app-normal-debug.apk`, 86 307 743 bytes).
  - SHA-256: `25f48ab308a4e7f30bffb5ae7fe0c167ea9d4541b0367c72ca1b3b0569bc7350`.
  - Copia: `/public/projects/RetroMusicPlayer-APK/RetroMusicPlayer-copilot-integrado-debug-1558da62.apk`.
- **Auditoría de los 3 bloques de Copilot** (informes en `/tmp/opencode/copilot-scan/audit-b1-dj.md`, `audit-b2-vault.md`, `audit-b3-tags.md`, contra el objeto `3d76ecf9`) y correcciones aplicadas en `copilot-integracion@6e22089` (árbol = `copilot-build@307f31e`, pusheado al espejo):
  - **DJ/IA**: `RECORD_AUDIO` declarado y pedido en runtime solo al tocar el mic (push-to-talk, sin escucha continua); `DjSessionActivity` lee tags con `AudioFileIO.read(...).tag` (no `tagOrCreateDefault`, Regla 9); "cambia de vibra" cicla moods de forma determinista sin repetir el actual; `firstAvailableTag` acepta tag nulo.
  - **Baúl/scrobble**: `backup_rules.xml` y `data_extraction_rules.xml` excluyen `vault/`, `vault-playback/`, `scrobble_queue.json` y los prefs `retro_scrobble_keys`, `retro_dj_identify_keys`, `retro_nvidia_ai_key`, `vault_crypto`. Se mantiene el modo `COMPLETE` como opt-in explícito documentado (la privacidad por defecto es `DISCREET`). `DEFAULT_BUFFER_SIZE` no es un bloqueo: es la constante pública `kotlin.io.DEFAULT_BUFFER_SIZE` (importada por defecto en Kotlin).
  - **Tags/letras/caché**: undo individual en Android 11+ y editor por lotes escriben por SAF (`writeTagsToFilesR` → `MediaStore.createWriteRequest` → copia al `Uri`), pasando URIs desde `SongsMenuHelper`; `AbsTagEditorActivity.getAudioFile` cachea por path (no una única instancia stale); `MetadataDiskCache` con mutex y tope de 50 MB con evicción por antigüedad; `TagWriter.writeTagsToFilesR` borra las copias temporales si aborta por campo inválido.
  - **DJ-LLM-B**: botón propio «Descargar pack compacto (0.5B)» con estado, chequeo de espacio y verificación de tamaño/SHA-256 (`LlmPackConfig.FALLBACK_*`), más `installedFallbackPack()`.
  - **Tests**: nuevos bordes en `DjIaEngineTest` (vibra determinista, `sessionTitle`, `buildMix` vacío/`maxMinutes=0`) y `AudioTagFeatureParserTest` (loudness -999, R128 negativo, género/mood).
- **Pendiente verificado en el siguiente run** `51217288553` (commit `307f31ea`): fixes + tests + pack 0.5B. Las pruebas JUnit locales siguen sin poder correrse en el teléfono (resolución de plugins Gradle bloqueada); el CI de este workflow solo ejecuta `assembleNormalDebug`, no `test`.

## 9. Expansión DJ (23-dic-2026)

- **DJ-A2 — DSP local conectado**: nuevo `service/djia/AudioDspAnalyzer.kt` (puro, sin Android: BPM por autocorrelación de la envolvente de onsets, loudness RMS→dBFS clamp -60..0, energía 0..1, heurística de medio/doble tempo) + `service/djia/AudioPcmDecoder.kt` (MediaCodec + MediaExtractor, hasta 20 s de PCM 16-bit del inicio, deadline de 8 s, devuelve `sampleRate`/`channels` reales). En `DjSessionActivity.analyzeAudioTags()`: cuando el tag no trae BPM o loudness, se decodifica y analiza en el mismo hilo IO (cancelable con el botón actual, se salta el baúl vía `VaultCryptoStore.isVaultFile`); la energía se toma del DSP si el tag no tenía BPM. `dj_audio_features.source` = `dsp` (sin tags) o `tags` (con tags completados). Strings de resultado actualizadas (`dj_session_analysis_done/none`). Verificación: `./gradlew app:testNormalDebugUnitTest` en CI (run con los tests JUnit en verde antes de esta integración; este cambio lo valida el siguiente run).
- **Tests DSP**: `AudioDspAnalyzerTest.kt` (8 tests: clics 90/120/140 BPM, silencio, seno 440 Hz, PCM16 vs ShortArray, estéreo≈mono, bordes vacíos). Errores de compilación corregidos antes de subir: se quitó `import kotlin.math.coerceIn` (no existe; `coerceIn` es método de `Float`/`Int`) y un comentario con `#` en el test.
- **En curso (workers)**: parser de comandos de voz/texto `DjVoiceCommands.kt` + tests; planes read-only `plan-ui-personalizacion.md` (9 propuestas, 0 dependencias nuevas) y `plan-dj-control.md` (tabla comando→acción, pseudocódigo de integración) en `/tmp/opencode/copilot-scan/`.
- **Verificado en el plan UI**: el modo "Just Black" ya usa `colorSurface=#000000` (`Theme.RetroMusic.Base.Black` → `@color/blackColorSurface`), así que la propuesta de "AMOLED puro" ya está cubierta de base.
- **Personalización (estilo Spotify/Apple Music, opt-in)**: switch «Color de la portada en la notificación» en Ajustes → Personalización → Notificaciones (`pref_ui.xml`, clave `notification_accent_from_album`, default off; getter `PreferenceUtil.notificationAccentFromAlbum`). `PlayingNotification` limpia el tinte al cambiar de pista (`clearAlbumAccent`) y, cuando Glide entrega el bitmap, aplica `Palette.from(bitmap).generate()` → `vibrantSwatch?.rgb ?: dominantSwatch?.rgb` con `setColor` + `setColorized(true)`; si falla o está apagado queda el color del tema. En modo discreto del baúl no se aplica (es `clearAlbumAccent` antes del return). No toca la lógica de acciones ni el canal de notificación.
- **Descartado por ya existir**: "like animado" en el reproductor (ya usa `avd_favorite`/`avd_unfavorite` en `AbsPlayerFragment`, `FullPlaybackControlsFragment`, `GradientPlayerFragment`, etc.) y "AMOLED puro" (`black_theme` ya usa `Theme.RetroMusic.Base.Black` con `colorSurface=#000000`).
- **DJ-V-STT / comandos de voz y texto (23-dic)**: nuevo parser puro `service/djia/DjVoiceCommands.kt` (sin Android: `normalize` minúsculas + sin diacríticos + sin puntuación/apóstrofos; `parse` → `Command` sellado: `PlayPause`, `Pause`, `Resume`, `Next`, `Previous`, `VolumeUp/Down/Set`, `ShuffleToggle`, `RepeatToggle`, `NowPlaying`, `OpenVault`, `MoreEnergy`, `CalmDown`, `ChangeVibe`, `NextBlock`, `PlayQuery`, `Unknown`; nunca lanza excepción). Tests `DjVoiceCommandsTest.kt` (20 casos JUnit 4: acentos, inglés/rioplatense, volumen clamp 0..100, «bajale al volumen» vs «bajale», `play` con/sin query, baúl/now playing, vacío/unknown). Integración real en `DjSessionActivity.applyTypedDjCommand()` → `executeDjVoiceCommand()`: transporte por `MusicPlayerRemote` (`pauseSong`, `resumePlaying`, `playNextSong`, `playPreviousSong`), volumen por `AudioManager.STREAM_MUSIC` (paso 0 sin UI, `setStreamVolume` con máximo real del dispositivo), modos con `toggleShuffleMode()`/`cycleRepeatMode()` y lectura de `shuffleMode`/`repeatMode`, `NowPlaying` con `currentSong`, `PlayQuery` busca en IO con `SongRepository.songs(query)` (TITLE LIKE) y si no hay resultados filtra `librarySongs` por título/artista antes de `openQueue(matches, 0, true)`, `OpenVault` lanza `MainActivity` con extra `OPEN_VAULT` (nuevo en companion) que navega a `R.id.vault_picker_fragment` en `onCreate` y `onNewIntent`, y los comandos de sesión siguen por `DjIaEngine.applyLiveCommand` + `playNextBlock()`. La nota TTS recibe la frase final directa (opt-in; apagada por defecto → solo subtítulo/estado). El texto desconocido conserva `dj_session_voice_unknown` y no borra el campo. Verificación: run CI `51221852280` (sha `092a5c99`) SUCCESS: build + `testNormalDebugUnitTest` con 51 tests en verde (reportes en `RetroMusicPlayer-APK/test-reports/`; APK archivado `RetroMusicPlayer-voz-dj-debug-092a5c99.apk`, sha256 `f5c60c48…`). El run previo `51220930554` compiló OK y falló solo el test nuevo `bajaleAlVolumenEsVolumenYNoCalmDown` (faltaba `bajale` en la lista de volumen), corregido en `cc0e592`.
- **Fix parser E1**: se corrigió `normalize` para quitar puntuación/apóstrofos (test `¿Qué está sonando?` → `que esta sonando`, `what's playing` → `whats playing`), se agregó `louder`/`quieter` sueltos, se desambiguó `bajale al volumen`, se calificaron todos los usos `Command.*` (Kotlin no resuelve miembros anidados sin calificar) y se agregó test de `bajale al volumen`.
- **Letras con auto-scroll configurable (23-dic)**: `CoverLrcView.updateTime` ya recibía la posición de reproducción (vía `PlayerAlbumCoverFragment` y `LyricsFragment`) y centraba la línea activa con `smoothScrollTo`. Se agregó la preferencia `lyrics_auto_scroll` (constante en `Constants.kt`, getter `PreferenceUtil.isLyricsAutoScroll` default **true** para no cambiar la experiencia existente, switch en `pref_now_playing_screen.xml`, strings en `values/strings.xml`): ON mantiene el scroll suave; OFF deja la letra fija (solo resalta). Además, al tocar/arrastrar la letra el auto-scroll se pausa ~3 s (`mAutoScrollPausedUntil`, `isAutoScrollPaused()` con `isTouching`/`isFling`/uptime) y reanuda solo. Sin letra o sin timestamps `hasLrc()` sigue short-circuitando (sin crash). Verificación estática: balance 0 y XML bien formado; pendiente run CI que incluye este cambio.
- **Editor de tags protegido contra el baúl privado (23-dic)**: `VaultCryptoStore.isVaultFile(context, File)` ya lo usaban DJ/Smart Mix y el lote de renombrado, pero `activities/tageditor/*` no: escribir tags sobre un blob cifrado (AES-GCM en `filesDir/vault/`) lo corrompe. Se agregó guard centralizado en `TagWriter.isVaultFile(context, path)` (chequea nulo/vacío y `VaultCryptoStore.isVaultFile`) en `writeTagsToFiles` y `writeTagsToFilesR` (salta el archivo, cuenta fallo, no lanza; `filePaths` nulo pasa a `emptyList()`). En `AbsTagEditorActivity` (`writeValuesToFiles`, `confirmUndoIndividualTagEdit`, `writeTags`) y `BatchTagEditorActivity` (`applyCleanedTitles`, `applyChanges`, `writeBatchViaSaf`, `performUndo`) se filtra antes de escribir: todo-baúl → aborta con `Toast`; lote mixto → escribe solo los seguros y avisa cuántos se omitieron. Strings `tag_editor_vault_blocked` y `tag_editor_vault_mixed` en `values/strings.xml`. `LyricsFragment` sigue cubierto por el guard de `TagWriter` (sin Toast propio). Verificación: run CI `51224770991` (sha `913cc7ac`) SUCCESS con build + 51 tests (APK archivado `RetroMusicPlayer-baul-guard-debug-913cc7ac.apk`; reportes en `RetroMusicPlayer-APK/test-reports-913cc7ac/`). El run previo `51223977557` falló en compilación: `applyChanges` (no suspend) usaba `withContext(Dispatchers.Main)`; corregido a `showToast` directo en `913cc7ac`.

## 10. Limitaciones conocidas

- **Voz neuronal local (TTS)**: `piper-jni 1.4.1` no publica binarios para Android (solo paquetes debian/macos/windows y no hay AAR), y no hay un fork con NDK viable en el proyecto. Por eso se mantiene el **TTS del sistema** + la **voz DJ existente** (`DjSessionActivity`), con el selector en **Apagado por defecto** y fallback seguro a subtítulo/silencio. Cualquier intento de integrar Piper/Kokoro requeriría compilar nativo para arm64-v8a/armeabi-v7a y está descartado mientras no haya un AAR o fork mantenido.

## 11. YouTube (descarga de música) — 24-dic-2026

| ID | Veredicto | Evidencia / nota |
|---|---|---|
| Y1 Descarga de música desde YouTube | ✅ | Buscador real con **NewPipe Extractor v0.27.1** (sin API key, vía JitPack) + descarga HTTP de audio en foreground service (tipo `dataSync`, notificación ID 2). `YouTubeSearch.kt` usa `YoutubeSearchQueryHandlerFactory.fromQuery` (válido, heredado) y extrae el `videoId` desde `item.url` (StreamInfoItem no tiene getId()). `StreamInfo` desde `.stream`; `AudioStream.format?.suffix` para extensión; `take(120)` para truncar título. Calidades: best/high/medium/low/opus. Post-procesado con metadatos + portada + letra (LRCLIB). `FOREGROUND_SERVICE_DATA_SYNC` en manifest, `provider_paths.xml` expone `cache-path vault_playback`. Preferencias en `PreferenceUtil` (`youtubeDownloadEnabled`, `youtubeDownloadQuality`). Strings en `strings_youtube.xml` (archivo propio, no se toca `strings.xml`). Pantalla `YouTubeDownloadActivity` + `activity_youtube_download.xml`. **CI verde run `51506649968` (commit `86246f4`, 471 tests, 0 fallos); APK `RetroMusicPlayer-APK/retro-debug-20261224-0020.apk`**. **Pendiente dispositivo**: validar búsqueda/descarga real; yt-dlp/ffmpeg reales ausentes en assets (solo README); `usesCleartextTraffic=true` y `restoreAnyVersion=true` preexistentes, no tocados. |
