# Inventario ampliado e investigación del usuario — integración y verificación

**Fecha:** 26 de diciembre de 2026 · **Fuente:** investigación propia del usuario (“RetroMusicPlayer — Inventario ampliado e investigación”, 26-dic-2026) · **Repo:** `/public/projects/RetroMusicPlayer` · **Documentos relacionados:** `FEATURE_INVENTORY.md`, `docs/IMPLEMENTATION_MAP.md`, `docs/research/01-tags-letras.md` … `07-repos-github.md` y **`09-matriz-interconexiones.md`** (matriz de alianzas A–K + DJ-IA del usuario, verificada contra el código).

> **Qué es este documento:** consolida la investigación del usuario, conserva sus IDs (`N1`–`N14` y ampliaciones de los existentes), verifica las herramientas nuevas contra GitHub/web el 26-dic-2026 y las cruza con lo que ya existe en el código y en los informes 01–07. Donde hay conflicto de numeración o de decisión, se deja explícito para resolverlo antes de implementar.

---

## 0. Alcance y límites de la fuente original

- El texto del usuario se corta en **DJ-B5**: faltan DJ-B6 y siguientes y el PoC de YouTube. En el repo **sí existen** DJ-B6 (planificador por momento del día), DJ-B7 (bajo consumo de RAM), DJ-C1/C2, DJ-D1–D4, DJ-V-A–E + STT, DJ-PACK, DJ-LLM-A/B/C y DJ-META-AI; se conservan y se complementan con lo nuevo.
- La investigación original es de búsqueda web y lectura de extractos, **sin auditar código**; ✔ = encontrado hoy, ○ = conocimiento previo sin verificar. En este documento se agrega una columna de verificación propia (API de GitHub / web) para las herramientas nuevas.
- **La letra J está duplicada** en el inventario original (J = Wrapped/baúl, J = DJ IA). Convención: llamar siempre **DJ-*** a la segunda; `J1`–`J8` quedan solo para las filas de stats/baúl.

---

## 1. Verificación de las herramientas nuevas mencionadas en la investigación

Consultado el 26-dic-2026 vía API de GitHub (`/search/repositories` y README) y búsqueda web:

| Herramienta mencionada | Estado | Datos verificados | Veredicto |
|---|---|---|---|
| **Kyant0/taglib** | ✔ existe | 53★ · C++ · Apache-2.0 · último push 2026-04-15 · librería Android en Maven Central `io.github.kyant0:taglib`; lee/escribe tags y portadas múltiples | Buen candidato para A4/A8; Apache-2.0 compatible. Es C++/JNI, no Kotlin puro. |
| **KTagLib** (`timusus/KTagLib`) | ✔ existe | 15★ · Kotlin · Apache-2.0 · 2026-10-04 · Maven Central `com.simplecityapps:ktaglib:3.0.0`; trabaja con **file descriptors** (ideal SAF) | Muy buen candidato para A8 y edición por SAF. |
| **TubeSaver-Android** | ❌ no encontrado | No aparece ningún repo Android con ese nombre en la búsqueda del 26-dic (solo `subhdotsol/TubeSaver` terminal Rust y homónimos menores) | No usar como referencia hasta tener URL exacta. |
| **RahiTunes** | ⚠️ existe con reservas | `devrahulin/RahiTunes` · 3★ · sin licencia declarada · 2026-12-24 · README: app de streaming con sync Google/YouTube Music, descargas y letras; **el README no describe el AutoMix ni dos ExoPlayer** | Sin licencia → solo ideas. La afirmación de AutoMix con dos ExoPlayer hay que confirmarla en el APK/notas antes de citarla. |
| **Cella** | ✔ existe | `congnghetinhtu/Cella` · 0★ · Swift · MIT · 2026-12-06 · player macOS con análisis on-device, orden por compatibilidad, fundidos vocal-aware y formato de letras **CLARC** | Referencia de algoritmo (MIT), no código Android. |
| **Suzu** | ✔ existe | `Alexc09/suzu` · 1★ · Dart (Flutter) · GPL-3.0 · 2026-12-22 · usa modelos Essentia (27 MB, 12 modelos), Whisper (60 MB) para idioma y embeddings Discogs-EffNet (18 MB) con similitud coseno; “más como esta”; evita artista/álbum repetido | Mejor referencia conceptual para DJ-B2/B3/B4; proyecto muy nuevo (1★), modelos Essentia **no comerciales**. |
| **libKeyFinder** | ✔ existe | `mixxxdj/libkeyfinder` · 186★ · C++ · GPL-3.0 · 2024-11-25 (fork `ibsh/libKeyFinder` 279★) | Referencia de tonalidad (DJ-A2); GPL-3.0 compatible. |
| **libebur128** | ✔ existe | `jiixyj/libebur128` · 508★ · C++ · MIT · 2026-11-20 | Candidato para loudness R128 (N6/DJ-A2). |
| **AutoEq** | ✔ existe | `jaakkopasanen/AutoEq` · 16.620★ · Python/MIT · 2026-12-23 | Solo si se reactiva G5 (perfiles de auriculares); los datos son perfiles de respuesta en frecuencia. |
| **NomaTune** | ✔ existe | `Shahdullah/NomaTune` · 108★ · Kotlin · GPL-3.0 · 2026-12-25 | Referencia de UI Material 3 Expressive. |
| **Koda** | ✔ existe | `Ivorisnoob/Koda` · 408★ · Kotlin · GPL-3.0 · 2026-12-26 | Referencia de UI Expressive + resumen anual. |
| **Jetcaster** | ✔ existe | Muestra oficial en `android/compose-samples` (22.240★, Apache-2.0); migración KMP `kotlin-hands-on/jetcaster-kmp-migration` (26★) | Es Compose: solo ideas visuales para Views/XML. |
| **LiteRT-LM** | ✔ confirmado | Búsqueda web 26-dic: MediaPipe LLM Inference API está en modo mantenimiento y **Android/iOS deprecados**; Google recomienda migrar a **LiteRT-LM** (`com.google.ai.edge.litertlm:litertlm-android`, versión citada 0.19.1 en fuente de terceros) | Confirma la decisión 1: abstraer `LlmEngine` y mantener llama.cpp para GGUF. |
| **Qwen3.5 0.8B / 2B** | ✔ confirmado | Búsqueda web: familia Qwen3.5 (0.8B, 2B, 4B, 9B), **Apache-2.0**, multimodal (VL), hay GGUF de terceros (unsloth, etc.) | Verificar en dispositivo que `llama-android 0.1.1` cargue la arquitectura híbrida y medir RAM/velocidad reales antes de cambiar el pack. |
| **Essentia (modelos)** | ✔ confirmado por el usuario | Código AGPL-3.0; modelos CC BY-NC-SA (no comercial, atribución) | No usar si el fork vende algo o se distribuye comercialmente; solo ideas o uso personal. |
| **yt-dlp: entorno JS / PoToken** | ⚠️ plausible, a verificar | El texto del usuario lo reporta como visto hoy: yt-dlp necesita entorno JavaScript (sin él, 403) y algunos videos exigen PoToken que la librería no genera | Anotado como riesgo de N4/Y1; verificar al implementar la descarga real. |

