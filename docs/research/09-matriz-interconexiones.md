# Matriz extendida de interconexión y alianza entre funciones (A–K + DJ-IA)

> Investigación histórica. Las reglas vigentes están en `PROJECT_RULES.md`; G5 EQ interno está reabierto el 31-dic-2026.

**Fecha:** 26 de diciembre de 2026 · **Fuente:** matriz propia del usuario (26-dic-2026) · **Integración y verificación contra el código:** este documento · **Relacionados:** `docs/research/08-inventario-ampliado-usuario.md`, `FEATURE_INVENTORY.md`, `docs/IMPLEMENTATION_MAP.md`.

> **Qué es:** las 10 “alianzas” entre dominios del inventario (ingesta, letras, DJ, radar, dedup, baúl, identificación, perfil, audio, infraestructura), con su valor de UX, su contrato de datos y sus riesgos. Acá se conserva la matriz del usuario y se agrega, por cada alianza, la **verificación contra el código real** (qué existe, qué es nuevo y qué hay que crear) y los **patrones transversales**.

---

## 0. Verificación previa de conceptos, IDs y versiones mencionados en la matriz

| Concepto en la matriz | Estado real en el repo (26-dic-2026) | Acción / convención |
|---|---|---|
| **Room v27** | ❌ Desactualizado: `RetroDatabase.version = 29` (`MIGRATION_26_27`, `27_28`, `28_29` en `db/RoomMigrations.kt`) | Toda mención a “Room v27” se corrige a **v29**; la próxima migración es **29 → 30**. |
| **`PlaybackOrigin`** | ✅ Existe `service/PlaybackOrigin.kt` (interfaz con `currentSource`, `isCurrentInVault`); implementación del baúl `VaultPlaybackOrigin` | Ya integrada en `MusicService`/`PlayEventRecorder`. |
| **`origin` en `play_events`** | 🚧 Parcial: `PlayEventEntity` tiene `source` (`queue`, `album`, `playlist`, `vault`, `search`) y `inVault`, pero **no** un campo que distinga manual / lista / DJ / PoC | Para “origin = PoC” y “origen manual/lista/DJ” agregar valores nuevos de `source` (p. ej. `youtube`) o columna `origin` en migración 29→30. |
| **`DjSessionState`** | ❌ No existe como clase: el estado de la sesión DJ vive en `DjSessionActivity`/`DjIaEngine` (`buildMix`, `MixRules`) | Extraer un `DjSessionState` (o `DjSessionSnapshot`) compartido entre `DjSessionActivity`, `MusicService` y `CrossFadePlayer` para la alianza 3. |
| **`CrossFadePlayer`** | ✅ Existe (`service/CrossFadePlayer.kt`); `DjAdaptiveCrossfade.kt` (DJ-A1 adaptativo, puro) está implementado **pero con cableado pendiente** en `CrossFadePlayer.crossFade()` (opt-in `djA1AdaptiveCrossfade`, default `false`) | La alianza 3 depende de **cablear** `DjAdaptiveCrossfade.plan()` y respetar DJ-A3 (álbum continuo). |
| **Ducking / volumen de escena (C3)** | 🚧 `service/scene/AmbientSceneController.kt` existe con nota explícita de “integración pendiente: cablear `currentVolumeFactor()` en `CrossFadePlayer.setVolume`” | Punto de entrada directo para la alianza 3/9. |
| **`healthFlags`** | 🚧 No existe como flags por pista: `LibraryHealthReport`/`LibrarySongSummary` (`util/LibraryHealthScanner.kt`) tienen contadores y muestras (`missingCover`, `missingLyrics`, `dirtyTitleCount`, `versionCount`, `duplicateSamples`…) | Para vistas filtradas por pista crear `healthFlags` derivados (o tabla/vista materializada) a partir del scanner. |
| **`CanonicalWorkId` / `TrackAssetId`** | ❌ No existen. Hoy la biblioteca se identifica por `Song.id` (MediaStore) y las huellas viven en JSON (`duplicate_fingerprints.json`, `DuplicateModels.kt`) | Crear IDs derivados nuevos (no renombrar `Song.id`): `TrackAssetId` = URI/hash de archivo; `CanonicalWorkId` = MBID/huella/firma normalizada. |
| **`StagingAssetDraft`** | ❌ No existe. `YouTubeDownloadService` escribe directo a `externalMediaDirs` (API 29+) o `filesDir` y luego `YouTubePostProcessor.process(...)` agrega metadatos/portada/letra | Crear el staging temporal + validación de cabecera de audio + confirmación antes de indexar (alianza 1). |
| **`PipelineEventBus`** | ❌ No existe un bus de eventos; hay llamadas directas entre repositorios/servicios | Crear bus tipado, idempotente y con cancelación cooperativa (patrón transversal 1). |
| **`K1–K3`** | ❌ El inventario actual usa **Y1** (PoC YouTube) y la investigación ampliada usa **N2–N4**; no hay bloque K | Se registran **K1–K3** como sub-flujo de ingesta PoC dentro del bloque Y: K1 = enlace → staging; K2 = análisis/limpieza/match previo; K3 = confirmar, guardar y reproducir. Equivalen a Y1 + N2 + N3. |
| **`B5` (traducción)** | ⚠️ En el repo B5 = letras remotas (`B5SettingsFragment`); la matriz e investigación usan B5 = traducción | Se mantiene B5 = letras remotas y **B6 = traducción de letras** (alias B5-T). |
| **`G5` (ecualizador interno)** | 🟡 Reabierto el 31-dic | La decisión de 23-dic quedó sin efecto; se puede implementar con las reglas técnicas y de privacidad. La alianza 9 puede usar EQ interno o panel del sistema. |
| **`JSON estricto` para traducción** | ✅ Coherente con `LlmDjAdapter`/`BlockNarratorLlm` (parseo y validación) y con `06-traduccion-letras.md` | Mantener validación + fallback ocultar capa. |
| **`TrackAssetId`→`CanonicalWorkId` en Wrapped** | ❌ `StatsRepository` agrupa por `song_id`/metadatos; no hay agrupación por obra canónica | Requiere la tabla/mapeo de obras (fase de análisis) y toggle en `StatsRepository`. |

