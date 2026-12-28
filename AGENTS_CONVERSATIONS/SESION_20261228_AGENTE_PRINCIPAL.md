# SESIÓN DE TRABAJO — 28-dic-2026 (Agente Principal)

**Agente:** Agente Principal  
**Rama:** `vibe/dj-features-0cc467`  
**Repositorio:** `FisioMirror/RetroMusicPlayer-build` (espejo CI) — commit verde `61911a3`

---

## 1. RESULTADO GLOBAL

✅ **CI en verde** — run `52296275775` (commit `61911a3`, 28-dic 12:43 UTC):
- `assembleNormalDebug` OK (4m 52s)
- `assembleFdroidDebug` OK (1m 17s)
- `testNormalDebugUnitTest` OK (**1043 tests, 0 fallas, 0 errores, 0 skipped**)
- Artifacts: `retro-debug-apk` (101.9 MB, id `18052005221`) y `unit-test-reports` (id `18049009700`)

Con esto quedan verificadas en CI las tareas T2–T17 de Vibe Agent (compilación + tests puros). La única validación que falta para todas es la prueba en dispositivo (T10), que por orden del usuario se hace al final.

## 2. SECUENCIA DE FIXES DE CI (Agente Principal)

| Commit | Qué arregló |
|--------|-------------|
| `da94cd0` | `AudioHeaderValidator`: sin `@RequiresApi`; usa `ContentResolver.openFileDescriptor` + `MediaExtractor.setDataSource(FileDescriptor)` para `content://` y `setDataSource(String)` para `file://` (API 1+, minSdk 24). |
| `d5f3660` | Escapes en regex de `DjFreeTextParser`. |
| `5315e49` | Compilación de tests: `assertNotNull` faltante e import/companion (`ReleaseGroupSelectorTest`, `YouTubeInputParserTest`). |
| `11ea1a1` | `HealthFlags`: `sumOf` → `fold(0)`; `PipelineEventBus`: import `filter`. |
| `37e9f93` | `LlmEngine.MockEngine` movido a clase anidada directa de la interfaz (no en companion). |
| `38e8ca6` | **Cuelgue de 40 min** (`PipelineEventBusTest` publicaba antes de suscribirse a `MutableSharedFlow(replay=0)` → `.first()` esperaba para siempre): ahora los tests se suscriben antes con `async(start = CoroutineStart.UNDISPATCHED)` + `withTimeout(5_000)`. **Bug real** en `LrcOffsetAdjuster.shiftLineTimestamps`: re-desplazaba el timestamp recién consumido (ahora consume el prefijo con `shiftedPrefix` + `rest.substring`). Workflow: paso de tests con `timeout-minutes: 12` y artifact `unit-test-reports` ampliado con `reports/tests/**` + `test-results/**`. |
| `61911a3` | **5 fallas unitarias restantes de Vibe**: `TrackIdentity` (typo `" acoustico"` → `" acustico"`); `ReleaseGroupSelector` (mismo typo + `stripEditionSuffix` ahora quita sufijos de edición entre paréntesis/corchetes, p. ej. `Song (Remastered)`, `Song [Live]`); `DjFreeTextParser` (variantes femeninas `tranquila`, `relajada`, `energética/enérgica`, `acústica`, `intensa`, `melancólica`... y normalización de labels sin acentos al comparar). |

Diagnóstico previo del cuelgue: `PipelineEventBus` se mantiene con `MutableSharedFlow(replay=0, extraBufferCapacity=64)` (semántica correcta); el problema era el orden del test.

## 3. POC YOUTUBE (N2/N4/Y1) — AISLADO POR FLAVOR

