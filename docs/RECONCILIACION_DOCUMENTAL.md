# Reconciliación de documentación contradictoria — 31-dic-2026

## Método

Cada afirmación se contrastó con dos factores:

1. Las bitácoras más recientes del repo: commits `e941cc9`, `d38ba48`, `fad45b0`, `276eafc` y `363b848`, además de los runs de GitHub Actions.
2. El código real de la rama `vibe/dj-features-0cc467` en `e0543fd`.

Las bitácoras y auditorías históricas no se reescriben: registran lo que se creyó en su momento. Los documentos vivos se corrigen acá y las notas históricas quedan marcadas como referencia punto-en-el-tiempo.

## Actualización de verificación — 31-dic-2026

El código `d8a68b3` pasó localmente **1.362 pruebas normal / 1.287 fdroid** (0 fallos, 0 errores, 0 skipped), `assembleNormalDebug`, `assembleFdroidDebug`, `lintNormalDebug` y `lintFdroidDebug` con `BUILD SUCCESSFUL` y 0 errores de lint. No existe un run de Actions para ese SHA ni validación en dispositivo; los conteos anteriores pertenecen a sus commits históricos.

## Actualización de verificación — 1-ene-2027

El código `615e84a` pasó localmente **1.376 pruebas normal / 1.301 fdroid** (0 fallos, 0 errores, 0 skipped), `assembleNormalDebug`, `assembleFdroidDebug`, `lintNormalDebug` y `lintFdroidDebug` con `BUILD SUCCESSFUL` y 0 errores de lint. Quedan 3.114 warnings en normal y 3.002 en fdroid, no bloqueantes. No existe un run de Actions para este SHA ni validación en dispositivo. EQ/visualizador, Drive y Jam tienen implementación y tests locales, pero no se marcan como validados en audio real, cuenta Drive real o dos teléfonos.

## Actualización de verificación — HEAD `8a72374`

El código `8a72374` pasó localmente **1.379 pruebas normal / 1.304 fdroid** (0 fallos, 0 errores, 0 skipped), `assembleNormalDebug`, `assembleFdroidDebug`, `lintNormalDebug` y `lintFdroidDebug` con `BUILD SUCCESSFUL` y 0 errores de lint. Quedan 3.147 warnings en normal y 3.035 en fdroid, no bloqueantes. No hay validación CI del HEAD ni en dispositivo. Drive incluye subida y descarga; el limitador nativo está aislado para API 28+ y deshabilitado con mensaje en API 24–27. Ninguna de estas funciones se marca como validada en cuenta Drive real, audio real o dos teléfonos.

## Actualización de verificación — HEAD `ac28087`

El código `ac28087` pasó localmente **1.379 pruebas normal / 1.304 fdroid** (0 fallos, 0 errores, 0 skipped), `assembleNormalDebug`, `assembleFdroidDebug`, `lintNormalDebug` y `lintFdroidDebug` con `BUILD SUCCESSFUL` y 0 errores de lint. Quedan 3.147 warnings en normal y 3.035 en fdroid, no bloqueantes. `65af3a3` reenvía los comandos no resueltos de la sesión al asistente y `ac28087` mejora su feedback. Las pantallas DJ y asistente siguen separadas visualmente; una unificación integral requiere plan de rediseño. No hay validación CI del HEAD ni en dispositivo.

## Veredictos

