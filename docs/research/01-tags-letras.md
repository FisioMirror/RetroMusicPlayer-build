# Investigación: Tag Editor (A) y Letras (B) — RetroMusicPlayer

**Fecha:** 26-dic-2026  
**Autor:** investigador técnico (subagente)  
**Repo:** `/public/projects/RetroMusicPlayer` (fork FisioMirror/RetroMusicPlayer, Kotlin/Android)  
**Restricción:** solo investigación y reporte. **No se modificó código de la app.**  
**Metodología:** revisión de rutas reales del repo + GitHub API (token en secrets.env, no impreso) + llamadas directas a APIs externas (LRCLIB, Deezer, iTunes, Cover Art Archive, AcoustID, MusicBrainz, Fanart.tv, TheAudioDB, NetEase). Todo link/dato citado fue verificado con respuesta HTTP real; lo no verificable se marca explícitamente.

---

## 0. Resumen ejecutivo

RetroMusicPlayer ya tiene cubierto el grueso de A1–A9 y B1–B5 según `FEATURE_INVENTORY.md` (estados ✅/🚧), con integración real en `activities/tageditor/` (`TagWriter.kt`, `AbsTagEditorActivity.kt`, `BatchTagEditorActivity.kt`, `SongTagEditorActivity.kt`), `network/` (`CoverArtService.kt`, `LrclibService.kt`, `HttpRateLimiter.kt`), `repository/MetadataRepository.kt`, `util/` (`TitleCleaner.kt`, `LyricUtil.kt`, `SyltEncoder.kt`, `SyltTagCodec.kt`, `SAFUtil.java`) y `lyrics/provider/` (`LyricsOrchestrator`, `LrclibLyricsProvider`, `NetEaseLyricsProvider`). La investigación confirma que las decisiones de diseño tomadas (CADena CAA→Deezer→iTunes, LRCLIB primario → NetEase fallback opt-in, HttpRateLimiter, SAF + caché temporal para Android 10+, SYLT escritura vía `SyltTagCodec`, ReplayGain como TXXX/Vorbis) están alineadas con lo que hacen las librerías y apps de referencia. Las oportunidades reales de mejora son: (1) abandonar jaudiotagger por un lector/escritor más moderno o forks mantenidos (RouHim/jaudiotagger actualizado 2026-12); (2) completar A8 con SAF directo fuera de MediaStore y DocumentFile validado en dispositivo; (3) añadir Fanart.tv/TheAudioDB como fuentes de portada de artista (A6) ya que el servicio `FanartTvService.kt` existe pero requiere API key de usuario; (4) completar B2 con persistencia de `.lrc` junto al archivo y export/import de letras sincronizadas; (5) reforzar B3/B5 con previews de 30s para confirmar match antes de escribir letra (ya existe `PreviewPicker`/`PreviewPlayer` para identificación, reutilizable para letras); y (6) conectar traducción de letras con el LLM local Qwen del DJ (DJ-LLM-A/B) y con previews para confirmar coincidencia.

## 1. Contexto del código existente (puntos de integración reales)

Estas rutas son las que debe tocar cualquier cambio de A/B. Se listan para no repetir trabajo y para anclar las recomendaciones.

| Ruta | Función | Estado (FEATURE_INVENTORY.md) |
|------|---------|------------------------------|
| `app/src/main/java/.../util/TitleCleaner.kt` | A1 limpieza de títulos (regex conservadora, paréntesis/guión/técnicos) | ✅ hecho |
| `app/src/main/java/.../activities/tageditor/TagWriter.kt` | A3/A4 escritura de tags (jaudiotagger), ReplayGain TXXX/Vorbis, SYLT, portada, vault-guard | ✅ hecho |
| `app/src/main/java/.../activities/tageditor/AbsTagEditorActivity.kt` | Editor individual base (guardar/undo/directo) | ✅ hecho |
| `app/src/main/java/.../activities/tageditor/SongTagEditorActivity.kt` | Editor de canción | ✅ hecho |
| `app/src/main/java/.../activities/tageditor/AlbumTagEditorActivity.kt` | Editor de álbum (año desde MusicBrainz) | ✅ hecho |
| `app/src/main/java/.../activities/tageditor/BatchTagEditorActivity.kt` | A4 batch + preview + undo (título, artista, álbum, género, año, BPM, comentario, CUSTOM1–5) | ✅ hecho |
| `app/src/main/java/.../util/SAFUtil.java` | A8 SAF Android 10+ (findDocument, writeSAF, tree URI persistido) | 🚧 en curso |
| `app/src/main/java/.../network/CoverArtService.kt` | A5/A6 portadas CAA→Deezer→iTunes + candidatos de pista con previewUrl | ✅ hecho |
| `app/src/main/java/.../network/LrclibService.kt` | B1/B3 cliente LRCLIB (`/api/get`, `/api/search`, User-Agent, Lrclib-App-Id opcional) | ✅ hecho |
| `app/src/main/java/.../network/FanartTvService.kt` | A6 Fanart.tv (fondos, logos, HD) por MBID, api_key de usuario | existe, key requerida |
| `app/src/main/java/.../repository/MetadataRepository.kt` | A3/A4/B3 orquestador MusicBrainz→iTunes/Deezer, letras vía LyricsOrchestrator, scoring, caché LRU+disk | ✅ hecho |
| `app/src/main/java/.../lyrics/provider/LyricsProvider.kt` | B4/B5 `LyricsOrchestrator` (LRCLIB→NetEase), `LyricsResult`, `LyricsSource` | ✅ hecho |
| `app/src/main/java/.../lyrics/provider/LrclibLyricsProvider.kt` | B3 proveedor primario LRCLIB | ✅ hecho |
| `app/src/main/java/.../lyrics/provider/NetEaseLyricsProvider.kt` | B5 fallback NetEase (songId por metadatos, lrc + tlyric) | ✅ hecho |
| `app/src/main/java/.../util/LyricUtil.kt` | B1/B2 lectura SYLT embebido, `.lrc` local, `getEmbeddedSyncedLyrics` | ✅ hecho |
| `app/src/main/java/.../util/SyltEncoder.kt` / `SyltTagCodec.kt` | B2 encode/decode SYLT (v2.3 UTF-16+BOM, v2.4 UTF-8) | ✅ hecho |
| `app/src/main/java/.../network/HttpRateLimiter.kt` | I4 rate limit por servicio (MB 1,1s, LRCLIB 1,5s, cover 700ms, AcoustID 500ms) + retry 429/503/502/408 | ✅ hecho |
| `app/src/main/java/.../network/MetadataDiskCache` | Caché disco metadatos/letras TTL 30d, purga TTL throttled, tope 2000 entradas/tipo + 50 MB | ✅ hecho |

