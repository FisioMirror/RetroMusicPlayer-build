# PENDIENTES PARA EL 100 % — lista reauditada contra el código

**Rama verificada:** `vibe/dj-features-0cc467` @ `714e788` (28-dic-2026)
**Origen de esta reauditoría:** `ci-test-apk` @ `1109075`, corregida para `vibe`. No se porta `c1d570b` de `ci-test-apk`: cambiaba `@Synchronized` (válido en Kotlin) por `@JvmSynchronized`, que no existe. En `vibe`, `RulePlaylistStore` y `LyricsTranslationStore` usan `@Synchronized` válido.
**Método:** cada fila se contrastó con archivos, clases, llamadores y tests reales en `app/src`, `app/src/normal`, `app/src/fdroid`, `app/src/test*` y Gradle. Donde la documentación anterior y el código discrepan, **manda el código**.
**Estado de compilación:** no hay Gradle/kotlinc local y CI está pausado por decisión del usuario. “✅ código” significa **“existe y está cableado”**, no “compila” ni “probado en dispositivo”.

Leyenda: ✅ hecho en código (falta CI/validar) · 🟡 parcial · ❌ no existe en código · 📱 sólo verificable en dispositivo · 🔒 bloqueado externamente · ⛔ descartado por decisión

> **Nota:** esta versión reemplaza la foto de `22db603`. Varias filas viejas (A1, A2, A5, A6, A9, B1, B3, B4, C2, C5, C6, D1, E1–E4, F2, G6/N10, I5, N14, DJ-A1, DJ-PACK, DJ-B1, DJ-D2) ya no reflejaban el código.

---

## 0. Bloqueantes de compilación y bugs críticos (prioridad 0)

| # | Problema | Evidencia | Qué rompe |
|---|---|---|---|
| 1 | `TaskCenter`/`TaskHandle` incompletos y API incompatible | `service/tasks/TaskCenter.kt`: sólo hay `TaskCenter`, `TaskStatus`, `TaskId`, `enqueue/enqueueBlocking/status/cancel/cancelAll/purgeCompleted/runNow`. Faltan `TaskHandle`, `TaskKind`, `TaskInfo`, `TaskState`, `TaskCenter.start`, `TaskCenter.tasks`, `clearFinished`, `togglePause`, `remove`. `all()/active()/pending()` exponen `TaskEntry`, que es `private` (error de visibilidad). `processQueue()` lanza un job vacío: no ejecuta el bloque y nunca marca `COMPLETED`/`FAILED` | `TaskCenterActivity`, `SongTagEditorActivity` (C2), `DjIaSettingsFragment` (modelos/DJ-PACK), `YouTubeDownloadService` (N2), `AudioTagService`/`AudioModelDownloader`/`LlmPackManager` (importan `TaskHandle`), `TaskCenterTest` |
| 2 | Entorno de escena ambiental (C3) no compila | Tipos duplicados (`AudioScene`, `SceneAnalysis`, `VolumeMapping`, `SceneConfig`, `SceneVolumePolicy`) en `AudioScene.kt` y `SceneVolumePolicy.kt`; `object AmbientSceneRuntime` duplicado en `AmbientSceneController.kt` L164-187 y `AmbientSceneRuntime.kt` L26-122; `MainModule.kt:108` y `AmbientSceneRuntime.kt:99` llaman `AmbientSceneController(ctx)` con 1 argumento (constructor exige `context, detector, policy`); `AmbientSceneRuntime.kt:103` llama `ctrl.applyAnalysis(analysis, config)`, inexistente | Todo `service/scene` y **C3** |
| 3 | Test de AAC falla | `service/identify/AudioHeaderValidator.kt`: el chequeo MP3 (`0xFF 0xFx`, L126) va antes que AAC ADTS (`0xFF 0xF1`, L155); `AudioHeaderValidatorTest.detectaAacAdts` envía `FF F1` y espera AAC | `AudioHeaderValidatorTest` (identify) |
| 4 | TTS singleton queda muerto tras la sesión DJ | `DjSessionActivity:173` inyecta `TtsEngine`; `onDestroy()` L1910 llama `ttsEngine.shutdown()` sobre el singleton de `AndroidTtsEngine`; `isReady` sigue `true` y no se reinicializa | DJ-V-B / voz del DJ tras salir de una sesión |