---

## 1. Las 10 alianzas (con contrato de datos y verificación)

### Alianza 1 — Ingesta PoC → Curaduría y reproducción inmediata
- **Dominio:** K1–K3 → A1–A5, A7, B3, C1, C4, G1, D1.
- **Valor:** tras importar/descargar un audio, se abre una **hoja inferior** con título limpiado (`TitleCleaner`), carátula candidata (`CoverArtService`), detección previa de duplicados (`DuplicateScanRepository`/huella) y un botón **Guardar y reproducir**, sin cortar el ritmo.
- **Arquitectura y datos:**
  - `StagingAssetDraft` (nuevo): hash SHA-256, duración, códec, URIs/stream, título/artista crudos, origen (`youtube`) y estado.
  - Escribir primero en directorio temporal de staging; validar cabecera con `MediaExtractor`/`MediaMetadataRetriever` **antes** de indexar; confirmar snapshot de tags (A7) y emitir `IngestCompleted` al `PipelineEventBus` (nuevo) → `MetadataRepository` + cola de huellas C1.
  - En `play_events`, usar `source = "youtube"` (nuevo valor de `PlayEventEntity.source`) para aislar métricas; recordar que la reproducción del staging debe ser reproducible sin copiar de nuevo.
- **Riesgos y mitigación:** contenedores corruptos/URLs inválidas/falsos remasters → validar cabecera, cheat-check de duración y bitrate; no indexar si falla; mostrar el fallo en N13 y en la bandeja C5.
- **Estado real:** YouTube ya busca y descarga con `YouTubeDownloadService` + `YouTubePostProcessor` (metadatos+portada+letra), pero **sin staging ni hoja de confirmación**; y `yt-dlp/ffmpeg` reales faltan en assets (Y1). Depende de N2–N4.

### Alianza 2 — Traducción y anotación de letras con el LLM del DJ
- **Dominio:** DJ-PACK / DJ-LLM-A / DJ-LLM-B / DJ-LLM-C → B1–B5, B6.
- **Valor:** reutilizar el GGUF del DJ (o el fallback determinista) para traducir estrofas, transliterar alfabetos no latinos (N5) y detectar líneas desfasadas o promocionales **sin instalar otro motor de IA**.
- **Arquitectura y datos:**
  - Guardar traducciones como **capa secundaria** indexada por `lyricsSha256 + targetLang` (y `modelId`/`modelVersion`); nunca sobrescribir `.lrc` original ni frames USLT/SYLT.
  - Enviar bloques de líneas numeradas al LLM, exigir el mismo número de líneas, validar y conservar timestamps originales; liberar el contexto del LLM al terminar el lote.
  - Cachear en disco/SharedPreferences con TTL y versión del modelo; permitir edición manual de la traducción (marcada como “traducción automática”).