## 2. Repos y librerías open source de referencia (verificados vía GitHub API)

Datos extraídos de `https://api.github.com/repos/<owner>/<repo>` y `/search/repositories`. Licencia, estrellas y `updated_at` tomados directo de la API.

| # | Repo | URL | Licencia | Stars | Último update (API) | Qué aporta / reutilizable |
|---|------|-----|----------|-------|---------------------|---------------------------|
| 1 | hexise/jaudiotagger-android | https://github.com/hexise/jaudiotagger-android | (sin licencia declarada / null) | 102 | 2026-07-04 | jaudiotagger portado a Android. Java. Útil como referencia de lectura/escritura ID3/Vorbis/MP4 en Android, pero licencia no declarada → revisar antes de copiar código. |
| 2 | Kaned1as/jaudiotagger | https://github.com/Kaned1as/jaudiotagger | NOASSERTION | 30 | 2026-05-15 | Fork del jaudiotagger original (bitbucket pandasys), rama Android. Útil como referencia de frames ID3 (TXXX, SYLT, USLT). |
| 3 | RouHim/jaudiotagger | https://github.com/RouHim/jaudiotagger | NOASSERTION | 37 | 2026-12-20 (pushed 2026-12-18) | **Más mantenido de los forks.** Lectura/escritura metadata AIFF, FLAC, ID3, MP4, Ogg, Opus, Vorbis, WAV, WMA. Buena referencia para reemplazar o complementar jaudiotagger actual. |
| 4 | sergcam/SimpleTag | https://github.com/sergcam/SimpleTag | GPL-3.0 | 125 | 2026-12-14 | **Android Audio Tagger en Kotlin + Jetpack Compose + Hilt + Coil.** Temas: flac, mp3, wav, cover. Fuente directa de ideas de UX de editor de tags nativo Android (batch, preview). Licencia GPL-3.0 → compatible con RetroMusicPlayer (GPL-3.0). |
| 5 | OxygenCobalt/Auxio | https://github.com/OxygenCobalt/Auxio | GPL-3.0 | 4624 | 2026-12-26 (pushed 2026-12-15) | Reproductor musical FOSS activo (ExoPlayer, Material, offline). Referencia de UX de biblioteca y reproducción; no es tag editor, pero útil para UI de "ahora suena" con letra y portada. |
| 6 | kawaiiDango/pano-scrobbler | https://github.com/kawaiiDango/pano-scrobbler | GPL-3.0 | 2443 | 2026-12-26 (pushed 2026-12-26) | Scrobbler activo (Last.fm, ListenBrainz, Libre.fm, Teal.fm, Pleroma), regex edits, charts. Referencia para E1–E6 y para batch de corrección de artista (A2) por huella. |
| 7 | FoedusProgramme/Gramophone | https://github.com/FoedusProgramme/Gramophone | GPL-3.0 | 2459 | 2026-12-25 (pushed 2026-12-25) | Reproductor Media3 + Material Design, muy activo. Referencia de UI moderna de reproductor (portada, ahora suena), no tag editor. |

