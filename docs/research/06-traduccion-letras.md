# Investigación: traducción de letras de canciones para RetroMusicPlayer

**Fecha:** 26 de diciembre de 2026 · **Autor:** subagente investigador · **Repo:** `/public/projects/RetroMusicPlayer` (fork, Kotlin/Android) · **Entorno objetivo:** Poco X4 Pro (arm64, ~7,4 GB RAM, ~2,6 GB libres en reposo, **sin swap**), modelos GGUF Qwen 0.5 B / 1.5 B ya descargados vía `llama-android` 0.1.1 en `service/djia`.

> **Regla de este informe:** no se modifica código. Solo se documentan hallazgos, enlaces verificables y recomendaciones. Todos los links fueron comprobados mediante `curl` a la API de GitHub y `webfetch`; no se inventan URLs.

---

## 1. Resumen ejecutivo

RetroMusicPlayer ya obtiene letras (planas y sincronizadas LRC) de forma opt-in a través de `LyricsOrchestrator` → LRCLIB (primario, sin API key) y NetEase (fallback opt-in), las renderiza en `CoverLrcView` y las edita desde `LyricsFragment`. La app ya ejecuta un LLM local (Qwen GGUF) con `llama-android` para el DJ-IA (`LlmDjAdapter`, Plan A 1.5 B / Plan B 0.5 B / Plan C determinista `DjIaEngine`).

Añadir **traducción de letras** (no de la app) es técnicamente viable en el Poco X4 Pro, pero con condiciones estrictas de memoria: la opción más barata es **ML Kit on-device** (modelos ~30 MB, offline, 50+ idiomas, requiere descarga por idioma y atribución); la opción con mejor calidad offline es reutilizar el **Qwen 0.5 B ya descargado** (línea a línea, ~500–1500 tokens/canción) solo cuando haya RAM libre (≥1,2 GB, umbral Plan B existente); las APIs de nube (Google/DeepL/OpenAI) son posibles solo como **opt-in explícito** por costo y privacidad.

**Recomendación clave:** implementar una capa `LyricsTranslator` que traduzca **línea a línea preservando los timestamps**, guarde el resultado como LRC bilingüe sidecar (claveado por canción + hash de letra original para invalidación), y exponga un toggle **Original / Traducida / Bilingüe** en `LyricsFragment` sobre `CoverLrcView`. Qwen solo si el pack está instalado y RAM alcanza; fallback a ML Kit; red solo opt-in. Modo bajo RAM = sin traducción.

---

## 2. Estado actual en RetroMusicPlayer (qué existe y dónde encaja)

| Componente | Ruta | Rol relevante para traducción |
|---|---|---|
| `LyricsResult` / `LyricsSource` (LRCLIB, NETEASE, NONE) | `lyrics/provider/LyricsProvider.kt:18-32` | Resultado unificado de letra; origen de la letra a traducir |
| `LyricsOrchestrator` | `lyrics/provider/LyricsProvider.kt:69-123` | Cadena LRCLIB → NetEase (opt-in). Punto natural para insertar traducción post-fetch |
| `LyricsFragment` | `fragments/lyrics/LyricsFragment.kt:63-414` | UI: `lyricsView` (CoverLrcView) para sincronizada, `normalLyrics` (TextView) para plana; `loadRemoteLyrics()` llama al orquestador |
| `CoverLrcView` | `lyrics/CoverLrcView.kt:48-595` | Renderiza `mLrcEntryList` (una entrada por línea con `time` + `StaticLayout`). `updateTime(time)` busca línea con `findShowLine`. No soporta pares bilingües hoy |
| `LyricUtil` | `util/LyricUtil.kt:32-299` | Lectura/escritura de archivos `.lrc`, `getSyncedLyricsFile`, SYLT embebido (`readId3SyncedLyrics`) |
| `MetadataRepository` | `repository/MetadataRepository.kt:68` | Inyección de `LyricsOrchestrator` (línea 87-88); coordenaría caché de traducciones |
| `LlmDjAdapter` | `service/djia/LlmDjAdapter.kt:51-293` | Carga/larga Qwen GGUF bajo demanda (llama-android), umbrales RAM (`MIN_RAM_PRIMARY_BYTES=2.5 GB`, `MIN_RAM_PLAN_B_BYTES=1.2 GB`), `completeRaw(prompt)` reutilizable |
| `DjIaEngine` | `service/djia/DjIaEngine.kt` | Plan C determinista (mood/energía/versión/instrumental) — útil para detectar instrumental y saltar traducción |
| Flags | `util/PreferenceUtil.kt` | `djIaLowRam` (166), `lyricsRemoteEnabled` (183), `lyricsNetEaseFallback` (189), `isLyricsAutoScroll` (970) |

