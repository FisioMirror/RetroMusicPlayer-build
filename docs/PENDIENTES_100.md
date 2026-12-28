# PENDIENTES PARA EL 100 % — lista verificada contra el código

**Rama verificada:** `vibe/dj-features-0cc467` @ `22db603` (28-dic-2026 03:3x UTC)
**Autor:** Agente Lovable (auditoría; no cambia código)
**Método:** cada punto se contrastó con `grep`/lectura del código en `app/src/main`, no sólo con la documentación. Donde la doc y el código discrepan, **manda el código**.
**Actualización 28-dic 04:10 UTC (Agente Principal):** esta auditoría es una foto de `22db603`; entre las 03:45 y 04:00 UTC los agentes Lovable y el Agente Principal mergearon A1, A2/C6, B5, D1/J1/J2, E2/E3/E4/J6, F2/F4/N12 y el aislamiento del POC de YouTube (N2/N4/Y1). Se corrigen abajo sólo las filas verificadas contra el código actual (`bc4e13a`+): §0 CI, §4 F2/F4/N12/N14, §5 DJ-A2, §6 D1, §7 YouTube, §8 y §9. El resto de la tabla sigue siendo el diagnóstico de `22db603`.

**Actualización 28-dic 2026 (cierre previo al commit/CI, Agente Principal):** el árbol de trabajo suma un lote verificado sólo de forma estática (sin Gradle local; la compilación real la valida CI). Estado real de lo cerrado en esta pasada:

| Ítem | Estado | Qué hay en el código | Falta |
|---|---|---|---|
| Secretos de APIs | ✅ | 5 GitHub Actions Secrets cargados vía API en `FisioMirror/RetroMusicPlayer-build` (`RETRO_AUDD_TOKEN`, `RETRO_ACOUSTID_APP_KEY`, `RETRO_ACOUSTID_USER_KEY`, `RETRO_FANART_TV_API_KEY`, `RETRO_NVIDIA_API_KEY`); 2 de Spotify eliminados por no usarse. El workflow los inyecta como `BuildConfig.*_DEFAULT` (vacíos si no hay secreto). Fallback: la UI del usuario siempre manda si guardó un valor. Probadas: AudD OK, Fanart.tv 200, TheAudioDB 200, NVIDIA `qwen/qwen4-35b-a3b` OK; AcoustID acepta app key y la user key cargada (el test sintético sólo permite verificar validación de parámetros, no una huella real) | 🔒 OAuth Spotify/Deezer/Tidal/YouTube Music (requiere registrar app y flujo OAuth: N16) |
| Binarios | ✅/🔒 | `fpcalc-android` subido a `1.0.2b` (JitPack, 4 ABI acotadas); YAMNet/MediaPipe 1.5.0 ya en dependencies | 🔒 Piper/Kokoro/Chromaprint Android oficiales no existen (DJ-V-A stingers, DJ-V-B TTS neuronal): documentado como bloqueo externo |
| N14 «Qué sale del teléfono» | ✅ código | `NetworkOutgoingLog` (sólo host+propósito+contadores, sin tokens/rutas/queries), `NetworkPolicyInterceptor` con `logRequests`, `NetworkOutgoingActivity` + layout/strings, preferencia en Avanzado, test Robolectric | CI + 📱 |
| A6 logos de artista | ✅ código | `ArtistImageResolver.resolveLogo`/`selectFanartLogo`/`selectAudioDbLogo`, `AbsArtistDetailsFragment.loadArtistLogo` (red y chequeo de baúl en IO), layout `fragment_artist_details.xml`, tests | CI + 📱 |
| B2 importar letras | ✅ código | `LyricsFragment` con `OpenDocument`, botón en `menu_lyrics.xml`, parseo `LyricsFormats.parseAny/toLrc/hasWordSync`, validación `LrcValidator`, recarga en editores | CI + 📱 |
| H3 letra lateral al renombrar | ✅ código | `RenameService.renameLyricSidecars` mueve `.lrc`/`.LRC` hermanos sin pisar; test `RenameServiceSidecarTest` | CI + 📱 |
| A2 descartes (UI) | ✅ código | `DismissedSongsDialog` abierto desde Avanzado (`dismissed_songs_open`), fila en `pref_advanced.xml` | CI + 📱 |
| DJ-D2/N1 salud con score | ✅ código | `LibraryHealthAnalyzer` arma `HealthFlagsCollection`/`healthScore`; `LibraryHealthActivity` muestra score y canciones con problemas | CI + 📱 |
| Búsqueda por voz (Auto/Assistant) | ✅ código | `MediaSessionCallback.onPlayFromSearch` con `VoiceSearchQuery.parse` + `VoiceSearchRanker`, foco estructurado (artista/álbum/género/playlist) y texto libre, shuffle y tope 50 | CI + 📱 |
| C1 AcoustID error 21 | ✅ código | `IdentifyRepository.acoustidErrorMessage` + string `identify_acoustid_user_key_required` | CI + 📱 |
| DJ-META-AI NVIDIA | ✅ código | modelo actualizado a `qwen/qwen4-35b-a3b`, timeouts 65/80 s, key default por BuildConfig y `clear()` con `KEY_DEFAULT_DISABLED` | CI + 📱 |
| B3 candidatas LRCLIB | 🟡 código | `LyricsFragment.showCandidatePicker` y `menu_lyrics.xml` ya existen en la rama (verificado); falta UI de filtro por duración y "forzar refresco" explícitos | CI + 📱 |

