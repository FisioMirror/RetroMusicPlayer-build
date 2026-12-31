# Investigación: catálogo de repositorios GitHub existentes para las funciones de RetroMusicPlayer + TagFlow

> Investigación histórica del 26-dic-2026. Las reglas vigentes están en `PROJECT_RULES.md`; el estado actual de Piper/YouTube está en `docs/RECONCILIACION_DOCUMENTAL.md`.

**Fecha:** 26 de diciembre de 2026 · **Repo:** `/public/projects/RetroMusicPlayer` · **Método:** búsqueda en la API de GitHub (más de 95 consultas: `search/repositories` y `/repos` individuales), verificación de metadatos de **183 repos** (estrellas, licencia, lenguaje, último push, archivado/fork) y lectura de los README de unos 60 candidatos. Los datos de estrellas y actividad son los devueltos por la API el 26-dic-2026.

> **Regla del informe:** no se modifica código. Los enlaces son reales y fueron consultados; los repos están ordenados dentro de cada bloque por utilidad para el inventario, no solo por estrellas.

---

## 0. Cómo leer este catálogo

### 0.1 Licencias (proyecto RetroMusicPlayer = **GPL-3.0**)

| Licencia del repo | ¿Se puede reutilizar código? | Cómo tratarlo |
|---|---|---|
| MIT, Apache-2.0, ISC, BSD, WTFPL, Unlicense, CC0 | ✅ Sí, incluso en proyecto GPLv3 | Copiar/adaptar con atribución (MIT/Apache) o sin ella (Unlicense/CC0/EST) |
| GPL-3.0 | ✅ Sí, mismo copyleft | Se puede portar/reutilizar manteniendo GPLv3 y atribución |
| GPL-2.0-only (Picard, Rubber Band) | ⚠️ No es compatible directo GPLv3 | Solo ideas, algoritmos y patrones; no copiar código |
| LGPL-2.1 / LGPL-3.0 (TagLib, FFmpeg Kit, SoundTouch) | ✅ Como **dependencia enlazada** | Usar como librería/servicio aparte, no fundir el código en el APK propietario |
| AGPL-3.0 (Metadator, Melisma, Essentia, LibreTranslate, Panako, Olaf, Playtrail, Spicy Lyrics…) | ⚠️ Copyleft de red | **Solo ideas y UX.** No copiar código: obligaría a liberar la app entera + red |
| “Ver LICENSE” / sin licencia (Tagtag, Lyricify, HayaiTTS, Llamatik, Binondi, VantaMusic, Melisma…) | ❌ Sin permiso explícito | Leer el LICENSE antes de copiar. Por defecto: solo inspiración; nada de código |
| “archivado” | ℹ️ Sin mantenimiento | Sirve como referencia histórica; no depender de él |

### 0.2 Cómo se agrupan los bloques

Cada tabla corresponde a un bloque del inventario (`FEATURE_INVENTORY.md`): **A** tags/metadatos, **B** letras y traducción, **C** identificación de audio, **D/E** estadísticas y scrobbling, **F** baúl privado, **G** reproductor/biblioteca/UI, **J** DJ IA y motor de audio, **Y** descarga de YouTube, **I** infraestructura. Hay una sección final de **huecos** (funciones del inventario sin equivalente open source que las resuelva completas) y un **top general** de 15 repos para priorizar.

---

## 1. Resumen ejecutivo (lo más importante en 15 líneas)

- **Tags (A):** el mejor material reutilizable es **`Replica0110/Lyrico`** (Apache-2.0: TagLib nativo + plugins JS con QuickJS-ng para letras, traducción, transliteración y portadas; lote y renombrado) y **`sergcam/SimpleTag`** (GPL-3.0). **`BobbyESP/Metadator`** es la mejor referencia de UX (AGPL: solo ideas) con el patrón que pide el usuario: biblioteca que “muestra qué falta arreglar”, lote por álbum y undo por guardado. **`lux032/MusicAutoTagger`** (MIT) y **`worldveil/dejavu`** (MIT) muestran dedup por huella. La app **Automatic Tag Editor no tiene código abierto**, pero el análisis del APK ya está en `docs/APK_NOTES.md`.
- **Letras y traducción (B):** para traducir LRC, **`niedev/RTranslator`** (Apache-2.0) y **`Helsinki-NLP/Opus-MT`** (MIT) son la única fuente de modelos traducibles; **`Melisma`** (AGPL) y **`ivLyrics-Android`** (ver LICENSE) son las únicas apps Android que muestran letra traducida por línea; **`Zh-plus/openlrc`** (MIT) documenta LRC + LLM. **`tranxuanthang/lrclib`** (MIT) es el servidor de referencia de LRCLIB y **`LRCGET-Android`** sirve como UX de descarga masiva. El diseño propio de `06-traduccion-letras.md` (Qwen 0.5B o ML Kit, timestamps intactos, caché por hash) no tiene repo que lo haga completo.
- **Identificación (C):** **`Audile`** (GPL-3.0, AudD/ACRCloud/Shazam) y **`SongRec`** (GPL-3.0, cliente Shazam open source) son las referencias más maduras de UX de escucha; **`acoustid/chromaprint`** y **`fpcalc-android`** son la base ya integrada en Retro; **`gkonovalov/android-vad`**, **`PANNs`** (MIT) y **`MERT`/`CLAP`** enriquecen C2/C3.
- **Estadísticas y scrobbling (D/E):** **`kawaiiDango/pano-scrobbler`** (GPL-3.0) es la enciclopedia viva de compatibilidad con broadcasts/MediaSession; **`knighthat/scrobble`** (Apache-2.0) es una librería KMP chica de cola offline ListenBrainz/Last.fm que puede inspirar la cola E4; **`SanoBld/LastStats`**, **`avinaxhroy/Tempo`** y **`adn-dan/LibrestFM`** muestran tarjetas de stats y heatmaps que Retro todavía no tiene.
- **Baúl (F):** **`leonlatsch/Photok`** (Apache-2.0) es el mejor modelo: AES-256, borra el original solo tras verificar, biometría, backup cifrado y opción de ocultar el ícono; **`Binondi/Calculator-Hide-Files`** (ver LICENSE) muestra el cifrado por *chunks* para audio y el señuelo calculadora; **`navarro165/encrypted-files`** (MIT) aporta 2FA y RASP.
- **DJ/Audio (J):** **`mixxx`** (referencia de arquitectura DJ), **`FixPlot/Resona`** (GPL-3.0, Auto-Mix DJ + DSP C++), **`Yigder/Prism`** (GPL-3.0, letra palabra por palabra con traducción y mezclas on-device), **`Clash-Projects/LastWave-Native`** (automix), **`aubio`** y **`librosa`** (análisis), **`faiss`/`hnswlib`** (búsqueda por similitud) y **`kjetilhoem/beatsense`** (BPM/tonalidad en Kotlin puro).
- **LLM y voz (J.LLM / J.V):** **`Llamatik`** (SDK KMP con llama.cpp + Whisper + multimodal, Maven `com.llamatik:core`) y **`SmolChat-Android`** (Apache-2.0) son las mejores referencias de inferencia local; para TTS neuronal Android real está **`HayaiApp/HayaiTTS`** (sherpa-onnx, 600+ voces, se registra como motor TTS del sistema) y **`CodeBySonu95/VoxSherpa-TTS`** / **`sherpa-onnx`** (Apache-2.0) que resuelven lo que `piper-jni` no pudo (DJ-V-B).
- **YouTube (Y):** el camino real es **`yt-dlp` + `yausername/youtubedl-android` + `ffmpeg-kit-next`**, tal como hacen **`Seal`** (GPL-3.0, 32 k★) y **`CxAxin/Seal`**; **`Maglev`** y **`QuickTube`** son alternativas. NewPipe Extractor (ya en uso) sirve para buscar, no para descargar.
- **Huecos reales:** no hay repo open source que iguale a Automatic Tag Editor en identificación + edición masiva + flujo de revisión; tampoco un traductor de letras on-device con LLM que preserve LRC, ni un DJ IA local con voz completa, ni un baúl de música cifrado con reproducción privada y stats separadas.

---

