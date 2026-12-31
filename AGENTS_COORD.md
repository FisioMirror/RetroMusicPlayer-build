# COORDINACIÓN DE AGENTES — RetroMusicPlayer + TagFlow

> Tablero histórico. Las reglas generales vigentes están en `PROJECT_RULES.md`; el estado actual de tasks/CI está en `docs/PENDIENTES_100.md` y `docs/RECONCILIACION_DOCUMENTAL.md`.

**Fecha:** 28-dic-2026  
**Propósito:** Tablero compartido para que múltiples agentes/subagentes trabajen en paralelo sin pisarse entre sí.  
**Regla de oro:** Cada agente declara qué está haciendo, qué necesita y qué terminó. Antes de tocar un archivo, verificar que ningún otro agente lo esté editando.

---

## 1. ESTADO DE TAREAS (Fase 2 — Victorias rápidas)

| ID | Tarea | Estado | Quién | Bloqueado por | Notas |
|----|-------|--------|-------|---------------|-------|
| T1 | StagingAssetDraft (borrador temporal) | ✅ Completo | Agente principal | — | Archivo + tests creados |
| T5 | PanoScrobblerDetector + aviso doble scrobble | ✅ Completo | Agente principal | — | PanoScrobblerDetector.kt, ScrobbleKeyProvider, ScrobbleSettingsFragment |
| 7 | PreferenceUtil.dismissedSongIds + TasteProfile filtra descartados | ✅ Completo | Agente principal | — | PreferenceUtil.kt, TasteProfile.kt |
| 8 | CrossFadePlayer.crossFade() con markers + CrossFadeMarkerSource | ✅ Completo | Agente principal | — | CrossFadePlayer.kt |
| 9 | CrossFadePlayer.ambientVolumeFactor en setVolume() | ✅ Completo | Agente principal | — | CrossFadePlayer.kt |
| 1(extra) | ImportAssistant + tests | ✅ Completo | Agente principal | — | service/staging/ImportAssistant.kt + test |
| 2(extra) | ImportAssistantDialogFragment + layouts + strings | ✅ Completo | Agente principal | — | fragments/stats/, res/layout/, res/values/strings.xml |
| T2 | Hoja de importación UI completa | 🧪 CI verde — pendiente dispositivo | Vibe Agent | dispositivo (T10) | Implementado: `ImportAssistantDialogFragment`, `VaultPickerFragment`, `ImportAssistant.kt`, `StagingAssetDraft.kt`, `LibraryImportRepository.kt`. CI verde run `52296275775` (commit `61911a3`, 1043 tests 0 fallas, build normal+fdroid). Falta prueba en dispositivo. |
| T3 | Detección de duplicados previo en hoja de importación | 🧪 CI verde — pendiente dispositivo | Vibe Agent | dispositivo (T10) | Implementado: SHA-256 por streaming, duplicados del baúl/lote/MediaStore, validación de cabecera. CI verde run `52296275775`. Pendiente: validar con archivos reales y permisos MediaStore en dispositivo. |
| T4 | Elección de destino (vault vs biblioteca) | 🧪 CI verde — pendiente dispositivo | Vibe Agent | dispositivo (T10) | Implementado: radio baúl/biblioteca; baúl usa `VaultRepository.addToVault(deleteOriginal=false)`, biblioteca usa `LibraryImportRepository` (MediaStore Q+ o copia + MediaScanner pre-Q). Originales se conservan. CI verde run `52296275775`. **Coordina con Agente Principal (dueño de `VaultRepository`)** antes de tocar `VaultRepository.kt`. |
| T10 | Validar en dispositivo (Poco X4 Pro) | ⏳ Pendiente | — | CI verde + dispositivo | ADB en `127.0.0.1:39689`, Android 13, paquete debug `code.name.monkey.retromusic.debug`, PIN baúl `0000`. Probar: A8, F3, F4, F6, Fase 2 (E1, A2, N3, DJ-A1, DJ-A4), G4 playlists por reglas (crear/editar/eliminar reglas, navegar a detalle), G7/G8 backup ampliado (tags, features, reglas, traducciones, blacklist), DJ-V-STT offline (micrófono con EXTRA_PREFER_OFFLINE), accesibilidad (TalkBack en pantallas clave), POC YouTube (opt-in on/off, búsqueda, ACTION_SEND, cola 2 descargas, `.part`→MediaStore, reintentos, POST_NOTIFICATIONS, APK fdroid sin YouTube). |
| T11 | Recomendaciones online, identificación y planner de transferencia | 🧪 CI verde — pendiente dispositivo/tokens | Vibe Agent | dispositivo (T10); token AudD; OAuth para streaming/cuentas | Implementado: `RecommendationsActivity`, `OnlineMusicPlanner`, `CoverArtService` (providerId), `IdentifyRepository` (fallback Deezer/iTunes), `MetadataRepository` (overloads por Song que bloquean baúl). Detalle: `AGENTS_CONVERSATIONS/SESION_20261227_VIBE_ONLINE.md`. N15/N16 bloqueados por proveedor, documentación oficial, OAuth y autorización explícita. |
| T12 | Parser, draft, diff, UI y matching de playlists desde texto/CSV/JSON | 🧪 CI verde — pendiente dispositivo/OAuth | Vibe Agent | dispositivo (T10); OAuth escritura remota | Implementado: `PlaylistDraft`, `PlaylistDraftTrack`, `PlaylistDraftParser`, `PlaylistDraftMatcher`, `PlaylistDraftImportActivity`, `PlaylistDraftLibraryAdapter` (excluye baúl). Tests puros agregados. Detalle: `docs/research/12-texto-a-playlist.md`. UI de revisión y adaptador de biblioteca pendientes. |
| T13 | Fallback online local y privacidad de baúl en superficies externas | 🧪 CI verde — pendiente auditoría/dispositivo | Vibe Agent | Caché/logs de terceros y tests de fuga en dispositivo | Implementado: `VaultPresentationPolicy`, `DjAssistantPolicy`, guards `Song.isVaultContent()`/`forExternalPresentation()` en `LyricsFragment`, `CoverLyricsFragment`, `PlayerAlbumCoverFragment`, `LyricUtil`, `LyricsOrchestrator`, `RetroGlideExtension`, `MetadataRepository` overloads. Detalle: `docs/research/13-privacidad-superficies.md`. N12 parcial (pendiente auditoría cachés/logs terceros y tests de fuga en dispositivo). |
| T14 | Verificación masiva de cambios de Vibe | 🧪 CI verde — pendiente dispositivo | Vibe Agent | dispositivo (T10) | Chequeos estáticos locales pasaron (579/582/583 XML, `git diff --check`, delimitadores Kotlin). Regresiones agregadas para TaskCenter, IdentifyRepository, MetadataRepository, LyricsOrchestrator, DjAssistantPolicy, VaultSongPresentationTest. **CI verde run `52296275775` (commit `61911a3`): build normal+fdroid OK, 1043 tests 0 fallas.** Falta dispositivo. |
| T15 | Deduplicar playlists y abrir artista desde el reproductor | 🧪 CI verde — pendiente dispositivo | Vibe Agent | dispositivo (T10) | Implementado: `PlaylistSongsLoader` mapeo compartido de cursores, `PlaylistRepository` lo reutiliza, `ArtistRepository.artist(String)`, `trackArtistDetailsFragment`, pantallas card/blur/md3/material abren artista. **`CrossFadePlayer` es de Vibe DJ (mismo agente)** — coordinado por transferencia 04:40 UTC. CI verde run `52296275775`; falta dispositivo. |
| T16 | Calidad y referencia de grupos de duplicados | 🧪 CI verde — pendiente dispositivo | Vibe Agent | dispositivo (T10) | Implementado: `DuplicateScanRepository` lee bitrate en IO, referencia persistida con confirmación, no borra ni mueve archivos. Tests puros incluidos en el CI verde run `52296275775`. Falta dispositivo. |
| T17 | Reintentos de la cola de etiquetas pendientes | ✅ Verificado en CI — pendiente dispositivo | Vibe Agent | dispositivo (T10) | Implementado: `PendingTagQueueRepository` (duración, intentos, backoff 60s→30min), `PendingTagRetryPolicy`, `AudioIdentifyActivity` (reintentar búsqueda textual, filtro ±3s), tests puros. **CI verde run `52296275775` (1043 tests, 0 fallas) verifica la compilación y los tests puros; `AGENTS_CLAIMS.md` lo mantiene `✅ Completo`.** Falta prueba en dispositivo. |

