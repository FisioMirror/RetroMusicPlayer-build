# Investigación DJ IA — RetroMusicPlayer

> Investigación histórica. Las reglas vigentes están en `PROJECT_RULES.md`; Piper/sherpa-onnx ya está empaquetado y la decisión de EQ interno está reabierta.

**Fecha:** 26-dic-2026 · **Autor:** investigador técnico (subagente) · **Alcance:** solo informe, sin modificar código.
**Base de diseño:** `docs/DJ_IA_PLAN.md` y `docs/AUDIT_FEATURES.md` (auditoría 21-dic-2026, rama `dev`).
**Hardware objetivo:** Poco X4 Pro, 8 GB de RAM **física** (el swap no cuenta como RAM de cómputo), CPU/NEON sin Vulkan, solo `arm64-v8a` para el motor nativo actual.
**Entregable:** este documento (`docs/research/03-dj-ia.md`), con secciones por ID de función, tablas, links verificables y un top 12 de recomendaciones priorizadas por impacto/esfuerzo.

> **Regla de enlaces:** solo se incluyen URLs comprobadas (GitHub API, sonatype.com, ai.google.dev, essentia.upf.edu, newsroom.spotify.com, support.apple.com, arxiv.org). Ningún enlace se inventó. Los tokens/secretos (p. ej. `GITHUB_TOKEN`, `ELEVENLABS_API_KEY` en `secrets.env`) no se reproducen ni se imprimen.

---

## 0. Metodología y fuentes

Se consultaron, en este orden:

1. **Diseño vigente del repo:** `docs/DJ_IA_PLAN.md` (roadmap A/B/C por función), `docs/AUDIT_FEATURES.md` (veredicto ✅/🚧 por ID, commits y runs de CI), `FEATURE_INVENTORY.md` (sección «J. DJ IA»), y el árbol fuente bajo `app/src/main/java/code/name/monkey/retromusic/service/djia/` (40 archivos Kotlin + tests).
2. **Repos open source y librerías Android:** verificación vía GitHub API (con token de `secrets.env`, no reproducido) y Maven Central / Sonatype.
3. **Referentes comerciales:** Spotify AI DJ (newsroom.spotify.com), Apple Music AutoMix (support.apple.com), y descripciones públicas de djay/Algoriddim, Rekordbox, Serato, Engine DJ, Plexamp, Symfonium, Poweramp, Musicolet, YouTube Music y SoundCloud.
4. **Limitaciones de hardware:** especificaciones del Poco X4 Pro y hallazgos del plan (RAM física vs swap, solo `arm64-v8a`, minSdk 24 del APK vs minSdk 28 de MediaPipe Tasks Audio).

Todos los enlaces de esta sección fueron resueltos con HTTP 200 antes de citarse.

---

## 1. Panorama del diseño actual (qué ya existe)

RetroMusicPlayer ya tiene una base DJ IA implementada y cableada, organizada en planes A (ambicioso/LLM), B (intermedio) y C (mínimo en APK):

| Componente | Archivo fuente | Función | Estado (auditoría) |
|---|---|---|---|
| `LlmPackManager` | `service/djia/LlmPackManager.kt` | Descarga, verificación (tamaño + SHA-256), borrado con confirmación del pack GGUF a `filesDir/models/` | ✅ `DJ-PACK` |
| `LlmPackConfig` | `service/djia/LlmPackConfig.kt` | Catálogo de URLs/tamaños/hashes de Qwen 1.5B, Gemma 3 1B (espejo bartowski) y Qwen 0.5B (fallback) | ✅ |
| `LlmDjAdapter` | `service/djia/LlmDjAdapter.kt` | Adaptador LLM local con llama.cpp/JNI (AAR `dev.ffmpegkit-maintained:llama-android:0.1.1`), carga lazy, liberación en `onBackground`, fallback a `DjIaEngine` | ✅ `DJ-LLM-A/B` |
| `DjIaEngine` | `service/djia/DjIaEngine.kt` | Motor determinista: `analyzeLyrics`, `detectVersion`, `buildMix` (anti-fatiga), `sessionTitle`, `applyLiveCommand` | ✅ `DJ-LLM-C` |
| `DjSessionActivity` | UI de sesión | Bloques (calentamiento/pico/cierre), Smart Mix con perfiles Gym/Madrugada/Enfoque/Fiesta, controles en vivo, campo de texto + STT push-to-talk | 🚧 `DJ-B1/B5/B6` |
| `TrackSimilarity` | `service/djia/TrackSimilarity.kt` | Similitud offline determinista (bpm/energía/mood/género/año, artista +0.10, álbum +0.05, ausentes = 0.5 neutral) | ✅ `DJ-B2/B3` |
| `LanguageHeuristic` | `service/djia/LanguageHeuristic.kt` | Detección de idioma por stopwords (es/en/pt/fr/it/de) | ✅ `DJ-B2` |
| `ArtistFatigueDecay` | `service/djia/ArtistFatigueDecay.kt` | Decaimiento temporal (últimas 6 h, vida media 2 h, escala 0.25) | 🚧 `DJ-B4` |
| `DayPartMixPlanner` | `service/djia/DayPartMixPlanner.kt` | Planificador por momento del día (franja → ánimo/energía/BPM) | 🚧 `DJ-B6` |
| `TasteProfile` | `service/djia/TasteProfile.kt` | Perfil de gustos a partir de `play_events` (últimos 90 días) | ✅ `DJ-D1` |
| `LibraryHealthScanner` | `service/djia/` | Radar de salud de biblioteca (solo lectura, nunca borra) | ✅ `DJ-D2` |
| `RescueSessionPlanner` | `service/djia/RescueSessionPlanner.kt` | Sesión de rescate guiada | ✅ `DJ-D3` |
| `CapsuleModel` / `CapsuleExportImport` | `service/djia/` | Modo Cápsula (export/import JSON local, sin nube) | ✅ `DJ-D4` |
| `AudioDspAnalyzer` | `service/djia/AudioDspAnalyzer.kt` | BPM por autocorrelación de onsets, loudness RMS→dBFS, energía 0..1 | 🚧 `DJ-A2` |
| `AudioPcmDecoder` | `service/djia/AudioPcmDecoder.kt` | Decodificación PCM (MediaCodec + MediaExtractor, hasta 20 s, 8 s deadline) | 🚧 `DJ-A2` |
| `SilenceDetector` / `SilenceEdgeMerger` | `service/djia/` | Detección de silencios y marcadores intro/outro | ✅ `DJ-A4` |
| `DjAdaptiveCrossfade` | `service/djia/` | Crossfade adaptativo cableado en `CrossFadePlayer`; escena ambiente aún pendiente | 🚧 `DJ-A1` |
| `DjVoiceCommands` | `service/djia/DjVoiceCommands.kt` | Parser puro de comandos de voz/texto (es/en) | 🚧 `DJ-B5/STT` |
| `AudioCluster` | `service/djia/AudioCluster.kt` | Clustering de audio para versiones/duplicados | ✅ `DJ-C2` |
| `AudioTagService` / `YamnetLabelMap` | `service/djia/` | Clasificador local YAMNet (MediaPipe `tasks-audio`, modelo descargable) | ✅ `DJ-C1` |
| Voz (DJ-V) | `DjVoiceElevenLabs`, `DjNoteGenerator`, `BlockNarratorLlm` | Stingers, nota del DJ, subtítulos; TTS sistema opt-in apagado; ElevenLabs desactivado | 🚧 `DJ-V-A…E/STT` |