**No verificados / no hay repo OSS oficial (marcado explícitamente):**
- **Musicolet:** no se encontró repo oficial open source en GitHub (solo clones no oficiales). Es una app cerrada popular; se cita solo como referencia de UX conocida, sin link de código.
- **Symfonium:** propietario/de pago, sin repo público. Referencia de UX conocida (portadas de artista, letras, sincronización), sin link de código verificable.
- **Phantom:** no aparece como repo OSS notable en GitHub API.

**Librerías/backend mencionadas en la tarea (estado de verificación):**
- **jaudiotagger original (jthink/jaudiotagger, bitbucket pandasys):** `jthink.net/jaudiotagger` y `bitbucket.org/ijabz/jaudiotagger` — no se pudo confirmar repo activo en GitHub (404 en `jthink/jaudiotagger`). RetroMusicPlayer ya depende de jaudiotagger (`org.jaudiotagger`).
- **TagLib:** librería C/C++ (taglib.org) para lectura/escritura de tags. No hay binding Android oficial ligero; requiere JNI/Native. No se verificó repo específico (pendiente). Reutilizable solo si se acepta código nativo.
- **audiotags / mutagen:** `mutagen` es Python (servidor/desktop, no Android). No aplica directamente a la app Android; útil solo como referencia de lógica de parsing de frames. No hay equivalente Kotlin destacado verificado.
- **ffmpeg:** no hay binarios en assets de RetroMusicPlayer (Regla: solo README en YouTube post-procesado). Para audio preview/FFmpeg habría que evaluar tamaño y licencias (LGPL/GPL). No se verificó wrapper concreto.
- **Cover Art Archive (MusicBrainz):** `https://coverartarchive.org/release/{mbid}/front-500` — **verificado HTTP 200**. Sin API key. Portada del release exacto (MBID de release). Ya usado en `CoverArtService.fetchBestCover`.
- **Fanart.tv:** `https://webservice.fanart.tv/v3/music/{mbid}` — **requiere api_key (HTTP 401 sin key)**. Key personal del usuario (ya contemplado en `ArtistImageKeyProvider`). Fondos, logos HD, artistthumb.
- **TheAudioDB:** `https://theaudiodb.com/api/v1/json/1/...` — **requiere API key (redirect 301 sin key)**. Portadas de artista, fondos, logos. Pendiente de key de usuario.
- **Deezer:** `https://api.deezer.com/search?q=...&limit=1` → `album.cover_xl` (1000 px) y `preview` (30s MP3). **Verificado: responde 200 sin key.** Rate limit no documentado públicamente estricto; usar `HttpRateLimiter` (ya 700ms). Fuente de portada + preview (A5/A9).
- **iTunes Search API:** `https://itunes.apple.com/search?term=...&entity=album&limit=1` → `artworkUrl100` (reemplazar `100x100bb` por `1000x1000bb`) y `previewUrl`. **Verificado: responde 200 sin key.** Límites no publicados estrictos; usar rate limiter. Fuente de portada + preview (A5/A9).
- **MusicBrainz:** `https://musicbrainz.org/ws/2/...` — guía oficial ~1 req/s. En mis pruebas devolvió "servidor ocupado" (transitorio). Requiere `User-Agent` identificador. Ya usado en `MetadataRepository.searchByText` + `MusicBrainzService`.
- **AcoustID:** `https://api.acoustid.org/v2/lookup` — **requiere client key (HTTP 400 con client=test)**. Huella acústica (Chromaprint/fpcalc) → MBID. Ya usado en C1/C2/C4/C6. Key del desarrollador requerida (no hardcodear).
- **LRCLIB:** `https://lrclib.net/api/get` y `/api/search`. **Verificado: responde 200 con letras reales (plain + synced).** Sin API key. Rate limits aproximados (no contrato): ~45 req/min genérico, ~90 con User-Agent identificado, ~180 con `Lrclib-App-Id` registrado (~6,000 req/min app-wide). `duration` debe coincidir ±2s. Devuelve 404 si no hay match. Campos: `plainLyrics`, `syncedLyrics`, `lyricsfile` (YAML word-sync experimental), `hasWordSync`, `instrumental`. Ya usado en `LrclibService` + `LrclibLyricsProvider`.
- **NetEase:** `https://music.163.com/api/...` — búsqueda responde 200, pero song detail vació en prueba (posible bloqueo regional o requiere headers/cookies). Fallback opt-in ya implementado (`NetEaseLyricsProvider`). Entrega `lrc.lyric` (sincronizado por líneas) y `tlyric.lyric` (traducción).
- **LRCLIB v2 beta:** `GET /api/v2/search` (búsqueda ligera sin payload de letras). Documentado en `https://lrclib.net/docs.txt`.
- **lyrics.ovh / Megalobiz / Musixmatch:** mencionados en FEATURE_INVENTORY como alternativas de B2/B3, no verificadas en esta sesión (no se consultaron). Marcar como pendiente.

## 3. Cómo lo hacen apps populares y conocidas (UX de referencia)

Datos de conocimiento general (no links de código verificables para apps cerradas), citados como referencia de UX:

| App / servicio | UX destacada relevante a A/B |
|----------------|------------------------------|
| **Spotify** | Letras sincronizadas en tiempo real (karaoke) desde Musixmatch; "Letras" como panel deslizable; traducción limitada. Portadas grandes en "Ahora suena". No permite editar tags del archivo local. |
| **Apple Music** | Letras sincronizadas (SYLT/LRC) integradas; traducción a varios idiomas; portadas de artista y fondos; edición de metadata limitada (iTunes Match). |
| **YouTube Music** | Letras desde múltiples fuentes; cambio entre canción y letra; previews de 30s en resultados de búsqueda. |
| **Poweramp** | Editor de tags robusto (título, artista, álbum, género, año, track, disco, portada), edición por lotes, búsqueda de portadas online, ReplayGain. Referencia directa para A3/A4/A5. |
| **Plexamp** | Letras, portadas de artista, fondos, "Artist/Album art" de alta calidad, integración con Tidal/Qobuz. Referencia de A6 (fondos/portadas de artista). |
| **Musicolet** | Edición de tags sin internet, portadas embebidas, letra sincronizada `.lrc` junto al archivo. Referencia de B1/B2 offline-first. |
| **Tag editors (SimpleTag, AutomaTag/TagFlow APK de referencia)** | Batch con preview + diff antes de aplicar, undo, búsqueda online de metadata y portadas, ReplayGain, BPM, comment, campos custom. Referencia directa para A4. (`/public/projects/TagFlow/AutomaTag.apk` citado en FEATURE_INVENTORY.md.) |

**Lección UX:** preview + diff + undo antes de escribir (A4), nunca guardar automáticamente sin confirmación (A2, A7), y separar "buscar" de "aplicar" para que el usuario valide el match (portada, letra, año) antes de commit.

## 4. Tabla de hallazgos por función (A1–A9, B1–B5)

| ID | Función | Lo que resuelve externamente | Fuente / link verificable | Licencia / clave | Reutilizable en RetroMusicPlayer | Estado actual en app |
|----|---------|---------------------------|---------------------------|------------------|----------------------------------|----------------------|
| A1 | Limpieza de títulos | Regex de sufijos basura ("Official Video", "320K", "HD") | `TitleCleaner.kt` (ya en app); lógica similar en TagFlow/AutomaTag | Interno (GPL-3.0 app) | Ya implementado; fine-tuning de regex posible | ✅ |
| A2 | Corrección de artista | Detectar artista equivocado vía AcoustID + MusicBrainz, umbral ≥85% | AcoustID `api.acoustid.org` (key requerida); MusicBrainz `musicbrainz.org/ws/2/` | AcoustID: key dev; MB: sin key, 1 req/s | Ya implementado (editor + lote `ArtistMismatchBatch`/`ArtistMismatchScanRepository`) | ✅ (descartar no persiste, v1) |
| A3 | Álbum/año/track/disco | MusicBrainz → año, release; iTunes/Deezer como fallback de scoring | MusicBrainz API; Deezer `api.deezer.com/search`; iTunes `itunes.apple.com/search` | Sin key (MB pide UA) | Ya implementado en `MetadataRepository.searchByText` + `scoreAlternative` | ✅ |
| A4 | Editor avanzado batch/diff/undo/ReplayGain/BPM/comment/custom | Batch preview, undo, ReplayGain (TXXX/Vorbis), BPM, comment, CUSTOM1–5 | SimpleTag (GPL-3.0, referencia UX); TagFlow APK (referencia local) | GPL-3.0 (SimpleTag) | Ya implementado en `TagWriter.kt` + editores; ReplayGain individual hecho | ✅ (batch undo por archivo; ReplayGain solo individual) |
| A5 | Portadas máxima calidad | CAA (front-500, release exacto) → Deezer cover_xl (1000px) → iTunes 1000x1000bb | Cover Art Archive `coverartarchive.org` (HTTP 200 verificado); Deezer (200 verificado); iTunes (200 verificado) | Sin key | Ya implementado `CoverArtService.fetchBestCover` | ✅ |
| A6 | Portadas artista/fondos/logos | Fanart.tv (fondos, logos HD), TheAudioDB (portadas artista) por MBID | Fanart.tv `webservice.fanart.tv/v3/music/{mbid}` (401 sin key); TheAudioDB (301 sin key) | API key de usuario | `FanartTvService.kt` existe (usa `ArtistImageKeyProvider`); pendiente cablear en UI de artista | Existe servicio, pendiente UI |
| A7 | Backup/undo de tags | Snapshot JSON antes de escribir; restaurar con preview; versión schema=1 | TagFlow JSON backups (referencia local APK) | Interno | Ya implementado `TagBackupModel`/`TagBackupRepository` + preferencias + 17 tests | ✅ |
| A8 | SAF Android 10+ | Escribir tags en archivos no accesibles por path (SD, SAF) | Android SAF `DocumentFile`/`DocumentsContract` (docs.android.com, no verificado link específico en esta sesión) | Android framework | `SAFUtil.java` + `writeTagsToFilesR` (caché temporal + copia al URI); pendiente validar en dispositivo fuera de MediaStore | 🚧 |
| A9 | Previews de audio 30s | Deezer `preview` + iTunes `previewUrl` (30s), MediaPlayer separado | Deezer API (200 verificado, campo `preview`); iTunes API (200 verificado, `previewUrl`) | Sin key | Ya implementado `PreviewPicker`/`PreviewPlayer` + botón en `AudioIdentifyActivity`; sin descarga persistente | ✅ |
| B1 | Letras embebidas | USLT (ID3) / `©lyr` (MP4) | jaudiotagger (ref); ya en app | Interno | Ya implementado `LyricUtil.getEmbeddedSyncedLyrics` + `FieldKey.LYRICS` | ✅ (928/1270) |
| B2 | Letras sincronizadas SYLT/LRC | Frames ID3 SYLT; archivos `.lrc` | jaudiotagger `FrameBodySYLT`; LRCLIB `syncedLyrics`; ya en app | Interno + LRCLIB sin key | Ya implementado `SyltEncoder`/`SyltTagCodec` + escritura SYLT; pendiente validar MP3 v2.3/v2.4 reales | ✅/🚧 |
| B3 | Descarga online | LRCLIB primario (sin key); NetEase fallback opt-in | LRCLIB `lrclib.net/api/get` (200 verificado); NetEase `music.163.com` (200 búsqueda, detail sin confirmar) | LRCLIB sin key; NetEase sin key pero regional | Ya implementado `LrclibService` + `MetadataRepository.fetchLyrics` + `LyricsOrchestrator` | ✅ |
| B4 | Edición manual | Letra normal y sincronizada (LRC) | Ya en app | Interno | Ya implementado (switch auto-scroll, pausa 3s al tocar) | ✅ |
| B5 | Letras remotas + traducción | LRCLIB → NetEase (`tlyric.lyric` = traducción); opt-in por usuario | LRCLIB (200 verificado); NetEase `tlyric` | LRCLIB sin key; NetEase regional | Ya implementado `B5SettingsFragment`, `pref_b5.xml`, `strings_b5.xml`, tests | ✅ |