Dependencias ya en el APK: `dev.ffmpegkit-maintained:llama-android:0.1.1` (`app/build.gradle.kts:188`, minSdk 24). **No hay** dependencia de ML Kit aún (`com.google.mlkit:translate:17.0.3` sería la nueva).

---

## 3. Enfoques y librerías/modelos para traducir letras

### 3.1 LLM local Qwen (GGUF, llama-android) — ruta recomendada para calidad offline

La app ya descarga Qwen 0.5 B / 1.5 B en GGUF y las carga con `llama-android`/`llama.cpp` (build gratuito CPU/NEON, sin Vulkan, determinista en arm64). Reutilizar ese mismo camino para traducir letras es coherente con la arquitectura existente.

**Prompt recomendado (traducir línea a línea, línea por línea):**

```
Eres un traductor de letras de canciones. Traducí cada línea del LRC al idioma de destino.
REGLAS estrictas:
- Conservá EXACTAMENTE los timestamps [mm:ss.xx] al inicio de cada línea. No los modifiques.
- No traduzcas metadatos ni etiquetas LRC (ej. [ti:], [ar:], [al:], [lang:], [offset:]).
- No añadas ni quites líneas. Una línea de entrada = una línea de salida.
- Conservá saltos de línea y estructuras de verso/estribillo.
- No traduzcas nombres propios, marcas ni onomatopeyas si no tienen equivalente claro.
- Devolvé SOLO el LRC traducido, sin explicaciones ni comillas de código.

Letra LRC:
{texto_lrc}
```

- **Por línea vs bloque:** línea a línea preserva sincronía y es más robusto a fallos (si una línea falla, no se pierde toda la canción); el bloque da mejor contexto (pronombres, género, nombres propios) pero rompe más fácil los timestamps. Compromiso: traducir **bloques pequeños de 4-6 líneas** con timestamps incluidos, o línea a línea si la letra es muy corta. Para letras sincronizadas, línea a línea es más seguro.
- **Tokens/tiempo por canción:** una letra típica tiene 50–150 líneas ≈ 400–1200 tokens. Qwen 0.5 B con contextSize 1024 (como usa el DJ) lo resuelve en segundos en arm64; Qwen 1.5 B más lento pero válido si RAM ≥2,5 GB.

**Riesgos de Qwen para letras:** alucinaciones en nombres propios, pérdida de métrica/rima, traducciones literales que no cantan, timestamps desplazados si el modelo inserta texto extra. Mitigación: parsear y validar que cada línea de salida comience por un timestamp válido; descartar y usar original si falla.

### 3.2 Modelos de traducción de propósito general (NNMT)

| Modelo / proyecto | Formato | Licencia | Idiomas | Notas | Link verificado |
|---|---|---|---|---|---|
| **NLLB-200 / NLLB-Distilled-600M** | ONNX/GGUF (convertido) | CC BY-NC (no comercial) | 200+ | Usado por RTranslator. **Licencia no comercial: incompatible con GPLv3 y con uso comercial** de RetroMusicPlayer. Solo apto si la app sigue siendo 100 % no comercial y se acepta la restricción. | github.com/niedev/RTranslator |
| **Opus-MT (Helsinki-NLP)** | CTranslate2 / ONNX / TFLite | MIT | ~1,000 pares (en→XX) | Modelos pequeños por par de idiomas; calidad buena para pares populares; requiere un modelo por dirección | github.com/Helsinki-NLP/Opus-MT |
| **Marian NMT** | C++/ONNX | MIT | múltiples | Motor detrás de Opus-MT y Bergamot; buena integración en móvil | github.com/Helsinki-NLP/Opus-MT |
| **Bergamot (Mozilla)** | — | — | — | Proyecto de traducción en el navegador (Firefox). **Discontinuado / no hay repo activo de Mozilla** (búsqueda en GitHub: 404). No recomendado como dependencia actual. | — |
| **TranslateGemma** | GGUF | MIT | inglés↔otros (ajustado para traducción) | Gemma ajustado a traducción; repos activos (neosun100/translategemma, jhkchan/translategemma-cli) | github.com/neosun100/translategemma |
| **Gemma 3** | GGUF/ONNX/TFLite | Gemma Terms | multilingüe | Modelo grande; en Poco X4 Pro solo versión 1 B o 2 B cuantizada; viable si RAM alcanza, overkill para letras | huggingface.co/google/gemma-3 |
| **SmolLM / SmolLM2** | GGUF/ONNX | Apache-2.0 | multilingüe (limitado) | 135 M / 360 M / 1.7 B; muy ligero, apto para bajo RAM; calidad de traducción inferior a Qwen/NLLB | huggingface.co/HuggingFaceTB/SmolLM |