---

## 2. Decisiones que afectan a todo (con verificación)

### 2.1 Runtime del LLM
- La API **MediaPipe LLM Inference** está en retirada a favor de **LiteRT-LM** ✔. **LiteRT-LM** acepta `.litertlm`; **llama.cpp** acepta GGUF y cubre más modelos ✔.
- Como Retro ya usa GGUF (`dev.ffmpegkit-maintained:llama-android:0.1.1` en `app/build.gradle.kts`, con `dev.ffmpegkit.llama.*` dentro de `LlmDjAdapter`), **seguir con llama.cpp es razonable**.
- **Acción de diseño:** definir una interfaz `LlmEngine` (init/cargar/completeRaw/release/estado) y hacer que `LlmDjAdapter` dependa de ella, no de las clases de `llama-android`. Así se puede migrar a Llamatik, LiteRT-LM u otro binding sin tocar DJ-LLM/B5.
- Esto **no afecta a YAMNet** (C2/DJ-C1): usa `tasks-audio` de MediaPipe, otra API.

### 2.2 Modelo
- **Qwen2.5-1.5B tiene sucesores: Qwen3.5 0.8B y 2B, Apache-2.0** ✔; en Q4_K_M rondan **505 MB y 1,2 GB** (medidos en un fine-tune derivado, según el usuario → verificar tamaño oficial del GGUF).
- Usan **arquitectura híbrida**: hay que comprobar que el binding (`llama-android 0.1.1`) la cargue; probablemente requiera actualizar el binding o esperar a que lo soporte.
- **Decisión práctica:** no reemplazar el pack actual de golpe. Mantener Qwen2.5-1.5B/0.5B como estables, agregar los Qwen3.5 como **pack candidato** con rollback (DJ-PACK ya contempla versión anterior), y medir en el Poco (RAM libre ≥ umbral, tokens/s, JSON válido). Qwen3.5 es multimodal (VL): para texto/traducción no hace falta el tower de visión; verificar si el GGUF text-only reduce tamaño.

### 2.3 Licencias
- RetroMusicPlayer es **GPL-3.0** ✔; **NewPipeExtractor** y **youtubedl-android** son **GPL** ✔ (compatibles).
- **Essentia** es **AGPL-3.0** y sus modelos **CC BY-NC-SA** ✔: solo uso no comercial, con atribución. Si el fork vende algo o se distribuye comercialmente, **no usarlos** (ni código ni modelos).
- Regla operativa ya usada en `07-repos-github.md`: AGPL y “sin licencia” = solo ideas; MIT/Apache/ISC/BSD/WTFPL/GPL-3.0 = reutilizables; GPL-2.0-only = solo ideas; LGPL = como librería.
- **Nuevos candidatos verificados y compatibles:** Kyant0/taglib (Apache-2.0), KTagLib (Apache-2.0), libKeyFinder (GPL-3.0), libebur128 (MIT), AutoEq (MIT), Cella (MIT, solo algoritmo).