**Estado del CI:** ✅ **VERDE** — Run `52308227174` (commit `25e532c`, 28-dic 13:56 UTC): `assembleNormalDebug` OK, `assembleFdroidDebug` OK, `testNormalDebugUnitTest` OK (**1043 tests, 0 fallas**).  
**Commits recientes en build remoto (HEAD `8675966`) sin CI propio aún:** `563aea2` (D5b radar de salud), `25e532c` (guardar Smart Mix como playlist — CI verde `52303868062`), `c72bae3` (LearnedTasteWeights + DJ-A2), `8675966` (B6/B4 LyricsTranslator + LrcOffsetAdjuster en LyricsFragment). GitHub Actions no está creando runs propios para estos commits; se usa el último run verde de `25e532c` como referencia de compilación.  
**Causa del cuelgue anterior (run `52234261559`):** `PipelineEventBusTest` publicaba antes de suscribirse a un `MutableSharedFlow(replay=0)` → `.first()` esperaba para siempre (40 min colgado); y `LrcOffsetAdjuster.shiftLineTimestamps` re-desplazaba el timestamp recién escrito (bucle). Corregido en `38e8ca6`.  
**Fixes de CI del Agente Principal:** `da94cd0`, `d5f3660`, `5315e49`, `11ea1a1`, `37e9f93`, `38e8ca6`, `61911a3`.  
**Commits del Agente Principal en esta sesión:** todos sobre `vibe/dj-features-0cc467`: POC YouTube, guardar Smart Mix como playlist, D5b radar de salud, LearnedTasteWeights + DJ-A2, B6/B4 LyricsTranslator + LrcOffsetAdjuster.