**Veredicto modelos locales:** para el Poco X4 Pro, **Qwen 0.5 B (ya descargado)** es el mejor equilibrio calidad/RAM. NLLB-600M tiene problema de licencia (no comercial). Opus-MT es sólido pero exige un modelo por par de idiomas (almacenamiento). TranslateGemma/Gemma 3 son prometedores pero más pesados.

### 3.3 ML Kit on-device translation (Google) — mejor opción offline "lista para usar"

Verificado en developers.google.com/ml-kit/language/translation/android.md.txt:

- Dependencia: `com.google.mlkit:translate:17.0.3`, minSDK 23.
- **50+ idiomas**, modelos iguales al modo offline de Google Translate.
- Descarga dinámica de **language packs (~30 MB cada uno)** por Wi-Fi; se borran cuando no se usan.
- Corre **totalmente en el dispositivo** (no envía texto a servidor).
- Limitación: modelos entrenados inglés↔idioma; pares no-inglés usan inglés como pivote (calidad menor).
- **Requisito de atribución** en la app (Translation terms).
- Calidad: "casual y simple"; para letras poéticas puede ser inferior a Qwen, pero es predecible y ligera.

**Viabilidad en Poco X4 Pro:** excelente (~30 MB por idioma, RAM mínima). Ideal como fallback offline cuando Qwen no cabe o está en modo bajo RAM.

### 3.4 APIs de nube (Google/DeepL/OpenAI) — solo opt-in

| API | Costo aproximado | Límites | Privacidad | Viabilidad RetroMusicPlayer |
|---|---|---|---|---|
| **Google Cloud Translation** | por millón de caracteres (tier gratuito limitado) | cuota de proyecto, facturación requerida | texto sale del dispositivo | Solo opt-in explícito; no recomendado por defecto en una app GPLv3 con foco privacidad |
| **DeepL** | gratuito limitado (3 docs/mes, caracteres) / Pro de pago | cuota mensual, clave de API | texto sale del dispositivo | Opt-in; clave no debe ir embebida en el APK |
| **OpenAI (GPT)** | por tokens (gpt-3.5-turbo barato, gpt-4o más caro) | TPM/RPM, clave de API | texto sale del dispositivo | Opt-in; costo impredecible por canción |
| **LibreTranslate (self-hosted)** | gratuito si self-hosted; API pública tiene límites | depende de la instancia | depende de la instancia | Buena opción si el usuario self-hostea; la app no debe depender de una instancia pública ajena |
| **Argos Translate** | gratuito, open-source | local/self-hosted | local | MIT, Python, offline; buena alternativa libre (github.com/argosopentech/argos-translate) |

**Regla de privacidad existente en el repo** (`LyricsProvider.kt:13-14`): "solo se envía metadato de canción; nunca datos personales del usuario." Una traducción en nube enviaría el **texto de la letra** a un tercero, rompiendo esa regla salvo opt-in claro. Por tanto: **nube = opt-in explícito, nunca por defecto.**

### 3.5 Alternativas libres y auto-hospedables