### 2.4 YouTube
- Descargar contradice los términos de YouTube, impide publicar en Play Store y se rompe a menudo.
- **Decisión:** aislar la descarga en un **módulo o flavor opcional** (p. ej. flavor `foss` sin descarga y `full` con ella, o un módulo Gradle separado que no se incluya en la compilación de tienda). El PoC actual (Y1) queda detrás de preferencia y sin binarios reales.
- Riesgos técnicos reportados: yt-dlp ahora necesita entorno JavaScript (sin él, errores 403); algunos videos exigen **PoToken** que la librería no genera. Esto refuerza N4 (mantenimiento/actualización de extractor y mensajes de error claros).

---

## 3. Inventario ampliado por área (integrado)

### 3.1 A — Biblioteca y metadatos

| ID | Ampliación | Estado actual en el repo (según `FEATURE_INVENTORY.md`) · cruce |
|---|---|---|
| A1 | Reglas editables; `feat.`, remix/live, preview; undo | `TitleCleaner` en lote con preview + undo ✅. Faltan reglas configurables y limpieza de marcadores `feat.`/preview/YouTube (ver top 10 de `01-tags-letras.md`). |
| A2, C6 | Señales: huella, carpeta, hermanos de álbum, puntuación de confianza; guardar rechazos | Revisión en lote implementada con AcoustID + título (score ≥85%) y Aplicar/Descartar; **“Descartar” no persiste en v1** → implementar persistencia de rechazos (evita volver a preguntar). Sumar señales de álbum/carpeta como confianza. |
| A3 | Elegir edición (release); año original vs reedición | Edición manual + año desde MusicBrainz + 654 metadatos aplicados. Falta selector de release/edición. |
| A4 | Lote, diff, ReplayGain, BPM, key, comentario, campos propios | Batch + preview + undo + ReplayGain (individual) + BPM/comment/CUSTOM1–5. **Key (tonalidad) y ReplayGain en lote** pendientes; evaluar Kyant0/taglib o KTagLib si jaudiotagger falla. |
| A5 | Fuentes por prioridad, resolución mínima, elección manual | `CoverArtService.fetchBestCover` (CAA `front-500` → Deezer `cover_xl` → iTunes 1000) ✅. Añadir resolución mínima configurable y elección entre candidatas. |
| A6 | Fondos y logos por MBID, caché, créditos | Fanart.tv/TheAudioDB cableados (requieren MBID y clave); verificar créditos y caché. |
| A7 | Diario de cambios por archivo, restaurar por lote | Undo por archivo en lote/editor + `TagBackupRepository` externo (JSON por SAF, preview, undo). **Prioridad: A7 antes de ampliar escrituras automáticas** (coincide con la investigación). |
| A8 | MediaStore y SAF, copia temporal, verificación posterior | `writeTagsToFilesR` + cache privado + copia confirmada; **pendiente validar SAF/DocumentFile en dispositivo**. KTagLib (file descriptors) es el candidato natural para SAF. |
| A9 | Comparar antes de aceptar match | `PreviewPlayer` + `PreviewPicker` ✅ (30 s Deezer/iTunes, sin interrumpir). |
| C4 | Comparar calidad, bitrate y tags; nunca borrar solo | Escáner de duplicados por Hamming (umbral 0.30) + clusters de audio (DJ-C2); nunca borra. Ampliar comparación con bitrate/calidad/tags. |
| C5 | Bandeja de pendientes y cola por lotes | `AudioIdentifyActivity` con selección, escaneo de metadatos incompletos y apertura del editor. Falta bandeja persistente de pendientes y reintentos. |
| H1, H2 | Álbum físico y ediciones | **Siguen excluidos** (decisión del usuario 23-dic). |
| H3 | Patrones guardados, undo, `.lrc` acompañante | Renombrado con preview, colisiones, MediaStore y baúl excluido; `renameLastPattern` en cápsula. Faltan patrones favoritos, undo y mover `.lrc` acompañante. |
| **N1** | **Salud de la biblioteca**: sin portada, sin año, sin letra, artistas casi iguales | **Cubierto en parte por D5b y DJ-D2** (`LibraryHealthScanner` + `LibraryHealthPriority` + ejemplos). Agregar “artistas casi iguales” (fuzzy) y enlazarlo como vista única para no duplicar. |

**Herramientas del área:** Kyant0/taglib ✔, KTagLib ✔, jaudiotagger (base actual, LGPL) ✔, MusicBrainz/CAA/AcoustID/Fanart.tv/TheAudioDB/Deezer/iTunes (revisar límites y términos de cada API; Fanart.tv/TheAudioDB piden clave — ver `01-tags-letras.md`).
**Mejoras:** Picard y beets puntúan candidatos y piden confirmación ante dudas → aplicarlo a A2/C6 (lote solo con confianza alta). Para C6 comparar artista escrito + AcoustID + artistas de otras pistas del álbum. A7 antes de más escrituras automáticas.

### 3.2 Adquisición desde YouTube (nuevo · bloque Y)