## 5. Cómo mejorar cada función y puntos de integración reales

### A1 — Limpieza de títulos
- **Mejora:** ampliar `TitleCleaner.kt` con marcadores específicos de YouTube/Spotify ("(Lyrics)", "(Official Audio)", "(Slowed + Reverb)", "(Nightcore)", "(8D Audio)", "[Live]", "[Remastered]") y lista de excepciones para no recortar títulos legítimos ("Mi Audio", "La Letra").
- **Integración:** `TitleCleaner.clean()` ya se usa en `MetadataRepository.searchByText` (`searchTitle = TitleCleaner.clean(title)`) y en batch. Agregar pruebas de casos edge y una lista configurable desde Ajustes avanzados.

### A2 — Corrección de artista
- **Mejora:** persistir la decisión "Descartar" para no volver a mostrar el mismo falso positivo (pendiente v1 según inventario). Añadir umbral ajustable y mostrar score de confianza en UI.
- **Integración:** reusar `ArtistMismatchScanRepository`, `ArtistMismatchActivity`, `hasHighConfidenceArtistMismatch` y `AudioIdentifyActivity`. AcoustID requiere clave de desarrollador (no hardcodear; `AcoustidService.kt` existe en `network/`).

### A3 — Álbum/año/track/disco
- **Mejora:** añadir año desde Deezer/iTunes como fallback cuando MusicBrainz no tenga `firstReleaseDate`; actualmente `MetadataRepository` ya hace scoring alternativo con `searchAlternativeTracks` (iTunes/Deezer) pero el año viene de esos candidatos solo si score ≥3.0.
- **Integración:** `MetadataRepository.searchByText` y `scoreMb`/`scoreAlternative`. MúsicaBrainz pide ~1 req/s (respeto en `HttpRateLimiter.MUSICBRAINZ_INTERVAL_MS = 1100`).

### A4 — Editor avanzado
- **Mejora:** llevar ReplayGain (ahora solo en editor individual `SongTagEditorActivity`) al batch (`BatchTagEditorActivity`); añadir normalización de loudness (R128) y guadado de BPM/comment/custom en más formatos (MP4/WAV hoy "no se toca").
- **Integración:** `TagWriter.escribirCamposReplayGain` (TXXX ID3v2 + Vorbis comment), `FieldKey` para BPM/comment/CUSTOM, `AbsTagEditorActivity` y `BatchTagEditorActivity` como puntos de entrada. ReplayGain ya leído por descripción en `readTagFieldString` (recorre frames TXXX).

### A5 — Portadas máxima calidad
- **Mejora:** añadir validación de dimensiones reales (no solo Content-Type) para evitar portadas pequeñas escaladas; priorizar `front-500` de CAA pero intentar `front-1200` si existe; agregar fallback a archivo local `folder.jpg`/`cover.jpg` antes que online.
- **Integración:** `CoverArtService.fetchBestCover` y `isImageUrl` (HEAD + Range GET). Glide ya carga la URL devuelta con su propio caché.

