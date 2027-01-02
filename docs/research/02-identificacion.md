# Investigación — Sección C: Identificación de audio

> Investigación histórica. Las reglas vigentes están en `PROJECT_RULES.md` y las contradicciones resueltas en `docs/RECONCILIACION_DOCUMENTAL.md`.

**Proyecto:** RetroMusicPlayer (fork Kotlin/Android, GPLv3)
**Ruta del informe:** `docs/research/02-identificacion.md`
**Fecha:** 26-dic-2026
**Autor:** investigador técnico (subagente)
**Alcance:** Investigación masiva de la sección C (C1–C6 + DJ-META-AI). No se modifica código de la app; este archivo es solo un informe de referencia.

---

## Actualización de implementación — AudD opt-in

- `network/AuddService.kt` implementa el endpoint oficial `https://api.audd.io/` con multipart, token del usuario, nombre genérico `audio`, límite de 10 MB y metadatos `apple_music,musicbrainz`.
- `IdentifyKeyProvider` guarda proveedor, token y consentimiento por separado. El valor por defecto es AudD; AcoustID solo se invoca si el usuario selecciona expresamente el proveedor legado y tiene su clave.
- `IdentifyRepository` bloquea el baúl antes de red y no reintenta automáticamente la subida. C1 no usa Deezer/iTunes textual como fallback; esa búsqueda es una ruta separada de metadatos/previews. `AuddResponseMapper` tolera campos opcionales de Apple Music/MusicBrainz y errores de respuesta.
- La configuración está en el menú del editor de tags e informa que AudD puede conservar audio hasta 72 horas y huellas por más tiempo según su política.
- Se agregaron tests de mapeo y validación estática; build, tests en CI y una identificación real con token/dispositivo siguen pendientes.
- N17 refresca `audioUploadAuthorized` desde `IdentifyKeyProvider` al entrar a identificación o sesión DJ y lo reinicia al salir. `DjAssistantPolicy` niega `IDENTIFY_AUDIO` para el baúl incluso con el baúl desbloqueado y exige consentimiento explícito para archivos públicos.
- Las rutas de letras y metadatos del baúl permanecen bloqueadas antes de llamar a proveedores; cualquier caller nuevo debe conservar ese guard.

## 1. Contexto y estado actual en el código

El repositorio ya implementa la sección C de forma parcial y cableada (estado según `FEATURE_INVENTORY.md`, auditoría 21-dic-2026):

| ID | Función | Estado (inventario) | Clases principales |
|----|---------|---------------------|--------------------|
| C1 | Huella acústica Chromaprint/fpcalc → AcoustID → MusicBrainz | 🚧 parcial | `FingerprintService`, `AcoustidService`, `IdentifyRepository`, `IdentifyKeyProvider`, `MusicBrainzService`, `AudioIdentifyActivity` |
| C2 | Reconocimiento con IA local (género/mood/instrumentos) | ✅ cableado | `AudioTagService`, `AudioModelDownloader`, `YamnetLabelMap`, `MediaPipeAmbientSceneDetector` |
| C3 | Reconocimiento del entorno (micrófono / AudioPlaybackCapture) | 🚧 spec | `AudioRecord`-based "¿Qué suena?" pendiente; `MediaPipeAmbientSceneDetector` (escena, no canción) |
| C4 | Deduplicación por huella (Hamming) | ✅ cableado | `DuplicateScanRepository`, `DuplicateModels`, `FingerprintDecoder`, `DuplicateScanActivity` |
| C5 | Archivos sin metadata (flujo "no match") | 🚧 parcial | `AudioIdentifyActivity` (escaneo de metadatos incompletos, preview Deezer/iTunes) |
| C6 | Detección de artista erróneo | ✅ por lote | `ArtistMismatchScanRepository`, `ArtistMismatchBatch`, `hasHighConfidenceArtistMismatch`, `ArtistMismatchActivity` |
| DJ-META-AI | Proveedor alternativo de metadata con IA cloud | 🚧 pendiente | `IdentifyKeyProvider` (patrón de key de usuario); `NVIDIA_AI` ya está en `HttpRateLimiter` |

Archivos de red ya existentes que se reutilizan:
- `network/HttpRateLimiter.kt` — limitador + reintentos con backoff y jitter (incluye `ACOUSTID = 500 ms`, `MUSICBRAINZ = 1100 ms`, `NVIDIA_AI = 1100 ms`, `DEEZER/ITUNES = 700 ms`).
- `network/CoverArtService.kt` — cadena de portada: Cover Art Archive (MBID) → Deezer (`cover_xl`) → iTunes (`artworkUrl100` → `1000x1000bb`), sin API key.
- `service/tagflow/PreviewPicker.kt` / `PreviewPlayer.kt` — preview de 30 s (Deezer `preview` / iTunes `previewUrl`).

---

## 2. Hallazgos por ID

### C1 — Huella acústica (fpcalc / Chromaprint → AcoustID → MusicBrainz)