---

## 0.bis Contradicciones documentales — resueltas leyendo el código

| Tema | La doc vieja decía | El código dice hoy | Veredicto |
|---|---|---|---|
| A1 limpieza | ❌ | `TitleCleanEngine`, `TitleCleanRules`, diálogo y prefs cableados | ✅ código |
| A2/C6 score | ❌ | `MatchConfidence` + prefs + UI + `MatchSignalsFactory` cableados | ✅ código |
| A2 descartes | sin UI | `DismissedSongsDialog` en Avanzado + persistencia | ✅ código |
| A9 previews | ❌ | `previewCleanTitles`/diff con undo | ✅ código |
| B1/B3/B4 | 🟡/❌ | calidad, candidatas ±10 s + forzar refresco, desfase global | ✅ código (B4 sin tap por línea) |
| B6 traducción | “la clase no existe” | `LyricsTranslator` + `LyricsTranslationStore` + acción + caché; motor real ausente (`PassthroughEngine`) | 🟡 (falta motor real; el store compila con `@Synchronized`) |
| Stores G4/G7 | (en `ci-test-apk` eran bloqueante por `@JvmSynchronized`) | En `vibe`, `RulePlaylistStore` y `LyricsTranslationStore` usan `@Synchronized` | ✅ sin bloqueo de anotación en esta rama |
| C2 YAMNet | faltan voz/CPU/retry | `voiceScore`, `instrumental`, CPU forzada, reintento con `.part`/SHA-256 y UI | ✅ lógica; **no compila por TaskCenter** |
| C5 bandeja | sin reintento/backoff | `PendingTagRetryPolicy` ±3 s + backoff 60 s→30 min + rank; cola persistente y UI | 🟡 (✅ manual, ❌ automático) |
| C6 artista erróneo | ❌ | `ArtistMismatch*` cableado + heurísticas locales | ✅ código |
| DJ-A1 marcadores | “siempre null” | `CrossfadeMarkerStore.ensure/planMarkers` en `CrossFadePlayer` y `DjSessionActivity` | ✅ código |
| C3 controller | “no cableado” | Cableado en `MusicService` (L337/401/1294), `CrossFadePlayer` y `DjIaSettingsFragment` | 🟡 cableado pero **no compila** |
| DJ-PACK | sin Range/Wi-Fi/rollback | Range/206/416, `.part`, rollback `.bak`, Wi-Fi-only default y gate | ✅ código |
| DJ-LLM | “interfaz no existe” | `LlmEngine` + `MockEngine` existen; `LlmDjAdapter` no usa la interfaz | 🟡 |
| DJ-B1/B2 | no se puede guardar | `SmartMixPlaylistBuilder` + guardado como playlist | 🟡 (falta compartir) |
| DJ-D2/N1 | ❌ | `HealthFlags`, score, `LibraryHealthActivity`, `HealthIssueActionPlanner` | ✅ código |
| D1/E2/E3/E4 | ❌ | `origin` en Room v30; `onNowPlaying`, `sendLove`, motivo/reintento | ✅ código |
| F2 crypto-erase/rotación | ❌ | `rotateKey`/`cryptoErase` + UI en `VaultPickerFragment` | ✅ código |
| N14 pantalla de red | 🟡 | `NetworkOutgoingLog`/Activity/Interceptor + test | ✅ código |
| I5 caché de portadas | 🟡 | `CoverDiskCache` inyectado en `CoverArtService`, purga al arrancar y limpieza | ✅ código |
| G6/N10 pedidos libres | ❌ | `DjFreeTextParser` cableado en `DjSessionActivity` | ✅ código |
| H3 `.lrc` | “no mueve el .lrc” | `renameLyricSidecars` mueve `.lrc`/`.LRC`; último patrón precargado | 🟡 (faltan favoritos y undo) |
| Accesibilidad | ~129 layouts sin revisar | 188 layouts, 166 sin `contentDescription` | 🟡 medido |