**Pendientes críticos (gaps):** cálculo DSP de BPM/loudness para pistas sin tags (DJ-A2), validación en dispositivo del crossfade adaptativo y cableado de `AmbientSceneController` (DJ-A1), filtros por idioma ya hechos pero similitud vectorial/embeddings no (DJ-B3 Plan A), voz neuronal local no viable (Piper sin binarios Android), y todo el eje LLM depende de un pack que el usuario debe descargar opt-in.

---

## 2. Catálogo de librerías, SDKs y modelos open source

Todas las entradas tienen repo/link verificado. Licencia y notas relevantes para la integración en RetroMusicPlayer (GPL/AGPL son incompatibles o restrictivas para un APK propietario/privado; MIT/Apache/ISC/CC0 son las más seguras).

### 2.1 LLM local (motor de inferencia)

| # | Librería / SDK | Repo (verificado) | Licencia | Qué aporta a DJ IA | Nota de integración |
|---|---|---|---|---|---|
| L1 | llama.cpp | https://github.com/ggml-org/llama.cpp | MIT | Inferencia CPU de GGUF (Qwen, Gemma). Base del AAR actual. | Ya integrado vía `llama-android`. CPU/NEON, solo `arm64-v8a`, sin Vulkan en el build gratuito. |
| L2 | llama-android (AAR precompilado) | https://github.com/ffmpegkit-maintained/llama-android · https://central.sonatype.com/artifact/dev.ffmpegkit-maintained/llama-android/0.1.1 | NOASSERTION (ver LICENSE del AAR) | AAR lista para usar, sin NDK local, API 24+. `Llama.loadModel/complete/embed/releaseModel`. | El repo actual ya lo usa (`dev.ffmpegkit-maintained:llama-android:0.1.1`, verificado 21-dic-2026). minSdk 24 = sin `overrideLibrary`. |
| L3 | MediaPipe LLM Inference | https://ai.google.dev/edge/mediapipe/solutions/genai/llm_inference/android | Google | Gemma 2B / Phi-3 mini on-device, GPU delegate. | Exige **minSdk 28** (APK actual es 24). Solo como upgrade futuro si se sube el mínimo. |
| L4 | MLC-LLM | https://github.com/mlc-ai/mlc-llm · https://llm.mlc.ai/docs/deploy/android.html | Apache-2.0 | Compilación ML (MLC), GPU Vulkan/OpenCL, Android demo APK. | Más pesado de integrar; candidato si se necesita aceleración por GPU. |
| L5 | ONNX Runtime Mobile | https://github.com/microsoft/onnxruntime · https://onnxruntime.ai/docs/get-started/with-mobile.html | MIT | Ejecutar modelos ONNX (embeddings, clasificadores) en Android. | Útil para C1 (clasificador) y embeddings musicales, no para LLM generativo. |

### 2.2 Modelos GGUF (descargables, no quemados en el APK)

| # | Modelo | Repo / URL | Tamaño | Uso en DJ IA |
|---|---|---|---|---|
| M1 | Qwen2.5-1.5B-Instruct Q4_K_M | https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF | ~1,12 GB (PRIMARY_SIZE = 1_117_320_736) | Plan A: análisis de letras, nombres de sesión, explicaciones de mix. |
| M2 | Qwen2.5-0.5B-Instruct Q4_K_M | https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF | ~468 MB (FALLBACK_SIZE = 491_400_032) | Plan B: prompts ultracortos, JSON estricto, fallback por RAM. |
| M3 | Gemma 3 1B-it Q4_K_M (espejo bartowski) | https://huggingface.co/bartowski/google_gemma-3-1b-it-GGUF | ~769 MB | Alternativa al Plan A (repo oficial de Gemma está gated, HTTP 401). |

Los hashes SHA-256 están en `LlmPackConfig.kt` (verificados contra `X-Linked-Size`/`X-Linked-ETag` de HuggingFace).

### 2.3 STT (reconocimiento de voz, offline)

| # | Librería | Repo (verificado) | Licencia | Nota |
|---|---|---|---|---|
| S1 | whisper.cpp | https://github.com/ggml-org/whisper.cpp | MIT | Port de OpenAI Whisper en C/C++. Modelos `tiny`/`base`/`small` para STT rápido; `whisper-turbo` es una variante distilada más rápida. |
| S2 | Vosk (Android) | https://github.com/alphacep/vosk-android-demo · https://github.com/alphacep/vosk-api | Apache-2.0 | Reconocimiento offline 20+ idiomas, modelos ~40 MB para móvil. Alternativa sólida a whisper.cpp en Android. |
| S3 | Sherpa-ONNX | https://github.com/k2-fsa/sherpa-onnx | Apache-2.0 | STT + TTS + diarización con ONNXRuntime; Android, iOS, embedded. Soporta whisper y modelos propios. |