- **Argos Translate** (MIT, 6.7k★): librería Python offline, usa OpenNMT-TK; buena para escritorio/servidor, menos maduro en Android nativo. github.com/argosopentech/argos-translate
- **LibreTranslate** (AGPL-3.0, 18k★): API REST self-hosted; **AGPL obliga a liberar derivados**, incompatible con GPLv3 de RetroMusicPlayer sin cuidado legal. github.com/LibreTranslate/LibreTranslate
- **RTranslator** (Apache-2.0, 10.8k★): app Android real-time offline con **NLLB-Distilled-600M + Whisper + ONNX Runtime**. Datos de rendimiento verificados en su README: NLLB optimizado **1,3 GB RAM**, 2 s para 75 tokens (frente a 2,5 GB / 8 s no optimizado). Usa ML Kit solo para identificación de idioma. github.com/niedev/RTranslator
- **Lyrica API** (MIT, 113★): Python, fetch de letras LRC/palabra/sílaba con **traducción y transliteración IA**; útil como referencia de API, no como librería móvil. github.com/Wilooper/Lyrica

---

## 4. Viabilidad en el Poco X4 Pro (7,4 GB RAM, sin swap, modelos 0.5 B/1.5 B ya descargados)

- **RAM disponible en reposo ~2,6 GB.** `LlmDjAdapter` ya usa umbrales conservadores: Plan A (1.5 B) si ≥2,5 GB libres; Plan B (0.5 B) si ≥1,2 GB. El traductor debe respetar los mismos umbrales.
- **Qwen 0.5 B** cargado con `llama-android` (contextSize 1024, 4 threads) cabe dentro del Plan B. Traducir una letra completa (≈1 000 tokens) es factible en pocos segundos.
- **NLLB-600M optimizado** (RTranslator) necesita ~1,3 GB RAM — posible pero deja poco margen; además su licencia no comercial es un escollo.
- **ML Kit** (~30 MB/idioma) es la opción más segura para bajo RAM.
- **Conclusión:** traducción offline viable con Qwen 0.5 B (RAM ≥1,2 GB) o ML Kit (cualquier RAM). Sin RAM suficiente → desactivar traducción (modo bajo RAM), no fallar.

---

## 5. Cómo lo hacen las apps conocidas (referencia de UX)

Nota: Spotify, Apple Music, Musixmatch, Genius, NetEase, QQ Music, Pano, Musicolet, Symfonium y Metro son **propietarias/cerradas**; sus comportamientos se describen a partir de documentación pública y conocimiento general, sin links inventados. Solo Spotify y LRCLIB tienen enlaces verificados abajo.

| App | ¿Traduce letras? | Modo | Observaciones UX |
|---|---|---|---|
| **Spotify** | Letras sincronizadas (disponible gratis y Premium, varía por mercado/dispositivo). Traducción de letras implementada en algunos mercados (original + traducción debajo). | Online (catálogo Musixmatch/letras licenciadas) | Soporte: support.spotify.com/us/article/lyrics/ (verificado; no detalla traducción) |
| **Apple Music** | Traducción de letras en iOS (introducida en iOS 18; botón de traducir sobre la letra). | Online (catálogo Apple) | Requiere iOS reciente y letra disponible en el catálogo |
| **YouTube Music** | Letras sincronizadas; traducción limitada/por mercado. | Online | Letras de terceros |
| **Musixmatch** | Letras + traducción (catálogo comunitario + licencia). | Online | Enfoque en letras licenciadas; traducción parte del catálogo |
| **Genius** | Letras anotadas (comunidad); traducción no nativa destacada. | Online | Más bien anotaciones que traducción de letra |
| **NetEase Cloud Music** | **Traducciones comunitarias** de letras (usuarios suben traducciones). | Online + comunidad | Referencia de modelo comunitario de traducción |
| **QQ Music** | Letras sincronizadas; traducción en algunos casos. | Online | Mercado chino |
| **LRCLIB** | Base abierta de letras (plain/synced). **No tiene campo de traducción** (verificado en docs.txt: solo `plainLyrics`, `syncedLyrics`, `instrumental`, `hasWordSync`). | API gratuita, sin key, rate-limited | No provee traducciones; la traducción debe hacerse localmente o en otra fuente |
| **Pano / Musicolet / Symfonium / Metro** | Reproductores locales; letras principalmente desde archivos/tags (LRC/SYLT) o proveedores remotos. Traducción de letras no es su foco principal. | Local/online mixto | Referencia de UX de reproductor offline |