| ID | Función | Estado |
|---|---|---|
| **N2** | Descarga de audio: pegar/compartir enlace, formato, cola, progreso, reintentos | 🚧 Parcial: `YouTubeSearch` (NewPipe) + `YouTubeDownloadService` + post-procesado; **faltan binarios yt-dlp/ffmpeg reales** y cola con reintentos. |
| **N3** | Importación asistida: editor precargado, match, portada, letra, duplicados, destino | 🚧 Parcial: `YouTubePostProcessor` ya agrega metadatos + portada + letra (LRCLIB); falta hoja única de importación con pasos saltables, chequeo de duplicados y elección de destino. |
| **N4** | Mantenimiento del extractor: actualizar versión, mensajes de error claros | 💡 Idea. Aislar en módulo/flavor; mostrar estado del extractor y errores 403/PoToken. |
| Y1 (existente) | PoC opt-in de búsqueda/descarga | ✅ código con búsqueda real; descarga real bloqueada por binarios ausentes. |

**Herramientas:** NewPipeExtractor ✔ (ya usado), youtubedl-android ✔, Seal ✔ (referencia), TubeSaver-Android ❌ no encontrado. **Riesgos:** ToS de YouTube, Play Store, 403 sin JS runtime, PoToken. **Decisión:** módulo/flavor opcional; N2–N4 no deben frenar el resto.

### 3.3 C — Identificación de audio

| ID | Ampliación | Estado actual · cruce |
|---|---|---|
| C1 | Cola en segundo plano, caché, reintentos | Huella global con diagnóstico; 0/47 en prueba real con claves OK (problema de cobertura) + fpcalc por ABI. Añadir cola/backoff. |
| C2 | Género, mood, voz/instrumental, confianza | YAMNet por ventanas de 15.600 muestras ✅; falta capturar confianza y “voz/instrumental”. PANNs (MIT) y MERT/CLAP como alternativas con más RAM. |
| C3 | Micrófono o audio interno, historial, modo sin conexión | 💡/🚧 Spec del usuario: identificar escena y bajar volumen con fade; falta permiso RECORD_AUDIO y servicio. **Necesita otro servicio que AcoustID** (una grabación ambiental no sirve igual para Chromaprint). Referencia: Audile ✔ (GPL-3.0, micrófono/audio interno, historial, reintento offline; AudD pago, Shazam no oficial). |

**Mejora de interconexión:** desde un resultado de C3, ofrecer **buscar en tu biblioteca** o **añadir a lista de deseos**.

### 3.4 B — Letras (y traducción)

> ⚠️ **Conflicto de numeración a resolver:** en `FEATURE_INVENTORY.md` actual **B5 = Letras remotas** (LRCLIB primario → NetEase fallback opt-in; `B5SettingsFragment`, `pref_b5.xml`, IDs de código con `b5`). La investigación ampliada usa **B5 = Traducción**. Para no romper código ni docs, se mantiene **B5 = letras remotas** y la traducción se registra como **B6 «Traducción de letras»** (alias “B5-T” en el inventario ampliado).

| ID | Ampliación | Estado actual · cruce |
|---|---|---|
| B1 | USLT, ©lyr, Vorbis | `FieldKey.LYRICS`, USLT/©lyr; Vorbis a verificar. |
| B2 | LRC, SYLT, palabra por palabra (TTML) | LRC/SYLT implementado y con tests; **word-level/TTML** pendiente (Lyrico/Lyricify/Melisma como referencia). |
| B3 | Varios proveedores, filtro por duración, elección manual | LRCLIB + NetEase opt-in; falta filtro por duración y comparador manual de candidatas (usar preview/score de título+artista+duración). |
| B4 | Sincronizar tocando cada línea, desfase global | Edición manual existente; falta modo “tap para sincronizar” y offset global. |
| **B6** (B5 en la fuente) | Traducción: local con LLM, bilingüe línea a línea, caché | 💡 Diseño en `06-traduccion-letras.md`. **Refinamiento del usuario:** enviar al LLM **bloques de líneas numeradas**, exigir el **mismo número de líneas**, validar y **conservar los timestamps originales**; cachear por **hash de letra + idioma + modelo**; marcar como traducción automática; permitir editarla (un modelo chico fallará con jerga y metáforas). |
| **N5** | Romanización y compartir: japonés/coreano; imagen con verso elegido para uso personal | 💡 Idea. Referencias: Prism (traducción+pronunciación), Melisma (furigana), Lyricify. |

**Herramientas:** ArchiveTune ✔ (módulos Kotlin de letras para LRCLIB, KuGou, SimpMusic y TTML, con similitud por duración — verificar en `rukamori/ArchiveTune`), SimpMusic ✔ (letra palabra por palabra y traducción con IA usando clave propia), Poweramp/Musicolet/Apple Music ○ como referencia de vista; **Apple Music añadió traducción de letras en iOS 26** ✔ (dato de la fuente). LRCLIB (`lrclib`) y LRCGET-Android en `07-repos-github.md`.

### 3.5 G — Reproducción y audio