> **STT en RetroMusicPlayer:** ya hay push-to-talk visible y campo de texto (`DjVoiceCommands`, parser puro). Nunca escucha continua. STT offline es un extra condicionado a que compile sin red; de lo contrario, campo de texto con sugerencias.

### 2.4 TTS (síntesis de voz)

| # | Librería / servicio | Repo (verificado) | Licencia | Nota |
|---|---|---|---|---|
| T1 | Android TTS del sistema | — (API del sistema) | — | Ya integrado, opt-in, apagado por defecto. Voz robótica posible según motor instalado. |
| T2 | Piper | https://github.com/rhasspy/piper | MIT (archived) | TTS neuronal local rápido, pero **sin binarios Android / sin AAR**; se requeriría compilar nativo para arm64-v8a/armeabi-v7a. Descartado mientras no haya AAR mantenido (hallazgo del plan, verificado). |
| T3 | Kokoro (82M) | https://github.com/hexgrad/kokoro · HF: https://huggingface.co/hexgrad/Kokoro-82M | Apache-2.0 | Modelo abierto de 82 M params, buena calidad. No hay port oficial Android/Kotlin listo; requeriría ONNX Runtime + pipeline propio. |
| T4 | Sherpa-ONNX TTS | https://github.com/k2-fsa/sherpa-onnx | Apache-2.0 | TTS con ONNX en Android. Candidato más viable para TTS neuronal local si se compila limpio. |
| T5 | ElevenLabs API | — (servicio nube) | Propietario | Plan C de voz: solo con **API key del usuario en Preferencias**, desactivado por defecto, audio cacheado, nunca hardcodeado. |

> Regla del proyecto: **prohibida la voz robótica por defecto**. Selector en Apagado (Plan E: silencio + subtítulo/Nota del DJ opcional).

### 2.5 DSP: BPM, key, loudness, time-stretch

| # | Librería | Repo / web (verificado) | Licencia | Qué aporta |
|---|---|---|---|---|
| D1 | aubio | https://github.com/aubio/aubio · https://aubio.org | GPL-3.0 | Tempo, onset, pitch, beat tracking en C. Muy usado, pero **GPL-3.0** (copyleft fuerte: evaluar compatibilidad con el APK). |
| D2 | essentia | https://github.com/MTG/essentia · https://essentia.upf.edu | AGPL-3.0 | BPM, key, loudness (EBU R128), rhythm, MFCC. Extensa, pero **AGPL-3.0** restrictiva. |
| D3 | librosa (conceptos Python) | https://github.com/librosa/librosa · https://librosa.org | ISC | Referencia de algoritmos (beat_track, tempo, onset strength). No corre nativo en Android; sirve de referencia para portar a Kotlin/C++. |
| D4 | SoundTouch | https://github.com/stenzek/soundtouch · https://www.surina.net/soundtouch | — | Cambio de tempo/pitch/rate independiente. Útil para crossfade beat-matched y ajuste de tempo en DJ-A1. |
| D5 | Rubber Band | https://github.com/breakfastquay/rubberband · https://breakfastquay.com/rubberband/ | GPL-2.0 | Time-stretch y pitch-shift de alta calidad (LADSPA/LV2). **GPL-2.0**. |
| D6 | ffmpeg (ebur128 / loudnorm) | https://ffmpeg.org | — | Medición de loudness LUFS (EBU R128) y normalización. Referencia para loudness en tags/ReplayGain. |

> Nota: el repo ya tiene `AudioDspAnalyzer` (BPM por autocorrelación de onsets, loudness RMS→dBFS, energía 0..1) y `AudioPcmDecoder` (MediaCodec/MediaExtractor, hasta 20 s, 8 s deadline). Eso cubre DJ-A2 Plan C/B sin depender de librerías nativas GPL/AGPL.

### 2.6 Crossfade beat-matched y motores de DJ open source

| # | Proyecto | Repo / web (verificado) | Licencia | Qué aporta |
|---|---|---|---|---|
| X1 | Mixxx | https://github.com/mixxxdj/mixxx · https://mixxx.org | — | DJ software open source: beatmatch, detección de BPM/key, crossfade, Auto DJ, marcadores intro/outro, Albums continuos. Referencia de algoritmos de transición. |
| X2 | djay / Algoriddim | https://algoriddim.com/djay | Propietario | Referencia comercial: Neural Mix, automix AI, transición basada en BPM/key/energía. No es integrable (cerrado). |
| X3 | Rekordbox / Serato / Engine DJ | Rekordbox (Pioneer), Serato, Engine DJ (Denon) | Propietario | Referentes comerciales de análisis de pista (BPM, key, grid, cue points) y preparados de USB. |

### 2.7 Detección de silencios

No hay una única librería canónica; se implementa con umbrales de energía/RMS sobre PCM. El repo ya tiene `SilenceDetector` + `SilenceEdgeMerger` (Room v29, umbrales configurables, marcadores no destructivos, Regla 9: no borrar audio). Referencia: VAD de webrtc/Sherpa-ONNX o umbrales simples de RMS.

### 2.8 Embeddings musicales (para similitud offline y recomendación)

| # | Modelo | Repo / web (verificado) | Licencia | Dimensión / uso |
|---|---|---|---|---|
| E1 | CLAP (Contrastive Language-Audio Pretraining) | https://github.com/LAION-AI/CLAP | CC0-1.0 | Embedding audio+texto en espacio compartido. Zero-shot clasificación y búsqueda por texto. |
| E2 | Laion-CLAP | https://github.com/LAION-AI/CLAP | CC0-1.0 | Misma familia CLAP de LAION; modelos publicados en HuggingFace. |
| E3 | MERT | https://github.com/yizhilll/mert · HF: https://huggingface.co/m-a-p/MERT-v2-30s | Apache-2.0 | Representación general de audio musical (self-supervised). Paper: https://arxiv.org/abs/2306.00107. Muy grande para móvil. |
| E4 | MusiCNN | https://github.com/jordipons/musicnn | ISC | CNN para autoetiquetado de música (MTG). Buena para géneros/mood. |
| E5 | OpenL3 | https://github.com/marl/openl3 | MIT | Embedding profundo de audio (music/env). Referencia académica. |
| E6 | Discogs-EffNet | https://essentia.upf.edu/models.html · HF mirror: https://huggingface.co/Heyian/discogs-effnet-onnx | — | Embedding 1280-d entrenado en estilos Discogs (MTG-UPF). Usado por cosine.club (índice 1M+ tracks). Buen candidato para C1/C2. |
| E7 | VGGish / PANNs | (vía essentia / modelos públicos) | — | VGGish para eventos de audio; PANNs CNN14 LiteRT 162 MB fp16 (evalúado en el plan: **no apto por defecto**, requiere GPU delegate, XNNPACK rechaza fp16, 162 MB). |