**Stack actual (verificado en código):**
- `com.github.QuickLyric:fpcalc-android:1.0.0` (JitPack): wrapper de `fpcalc` con Chromaprint 1.4.3 + FFmpeg 3.3.6 embebidos, `.so` precompilados arm64-v8a / armeabi-v7a (no compila NDK). Fuente: https://github.com/QuickLyric/fpcalc-android ; librería base: https://github.com/acoustid/chromaprint
- `FingerprintService.generateFingerprint(file, lengthSeconds=120)` llama a `FpCalc.fpCalc(["-j","-length","120",path])` y parsea `{"duration":N,"fingerprint":"..."}`.
- `AcoustidService` apunta a `https://api.acoustid.org/v2/lookup` con campos `client`, `fingerprint`, `duration`, `meta=recordings releasegroups`, `user`, y headers `Acoustid-App-Key` / `Acoustid-User-Key`. Soporta POST form (huellas largas) y GET. Fuente: https://acoustid.org/webservice
- `IdentifyRepository.identify(file)`: huella local → AcoustID lookup → MusicBrainz `ws/2/recording/{mbid}?inc=artist-credits+genres+releases` (enriquecimiento best-effort: género, año, artista, álbum). Caché en memoria `LruCache(32)` por `path:lastModified`.
- `IdentifyKeyProvider` guarda `acoustid_app_key` / `acoustid_user_key` en `SharedPreferences` (`MODE_PRIVATE`), nunca hardcodeadas ni logueadas.

**AcoustID API v2 — requisitos 2025-2026 (verificado en fuentes externas):**
- `client` = application key (obligatoria), `user` = user key (**obligatoria desde 1-ene-2027**, error 21 `user_key_required` si falta). Fuente: https://acoustid.org/webservice ; anuncio: https://blog.acoustid.org/posts/2026-11-19-user-api-keys-required-for-lookups/ ; issue beets: https://github.com/beetbox/beets/issues/7196 ; issue flujo de enlace: https://github.com/acoustid/acoustid-server/issues/297
- Rate limit: **≤ 3 req/s por usuario**; 429 con código 14 → backoff. Fuente: https://acoustid.org/faq
- Se recomiendan headers `Acoustid-App-Key` / `Acoustid-User-Key` en vez de parámetros de URL (las keys quedan fuera de los logs).
- POST con `Content-Encoding: gzip` soportado y preferido para huellas largas.
- Cobertura: base colaborativa de ~95,5 M de huellas (acoustid.org). No cubre música underground/local muy bien ni versiones en vivo/remixes con fiabilidad.
- **Por qué devuelve 0 matches** (causas probables del caso actual "0/47 con claves válidas"):
  1. La huella no está en la base de AcoustID (cobertura insuficiente para ese disco/edición).
  2. Audio muy corto, silencioso, con mucho ruido o de mala calidad → Chromaprint no genera firma discriminativa.
  3. Versión en vivo / remix / remaster distinta a las grabaciones submitidas.
  4. Clave de aplicación válida pero sin `user` key después de 1-ene-2027 → error 21, no 0 resultados (distinto caso, pero confundible).
  5. Huella generada con Chromaprint 1.4.3 antigua (estándar, debería ser compatible).
  6. `duration` inconsistente con la huella (AcoustID compara duración; si no coincide, score bajo o sin match).