### A6 — Portadas de artista/fondos/logos
- **Mejora:** cablear `FanartTvService.kt` (ya existe, usa `ArtistImageKeyProvider`) en la pantalla de artista para fondos (artistbackground), logos (hdlogo/hdmusiclogo) y thumbnails. TheAudioDB como segundo fallback (requiere key de usuario).
- **Integración:** `FanartTvService.getArtistImages(mbid, apiKey)`, `FanartTvResponse.urls()` ordenado por preferencia. Requiere MBID (ya disponible desde `MetadataRepository`/`MusicBrainz`).

### A7 — Backup/undo de tags
- **Mejora:** añadir export/import completo de tags de biblioteca (no solo deshacer último), y versión de schema con migración. Ya existe `tag_backup_export/import/undo` en Ajustes avanzados.
- **Integración:** `TagBackupModel` (Gson, schema=1, `decode` con motivos de error), `TagBackupRepository` (SAF export, restore con preview, `undoLastRestore`, límites 50 MB/20 000 canciones). Regla 8: no escribir en baúl.

### A8 — SAF Android 10+
- **Mejora:** validar en dispositivo SAF directo fuera de MediaStore y `DocumentFile` en árbol SD; manejar `DocumentsContract.deleteDocument` y escritura sin árbol persistido (URI de un shot de `ACTION_OPEN_DOCUMENT`).
- **Integración:** `SAFUtil.java` (`isSAFRequired`, `writeSAF`, `findDocument`, `saveTreeUri`) + `TagWriter.writeTagsToFilesR` (caché `cacheDir/tag-write-*`, copia desde URI, `audioFile.commit`, copia confirmada al URI). Pendiente: validación real en dispositivo Android 10–15.

### A9 — Previews de audio 30s
- **Mejora:** reutilizar `PreviewPlayer` para confirmar match de portada/letra antes de escribir (vincular preview al resultado de `CoverArtService.searchTrackCandidates`). Añadir descarga opcional de preview en caché para modo offline (con consentimiento y límites).
- **Integración:** `PreviewPicker` (puro, determinista), `PreviewPlayer` (MediaPlayer independiente, `stop()` en `onDestroy`), `OnlineTrackCandidate.previewUrl` (Deezer `preview` / iTunes `previewUrl`).

### B1 — Letras embebidas
- **Mejora:** soportar más formatos (MP4 `©lyr`, FLAC Vorbis `LYRICS`, ID3v1) y mostrar advertencia si la letra embebida es muy corta (posible basura).
- **Integración:** `LyricUtil.getEmbeddedSyncedLyrics` (lee SYLT + `FieldKey.LYRICS`, `AbsSynchronizedLyrics.isSynchronized`). TagWriter escribe USLT via `tag.setField(FieldKey.LYRICS, ...)`.

### B2 — Letras sincronizadas SYLT/LRC
- **Mejora:** persistir `.lrc` junto al archivo de audio (como Musicolet) además de embebido; export/import de letras sincronizadas; validar con MP3 reales ID3v2.3/v2.4 (pendiente según inventario).
- **Integración:** `SyltEncoder.parseLrc`/`encodeLrc`, `SyltTagCodec.write` (v2.4 UTF-8, v2.3 UTF-16+BOM, contentType=1, timestampFormat=2, idioma `und`), `TagWriter.actualizarSylt` (solo si LYRICS cambió). `LyricUtil.readId3SyncedLyrics` lee SYLT.

### B3 — Descarga online
- **Mejora:** añadir LRCLIB `Lrclib-App-Id` registrado (rate limit ~180 req/min) si se distribuye a muchos usuarios; usar `/api/v2/search` (beta, ligero) para pre-filtrar antes de pedir letras completas y ahorrar tráfico.
- **Integración:** `LrclibService` (Retrofit, `api/get`, `api/search`, `User-Agent`, `Lrclib-App-Id` opcional), `LrclibLyricsProvider`, `MetadataRepository.fetchLyrics` vía `LyricsOrchestrator`. Caché `MetadataDiskCache` TTL 30d evita reconsultas.

### B4 — Edición manual
- **Mejora:** añadir modo "letra sincronizada desde cero" con tap para marcar timestamps (como reproductores de karaoke), y validar formato LRC antes de guardar.
- **Integración:** editor de letra existente (B4 ya hecho: switch auto-scroll, pausa 3s `CoverLrcView.updateTime` + `isAutoScrollPaused`). Reusar `SyltEncoder.parseLrc` para validar timestamps.