---

## 1. Editor de tags y metadatos

| ID | Estado | Evidencia / qué falta |
|---|---|---|
| A1 limpieza configurable | ✅ código | `TitleCleanEngine`, `TitleCleanRules`, `TitleCleanRulesDialog`, `TagCleanPrefs`; cableado en `BatchTagEditorActivity`; tests `TitleCleanEngineTest`, `TitleCleanerTest`. Falta CI/📱 |
| A2/C6 score multi-señal | ✅ código | `MatchConfidence`, `MatchConfidencePrefs`, `ConfidenceUi`, `MatchSignalsFactory`; cableado en `SongTagEditorActivity` y `TagAutomationActivity`. Falta CI/📱 |
| A2 descartes | ✅ código | `DismissedSongsDialog` abierto desde Avanzado; `PreferenceUtil.dismissedSongIds` persistido; usado por `TasteProfile` y `NowPlayingInsightDialog` |
| A3 release/edición | 🟡 | `ReleaseGroupSelector` (`selectBestRelease`, `originalYear`, `filterReleases`, `isReissueOf`) sólo se usa en `IdentifyRepository` para el título de álbum; **falta selector manual de edición y UI de año original vs reedición** |
| A4 editor avanzado (lote) | ✅/📱 | `BatchTagEditorActivity` escribe KEY, COPYRIGHT, REPLAYGAIN_* (TXXX); `jaudiotagger` en `build.gradle.kts`; validar MP4/WAV en dispositivo |
| A4 fork jaudiotagger | 🟡 | Evaluación completa en `docs/PLAN_BC_FUNCIONES_DIFICILES.md` (`jaudiotagger-kt`, KTagLib/Kyant0-taglib, interfaz `TagStore`, LGPL); falta decidir/migrar |
| A5 portada | 🟡 | Candidatas y selección manual sí (`CoverArtService.findCoverCandidates`, `SongTagEditorActivity`); `caaUrl` acepta resolución; **falta preferencia de resolución mínima configurable** |
| A6 logos y fondos | 🟡 | Logos sí (`ArtistImageResolver.resolveLogo/selectFanartLogo/selectAudioDbLogo`, `AbsArtistDetailsFragment.loadArtistLogo`); los fondos se consultan (`artistBackground`/`hdmusiclogo`) pero **ninguna pantalla los muestra** |
| A7 export/import de tags | ✅ código | `TagBackupRepository` (exportar URI/archivo, importar, preview, restaurar, undo) cableado en `MainModule`, `TagAutomationActivity`, `OtherSettingsFragment`, `BackupHelper`; test `TagBackupTest` |
| A8 SAF | ✅/📱 | Edición por SAF + `MediaStore.createWriteRequest` en `AbsTagEditorActivity`; `SAFGuideActivity`; validar Android 10-15 |
| A9 previews | ✅ código | `previewCleanTitles()` y diálogo diff antes/después con undo en `BatchTagEditorActivity` |
| H3 renombrado | 🟡 | `RenameService.renameLyricSidecars` mueve `.lrc`/`.LRC`; `renameLastPattern` precarga el último patrón; test de sidecars; **faltan patrones favoritos múltiples y undo** |

---

## 2. Letras y traducción