- **Riesgos y mitigación:** alucinaciones, truncamiento por contexto o RAM → JSON estricto, lotes chicos (4–6 líneas), validación de conteo/timestamps, fallback a ocultar capa o diccionario; no traducir si `djIaLowRam` o RAM < umbral.
- **Estado real:** `LlmDjAdapter` ya expone `completeRaw(prompt)` y libera en background; no hay `LyricsTranslator` todavía (diseño en `06-traduccion-letras.md`, refinado en `08`).

### Alianza 3 — Cabina DJ embebida en el reproductor y telemetría
- **Dominio:** DJ-A1–A4, DJ-B1–B5 → G1, G2, D1, D2.
- **Valor:** integrar la cabina en el mini-player y la pantalla completa con una **píldora discreta** que muestra motivo de transición, BPM/tono objetivo, estado de álbum continuo y comandos rápidos (más energía, baja el ritmo, cambia de vibra).
- **Arquitectura y datos:**
  - Compartir `DjSessionState` (a crear) y `dj_audio_features` (Room **v29**, no v27) con `MusicService` y `CrossFadePlayer`; respetar `PlaybackOrigin` (`currentSource`, `isCurrentInVault`) para no duplicar scrobbles.
  - Cablear `DjAdaptiveCrossfade.plan()` (ya existe, puro) en `CrossFadePlayer.crossFade()` bajo opt-in; forzar `crossfade = 0` en DJ-A3 (álbumes continuos); conectar `AmbientSceneController.currentVolumeFactor()` en `setVolume`.
- **Riesgos y mitigación:** cortes bruscos en álbumes conceptuales o conflictos de notificación/MediaSession → DJ-A3 manda, validar ducking y audio focus; no cambiar la estética de los 26 temas.
- **Estado real:** piezas existen (`DjIaEngine`, `CrossFadePlayer`, `DjAdaptiveCrossfade`, `AmbientSceneController`) pero **sin cableado ni estado compartido**; es la alianza con más “victoria rápida” después de la fase base.

### Alianza 4 — Radar de salud → sesión de rescate y lotes
- **Dominio:** A1–A9, B1–B4, C4–C6, I5 → DJ-B1, H3.
- **Valor:** convertir los hallazgos del radar (sin carátula HD, sin `.lrc`, nombres sucios, huérfanos) en una **Sesión de rescate** reproducible mientras el usuario revisa, limpia en lote (A4/H3) o confirma coincidencias con previews (A9).
- **Arquitectura y datos:**
  - `healthFlags` por pista (a crear) a partir de `LibraryHealthScanner` o vista materializada; `CanonicalWorkId` para agrupar versiones.
  - Al guardar (A4/H3), emitir `ReanalysisQueued` en el `PipelineEventBus` → re-analizar solo esa pista; excluir pistas sin decodificador (`unreadable`) de la sesión de rescate.
- **Riesgos y mitigación:** bucles de descarga/reanálisis → deduplicar eventos, `HttpRateLimiter` (I4) y caché TTL (I5); nunca descargas automáticas masivas.
- **Estado real:** `LibraryHealthScanner`, `LibraryHealthPriority`, `RescueSessionPlanner`, diálogo de oferta en `DjSessionActivity` y `TitleCleaner` ya existen; falta la **vista filtrada por pista** y el bus de re-análisis.

### Alianza 5 — Deduplicación acústica → Wrapped y catálogo limpio
- **Dominio:** C1, C4, C6 → D1–D5, G4, H3.
- **Valor:** consolidar reproducciones de copias Live/Acoustic/remasters/bitrates distintos en Wrapped y sugerencias de limpieza, **sin borrar ni mover** archivos (Regla 9).
- **Arquitectura y datos:**
  - `TrackAssetId` (URI/hash) vs `CanonicalWorkId` (MBID/huella/firma) en tablas derivadas; toggle “Agrupar ediciones” en `StatsRepository` y `DuplicateScanActivity`.
  - Para H3/renombrado, operar siempre sobre assets; el canonical solo agrupa.
- **Riesgos y mitigación:** colisión de versiones distintas de la misma obra → umbral conservador (hoy Hamming 0.30 configurable / cluster 0.75), confirmación humana y lista de exclusión.
- **Estado real:** `DuplicateScanRepository` (huella) + `AudioCluster` (DJ-C2) + `DuplicateScanActivity` existen; falta el mapeo canónico y el toggle en Stats.