- Flavor `normal`: YouTube + NewPipe Extractor v0.27.1 (`normalImplementation` JitPack, `YouTubeExtractorInfo.VERSION = "0.27.1"` sincronizada con `app/build.gradle.kts`).
- Flavor `fdroid`: **sin código ni dependencia de YouTube** (hooks `isYouTubeDownloadAvailable()`/`launchYouTubeDownload()` no-op en `extensions.kt`, stubs en `app/src/fdroid/res/values/donottranslate.xml`).
- Flujo: `YouTubeDownloadActivity` (búsqueda por texto o enlace `watch?v=`, `youtu.be`, `/shorts/`, `/embed/`, `/live/`, `music.youtube.com`; recibe `ACTION_SEND`) → `YouTubeInputParser` → cola secuencial con `YouTubeDownloadService` (foreground `dataSync`, notificación de progreso) → descarga `.part` → `YouTubeLibraryScanner` publica en MediaStore/biblioteca → post-procesado con metadatos + portada + letra (LRCLIB).
- Reintentos con backoff; 403/PoToken no se reintentan. Calidades best/high/medium/low/opus. Opt-in en Ajustes › Avanzado (`youtubeDownloadEnabled`). Strings propios en `strings_youtube.xml`.
- Tests JVM puros en `app/src/testNormal` (53 tests, 0 fallas): `YouTubeInputParserTest` (20), `YouTubeFileNamesTest` (15), `YouTubeRetryPolicyTest` (18).
- Motor real: NewPipe. `yt-dlp`/`ffmpeg` reales ausentes en assets (solo README).
- **Pendiente:** validación en dispositivo dentro de T10.

## 4. DOCUMENTACIÓN ACTUALIZADA

- `docs/IMPLEMENTATION_MAP.md`: nueva sección **Y. YouTube (POC opt-in, aislado por flavor)**.
- `docs/AUDIT_FEATURES.md`: sección 11 actualizada (Y1 pasa a 🚧 con POC nuevo, pendiente dispositivo).
- `AGENTS_COORD.md`: fecha 28-dic, T2/T3/T4/T11–T17 en estado "CI verde — pendiente dispositivo", bloque CI verde con causa del cuelgue y lista de fixes, sección 3 actualizada, footer actualizado.
- `AGENTS_CLAIMS.md`: claims vigentes anotados con "(CI verde run 52296275775; pendiente dispositivo)" sin liberar archivos.
- Este archivo.

## 5. PENDIENTES PARA CERRAR ANTES DE T10 (orden del usuario)

- Revisar `PENDIENTES_100.md` / inventario y cerrar lo que reste de implementación/UI y no dependa de tokens externos (p. ej. wiring UI de `SmartMixPlaylistBuilder`, acciones D5b, pestañas B2/B5 si aplica).
- Bloqueos externos documentados: AudD, AcoustID user key, Fanart.tv/TheAudioDB, NVIDIA, OAuth streaming/transferencia (N15/N16/N18), TTS neuronal, `fpcalc` por ABI.

## 6. PRÓXIMO PASO

T10 — Validación en dispositivo (Poco X4 Pro, `127.0.0.1:39689`, paquete `code.name.monkey.retromusic.debug`, PIN baúl `0000`), con el APK del artifact `18052005221`, una vez cerrados los pendientes de implementación.

---

## 7. ACTUALIZACIÓN ~08:00 UTC — CIERRE PREVIO A COMMIT/CI

### Secretos y binarios
- 5 secrets cargados vía API en `FisioMirror/RetroMusicPlayer-build`: `RETRO_AUDD_TOKEN`, `RETRO_ACOUSTID_APP_KEY`, `RETRO_ACOUSTID_USER_KEY`, `RETRO_FANART_TV_API_KEY`, `RETRO_NVIDIA_API_KEY`. Verificado con `GET /actions/secrets`: sólo esos 5; se borraron `RETRO_SPOTIFY_CLIENT_ID`/`RETRO_SPOTIFY_CLIENT_SECRET` (HTTP 204, no se usaban).
- `app/build.gradle.kts`: `envSecret(...)` + 5 `BuildConfig.*_DEFAULT` + `fpcalc-android:1.0.2b`. Workflow `build-apk.yml`: 5 env desde secrets.
- Proveedores: AudD OK; Fanart.tv 200 (`artistbackground=16`); TheAudioDB 200; NVIDIA `qwen/qwen4-35b-a3b` JSON real; AcoustID acepta app/user key y valida parámetros (el test sintético no valida una huella real; error 21 implementado en la app).
- Spotify no tiene OAuth: decisión de eliminar los secrets sobrantes y documentar N16 como bloqueado externo.