| ID | Estado | Evidencia / qué falta |
|---|---|---|
| B1 calidad de letra | ✅ código | `LyricsQuality` + aviso en `LyricsFragment` L460-473 |
| B2 word-level/TTML | 🟡 | `LyricsFormats` parsea LRC/Enhanced/TTML/Lyricsfile con `TimedWord`, `hasWordSync`, `toLrc(withWords)`; `LyricsFragment` importa y guarda; búsqueda remota usa word sync; **falta render visual palabra a palabra** (ningún view consume `.words`) |
| B3 LRCLIB | ✅ código | `showCandidatePicker` L592, filtro ±10 s (`CANDIDATE_DURATION_FILTER_SEC=10.0`), toggle `strictDuration`, acción `action_lyrics_force_refresh` → `loadRemoteLyrics(force=true)` L244 |
| B4 desfase | 🟡 | `LrcOffsetAdjuster` cableado en `LyricsFragment` L562-585 (diálogo de desfase global); **falta editor tap-para-sincronizar por línea** |
| B5 letras remotas | ✅ código | LRCLIB/NetEase, `LyricsRemoteSearch`, `strings_b5.xml`, acción remota. Si B5 se interpreta como “pestaña de traducción”, esa pestaña ❌ no existe; la traducción se dispara desde `menu_lyrics` (`action_lyrics_translate`) |
| B6 traducción | 🟡 | `LyricsTranslator`, `LyricsTranslationStore`, acción y caché; motor por defecto `PassthroughEngine` (devuelve original) y **no hay motor real inyectado** (LLM no conectado). El store usa `@Synchronized` (válido en esta rama). |
| N5 romanización/compartir verso | 🟡 | `RomanizationHelper` + `mergeRomanization` en `LyricsFragment` L710-744 y `romalrc` de NetEase; **falta compartir verso** |

---

## 3. Identificación y duplicados

| ID | Estado | Evidencia / qué falta |
|---|---|---|
| C1 AudD/AcoustID | 🟡/🔒 | `HttpRateLimiter.withRetryOnRateLimit`; error 21 (`ACOUSTID_ERROR_USER_KEY_REQUIRED`) con string; `FingerprintService.lastError()` se propaga a `IdentifyResult.error` y a la UI; diagnóstico de ABI como mensaje visible. **Falta caché Room persistente de huellas/MBID y cola/backoff propio del identify** (hoy `LruCache` en memoria + cola de no-matches). Depende de claves externas |
| C2 YAMNet | ✅ lógica / 🟡 compilación | `voiceScore`/`instrumental`, `Delegate.CPU` forzado, retry de descarga (`.part`, tamaño+SHA-256, rename atómico), UI voz/instrumental/confianza en `SongTagEditorActivity` L1253-1260. **No compila** por `TaskCenter.start`/`TaskHandle` en `SongTagEditorActivity` y `DjIaSettingsFragment` |
| C3 reconocer entorno | 🟡/❌ | `AmbientSceneRuntime.attach/detach/onPlayStateChanged` en `MusicService` L337/401/1294; `CrossFadePlayer.ambientVolumeFactor`; `DjIaSettingsFragment.reevaluate()`. **No compila** por el bloqueante 2; **no hay `AudioPlaybackCapture` ni acciones “buscar en biblioteca / lista de deseos”** |
| C4 duplicados | 🟡 | Huellas/Hamming, bitrate (`bitrateKbps`), clusters, `TrackIdentity`/`CanonicalWorkEntry` y `audioClustersForSongs` existen; `DuplicateScanActivity` sólo permite elegir referencia (`showReferencePicker`/`selectRepresentative`); **faltan acciones de grupo (borrar/fusionar)** |
| C5 bandeja de pendientes | 🟡 (manual ✅ / auto ❌) | `PendingTagRetryPolicy` con `DURATION_TOLERANCE_SECONDS=3`, backoff exponencial 60 s→30 min y `rank`; `PendingTagQueueRepository` persiste `attemptCount`/`nextAttemptAt`; UI de espera y reintento en `AudioIdentifyActivity`. **Falta reintento automático en segundo plano**: `dueSnapshot()` no tiene llamadores y no hay WorkManager |
| C6 artista erróneo | ✅ código | `ArtistMismatchScanRepository`, `ArtistMismatchActivity`, `ArtistMismatchBatch`, `ArtistMismatchDismissStore` cableados en `MainModule:309` y `AudioIdentifyActivity:104`; heurísticas locales además de AcoustID; validar umbrales/📱 |
| DJ-META-AI NVIDIA | ✅ código | Modelo `qwen/qwen4-35b-a3b`, timeouts 65/80 s, key default por `BuildConfig`, `clear()`; validar CI/📱 |

---

## 4. Baúl, privacidad y red