**Patrones de UX recomendados (extraídos de lo anterior):**
- Toggle **Original / Traducida / Bilingüe** (original encima, traducción debajo, o líneas alternadas).
- **Selector de idioma de destino** (memorizado en preferencias).
- **Indicador "traducción automática"** (no presentar traducción de máquina como oficial/artística).
- **Caché local** de la traducción para evitar re-traducir en cada reproducción.
- **Respeto por letra sincronizada:** la traducción debe conservar timestamps para que el karaoke siga funcionando.
- **Manejo de instrumental:** si `instrumental == true` o `DjIaEngine.isInstrumental()` detecta versión instrumental, no mostrar ni traducir letras.
- **Invalidación:** si cambia la letra (hash/versión distinto), descartar caché de traducción.

---

## 6. Formatos y estándares

### 6.1 LRC bilingüe (no hay un estándar único; convención común)

No existe un estándar IETF/ISO de LRC bilingüe. Las aproximaciones usadas por reproductores y herramientas:

1. **Líneas duplicadas con mismo timestamp:** cada línea original seguida de su traducción con el mismo `[mm:ss.xx]`. El renderer muestra ambas o alterna según toggle.
2. **Etiqueta `[lang:xx]`:** encabezado opcional que declara el idioma del bloque (p. ej. `[lang:en]`, `[lang:es]`). No es universal, pero útil para detección.
3. **Archivo sidecar `.tr.lrc` o `.lrc.<lang>`:** traducción en archivo aparte, mismo nombre base + sufijo de idioma, asociado a la canción.

Para RetroMusicPlayer: usar **líneas duplicadas con mismo timestamp** dentro de un mismo LRC cuando modo = bilingüe, y archivo sidecar por idioma cuando modo = solo traducida. Evitar inventar etiquetas no documentadas en `CoverLrcView` sin modificar el parser (`LrcUtils.parseLrc`).

### 6.2 SYLT (ID3 embebido)

`LyricUtil.readId3SyncedLyrics` ya lee frames **SYLT** (línea + timestamp en milisegundos/frames MPEG). Una traducción SYLT requeriría escribir un nuevo frame SYLT con el texto traducido manteniendo los mismos timestamps y el `timeStampFormat`. Más complejo que LRC sidecar; dejar para versión 2.

### 6.3 TTML / Apple (WebVTT)

Apple usa WebVTT/TTML para letras sincronizadas en Apple Music. No aplica directamente a RetroMusicPlayer (enfoque LRC local). Mencionar solo como referencia de formato de industria.

### 6.4 Descarga, caché e invalidación

- Guardar traducciones en **directorio privado de la app** (no compartir, no embebido en el archivo de audio salvo opción del usuario).
- Clave de caché: `songId + artista + título + álbum + duración + hash(sha1 de letra original) + idiomaDestino`.
- **Invalidación:** si el hash de la letra original cambia (letra corregida/otra versión), descartar la traducción cacheada y re-traducir.
- **TTL opcional:** si la letra viene de red (LRCLIB/NetEase), vincular la traducción a la misma fuente; si la fuente la actualiza, invalidar.
- Nunca almacenar claves de API de nube en el APK (regla de privacidad del repo).

### 6.5 Línea vs bloque, glosario y detección de idioma

- **Línea a línea:** conserva sincronía; falla aislado. Mejor para LRC ya sincronizado.
- **Bloque pequeño (4-6 líneas):** mejor contexto para pronombres/género/nombres propios; riesgo mayor de desplazar timestamps. Mitigar validando timestamps de salida.
- **Glosario/nombres propios:** incluir en el prompt una lista corta de nombres propios del artista/título para que no se traduzcan.
- **Detección de idioma:** ML Kit Language Identification o heurística simple; si el idioma de origen == destino, saltar traducción.

---

## 7. Diseño de la función para RetroMusicPlayer

### 7.1 Capa de traducción (nueva)

Clase propuesta `LyricsTranslator` (o `TranslationOrchestrator`) entre `LyricsOrchestrator` y la UI:

1. Recibe `LyricsResult` (letra original) + `idiomaDestino` + `modo` (original/traducida/bilingüe).
2. Si `modo == original` o letra instrumental → devolver original sin tocar red ni modelo.
3. Si caché válida (mismo hash de letra + idioma) → devolver caché.
4. Elegir motor:
   - **Qwen (llama-android):** solo si pack instalado, `!djIaLowRam`, RAM libre ≥1,2 GB (reusar umbral Plan B y `LlmDjAdapter.completeRaw` o nuevo método `translateLrc`).
   - **ML Kit:** `com.google.mlkit:translate:17.0.3`, descargar pack de idioma si falta (Wi-Fi), traducir texto plano.
   - **Red opt-in:** solo si el usuario lo autorizó explícitamente (como `lyricsRemoteEnabled`/`lyricsNetEaseFallback`).
5. Validar salida: cada línea debe conservar su timestamp `[mm:ss.xx]`; si falla, devolver original y marcar traducción como no disponible.
6. Guardar en caché privada (sidecar o DB) con clave por canción+hash+idioma.

### 7.2 Dónde guardar traducciones

- Directorio privado: `context.getExternalFilesDir(null)/RetroMusic/translations/` (análogo a `LyricUtil.lrcRootPath` que ya usa `/RetroMusic/lyrics/`).
- Nombre: `<title> - <artist>.<lang>.lrc` o un archivo sidecar `<hash>.tr.<lang>.json` con `{original, traducido, idioma, hashOriginal, ts}`.
- No escribir metadatos de traducción en el archivo de audio (evitar modificar tags del usuario salvo consentimiento).

### 7.3 Integración con UI (`LyricsFragment` / `CoverLrcView`)

- **`LyricsFragment`:** añadir menú/toggle "Traducir letras" con tres estados: `Original`, `Traducida`, `Bilingüe`; selector de idioma (preferencia persistida); indicador visual de "traducción automática" (etiqueta pequeña, no confundir con letra oficial del artista).
- **`CoverLrcView`:** hoy renderiza una lista plana `mLrcEntryList`. Para bilingüe, se puede:
  - (a) expandir `LrcEntry` para llevar `textoOriginal` + `textoTraducido` y dibujar dos `StaticLayout` por entrada cuando modo=bilingüe (cambios mínimos en `onDraw`); o
  - (b) aplanar el LRC bilingüe a líneas alternadas (original, traducida, original, traducida...) con el mismo timestamp, reutilizando el parser actual.
  Opción (a) es más limpia; requiere tocar `CoverLrcView` (permitido: este informe no modifica código, solo diseña).
- `updateTime(time)` debe seguir resaltando la línea actual por timestamp; en modo bilingüe resaltar el par.

### 7.4 Integración con `MetadataRepository` / `DjIaEngine` / `LlmDjAdapter`

- `MetadataRepository` ya inyecta `LyricsOrchestrator` (línea 87-88). Exponer ahí `fetchTranslatedLyrics(...)` que combine `fetchLyrics` + traducción.
- `DjIaEngine.analyzeLyrics` ya detecta `isInstrumental` (`VersionInfo.isInstrumental`). Usarlo para **saltar traducción de instrumentales** (ahorra tokens y tiempo).
- `LlmDjAdapter`: reusar la instancia ya cargada (mutex, carga lazy, `release` en `onBackground`). Añadir `translateLrc(lrc, idiomaDestino)` que use el modelo activo con el prompt de 3.1 y `maxTokens` acotado (~256-512). Liberar modelo en `onBackground` como ya hace.

### 7.5 Costos estimados por canción (Poco X4 Pro)

| Escenario | Modelo | Tokens aproximados | Tiempo estimado | RAM extra |
|---|---|---|---|---|
| Letra corta (50 líneas) | Qwen 0.5 B | ~400 | 1-3 s | ~0,6-1,2 GB (Plan B) |
| Letra larga (150 líneas) | Qwen 0.5 B | ~1 200 | 3-8 s | ~0,6-1,2 GB |
| Cualquier letra | ML Kit (~30 MB/idioma) | n/a (local) | <1 s | ~30-60 MB |
| Red opt-in | API externa | ~1 000 | 1-5 s + latencia | mínimo |

No hay costo por token si es local (Qwen/ML Kit). Red = costo por caracteres/tokens + latencia + privacidad.

### 7.6 Prompts recomendados

**Traducir LRC (línea a línea, preservar timestamps):** ver sección 3.1.

**Detectar instrumental (para saltar):** reusar `DjIaEngine.detectVersion` / `isInstrumental`; si `isInstrumental == true`, no traducir.