**Alternativas de identificación por huella (C1 Plan B/C, ya investigadas en `docs/PLAN_BC_FUNCIONES_DIFICILES.md`):**
- **AudD** (`https://api.audd.io/`): HTTP simple, el servidor hace el fingerprinting (app sube audio, no necesita Chromaprint). Base propia de 160 M canciones. SDKs oficiales Kotlin/Java. Trial 300 req / 14 días sin tarjeta; Indie USD 5/mes → 1.000 req. Fuente: https://audd.io/pricing , https://docs.audd.io/ . Endpoint estándar analiza los primeros 12 s.
- **ACRCloud**: trial 14 días, ~150 M tracks, auth access key + firma HMAC-SHA1, SDK Android propio, soporta tarareo. Precios opacos. Fuente: https://www.acrcloud.com/music-recognition
- **ShazamKit** (Apple): solo Apple plataformas; no aplica a Android.
- **Fingerprinting alternativo open source:** Dejavu (Python, https://github.com/worldveil/dejavu), Panako (https://github.com/JorenSix/Panako), Olaf (single executable, https://github.com/JorenSix/Olaf), POLARIS (training-free, https://github.com/JihengLi/POLARIS), EchoBench/SpectralMatch (comparativa huellas espectrales vs aprendidas, https://github.com/CommonCapital/EchoBench). Ninguna tiene wrapper Android maduro ni base de datos musical pública comparable a AcoustID.

**Diagnóstico del caso actual (0/47 con claves válidas):**
Lo más probable es cobertura de base + condiciones de audio, no un fallo de claves. Las claves válidas solo descartan error de auth (error 21). Se recomienda: (a) probar con temas conocidos y populares para validar que el pipeline funciona, (b) registrar `error.code` y `error.message` de AcoustID para distinguir "sin match" de "error 21 user_key_required", (c) añadir fallback a AudD o búsqueda textual (MusicBrainz/Deezer/iTunes por título+artista+duración) cuando AcoustID devuelva vacío.

### C2 — Reconocimiento con IA local (YAMNet / TFLite / MediaPipe, género/mood)

**Stack actual (verificado en código):**
- `com.google.mediapipe:tasks-audio:1.5.0` (`AudioClassifier`, `AudioData`, `RunningMode.AUDIO_CLIPS`). minSdk 28 → en API < 28 se degrada a aviso sin tocar clases de MediaPipe (evita `NoClassDefFoundError`).
- `AudioModelDownloader` descarga `yamnet.tflite` oficial (4.126.810 B, SHA-256 `4d8b4a53…84faf`, magia `TFL3`) desde `https://storage.googleapis.com/mediapipe-models/audio_classifier/yamnet/float32/1/yamnet.tflite` (alias `/latest/` y mirror en https://huggingface.co/litert-community/MediaPipe-AudioClassifier-YAMNet). Validación: tamaño + SHA-256 + cabecera `TFL3`. Fuente: https://ai.google.dev/edge/mediapipe/solutions/setup_android
- `AudioTagService.classify(file)`: MediaExtractor + MediaCodec → PCM float mono 16 kHz → ventanas de 15.600 samples (0,975 s) → `AudioClassifier.classify()` → agrupación por `YamnetLabelMap` (género/mood/instrumento/escena) con `MIN_SCORE = 0.15`.
- `YamnetLabelMap` mapea ~80 de las 521 clases AudioSet a cuatro dominios (`genre`, `mood`, `instrument`, `scene`); mood es beta (AudioSet ≠ géneros musicales).
- `DjSessionActivity` consume `GENRE` / `MOOD` de `YamnetLabelMap` para Smart Mixes.

**Problema RFFT2D `IsPowerOfTwo` (caso actual):**
- YAMNet espera entrada fija `[1, 15600]` (0,975 s a 16 kHz). Si se pasa el clip completo (hasta 45 s) como un solo tensor, el grafo STFT de MediaPipe calcula un `fft_length` que no es potencia de dos y `RFFT2D` falla al preparar tensores.
- **Estado actual:** `AudioTagService` ya lo mitiga cortando en ventanas de 15.600 muestras y tomando el score máximo por etiqueta entre ventanas. Eso resuelve el `RFFT2D` en la práctica.
- Fuente del error genérico: https://github.com/tensorflow/tensorflow/issues/84171 ("MFCC … fails with IsPowerOfTwo-RuntimeError inside rfft2d").
- Si aún falla, causas posibles: versión de TFLite/LiteRT con delegado GPU/XNNPACK que rechaza el grafo, modelo corrupto, o buffers mal allineados. Soluciones: usar `.tflite` plano (no `.task`, que da 404 en el bucket de MediaPipe), verificar SHA-256, forzar CPU delegate, o pasar a LiteRT (`com.google.ai.edge.litert:litert`) si se quiere la ruta mantenida por Google (tflite-task-audio 0.4.4 está estancado desde jul-2023).

**Modelos alternativos de género/mood offline:**
| Modelo | Tamaño | Ventaja | Limitación en Android |
|--------|--------|---------|----------------------|
| YAMNet (AudioSet, 521 clases) | ~4 MB | Ligero, log-mel interno, 12 ms en Pixel 6 CPU | Clases de suceso/escena, no géneros puros; mood beta |
| PANNs CNN14 (AudioSet) | 162 MB fp16 | Tagging musical mucho más fino | Requiere GPU/NPU delegate (XNNPACK rechaza fp16), log-mel en host, descarga grande, atribución CC-BY-4.0. Fuente: https://huggingface.co/litert-community/PANNs-CNN14-AudioSet-LiteRT |
| Essentia / essentia-tensorflow | — | Referencia de género/mood (GMT, ISMIR) | Sin wrapper Android maduro; pesado de compilar (C++), no encaja en "no NDK local" |
| MusiCNN | — | Bueno para género musical | Similar, sin distribución Android oficial |
| MERT / CLAP | — | Embeddings musicales, zero-shot, texto-audio | Muy pesados, sin runtime Android ligero validado; más adecuados a servidor/cloud |

**Detección de idioma/voz:** YAMNet tiene clases "speech" / "singing" / "rapping" (dominio `scene`), suficientes para distinguir voz de música. Para transcripción real se necesitaría ASR (NeMo, Whisper distilado) — fuera del alcance local ligero de C2.

### C3 — Reconocimiento del entorno (micrófono / AudioPlaybackCapture)

**Opciones técnicas:**
- **Micrófono (`AudioRecord`, permiso `RECORD_AUDIO`):** graba 10–12 s → WAV temporal → `FpCalc.fpCalc` → AcoustID (reutiliza C1). Requiere permiso en tiempo de ejecución; ruido ambiente degrada la huella; borrar el WAV tras usarlo (privacidad).
- **AudioPlaybackCapture (`AudioPlaybackCaptureConfiguration`, API 29+):** captura lo que reproducen otras apps. Requiere `MediaProjection` + consentimiento del usuario (diálogo del sistema) y que la app origen permita captura (`ALLOW_CAPTURE_BY_ALL`; Spotify y similares la bloquean). Flujo: `MediaProjectionManager` → configuración con `USAGE_MEDIA` → `AudioRecord` con `setAudioPlaybackCaptureConfig` → WAV → C1. Fuente: https://developer.android.com/reference/android/media/AudioPlaybackCaptureConfiguration
- **MVP barato (Plan C de C3):** grabar 10 s del mic y correr YAMNet (C2) → devuelve "música / habla / guitarra / lluvia" con confianza. Cero AcoustID, cero red, cero MediaProjection. Identifica escena, no canción.

**Alternativas comerciales tipo ShazamKit:** ACRCloud y AudD (subida de audio, no huella local). Ninguna es open source con base pública comparable.

**Spec del usuario (23-dic):** identificar la escena sonora y subir/bajar el volumen de reproducción con desvanecimiento (fade); opt-in, default OFF. Esto encaja con C2 (etiquetas de escena) más que con identificación de canción.

### C4 — Deduplicación por huella

**Stack actual (verificado en código):**
- `DuplicateScanRepository.scan()` recorre `SongRepository.songs()`, calcula huella Chromaprint con `FingerprintService` (caché JSON atómico en `filesDir/duplicate_fingerprints.json`), decodifica con `FingerprintDecoder.decode()` (base64 → bits, LSB primero), compara por distancia de Hamming normalizada (`popcount(xor)/totalBits`).
- `DEFAULT_HAMMING_THRESHOLD = 0.30` (configurable). Umbral justificado: 320↔128 kbps difiere <0.20; versiones en vivo 0.25–0.35; temas distintos >0.45.
- Agrupamiento greedy por representante (O(canciones × grupos × bits)), nunca borra ni mueve (Regla 9). Resultado persistido en `duplicate_scan_state.json` (tmp + rename). Cancelable vía `Job` cooperativo.
- `DuplicateScanActivity` lista grupos; acceso desde Home (Herramientas musicales) y menú ⋮.
- `AudioClustersForSongs` reusa vectores deterministas (`AudioCluster`) con 6 señales (bpm, energía, loudness, tonalidad, género-mood, duración) — complemento no acústico al dedup por huella.

**Conexión con C1:** reusa la misma huella fpcalc, por lo que el dedup se beneficia de cualquier mejora en C1 (mejor fpcalc, fallback AudD, etc.).

### C5 — Archivos sin metadata

**Stack actual (verificado en código):**
- `AudioIdentifyActivity`: selección SAF (`OpenDocument`, `audio/*`), copia a cache, `identifyRepository.identify(file)`, renderiza resultado o error "Sin coincidencias en AcoustID", botón para abrir `SongTagEditorActivity`, preview de 30 s (Deezer/iTunes), escaneo de metadatos incompletos (`isMissingMetadata`: título/artista/álbum vacíos o "unknown"), límite 100 canciones, cancelable.
- No modifica etiquetas automáticamente; toda coincidencia se revisa en el editor.
- `CoverArtService.searchTrackCandidates` + `PreviewPicker` proveen candidatos y previews para confirmar matches.

**Brecha (C5):** cuando AcoustID devuelve 0 matches, el flujo termina en "sin coincidencias" sin alternativa automática. Falta: reintento con búsqueda textual (título+artista+duración contra MusicBrainz/Deezer/iTunes), cola de "sin identificar" con reintento, e integración con C2 (género/mood local) como propuesta cuando no hay match online.

### C6 — Detección de artista erróneo

**Stack actual (verificado en código):**
- `hasHighConfidenceArtistMismatch(currentTitle, currentArtist, identified)`: requiere `identified.score >= 85`, título igual (normalizado NFD, sin diacríticos, lowercase), artista distinto y no contenido en los créditos del artista actual (separadores `, ; & feat ft with and`). Devuelve booleano.
- `ArtistMismatchScanRepository.scan()`: identifica hasta 500 canciones (excluye baúl vía `VaultCryptoStore.isVaultFile`), llama a `IdentifyRepository.identify` una a una, tolera fallos por pista.
- `ArtistMismatchBatch.collect()`: 100 % puro/determinista, orden score desc + songId asc, filtra canciones sin título/artista.
- `ArtistMismatchActivity`: revisión en lote con Aplicar (escribe tag vía `TagWriter.writeTagFields(FieldKey.ARTIST)`, nunca automático) / Descartar (solo memoria); registra `AppActivityKind.ARTIST_MISMATCH_SUGGESTED`. 47 conflictos encontrados en Music2.

**Brecha (C6):** la detección depende 100 % de AcoustID; si AcoustID no matchea (caso 0/47), C6 no detecta nada. Complementar con heurística local (título igual + artista muy distinto en la propia biblioteca) y con C2 (si el audio suena a otro artista según YAMNet, aunque débil).

---

## 3. Tabla de hallazgos (resumen)

| ID | Hallazgo principal | Fuente verificable | Estado en app | Riesgo |
|----|-------------------|-------------------|---------------|--------|
| C1 | fpcalc-android (Chromaprint 1.4.3) + AcoustID v2; user key obligatoria desde 1-ene-2027 | https://github.com/QuickLyric/fpcalc-android , https://acoustid.org/webservice | Implementado, sin validación real en dispositivo | 0 matches por cobertura; error 21 si falta user key en 2027 |
| C1 | AcoustID ≤3 req/s, 429 con backoff; POST+gzip para huellas largas | https://acoustid.org/faq | `HttpRateLimiter.ACOUSTID = 500 ms` + reintentos | Rate limiting en escaneos masivos (C5/C6) |
| C1 | Alternativas: AudD (160 M tracks, token de usuario), ACRCloud (HMAC), Dejavu/Panako/Olaf (sin base musical pública ni wrapper Android) | https://audd.io/pricing , https://www.acrcloud.com/music-recognition | No integradas | Dependencia de red y clave de terceros para Plan B |
| C2 | MediaPipe tasks-audio 1.5.0 + YAMNet 4.13 MB; minSdk 28 vs APK minSdk 24 | https://ai.google.dev/edge/mediapipe/solutions/setup_android | Implementado, modelo descargable | No corre en Android <9; degrada con aviso |
| C2 | RFFT2D IsPowerOfTwo si se pasa clip entero; mitigado por ventanas de 15.600 samples | https://github.com/tensorflow/tensorflow/issues/84171 | Mitigado en `AudioTagService` | Regresión si se cambia la ventana o el delegado TFLite |
| C2 | PANNs CNN14 162 MB fp16 (tagging musical fino) requiere GPU/NPU; XNNPACK rechaza fp16 | https://huggingface.co/litert-community/PANNs-CNN14-AudioSet-LiteRT | No integrada | Módulo opt-in solo, descarga grande |
| C2 | Mood = beta (AudioSet ≠ géneros musicales) | `YamnetLabelMap` | Implementado | Expectativa falsa de "emoción real" |
| C3 | Mic → fpcalc → AcoustID reutiliza C1; AudioPlaybackCapture API 29+ + MediaProjection (apps de streaming bloquean captura) | https://developer.android.com/reference/android/media/AudioPlaybackCaptureConfiguration | Pendiente (spec 23-dic) | UX del diálogo, apps que bloquean, permiso RECORD_AUDIO |
| C4 | Dedup por Hamming umbral 0.30, caché JSON atómico, cancelable, nunca borra | `DuplicateScanRepository` | Implementado | Umbral fijo puede perder versiones en vivo o generar falsos positivos |
| C5 | Flujo "sin match" termina sin alternativa automática | `AudioIdentifyActivity` | Parcial | Archivos sin metadata quedan sin resolver |
| C6 | Detección 100 % dependiente de AcoustID (score ≥85 + título igual) | `ArtistMismatchScanRepository` / `ArtistMismatchBatch` | Implementado por lote | Si AcoustID no matchea (0/47), C6 no detecta |
| DJ-META-AI | No existe NVIDIA NIM dedicado a metadata musical; propuesta realista: LLM vía NIM como normalizador de metadata (solo tags locales, nunca audio/rutas/letras), key de usuario en Keystore, opt-in por uso | build.nvidia.com (catálogo NIM) | Pendiente | Privacidad/costo si se usa cloud; requiere confirmación explícita |

---

## 4. Cómo lo hacen apps populares y patrones de UX

- **Shazam / Apple Music (ShazamKit):** botón grande centralizado, onda visual mientras escucha, resultado con portada + letra, opción "Añadir a biblioteca". ShazamKit es exclusivo de Apple; en Android el equivalente es huella local + AcoustID/subida a servicio (AudD/ACRCloud).
- **SoundHound:** identificación por audio y por tarareo ("hump"), resultado con artista/álbum y enlace a streaming.
- **Musixmatch:** identificación enfocada a letra; sincroniza con Spotify/Apple Music para mostrar letra en tiempo real.
- **Pano Scrobbler:** pasivo, consume broadcasts `com.android.music.*` y scrobbela a Last.fm/Libre.fm; sin identificación propia.
- **Muzak / SongRec / Audile / Metro:** identificadores ligeros; SongRec es open source (macOS/Linux, usa AcoustID) y demuestra el patrón "huella local + AcoustID" sin subir audio.
- **Patrón común:** permiso de micrófono opt-in, indicador visual de escucha, resultado con score/confianza, botón de "previsualizar" (30 s, Deezer/iTunes), opción de editar/guardar tags, y búsqueda textual de metadatos/previews como ruta separada, no como fallback de C1.

**UX recomendada para RetroMusicPlayer:** mantener el botón "Identificar" grande, mostrar confianza (score de AcoustID + fuentes de la grabación), previsualizar antes de guardar, nunca escribir tags automáticamente (Regla del inventario), y ofrecer "Buscar por texto" cuando la huella devuelva 0 matches.

---

## 5. Mejoras propuestas e integración con el código existente

### C1 — Huella acústica
1. **Distinguir error de "sin match" de error de auth:** en `IdentifyRepository`, inspeccionar `response.error.code` (21 = `user_key_required`) y mostrar mensaje específico ("Configurá tu user key de AcoustID") vs. "Sin coincidencias".
2. **Fallback a búsqueda textual** cuando AcoustID devuelva 0 resultados: MusicBrainz `ws/2/recording/?query=artist:X AND track:Y`, Deezer `api.deezer.com/search`, iTunes `itunes.apple.com/search` (ya están en `CoverArtService`; reutilizar endpoints y `HttpRateLimiter`).
3. **Fallback a AudD** como Plan B opt-in (token de usuario guardado en `IdentifyKeyProvider`/`EncryptedSharedPreferences`), útil cuando fpcalc no carga en cierta ABI o AcoustID carece del tema.
4. **Caché persistente (Room)** de `acoustid/mbid/isrc` por `path:lastModified` para no repetir lookups (mencionado en `IMPLEMENTATION_MAP.md` como pendiente; hoy solo hay `LruCache(32)` en memoria).
5. **Validar en dispositivo real** (Poco X4 Pro, SD695, arm64-v8a) que el `.so` de fpcalc carga; registrar ABI y versión de Chromaprint en los diagnósticos.
6. **Cola + reintentos con backoff** para escaneos masivos (C5/C6) respetando 3 req/s (ya existe `HttpRateLimiter`, pero `ArtistMismatchScanRepository` identifica secuencialmente sin pausa explícita entre canciones além del limitador global).

### C2 — IA local (YAMNet/MediaPipe)
1. **Mantener ventanas de 15.600 samples** para evitar `RFFT2D`; documentar por qué no se pasa el clip completo.
2. **Añadir fallback CPU delegate y verificación de SHA-256** ya presente en `AudioModelDownloader`; si falla la inferencia, ofrecer "Volver a descargar modelo" en vez de solo error.
3. **Considerar PANNs CNN14 como módulo opt-in premium** (tagging musical fino) solo en dispositivos con GPU/NPU usable; medir en Poco X4 Pro (Adreno 610) antes de activar por defecto.
4. **Etiquetar mood como beta** en la UI y no usarlo como señal exclusiva en Smart Mixes sin confirmación del usuario.
5. **Exponer género/mood detectados como sugerencia** (no como verdad) en el editor de tags, con botón "Aplicar género sugerido" (ya parcialmente presente).

### C3 — Entorno
1. **Implementar el MVP barato (Plan C):** botón "¿Qué suena?" graba 10 s del mic (`RECORD_AUDIO`, opt-in), corre YAMNet → escena sonora, con desvanecimiento (fade) del volumen de reproducción según spec 23-dic. Default OFF.
2. **AudioPlaybackCapture (Plan B)** como opción posterior para capturar playback de otras apps, con diálogo de `MediaProjection` y mensaje claro cuando la app de origen bloquea la captura (Spotify, etc.).
3. **Nunca identificar canción desde el mic como paso obligatorio:** ofrecerlo como alternativa a la huella de archivo propio (más limpio, sin permisos).

### C4 — Dedup
1. **Umbral configurable por el usuario** (ya lo es) con presets: estricto (0.20), estándar (0.30), permisivo (0.40–0.50 para versiones en vivo).
2. **Acción sobre grupos:** marcar, mover a carpeta, o solo informe (Regla 9: nunca borrar automáticamente). Integrar con renombrado de archivos y editor de tags tras la identificación.
3. **Combinar con `AudioCluster`** (señales no acústicas) para reducir falsos positivos: solo considerar duplicado si Hamming ≤ umbral AND duración similar AND título base similar.

### C5 — Archivos sin metadata
1. **Pantalla/cola de "sin identificar":** listar canciones con metadatos incompletos, permitir reintento individual y en lote.
2. **Reintento con búsqueda textual** (título+artista+duración) cuando AcoustID devuelva 0; usar `CoverArtService.searchTrackCandidates` (iTunes/Deezer) + MusicBrainz como fuentes, con scoring por duración (±3 s).
3. **Usar C2 (YAMNet) como propuesta de género** cuando no haya match online, para que el editor ya tenga género sugerido.

### C6 — Artista erróneo
1. **Complementar la detección AcoustID con heurística local:** título igual en la biblioteca + artista distinto → candidato a revisión aunque AcoustID no matchee.
2. **Detectar artista erróneo por huella:** si dos archivos tienen huella similar (C4) pero artista distinto, marcarlos como posible artista erróneo.
3. **Persistir "Descartar"** (hoy solo en memoria) para no volver a mostrar el mismo falso positivo.
4. **Integrar con el editor de tags** para aplicar la sugerencia con preview/diff/undo (patrón A4).

### DJ-META-AI (proveedor alternativo NVIDIA NIM u otro)
- **Hallazgo clave:** no existe un NVIDIA NIM dedicado a identificación/metadata musical en el catálogo de build.nvidia.com (los NIM son principalmente LLMs, NeMo ASR/TTS, visión). **No inventar un endpoint que no existe.**
- **Propuesta realista:** usar un LLM de propósito general vía NIM (ej. Llama/Nemotron) como **normalizador/propositor de metadata**, alimentado solo con tags locales (título, artista, álbum, año, género ya detectados) — nunca audio, rutas ni letras. El usuario aporta su propia API key de NVIDIA, guardada en Android Keystore/EncryptedSharedPreferences, con confirmación explícita por uso y opt-in. `HttpRateLimiter.NVIDIA_AI = 1100 ms` ya está definido.
- **Alternativa gratuita sin clave:** seguir con MusicBrainz + Deezer + iTunes (sin key) como fuentes primarias, y NIM solo como "segunda opinión" opt-in para casos difíciles.

---

## 6. Conexiones con otras funciones

| Conexión | Descripción |
|----------|-------------|
| Editor de tags + portada | Tras identificar (C1/C5), abrir `SongTagEditorActivity` con título/artista/álbum/año/género rellenados y portada de Cover Art Archive (CAA por MBID → Deezer → iTunes) ya en `CoverArtService`. |
| Dedup + renombrado | Los grupos de C4 pueden renombrarse/agruparse tras la identificación; integrar con `TagWriter` (jaudiotagger) y `MediaScannerConnection.scanFile`. |
| Importación desde YouTube (B6) | `NewPipeExtractor` ya está en el proyecto; al importar audio de YouTube, pasar por C1 (huella) y C5 (metadatos incompletos) para auto-taggear. |
| YAMNet/LLM para Smart Mixes | El género/mood de C2 alimenta `DjSessionActivity` y Smart Mixes (DJ-B2); el LLM local (Pack DJ-LLM) puede justificar la mezcla, no sustituir al clasificador. |
| Detección de artista erróneo + huella | C6 usa huella de C1; si dos archivos tienen huella similar y artista distinto (C4), proponen revisión de artista (C6). |
| Scrobbling (E2/E3) | Los MBIDs de AcoustID permiten scrobbleo preciso a ListenBrainz/Last.fm; no usar Last.fm para metadatos (solo scrobble gratis). |
| Baúl privado (F2/F3) | `ArtistMismatchScanRepository` excluye el baúl; cualquier identificación de archivos del baúl debe respetar la privacidad (no enviar huellas de archivos vault a la red sin consentimiento). |

---

## 7. Riesgos principales

1. **Cobertura de AcoustID:** música underground, local, en vivo o remix devuelve 0 matches; no es fallo de las claves.
2. **User key de AcoustID obligatoria desde 1-ene-2027:** sin onboarding de key, todo C1/C5/C6 se rompe con error 21.
3. **Rate limit 3 req/s de AcoustID:** escaneos masivos de C5/C6 necesitan cola + caché + backoff (ya existe `HttpRateLimiter`, verificar uso).
4. **fpcalc-android antigua (Chromaprint 1.4.3 / FFmpeg 3.3.6):** poca mantención; `.so` podría no cargar en futuras ABI/Android; necesitaría fallback (AudD o búsqueda textual).
5. **MediaPipe minSdk 28 vs APK minSdk 24:** C2 no disponible en Android <9; degradar con aviso, sin subir minSdk (Regla 7).
6. **RFFT2D IsPowerOfTwo:** mitigado por ventanas de 15.600; regresión si se modifica la ventana o el delegado TFLite/LiteRT.
7. **PANNs CNN14 162 MB fp16:** solo opt-in con GPU/NPU; no para el pack por defecto.
8. **Privacidad en C3:** permiso `RECORD_AUDIO` y diálogo `MediaProjection` pueden asustar; WAV temporal debe borrarse; default OFF.
9. **NVIDIA NIM:** no hay endpoint dedicado de metadata musical; usar solo como normalizador opt-in con key de usuario, nunca audio ni rutas.
10. **Regla 9 (nunca borrar/mover archivos) y Regla 8 (privacidad del baúl):** C4 y C6 solo informan; C6 excluye el baúl.

---

## 8. Top 10 recomendaciones priorizadas

| Prioridad | ID | Recomendación | Qué resuelve | Esfuerzo |
|-----------|-----|---------------|--------------|----------|
| 1 | C1 | Distinguir error 21 (`user_key_required`) de "sin coincidencias" en `IdentifyRepository`, con mensaje de onboarding de la user key de AcoustID. | Evita que C1/C5/C6 se rompan silenciosamente en 2027. | Bajo |
| 2 | C1/C5/C6 | Añadir fallback a búsqueda textual (MusicBrainz/Deezer/iTunes por título+artista+duración) cuando AcoustID devuelva 0 matches. | Resuelve archivos sin metadata incluso sin huella en la base. | Medio |
| 3 | C4 | Exponer presets de umbral Hamming (estricto/estándar/permisivo) y acciones sobre grupos (informe, renombrado, editor de tags), respetando Regla 9. | Dedup más usable y menos falsos positivos/negativos. | Medio |
| 4 | C2 | Mantener ventanas de 15.600 samples y añadir acción "Volver a descargar modelo" si falla la inferencia; validar SHA-256 ya presente. | Evita regresiones del `RFFT2D` y fallos silenciosos de YAMNet. | Bajo |
| 5 | C3 | Implementar MVP "¿Qué suena?" (mic 10 s → YAMNet escena → fade de volumen), opt-in, default OFF, borrando el WAV temporal. | Reconoce el entorno sin depender de AcoustID ni MediaProjection. | Medio |
| 6 | C1 | Caché persistente (Room) de `acoustid/mbid/isrc` por `path:lastModified` para no repetir lookups. | Ahorra cupo de AcoustID en escaneos masivos (C5/C6). | Medio |
| 7 | C6 | Complementar la detección AcoustID con heurística local (título igual + artista distinto; huella similar + artista distinto) y persistir descartes. | Detecta artista erróneo aunque AcoustID no matchee. | Medio |
| 8 | C5 | Pantalla/cola de "sin identificar" con reintento individual y en lote, usando búsqueda textual + género sugerido de C2. | Da continuidad al flujo de archivos sin metadata. | Medio |
| 9 | DJ-META-AI | Usar NVIDIA NIM solo como normalizador de metadata opt-in con key de usuario en Keystore, nunca audio/rutas/letras; no inventar endpoint inexistente. | Metadato alternativo sin comprometer privacidad ni afirmar capacidades que no existen. | Medio/Alto |
| 10 | C1 | Validar en dispositivo real (Poco X4 Pro) la carga del `.so` de fpcalc y registrar ABI/versión en diagnósticos; preparar fallback a AudD si falla. | Confirma que C1 funciona en el hardware objetivo. | Bajo/Medio |

---

## 9. Enlaces verificables (referencia)

- fpcalc-android: https://github.com/QuickLyric/fpcalc-android
- Chromaprint: https://github.com/acoustid/chromaprint ; https://acoustid.org/chromaprint
- AcoustID Web Service: https://acoustid.org/webservice ; https://acoustid.org/faq
- User key obligatoria 2027: https://blog.acoustid.org/posts/2026-11-19-user-api-keys-required-for-lookups/ ; https://github.com/beetbox/beets/issues/7196 ; https://github.com/acoustid/acoustid-server/issues/297
- MediaPipe Tasks Audio: https://ai.google.dev/edge/mediapipe/solutions/setup_android ; https://huggingface.co/litert-community/MediaPipe-AudioClassifier-YAMNet ; https://storage.googleapis.com/mediapipe-models/audio_classifier/yamnet/float32/latest/yamnet.tflite
- RFFT2D issue: https://github.com/tensorflow/tensorflow/issues/84171
- PANNs CNN14 LiteRT: https://huggingface.co/litert-community/PANNs-CNN14-AudioSet-LiteRT
- AudD: https://audd.io/pricing ; https://docs.audd.io/
- ACRCloud: https://www.acrcloud.com/music-recognition
- MusicBrainz API: https://musicbrainz.org/doc/MusicBrainz_API ; https://musicbrainz.org/doc/MusicBrainz_API/Rate_Limiting
- Cover Art Archive: https://coverartarchive.org ; https://musicbrainz.org/doc/Cover_Art_Archive/API
- Deezer API: https://api.deezer.com/search ; https://developers.deezer.com/api
- iTunes Search: https://itunes.apple.com/search
- ListenBrainz: https://listenbrainz.org/ ; https://listenbrainz.readthedocs.io/en/latest/users/api/
- AudioPlaybackCapture: https://developer.android.com/reference/android/media/AudioPlaybackCaptureConfiguration
- Dejavu: https://github.com/worldveil/dejavu ; Panako: https://github.com/JorenSix/Panako ; Olaf: https://github.com/JorenSix/Olaf ; POLARIS: https://github.com/JihengLi/POLARIS ; EchoBench: https://github.com/CommonCapital/EchoBench
- Pano Scrobbler (referencia GPL): https://github.com/kawaiiDango/pano-scrobbler
- build.nvidia.com (catálogo NIM, para verificar endpoints de audio/IA): https://build.nvidia.com

---

## 10. Próximos pasos

1. Confirmar con el equipo si se quiere priorizar el fallback de búsqueda textual (recomendación 2) antes de integrar AudD como Plan B de pago.
2. Validar en el Poco X4 Pro la carga del `.so` de fpcalc y el comportamiento de AcoustID con la user key (simular error 21).
3. Decidir si C3 (entorno) avanza con el MVP de micrófono + YAMNet o se posterga, según la spec del usuario de 23-dic.
4. Alinear los IDs C1–C6 y DJ-META-AI con `FEATURE_INVENTORY.md` y `docs/IMPLEMENTATION_MAP.md` antes de implementar.

Este documento es solo un informe de investigación; no se modificó código de la aplicación.