| ID | Estado | Evidencia / qué falta |
|---|---|---|
| F1/J7 mover al baúl | ✅/📱 | `VaultRepository.addToVault` copia, verifica SHA-256 antes de borrar (`deleteOriginal`, `verifyAndDeleteOriginal`, `findBySha256`); validar en dispositivo |
| F2 limpieza `vault-playback` | ✅/📱 | `App.onCreate()` llama `VaultCryptoStore.clearPlaybackCache` en IO; test `VaultCryptoStorePathTest`; validar 📱 |
| F2 crypto-erase/rotación | ✅/📱 | `rotateKey`/`cryptoErase` + diálogos de confirmación en `VaultPickerFragment` L410-464; validar 📱. (StreamingAead sin copia en claro queda como mejora futura) |
| F3/F4 PIN/`FLAG_SECURE` | ✅/📱 | `VaultScreenSecurity` en `AbsMusicServiceActivity` (`onResume`/`onServiceConnected`/`onPlayingMetaChanged`) y `VaultPickerFragment`; `NowPlayingInsightDialog` verifica pista del baúl; tests `VaultScreenSecurityTest`; falta validar letras/“por qué suena” y 📱 |
| F6 backup `.rmvault` | 🟡 | `VaultBackupRepository` y exportación desde `VaultPickerFragment` (`.rmvault`, PBKDF2+AES-GCM); **falta aviso visible/documentación de que desinstalar borra `filesDir`** |
| N12 fugas | ✅/🟡 | `onPlayingMetaChanged` + `RoomRepository` no escriben pistas del baúl; `HistoryDao`/`PlayCountDao` filtran filas legacy con `VAULT_ID_BASE`; `RetroGlideExtension` usa placeholder para baúl; `VaultPresentationPolicy` en `MusicService`; test `VaultHistoryPrivacyTest`; falta prueba real y verificar caché binaria de Glide |
| N14 “Qué sale del teléfono” | ✅ código | `NetworkOutgoingLog`, `NetworkPolicyInterceptor`, `NetworkOutgoingActivity`, preferencia en Avanzado, test Robolectric; validar CI/📱 |
| I5 caché de portadas con TTL | ✅ código | `CoverDiskCache` inyectado en `CoverArtService` vía Koin (`MainModule:101`), `purgeExpired()` en `App.onCreate`, limpieza manual en `OtherSettingsFragment`; validar |

---

## 5. Reproductor, audio, UI y DJ IA

### 5.1 Reproductor, audio y UI

| ID | Estado | Evidencia / qué falta |
|---|---|---|
| G1–G3 base | ✅ base | Media3, cola, foco, notificación, Android Auto y widgets existentes; validar 📱 |
| G2 notificación custom | ✅/📱 | `service/notification/PlayingNotification.kt` con `RemoteViews` collapsed/expanded y `setCustomContentView`/`setCustomBigContentView`; validar 📱 |
| G4 playlists por reglas | ✅ código/tests | `RulePlaylist`, `RulePlaylistEngine`, `RulePlaylistStore`, `RulePlaylistEditorActivity`, integración en `PlaylistsFragment`/`DetailListFragment`/nav/Koin/manifest; test `RulePlaylistEngineTest`. Usa `@Synchronized` (válido); sin bloqueo por anotación en esta rama |
| G5 ecualizador interno | ⛔ | Descartado por decisión del usuario (23-dic); no es pendiente |
| G6/N10 pedidos libres | ✅/📱 | `DjFreeTextParser` (duración, mood, género, época, BPM) cableado en `DjSessionActivity.applyTypedDjCommand` L1339; validar 📱 |
| G7/G8 backup ampliado | ✅ código/tests | `BackupContent`, `BackupHelper`, `BackupDataCodec`, `LyricsTranslationStore`, `RestoreActivity`; test `BackupDataCodecTest`. Usa `@Synchronized` (válido); sin bloqueo por anotación en esta rama |
| N6 normalización | ✅/📱 | `loudnessGain()` aplicado en `CrossFadePlayer` (volumen, fade in/out y restore); validar de oído |
| N7 temporizador y velocidad | ✅/📱 | `SleepTimerController` con fundido + `SleepTimerDialog`; velocidad/tono en `CrossFadePlayer`/`RetroExoPlayer` (`PlaybackParams`/`PlaybackParameters`); validar 📱 |
| Búsqueda por voz Auto/Assistant | ✅ código | `MediaSessionCallback.onPlayFromSearch` con `VoiceSearchQuery` + `VoiceSearchRanker`; foco artista/álbum/género/playlist/texto, shuffle y tope 50; validar Auto/Asistente |
| N11 “¿por qué suena?” | ✅/📱 | `NowPlayingInsightDialog` abierto desde `AbsPlayerFragment` L219-220; validar 📱 |
| N13/UX1 TaskCenter | ❌/roto | Ver bloqueante 1: UI y llamadores incompatibles con el motor; no ejecuta tareas ni emite estados |
| I4 cliente HTTP único | 🟡 | 20 `OkHttpClient.Builder()` en el código; existe `HttpRateLimiter` pero no un cliente único |
| Accesibilidad | 🟡 | Medido: 188 layouts, **166 sin `contentDescription`**; 296 tags de imagen/botón y **237 sin `contentDescription`**; 54 clickeables y **36 sin texto/CD**; 13 controles clickeables <48 dp (varios `ImageButton` de notificación de 38/42 dp); reduce motion sólo en `StatsFragment` y `AudioFader`; `strings_accessibility.xml` con 26 strings y **16 sin uso**. Falta auditoría completa, 48 dp y reducción de movimiento global |