**Idioma de destino:** usar `Locale.getDefault()` del dispositivo o preferencia guardada del usuario; ofrecer lista de los 50+ idiomas de ML Kit como referencia.

### 7.7 Riesgos de calidad y seguridad

- **Calidad:** traducción literal pierde rima/métrica; nombres propios traducidos erróneamente; pronombres sin género; letras con jerga/argot. Mitigación: prompt restrictivo, validar timestamps, ofrecer modo "original" siempre disponible.
- **Seguridad/privacidad:** letras de canción no son datos personales, pero enviarlas a una API de nube expone contenido del usuario. Regla: **traducción local por defecto; nube solo opt-in explícito**; no embebir claves de API en el APK.
- **Licencia de modelos:** NLLB-Distilled-600M es **no comercial** → evitar si la app puede distribuirse comercialmente o bajo GPLv3. Qwen GGUF: revisar licencia del modelo específico (Qwen suele tener licencia propia, a veces con restricciones para modelos >7B; 0.5 B/1.5 B suelen ser permisivos, pero verificar antes de empaquetar/distribuir). ML Kit: requiere atribución en la app.
- **Copyright de letras:** las letras son obras protegidas. La app ya las obtiene de fuentes con licencia (LRCLIB/NetEase) y las muestra. La traducción derivada no debe redistribuirse públicamente; mantenerla en caché privado del usuario.

---

## 8. Repos GitHub con código reutilizable (verificados)

| Repo | Licencia | ★ | Actualizado | Qué aporta | Link |
|---|---|---:|---|---|---|
| niedev/RTranslator | Apache-2.0 | 10 859 | 2026-12-25 | App Android offline: NLLB-Distilled-600M + Whisper + ONNX Runtime; datos de RAM/tiempo; ML Kit para detectar idioma. Referencia directa de traducción on-device en Android. | github.com/niedev/RTranslator |
| Helsinki-NLP/Opus-MT | MIT | 885 | 2026-12-19 | Modelos y servicios de traducción neuronal por pares de idiomas (Marian). Buena base para modelos ligeros por par. | github.com/Helsinki-NLP/Opus-MT |
| argosopentech/argos-translate | MIT | 6 760 | 2026-12-25 | Librería Python offline (OpenNMT-TK). Alternativa libre para traducción local/servidor. | github.com/argosopentech/argos-translate |
| LibreTranslate/LibreTranslate | AGPL-3.0 | 18 206 | 2026-12-26 | API REST self-hosted de traducción. Cuidado: AGPL. | github.com/LibreTranslate/LibreTranslate |
| zh-plus/openlrc | MIT | 687 | 2026-12-20 | Transcribe y traduce audio a LRC con Whisper + LLMs (GPT/Claude). Referencia de pipeline LRC+traducción. | github.com/zh-plus/openlrc |
| Wilooper/Lyrica | MIT | 113 | 2026-12-25 | API Python de letras (LRC, palabra, sílaba) con traducción y transliteración IA. Referencia de API de letras+traducción. | github.com/Wilooper/Lyrica |
| Rizz404/lrc-translate | — | 0 | 2026-11-02 | Traductor de LRC multi-línea (Go + SQLite + React). Ejemplo de traductor de LRC con timestamps. | github.com/Rizz404/lrc-translate |
| hoangkien1703/dual-sub-replay | MIT | 126 | — | Reproducción de subtítulos duales (bilingüe). Referencia de UX bilingüe. | github.com/hoangkien1703/dual-sub-replay |
| tranxuanthang/lrclib | MIT | 2 404 | — | Cliente/oficial de LRCLIB (base de letras abierta). Confirma que LRCLIB **no provee traducciones**. | github.com/tranxuanthang/lrclib |
| neosun100/translategemma | MIT | 45 | — | Gemma ajustado a traducción (GGUF). Alternativa de LLM pequeño para traducción. | github.com/neosun100/translategemma |

Repos consultados que **no sirven** como dependencia activa: `mozilla/bergamot` y `project-babel/bergamot` (404, proyecto discontinuado); NLLB por licencia no comercial (CC BY-NC).

---

## 9. Top 10 recomendaciones priorizadas