### B5 — Letras remotas + traducción
- **Mejora:** mostrar fuente de la letra (LRCLIB vs NetEase) en UI; permitir forzar refresco; NetEase entrega `tlyric.lyric` (traducción) — mostrarla como pestaña "Traducción". Conectar con LLM local Qwen (DJ-LLM-A/B) como tercer nivel de traducción cuando no haya fuente remota.
- **Integración:** `LyricsOrchestrator` (LRCLIB → NetEase), `NetEaseLyricsProvider` (songId por metadatos, `lrc.lyric` + `tlyric.lyric`), preferencias `lyrics_remote_enabled` / `lyrics_net_ease_fallback` (off por defecto, opt-in), `strings_b5.xml`, `B5SettingsFragment`, tests `LyricsProviderTest`.

## 6. Conexiones con otras funciones del inventario

| Conexión | Descripción | Relevancia para A/B |
|----------|-------------|---------------------|
| Traducción de letras con LLM local Qwen (DJ-LLM-A/B) | El pack DJ-LLM (Qwen2.5-1.5B o Gemma 3 1B, GGUF Q4_K_M) vive en `filesDir/models/`, se descarga a pedido (no va en APK). | B5: usar `LlmDjAdapter`/`DjIaEngine` para traducir letras cuando LRCLIB/NetEase fallen, sin enviar audio ni rutas (solo texto de letra). Respeta `dj_ia_low_ram` (modo determinista sin LLM). |
| Previews para confirmar match (A9) | `PreviewPlayer` reproduce 30s de Deezer/iTunes sin interrumpir la música. | A5/A9/B3: antes de escribir portada o letra, reproducir preview para confirmar que el candidato online es la canción correcta. Evita escribir tags erróneos. |
| Portadas para UI (A5/A6) | `CoverArtService` + Glide + paleta; `CoverLrcView` muestra letra sobre portada. | A5/A6 alimentan la UI de "ahora suena", notificación (tinte optín de portada), widgets y tiny player. Mejoras en portadas mejoran todo el reproductor, no solo el editor. |
| Editor tras descarga de YouTube (Y1) | `YouTubeDownloadActivity`/`YouTubePostProcessor` ya escribe metadatos + portada + letra (LRCLIB) tras descarga. | A4/B3: después de descargar desde YouTube (PoC, opt-in), abrir el tag editor automáticamente para corregir título/artista (YouTube trae metadata sucia: "Official Video", etc.) y aplicar A1 `TitleCleaner`. |
| Huella acústica (C1/C4/C6) | AcoustID + Chromaprint/fpcalc → MBID. | A2/A3: confirmar artista/álbum correcto antes de escribir; C4 dedup por huella reusa lógica de A2. |
| Backup/undo (A7) con scrobbling (E4–E6) | Los cambios de tag no deben duplicar scrobbles ni corromper `play_events`. | A7: al restaurar tags, no re-scrobbelearse; `in_vault` respaldado (F5/E5). |

## 7. APIs, herramientas y librerías concretas — límites, rate limits, licencias

| Servicio | Endpoint | API key | Rate limit / límites | Licencia / notas |
|----------|----------|---------|----------------------|------------------|
| Cover Art Archive | `coverartarchive.org/release/{mbid}/front-500` | No | No documentado estricto; usar `HttpRateLimiter` (700ms) | Sin key. Portada del release exacto. |
| Deezer | `api.deezer.com/search` | No | No publicado estricto; usar 700ms | cover_xl 1000px, `preview` 30s. Verificado 200. |
| iTunes Search | `itunes.apple.com/search` | No | No publicado estricto; usar 700ms | artworkUrl100 → 1000x1000bb, `previewUrl`. Verificado 200. |
| MusicBrainz | `musicbrainz.org/ws/2/` | No | ~1 req/s (guía oficial), `User-Agent` requerido | En pruebas devolvió "servidor ocupado" (transitorio, no confirmado como bloqueo). |
| LRCLIB | `lrclib.net/api/get`, `/api/search`, `/api/v2/search` | No (opcional `Lrclib-App-Id`) | ~45 req/min genérico, ~90 con UA, ~180 con App-Id (~6,000 app-wide) | Sin key. `duration` ±2s. 404 si no match. `lyricsfile` word-sync experimental. Verificado 200. |
| Fanart.tv | `webservice.fanart.tv/v3/music/{mbid}` | Sí (usuario) | No publicado | 401 sin key. Fondos, logos HD. `FanartTvService.kt` ya existe. |
| TheAudioDB | `theaudiodb.com/api/v1/json/1/` | Sí (usuario) | No publicado | 301 sin key. Portadas artista/fondos. Pendiente key. |
| AcoustID | `api.acoustid.org/v2/lookup` | Sí (developer) | ≤3 req/s recomendado | 400 con client inválido. Huella → MBID. Key no hardcodear. |
| NetEase | `music.163.com/api/` | No (pero regional) | No publicado; posible bloqueo regional | `lrc.lyric` + `tlyric.lyric` (traducción). Búsqueda 200, detail no confirmado en prueba. |
| Chromaprint/fpcalc | local / AcoustID | Sí (AcoustID) | — | Huella acústica. C1/C2/C4/C6. |