### 5.2 DJ IA

| ID | Estado | Evidencia / qué falta |
|---|---|---|
| DJ-A1 marcadores de silencio | ✅/📱 | `CrossfadeMarkerStore` (`ensure`, `cached`, `planMarkers`, `invalidate`) cableado en `CrossFadePlayer.crossFade` y `DjSessionActivity`; `SilenceDetector`, `SilenceEdgeMerger`; validar 📱 |
| DJ-A2 features/versión | 🟡 | Columna `analyzer_version` en `DjAudioFeaturesEntity`, migración Room v30, `BackupDataCodec` y tests; **el constructor de producción (`DjSessionActivity` L1817) no pasa `analyzerVersion` (queda 0) y ningún consumidor relee/reanaliza por versión** |
| DJ-PACK descarga de modelos | ✅/📱 | `LlmPackManager` con Range/206/416, `Content-Range`, `.part`, rollback `.bak` atómico; Wi-Fi-only default true y gate en manager/ajustes; validar 📱 |
| DJ-LLM `LlmEngine` | 🟡 | `LlmEngine` + `MockEngine` (sólo tests); `LlmDjAdapter` no usa la interfaz y carga GGUF directo con `Llama`/`LlamaModel`; no hay implementación real ni gate de batería/temperatura/cancelación en la generación (sí cancelación al bajar packs) |
| DJ-B1/B2 Smart Mix | 🟡 | `SmartMixPlaylistBuilder` y guardado como playlist en `DjSessionActivity` L298-320 (validación, nombre default, Room); **falta compartir mix** |
| DJ-B3/B4 embeddings | ❌/🟡 | Sin embeddings (sólo `AudioCluster`/`TrackSimilarity`); helpers puros `EnergyBpmAntiFatigue`, `SmartMixGenerator`, `DjBlockCurator` sin cablear; `ArtistFatigueDecay` y `TrackSimilarity` sí tienen usos |
| DJ-B5/B6 | ✅/📱 | `DayPartMixPlanner` cableado en `DjSessionActivity` L402/411/626; `DjVoiceCommands` + `DjFreeTextParser`; STT con `EXTRA_PREFER_OFFLINE`; validar 📱 |
| DJ-D1/N8 pesos aprendidos | 🟡 | `LearnedTasteWeights` ajusta en sesión y `DjIaEngine`; `reset()` existe; **sin persistencia** (sólo memoria) y sin UI de reinicio |
| DJ-D2/N1 salud | ✅ código | `HealthFlags`, `LibraryHealthAnalyzer`/`healthScore`, `LibraryHealthActivity`, `HealthIssueActionPlanner` + test; validar 📱. El ítem “artistas casi iguales” (fuzzy) no está confirmado |
| DJ-D4 cápsula | 🟡 | `CapsuleExportImport` exporta `playlists`/`beforeAfter` vacíos con nota “vacía en esta versión”; falta implementar |
| DJ-V-A stingers | ❌🔒 | Sin implementación; bloqueado por binarios |
| DJ-V-B TTS neuronal | 🟡🔒 | Assets Piper presentes (`app/src/main/assets/piper/es_ES-*.onnx` + `.json`), pero `PiperTtsManager` tiene sherpa comentado y `engine = fallback`; no está bindeado como `TtsEngine`; `AndroidTtsEngine` queda inutilizable tras `shutdown()` del singleton; falta AAR sherpa-onnx + datos |
| DJ-V-STT offline | 🟡/📱 | `EXTRA_PREFER_OFFLINE` presente en `launchVoiceRecognizer`; depende de datos offline del dispositivo |