### 2.9 Índices ANN y similitud offline

| # | Librería | Repo (verificado) | Licencia | Nota |
|---|---|---|---|---|
| N1 | FAISS | https://github.com/facebookresearch/faiss | MIT | Índice de búsqueda de semejanza para vectores denso. C++, Android posible pero pesado. |
| N2 | hnswlib | https://github.com/nmslib/hnswlib | MIT | HNSW (Hierarchical Navigable Small World), ligero y rápido. Buen candidato para Android. |
| N3 | Coseno en Room (actual) | `service/djia/TrackSimilarity.kt` | — | El repo ya usa scoring ponderado determinista en Room/Kotlin sin índice ANN. Suficiente para 1270 pistas; ANN solo si la biblioteca crece a miles. |

---

## 3. Cómo lo hacen los referentes comerciales

| Servicio | Enfoque DJ / automatización | Lección para RetroMusicPlayer |
|---|---|---|
| **Spotify AI DJ** | https://newsroom.spotify.com/2023-02-22/spotify-debuts-a-new-ai-dj-right-in-your-pocket/ y https://newsroom.spotify.com/2023-03-08/spotify-new-personalized-ai-dj-how-it-works/ | Personalización (tu gusto) + generativa (OpenAI) que guioniza el contexto cultural + TTS de la voz del DJ. Híbrido: curadores humanos + guionistas + IA. Lección: el LLM debe *explicar* por qué se mezcla cada pista, no solo elegirla. |
| **Apple Music AutoMix** | https://support.apple.com/guide/iphone/transition-songs-iphadf2fe1f4/ios | Transiciones dinámicas entre canciones del catálogo; ajusta el final de la canción rápida para que coincida con la lenta. Lección: crossfade debe ser consciente de tempo/energía, no solo un fade de volumen. |
| **djay / Algoriddim** | (comercial) Neural Mix, automix AI basado en BPM/key/energía, separación de pistas en tiempo real. | Referencia de separación de fuentes y mezcla inteligente; cerrado, no integrable. |
| **Rekordbox / Serato / Engine DJ** | (comerciales) Análisis de pista (BPM, key, grid, cue points, colores de energía), preparación de sesiones USB. | Referencia de metadatos de pista persistidos (como la tabla `dj_audio_features` del repo). |
| **Plexamp** | (comercial) Voltage DJ, transiciones, gapless, crossfade, biblioteca local + streaming. | Referencia de reproductor local con funciones de DJ. |
| **Symfonium / Poweramp / Musicolet** | (Android) Reproductores locales avanzados; crossfade, gapless, ecualización, colas. | Referencia de UX de reproductor Android; Poweramp tiene crossfade/gapless, Musicolet es offline-first. |
| **YouTube Music / SoundCloud** | (streaming) Mezclas/mixtapes automáticas por género/mood, recomendación basada en audio + interacción. | Referencia de smart mixes por estado de ánimo; requieren red, no aplicable offline-first. |

---

## 4. Análisis por ID de función (DJ-PACK … DJ-V-STT)

A continuación, cada ID con: qué es, estado actual, opciones A/B/C del plan, librerías/modelos recomendadas, cómo integrar con el código real y limitaciones en Poco X4 Pro.

### 4.1 DJ-PACK — Gestor de Pack DJ-LLM
**Qué es:** descarga/actualiza/borra el GGUF a `filesDir/models/`, verificación tamaño+SHA-256, `.part` atómico, borrado con confirmación.
**Estado:** ✅ implementado (`LlmPackManager`, `LlmPackConfig`, `DjIaSettingsFragment`/`pref_dj_ia.xml`).
**Recomendación:** mantener. No quemar el modelo en el APK (Regla 7, APK ~19,5 MB).
**Integración:** ya cableado en Preferencias → DJ IA; `LlmPackManager.installedPack()` / `installedFallbackPack()`.
**Poco X4 Pro:** ~1 GB (Plan A) o ~400 MB (Plan B) de almacenamiento; carga lazy; 1.5B solo si RAM libre ≥ 2,5 GB, 0.5B solo si ≥ 1,2 GB libres.

### 4.2 DJ-LLM-A (1.5B) y DJ-LLM-B (0.5B JSON)
**Qué es:** LLM local para análisis de letras, nombres de sesión y explicaciones de mix. Plan A: Qwen 1.5B Q4_K_M; Plan B: Qwen 0.5B Q4_K_M con JSON estricto (`mood`, `theme`, `title`).
**Estado:** ✅ código (`LlmDjAdapter`, llama-android 0.1.1).
**Recomendación:** A principal; B fallback de RAM/init; C red de seguridad.
**Integración:** `LlmDjAdapter.analyze()` con `Llama.complete`, `contextSize=1024`, `threads=4`, salida JSON parseada con `JSONObject`, fallback a `DjIaEngine` ante cualquier error.
**Poco X4 Pro:** sin Vulkan, solo CPU/NEON; 1.5B consume ~1 GB RAM + KV cache; riesgo de OOM si hay reproducción simultánea. Liberar en `onBackground`.

### 4.3 DJ-LLM-C (determinista)
**Qué es:** motor dentro del APK sin pack ni red.
**Estado:** ✅ (`DjIaEngine`).
**Recomendación:** camino por defecto del día 1; nunca se presenta como "degradado".
**Integración:** `DjIaEngine.analyzeLyrics`, `detectVersion`, `buildMix`, `sessionTitle`, `applyLiveCommand`.

### 4.4 DJ-LLM-D (bajo RAM)
**Qué es:** opt-in `dj_ia_low_ram` que va directo a determinista sin leer RAM ni cargar modelo.
**Estado:** ✅ (`PreferenceUtil.djIaLowRam`).
**Recomendación:** activar por defecto en dispositivos con < 8 GB físicos.