## 2. Bloque A — Tag editor y metadatos (A1–A9)
| Repositorio | ⭐ | Lenguaje | Licencia | Último push | Qué aporta | Uso en RetroMusicPlayer (ID) |
|---|---:|---|---|---|---|---|
| [BobbyESP/Metadator](https://github.com/BobbyESP/Metadator) | 254 | Kotlin | AGPL-3.0 | 2026-12-24 | Editor de metadatos Android con TagLib; MusicBrainz/Deezer; lote por álbum y por campo; biblioteca que **muestra qué falta arreglar** (filtros por formato/tags faltantes); **undo de cada guardado**; portadas y letras sincronizadas. | Referencia de UX para A1–A4/A7/A9 y para replicar/mejorar el flujo de Automatic Tag Editor. **AGPL-3.0: solo ideas/patrones, no copiar código.** |
| [Replica0110/Lyrico](https://github.com/Replica0110/Lyrico) | 1.683 | Kotlin | Apache-2.0 | 2026-12-26 | Editor Android con **TagLib** nativo (MP3/FLAC/OGG/Opus/M4A/WAV/APE), búsqueda de tags, plugin runtime **QuickJS-ng** para fuentes de letras/traducción/transliteración/portada, letras LRC + **palabra por palabra** + TTML, lote, renombrado, loudness; doble UI Miuix/SaltUI. | El material más directamente reutilizable (Apache-2.0) para A3–A5, B2/B3, H3 y traducción de letras. Sirve de arquitectura de plugins para no depender de una API fija. |
| [sergcam/SimpleTag](https://github.com/sergcam/SimpleTag) | 125 | Kotlin | GPL-3.0 | 2026-04-28 | Editor de tags Android simple con TagLib, portada, letras y edición por lotes. | Referencia GPL-3.0 (compatible) para A3/A4 y pantallas de edición livianas. |
| [neura-neura/tagtag](https://github.com/neura-neura/tagtag) | 8 | Kotlin | sin licencia | 2026-06-01 | Editor Android para metadatos locales: edición de tags comunes, portada y limpieza en lote; filtros por álbum/artista/formato/fecha. | Ideas para A1/A4 y para el “radar” de salud (D5b/DJ-D2). **Ver LICENSE** (GitHub no declara licencia). |
| [Kastorice/MusicTagger](https://github.com/Kastorice/MusicTagger) | 6 | Kotlin | Apache-2.0 | 2026-11-14 | Editor de tags local estilo MIUI/HyperOS con Compose + MiuiX. | Referencia de UI Compose para A4 (no copiar sin revisar licencia Apache-2.0, sí es compatible). |
| [qiu9011/Ciyu](https://github.com/qiu9011/Ciyu) | 0 | Kotlin | Apache-2.0 | 2026-12-20 | Editor Android de tags y letras con校时 por palabra, portada, loudness, lote y plugins QuickJS-ng (misma línea que Lyrico). | Alternativa reciente Apache-2.0 para A4/B2/word-level. |
| [JunRutey/musictag-android](https://github.com/JunRutey/musictag-android) | 1 | Kotlin | Apache-2.0 | 2026-12-25 | Reescritura Kotlin/Compose del editor “音乐标签” (Music Tag) con identificación y edición. | Apache-2.0; comparar su flujo de identificación + edición con el de Automatic Tag Editor. |
| [zdxiaoda/Melotag](https://github.com/zdxiaoda/Melotag) | 3 | C# | MIT | 2026-12-24 | Editor multiplataforma (C#) con match online, renombrado por lote, historial/undo y conversión de simplificado/tradicional. | Ideas de undo global e historial (A7) y renombrado (H3); MIT pero C# → portar conceptos. |
| [lux032/MusicAutoTagger](https://github.com/lux032/MusicAutoTagger) | 80 | Java | MIT | 2026-12-25 | Organizador automático por **huella acústica** + MusicBrainz; pensado para NAS; reescribe tags/portada tras verificar. | Idea para A2/C1/C4 (corrección automática con confirmación) y dedup por huella. MIT. |
| [AmanRajAryan/Lyricify](https://github.com/AmanRajAryan/Lyricify) | 62 | Java | sin licencia | 2026-09-20 | App Android de letras con LRC/ELRC/TTML, palabra por palabra, y **edición de tags**; renderizado con varios motores. | Referencia para B2/B4 y A4; **ver LICENSE** (sin licencia declarada). |
| [mvxGREEN/Tagger](https://github.com/mvxGREEN/Tagger) | 7 | Kotlin | WTFPL | 2026-05-07 | Editor de tags de audio Android (WTFPL). | Código libre muy permisivo; revisar calidad antes de adoptar (A3/A4). |
| [nichbar/Mastigias](https://github.com/nichbar/Mastigias) | 7 | Kotlin | AGPL-3.0 | 2026-10-27 | Editor de tags nativo Android (AGPL-3.0). | Solo ideas (AGPL): foco en edición mínima y rápida (A4). |
| [Psysonic/PsyTags](https://github.com/Psysonic/PsyTags) | 14 | Python | GPL-3.0 | 2026-12-18 | Tag editor Python con tagging automático de álbum desde MusicBrainz y Discogs. | Referencia de matching a nivel álbum (A3/A4); GPL-3.0. |
| [Marekkon5/onetagger](https://github.com/Marekkon5/onetagger) | 1.113 | Rust | GPL-3.0 | 2026-02-13 | Tagger multiplataforma (Rust) con Beatport, Discogs, MusicBrainz, Spotify, Deezer, iTunes, AcoustID y lote. | Referencia de **multi-proveedor con prioridades y fallbacks** (como A5) y de matching por puntaje. GPL-3.0. |
| [beetbox/beets](https://github.com/beetbox/beets) | 16.120 | Python | MIT | 2026-12-24 | Gestor de biblioteca y tagger por línea de comandos con MusicBrainz, plugins de letras, ReplayGain, duplicados y renombrado por plantillas. | La mejor referencia de reglas de negocio: **preview, quiet/fuerza, duplicados, undo**; MIT (Python → portar ideas). |
| [metabrainz/picard](https://github.com/metabrainz/picard) | 5.469 | Python | GPL-2.0 | 2026-12-25 | Tagger oficial de MusicBrainz con identificador acústico (AcoustID), match por cluster y revisiones. | Referencia de flujo “escanear → cluster → elegir match → guardar” (C1/A2). GPL-2.0-only: solo ideas. |
| [sentriz/wrtag](https://github.com/sentriz/wrtag) | 473 | Go | GPL-3.0 | 2026-12-15 | Tagger automático rápido basado en MusicBrainz con preview y organización de archivos. | Referencia de matching masivo y organización (A3/H3). GPL-3.0. |
| [taglib/taglib](https://github.com/taglib/taglib) | 1.481 | C++ | LGPL-2.1 | 2026-12-23 | Librería C++ de lectura/escritura de tags (la que usan Metadator, Lyrico, SimpleTag). | Si jaudiotagger falla en algún formato (APE, WAV, MP4), es el fallback nativo. LGPL-2.1 (usar como librería, con cuidado de cumplimiento). |

**Lectura del bloque A:**
- Lo que **no existe** es un repo open source de Automatic Tag Editor (`com.fillobotto.mp3tagger`): es una app cerrada. Su flujo está documentado en `docs/APK_NOTES.md`; `Metadator` es el equivalente abierto más cercano en concepto.
- Para RetroMusicPlayer, lo más valioso son **patrones** de Metadator/Lyrico/beets (biblioteca con “qué falta arreglar”, undo por guardado, lote con preview, plugins de búsqueda) más que código, porque Retro ya tiene `TagWriter`, `TitleCleaner`, `TagBackupRepository` y `PreviewPlayer` propios.
- Reutilizable directo por ser compatible: **Lyrico** (Apache-2.0) y **MusicAutoTagger/dejavu** (MIT) para huellas; **taglib** como librería LGPL.

---

## 3. Bloque B — Letras y traducción de letras (B1–B5 + traducción)
| Repositorio | ⭐ | Lenguaje | Licencia | Último push | Qué aporta | Uso en RetroMusicPlayer (ID) |
|---|---:|---|---|---|---|---|
| [tranxuanthang/lrclib](https://github.com/tranxuanthang/lrclib) | 2.404 | Rust | MIT | 2026-12-12 | Servidor LRCLIB (Rust, Axum, SQLite) con API `/api/get` y `/api/search`, búsqueda por firma de duración. | Referencia del proveedor primario de Retro (B3/B5) y de cómo hacer fallback por duración; MIT. |
| [tranxuanthang/lrcget](https://github.com/tranxuanthang/lrcget) | 3.507 | Vue | MIT | 2026-11-20 | Utilidad de escritorio (Vue) para descargar LRC en masa para biblioteca local, con matching y estados por canción. | UX de referencia para descarga masiva de letras (B3) y para el radar de letras faltantes (D5b). MIT. |
| [PARADOXMEG/LRCGET-Android](https://github.com/PARADOXMEG/LRCGET-Android) | 10 | Kotlin | sin licencia | 2026-08-01 | Port Android de LRCGET: LRCLIB, descarga y embebido de letras, UI Material 3. | Referencia directa de flujo Android “escaneá biblioteca → descargá/embebé letras” (B3). **Ver LICENSE** (sin licencia declarada). |
| [AirLyrics/AirLyrics](https://github.com/AirLyrics/AirLyrics) | 116 | Kotlin | MIT | 2026-12-23 | App Android de letras flotantes con LRC sincronizado, overlay configurable e importación de letras locales. | Ideas para superponer letra traducida y para el modo ventana/overlay (B4). MIT. |
| [Wilooper/Lyrica](https://github.com/Wilooper/Lyrica) | 113 | Python | MIT | 2026-12-25 | API Python para obtener letras no sincronizadas, por línea (LRCLIB/NetEase…) con caché y normalización. | Referencia de orquestación de proveedores y normalización de títulos (B3/B5). MIT. |
| [MelismaApp/melisma](https://github.com/MelismaApp/melisma) | 12 | Kotlin | AGPL-3.0 | 2026-12-22 | App Android que muestra letra **palabra por palabra** de lo que suene (vía MediaSession), con traducción/furigana, vista cine, popup y copiar; port de Spicy Lyrics. | Mejor referencia de UX de letra bilingüe/palabra por palabra y detección por MediaSession (B2/B4, traducción). **AGPL-3.0: solo ideas.** |
| [ivLis-Studio/ivLyrics-Android](https://github.com/ivLis-Studio/ivLyrics-Android) | 22 | Java | ver LICENSE | 2026-12-26 | App Android con overlay que muestra letra, **traducción** y pronunciación de lo que suena en Spotify, usando datos de LRCLIB con IA de traducción. | Referencia directa del caso “traducir letra para cualquier reproductor” (traducción de letras). **Ver LICENSE** (GitHub no declara licencia). |
| [Spikerko/spicy-lyrics](https://github.com/Spikerko/spicy-lyrics) | 800 | TypeScript | AGPL-3.0 | 2026-12-24 | Extensión de Spicetify con letras palabra por palabra, traducciones, vista cine y personalización; origen de Melisma. | Referencia de renderizado bilingüe y animaciones (B4). AGPL-3.0: solo ideas. |
| [zh-plus/openlrc](https://github.com/zh-plus/openlrc) | 687 | Python | MIT | 2026-08-10 | Transcribe y traduce voz a LRC usando Whisper + LLMs (GPT/Claude/Gemini), con soporte de traducción bilingüe. | Referencia del pipeline “LRC → traducción por línea → LRC bilingüe” (diseño de `LyricsTranslator`). MIT. |
| [niedev/RTranslator](https://github.com/niedev/RTranslator) | 10.859 | Java | Apache-2.0 | 2026-12-25 | App Android de traducción local en tiempo real (voz/texto/chat), modelos on-device, 50+ idiomas; sin nube. | Referencia de traducción offline en Android y de gestión de modelos (tamaño/descarga). Apache-2.0 (¡código reutilizable!). Ojo: usa modelos NLLB **no comerciales** → no portar el modelo, sí la arquitectura. |
| [Helsinki-NLP/Opus-MT](https://github.com/Helsinki-NLP/Opus-MT) | 885 | Python | MIT | 2026-02-23 | Modelos de traducción neuronal open source (Marian) por par de idiomas, con conversión a otros runtimes. | Alternativa offline liviana a Qwen 0.5B para traducción de letras por idioma; MIT (modelos con licencias propias por descarga). |
| [argosopentech/argos-translate](https://github.com/argosopentech/argos-translate) | 6.761 | Python | MIT | 2026-11-28 | Librería offline de traducción basada en OpenNMT con catálogo de paquetes de idiomas. | Referencia de catálogo/descarga de paquetes de idioma y fallback offline; MIT (paquetes con licencias revisables). |
| [LibreTranslate/LibreTranslate](https://github.com/LibreTranslate/LibreTranslate) | 18.206 | Python | AGPL-3.0 | 2026-12-22 | API de traducción self-hosted/offline con detección de idioma y muchos backends. | Referencia de API y detección de idioma; AGPL-3.0 (solo ideas si se integra como red). |
| [neosun100/translategemma](https://github.com/neosun100/translategemma) | 45 | Python | MIT | 2026-01-17 | Servicio local de traducción con Google TranslateGemma, 55 idiomas, REST/MCP. | Idea de usar un LLM local especializado en traducción si se quiere más calidad que Qwen 0.5B; MIT. |
| [chitti-a7r4/Lyrixlate](https://github.com/chitti-a7r4/Lyrixlate) | 2 | Dart | sin licencia | 2026-04-24 | App Android que detecta lo que suena por notificación y muestra letras **traducidas** desde un dataset propio. | Referencia de UX “traducción automática al vuelo por notificación” (traducción de letras). **Ver LICENSE**. |
| [Rizz404/lrc-translate](https://github.com/Rizz404/lrc-translate) | 0 | Go | sin licencia | 2026-12-25 | Traductor multilínea de LRC con backend Go + SQLite y frontend React (proyecto nuevo, 0★). | Referencia de estructura de datos y de UI para LRC traducido línea a línea. **Ver LICENSE**. |
| [marz1877/LRCv2](https://github.com/marz1877/LRCv2) | 12 | — | sin licencia | 2026-09-05 | Borrador de especificación LRCv2 con traducción, significado y cantante por línea. | Referencia de formato si se quiere guardar la traducción dentro del LRC (B2). Sin licencia → solo lectura. |
| [hoangkien1703/dual-sub-replay](https://github.com/hoangkien1703/dual-sub-replay) | 126 | Kotlin | MIT | 2026-12-26 | App Android para aprender idiomas con subtítulos duales de YouTube, traducción al toque y repetición. | Referencia de UX bilingüe (línea original + traducción) y de cómo mostrar dos capas alineadas. MIT. |

**Lectura del bloque B:**
- **Descarga de letras (B3/B5):** ya está resuelto en Retro con LRCLIB + NetEase; los repos aportan sobre todo UX (LRCGET, AirLyrics) y patrones de matching por duración.
- **Traducción de letras:** no hay un repo que entregue “LRC sincronizado → LRC traducido on-device con timestamps” listo para copiar. Las piezas reutilizables son **RTranslator** (Apache-2.0) en arquitectura Android y **Opus-MT** (MIT) como modelos; **Melisma** e **ivLyrics** marcan la UX esperada (original + traducción por línea, toggle).
- **Riesgo legal claro:** Melisma y Spicy Lyrics son AGPL; ivLyrics no declara licencia. No copiar; inspirarse.

---

## 4. Bloque C — Identificación de audio (C1–C6)
| Repositorio | ⭐ | Lenguaje | Licencia | Último push | Qué aporta | Uso en RetroMusicPlayer (ID) |
|---|---:|---|---|---|---|---|
| [AudileTeam/Audile](https://github.com/AudileTeam/Audile) | 1.499 | Kotlin | GPL-3.0 | 2026-12-17 | App Android de reconocimiento musical con **AudD, ACRCloud y Shazam** (fingerprint local), historial y edición de resultado. | La referencia más completa de UX de “escuchar → resultado → guardar en historial” (C1/C5). GPL-3.0. Nota: su desarrollo está prácticamente detenido; los proveedores cloud ya no están activos. |
| [marin-m/SongRec](https://github.com/marin-m/SongRec) | 2.104 | Rust | GPL-3.0 | 2026-12-25 | Cliente Shazam open source en Rust con fingerprinting propio, GUI y CLI; soporte Android vía bindings comunitarios. | Referencia algorítmica de fingerprint tipo Shazam (alternativa/complemento a Chromaprint). GPL-3.0. |
| [simoneraffaelli/songrec-fingerprint](https://github.com/simoneraffaelli/songrec-fingerprint) | 0 | Rust | sin licencia | 2026-03-24 | Librería Rust de fingerprint compatible con Shazam, extraída de SongRec. | Para portar fingerprint robusto a offsets/ruido (C1/C4); **ver LICENSE**. |
| [acoustid/chromaprint](https://github.com/acoustid/chromaprint) | 1.462 | C++ | ver LICENSE | 2026-12-16 | Librería C oficial de Chromaprint (huella que consume AcoustID); `fpcalc` de referencia. | Es la base de C1/C4 vía `QuickLyric/fpcalc-android`. Licencia: ver LICENSE (BSD/LGPL según componentes). |
| [QuickLyric/fpcalc-android](https://github.com/QuickLyric/fpcalc-android) | 13 | C | ver LICENSE | 2018-12-26 | Wrapper Android listo de Chromaprint/fpcalc (JNI) usado por reproductores. | Alternativa si el binario actual de fpcalc falla por ABI (C1). Ver LICENSE; proyecto viejo (2018). |
| [acoustid/acoustid-server](https://github.com/acoustid/acoustid-server) | 93 | Python | MIT | 2026-12-22 | Servidor y API de AcoustID (resolución de huella → grabaciones/MusicBrainz). | Referencia de la API y de sus límites/campos (C1/A2). MIT. |
| [worldveil/dejavu](https://github.com/worldveil/dejavu) | 6.796 | Python | MIT | 2024-04-22 | Reconocimiento por huella en Python con base de datos de constelaciones espectrales y evaluación de precisión/recall. | Referencia didáctica y de umbrales para C4 (dedup) y C1. MIT. |
| [JorenSix/Panako](https://github.com/JorenSix/Panako) | 282 | Java | AGPL-3.0 | 2026-12-12 | Sistema de fingerprinting acústico robusto a ruido y cambio de tono, con servidor y CLI. | Ideas para C3/C1 en escenas ruidosas. AGPL-3.0: solo ideas. |
| [JorenSix/Olaf](https://github.com/JorenSix/Olaf) | 432 | C | AGPL-3.0 | 2026-12-24 | Fingerprinting acústico liviano y portable en C, pensado para dispositivos pequeños. | Idea para correr huella en el teléfono sin Chromaprint (C1/C4). AGPL-3.0: solo ideas. |
| [JihengLi/POLARIS](https://github.com/JihengLi/POLARIS) | 6 | Python | MIT | 2026-09-15 | Fingerprint acústico “training-free” con landmarks salientes y geometría de Delaunay (paper + código). | Alternativa algorítmica moderna a Chromaprint/Shazam (C1/C4). MIT. |
| [OmarNofal/FindMySong](https://github.com/OmarNofal/FindMySong) | 2 | Kotlin | sin licencia | 2026-03-24 | App Android tipo Shazam con fingerprinting, historial y Firebase. | Referencia de flujo móvil de reconocimiento (C1); **ver LICENSE**. |
| [soundcrowd/soundcrowd](https://github.com/soundcrowd/soundcrowd) | 399 | Kotlin | GPL-3.0 | 2026-11-11 | Reproductor Android con waveforms, **tagging de audio vía Shazam** y edición de metadata integrada. | Ejemplo de integración de identificación + edición en un player (C1/C5). GPL-3.0. |
| [qiuqiangkong/audioset_tagging_cnn](https://github.com/qiuqiangkong/audioset_tagging_cnn) | 1.807 | Python | MIT | 2024-07-25 | PANNs: CNNs preentrenadas en AudioSet para etiquetado de audio (527 clases, incluye instrumentos/género/mood). | Alternativa/mejora a YAMNet de C2 y DJ-C1. MIT. |
| [yizhilll/MERT](https://github.com/yizhilll/MERT) | 527 | Python | Apache-2.0 | 2025-05-25 | Modelo auto-supervisado de representación musical (embeddings para género, estado de ánimo, instrumentos). | Embeddings para DJ-B3/similitud si se quiere ir más allá de YAMNet. Apache-2.0. |
| [LAION-AI/CLAP](https://github.com/LAION-AI/CLAP) | 2.390 | Python | CC0-1.0 | 2025-05-15 | Embeddings audio-texto (CLAP) que permiten búsqueda semántica (“algo tranquilo para estudiar”) y similitud audio-audio. | Base para Smart Mixes por mood/similitud (DJ-B2/B3) y búsqueda semántica. CC0-1.0. |
| [jordipons/musicnn](https://github.com/jordipons/musicnn) | 726 | Jupyter Notebook | ISC | 2023-12-11 | CNNs preentrenadas para etiquetado musical (mood/género/instrumentos) con modelos livianos. | Alternativa liviana a PANNs si el APK no puede cargar el modelo grande (C2/DJ-C1). ISC. |
| [marl/openl3](https://github.com/marl/openl3) | 609 | Jupyter Notebook | MIT | 2023-06-17 | Embeddings de audio y música de propósito general (openl3). | Similitud/vecinos para DJ-B3; MIT. |
| [gkonovalov/android-vad](https://github.com/gkonovalov/android-vad) | 512 | C | MIT | 2025-07-15 | Detección de actividad de voz Android offline (WebRTC VAD, Silero, Yamnet VAD) con API simple. | Pieza para C3 (reconocer cuándo hay voz/música) y para no recortar silencios reales (DJ-A4). MIT. |
| [google-ai-edge/mediapipe](https://github.com/google-ai-edge/mediapipe) | 38.333 | C++ | Apache-2.0 | 2026-12-25 | Soluciones on-device de Google (audio, LLM, visión) con tasks-audio que ya usa Retro para YAMNet. | Ya integrada (C2); referencia para actualizar modelos y pipelines. Apache-2.0. |
| [metabrainz/musicbrainz-android](https://github.com/metabrainz/musicbrainz-android) | 167 | Kotlin | sin licencia | 2026-08-31 | App oficial de MusicBrainz (búsqueda de artistas/álbumes, escaneo de código de barras). | Referencia de consultas y autenticación MusicBrainz (A3/C1); sin licencia declarada. |

**Lectura del bloque C:**
- **C1 (huella + AcoustID):** el problema actual de Retro no es código sino **cobertura** (0/47 hits con claves OK) y el ABI de `fpcalc`. Repos como `SongRec`/`songrec-fingerprint` permiten fingerprint alternativo; `dejavu`/`POLARIS` son referencia de umbrales.
- **C2/DJ-C1 (IA local):** YAMNet ya está; PANNs (MIT) y MERT/CLAP aportan modelos más específicos musicalmente, pero pesan más RAM. Para el Poco (sin swap), YAMNet liviano + reglas deterministas sigue siendo lo sensato.
- **C3 (entorno):** `android-vad` es la pieza faltante para no escuchar silencio; `Panako` es referencia de fingerprint en ruido.

---

## 5. Bloques D y E — Estadísticas, Wrapped y scrobbling
| Repositorio | ⭐ | Lenguaje | Licencia | Último push | Qué aporta | Uso en RetroMusicPlayer (ID) |
|---|---:|---|---|---|---|---|
| [kawaiiDango/pano-scrobbler](https://github.com/kawaiiDango/pano-scrobbler) | 2.443 | Kotlin | GPL-3.0 | 2026-12-20 | Scrobbler Android/escritorio con Last.fm, ListenBrainz, Libre.fm y otros; captura por MediaSession y broadcasts, edición de scrobbles, historial y estadísticas. | La referencia enciclopédica de **E1** (qué broadcasts escuchar y con qué API) y de la UX de E2–E4. GPL-3.0 (compatible: se pueden portar parsers de compatibilidad). |
| [knighthat/scrobble](https://github.com/knighthat/scrobble) | 2 | Kotlin | Apache-2.0 | 2026-12-19 | Librería Kotlin Multiplatform para scrobblear a ListenBrainz y Last.fm con conteo de reproducciones y cola. | Referencia directa de arquitectura de E4 (cola offline/backoff) en Kotlin moderno. Apache-2.0. |
| [simple-last-fm-scrobbler/sls](https://github.com/simple-last-fm-scrobbler/sls) | 561 | Java | Apache-2.0 | 2021-06-28 · archivado | Scrobbler Android simple para Last.fm/Libre.fm/ListenBrainz (proyecto archivado). | Referencia histórica de E2/E3 y de notificaciones de scrobble; Apache-2.0. |
| [SanoBld/LastStats](https://github.com/SanoBld/LastStats) | 8 | Kotlin | GPL-3.0 | 2026-12-26 | App Kotlin/Compose Multiplatform que convierte el historial de Last.fm en dashboard, rankings, recaps anuales y páginas animadas de artista. | Inspiración para D2 (Wrapped) y gráficos; GPL-3.0. |
| [avinaxhroy/Tempo](https://github.com/avinaxhroy/Tempo) | 41 | Kotlin | ver LICENSE | 2026-12-19 | Diario musical y scrobbler local Android con **NotificationListener**, timeline, heatmaps y tarjetas de estadísticas exportables. | Idea para D1/D6 (capturar lo que suena en otras apps) y D5 (tarjetas compartibles); **ver LICENSE**. |
| [adn-dan/LibrestFM](https://github.com/adn-dan/LibrestFM) | 10 | Rust | GPL-3.0 | 2026-10-21 | Analizador local de historial de Last.fm/Libre.fm/ListenBrainz/Spotify: importa y fusiona, evita contar dobles, muestra estadísticas. | Referencia de importación y deduplicación de historiales (D6). GPL-3.0. |
| [limcrfudeag51/playtrail](https://github.com/limcrfudeag51/playtrail) | 28 | Go | AGPL-3.0 | 2026-12-25 | Historial de escucha self-hosted, estadísticas y resúmenes anuales para Navidrome/Spotify. | Ideas de “Wrapped” y API de resúmenes (D2/D5). AGPL-3.0: solo ideas. |
| [peterjosling/scroball](https://github.com/peterjosling/scroball) | 70 | Java | MIT | 2023-09-12 | Scrobbler universal Android antiguo (Last.fm) con detección por notificación. | Referencia histórica de E1/E2; MIT. |
| [Kriicky/navidrome-wrapped](https://github.com/Kriicky/navidrome-wrapped) | 1 | JavaScript | GPL-3.0 | 2026-12-19 | Resumen tipo Spotify Wrapped para Navidrome basado en estadísticas de escucha. | Ideas de contenido/estructura de Wrapped (D2) sin depender de Retro; GPL-3.0. |
| [Spinka-In-Night/aimp-wrapped](https://github.com/Spinka-In-Night/aimp-wrapped) | 0 | C++ | MIT | 2026-12-26 | Plugin AIMP que genera un recap HTML offline con estadísticas locales. | Idea de exportar Wrapped a HTML local (D5) reusable sin servidor; MIT. |

**Lectura del bloque D/E:**
- Retro ya tiene E4 (cola JSON atómica con backoff) y E5 (exclusión del baúl). **`knighthat/scrobble`** es el mejor lugar para mirar cómo otras apps resuelven reintentos y límites de API en Kotlin.
- Para **Wrapped (D2)** y heatmaps, LastStats/Tempo/LibrestFM ofrecen el diseño que Retro no tiene todavía: tarjetas por período, ranking de artistas, “amigos”, rachas y export.
- **Riesgo:** Tempo y LastStats dependen de listeners de notificación (permiso especial); Retro ya captura eventos propios (D1), así que conviene inspirarse en la visualización, no en la captura.

---

## 6. Bloque F — Baúl privado cifrado (F1–F6)
| Repositorio | ⭐ | Lenguaje | Licencia | Último push | Qué aporta | Uso en RetroMusicPlayer (ID) |
|---|---:|---|---|---|---|---|
| [leonlatsch/Photok](https://github.com/leonlatsch/Photok) | 1.044 | Kotlin | Apache-2.0 | 2026-12-22 | Baúl de fotos/videos Android: **AES-256**, importación y borrado del original solo tras copiar, biometría/PIN, backup cifrado portable y opción de **ocultar el ícono** de la app. | El mejor modelo completo para F1–F4/F6: “mover al baúl con borrado seguro tras verificar” (lo que falta en VaultPicker) y backup portable. Apache-2.0 (código reutilizable). |
| [Binondi/Calculator-Hide-Files](https://github.com/Binondi/Calculator-Hide-Files) | 242 | Kotlin | ver LICENSE | 2026-12-25 | Baúl offline disfrazado de calculadora; cifrado **AES-256-GCM por chunks** para audio, video, documentos; sin permiso de internet; restauración. | Referencia de **streaming cifrado por chunks** (clave para F3 sin copiar todo a cache) y del señuelo calculadora (F4). **Ver LICENSE** antes de copiar; solo ideas si no es compatible. |
| [Wolf-Project777/wolf-gallery](https://github.com/Wolf-Project777/wolf-gallery) | 32 | Kotlin | GPL-3.0 | 2026-08-16 | Galería/bóveda cifrada offline con temas y personalización. | Ideas de UI de galería segura y bloqueo (F2/F4); GPL-3.0. |
| [navarro165/encrypted-files](https://github.com/navarro165/encrypted-files) | 5 | Kotlin | MIT | 2026-10-27 | Cifrado de archivos/carpetas AES-256-GCM con **2FA (biometría + PIN)**, RASP y anti manipulaciones. | Ideas para F6/seguridad del baúl (detección de root, doble factor); MIT. |
| [CustomGPTer/lockbox](https://github.com/CustomGPTer/lockbox) | 2 | Kotlin | GPL-3.0 | 2026-12-20 | Carpeta privada cifrada Android para fotos, videos, documentos. | Referencia simple de estructura de bóveda (F2); GPL-3.0. |
| [abhinaykuma/aerofiles](https://github.com/abhinaykuma/aerofiles) | 17 | Kotlin | MIT | 2026-12-23 | Gestor de archivos Material 3 con bóveda **AES-256** y OCR. | Ideas de explorador con bóveda integrada; MIT. |
| [ArpitThakur7/calculator-vault](https://github.com/ArpitThakur7/calculator-vault) | 0 | Kotlin | MIT | 2026-11-01 | Calculadora que esconde bóveda cifrada AES-256 offline de fotos y videos. | Patrón de señuelo (F4); MIT. |
| [TUX181/SecurityHall](https://github.com/TUX181/SecurityHall) | 9 | Kotlin | sin licencia | 2026-08-02 | Bóveda cifrada AES-256-GCM y gestor de contraseñas Android. | Ideas de formato de contenedor y KDF; **ver LICENSE**. |
| [orlio-inc/ObscuraCrypto](https://github.com/orlio-inc/ObscuraCrypto) | 0 | Kotlin | GPL-3.0 | 2026-12-01 | Librería/módulo de cifrado open source usado por Obscura Photo Vault (cifrado de archivos por bloques). | Referencia de diseño criptográfico de bóveda; GPL-3.0. |
| [prophidious/lifeboat-photo-vault](https://github.com/prophidious/lifeboat-photo-vault) | 0 | Kotlin | MIT | 2026-10-29 | App que rescata fotos de Google Photos hacia un baúl local cifrado. | Ideas de importación masiva y reanudación de copias (F1); MIT. |
| [Lukmannudin/Veil](https://github.com/Lukmannudin/Veil) | 0 | Kotlin | sin licencia | 2026-12-21 | Proyecto Android nativo de bóveda de medios para ocultar/organizar/resguardar. | Referencia temprana de arquitectura de bóveda por medios; **ver LICENSE**. |
| [Kunzisoft/KeePassDX](https://github.com/Kunzisoft/KeePassDX) | 7.984 | Kotlin | GPL-3.0 | 2026-12-24 | Gestor de contraseñas y bóveda Android basado en KeePass (cifrado fuerte, biometría, auto-bloqueo). | Referencia de UX de desbloqueo, auto-bloqueo y gestión de claves (F2/F4); GPL-3.0. |
| [gitakoos/proton-photos](https://github.com/gitakoos/proton-photos) | 241 | Kotlin | GPL-3.0 | 2026-12-15 | Cliente no oficial de Proton Photos (fotos cifradas E2E). | Ideas de galería cifrada con miniaturas y sincronización opcional; GPL-3.0. |

**Lectura del bloque F:**
- Retro ya cumple el núcleo (AES-GCM con Keystore, blobs privados en `filesDir/vault`, reproducción vía cache cifrada, backup `.rmvault` con PBKDF2). Lo que falta es **UX y robustez**:
  - **“Mover al baúl”** con confirmación y borrado del original solo tras verificar SHA-256 (Photok es el modelo; `VaultRepository.addToVault(uri, deleteOriginal = true)` ya lo soporta).
  - **Streaming por chunks** para no duplicar canciones enteras en `cacheDir` (Calculator-Hide-Files).
  - **Doble factor / RASP** opcional (encrypted-files).
  - **Crypto-erase** al vaciar el baúl (ya sugerido en `04-baul-stats-scrobble.md`).
- Sobre `.Musica`: ningún repo usa una carpeta con punto como almacén del baúl; todos usan almacenamiento privado de la app o contenedor cifrado. Refuerza la decisión de mantener `filesDir/vault`.

---

## 7. Bloque G — Reproductor, biblioteca y UI (G1–G10, integración)
| Repositorio | ⭐ | Lenguaje | Licencia | Último push | Qué aporta | Uso en RetroMusicPlayer (ID) |
|---|---:|---|---|---|---|---|
| [RetroMusicPlayer/RetroMusicPlayer](https://github.com/RetroMusicPlayer/RetroMusicPlayer) | 5.452 | Kotlin | GPL-3.0 | 2026-12-01 | Upstream de RetroMusicPlayer (Material You, Media3). | Base del fork; no se toca la estética (regla G1–G3). GPL-3.0. |
| [MuntashirAkon/Metro](https://github.com/MuntashirAkon/Metro) | 1.621 | Kotlin | GPL-3.0 | 2024-06-13 · fork | Fork directo de RetroMusicPlayer (Metro) con cambios de UI y correcciones (último push 2024). | Referencia de qué hizo otro fork de la misma base (útil para migraciones/conflictos). GPL-3.0. |
| [MetrolistGroup/Metrolist](https://github.com/MetrolistGroup/Metrolist) | 16.695 | Kotlin | GPL-3.0 | 2026-12-26 | Cliente Material 3 de YouTube Music (Android/escritorio) con biblioteca local y online. | Referencia de UI Material 3 y de integración local+streaming (G2/G3). GPL-3.0. |
| [maxrave-dev/SimpMusic](https://github.com/maxrave-dev/SimpMusic) | 15.183 | Kotlin | GPL-3.0 | 2026-12-25 | App multiplataforma con YouTube Music, letras, caché y muchas funciones de reproductor. | Referencia de paridad funcional y de páginas de artista/álbum (G4/letras). GPL-3.0. |
| [z-huang/InnerTune](https://github.com/z-huang/InnerTune) | 6.171 | Kotlin | GPL-3.0 | 2025-11-13 | Cliente YouTube Music Material 3 (predecesor de la familia OuterTune/Metrolist). | Referencia de arquitectura Compose/Media3 moderna; GPL-3.0. |
| [OuterTune/OuterTune](https://github.com/OuterTune/OuterTune) | 5.497 | Kotlin | GPL-3.0 | 2026-10-12 | Reproductor Material 3 con archivos locales + YouTube Music, descargas, sincronización. | Referencia de convivencia local/streaming y caché; GPL-3.0 (poco activo). |
| [rukamori/ArchiveTune](https://github.com/rukamori/ArchiveTune) | 9.729 | Kotlin | GPL-3.0 | 2026-12-21 | Reproductor “cute” con archivos locales y YouTube Music, en desarrollo activo. | Referencia de UI actual y features de biblioteca; GPL-3.0. |
| [ItzSkyeYT/InterTune](https://github.com/ItzSkyeYT/InterTune) | 282 | Kotlin | GPL-3.0 | 2026-12-26 | Cliente YouTube Music con recomendaciones que aprenden en el dispositivo, casting y más. | Idea de “recomendaciones on-device” (DJ-B3) para la parte online; GPL-3.0. |
| [yuuichi-s/AsterTune](https://github.com/yuuichi-s/AsterTune) | 65 | Kotlin | GPL-3.0 | 2026-12-26 · fork | Fork de OuterTune con archivos locales + YouTube Music. | Referencia de fork reciente sobre la misma familia (GPL-3.0). |
| [Clash-Projects/LastWave-Native](https://github.com/Clash-Projects/LastWave-Native) | 7.848 | Kotlin | GPL-3.0 | 2026-12-26 | Cliente YouTube Music con Liquid Glass, reproducción bit-perfect y **Automix**. | Referencia de automix y reproducción de alta calidad (DJ-A1/J); GPL-3.0. |
| [OxygenCobalt/Auxio](https://github.com/OxygenCobalt/Auxio) | 4.624 | Kotlin | GPL-3.0 | 2026-12-15 | Reproductor local Android minimalista y rápido, con biblioteca por MediaStore, orden avanzado y ecualizador. | Referencia de biblioteca/orden/filtros y de rendimiento (G4/G8); GPL-3.0. |
| [FoedusProgramme/Gramophone](https://github.com/FoedusProgramme/Gramophone) | 2.459 | Kotlin | GPL-3.0 | 2026-12-24 | Reproductor local con Media3 + Material 3, letras, etiquetas, vista artista/álbum, estética limpia. | Referencia de UI y de pantallas de biblioteca (G3/G4); GPL-3.0. |
| [PixelPlayerHQ/PixelPlayer](https://github.com/PixelPlayerHQ/PixelPlayer) | 7.164 | Kotlin | GPL-3.0 | 2026-12-25 | Reproductor local privacy-first con Material 3 Expressive, búsquedas online opt-in y autoalojados. | Referencia de UI expresiva y features offline-first (G3); GPL-3.0. |
| [cromaguy/Rhythm](https://github.com/cromaguy/Rhythm) | 1.202 | Kotlin | GPL-3.0 | 2026-12-09 | Reproductor Android privacy-first con features de biblioteca y estadísticas. | Referencia de ideas de stats/UI (D/G); GPL-3.0. |
| [pakka-papad/Zen](https://github.com/pakka-papad/Zen) | 248 | Kotlin | MIT | 2025-01-26 | Reproductor Material You Android (poco activo). | Referencia de UI; MIT. |
| [anandnet/Harmony-Music](https://github.com/anandnet/Harmony-Music) | 3.087 | Dart | GPL-3.0 | 2025-12-08 | App Flutter de streaming musical con búsqueda y descargas. | Referencia de multi-proveedor online; GPL-3.0. |
| [xuneta/SpotPlayer](https://github.com/xuneta/SpotPlayer) | 11 | Java | MIT | 2026-12-11 | Reproductor local Android estilo Spotify, APK <1 MB, MediaStore. | Referencia de peso mínimo y UX; MIT. |
| [prodypro-mi2009/LocalPlayer](https://github.com/prodypro-mi2009/LocalPlayer) | 12 | Kotlin | GPL-3.0 | 2026-12-21 | Reproductor local Android con **yt-dlp integrado, ReplayGain (EBU R128) y letras**. | Referencia directa de Y + ReplayGain + letras en un player local; GPL-3.0. |
| [Mylittlestories/AuraPlay](https://github.com/Mylittlestories/AuraPlay) | 3 | Kotlin | GPL-3.0 | 2026-09-14 | Reproductor “audiófilo” Material 3. | Ideas de audio de calidad y UI; GPL-3.0. |
| [Whales-Team/LoudnessPlayer](https://github.com/Whales-Team/LoudnessPlayer) | 3 | Kotlin | MIT | 2026-08-12 | Reproductor MP3 con **normalización EBU R128**. | Referencia para loudness (DJ-A2); MIT. |
| [android/nowinandroid](https://github.com/android/nowinandroid) | 22.240 | Kotlin | Apache-2.0 | 2026-12-26 | App de referencia oficial de Android con Compose, modularización, offline-first y pruebas. | Patrones de arquitectura/UI modernos para nuevas pantallas (G); Apache-2.0. |
| [androidx/media](https://github.com/androidx/media) | 3.144 | Java | Apache-2.0 | 2026-12-24 | Media3/ExoPlayer (ya usado por Retro). | Documentación/extensiones para MediaSession, datos y descarga (G1/G2); Apache-2.0. |
| [material-components/material-components-android](https://github.com/material-components/material-components-android) | 17.510 | Java | Apache-2.0 | 2026-12-23 | Componentes Material Design Android. | Soporte de UI (en mantenimiento); Apache-2.0. |

**Lectura del bloque G:**
- Retro ya es un reproductor maduro; el valor está en **patrones de UI** (Gramophone/PixelPlayer/Auxio para biblioteca y orden) y en **cómo integran funciones nuevas** (LocalPlayer: yt-dlp + ReplayGain + letras; LastWave/Resona: automix; SimpMusic: paridad de letras).
- Para la **integración mixta** definida en `05-ui-integracion.md` (acciones contextuales + reproductor/cola + herramientas), ninguno de estos repos usa una grilla de 5 botones: todos meten las funciones en menús contextuales y en la pantalla “Ahora suena”.

---

## 8. Bloque J — DJ IA, motor de audio y DSP (DJ-A/B/C/D)
| Repositorio | ⭐ | Lenguaje | Licencia | Último push | Qué aporta | Uso en RetroMusicPlayer (ID) |
|---|---:|---|---|---|---|---|
| [mixxxdj/mixxx](https://github.com/mixxxdj/mixxx) | 7.606 | C++ | ver LICENSE | 2026-12-25 | Suite DJ de escritorio open source: beatgrid, detección de BPM/key, análisis, efectos, Auto DJ y motor de audio. | Referencia de arquitectura de DJ y de análisis (BPM, key, loudness, cue points). Licencia según LICENSE (GPL-2.0): solo ideas. |
| [FixPlot/Resona](https://github.com/FixPlot/Resona) | 4 | Kotlin | GPL-3.0 | 2026-12-23 | Reproductor local Android con motor **DSP C++ 64-bit**, **Auto-Mix DJ**, letras sincronizadas por sílaba y gráficos ListenBrainz. | El proyecto open source más cercano al DJ IA completo en Android. GPL-3.0 (compatible: portar Auto-Mix y DSP es viable). |
| [sauravverse1-ship-it/PikaDJ](https://github.com/sauravverse1-ship-it/PikaDJ) | 2 | Kotlin | GPL-3.0 | 2026-12-21 | Reproductor Android con **AI Auto-DJ Party Mixer** y hooks. | Referencia reciente de auto-mezcla y transiciones; GPL-3.0. |
| [Yigder/Prism](https://github.com/Yigder/Prism) | 1.100 | Kotlin | GPL-3.0 | 2026-12-19 | Cliente YouTube Music con **letra palabra por palabra, traducción y pronunciación**, mixes on-device, Replay/Rewind y radio. | Referencia de mixes on-device (DJ-B3) y de letra bilingüe (traducción de letras). GPL-3.0. |
| [drewk312/VantaMusic](https://github.com/drewk312/VantaMusic) | 71 | — | ver LICENSE | 2026-12-26 | Reproductor Android con **DJ con IA en vivo**, Dolby Atmos, radio por género. | Referencia de UX de “DJ en vivo” y radio continua; **ver LICENSE** (no declarada). |
| [kjetilhoem/beatsense](https://github.com/kjetilhoem/beatsense) | 0 | Kotlin | MIT | 2026-03-17 | Detección de **BPM y tonalidad en tiempo real en Kotlin puro** (Jetpack Compose). | Reutilizable (MIT) para DJ-A2 si se quiere evitar JNI/MediaCodec; comparar precisión con `AudioDspAnalyzer`. |
| [pepperonas/bpbel](https://github.com/pepperonas/bpbel) | 0 | Kotlin | MIT | 2026-07-03 | Detección de BPM y decibelios en tiempo real con UI Material 3 Expressive. | Idea de UI de medición en vivo; MIT. |
| [ginkage/BpmDetect](https://github.com/ginkage/BpmDetect) | 0 | Java | sin licencia | 2021-11-11 | App Android basada en algoritmo de detección de BPM de Marco Ziccardi. | Referencia algorítmica simple (Java); **ver LICENSE**. |
| [aubio/aubio](https://github.com/aubio/aubio) | 3.834 | C | GPL-3.0 | 2026-04-10 | Librería C de análisis de audio: onsets, pitch, BPM, MFCC, beat tracking. | Referencia de DSP de under-the-hood de DJ-A2/DJ-A4; GPL-3.0 (se puede evaluar JNI). |
| [MTG/essentia](https://github.com/MTG/essentia) | 3.870 | C++ | AGPL-3.0 | 2026-11-18 | Librería C++/Python de análisis musical: BPM, tonalidad, loudness, danceability, mood y extractores de alto nivel. | Referencia de features musicales; AGPL-3.0 (solo ideas o uso como herramienta de investigación). |
| [librosa/librosa](https://github.com/librosa/librosa) | 10.469 | Python | ISC | 2026-12-22 | Librería Python de análisis de audio (beats, tempo, espectrogramas, MFCC). | Referencia para validar algoritmos offline; ISC. |
| [stenzek/soundtouch](https://github.com/stenzek/soundtouch) | 5 | C++ | LGPL-2.1 | 2024-10-01 | Fork de SoundTouch: time-stretch y pitch-shift de audio. | Idea para crossfade y transición sin cortar beat (DJ-A1); LGPL-2.1 (usar como librería). |
| [breakfastquay/rubberband](https://github.com/breakfastquay/rubberband) | 835 | C++ | GPL-2.0 | 2026-12-24 | Librería de time-stretch/pitch-shift de alta calidad (offline y tiempo real). | Referencia de calidad para mezclas; GPL-2.0-only → no copiar en GPLv3 sin revisar compatibilidad. |
| [facebookresearch/faiss](https://github.com/facebookresearch/faiss) | 42.182 | C++ | MIT | 2026-12-24 | Librería de búsqueda de vecinos más cercanos y clustering sobre vectores densos. | Referencia si DJ-B3 pasa a embeddings de audio/letras (CLAP/MERT); MIT. |
| [nmslib/hnswlib](https://github.com/nmslib/hnswlib) | 5.384 | C++ | Apache-2.0 | 2026-09-15 | HNSW header-only para búsqueda aproximada de vecinos. | Alternativa liviana a FAISS para similitud a escala mediana; Apache-2.0. |
| [arthenica/ffmpeg-kit](https://github.com/arthenica/ffmpeg-kit) | 5.859 | C | LGPL-3.0 | 2026-07-02 · archivado | FFmpeg Kit (archivado en 2026): extracción/decodificación de audio y conversión. | Referencia de conversión/decodificación; LGPL-3.0. Reemplazado por ffmpeg-kit-next. |
| [arthenica/ffmpeg-kit-next](https://github.com/arthenica/ffmpeg-kit-next) | 228 | C | LGPL-3.0 | 2026-12-25 | Continuación oficial de FFmpegKit (sin paquetes Maven publicados según el análisis). | Idea para decodificar FLAC/Opus/ALAC en DSP nativo (J); LGPL-3.0. |

**Lectura del bloque J:**
- Retro ya tiene lo determinista (BPM/loudness por DSP y tags, anti-fatiga, planificador por momento del día, clustering, narración de bloques, controles en vivo, TTS del sistema/ElevenLabs opt-in).
- Lo que los repos aportan para **mejorar el DJ**:
  - **Resona** (GPL-3.0): la mejor referencia de automix + DSP en Android; su engine C++ no está incorporado a Retro.
  - **beatsense** (MIT): BPM/key en Kotlin puro, sin JNI.
  - **Prism** (GPL-3.0): mixes on-device y letra con traducción.
  - **essentia/librosa/aubio**: qué features calcular y cómo.
- **Lo que no existe:** un DJ IA local “todo en uno” con voz neuronal, narración y mezcla adaptativa; Retro está cerca en reglas y le falta la parte de audio (crossfade adaptativo, Auto-Mix real) y el TTS neuronal (ver bloque siguiente).

---

## 9. Bloque J.LLM — LLM local, inferencia y voz (DJ-LLM, DJ-V, STT)
| Repositorio | ⭐ | Lenguaje | Licencia | Último push | Qué aporta | Uso en RetroMusicPlayer (ID) |
|---|---:|---|---|---|---|---|
| [llamatik/Llamatik](https://github.com/llamatik/Llamatik) | 259 | Kotlin | ver LICENSE | 2026-12-23 | SDK Kotlin Multiplatform para correr GGUF en Android/iOS/Desktop/WASM con una API (`LlamaBridge`, `WhisperBridge`), publicado en Maven `com.llamatik:core`; ganador de beca Kotlin 2026. | Alternativa/superconjunto de `llama-android` para DJ-LLM y para traducción con LLM local. **Ver LICENSE** (GitHub no declara SPDX clear). |
| [shubham0204/SmolChat-Android](https://github.com/shubham0204/SmolChat-Android) | 947 | Kotlin | Apache-2.0 | 2026-12-23 | Chat offline con GGUF, STT, benchmarks de tokens/s y TTFT en Android (Kotlin). | Referencia de carga de modelos, medición de rendimiento y liberación de memoria (DJ-LLM); Apache-2.0. |
| [dineshsoudagar/local-llms-on-android](https://github.com/dineshsoudagar/local-llms-on-android) | 551 | Kotlin | MIT | 2026-12-21 | App Android con **servidor LLM local**, chat con texto/imagen/PDF/audio, STT offline y traducción offline de 27+ idiomas. | Referencia de traducción offline con LLM en Android y de API local; MIT. |
| [jegly/OfflineLLM](https://github.com/jegly/OfflineLLM) | 313 | Kotlin | ver LICENSE | 2026-12-26 | Chat on-device con cualquier GGUF vía llama.cpp, sin red. | Referencia de UI y gestión de modelos; **ver LICENSE**. |
| [nerve-sparks/iris_android](https://github.com/nerve-sparks/iris_android) | 301 | Kotlin | Apache-2.0 | 2025-02-01 | App Android para usar modelos GGUF/llama.cpp localmente. | Referencia de carga de modelos y chat; Apache-2.0. |
| [Dilivva/Inferkt](https://github.com/Dilivva/Inferkt) | 33 | C++ | MIT | 2025-06-25 · archivado | Binding llama.cpp para Kotlin Multiplatform (proyecto archivado). | Referencia histórica de API KMP; MIT. |
| [ffmpegkit-maintained/llama-android](https://github.com/ffmpegkit-maintained/llama-android) | 4 | C++ | ver LICENSE | 2026-12-01 | AAR prebuilt de llama.cpp para Android (el que usa Retro hoy). | Dependencia actual (DJ-LLM); ver LICENSE. |
| [mlc-ai/mlc-llm](https://github.com/mlc-ai/mlc-llm) | 23.643 | Python | Apache-2.0 | 2026-12-12 | Motor universal de despliegue de LLM con compilación ML (GPU/CPU móvil). | Referencia de optimización de inferencia; Apache-2.0. |
| [microsoft/onnxruntime](https://github.com/microsoft/onnxruntime) | 310 | C++ | MIT | 2026-12-26 | Runtime ONNX multiplataforma con ejecución en Android (NNAPI/XNNPACK). | Alternativa a TFLite para YAMNet/CLAP/TTS (C2, J); MIT. |
| [12ziyad/llmobi](https://github.com/12ziyad/llmobi) | 14 | Kotlin | Apache-2.0 | 2026-10-31 | “App store” de LLMs locales para Android sobre llama.cpp. | Referencia de catálogo/descarga de modelos (DJ-PACK); Apache-2.0. |
| [prathamngundikere/LLM-Inference-on-Android](https://github.com/prathamngundikere/LLM-Inference-on-Android) | 4 | Kotlin | BSD-3-Clause | 2025-03-31 | Demostración de inferencia LLM local en Android. | Referencia mínima de integración; BSD-3-Clause. |
| [tdcolvin/MediaPipeDemoAndroid](https://github.com/tdcolvin/MediaPipeDemoAndroid) | 23 | Kotlin | sin licencia | 2026-11-20 | Demo de inferencia multimodal con MediaPipe (Gemma 3n) en Android. | Alternativa a llama.cpp vía MediaPipe LLM Inference (DJ-LLM); **ver LICENSE**. |
| [k2-fsa/sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) | 16.898 | C++ | Apache-2.0 | 2026-12-25 | Kit C++/Java/Kotlin de STT, TTS, diarización y VAD on-device (sherpa-onnx) con modelos Piper/Kokoro/Kitten y bindings Android. | La pieza que falta para **DJ-V-B** (TTS neuronal real en Android con `.so` arm64) y para STT local; Apache-2.0. |
| [HayaiApp/HayaiTTS](https://github.com/HayaiApp/HayaiTTS) | 125 | Kotlin | ver LICENSE | 2026-12-21 | Motor TTS neuronal offline para Android que **se registra como reemplazo del TTS del sistema**: 600+ voces de 7 familias (Piper, Kokoro, Kitten, etc.) sobre sherpa-onnx. | Referencia directa de DJ-V-B y de cómo empaquetar voces/descargarlas; **ver LICENSE** (no declarada). |
| [CodeBySonu95/VoxSherpa-TTS](https://github.com/CodeBySonu95/VoxSherpa-TTS) | 345 | Java | GPL-3.0 | 2026-12-25 | Motor TTS neuronal offline Android con Sherpa-ONNX. | Alternativa GPL-3.0 a HayaiTTS (compatible con Retro). |
| [siva-sub/NekoSpeak](https://github.com/siva-sub/NekoSpeak) | 244 | C++ | MIT | 2026-12-09 | TTS offline Android con Kokoro, KittenTTS, Pocket-TTS integrado al servicio de TTS. | Referencia de voces y modelo de integración; MIT. |
| [jing332/SherpaOnnxTtsEngineAndroid](https://github.com/jing332/SherpaOnnxTtsEngineAndroid) | 74 | Kotlin | sin licencia | 2025-03-15 | Motor TTS Android basado en Sherpa-ONNX. | Referencia de implementación de `TextToSpeechService`; **ver LICENSE**. |
| [rhasspy/piper](https://github.com/rhasspy/piper) | 11.355 | C++ | MIT | 2025-08-26 · archivado | TTS neuronal Piper (modelos ONNX), proyecto original ya archivado. | Modelos de voz para Sherpa-ONNX; MIT. |
| [hexgrad/kokoro](https://github.com/hexgrad/kokoro) | 11.042 | JavaScript | Apache-2.0 | 2025-08-06 | Modelo TTS Kokoro 82M y pesos. | Voces de calidad para DJ-V-B vía sherpa-onnx; Apache-2.0. |
| [alphacep/vosk-api](https://github.com/alphacep/vosk-api) | 15.340 | Jupyter Notebook | Apache-2.0 | 2026-12-15 | Reconocimiento de voz offline (Vosk) para Android y más. | Alternativa local para DJ-V-STT si no se quiere el STT del sistema; Apache-2.0. |
| [alphacep/vosk-android-demo](https://github.com/alphacep/vosk-android-demo) | 1.066 | Java | Apache-2.0 | 2025-12-08 | Demo Android de Vosk. | Referencia de integración de STT local; Apache-2.0. |
| [vilassn/whisper_android](https://github.com/vilassn/whisper_android) | 700 | C++ | MIT | 2026-12-10 | Whisper offline en Android con TFLite. | STT más preciso (aunque más pesado) para transcribir/comandos; MIT. |
| [ggml-org/whisper.cpp](https://github.com/ggml-org/whisper.cpp) | 56.463 | C++ | MIT | 2026-12-11 | Whisper en C/C++ (base de STT local). | Referencia para STT; MIT. |
| [ElishaAz/Sayboard](https://github.com/ElishaAz/Sayboard) | 593 | Kotlin | GPL-3.0 | 2025-07-01 | Teclado de voz offline Android con Vosk. | Referencia de UX de dictado local; GPL-3.0. |
| [kaisoapbox/kaiboard](https://github.com/kaisoapbox/kaiboard) | 21 | Kotlin | BSD-3-Clause | 2025-02-22 | Teclado Android para reconocimiento de voz offline con Whisper. | Referencia de STT en teclado (DJ-V-STT); BSD-3-Clause. |
| [ccoreilly/LocalSTT](https://github.com/ccoreilly/LocalSTT) | 111 | Java | GPL-3.0 | 2022-01-19 | Servicio de reconocimiento de voz Android usando Vosk/DeepSpeech. | Referencia de integración como `RecognitionService`; GPL-3.0. |
| [ggml-org/llama.cpp](https://github.com/ggml-org/llama.cpp) | 140.729 | C++ | MIT | 2026-12-26 | Motor de inferencia LLM en C/C++ (base de todo lo anterior). | Referencia de cuantización, KV cache y rendimiento (DJ-LLM); MIT. |

**Lectura del bloque J.LLM/J.V:**
- **DJ-LLM:** Retro ya funciona con `llama-android` + Qwen 0.5B/1.5B. **Llamatik** y **SmolChat** son las mejores referencias si se quiere migrar a un SDK mantenido con Whisper y medición de rendimiento en Maven.
- **DJ-V-B (TTS neuronal):** Retro ya empaqueta **sherpa-onnx 2.0.4** y assets Piper en español; falta validar la síntesis real en dispositivo. Las referencias HayaiTTS/VoxSherpa-TTS siguen siendo opciones de investigación, no estado actual.
- **STT:** el del sistema ya alcanza para los comandos push-to-talk; Vosk/Whisper son para ir más allá (manos libres, offline total).

---

## 10. Bloque Y — Descarga de música desde YouTube (Y1)
| Repositorio | ⭐ | Lenguaje | Licencia | Último push | Qué aporta | Uso en RetroMusicPlayer (ID) |
|---|---:|---|---|---|---|---|
| [TeamNewPipe/NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) | 2.136 | Java | GPL-3.0 | 2026-12-22 | Extractor de datos de YouTube y +1000 servicios (búsqueda, streams, subtítulos) sin API key. | Ya integrado en Retro para **búsqueda** (Y1). GPL-3.0. No sirve para descargar por sí solo. |
| [TeamNewPipe/NewPipe](https://github.com/TeamNewPipe/NewPipe) | 41.628 | Java | GPL-3.0 | 2026-12-22 | Cliente Android que usa NewPipe Extractor y descarga streams (muxer propio). | Referencia de cómo convertir `StreamInfo` en stream descargable y muxear audio/video (Y1). GPL-3.0. |
| [yt-dlp/yt-dlp](https://github.com/yt-dlp/yt-dlp) | 218.426 | Python | Unlicense | 2026-12-22 | El downloader de referencia (Python) con extractores actualizados a diario. | Motor real que falta en `assets/yt-dlp/`; Unlicense. |
| [yausername/youtubedl-android](https://github.com/yausername/youtubedl-android) | 1.407 | Kotlin | GPL-3.0 | 2025-11-16 | Port Android de yt-dlp (Python embebido + Chaquopy/AAR) con librería lista para usar. | La vía más directa para **descarga real en dispositivo** (Y1); GPL-3.0. |
| [sapher/youtubedl-java](https://github.com/sapher/youtubedl-java) | 172 | Java | WTFPL | 2021-02-07 | Wrapper Java para el binario/script youtubedl. | Alternativa de integración Java; WTFPL (2021, viejo). |
| [JunkFood02/Seal](https://github.com/JunkFood02/Seal) | 31.990 | Kotlin | GPL-3.0 | 2026-12-25 | Descargador Android basado en **yt-dlp** (audio/video) con UI Compose, colas y conversión. | Referencia completa de integración yt-dlp + ffmpeg en Android; GPL-3.0. |
| [CxAxin/Seal](https://github.com/CxAxin/Seal) | 2 | Kotlin | GPL-3.0 | 2026-10-31 | Fork de Seal con **QuickJS** embebido para actualizar extractores de YouTube al vuelo. | Idea clave para Y1: usar QuickJS/yt-dlp actualizable sin actualizar el APK; GPL-3.0. |
| [Kaos599/Maglev](https://github.com/Kaos599/Maglev) | 1.755 | TypeScript | GPL-3.0 | 2026-12-26 | Descargador Android multi-fuente (torrent, video) con UI. | Referencia de gestor de descargas y cola; GPL-3.0. |
| [devgalib/QuickTube](https://github.com/devgalib/QuickTube) | 38 | Kotlin | GPL-3.0 | 2026-12-21 | Descargador Android de YouTube y 1800 sitios con navegador interno. | Referencia de UX de búsqueda+descarga en una app; GPL-3.0. |
| [Shabinder/SpotiFlyer](https://github.com/Shabinder/SpotiFlyer) | 11.343 | Kotlin | GPL-3.0 | 2024-10-06 | Descargador multiplataforma (Spotify/Gaana/YouTube Music) en Kotlin Multiplatform; sin push desde 2024. | Referencia de arquitectura multiplataforma y extractores; GPL-3.0. |

**Lectura del bloque Y:**
- El problema actual de Y1 no es búsqueda (NewPipe ya funciona) sino **descarga real**: `assets/yt-dlp/` está vacío. Los repos muestran que la solución estándar en Android es **youtubedl-android** (yt-dlp embebido) o **yt-dlp + ffmpeg** con actualización de extractores (Seal/CxAxin).
- **Riesgo:** YouTube cambia y los extractores necesitan actualización; `QuickJS`/actualización remota es la lección de CxAxin/Seal. También hay que revisar ToS y uso personal (la app no va a tienda).

---

## 11. Bloque I — Infraestructura y pruebas
| Repositorio | ⭐ | Lenguaje | Licencia | Último push | Qué aporta | Uso en RetroMusicPlayer (ID) |
|---|---:|---|---|---|---|---|
| [ReactiveCircus/android-emulator-runner](https://github.com/ReactiveCircus/android-emulator-runner) | 1.327 | TypeScript | Apache-2.0 | 2026-12-16 | GitHub Action para emular Android en CI con KVM. | Alternativa a la prueba en dispositivo físico si algún día se quiere instrumentación en CI; Apache-2.0. |

**Lectura:** el flujo actual (CI en `FisioMirror/RetroMusicPlayer-build` + pruebas en Poco por ADB) no necesita más; el emulador no corre en este entorno proot y los tests instrumentados están bloqueados por la resolución del plugin Gradle (I3).

---

## 12. Huecos: funciones del inventario sin repo open source que las resuelva

| Función del inventario | Qué existe | Por qué no alcanza |
|---|---|---|
| **A. Equivalente open source de Automatic Tag Editor** | Metadator (AGPL), Lyrico (Apache-2.0), Music Tag/`musictag-android` | La app original es cerrada; no hay repo con su flujo exacto de identificación + edición masiva + revisión. Hay que replicar con el análisis de `docs/APK_NOTES.md` y la UX de Metadator/Lyrico. |
| **Traducción de letras on-device preservando LRC** | RTranslator, Opus-MT, ivLyrics, Melisma, openlrc | Ninguno hace “LRC sincronizado → LRC traducido bilingüe con timestamps intactos y caché por hash” en Android con LLM local. Es diseño propio (`06-traduccion-letras.md`). |
| **DJ IA local integral con voz neuronal** | Resona, Prism, LastWave, VantaMusic, HayaiTTS/sherpa-onnx | No hay una app open source que combine curaduría por bloques + narración + TTS neuronal + mezcla adaptativa en Android. Retro ya tiene casi todo menos el TTS neuronal y el Auto-Mix real. |
| **Baúl de música cifrado con reproducción privada y stats separadas** | Photok, Calculator-Hide-Files, encrypted-files | Son baúles de fotos/videos/documentos; ninguno integra reproducción de audio con ExoPlayer, MediaSession aislada y stats separadas. Retro ya lo tiene (F1–F6). |
| **Wrapped nativo Android para biblioteca local** | LastStats, Tempo, playtrail, navidrome-wrapped | Todos dependen de Last.fm/Navidrome/servicios; Retro ya tiene D2/D5 propio y puede inspirarse en las tarjetas. |
| **C3 reconocimiento del entorno (micrófono)** | android-vad, Panako, SoundRecognition | Piezas sueltas, no un flujo “escuchá la escena y bajá el volumen con fade” como el spec del usuario. |
| **Deduplicación por huella integrada al reproductor** | dejavu, SongRec, MusicAutoTagger | Muchos scripts/herramientas; ninguno dentro de un reproductor Android con UI de cuarentena e informe. Retro ya tiene C4. |

---

## 13. Top 15 recomendaciones transversales (para priorizar)

| # | Repo | Por qué | Licencia |
|---|---|---|---|
| 1 | **Replica0110/Lyrico** | TagLib nativo + plugins QuickJS + letras/traducción/portada + lote/renombrado: casi todo A/B/H en un solo lugar. | Apache-2.0 |
| 2 | **leonlatsch/Photok** | Modelo completo de baúl: importar→verificar→borrar original, biometría, backup cifrado, ocultar ícono. | Apache-2.0 |
| 3 | **kawaiiDango/pano-scrobbler** | Compatibilidad E1 (broadcasts/MediaSession) y UX de scrobbling probada en años. | GPL-3.0 |
| 4 | **FixPlot/Resona** | Auto-Mix DJ + DSP C++ en Android, GPL compatible. | GPL-3.0 |
| 5 | **niedev/RTranslator** | Traducción offline en Android con modelos administrables (sin copiar el modelo NLLB). | Apache-2.0 |
| 6 | **Yigder/Prism** | Letra palabra por palabra con traducción + mixes on-device. | GPL-3.0 |
| 7 | **k2-fsa/sherpa-onnx** (+ HayaiTTS) | TTS neuronal Android real (desbloquea DJ-V-B) y STT local. | Apache-2.0 |
| 8 | **BobbyESP/Metadator** | Mejor UX de tag editor para replicar el flujo de Automatic Tag Editor (solo ideas). | AGPL-3.0 |
| 9 | **lux032/MusicAutoTagger** | Huella + MusicBrainz + organización automática (MIT). | MIT |
| 10 | **knighthat/scrobble** | Cola de scrobble KMP/ListenBrainz/Last.fm (referencia E4). | Apache-2.0 |
| 11 | **yausername/youtubedl-android** (+ yt-dlp/Seal) | Descarga real de YouTube en Android (Y1). | GPL-3.0 |
| 12 | **kjetilhoem/beatsense** | BPM/key en Kotlin puro para DJ-A2. | MIT |
| 13 | **Clash-Projects/LastWave-Native** / **LocalPlayer** | Automix y reproductor local con yt-dlp + ReplayGain + letras. | GPL-3.0 |
| 14 | **gkonovalov/android-vad** | VAD offline para C3 y recortes inteligentes. | MIT |
| 15 | **Llamatik** / **SmolChat-Android** | Inferencia local mantenida en Maven/Kotlin para DJ-LLM y traducción. | Revisar LICENSE / Apache-2.0 |

---

## 14. Fuentes y datos crudos

- Datos verificados (183 repos, consultados el 26-dic-2026): `/tmp/opencode/ghsearch/verified.json`.
- READMEs descargados (unos 60): `/tmp/opencode/ghsearch/readmes.json`.
- Resultados de búsqueda: `/tmp/opencode/ghsearch/results*.json`.
- Informes relacionados: `01-tags-letras.md`, `02-identificacion.md`, `03-dj-ia.md`, `04-baul-stats-scrobble.md`, `05-ui-integracion.md`, `06-traduccion-letras.md`.
- APK de Automatic Tag Editor: `docs/APK_NOTES.md`.