| Punto | Afirmación histórica | Veredicto | Evidencia en código | Estado real |
|---|---|---|---|---|
| Spotify OAuth | “Spotify no tiene OAuth” | **Falso** | `SpotifyOAuthProtocol.kt` implementa Authorization Code + PKCE S256, estado aleatorio y redirect `retromusic://oauth/callback`; `SpotifyOAuthService.kt` intercambia/renueva tokens; `SpotifyOAuthActivity` está registrada en el manifiesto; `app/build.gradle.kts` y el workflow reciben `RETRO_SPOTIFY_CLIENT_ID` | OAuth básico implementado. La bitácora `e941cc9` registra que el usuario lo validó. Siguen pendientes las pruebas de scopes y operaciones de playlists con la cuenta real |
| Piper / TTS neuronal | “`piper-jni` no trae binarios Android y no hay AAR” | **Falso para la implementación actual** | `app/libs/sherpa-onnx-2.0.4.aar` está versionado; `app/src/main/assets/piper/` incluye `es_ES-davefx-medium.onnx`, config, tokens y `espeak-ng-data`; `PiperTtsManager.kt` usa `OfflineTts`; `PiperAssetCopier.kt` copia y verifica los assets | Piper/sherpa-onnx y los assets están empaquetados. Kokoro no está implementado. Falta validar la síntesis neuronal real en dispositivo, no descargar otro binario |
| Identificación por audio | “La identificación por audio usa fallback textual Deezer/iTunes” | **Falso para C1** | `IdentifyRepository.identifyPrimary()` y `identifyPrimaryCandidates()` sólo eligen AudD o AcoustID; no llaman a Deezer/iTunes. `MetadataRepository.searchByText()` es una ruta separada de metadatos textuales y previews | La identificación por audio no sustituye el reconocimiento por coincidencias textuales de etiquetas. La búsqueda textual existe para metadatos, portadas y previews, no como fallback silencioso de C1 |
| YouTube | “YouTube no tiene motor real” | **Falso** | `app/build.gradle.kts` incluye `NewPipeExtractor:v0.27.1` sólo en `normal`; `YouTubeSearch.kt` implementa `NewPipeSearchProvider` con búsqueda, video y playlists; la descarga usa el servicio y OkHttp. `YtDlpExecutor.kt` está deshabilitado porque `assets/yt-dlp/` sólo tiene README | NewPipe es el motor real en `normal`. `fdroid` no incluye YouTube. yt-dlp/ffmpeg binarios siguen ausentes; las descargas reales siguen pendientes de validación externa/dispositivo |
| Build local | “No hay build local; todo corre sólo en GitHub Actions” | **Falso como restricción permanente** | El repo usa el wrapper Gradle y Java 21; el entorno actual dispone de JDK, Gradle y Android SDK en `/tmp/retromusic-tools` | El build puede ser local o CI según el entorno. Las verificaciones locales de `e0f0ad5` y `b539504` son válidas para esos commits; no implican build local en cualquier máquina |
| Tests y lint | Los números de tests/lint se presentan como estado actual del HEAD | **Ambiguo y desactualizado** | Los tests están en `app/src/test`, `app/src/testNormal` y variantes | Los conteos corresponden a commits específicos: `e0f0ad5` = 1.153 normal / 1.081 fdroid; `b539504` = 1.160 / 1.088. CI verde: run `52868287409` sobre `8eb6867` y run `52885535817` sobre `ad87e3f`. No se heredan como verificación del HEAD actual |

## Regla de lectura

- Para estado funcional actual: este documento + `docs/PENDIENTES_100.md` sección 0 + código + CI/dispositivo.
- Para historial: `AGENTS_CONVERSATIONS/`, `docs/AUDIT_FEATURES.md` y `docs/research/` son referencia punto-en-el-tiempo.
- Ningún conteo de tests, lint o CI de un commit anterior se marca como verificado para otro commit.

## Validaciones que siguen abiertas

- Dispositivo: baúl/SAF, C3, YouTube real, Piper real, GGUF real, NVIDIA con clave, tareas/notificaciones, Replay, transiciones, Auto/widgets, TalkBack, EQ/dinámica/visualizador real y Jam entre dos teléfonos.
- Drive: credenciales `RETRO_DRIVE_CLIENT_ID` o cliente compatible, consentimiento y pruebas reales de subida y descarga a Drive.
- Spotify: scopes y operaciones de playlists con la cuenta registrada.
- YouTube: extracción/descarga real, PoToken/anti-bot y disponibilidad de streams, sin bypass.
- Privacidad N12/N14: caché binaria de terceros, logs y pruebas de fuga en dispositivo.

## Reglas acordadas interactivamente — 31-dic-2026

- Build local o CI según el entorno; no hay una restricción permanente de “sólo CI”.
- OAuth y conectores: APIs oficiales, credenciales del usuario, consentimiento, dry-run y pruebas de scopes.
- Piper/sherpa-onnx y assets empaquetados; fallback al TTS del sistema y validación en dispositivo.
- Bitácoras históricas: no reescribir; marcar como punto-en-el-tiempo y corregir documentos vivos.
- Privacidad del baúl: fail-closed y `includeVault=false` en superficies públicas.
- UI/UX: sólo funciones agregadas; no cambiar la estética base; rediseños grandes con investigación + implementación directa (sin plan previo, a pedido del usuario).
- Flavors: simplificar código compartido sin romper el aislamiento de `normal`/`fdroid`.
- Room: migraciones reales y sin editar schemas generados.
- Borrado: confirmación explícita + backup/cuarentena + SHA-256 de originals.
- Continuidad: seguir sin pausar; preguntar sólo ante riesgo irreversible, seguridad o cambio de alcance.
- Features grandes: contexto del usuario + investigación + implementación directa, completa y total; sin plan previo ni confirmación previa (decisión del usuario).
- EQ interno: decisión reabierta; se puede implementar con las reglas técnicas y de privacidad.
- Convertidores externos: automatización sólo con consentimiento explícito y sin datos del baúl.
- Micrófono vs `AudioPlaybackCapture`: elegir según el caso, con consentimiento cuando corresponda.
- Last.fm import y bypass de anti-bot/PoToken/cookies: siguen prohibidos.
- Multi-agente: claims + takeover por inactividad >3 h + commits atómicos.
- Entrega: sólo `vibe/dj-features-0cc467` y PR #1; commits lógicos y push, sin force-push ni reescritura de historial.