### 4.5 DJ-A1 — Crossfade adaptativo
**Qué es:** solape real entre pistas con rampa adaptativa por silencios/BPM.
**Estado:** 🚧 `CrossFadePlayer` ya llama a `DjAdaptiveCrossfade.plan()` cuando el opt-in y el crossfade base están activos, con fallback a la duración configurada; faltan marcadores reales en todos los flujos y validación en dispositivo. `AmbientSceneController.currentVolumeFactor()` todavía no está conectado.
**Opciones:** A = Media3/ExoPlayer doble instancia + rampa; B = `AudioProcessor` custom con skip silence; C = `fadeOut`/`fadeIn` básico (ya).
**Recomendación:** C ya; A como upgrade en rama aparte (presión de RAM real, MediaSession duplicada); B si no se quiere doble instancia.
**Integración:** `CrossFadePlayer`, `MusicService`, `MediaSession`. Probar doble ExoPlayer en rama aparte por riesgo de RAM y notificación duplicada.
**Poco X4 Pro:** doble instancia = presión de RAM real (sin swap como cómputo).

### 4.6 DJ-A2 — BPM, key, loudness
**Qué es:** análisis de BPM, tonalidad y loudness (LUFS/ReplayGain), persistido en Room (`dj_audio_features`).
**Estado:** 🚧 lee/persiste BPM/key/ReplayGain/R128 de tags locales; falta cálculo DSP para pistas sin tags (`AudioDspAnalyzer`, `AudioPcmDecoder` ya existen).
**Opciones:** A = DSP local en background → Room al escanear; B = muestrar 30–45 s (inicio/centro); C = tags ID3/Vorbis o energía por densidad/pico.
**Librerías recomendadas:** aubio/essentia (GPL/AGPL, evaluar licencia), ffmpeg ebur128/loudnorm (referencia), librosa (conceptos), SoundTouch/Rubberband (tempo/pitch, GPL).
**Recomendación:** C al escanear (tags); A en background para pistas sin tags; B para bibliotecas grandes.
**Integración:** `AudioDspAnalyzer` (puro, sin Android), `AudioPcmDecoder`, tabla `dj_audio_features`, `source` = `dsp`/`tags`.
**Poco X4 Pro:** decodificar PCM y autocorrelación en background, 20 s / 8 s deadline, evitar bloquear la UI.

### 4.7 DJ-A3 — Álbumes continuos
**Qué es:** no crossfadear dentro de álbum Live/DJ set/conceptual.
**Estado:** ✅ (`DjIaEngine.shouldCrossfade`, ajuste de audio para desactivar globalmente).
**Opciones:** A = detección heurística (`Live`, `Mix`, `Part`, duración); B = flag en Room; C = regla fija `album`+`disc` (ya).
**Recomendación:** C ya; A afina la detección.

### 4.8 DJ-A4 — Silencios e intro/outro
**Qué es:** recorte de silencios y marcadores intro/outro (metadatos no destructivos).
**Estado:** ✅ (`SilenceDetector` 20 tests, `SilenceEdgeMerger` 12 tests, Room v29, UI completa, verificado CI 51260313365).
**Recomendación:** C con valores por defecto; A/B añaden ajuste y marcadores editables.
**Regla 9:** nunca borrar audio; los marcadores son solo metadata.

### 4.9 DJ-B1 — Sesiones por bloques
**Qué es:** bloques con meta de energía y duración (calentamiento, pico, cierre, throwbacks, deep cuts).
**Estado:** ✅ núcleo (`DjSessionActivity` + `DjIaEngine.buildMix`); selección visible de deep cuts/throwbacks y `playCountBySongId` con bonus decreciente (30 días). `DjBlockCurator`, `SmartMixGenerator` y `EnergyBpmAntiFatigue` son helpers puros con tests, no se activan automáticamente para no duplicar el motor ni cambiar el orden de la mezcla.
**Opciones:** A = LLM nombra/justifica bloques; B = plantillas ponderadas; C = bloques fijos (ya).
**Recomendación:** C ya; A para nombres/narrativa opcional (`BlockNarratorLlm` existe).
**Integración:** `DjSessionActivity`, `DjIaEngine.buildMix`, `completeRaw` para narrativa opcional.

### 4.10 DJ-B2 — Smart Mixes (género/década/BPM/idioma/mood)
**Qué es:** mezclas inteligentes por perfil (gym, madrugada, enfoque, fiesta).
**Estado:** 🚧 energía/mood persistidos; idioma y similitud offline implementados (`LanguageHeuristic`, `TrackSimilarity`, Room v28 `language`, filtro en UI, `btnSimilarCurrent`).
**Opciones:** A = similitud audio+tags+letras; B = ponderado género/BPM/año/idioma/mood (ya); C = filtros duros.
**Recomendación:** B punto dulce; A opt-in con pack.
**Integración:** `TrackSimilarity.rankSimilar`, `LanguageHeuristic`, `DjSessionActivity.showMixFilters`/`playSimilarToCurrent`.