### Implementado en árbol (revisión estática, sin Gradle local)
- N14: `NetworkOutgoingLog.kt`, `NetworkOutgoingActivity.kt` + layout/strings, `NetworkPolicyInterceptor(logRequests)`, preferencia Avanzado, init en `App.kt`, test `NetworkOutgoingLogTest.kt`.
- A6: `ArtistImageResolver` (`resolveLogo`, `selectFanartLogo`, `selectAudioDbLogo`), `AbsArtistDetailsFragment.loadArtistLogo` (red/baúl en IO), `fragment_artist_details.xml`, test de resolver.
- B2: importación de letras en `LyricsFragment` (OpenDocument, `LyricsFormats`, `LrcValidator`, recarga).
- H3: `RenameService.renameLyricSidecars` + test.
- A2: `DismissedSongsDialog` desde Avanzado.
- Salud: `LibraryHealthAnalyzer` arma `HealthFlagsCollection`/`healthScore`; `LibraryHealthActivity` lo muestra.
- Voz: `onPlayFromSearch` con `VoiceSearchQuery` + `VoiceSearchRanker` (foco artista/álbum/género/playlist, texto libre, shuffle, tope 50).
- C1: `IdentifyRepository.acoustidErrorMessage` (error 21).
- NVIDIA: modelo `qwen/qwen4-35b-a3b`, timeouts 65/80 s, key default BuildConfig con `KEY_DEFAULT_DISABLED` al limpiar.
- Fix: `VaultHistoryPrivacyTest.kt` constructor de `RealRoomRepository` con `djAudioFeaturesDao`.
- Validaciones estáticas: XML parse OK, sin strings duplicadas nuevas, imports/refs R y firmas de repositorios verificadas.

### Sigue sin implementar (honesto)
B3 filtros/forzar refresco, A5 elección manual de portada, C2 confianza YAMNet, DJ-PACK Range/Wi-Fi/rollback, DJ-A1 marcadores, AmbientSceneController cableado, G2, G6/N10, E1, F2 crypto-erase, I5 TTL portadas, K1-K3, N13/UX1, N16 OAuth, accesibilidad (~129 layouts sin revisar), E5/J6 tests, DJ-V-A/DJ-V-B. G4, G7/G8 y DJ-V-STT (EXTRA_PREFER_OFFLINE) ya están en árbol; pendiente validar en CI y dispositivo. Detalle y bloqueos en `docs/PENDIENTES_100.md`.

### Próximo paso
Commit (autor `FisioMirror`), push a `FisioMirror/RetroMusicPlayer-build` en `vibe/dj-features-0cc467` y `ci-test-apk`, dispatch CI sobre `ci-test-apk`, corregir fallos hasta verde y luego T10.


---

## 8. ACTUALIZACIÓN ~10:00 UTC — G4, G7/G8, DJ-V-STT, ACCESIBILIDAD

### G4 — Playlists por reglas (implementado, código estático verificado)
**Archivos nuevos:**
- `model/ruleplaylist/RulePlaylist.kt` — modelo con serialización JSON, IDs negativos reservados (-1000 en adelante)
- `model/ruleplaylist/RulePlaylistEngine.kt` — motor puro: filtro por texto (título/artista/álbum/compositor), artista, álbum, año (mín/máx), duración (mín/máx seg), orden (título A–Z/Z–A, artista, año nuevo/viejo, duración corta/larga, modificado reciente), límite 0=sin límite
- `repository/RulePlaylistStore.kt` — SharedPreferences JSON, `save`/`delete`/`replaceAll`/`all`/`get`, asignación automática de IDs negativos sin colisión con Room
- `activities/ruleplaylist/RulePlaylistEditorActivity.kt` — alta/edición con validación de rangos
- `layout/activity_rule_playlist_editor.xml` — formulario con spinner de orden
- `menu/menu_item_rule_playlist.xml` — editar/eliminar para reglas
- `values/strings_rule_playlists.xml` — 33 strings
- `values/ids.xml` — `action_add_rule_playlist`
- `test/.../RulePlaylistEngineTest.kt` — 6 tests (filtros, orden, límite, JSON, descartar inválida)