| ID | Ampliación | Estado actual · cruce |
|---|---|---|
| G1–G3 | Gapless, cola, foco; notificación, bloqueo, Android Auto, widgets; temas | Base existente. Widgets con tinte opt-in; notificación con tinte y estilo compacto. Sin cambios de estética. |
| G4 | Listas inteligentes por reglas | 💡 Mejora; G4 actual = playlists, favoritos, historial, play counts. |
| **G5** | **EQ interno, presets por salida, perfiles de auriculares** | ⛔ **Conflicto:** el 23-dic el usuario lo descartó (“no se implementa EQ interno; se mantiene el panel del sistema”). La investigación ampliada lo vuelve a listar con AutoEq → **confirmar si se reactiva o se deja solo como documentación**. |
| G6 | “Pon algo tranquilo” | `RecognizerIntent` existente; conectar con N10 (peticiones en texto/voz al DJ). |
| G7, G8 | Backup y filtros; incluir tags, features, traducciones; filtros en DJ | Backup/restore de biblioteca y blacklist existentes; ampliar backup para incluir features/traducciones. |
| DJ-A1 | Crossfade fijo, adaptativo, por tipo de transición | Fijo implementado; adaptativo pendiente. **RahiTunes ⚠️ (sin licencia)** como referencia a verificar; **Resona** (GPL-3.0) y **Cella** (MIT) como referencias de AutoMix/vocal-aware. |
| DJ-A2 | BPM, key, loudness; caché; escritura opcional en tags | BPM/loudness por DSP/tags; **key** pendiente (libKeyFinder GPL-3.0; o `beatsense` MIT en Kotlin puro). |
| DJ-A3 | No mezclar en directos/conceptuales | Heurística en `CrossFadePlayer`. |
| DJ-A4 | Intro/outro editables, sin tocar audio | Implementado y con tests. |
| **N6** | **Normalización**: ReplayGain o R128 aplicado al reproducir | 💡/🚧 ReplayGain se escribe/lee en tags, pero **no se aplica al reproducir**. Referencias: `Whales-Team/LoudnessPlayer` (MIT), `libebur128` (MIT), ReplayGain de Retro upstream. |
| **N7** | **Temporizador y velocidad**: apagado gradual, tempo y tono | 💡 Retro tiene temporizador de apagado (verificar si ya existe) pero no fade gradual ni tempo/tono; referencia: SoundTouch (LGPL-2.1, fork `stenzek/soundtouch`) / ExoPlayer `PlaybackParameters` (solo velocidad, sin compensar tono). |

**Herramientas del área:** RahiTunes ⚠️ (referencia de AutoMix con dos ExoPlayer, sin licencia), Cella ✔ (MIT, macOS; orden por compatibilidad y fundidos sensibles a voz), Essentia ✔ (AGPL, modelos NC; key/ritmo/mood), libKeyFinder ✔ (GPL-3.0), aubio ○ (GPL-3.0), libebur128 ✔ (MIT), Superpowered ✔ (SDK comercial; revisar compatibilidad GPL), AutoEq ✔ (MIT; solo si G5), DynamicsProcessing ○ (Android 9+).

**Cómo lo hacen:** Apple Music AutoMix usa time-stretch y beat-match y omite la transición si no queda bien ✔; Spotify Mix ajusta volumen, EQ y efectos y muestra BPM y key; Smart Reorder ordena por ambos ✔.
**Orden sugerido (coincide con el usuario):** análisis → recorte de silencios → crossfade adaptativo → orden por compatibilidad → beat-matching. Cada paso aporta por sí solo.

### 3.6 DJ IA

| ID | Ampliación | Estado actual · cruce |
|---|---|---|
| DJ-PACK | Reanudar descarga, SHA-256, solo Wi-Fi, rollback | Implementado con SHA-256 y confirmación; sumar reanudación, restricción Wi-Fi y rollback explícito. |
| DJ-LLM-A/B | RAM, temperatura, batería, cancelación; JSON validado, reintento, fallback | Implementado con gate de RAM y fallback; agregar temperatura/batería/cancelación y reintento de JSON. |
| DJ-LLM-C | Fuente de verdad para elegir canciones | `DjIaEngine` ya elige; **regla de diseño: el LLM traduce intención y redacta; el motor determinista elige entre canciones existentes** (no inventa pistas y funciona sin modelo). |
| DJ-B1–B5 | Bloques con curva de energía/duración; Smart Mixes guardables como lista; embeddings; anti-fatiga; controles en vivo | Implementado en gran parte (DayPartMixPlanner, TrackSimilarity, ArtistFatigueDecay, DjVoiceCommands, etc.). **“Más como esta”** existe como “Similares a la actual” en DJ; falta botón en el reproductor/cola. Guardar Smart Mix como playlist: pendiente. |
| **N8** | Aprendizaje local: saltos y repeticiones ajustan pesos; reinicio disponible | 💡/🚧 `TasteProfile` usa +1 completa/+0.5 parcial/−0.5 skip rápido; falta que ajuste pesos de selección de forma persistente y botón de reinicio. |
| **N9** | Voz del DJ: frases cortas por TTS entre bloques, desactivable | 🚧 `Dj-V-D` nota escrita + TTS del sistema; **TTS neuronal** sigue pendiente (sherpa-onnx / Piper; Kokoro lento en gama baja; revisar licencia de cada voz). |
| **N10** | Petición en texto: “Una hora para estudiar” convertida en filtros | 🚧 `DjVoiceCommands` cubre comandos conocidos; falta parser de intención largo → filtros (duración/mood/BPM) para el planificador. |
| **N11** | Explicación: por qué suena esta canción | 💡/🚧 `RecommendationEngine` ya devuelve motivo por fila; falta mostrarlo en el reproductor para la canción actual. |