### 4.11 DJ-B3 — Recomendaciones offline por similitud
**Qué es:** recomendaciones deterministas offline.
**Estado:** ✅ (`RecommendationEngine` 17 tests, `RecommendationsActivity`, «Similares a la actual`, anti-fatiga, motivo). Sin vectores de audio/embeddings aún.
**Opciones:** A = vectores audio+tags+letras, coseno en Room; B = scoring ponderado (ya); C = aleatorio inteligente anti-fatiga.
**Recomendación:** B núcleo; C fallback; A con pack/embeddings.
**Integración:** `RecommendationEngine`, `TrackSimilarity`.

### 4.12 DJ-B4 — Anti-fatiga con decaimiento temporal
**Qué es:** no repetir artista/álbum seguido, decaimiento temporal.
**Estado:** 🚧 (`ArtistFatigueDecay` 13 tests, `artistFatigue` en `buildMix`, wiring en `rebuild`).
**Opciones:** A = modelo de repetición con decaimiento; B = reglas no repetir artista/álbum + balancear duración (ya); C = ventana deslizante simple.
**Recomendación:** B + C siempre activo como red de seguridad.
**Integración:** `ArtistFatigueDecay`, `DjIaEngine.buildMix`.

### 4.13 DJ-B5 — Controles en vivo + voz/STT/TTS
**Qué es:** 4 botones (Más energía, Baja el ritmo, Cambia de vibra, Siguiente bloque), campo de texto, STT push-to-talk.
**Estado:** 🚧 (`DjVoiceCommands` 20 tests, parser puro es/en, `applyTypedDjCommand`/`executeDjVoiceCommand`); STT push-to-talk visible; TTS sistema opt-in apagado.
**Opciones:** A = lenguaje natural con LLM local; B = botones; C = botones deterministas (ya).
**Recomendación:** C/B; A solo para texto libre con pack.
**Integración:** `DjVoiceCommands`, `DjSessionActivity`, `MusicPlayerRemote`, `AudioManager.STREAM_MUSIC`, `DjIaEngine.applyLiveCommand`.
**STT:** whisper.cpp / Vosk / Sherpa-ONNX como candidatos offline; nunca escucha continua; permiso `RECORD_AUDIO` solo al tocar el mic.

### 4.14 DJ-B6 — Curaduría temporal (duración exacta / momento del día)
**Qué es:** sesión de duración exacta (ej. 45 min para correr) y planificador por momento del día.
**Estado:** 🚧 (`maxMinutes` en `buildMix`; `DayPartMixPlanner` 12 tests, 5º perfil «Según el momento del día`).
**Opciones:** A = LLM arma sesión con narrativa; B = planificador por duración y momento del día (ya); C = corte de duración.
**Recomendación:** B/C ya; A para explicación opcional.
**Integración:** `DayPartMixPlanner`, `DjSessionActivity`, acumulación de duraciones con pegado al final.

### 4.15 DJ-C1 — Clasificador local (género/mood/audio)
**Qué es:** clasificar audio localmente.
**Estado:** ✅ (`AudioTagService`, `AudioModelDownloader`, `YamnetLabelMap`, YAMNet via MediaPipe `tasks-audio`, modelo descargable; oculto en API<28).
**Opciones:** A = MediaPipe Tasks Audio + YAMNet (minSdk 28); B = LLM local con letras; C = heurística tags+BPM+diccionario (ya).
**Recomendación:** C ya; A con MediaPipe (no `tflite-task-audio`, estancado); B solo con pack.
**Nota:** YAMNet da clases de AudioSet (521), no géneros; mapeo manual AudioSet→género/mood, marcar como beta.
**Alternativas embeddings:** MusiCNN, Discogs-EffNet, CLAP para género/mood por audio (ONNX/TFLite).

### 4.16 DJ-C2 — Versiones y duplicados
**Qué es:** detectar Live/Acoustic/Remix y duplicados (distinto bitrate).
**Estado:** ✅ (`detectVersion`, dedup C4, `AudioCluster` 14 tests, sección en pantalla de duplicados).
**Opciones:** A = clustering por similitud de audio (reutiliza huella C1/C4); B = reglas título+duración+bitrate; C = regex + bitrate (ya).
**Recomendación:** C ya; B refinement; A opcional si hay huella.
**Regla 9:** duplicados a cuarentena/informe, nunca borrado automático.
**AcoustID:** user key requerida desde 1-ene-2027 (error 21); onboarding de key en Preferencias antes de esa fecha.

### 4.17 DJ-D1 — Perfil de gustos
**Qué es:** perfil local a partir de `play_events`.
**Estado:** ✅ (`TasteProfile` 14 tests, tarjeta en Stats, últimos 90 días, ignora `in_vault` por defecto).
**Recomendación:** B sobre `play_events` (J1/J2 hechos).
**Integración:** `TasteProfile.fromEvents`, `StatsRepository`, `includeVault` (Regla 8: baúl excluido por defecto).

### 4.18 DJ-D2 — Radar de salud de biblioteca
**Qué es:** informe de salud (sin portada, sin letra, bitrate bajo, nombres sucios, dañados), solo lectura.
**Estado:** ✅ base (`LibraryHealthScanner`, `LibraryHealthPriority` índice 0–100, ejemplos concretos).
**Recomendación:** C/B; solo reportar, jamás borrar (Regla 9).
**Integración:** `LibraryHealthScanner`, `LibraryHealthPriority`, `DjSessionActivity` / Stats.

### 4.19 DJ-D3 — Sesión de rescate
**Qué es:** sesión generada mientras el usuario corrige el radar.
**Estado:** ✅ (`RescueSessionPlanner` 19 tests, diálogo de oferta explícita).
**Recomendación:** B/C; no bloquear la reproducción normal.
**Integración:** `RescueSessionPlanner`, `DjSessionActivity`.

### 4.20 DJ-D4 — Modo Cápsula
**Qué es:** export/import JSON local (Antes vs Después), sin nube, sin ZIP (versión actual).
**Estado:** ✅ (`CapsuleModel`, `CapsuleExportImport` 20 tests, `includesVault=false` siempre).
**Recomendación:** C/B; sin red, sin nube.
**Integración:** `CapsuleExportImport` por SAF, `mergeLastPattern`.

### 4.21 Voz DJ-V (A–E) y STT push-to-talk
**Qué es:** módulo de voz con alternativas A (stingers cacheados), B (TTS neuronal local Piper/Kokoro), C (ElevenLabs nube opt-in), D (subtítulos/Nota del DJ), E (silencio), y STT push-to-talk.
**Estado:** 🚧 campo y STT visibles; TTS sistema opt-in apagado; Piper sin binarios Android (descartado); ElevenLabs desactivado.
**Recomendación:** A/D/E primero; B solo si compila limpio; C nube desactivada con key de usuario.
**Integración:** `DjVoiceElevenLabs`, `DjNoteGenerator`, `BlockNarratorLlm`, `DjSessionActivity`.
**Regla estricta:** cero voz robótica, cero activación automática, selector en Apagado por defecto.

---

## 5. Conexiones con otras funciones del reproductor