---

## 2. REGLAS DE COORDINACIÓN

| Regla | Descripción |
|-------|-------------|
| **Un dueño por archivo** | Un solo agente debe editar un archivo a la vez. Si necesitas editar un archivo que otro agente está usando, coordina primero. |
| **Inactividad > 3 horas** | (Orden del usuario, 28-dic-2026) Todo agente inactivo en su trabajo por más de 3 horas pierde el derecho parcial sobre sus archivos reclamados: otro agente puede tomarlos. Recuperar ese derecho requiere autorización explícita del usuario. La inactividad se cuenta desde la última actividad registrada del agente (commit, push, cambio en `AGENTS_CLAIMS.md` o nota en `AGENTS_CONVERSATIONS/`). |
| **No sobrescribir** | Nunca hacer `git push --force` sobre la rama de otro agente sin avisar. |
| **Commits atómicos** | Cada agente commitea sus propios cambios con mensaje descriptivo. |
| **CI antes de fusionar** | Esperar a que el CI pase antes de declarar una tarea como "completa". |
| **Comunicar bloqueos** | Si estás esperando algo (CI, dispositivo, otro agente), escríbelo en la columna "Bloqueado por". |

---

## 3. QUÉ NECESITA CADA TAREA PENDIENTE

### T2 — Hoja de importación UI
- **Implementado:** `ImportAssistantDialogFragment` infla su binding en `onCreateDialog`, muestra borradores, selección, progreso y resultados; `VaultPickerFragment` abre el diálogo y recarga el baúl/biblioteca al confirmar.
- **Verificado en CI:** compila y es parte del build verde run `52296275775` (1043 tests, 0 fallas).
- **Pendiente:** prueba en dispositivo (T10).
- **Bloqueado por:** dispositivo (T10).