**Herramientas:** Suzu ✔ (mejor referencia para B2/B3/B4: Essentia + Discogs-EffNet + Whisper; 1★, modelos no comerciales), sherpa-onnx y VoxSherpa ✔ (TTS offline Piper/Kokoro con español; empezar por Piper; revisar licencia de voces), TTS del sistema (sin descarga). **Cómo lo hacen:** el AI DJ de Spotify admite peticiones por voz ✔.

### 3.7 D/E — Estadísticas y scrobbling

| ID | Ampliación | Estado actual · cruce |
|---|---|---|
| D1, J1, J2 | Pausas, saltos, origen (manual, lista, DJ) | Eventos con género/duración; falta origen explícito (manual/lista/DJ) y pausas. |
| D2, J3, J4 | Períodos, comparación con el anterior, rachas; tarjetas verticales; descubrimientos del mes | Wrapped con selector de período y transiciones; rachas en `TasteProfile`; faltan comparación con período anterior, tarjetas verticales listas para compartir y descubrimientos. |
| D3 | Mood: audio, letra y título, con confianza | Hoy género + título; **C2 (audio) y B3 (letra) mejorarían la señal**; guardar confianza. |
| D4, F5, J5 | Público y privado: consultas separadas, indicador discreto | `includeVault` + triple-toque; revisar que todas las consultas respeten el modo. |
| D5 | Exportar: imagen, CSV, JSON | Implementado (PNG + CSV + JSON) respetando `includeVault`. |
| D6 | Importar historial: ListenBrainz y Last.fm sin duplicar | Sync ListenBrainz implementado; falta deduplicación al reimportar y Last.fm (solo si Pro). |
| E1 | Pano Scrobbler: **evitar doble scrobble si el nativo está activo** | Pasivo existente; agregar detección/aviso cuando Pano está instalado y el scrobble nativo activo. |
| E2, E3 | Last.fm y ListenBrainz: now playing, favoritos | Scrobble nativo implementado; **now playing** y favoritos pendientes. |
| E4 | Cola offline; WorkManager como opción | Cola JSON atómica con backoff; sin WorkManager (decisión previa). |
| E5, J6 | Exclusión del baúl; prueba automática obligatoria | `ScrobbleDispatcher` bloquea `in_vault`; falta test automático que cubra todas las salidas. |

**Referencias ○:** Spotify Wrapped, Apple Music Replay, stats.fm, web de ListenBrainz. **Repos en `07-repos-github.md`:** Pano Scrobbler, knighthat/scrobble, LastStats, Tempo, LibrestFM.

### 3.8 F — Baúl privado

| ID | Ampliación | Estado actual · cruce |
|---|---|---|
| F1, J7 | Importar: progreso, verificación, qué pasa con el original | Importación con SHA-256 y siempre modo copia; **falta flujo “Mover al baúl”** con confirmación y borrado del original solo tras verificar (Photok como modelo). |
| F2 | Cifrado: clave en Keystore, lectura con seek | AES-GCM + Keystore; se descifra a `cacheDir/vault-playback` (copia temporal en claro). **Mejora sugerida:** Tink `StreamingAead` con `DataSource` propio de Media3 para descifrar por bloques sin copias en claro (también lo insinúan Calculator-Hide-Files y el análisis 04). |
| F3 | Reproducción: metadatos genéricos en notificación y bloqueo | Modos Discreto/Equilibrado/Completo y Pano opt-in; **publicar “Audio privado” en MediaSession** para pistas del baúl: verificar si el modo Discreto ya lo cubre y completar antes de cambiar el cifrado. |
| F4, J8 | Acceso: gesto + PIN o biometría, autobloqueo | Triple-toque + long-press; **el gesto no es seguridad**: añadir PIN/biometría y `FLAG_SECURE`. |
| F6 | Backup cifrado con contraseña | `.rmvault` con PBKDF2 + AES-GCM ✅ en código; **prioridad alta: desinstalar borra `filesDir`**; validar export/import en dispositivo. |
| **N12** | Fugas: recientes, capturas, Android Auto, widgets, logs | 💡 Auditoría pendiente: ocultar de recientes/capturas (`FLAG_SECURE`), Android Auto, widgets y logs. |

### 3.9 I — Plataforma y calidad

| ID | Siguiente paso |
|---|---|
| I1, I2, I6 | CI/build: lint y tests en cada push; compilar solo en CI (local descartado). |
| I3 | Tests: empezar por `TitleCleaner`, anti-fatiga, scrobble y migraciones Room. |
| I4 | Un único cliente HTTP para todos los servicios (hoy `HttpRateLimiter` + clientes por servicio). |
| I5 | Caché en disco con caducidad (hoy limpieza manual de caché de metadatos/letras). |
| **N13** | **Centro de tareas**: cola única para análisis, descargas y modelos, con pausa. |
| **N14** | **Privacidad y red**: pantalla que diga qué sale del teléfono y permita cortarlo. |

---

## 4. Interconexiones (de la investigación del usuario, integradas)