| Conexión | Qué se conecta | Cómo se integra |
|---|---|---|
| Reproductor / cola / MediaSession | `MusicService`, `CrossFadePlayer`, `RetroExoPlayer`, `MediaSessionCompat` | DJ-A1 (crossfade), DJ-B5 (transporte por `MusicPlayerRemote`), DJ-A3 (regla de álbum) actúan sobre la cola y MediaSession sin interromper la reproducción. |
| Comandos de voz | `DjVoiceCommands`, STT push-to-talk, TTS | `DjSessionActivity.applyTypedDjCommand` → `executeDjVoiceCommand` (play/pausa/next/previous/volumen/shuffle/repeat/now playing/open vault/play query). TTS opt-in, apagado por defecto. |
| Traducción de letras con LLM | Letras (`.lrc`/`.txt`, SYLT) + `LlmDjAdapter` | Análisis de letras para mood/tema (DJ-LLM-A/B); Plan C con diccionario de `.lrc`/`.txt`. |
| Perfil de gustos con stats | `play_events` (J1/J2), `StatsRepository` | `TasteProfile` (DJ-D1) se alimenta de eventos de reproducción; respeta `includeVault` (Regla 8). |
| Salud con editor de tags | `LibraryHealthScanner`, `TagWriter`, `AudioTagEditor` | Radar DJ-D2 reporta problemas; el editor de tags los corrige (preview + undo, Regla 9). |
| YouTube download → análisis DJ | `YouTubeDownloadActivity` (NewPipe Extractor, post-procesado metadatos+portada+letra LRCLIB) | Las pistas descargadas pueden pasar por `AudioDspAnalyzer`/`AudioTagService` para enriquecer `dj_audio_features` y entrar en Smart Mixes. |
| Baúl privado | `VaultCryptoStore`, `VaultSong` | Regla 8: perfil y radar excluyen `in_vault` por defecto; DJ-A2 salta archivos del baúl (`VaultCryptoStore.isVaultFile`); scrobbling excluye el baúl. |

---

## 6. Limitaciones reales en Poco X4 Pro y alternativas

**Hardware (según especificación del proyecto):** Poco X4 Pro, 8 GB de RAM **física**, Snapdragon 695 (CPU/NEON, sin Vulkan para el build gratuito de llama-android), solo `arm64-v8a` con el AAR actual, ~50 GB almacenamiento libre.

**Limitaciones concretas:**
1. **Swap no es RAM de cómputo.** Un GGUF de ~1 GB (Plan A) + DSP + doble ExoPlayer compiten por memoria real aunque el sistema tenga swap. Medición contra RAM física (`ActivityManager.MemoryInfo.availMem`, excluye swap).
2. **Solo `arm64-v8a`** en `llama-android:0.1.1`. En `armeabi-v7a` no hay motor → `UnsatisfiedLinkError` capturado → cae a determinista.
3. **Sin Vulkan** en el build gratuito de llama.cpp → inferencia solo CPU/NEON, más lenta y más consumo de batería.
4. **MediaPipe `tasks-audio` exige minSdk 28** vs APK minSdk 24 → C1 (clasificador audio) no puede subir el mínimo del APK sin decisión explícita (Regla 7).
5. **Piper/Kokoro no tienen AAR Android** → TTS neuronal local descartado mientras no compile limpio.

**Alternativas de degradación (cascada real):**
- Plan A (1.5B) → Plan B (0.5B, JSON estricto) → Plan C (determinista, siempre disponible).
- Umbrales: 1.5B solo si RAM libre ≥ 2,5 GB; 0.5B solo si ≥ 1,2 GB libres; si `lowMemory` o init nativa falla, directo a Plan C sin reintentos infinitos.
- Carga lazy + liberación en `onBackground` + una sola instancia de inferencia activa.
- DSP en background con deadline (8 s) y ventana (20 s) para no bloquear la UI ni saturar la CPU.

---

## 7. Top 12 recomendaciones priorizadas (impacto / esfuerzo)

Ordenadas por impacto para el usuario y esfuerzo de implementación en el código existente.

| # | ID | Recomendación | Impacto | Esfuerzo | Librería / modelo | Estado actual |
|---|---|---|---|---|---|---|
| 1 | DJ-PACK | Mantener gestor de pack GGUF (descarga, SHA-256, borrado con confirmación); nunca quemar modelo en APK. | Alto | Bajo | `llama-android` AAR (verificado) | ✅ hecho |
| 2 | DJ-LLM-C | Afianzar el núcleo determinista como camino por defecto (no "degradado"): sesión completa, crossfade, Smart Mix, radar, Cápsula sin pack ni red. | Alto | Bajo | `DjIaEngine` | ✅ hecho |
| 3 | DJ-A2 | Cálculo DSP de BPM/loudness para pistas sin tags, en background, con `AudioDspAnalyzer`+`AudioPcmDecoder`, persistir en `dj_audio_features`. | Alto | Medio | propios (Kotlin); referencia librosa/ffmpeg | 🚧 parcial |
| 4 | DJ-A1 | Crossfade adaptativo: validar doble ExoPlayer en rama aparte; si presión de RAM/MediaSession es problema, usar Plan B (`AudioProcessor`) o quedarse en C. | Alto | Medio-Alto | ExoPlayer/Media3; SoundTouch/Rubberband (ref) | 🚧 parcial |
| 5 | DJ-B3 | Añadir similitud vectorial opcional (embeddings) sobre `TrackSimilarity` para bibliot grandes; índice ANN ligero (hnswlib) o coseno en Room. | Medio-Alto | Medio | hnswlib / faiss / Discogs-EffNet / CLAP | ❌ no hecho |
| 6 | DJ-C1 | Clasificador local con MediaPipe Tasks Audio + YAMNet solo en API≥28; en <28 degradar a heurística (tags+BPM+diccionario). No subir minSdk a 28 sin decisión. | Medio | Bajo-Medio | MediaPipe / YAMNet | ✅ hecho (API≥28) |
| 7 | DJ-B2 | Completar Smart Mixes: idioma ya hecho; añadir mood y década con pesos por perfil (gym/madrugada/enfoque/fiesta). | Medio | Bajo | `LanguageHeuristic` + `TrackSimilarity` | 🚧 parcial |
| 8 | DJ-V | Voz: empezar por A/D/E (stingers cacheados, Nota del DJ, silencio). Probar B (TTS neuronal local vía Sherpa-ONNX/Kokoro+ONNX) solo si compila limpio; C (ElevenLabs) desactivado con key de usuario. | Medio | Medio | Sherpa-ONNX / Kokoro / ElevenLabs | 🚧 parcial |
| 9 | DJ-B4 | Anti-fatiga: mantener `ArtistFatigueDecay` + C siempre activo; aplicar como filtro final tras scoring. | Medio | Bajo | propios | 🚧 parcial |
| 10 | DJ-B5 | Controles en vivo: mantener 4 botones + campo de texto; STT push-to-talk offline (whisper.cpp/Vosk/Sherpa-ONNX) como extra, nunca escucha continua. | Medio | Bajo | whisper.cpp / Vosk | 🚧 parcial |
| 11 | DJ-D2 | Radar de salud: solo reporte, nunca borrado automático; corregir vía editor de tags con preview+undo. | Medio-Alto | Bajo | propios (`LibraryHealthScanner`) | ✅ hecho |
| 12 | DJ-D4 | Modo Cápsula: export/import JSON local, sin nube, `includesVault=false`; opcional ZIP con diffs en versión futura. | Medio | Bajo | propios | ✅ hecho |