**Licencia de la app:** RetroMusicPlayer es GPL-3.0 (`LICENSE.md`). SimpleTag y Auxio también GPL-3.0 → compatible para copiar ideas/código. jaudiotagger forks tienen licencia NOASSERTION/null → **no copiar código sin revisar licencia; usar solo como referencia de algoritmos.**

## 8. Top 10 recomendaciones priorizadas (impacto / esfuerzo)

| # | Recomendación | ID afectado | Impacto | Esfuerzo | Justificación |
|---|---------------|-------------|---------|----------|---------------|
| 1 | Validar SAF directo fuera de MediaStore y DocumentFile en dispositivo Android 10–15 | A8 | Alto | Medio | Última brecha de A8 (🚧). `SAFUtil` + `writeTagsToFilesR` ya existen; falta prueba real. |
| 2 | Persistir decisión "Descartar" de artista equivocado + umbral ajustable | A2 | Medio | Bajo | Pendiente v1 según inventario; evita falsos positivos recurrentes en lote. |
| 3 | Llevar ReplayGain al editor por lotes (`BatchTagEditorActivity`) | A4 | Medio | Bajo | ReplayGain ya está en editor individual (`escribirCamposReplayGain`); reutilizar en batch. |
| 4 | Cablear `FanartTvService` en pantalla de artista (fondos/logos) con key de usuario | A6 | Medio | Bajo | Servicio ya existe (`ArtistImageKeyProvider`); solo falta UI de artista. |
| 5 | Añadir LRCLIB `Lrclib-App-Id` registrado y `/api/v2/search` para pre-filtrar | B3/B5 | Medio | Bajo | Rate limit ~180 req/min y ahorro de tráfico; `LrclibService` ya acepta `appId` opcional. |
| 6 | Mostrar fuente de letra (LRCLIB/NetEase) y pestaña "Traducción" con `tlyric` | B5 | Medio | Bajo | `NetEaseLyricsProvider` ya trae `tlyric.lyric`; solo UI. |
| 7 | Conectar previews (`PreviewPlayer`) para confirmar match antes de escribir portada/letra | A5/A9/B3 | Medio | Bajo | `PreviewPicker`/`PreviewPlayer` ya existen; vincular a `OnlineTrackCandidate`. |
| 8 | Ampliar `TitleCleaner` con marcadores de YouTube/Spotify (Nightcore, 8D, Remastered, Live) | A1 | Bajo | Bajo | Regex ya conservadora; agregar marcadores comunes mejora limpieza de descargas YouTube. |
| 9 | Reemplazar/evaluar jaudiotagger por fork más mantenido (RouHim/jaudiotagger, actualizado 2026-12) | A3/A4 | Alto | Alto | jaudiotagger original parece estancado; forks NOASSERTION → revisar licencia antes de cambiar dependencia. |
| 10 | Conectar traducción de letras con LLM local Qwen (DJ-LLM) como tercer nivel (offline) | B5 | Alto | Alto | Requiere pack DJ-LLM descargable (ya existe `LlmPackManager`); offline-first, sin red para letras. |

## 9. Enlaces verificables (resumen)

- Repos GitHub (datos de API): https://github.com/hexise/jaudiotagger-android · https://github.com/Kaned1as/jaudiotagger · https://github.com/RouHim/jaudiotagger · https://github.com/sergcam/SimpleTag · https://github.com/OxygenCobalt/Auxio · https://github.com/kawaiiDango/pano-scrobbler · https://github.com/FoedusProgramme/Gramophone
- Cover Art Archive: https://coverartarchive.org/release/{mbid}/front-500
- LRCLIB: https://lrclib.net/api/get y https://lrclib.net/api/search ; docs https://lrclib.net/docs.txt ; v2 beta https://lrclib.net/docs#api-v2-beta
- Deezer: https://api.deezer.com/search?q=...&limit=1
- iTunes: https://itunes.apple.com/search?term=...&entity=album&limit=1
- MusicBrainz: https://musicbrainz.org/ws/2/
- Fanart.tv: https://webservice.fanart.tv/v3/music/{mbid} (requiere api_key)
- TheAudioDB: https://theaudiodb.com/api/v1/json/1/ (requiere api_key)
- AcoustID: https://api.acoustid.org/v2/lookup (requiere client key)
- NetEase: https://music.163.com/api/ (posible bloqueo regional)
- APK de referencia TagFlow: `/public/projects/TagFlow/AutomaTag.apk` (package `com.fillobotto.mp3tagger`, v2.2.4.16, citado en FEATURE_INVENTORY.md)

**Nota de verificación:** MusicBrainz devolvió "servidor ocupado" en mis consultas directas (transitorio; no se confirmó bloqueo). TheAudioDB y Fanart.tv requieren API key de usuario (no se tienen keys; se documentan como "pendiente de key"). NetEase detail no confirmó respuesta de letra en la prueba (posible regional). Estos se marcan como no totalmente verificados.

---

**Archivo generado:** `/public/projects/RetroMusicPlayer/docs/research/01-tags-letras.md`