**Sigue pendiente de implementación (no está en este lote; no se declara hecho):** B3 filtros/forzar refresco; A5 elección manual entre portadas candidatas; C2 confianza visible YAMNet/voz-instrumental/CPU/retry; DJ-PACK Range/Wi-Fi/rollback; DJ-A1 marcadores reales; AmbientSceneController cableado; G2 notificación custom; G6/N10 pedidos libres; E1 scrobble de otras apps; F2 crypto-erase/rotación; I5 TTL de portadas; K1-K3 validación de cabecera; N13/UX1 TaskCenter; N16 Spotify OAuth/escritura; accesibilidad del resto de layouts (~129 layouts sin contentDescription); E5/J6 tests; DJ-V-A/DJ-V-B. DJ-V-STT offline parcialmente (EXTRA_PREFER_OFFLINE añadido a DjSessionActivity, depende de datos de reconocimiento offline del dispositivo).
**Bloqueado externamente:** OAuth de streaming (requiere app registrada por el usuario y flujo OAuth); binarios Android oficiales de Piper/Kokoro/Chromaprint (TTS neuronal/stingers); validación en dispositivo (T10) hasta CI verde + APK.

Leyenda: ✅ hecho en código (falta sólo validar) · 🟡 parcial · ❌ no existe en código · 📱 sólo verificable en dispositivo · 🔒 bloqueado por algo externo (key, OAuth, binarios)

> Nada de esto está compilado ni probado en dispositivo todavía. "✅" significa "el código existe", no "funciona".

---

## 0. Contradicciones documentales — resueltas leyendo el código