| Origen → destino | Qué permite | Esfuerzo |
|---|---|---|
| N2 → A4, A5, B3, C4 | Tras descargar: editar, portada, letra y avisar duplicado | Medio |
| C1 → A2, C6 | La huella corrige artista y álbum | Medio |
| DJ-LLM → B6 | Traducir letras con el Qwen ya descargado | Medio |
| DJ-LLM → A1, C6 | Sugerir limpieza cuando las reglas no bastan, con confirmación | Bajo |
| B3 → D3, DJ-B2 | La letra aporta tema, idioma y mood | Medio |
| C2 → D3, DJ-B2 | El audio aporta mood y género | Medio |
| DJ-A2 → A4, DJ-A1, G4 | BPM y key en tags, transiciones y listas inteligentes | Medio |
| D1 → DJ-B4, N8 | Saltos y repeticiones afinan la selección | Bajo |
| DJ-B3 → reproductor | Botón “más como esta” y radio al acabar la cola | Medio |
| DJ-B5 → reproductor | Modo DJ dentro de Now Playing, no en otra pantalla | Medio |
| N9 → D2 | El DJ narra tu resumen del mes | Bajo |
| G6 → N10 | Pedir música hablando | Medio |
| C3 → N2 | Reconocer una canción y guardarla en deseos | Bajo |
| DJ-A4 → B2 | La intro marcada ayuda a alinear letras desfasadas | Alto |
| F → todo | El baúl queda fuera de red, export, DJ público y logs salvo permiso | Transversal |
| N13 → DJ-PACK, C1, DJ-A2 | Analizar solo cargando y sin usar el teléfono | Medio |

**Pieza común:** una tabla `track_features` por canción (BPM, key, loudness, mood, embedding, idioma, intro/outro) con **versión del analizador**. En el código actual ya existe **`dj_audio_features`** (`DjAudioFeaturesEntity`, con `source`, `language`, etc.) → **ampliarla con migración aditiva y columna `analyzer_version`**, no crear tablas paralelas.

---

## 5. Diseño de UI nativa

- Retro usa **Views y XML**: no hace falta migrar a Compose. Material Components para Android cubre Material 3 en Views ○.
- Referencias ✔: **Jetcaster** (idea de play dominante, controles secundarios menores, formas y movimiento con muelle; es Compose → solo ideas), **Rhythm** (player local GPL con ReplayGain, AutoEq y estadísticas), **NomaTune** y **Koda** (reproductor, letras y resumen anual estilo Expressive).
- **Reglas para este proyecto:**
  - Respetar los 26 estilos existentes: acciones como **chips u hojas inferiores** que hereden el tema.
  - **Modo DJ:** chips de energía y vibra, bloque actual y siguiente, motivo de la elección.
  - **Importación:** una sola hoja con pasos que se puedan saltar.
  - **Tareas largas:** progreso, cancelar y resultado parcial.
  - Objetivos táctiles de **48 dp**, contraste, TalkBack y “reducir movimiento”.
  - Todo gesto oculto necesita una **alternativa accesible** para quien lo conoce (p. ej. acción en Ajustes o menú).

---

## 6. Cruce con los informes 01–07 y el estado real del repo

### 6.1 Coincidencias
- Scoring con confirmación (Picard/beets) para A2/C6 y A7 antes de escrituras automáticas.
- C3 necesita otro servicio distinto de AcoustID.
- Traducción con LLM local reutilizando el Qwen ya descargado, con validación de líneas y timestamps intactos (`06-traduccion-letras.md`).
- TTS neuronal vía sherpa-onnx/Piper (`07-repos-github.md`), con Essentia/Modelos no comerciales como referencia.
- YouTube aislado y con mantenimiento de extractor (problema de binarios ausentes ya detectado).
- `track_features` como tabla común: se implementa extendiendo `dj_audio_features` (ya existe en el código).

### 6.2 Conflictos y puntos a resolver
1. **B5**: el repo usa B5 = letras remotas (LRCLIB/NetEase, `B5SettingsFragment`); la investigación usa B5 = traducción. Propuesta: mantener B5 y agregar **B6 Traducción** (alias B5-T).
2. **G5 (ecualizador)**: el inventario lo tiene ⛔ descartado por decisión del 23-dic; la investigación ampliada lo lista con presets por salida y AutoEq. **Confirmar si se mantiene descartado o se reactiva.**
3. **N1 vs D5b vs DJ-D2**: N1 (salud de biblioteca) se superpone con lo ya implementado. Se integra como ampliación de D5b/DJ-D2, no como función nueva.
4. **YouTube**: la investigación no trae el PoC; el repo sí (Y1). N2–N4 se anexan al bloque Y con la decisión de módulo/flavor opcional.
5. **DJ-B6 y siguientes**: faltaban en el texto original; se conservan los del repo (DJ-B6, B7, C1, C2, D1–D4, V-A–E, STT, PACK, LLM A/B/C, META-AI, UX1).