**Archivos editados:**
- `fragments/playlists/PlaylistsFragment.kt` — fusiona Room + reglas en la grilla, menú "Nueva lista por reglas", click en regla navega a `detailListFragment` con `EXTRA_PLAYLIST_TYPE=RULE_PLAYLIST`
- `adapter/playlist/PlaylistAdapter.kt` — menú diferente para IDs negativos (reglas), long-press deshabilitado para reglas
- `fragments/other/DetailListFragment.kt` — rama `RULE_PLAYLIST`: evalúa regla en vivo contra `libraryViewModel.getSongs()`, observa cambios, menú editar, `onResume` refresca
- `navigation/main_graph.xml` — argumento `rule_playlist_id` long default -1 en `detailListFragment`
- `Constants.kt` — `EXTRA_RULE_PLAYLIST_ID`
- `HomeSection.kt` — `RULE_PLAYLIST = 11`
- `MainModule.kt` — `single { RulePlaylistStore(androidContext()) }`
- `AndroidManifest.xml` — registra `RulePlaylistEditorActivity` (exported=false)

### G7/G8 — Backup ampliado (implementado, código estático verificado)
**Archivos nuevos:**
- `helper/BackupDataCodec.kt` — codificación/decodificación de features DJ (`dj_audio_features`), rutas de lista negra; descarta baúl (`songId >= VaultSong.VAULT_ID_BASE`)
- `lyrics/provider/LyricsTranslationStore.kt` — caché persistente de traducciones (SharedPreferences JSON, tope 200 entradas, descarta IDs del baúl)
- `test/.../BackupDataCodecTest.kt` — tests de roundtrip features/paths/traducciones/reglas/tag-backup
- `values/strings_backup_extra.xml` — 6 strings para checkboxes del restore

**Archivos editados:**
- `helper/BackupHelper.kt` — `getDataZipItems`/`restoreDataEntry` para ZIP `data/` (tags.json, dj_features.json, rule_playlists.json, translations.json, blacklist.json); `BackupContent` enum ampliado (TAGS, DJ_FEATURES, RULE_PLAYLISTS, TRANSLATIONS, BLACKLIST)
- `service/tagflow/TagBackupRepository.kt` — `exportToFile` (escribe JSON a archivo propio), `importFromText` (restaura desde texto JSON), `validBackupSongs` (filtro de baúl)
- `layout/activity_restore.xml` — 9 checkboxes (settings, playlists, user images, artist images, tags, features, rule playlists, translations, blacklist) dentro ScrollView
- `fragments/backup/RestoreActivity.kt` — nuevos checkboxes y referencias
- `MainModule.kt` — `single { LyricsTranslationStore(androidContext()) }`
- `fragments/lyrics/LyricsFragment.kt` — inyecta `LyricsTranslationStore`, reutiliza traducción caché si letra+idioma no cambiaron, guarda nueva traducción

### DJ-V-STT offline (parcial)
- `activities/djia/DjSessionActivity.kt` — `launchVoiceRecognizer()` añade `RecognizerIntent.EXTRA_PREFER_OFFLINE=true` (API 23+, minSdk 24 compatible). Depende de que el dispositivo tenga datos de reconocimiento offline instalados.

### Accesibilidad (parcial)
- `values/strings_accessibility.xml` — ampliado de 3 a 24 strings (play/pause/siguiente/anterior/aleatorio/repetir/favoritos/menú/buscar/ajustes/agregar/eliminar/editar/atrás/cerrar/guardar/cancelar/seleccionar/deseleccionar/volumen/progreso/letras/lista)
- Notificaciones, widgets y reproductor ya tenían `contentDescription` (trabajo previo de Vibe). ~129 layouts restantes sin revisar.