1. **Implementar `LyricsTranslator` como capa nueva** entre `LyricsOrchestrator` y `LyricsFragment`, reusando `MetadataRepository` para la inyección (no tocar `LyricsOrchestrator` salvo añadir un paso opcional post-fetch).
2. **Motor primario offline: Qwen 0.5 B ya descargado** vía `llama-android`/`LlmDjAdapter` (reusar mutex, carga lazy, `release` en `onBackground`), solo si pack instalado y RAM libre ≥1,2 GB (umbral Plan B existente).
3. **Fallback offline: ML Kit** (`com.google.mlkit:translate:17.0.3`, modelos ~30 MB/idioma, descarga Wi-Fi, atribución requerida) cuando Qwen no esté disponible o esté en modo bajo RAM.
4. **Red (Google/DeepL/OpenAI) solo opt-in explícito del usuario**, nunca por defecto, respetando la regla de privacidad del repo (no enviar letras sin consentimiento; no embebir claves de API en el APK).
5. **Traducir línea a línea preservando timestamps `[mm:ss.xx]`; no traducir metadatos/etiquetas LRC; validar salida y descartar si los timestamps se rompen.**
6. **Guardar traducciones en directorio privado de la app** (`/RetroMusic/translations/`), claveadas por canción + hash de letra original + idioma, con invalidación al cambiar la letra.
7. **UI en `LyricsFragment`:** toggle Original / Traducida / Bilingüe, selector de idioma, indicador "traducción automática"; `CoverLrcView` renderiza pares (entrada con original+traducido) o líneas alternadas.
8. **Saltar instrumentales** usando `DjiaEngine.isInstrumental()` y no traducir si `modo == original`.
9. **Modo bajo RAM (`djIaLowRam`):** desactivar traducción (o forzar ML Kit ligero) para no comprometer el sistema en el Poco X4 Pro sin swap.
10. **Evitar NLLB-Distilled-600M como dependencia** por su licencia no comercial (incompatible con uso comercial/GPLv3); si se usa ML Kit, incluir la atribución requerida en la app.

---

## 10. Fuentes verificadas (links reales consultados)

- LRCLIB API y docs: https://lrclib.net/ y https://lrclib.net/docs.txt (confirma: sin API key, rate-limited, **sin campo de traducción**)
- Repo LRCLIB: https://github.com/tranxuanthang/lrclib
- ML Kit on-device translation (Android): https://developers.google.com/ml-kit/language/translation/android.md.txt (`com.google.mlkit:translate:17.0.3`, ~30 MB/idioma, 50+ idiomas, atribución)
- ML Kit traducción (general): https://developers.google.com/ml-kit/language/translation
- Spotify soporte de letras: https://support.spotify.com/us/article/lyrics/
- RTranslator (NLLB/ONNX Android, datos de RAM): https://github.com/niedev/RTranslator
- Opus-MT (Helsinki-NLP, MIT): https://github.com/Helsinki-NLP/Opus-MT
- Argos Translate (MIT): https://github.com/argosopentech/argos-translate
- LibreTranslate (AGPL-3.0): https://github.com/LibreTranslate/LibreTranslate
- openlrc (Whisper+LLM → LRC): https://github.com/zh-plus/openlrc
- Lyrica API (letras+traducción IA): https://github.com/Wilooper/Lyrica
- lrc-translate (Go+SQLite+React): https://github.com/Rizz404/lrc-translate
- dual-sub-replay (bilingüe): https://github.com/hoangkien1703/dual-sub-replay
- TranslateGemma: https://github.com/neosun100/translategemma
- llama-android (dependencia actual del repo): https://repo1.maven.org/maven2/dev/ffmpegkit-maintained/llama-android/0.1.1/

**Nota sobre links no incluidos:** Apple Music, Musixmatch, Genius, NetEase, QQ Music, Pano, Musicolet, Symfonium y Metro son servicios propietarios; no se citan links específicos para no inventar URLs. Su comportamiento se describe a partir de conocimiento público general.

---

**Próximos pasos (sin modificar código todavía):** validar la licencia del GGUF Qwen 0.5 B/1.5 B que se distribuye, definir el esquema de caché (archivo vs DB), y prototipar el prompt de traducción sobre un puñado de letras LRC reales midiendo tiempo y RAM en el Poco X4 Pro.