---

## 6. Estadísticas y scrobbling

| ID | Estado | Evidencia / qué falta |
|---|---|---|
| D1/J1/J2 `origin` | ✅/📱 | Room v30 con `origin` y `pause_count`; migración `RoomMigrations`; `PlayEventRecorder` usa `PlayOriginResolver`; validar 📱 |
| D2/J3/J4 períodos y compartir | 🟡 | `StatsViewModel.Period`/`rangeFor`, selector de período, exportación de tarjetas/datos (`StatsCardExporter`, `StatsDataExporter`); **falta comparación con el período anterior** |
| D3 mood | 🟡 | Distribución por género + heurística de título/letra (`DjIaEngine.analyzeLyrics`), mostrada como % con barras; **no guarda ni muestra confianza por pista** ni integra C2/B3 |
| D4/F5/J5 público/privado | ✅/🟡 | `PlayEventDao` filtra `in_vault = 0 OR :includeVault = 1`; `StatsRepository` propaga `includeVault`; exportadores lo respetan; modo privado por triple toque; test `VaultHistoryPrivacyTest`; falta auditoría exhaustiva de todas las superficies y 📱 |
| D5 exportar | ✅ código | PNG/CSV/JSON respetan `includeVault`; validar |
| D6 importar historial | 🟡🔒 | ListenBrainz remoto opt-in/manual en `StatsFragment` + `RemoteStatsAggregator`/test; **falta deduplicación al reimportar**; Last.fm bloqueado por lectura Pro |
| E1 scrobble de otras apps | ✅/📱 | `OtherAppScrobbleService` (NotificationListener + MediaSessionManager), manifest, ajustes, `OtherAppScrobbleTest`; aviso de doble scrobble con Pano (`PanoScrobblerDetector`); validar 📱 |
| E2 now playing | ✅ código | `PlayEventRecorder` llama `onNowPlaying` (L89/L141); `ScrobbleDispatcher` envía Last.fm `track.updateNowPlaying` firmado y ListenBrainz playing-now; preferencia `scrobble_now_playing`; tests |
| E3 favoritos remotos | ✅ código | `onFavoriteChanged`/`sendLove` (Last.fm + ListenBrainz) con `scrobble_love_sync`; tests |
| E4 motivo de fallo / reintento | ✅ código | `ScrobbleFailureKind`, `lastFailedReason`, `canForceRetry`, `forceRetry`; UI de reintento individual; tests |
| E5/J6 tests de salidas del baúl | 🟡 | Existen `VaultHistoryPrivacyTest`, `ScrobbleExtrasTest`, `ScrobbleDispatcherTest`, `ScrobbleRepositoryTest`, `BackupDataCodecTest`; falta cubrir todas las salidas (widgets, Auto, letras, logs) y 📱 |
| D5b acciones del radar | ✅ código | `HealthIssueActionPlanner` cableado en `LibraryHealthActivity` + test |

---

## 7. Online, importación y YouTube