| Tema | Doc decía | Código dice | Veredicto |
|---|---|---|---|
| A2 «Descartar» persistente | sí / no | `PreferenceUtil.dismissedSongIds` (L991) persistido; lo usan `TasteProfile` y `NowPlayingInsightDialog` | ✅ persiste. Falta: UI para ver/deshacer descartes |
| AmbientSceneController (C3) | "completo" (COORD #9) | `CrossFadePlayer.ambientVolumeFactor` existe, pero **nadie lo asigna** y `AmbientSceneController(` **no se instancia en ningún lado** | ❌ **no cableado**. El tablero T9 está mal |
| DJ-A1 marcadores de silencio | "completo" (COORD #8) | `crossFade()` lee `CrossFadeMarkerSource.markers`, pero **`setMarkers()` no se llama en ningún sitio** → siempre `null` | 🟡 el plan adaptativo corre **sin marcadores reales**. El tablero T8 está mal |
| A4 ReplayGain/key/copyright en lote | implementado / pendiente | `BatchTagEditorActivity` L345-358 escribe KEY, COPYRIGHT, REPLAYGAIN_*; `TagWriter` maneja TXXX | ✅ en código; falta validar MP4/WAV 📱 |
| A6 Fanart/TheAudioDB | verificado / falta UI | `ArtistImageLoader` usa ambos para la **foto** de artista; los modelos traen `artistbackground`/`hdmusiclogo` pero **ninguna pantalla los usa** | 🟡 thumbnail sí; fondos y logos ❌ |
| C5 bandeja persistente | sí / no | `PendingTagQueueRepository` persiste (JSON, tope, excluye baúl) | ✅ persiste; **sin reintento/backoff** |
| N6/N7 | aplicado / no | `loudnessGain()` en `CrossFadePlayer` (L167, 323, 490); `SleepTimerController` con fundido | ✅ en código; 📱 validar oído |
| F4 PIN/`FLAG_SECURE` | verificado / pendiente | `VaultLock.kt` + `VaultScreenSecurity` (`shouldSecure`/`apply`) en `AbsMusicServiceActivity` (`onResume`/`onServiceConnected`/`onPlayingMetaChanged`) y `VaultPickerFragment` conserva `FLAG_SECURE` al salir si suena una pista del baúl (`bed76e2`) | ✅ en código; 📱 falta validar en dispositivo |
| StagingAssetDraft | existe / no existe | `service/staging/StagingAssetDraft.kt` existe | ✅ existe; actualizar la matriz 09 |
| N14 corte global | no hay / hay | `NetworkPolicy` usado por 19 clientes HTTP | ✅ (ya reconciliado por Vibe en 11-online) |
| CI | run `in_progress` / no checks | `.github/workflows/build-apk.yml` **sí existe** y es el workflow real (`workflow_dispatch` en cualquier rama + push a `dev`): corre `assembleNormalDebug`, `testNormalDebugUnitTest` y desde 28-dic también `assembleFdroidDebug` (aislamiento N4). `android.yml` sigue escuchando sólo push/PR a `dev` | el "no checks reported" aplica a `android.yml`; para la rama de trabajo hay que hacer `workflow_dispatch` (o push a `dev`). Los últimos runs fallaban en `compileNormalDebugUnitTestKotlin` por `ImportAssistantTest.kt` (Robolectric 4.16), corregido en `9aa2e12` |

---

## 1. Editor de tags y metadatos

| ID | Estado | Evidencia / qué falta |
|---|---|---|
| A1 limpieza configurable | ❌ | `TitleCleaner` tiene 3 regex fijas; no hay Nightcore/8D/Slowed+Reverb/Remastered ni reglas por usuario ni excepciones |
| A2/C6 score multi-señal | ❌ | no hay score combinado ni umbral ajustable visible |
| A2 descartes | ✅ | ver §0. Falta lista "descartados" con deshacer |
| A3 release/edición | 🟡 | `IdentifyRepository`/`AcoustidService` tocan release groups; no hay selector de edición ni año original vs reedición ni fallback Deezer/iTunes de año |
| A4 editor avanzado | ✅/📱 | campos en individual y lote; validar MP4/WAV |
| A4 fork jaudiotagger | ❌ | evaluación pendiente (licencia LGPL) |
| A5 portada | 🟡 | `CoverArtService` tiene `front-1200`; `AudioFileCoverUtils` lee `folder.jpg`; **sin** resolución mínima configurable ni elección manual entre candidatas |
| A6 | 🟡 | ver §0 |
| A7 export/import tags | 🟡 | sólo hay entrada en `OtherSettingsFragment`; falta formato, import y migración |
| A8 SAF | ✅/📱 | validar Android 10-15 |
| A9 previews antes de escribir | ❌ | |
| H3 renombrado | 🟡 | `RenameService` existe; sin patrones favoritos, sin undo, **no mueve el `.lrc`** |

## 2. Letras y traducción

| ID | Estado | Evidencia / qué falta |
|---|---|---|
| B1 | 🟡 | sin aviso de letra corta o basura |
| B2 word-level/TTML | 🟡 | sólo referencias en `LrclibService`/`MetadataRepository`; sin render palabra a palabra, sin guardar `.lrc` junto al audio |
| B3 LRCLIB | 🟡 | `Lrclib-App-Id` y `/api/v2` presentes; **sin** comparador manual de candidatas, filtro por duración visible, fuente mostrada ni "forzar refresco" |
| B4 tap para sincronizar | ❌ | no existe editor LRC ni desfase global |
| B5 pestaña traducción | ❌ | |
| B6 `LyricsTranslator` | ❌ | la clase no existe (el modelo Qwen sí está) |
| N5 romanización/compartir verso | ❌ | |

## 3. Identificación y duplicados

| ID | Estado | Evidencia / qué falta |
|---|---|---|
| C1 AudD/AcoustID | 🟡🔒 | user key soportada; **sin manejo del error 21**, sin caché Room de huellas/MBID (sólo en `DuplicateScanRepository`), sin cola con backoff |
| C1 diagnóstico ABI `fpcalc` | ❌📱 | |
| C2 YAMNet | 🟡 | integrado; falta confianza visible, etiqueta voz/instrumental, fallback CPU, reintento de descarga |
| C3 reconocer entorno | 🟡 | `AmbientSceneDetector` con `RECORD_AUDIO`; **controller no cableado** (§0); sin `AudioPlaybackCapture`; sin acciones "buscar en biblioteca / lista de deseos" |
| C4 duplicados | 🟡 | Hamming + clusters existen; falta comparar bitrate/calidad y acciones de grupo |
| C5 bandeja | 🟡 | persiste; sin reintento ±3 s ni backoff |
| C6 heurísticas sin match | ❌ | |
| DJ-META-AI NVIDIA | 🟡🔒 | `NvidiaAiKeyProvider` y asistente existen; falta key y prueba |

## 4. Baúl, privacidad y red

| ID | Estado | Evidencia / qué falta |
|---|---|---|
| F1/J7 mover al baúl | 🟡 | `MoveToVaultDialog` + `deleteOriginal` existen; verificar que borre **sólo** tras SHA-256 📱 |
| F2 limpieza `vault-playback` | ✅/📱 | `App.onCreate()` lanza `VaultCryptoStore.clearPlaybackCache(this)` en IO (`bed76e2`); test en `VaultCryptoStorePathTest`. Falta validar en dispositivo |
| F2 crypto-erase/rotación | ❌ | |
| F3/F4 | ✅/📱 | `VaultScreenSecurity` en `AbsMusicServiceActivity` (`onResume`/`onServiceConnected`/`onPlayingMetaChanged`) + `VaultPickerFragment.onDestroyView` conserva `FLAG_SECURE` si sigue sonando el baúl; tests `VaultScreenSecurityTest` (`bed76e2`). Falta validar 📱 y letras/"¿Por qué suena?" si aplica |
| F6 | ✅/📱 | `VaultBackupRepository` existe; doc de riesgo de desinstalación pendiente |
| N12 fugas | ✅ en código/🟡📱 | `onPlayingMetaChanged` + `RoomRepository` no escriben pistas del baúl en historial/playcount; `HistoryDao`/`PlayCountDao` filtran filas legacy con `VAULT_ID_BASE` (`bed76e2`); test `VaultHistoryPrivacyTest`. Falta prueba real y caché binaria de Glide |
| N14 pantalla "qué sale del teléfono" | 🟡 | el switch `network_metadata_enabled` **sí tiene UI** en `res/xml/pref_advanced.xml` + `OtherSettingsFragment.kt` ("Conexiones en línea") y `NetworkPolicy` bloquea clientes HTTP; **falta** el registro/pantalla de salidas ("qué sale del teléfono") |
| I5 caché binaria con TTL | 🟡 | `MetadataDiskCache` sí; portadas no |

## 5. Reproductor, audio y DJ IA

| ID | Estado | Evidencia / qué falta |
|---|---|---|
| G2 notificación custom | ✅/📱 | `PlayingNotification.kt` con `RemoteViews` custom (collapsed/expanded), clicks, `action_quit`, `setAlbumArtImage`, IDs verificados en layouts base y v31. Pendiente: validar en dispositivo. |
| G4 playlists por reglas | ✅/📱 | `RulePlaylist` (model), `RulePlaylistEngine` (filtro/orden/límite puro), `RulePlaylistStore` (SharedPreferences JSON, IDs negativos), `RulePlaylistEditorActivity`, `PlaylistsFragment` (fusiona Room+reglas, menú editar/eliminar), `DetailListFragment` (rama RULE_PLAYLIST), nav arg `rule_playlist_id`, `HomeSection.RULE_PLAYLIST=11`, `EXTRA_RULE_PLAYLIST_ID`, `ids.xml`+`menu_item_rule_playlist.xml`+`strings_rule_playlists.xml`, Koin + manifest registrados. Test JVM `RulePlaylistEngineTest`. Pendiente: validar en CI y dispositivo. |
| G6 «Pon algo tranquilo» ↔ N10 | ❌ | depende de N10 |
| G7/G8 backup ampliado | ✅/📱 | `BackupContent` ampliado (TAGS, DJ_FEATURES, RULE_PLAYLISTS, TRANSLATIONS, BLACKLIST). `BackupHelper.getDataZipItems`/`restoreDataEntry` para ZIP `data/`. `TagBackupRepository.exportToFile`/`importFromText` (Regla 8: sin baúl). `BackupDataCodec` (features, rutas, reglas, traducciones, blacklist). `LyricsTranslationStore` (caché persistente de traducciones). `RestoreActivity` con 9 checkboxes + `strings_backup_extra.xml`. Test JVM `BackupDataCodecTest`. Pendiente: validar en CI y dispositivo. |
| DJ-A1 | ✅/📱 | `CrossfadeMarkerStore.kt` carga marcadores de Room o los analiza en segundo plano (SilenceDetector, 30s cabeza/cola). `CrossFadePlayer.crossFade()` ya llama a `CrossfadeMarkerStore.ensure()` y usa `planMarkers()`. `CrossFadeMarkerSource.markers` se consume y limpia automáticamente. Pendiente: validar en dispositivo. |
| AmbientSceneController (C3) | ✅/📱 | `AmbientSceneController.kt` + `AmbientSceneRuntime` + `AudioScene.kt` (enums, SceneAnalysis, VolumeMapping, SceneConfig, SceneVolumePolicy). Koin `single` registrado en MainModule. `AmbientSceneRuntime.attach()` llamado desde MusicService.onCreate(). `CrossFadePlayer.ambientVolumeFactor` ya existe y se actualiza. Opt-in `sceneAmbientEnabled` default OFF. Pendiente: validar en dispositivo. |
| DJ-A2 | 🟡 | `analyzer_version` **ya existe** (`RoomMigrations.kt` L182 y entidad de features, Room v30); falta verificar que el análisis lo escriba/lean los consumidores |
| DJ-PACK | 🟡 | SHA-256 sí; **sin reanudar descarga (Range), sin sólo-Wi-Fi, sin rollback** |
| DJ-LLM `LlmEngine` | ❌ | la interfaz no existe |
| DJ-B1/B2 | 🟡 | "Más como esta" sólo en `NowPlayingInsightDialog`; **no se puede guardar Smart Mix como playlist** |
| DJ-B3/B4 embeddings | ❌ | sin embeddings; `EnergyBpmAntiFatigue`/`SmartMixGenerator`/`DjBlockCurator` son helpers puros sin usar (decisión documentada por Vibe) |
| DJ-B5/B6 | 📱 | |
| DJ-D1/N8 pesos aprendidos | ❌ | no hay persistencia de pesos |
| DJ-D2/N1 `healthFlags` | ❌ | |
| DJ-D4 cápsula | 🟡 | `playlists` se exporta con nota "vacía en esta versión"; `beforeAfter` igual |
| DJ-V-A stingers | ❌ | |
| DJ-V-B TTS neuronal | ❌🔒 | |
| DJ-V-STT offline | 🟡/📱 | `RecognizerIntent.EXTRA_PREFER_OFFLINE=true` añadido a `DjSessionActivity.launchVoiceRecognizer()` (API 23+, minSdk 24 OK). Depende de que el dispositivo tenga datos de reconocimiento de voz offline instalados. Pendiente: validar en dispositivo. |
| N10 pedidos libres | ❌ | no hay parser en esta rama (mi trabajo previo se perdió sin subir) |
| N11 | ✅/📱 | `NowPlayingInsightDialog` abierto desde `AbsPlayerFragment` |
| UX1 bandeja de actividad | 🟡 | |
| Accesibilidad | 🟡 | `strings_accessibility.xml` ampliado (24 strings: play/pause/siguiente/anterior/aleatorio/repetir/favoritos/menú/buscar/ajustes/agregar/eliminar/editar/atrás/cerrar/guardar/cancelar/seleccionar/deseleccionar/volumen/progreso/letras/lista). Notificaciones, widgets y reproductor ya tienen `contentDescription` (trabajo previo de Vibe). ~129 layouts restantes sin revisar. Pendiente: auditoría 48 dp y reducción de movimiento global. |

## 6. Estadísticas y scrobbling

| ID | Estado | Evidencia / qué falta |
|---|---|---|
| D1/J1/J2 `origin` | ✅ | Room **v30**: columna `origin` en `PlayEventEntity` L66 y `RoomMigrations.kt` L176 (`8b0df38`, Lovable-Stats); falta validar 📱 |
| D2 período anterior / compartir | ❌ | |
| D3 mood con confianza | ❌ | |
| D4/F5 público/privado | 🟡 | exclusión del baúl en `PlayEventDao` y exportador; falta auditar todas las consultas |
| D6 dedup reimport | ❌🔒 | sólo si hay lectura Pro |
| E1 | ✅/📱 | `MediaSessionManager` (scrobble de otras apps) ❌ |
| E2 now playing | ❌ | |
| E3 favoritos remotos | ❌ | |
| E4 motivo de fallo / reintento forzado | ❌ | |
| E5/J6 tests de salidas del baúl | 🟡 | |
| D5b acciones desde el radar de salud | ❌ | |

## 7. Online, playlists y YouTube

Todo lo de esta sección es **del Vibe Agent (T11/T12)** o está 🔒 por OAuth/proveedor. N3/K1-K3: implementado por Vibe con el diálogo (T2-T4); falta validar cabecera con `MediaExtractor`, y build/dispositivo.

**POC YouTube (N2/N4/Y1 — Agente Principal, en curso 28-dic):**
- **N4 aislamiento**: `youtube/**`, layout y `strings_youtube.xml` viven sólo en `app/src/normal`; `fdroid` tiene stubs y no depende de NewPipe (`normalImplementation`), menú/ajuste ocultos por `isYouTubeDownloadAvailable()`. CI agrega `assembleFdroidDebug`.
- **Opt-in**: switch `youtube_download_enabled` (default OFF) en Avanzado; gate en Activity y Service.
- **N2**: parser de enlaces (`watch?v=`, `youtu.be`, `/shorts/`, `/embed/`, `/live/`, `music.youtube.com`) + ACTION_SEND text/plain; cola secuencial; reintentos con backoff sólo para red/429/5xx; errores claros 403/PoToken/extracción/sin stream/red bloqueada; descarga a `.part` y rename; publicación en MediaStore `Music/RetroMusic/` (API 29+) o `MediaScannerConnection` (API <29/carpeta propia); permiso `POST_NOTIFICATIONS`; `NetworkPolicy` aplicada; versión del extractor visible.
- **Pendiente**: CI verde + pruebas en Poco X4 Pro (búsqueda real, enlace, cola, archivo en biblioteca, permisos, Reintentos). Tests JVM puros en `app/src/testNormal/.../youtube/`.

## 8. Arquitectura

`origin` (Room 29→30) y `analyzer_version` **ya existen** (ver §6 y §5, Lovable-Stats). Siguen ❌: `DjSessionState`, `PipelineEventBus`, `healthFlags`, `TrackAssetId`/`CanonicalWorkId`, `LlmEngine`, presupuestos de recursos, graduación de confianza unificada.

---

## 9. NUEVOS — puntos que no estaban en la lista

1. **`clearPlaybackCache()` nunca se llama** (F2): ✅ corregido en `bed76e2` (`App.onCreate()` lo llama en IO).
2. **`AmbientSceneController` no se instancia** y el tablero lo da por completo.
3. **`CrossFadeMarkerSource.setMarkers()` no tiene llamadores**: DJ-A1 funciona "a ciegas".
4. **Layouts de notificación custom sin uso** (código muerto) — G2.
5. **CI no corre en las ramas de trabajo**: `android.yml` sólo escucha `dev`, pero **`build-apk.yml` sí existe** y se puede lanzar con `workflow_dispatch` sobre `vibe/dj-features-0cc467`; corre `assembleNormalDebug`, `assembleFdroidDebug` y `testNormalDebugUnitTest` (los tests JVM sí corren). Los runs de 03:4x fallaban por `ImportAssistantTest.kt` (corregido en `9aa2e12`); verificar el run nuevo.
6. **`AGENTS.md` documenta `build-apk.yml` y el workflow id 463330553**: el workflow sí está en `.github/workflows/build-apk.yml`; el id 463330553 refiere a un run viejo de la UI de Actions, no a un archivo.
7. **Room `exportSchema = false`**: sin esquemas exportados no se pueden escribir tests de migración para 29→30.
8. **`FLAG_SECURE` sólo en la lista del baúl**: ✅ reproductor cubierto por `VaultScreenSecurity` en `AbsMusicServiceActivity` y N12 corta historial/playcount (`bed76e2`). Queda revisar letras/"¿Por qué suena?" si muestran pista del baúl.
9. **Accesibilidad casi nula** en layouts (≈98 % sin `contentDescription`).
10. **No hay UI para revisar/deshacer "descartados"** (A2), aunque persistan.
11. **Smart Mix no se puede guardar como playlist** ni compartir.
12. **`AutoMediaIDHelper.MEDIA_ID_MUSICS_BY_SEARCH` con TODO**: búsqueda por voz en Android Auto sin terminar.
13. **Mi trabajo previo (N10 parser + ImportAssistantActivity) se perdió sin subir**; N3 ya lo cubrió Vibe con el diálogo, así que sólo hay que rehacer N10.

---

## 10. Propuesta de reparto (para no chocar)

**Vibe Agent (ya es dueño):** T2-T4/N3, T11, T12, T13/N12, T14, T15 — privacidad, online, playlists, importación, navegación del reproductor.

**Agente Lovable (propuesto), en este orden (Regla 13: una función a la vez):**
1. F2 limpieza `vault-playback` + `FLAG_SECURE` en superficies con pista del baúl (coordinar con Vibe por T13: son archivos distintos de los suyos).
2. C3 cablear `AmbientSceneController` (opt-in, por defecto 1.0, sin cambiar el comportamiento).
3. DJ-A1 alimentar `CrossFadeMarkerSource` desde `dj_audio_features`.
4. N10 + G6 parser de pedidos libres (toca `DjSessionActivity`: reclamar antes, Vibe lo editó por última vez en `79830a42`).
5. DJ-B1 guardar Smart Mix como playlist.
6. B4 tap-para-sincronizar + B6 `LyricsTranslator`.
7. A1 reglas de limpieza configurables.
8. E2/E3/E4 scrobbling.
9. D1 Room 29→30 (`origin`) con `exportSchema = true`.
10. Accesibilidad.

CI (punto 5 de §9) queda para el final, como pidió el usuario.