### Alianza 6 — Cortafuegos de privacidad del baúl → ecosistema completo
- **Dominio:** F1–F6 → E1–E5, D4, D5, H3, G2.
- **Valor:** el baúl como **compartimento estanco**: cero fugas a Last.fm/ListenBrainz/Pano, fuera de Wrapped público y de exportaciones CSV/JSON, excluido de renombrados masivos.
- **Arquitectura y datos:**
  - Centralizar `in_vault`/`includeVault` en repositorios, `ScrobbleDispatcher` y `VaultSongMapper`; filtro en la frontera de consulta (no en la UI).
  - F2/F6: cifrado en reposo, clave en Keystore, backup `.rmvault` con contraseña; bloquear exportación si no hay clave/confirmación.
  - Superficies externas: MediaSession genérica (“Audio privado”), sin carátula real en notificación/bloqueo en modo discreto, `FLAG_SECURE`, nada en logs/recientes.
- **Riesgos y mitigación:** fugas por caché de carátulas (`metadata-cache`, Glide), intents públicos o backups sin cifrar → tests automáticos obligatorios (E5/J6), lista de verificación de superficies (N12) y auditoría de `sendPublicIntent`.
- **Estado real:** base sólida (`VaultRepository`, `VaultPlaybackOrigin`, modo discreto, backup `.rmvault`, `ScrobbleDispatcher`), pero faltan **tests de fuga automáticos**, `FLAG_SECURE`/PIN y la limpieza de caché de carátula para pistas del baúl.

### Alianza 7 — Identificación multi-señal → auditoría de atribución y tags
- **Dominio:** C1, C2, C6, A2, A5, B3 → A4, A7, I4.
- **Valor:** combinar huella (Chromaprint), clasificación de audio (YAMNet), MusicBrainz y letras para detectar artistas cambiados o falsos positivos **antes** de escribir etiquetas.
- **Arquitectura y datos:**
  - Scorer de confianza multi-señal (huella + texto + hermanos de álbum + carátula/letra); snapshot previo (A7) y vista diff/preview en `SongTagEditorActivity`/`BatchTagEditorActivity`; límites por proveedor (`HttpRateLimiter`).
  - Persistir rechazos de A2/C6 para no volver a preguntar (hoy “Descartar” no persiste).
  - Aplicar en lote solo con confianza alta; el resto, a bandeja C5.
- **Riesgos y mitigación:** falsos positivos en homónimos o sin match → confirmación explícita, undo por archivo/lote, no escribir automáticamente.
- **Estado real:** `AudioIdentifyActivity`, `ArtistMismatchActivity` y `CoverArtService` existen; falta scoring combinado y persistencia de rechazos.

### Alianza 8 — Perfil de gustos local → curaduría contextual y scrobbling
- **Dominio:** D1–D4, E2–E4, G4 → DJ-B1–B5, I5.
- **Valor:** cruzar horarios, skip rate, rachas y backlogs de scrobbling para armar bloques temporales (madrugada, gym, throwbacks, deep cuts) y priorizar el enriquecimiento de los artistas más escuchados.
- **Arquitectura y datos:**
  - Agregados incrementales en Room (`play_events` + `genreAggregate`) cruzados con `dj_audio_features` para similitud local sin red.
  - `TasteProfile` (existente) alimenta `buildMix`, `DayPartMixPlanner` y `RecommendationEngine`.
- **Riesgos y mitigación:** sesgo de retroalimentación/burbuja de 3 canciones, rate limits al sincronizar (D6) → anti-fatiga DJ-B4 obligatorio, backoff con jitter, límites de páginas (D6 hoy tope 200 listens).
- **Estado real:** `TasteProfile`, `ArtistFatigueDecay`, `DayPartMixPlanner`, `RecommendationEngine` y `RemoteStatsAggregator` existen; falta que el perfil ajuste pesos persistentes (N8) y que el “por qué” (N11) llegue al reproductor.

### Alianza 9 — DSP / ecualizador interno → normalización y perfil de cabina
- **Dominio:** G5, DJ-A1, DJ-A2, DJ-A4 → G1, F3.
- **Valor:** unificar ganancia LUFS/ReplayGain, recorte de silencios y presets de EQ para que el cambio de pista o de modo (baúl, DJ, auriculares) mantenga consistencia sonora.
- **Arquitectura y datos:**
  - Perfil de salida por contexto (`Music`, `DjMix`, `Vault`) con marcadores intro/outro no destructivos y fallback al ecualizador del sistema si el DSP interno no está activo.
  - N6: aplicar ReplayGain/R128 al reproducir (hoy solo se lee/escribe en tags); limitador suave para evitar clipping.