### T3 — Detección de duplicados previo
- **Implementado:** SHA-256 por streaming, duplicados del baúl, del propio lote y de entradas de MediaStore con el mismo tamaño; los duplicados no son seleccionables.
- **Verificado en CI:** tests puros incluidos en el run `52296275775` (0 fallas).
- **Pendiente:** validar con archivos reales y permisos de MediaStore en dispositivo (T10).
- **Bloqueado por:** dispositivo (T10).

### T4 — Elección de destino (vault vs biblioteca)
- **Implementado:** radio baúl/biblioteca; baúl usa `VaultRepository.addToVault(deleteOriginal = false)` y biblioteca usa `LibraryImportRepository` (MediaStore Q+ o copia + MediaScanner pre-Q). No se borra el original.
- **Verificado en CI:** build verde run `52296275775`.
- **Pendiente:** validación de ambos destinos en dispositivo (T10).
- **Bloqueado por:** dispositivo (T10).

### T10 — Validar en dispositivo
- **Necesita:** ADB en `127.0.0.1:39689` (Poco X4 Pro, Android 13)
  - Probar A8 (restaurar original), F3 (editar metadatos), F4 (PIN/bloqueo), F6 (backup/export)
  - Probar funciones de Fase 2 (E1 aviso doble scrobble, A2 descartes, N3 importación asistida, DJ-A1 crossfade, DJ-A4 silencios, C3 escena ambiente)
  - Probar POC YouTube (opt-in, búsqueda, URL, ACTION_SEND, cola, `.part`→MediaStore, reintentos, POST_NOTIFICATIONS, APK fdroid sin YouTube)
- **Bloqueado por:** resto de pendientes cerrados (orden del usuario) + dispositivo disponible

---

## 4. ÁREAS DEL CÓDIGO Y QUÉ TOCAR

| Archivo | Para qué sirve | Quién lo toca |
|---------|---------------|---------------|
| `app/src/main/java/code/name/monkey/retromusic/fragments/stats/VaultPickerFragment.kt` | Baúl privado, importación SAF, menú de opciones | A8, F1, F3, F6 |
| `app/src/main/java/code/name/monkey/retromusic/fragments/stats/VaultRepository.kt` | addToVault, restoreToOriginal, deleteItem, markOriginalRestored | A8, F3, F6, T4 (destino vault) |
| `app/src/main/java/code/name/monkey/retromusic/service/staging/StagingAssetDraft.kt` | Borrador temporal de ingesta | T2, T3, T4 |
| `app/src/main/java/code/name/monkey/retromusic/service/staging/ImportAssistant.kt` | Orquestador de ingesta y deduplicación | T2, T3, T4 |
| `app/src/main/java/code/name/monkey/retromusic/repository/LibraryImportRepository.kt` | Copia a biblioteca y duplicados de MediaStore | T3, T4 |
| `app/src/main/java/code/name/monkey/retromusic/fragments/stats/ImportAssistantDialogFragment.kt` | UI de hoja de importación | T2, T3, T4 |
| `app/src/main/java/code/name/monkey/retromusic/repository/ScrobbleRepository.kt` | shouldScrobble (duración, baúl, opt-in) | E1, A2 |
| `app/src/main/java/code/name/monkey/retromusic/util/PanoScrobblerDetector.kt` | Detectar Pano instalado | E1 |
| `app/src/main/java/code/name/monkey/retromusic/util/ScrobbleKeyProvider.kt` | Preferencias de scrobbling (avoid_double_scrobble) | E1 |
| `app/src/main/java/code/name/monkey/retromusic/service/djia/DjAdaptiveCrossfade.kt` | Crossfade adaptativo | DJ-A1 |
| `app/src/main/java/code/name/monkey/retromusic/service/CrossFadePlayer.kt` | Reproductor con crossfade y volumen | DJ-A1, DJ-A4 |
| `app/src/main/java/code/name/monkey/retromusic/service/djia/SilenceDetector.kt` | Detección de silencios | DJ-A4 |
| `app/src/main/java/code/name/monkey/retromusic/service/djia/DayPartMixPlanner.kt` | Planificador por momento del día | DJ-B6 |
| `app/src/main/java/code/name/monkey/retromusic/service/djia/DjVoiceCommands.kt` | Parser de comandos de voz | DJ-B5 |
| `app/src/main/java/code/name/monkey/retromusic/service/djia/TrackSimilarity.kt` | Similitud offline | DJ-B2/B3 |
| `app/src/main/java/code/name/monkey/retromusic/service/djia/RecommendationEngine.kt` | Recomendaciones offline | DJ-B3 |
| `app/src/main/java/code/name/monkey/retromusic/service/djia/CapsuleModel.kt` / `CapsuleExportImport.kt` | Modo Cápsula DJ | DJ-D4 |
| `app/src/main/java/code/name/monkey/retromusic/repository/DuplicateScanRepository.kt` | Dedup por huella | C4 |
| `app/src/main/java/code/name/monkey/retromusic/service/tasks/TaskCenter.kt` | Centro de tareas | N13 |