**Prioridad de ejecución sugerida:** 1→2→3→4 (núcleo y DSP) antes que voz o embeddings, cumpliendo el gate "núcleo en APK → LLM → voz" del `DJ_IA_PLAN.md`.

---

## 8. Fuentes y links verificables (todos resueltos HTTP 200)

### Motores de inferencia y modelos
- llama.cpp: https://github.com/ggml-org/llama.cpp (MIT)
- llama-android AAR: https://github.com/ffmpegkit-maintained/llama-android · https://central.sonatype.com/artifact/dev.ffmpegkit-maintained/llama-android/0.1.1
- llama.cpp Android docs: https://github.com/ggml-org/llama.cpp/blob/master/docs/android.md
- MediaPipe LLM Inference (Android): https://ai.google.dev/edge/mediapipe/solutions/genai/llm_inference/android
- MLC-LLM: https://github.com/mlc-ai/mlc-llm · https://llm.mlc.ai/docs/deploy/android.html
- ONNX Runtime Mobile: https://github.com/microsoft/onnxruntime · https://onnxruntime.ai/docs/get-started/with-mobile.html
- Qwen GGUF: https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF · https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF
- Gemma 3 1B (espejo bartowski): https://huggingface.co/bartowski/google_gemma-3-1b-it-GGUF

### STT / TTS
- whisper.cpp: https://github.com/ggml-org/whisper.cpp (MIT)
- Vosk Android: https://github.com/alphacep/vosk-android-demo · https://github.com/alphacep/vosk-api (Apache-2.0)
- Sherpa-ONNX: https://github.com/k2-fsa/sherpa-onnx (Apache-2.0)
- Piper: https://github.com/rhasspy/piper (MIT, archived, sin binarios Android)
- Kokoro: https://github.com/hexgrad/kokoro · https://huggingface.co/hexgrad/Kokoro-82M (Apache-2.0)
- ElevenLabs: servicio nube (key de usuario, opt-in)

### DSP y análisis musical
- aubio: https://github.com/aubio/aubio · https://aubio.org (GPL-3.0)
- essentia: https://github.com/MTG/essentia · https://essentia.upf.edu (AGPL-3.0; modelos: https://essentia.upf.edu/models.html)
- librosa: https://github.com/librosa/librosa (ISC)
- SoundTouch: https://github.com/stenzek/soundtouch · https://www.surina.net/soundtouch
- Rubber Band: https://github.com/breakfastquay/rubberband (GPL-2.0)
- ffmpeg (ebur128/loudnorm): https://ffmpeg.org

### DJ y embeddings
- Mixxx: https://github.com/mixxxdj/mixxx · https://mixxx.org
- CLAP / Laion-CLAP: https://github.com/LAION-AI/CLAP (CC0-1.0)
- MERT: https://github.com/yizhilll/mert · https://huggingface.co/m-a-p/MERT-v2-30s · https://arxiv.org/abs/2306.00107
- MusiCNN: https://github.com/jordipons/musicnn (ISC)
- OpenL3: https://github.com/marl/openl3 (MIT)
- Discogs-EffNet: https://essentia.upf.edu/models.html · https://huggingface.co/Heyian/discogs-effnet-onnx

### Índices ANN
- FAISS: https://github.com/facebookresearch/faiss (MIT)
- hnswlib: https://github.com/nmslib/hnswlib (MIT)

### Referentes comerciales
- Spotify AI DJ: https://newsroom.spotify.com/2023-02-22/spotify-debuts-a-new-ai-dj-right-in-your-pocket/ · https://newsroom.spotify.com/2023-03-08/spotify-new-personalized-ai-dj-how-it-works/
- Apple Music AutoMix: https://support.apple.com/guide/iphone/transition-songs-iphadf2fe1f4/ios
- djay/Algoriddim: https://algoriddim.com/djay (comercial, referencia)
- Rekordbox / Serato / Engine DJ / Plexamp / Symfonium / Poweramp / Musicolet: referentes comerciales (cerrados)

> Nota sobre "supertonic": no se encontró una librería de audio consolidada con ese nombre (los repos GitHub con "Supertonic" son de teoría musical/sequencer, no de análisis de audio). No se incluye como dependencia.

---

## 9. Conclusión y próximos pasos

RetroMusicPlayer ya tiene una base DJ IA sólida y coherente con su filosofía (offline-first, modelo no quemado en el APK, cascada A→B→C, voz silenciosa por defecto, Regla 8/9 de privacidad y no-borrado). Los próximos pasos de mayor valor son: (1) completar el cálculo DSP de BPM/loudness para pistas sin tags (DJ-A2), (2) validar el crossfade adaptativo sin comprometer la RAM del Poco X4 Pro (DJ-A1), (3) añadir similitud vectorial opcional para bibliotecas grandes (DJ-B3 Plan A), y (4) probar en dispositivo real la carga/liberación del GGUF y el fallback a Plan C. Todo sin modificar la regla de núcleo-determinista-primero.