- **Riesgos y mitigación:** clipping o incompatibilidad con Bluetooth/Android Auto → limitador suave, validar en hardware real, fallback al panel del sistema.
- **Estado real:** ReplayGain como tag ✅; normalización al reproducir ❌ (N6); DSP de silencios y crossfade adaptativo existen sin cableado; **G5 está reabierto el 31-dic** → la alianza 9 puede usar EQ interno o panel del sistema según la implementación.

### Alianza 10 — Infraestructura CI/CD, caché y cápsula → reproducibilidad total
- **Dominio:** I1–I6, G7, F6 → A7, D5, DJ-PACK.
- **Valor:** builds reproducibles, caché multinivel con TTL, pruebas de migración/UI y Modo Cápsula (ZIP/JSON) para migrar historial, reglas de renombrado, perfil DJ y modelos sin perder estado auditado.
- **Arquitectura y datos:**
  - Versionar esquemas de Room (v29 → 30…), manifiestos de packs (SHA-256), formatos de exportación (`CapsuleExport` schema 1, `TagBackupModel` schema 1, `.rmvault`); separar staging efímero de respaldos verificados.
  - `MetadataDiskCache` con TTL; CI con lint + tests + ensamblado de flavors; N13 centro de tareas con pausa.
- **Riesgos y mitigación:** migraciones rotas o packs corruptos → `validateKotlin`/tests de migración, verificación de integridad antes de reemplazar, backup previo (A7/F6) y rollback de packs.
- **Estado real:** CI verde, backups y cápsulas con tests; falta lint/tests completos por push, caché con TTL, N13 y N14.

---

## 2. Patrones transversales (a consolidar)

1. **Bus de eventos tipado e idempotente** (`PipelineEventBus`, a crear): desacopla `MusicService`, `MetadataRepository`, `VaultRepository` y `DjIaEngine`; cada consumidor reacciona solo a su dominio, con cancelación cooperativa y claves de idempotencia (p. ej. `songId + analyzerVersion`, `assetHash + eventType`). Evita bucles (radar → reanálisis → radar).
2. **Presupuesto de recursos por modo:**
   - **Ligero:** reproducción + scrobbling + radar (sin LLM ni análisis pesado).
   - **Análisis:** huellas, BPM/LUFS, caché (solo cargando y con cola pausable, N13).
   - **Pesado bajo demanda:** LLM local para letras/curaduría (gate de RAM ya existente; liberar en background).
3. **Graduación de confianza en la UI:** las sugerencias automáticas (limpieza A1, carátula A5, traducción B6, atribución C6) se muestran como **propuestas reversibles** con diff o undo; la automatización silenciosa se reserva a reglas de seguridad (E5, DJ-B4, DJ-A3).

---

## 3. Cómo se implementan las alianzas en las fases ya definidas

| Fase (ver `08`) | Alianzas que habilita / prepara |
|---|---|
| **1. Base segura** (I3, A7, A8, N13, F3, F6, F1, F4) | Alianza **6** (cortafuegos + tests + FLAG_SECURE/PIN) y **10** (migraciones, caché, backups, N13). |
| **2. Victorias rápidas** (N3/K1–K3, DJ-B3/B5 en reproductor, E1, A2) | Alianza **3** (cabina en reproductor + cablear `DjAdaptiveCrossfade`), **4** (radar→rescate/lotes), **8** (perfil→curaduría). |
| **3. Análisis** (track_features = `dj_audio_features` + `analyzer_version`, N6, key/BPM, silencios) | Alianza **5** (canonical work), **7** (scoring multi-señal), **9** (normalización y perfiles sin EQ interno). |
| **4. IA** (`LlmEngine`, pack Qwen3.5 con rollback, B6, N10, N8, N11) | Alianza **2** (traducción con LLM del DJ), **8** (pesos + explicación). |
| **5. Avanzado** (embeddings, N9 TTS, beat-matching, C3, N5, G5 si se confirma) | Alianza **1** completa con N2–N4 (en paralelo desde fase 1 como módulo opcional), **3** con beat-match, **9** con EQ interno si se aprueba. |

---

## 4. Preguntas que abre la matriz

- ¿`K1–K3` se agregan como IDs formales del bloque Y (recomendado) o preferís dejar solo Y1/N2–N4?
- ¿`healthFlags` y `CanonicalWorkId` se construyen ya en fase 2/3 o esperan a que `track_features` esté estable?
- ¿Se crea la columna `origin` en `play_events` (migración 29→30) o se reutiliza `source` con valores nuevos (`youtube`, `dj`, `manual`)?
- ¿El bus de eventos (`PipelineEventBus`) usa coroutines/`SharedFlow` en proceso (más simple) o `WorkManager`/EventStore persistente (más robusto, más pesado)?