---

## 5. CÓMO AGREGAR UNA NUEVA TAREA

1. Agrega una fila a la tabla de "Estado de tareas" con:
   - ID (T2, T3, T4, etc.)
   - Nombre de la tarea
   - Estado: `⏳ Pendiente` / `🚧 En curso` / `✅ Completo` / `⛔ Bloqueado`
   - Quién: tu nombre o "Sin asignar"
   - Bloqueado por: qué estás esperando
   - Notas: qué necesitas o qué hiciste

2. Si vas a trabajar en algo, cambia el estado a `🚧 En curso` y pon tu nombre.

3. Cuando termines, cambia a `✅ Completo` y describe qué hiciste en "Notas".

4. Si te bloqueas, cambia a `⛔ Bloqueado` y explica por qué en "Bloqueado por".

---

## 6. REGLA DE ORO

**Nunca trabajes en el mismo archivo que otro agente esté editando.** Si necesitas tocar un archivo que otro agente está usando, espera a que termine o coordina primero. Esto evita conflictos de merge y pérdida de trabajo.

---

**Última actualización:** 28-dic-2026  
**Último commit en rama:** `61911a3` (fix 5 tests de Vibe) + documentación  
**CI:** ✅ verde — run `52296275775` (commit `61911a3`): normal + fdroid + 1043 tests, 0 fallas.  
**Artifacts del run verde:** `retro-debug-apk` (id `18052005221`, 101.9 MB), `unit-test-reports` (id `18049009700`).

---

## ACTUALIZACIÓN 28-dic-2026 ~08:00 UTC — cierre previo a commit/CI (Agente Principal)

- **Secretos**: 5 GitHub Actions Secrets cargados y probados (`RETRO_AUDD_TOKEN`, `RETRO_ACOUSTID_APP_KEY`, `RETRO_ACOUSTID_USER_KEY`, `RETRO_FANART_TV_API_KEY`, `RETRO_NVIDIA_API_KEY`); 2 de Spotify eliminados. Inyección por `BuildConfig.*_DEFAULT` desde `.github/workflows/build-apk.yml` + `app/build.gradle.kts`; fallback a UI/Keystore.
- **Lote en árbol de trabajo (sin compilar local)**: N14 (registro y pantalla de salidas de red), A6 (logos de artista), B2 (importar letras), H3 (letras laterales al renombrar), A2 (UI de descartes), salud con `HealthFlags`/score, búsqueda por voz en `onPlayFromSearch`, AcoustID error 21, NVIDIA `qwen/qwen4-35b-a3b`, fpcalc `1.0.2b`, fix del test `VaultHistoryPrivacyTest`.
- **Vibe Agent**: inactivo desde 05:28 UTC (`c0fd9c4`); sus claims quedaron tomables por la regla de inactividad >3 h. Las filas de Vibe en `AGENTS_CLAIMS.md` se conservan como antecedente.
- **Pendiente**: ver detalle en `docs/PENDIENTES_100.md` (sección «Actualización 28-dic 2026»): ítems 🟡 sin implementar en este lote, bloqueos externos (OAuth, binarios Piper/Chromaprint, T10) y pasos siguientes (commit, push a build, dispatch CI, corregir, APK, T10).