| ID | Estado | Evidencia / qué falta |
|---|---|---|
| N16 OAuth streaming | ❌🔒 | Sin implementación OAuth (Spotify/Deezer/Tidal/YouTube Music); requiere app registrada y flujo del usuario |
| N2/N4/Y1 POC YouTube | 🟡/roto | Aislado en flavor `normal` (`youtube/**`, layout y `strings_youtube.xml`); `fdroid` tiene stubs; opt-in `youtube_download_enabled`; parser de enlaces, cola, reintentos, `.part`, MediaStore/MediaScanner, `NetworkPolicy`, tests `testNormal`. **No compila** por `TaskCenter.start`/`TaskHandle` en `YouTubeDownloadService`. Usa NewPipeExtractor; yt-dlp queda como opción protegida; faltan binarios/entorno JS/PoToken y pruebas reales 📱 |
| K1-K3 staging/header | ✅/🟡 | `service/staging/AudioHeaderValidator` valida con `MediaExtractor` (fd/file); `ImportAssistant` + `ImportAssistantDialogFragment` cableados en `VaultPickerFragment`; `YouTubePostProcessor` agrega metadatos/portada/letra; tests de staging. Falta validar cuerpo real/duplicados/destino y 📱. No confundir con `service/identify/AudioHeaderValidator` (otra clase, test AAC roto) |
| N3 importación asistida | ✅/🟡 | Diálogo con pasos, detección de duplicados y destino; validar 📱 |

---

## 8. Arquitectura transversal

- ✅ **Existen y están cableados:** `TrackIdentity`/`CanonicalWorkEntry` (duplicados), `MatchConfidence` (tags), `HealthFlags`/`LibraryHealthAnalyzer` (salud).
- 🟡 **Existen pero no tienen usos fuera de sí mismos:** `DjSessionState`, `PipelineEventBus`, `ResourceBudgetManager` (código muerto por ahora).
- 🟡 **Room:** versión 30 y `RoomMigrationTest` manual 23→30; `exportSchema = false` sigue sin exportar esquemas para validación automática.
- 🟡 **Graduación de confianza unificada:** sólo parcial (tags); no está aplicada a todas las sugerencias (letras, carátula, atribución).
- 🟡 **CanonicalWorkId / TrackAssetId:** cubiertos parcialmente vía `TrackIdentity`; no hay agrupación por obra canónica en Stats ni toggle “Agrupar ediciones”.
- ❌ **N9/DJ-LLM acoplado a llama.cpp:** no hay implementación real de `LlmEngine` que permita cambiar de binding.

---

## 9. Bloqueado externamente o sólo dispositivo

- 🔒 **N16** OAuth de servicios de streaming.
- 🔒 **DJ-V-A / DJ-V-B / N9 neuronal:** binarios Android oficiales de Piper/Kokoro/Chromaprint y AAR de sherpa-onnx + datos; los assets de voces Piper ya están.
- 🔒 **D6 Last.fm:** requiere lectura Pro para deduplicar.
- 📱 **T10:** validación en dispositivo de todo lo marcado ✅/📱 (espera build/APK).

---

## 10. Próximos pasos sugeridos (cuando se retome)

1. **Desbloquear compilación:** completar/rehacer `TaskCenter`/`TaskHandle` (o volver a la API que esperan los llamadores), resolver duplicados y constructor/`applyAnalysis` de `scene`, y el orden MP3/AAC en `AudioHeaderValidator`. Correr `TaskCenterTest`, `RulePlaylistEngineTest` y `AudioHeaderValidatorTest`.
2. **Arreglar TTS:** no hacer `shutdown()` del singleton en `onDestroy()`; bindear `PiperTtsManager` a `TtsEngine` cuando exista el AAR.
3. **Completar huecos reales:** A3 selector de edición, A5 resolución mínima, A6 fondos, B2 render word-level, B4 tap-para-sincronizar, B6 motor real, C1 caché/cola persistente, C3 captura interna + acciones, C4 acciones de grupo, C5 reintento automático, DJ-B3/B4 embeddings, DJ-D4 cápsula, DJ-LLM real, D2 comparación de período, D6 dedup, N13 TaskCenter, accesibilidad, `DjSessionState`/`PipelineEventBus`/`ResourceBudgetManager`.
4. **CI y dispositivo:** cuando el usuario lo habilite, correr `build-apk.yml` (normal + fdroid + tests) y después T10 en el Poco X4 Pro.