### 6.3 Ajustes concretos al código actual que surgen del cruce
- **A2**: persistir los “Descartar” para no volver a preguntar (hoy v1 no persiste).
- **A4**: sumar key y ReplayGain al lote; evaluar Kyant0/taglib / KTagLib para A8 (SAF).
- **B5/B6**: registrar fuente de letra y pestaña de traducción; `Lrclib-App-Id` y `/api/v2/search` (ver `01-tags-letras.md`).
- **E1**: aviso/detección de doble scrobble con Pano instalado.
- **F3**: metadatos genéricos “Audio privado” en MediaSession; **F4**: PIN/biometría + `FLAG_SECURE`; **F6**: validar export/import (desinstalar borra `filesDir`).
- **LlmDjAdapter**: introducir `LlmEngine` para desacoplar `dev.ffmpegkit.llama.*`.
- **DJ-B3 → reproductor**: mover “más como esta” y controles DJ a la pantalla de reproducción/cola.

---

## 7. Orden de implementación revisado (26-dic-2026)

| Fase | Qué entra | IDs | Paralelo |
|---|---|---|---|
| **1. Base segura** | Tests base (TitleCleaner, anti-fatiga, scrobble, migraciones Room); A7 backup/undo; A8 validar SAF; **N13 centro de tareas**; **F3** metadatos genéricos; **F6** (validar backup cifrado); **F1** mover al baúl con confirmación y borrado verificado; **F4** PIN/biometría/FLAG_SECURE | I3, A7, A8, N13, F3, F6, F1, F4 | N2–N4 (YouTube, módulo aparte) |
| **2. Victorias rápidas** | N3 importación asistida sobre funciones existentes; “más como esta” con scoring actual en reproductor; controles DJ en Now Playing; E1 aviso doble scrobble; persistir Descartar de A2 | N3, DJ-B3, DJ-B5, E1, A2 | N2–N4 |
| **3. Análisis** | `track_features` = extender `dj_audio_features` con `analyzer_version`; loudness R128 (N6) aplicada al reproducir; key (libKeyFinder/beatsense); BPM; silencios | N6, DJ-A2, DJ-A4, D3 | — |
| **4. IA** | `LlmEngine` + prueba de Qwen3.5 0.8B/2B con llama-android (rollback); **B6 traducción**; N10 peticiones en texto; N8 aprendizaje local; N11 explicación | DJ-PACK, DJ-LLM, B6, N10, N8, N11 | — |
| **5. Avanzado** | Embeddings (Suzu/CLAP/MERT), N9 voz del DJ (sherpa-onnx/Piper), beat-matching, C3 reconocimiento del entorno, N5 romanización/compartir; G5 solo si se confirma | N9, C3, N5, G5 | — |

Cada fase debe pasar CI (tests + build) y probarse en el Poco con evidencia antes de marcar ✅. N2–N4 puede ir en paralelo como módulo opcional para no frenar el resto.

---

## 8. Decisiones (confirmadas por el usuario el 26-dic-2026)

1. **B5 / B6:** se mantiene **B5 = letras remotas** y **B6 = traducción de letras** (alias B5-T). No se renumera lo existente.
2. **G5 ecualizador:** **confirmado ⛔ descartado** (se mantiene el panel del sistema). La alianza 9 se hace sin EQ interno: normalización ReplayGain/R128, silencios y perfiles de salida. AutoEq queda solo como documentación.
3. **YouTube:** **confirmado módulo/flavor opcional** (`full` con descarga, `foss` sin ella), fuera de tienda. N2–N4 avanzan en paralelo sin frenar el resto.
4. **Modelo LLM:** mantener Qwen2.5-1.5B/0.5B como estables y probar **Qwen3.5 0.8B/2B como pack candidato con rollback**, midiendo en el Poco. No se reemplaza el pack hasta validar el binding.
5. **Traducción — “mientras más opciones mejor”:** soportar **múltiples motores enchufables** detrás de `LyricsTranslator`/`LlmEngine`: (a) Qwen2.5 0.5B (pack actual, sin dependencias nuevas), (b) Qwen3.5 0.8B/2B cuando el binding lo soporte, (c) ML Kit Translate como fallback liviano/offline (~30 MB por idioma), (d) opcionalmente motor remoto/diccionario si el usuario lo habilita. La UI deja elegir prioridad y muestra qué motor tradujo cada letra.

---

## 9. Fuentes

- Investigación ampliada del usuario (26-dic-2026).
- Verificación GitHub API / README: `Kyant0/taglib`, `timusus/KTagLib`, `devrahulin/RahiTunes`, `congnghetinhtu/Cella`, `Alexc09/suzu`, `mixxxdj/libkeyfinder`, `jiixyj/libebur128`, `jaakkopasanen/AutoEq`, `Shahdullah/NomaTune`, `Ivorisnoob/Koda`, `kotlin-hands-on/jetcaster-kmp-migration`; búsquedas de TubeSaver sin resultado Android.
- Búsqueda web: deprecación de MediaPipe LLM Inference → LiteRT-LM (`com.google.ai.edge.litertlm:litertlm-android` citado 0.19.1); existencia de Qwen3.5 0.8B/2B Apache-2.0 y GGUF de terceros.
- Informes `01-tags-letras.md` a `07-repos-github.md` y `FEATURE_INVENTORY.md`/`docs/IMPLEMENTATION_MAP.md`.
