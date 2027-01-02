# Pendientes para el 100 % — estado reauditado

> Las reglas generales vigentes están en `PROJECT_RULES.md`; las contradicciones documentales resueltas están en `docs/RECONCILIACION_DOCUMENTAL.md`.

- **Rama de trabajo:** `vibe/dj-features-0cc467`.
- **Alcance:** auditoría contra el árbol real de `app/src`, `app/src/normal`, `app/src/fdroid`, tests y Gradle.
- **Verificación:** la evidencia por commit y runs está centralizada en `docs/RECONCILIACION_DOCUMENTAL.md`; no se heredan conteos de tests/lint como estado del HEAD actual.
- **Límites:** no hay dispositivo ADB confirmado. El CI del HEAD actual se consulta en los checks del PR #1; runs anteriores no se marcan como verificación del HEAD.

Leyenda: ✅ implementado y cableado · 🟡 parcial · ❌ ausente · 🔒 bloqueado externamente · 📱 requiere validación en dispositivo · ⛔ descartado por decisión.

> Esta versión sustituye la foto antigua de `docs/PENDIENTES_100.md`. Las filas históricas que decían que la rama no compilaba están desactualizadas: los bloqueantes de `TaskCenter`, scene, AAC y TTS fueron corregidos y la compilación actual pasa.

---

## 0. Lista oficial priorizada — actualización 30-dic-2026

> Esta sección manda sobre el inventario histórico de más abajo. `✅ código` significa que el cambio está implementado y compila; no significa que haya sido validado en un teléfono. No hay dispositivos ADB conectados en esta sesión y no se afirma un CI verde para este lote.

### A. Correcciones incluidas en esta tanda

| ID | Cambio implementado | Verificación que todavía falta |
|----|---------------------|--------------------------------|
| C1 | La identificación ya no sustituye silenciosamente el reconocimiento de audio por coincidencias textuales de etiquetas. AudD/AcoustID son los únicos proveedores de esta ruta. | Probar con una canción sin tags y comprobar fuente, resultado y ausencia de fallback Deezer. |
| C4 | El escaneo de duplicados usa huellas Chromaprint crudas (`fpcalc -raw`) y regenera cachés antiguas incompatibles. | Escanear una biblioteca real, comparar duplicados y validar la regeneración de caché. |
| F1/N3 | La importación al baúl distingue duplicados del baúl de los de la biblioteca, permite seleccionar la fila completa y respeta el destino elegido. | Probar ambos destinos con archivos ya presentes en la otra colección. |
| C3 | La captura de reproducción usa un foreground service `mediaProjection`, el permiso y el tipo correctos; ya no llama a `getMediaProjection()` desde la activity. | Consentimiento, notificación de primer plano, revocación y cierre sin crash en Android 13+. |
| N2/N4 | YouTube ya no marca como completada una descarga cuya publicación en MediaStore falló. El audio temporal se conserva y el error es visible. La notificación final queda no ongoing y no se elimina al cerrar la cola. | Descargar audio real, comprobar el archivo final, la carpeta y la notificación de finalizar/error. |
| DJ-META-AI | El cliente está configurado con `nvidia/nemotron-3.5-bolt-e4b` y razonamiento desactivado para respuestas breves. El catálogo oficial confirma el identificador y el endpoint; la traducción usa `qwen/qwen4-35b-a3b`, también confirmado. | Probar latencia y respuestas con una clave válida; no cambiar el modelo sin medir la alternativa. |
| DJ-V-B | Piper usa `OfflineTts(null, config)` para leer los archivos copiados a `filesDir`; la copia de assets y la inicialización ya pueden reintentarse. | Confirmar voz neuronal offline real, sin fallback al TTS de Google, y reintento tras un fallo. |
| UI.stats | Estadísticas registra su toolbar como ActionBar y la zona invisible de gestos ya no tapa la esquina del toolbar. | Comprobar overflow CSV/JSON, gesto de modo privado y TalkBack. |
| F1/SESION | El baúl conserva su pantalla y bloqueo; el desbloqueo es una sesión en memoria que mezcla canciones cifradas en la biblioteca sólo dentro de la app. Incluye PIN/biometría, bloqueo de cola y filtros de favoritos/Para Ti. | Validar PIN, biometría, reproducción, cierre de sesión y ausencia de archivos en MediaStore/gestor de archivos. |
| F1/OPCIONES | El diálogo de desbloqueo permite activar biblioteca, metadatos/carátula de notificación, versión pública y favoritos; los archivos nunca se exportan. | Validar cada interruptor y la versión pública/privada de Android. |
| UI.TAGS | Para Ti incluye acceso al baúl y un centro de herramientas de tags con editor individual, lotes, automatización, artistas y respaldo. | Probar intents con canciones públicas válidas y navegación a Ajustes > Otros. |
| B6-LOCAL | La traducción de letras ofrece GGUF local mediante `LlmDjAdapter`; NVIDIA queda como opción cloud explícita con consentimiento. | Ejecutar inferencia con un pack GGUF real y validar timestamps/idioma. |
| C4-BG | El escaneo de duplicados puede ejecutarse en segundo plano mediante `TaskCenter`, con cancelación, serialización y notificaciones de progreso/resultado. | Validar progresos, cancelación, permisos de notificación y finalización sin pantalla abierta. |
| DJ-SHUFFLE | El modo shuffle se aplica antes de abrir la nueva cola para no heredar el orden anterior. | Validar orden y pista inicial en dispositivo. |

### A2. Transferencia, lote y portadas — 30-dic-2026

| ID | Cambio implementado | Verificación que todavía falta |
|----|---------------------|--------------------------------|
| N19/N20 | La importación de playlists conserva el parser/planner local y agrega botones explícitos hacia Tune My Music y Soundiiz, más acceso al POC de YouTube. La automatización de las webs externas requiere consentimiento explícito y no comparte datos del baúl. | Probar los intents externos y el reingreso manual de una playlist de YouTube. |
| N21 | El POC resuelve playlists de YouTube con paginación, permite selección múltiple y encola por lotes. El manifiesto también acepta `Artista - Canción`, IDs y URLs; las búsquedas de texto son secuenciales, limitadas a 50 y quedan en revisión. | Validar una playlist real, coincidencias ambiguas, cancelación y ausencia de descargas automáticas al importar el texto. |
| UI-COVERS | Recomendaciones, estadísticas, identificación, duplicados y sesiones DJ muestran carátulas con fallback al arte predeterminado. | Revisar carga asíncrona, imágenes ausentes y privacidad del baúl en dispositivo. |
| B6-COVERS | El post-procesado de YouTube descarga la mejor portada disponible, usa la miniatura como fallback y la incrusta junto con los tags. Si la portada falla, el audio y los metadatos se conservan. | Verificar MP3/M4A/Opus reales, formatos de imagen y ausencia de portada incrustada cuando falla la red. |

### A3. Salud en segundo plano y letras — 30-dic-2026

| ID | Cambio implementado | Verificación que todavía falta |
|----|---------------------|--------------------------------|
| C4-BG-HEALTH | El análisis de salud de la biblioteca ahora comparte el flujo de `TaskCenter`: progreso, cancelación, resultado/error y notificación que abre `LibraryHealthActivity`. El analyzer filtra el contenido del baúl y el gestor sincroniza el handle para cancelar incluso al inicio. | Probar progreso, cancelación inmediata, permisos de notificación y reapertura de la pantalla en dispositivo. |
| B6-CARD | Se agregó `LyricVerseShareActivity`: genera una tarjeta JPEG con carátula, título, artista y verso actual, y la comparte por `FileProvider`. El compartir texto existente se conserva y el baúl sigue bloqueado. | Validar la imagen generada, el chooser, los permisos URI y que ninguna canción privada salga de la app. |
| B6-INLINE | La traducción local/cloud se guarda en caché y se muestra en un panel independiente; ya no llama a `editSyncedLyrics` para reemplazar el LRC original. El panel funciona también sobre letras sincronizadas y se limpia al recargar la canción o la letra. | Probar traducción local real, traducción cloud con clave, comparación visual, recarga y ausencia de escritura accidental del LRC. |
| DJ-META-AI | Se verificó en el catálogo oficial de NVIDIA que `nvidia/nemotron-3.5-bolt-e4b` y `qwen/qwen4-35b-a3b` existen y usan `https://integrate.api.nvidia.com/v1/chat/completions`. No se cambió el modelo configurado. | Probar latencia y respuestas con una API key válida; los `SocketTimeoutException` siguen siendo un bloqueo de red/configuración, no una razón para cambiar modelos a ciegas. |
| N2/N4 | Se revisó el camino de publicación de YouTube: la política existente exige indexación en Android 10+ sin carpeta propia y conserva el original en carpetas personalizadas/legacy. Sus pruebas de política están incluidas en la suite normal. | Descargar audio real y simular una publicación fallida en dispositivo para confirmar archivo final, biblioteca y notificación. |

### A4. Asistente DJ, tareas transversales, Replay y transiciones — 30-dic-2026

| ID | Cambio implementado | Verificación que todavía falta |
|----|---------------------|--------------------------------|
| DJ-ASSISTANT | Nueva pantalla accesible desde Sesiones DJ: chat texto/voz con contexto local, historial persistente acotado, comentarios entre tracks con borrado individual/total, estadísticas locales sin baúl, estado/actividad y cambios de género/artista con confirmación. `DjConversationStore` rechaza IDs del baúl y no guarda rutas. La lectura en voz de respuestas es opt-in y usa el `TtsEngine` existente. | Probar entrada/salida de voz, comentarios, edición de tags reales, historial y guards del baúl en dispositivo; no se afirma síntesis neuronal validada. |
| DJ-SESSION-PERSIST | `DjSessionStateStore` conserva solamente etiquetas de sesión (`mood`, `status`, `activity`), acotadas y sin pista actual, IDs del baúl ni metadatos privados. | Reiniciar la app y comprobar que las etiquetas reaparecen sin filtrar el baúl. |
| DJ-PROMPT | Playlists desde prompts usando `DjFreeTextParser`, biblioteca/Room, features y `DjIaEngine`; generación en `TaskCenter`, cancelación, notificación y confirmación antes de insertar en Room. | Generar una playlist real, cancelar durante la generación y comprobar el resultado persistido. |
| TASK-DJ-REC | `TaskKind.DJ` y `TaskKind.RECOMMENDATION`, notificaciones genéricas y resultados `TASK_COMPLETED/FAILED/CANCELLED` en el historial de actividad. Recomendaciones locales y online usan el mismo patrón; YouTube conserva sus notificaciones propias. | Validar permisos de notificación, cancelación y reapertura del TaskCenter en dispositivo. |
| TASK-PERSIST | `TaskSnapshotStore` y `TaskHistoryManager` guardan un historial privado acotado de snapshots genéricos (ID, tipo, estado, progreso y fechas), sin títulos, detalles, errores, URLs ni rutas. Al reiniciar, las tareas activas se marcan como interrumpidas y los IDs nuevos son únicos. | Probar reinicio del proceso, recuperación de resultados, cancelación de tareas interrumpidas y ausencia de datos sensibles en `task_history.json`. |
| TASK-NOTIFICATIONS | Las descargas de packs, YAMNet y el análisis de audio del editor publican progreso, resultado, cancelación e interrupción mediante `TaskNotificationManager`; los callbacks diferidos comprueban que la tarea siga activa. | Validar notificaciones, permisos, cancelación y ausencia de avisos de progreso después del resultado en dispositivo. |
| UI-ASSISTANT | Tarjetas Material para mensajes, recomendaciones y resultados YouTube, con portadas/miniaturas y fallback. | Revisión visual y TalkBack en dispositivo. |
| UI-REPLAY | `WrappedReplayActivity` con tarjetas secuenciales de resumen, artistas, canciones, géneros/emociones y comparación, usando el mismo `StatsViewModel` y `includeVault`. | Navegación, compartir y privacidad pública/privada en dispositivo. |
| DJ-TRANSITIONS | `AlbumTransitionDetector` distingue álbum continuo, opening, ending (cuando se conoce la cantidad de tracks) y mixes especiales; se conectó a la protección del crossfade. Las pruebas de silencio, marcas y crossfade existentes siguen vigentes. | Validar transiciones reales entre álbumes y tracks con/sin tags de track number. |
| N19/N20-GUIDE | Guía dentro del POC para Plan A/Plan B, con enlaces manuales a Tune My Music y Soundiiz y campo para pegar el enlace convertido. El botón transfiere ese texto al POC para revisión; las playlists válidas se resuelven y el texto libre no inicia búsquedas automáticas. La automatización de los sitios externos requiere consentimiento explícito. | Probar los intents externos y el flujo manual completo en dispositivo. |

### A5. Validación de modelos y accesibilidad — 30-dic-2026

| ID | Cambio implementado | Verificación que todavía falta |
|----|---------------------|--------------------------------|
| DJ-PACK-VALIDATE | Ajustes → DJ IA incluye «Verificar integridad del pack». `GgufArtifactValidator` comprueba existencia, tamaño exacto, cabecera GGUF y SHA-256 completo en `Dispatchers.IO`, sin cargar el modelo ni modificar el archivo. | Ejecutar la acción con un pack real y comprobar el resultado; la inferencia GGUF sigue sin validarse en dispositivo. |
| AUDIO-MODEL-VALIDATE | Ajustes → DJ IA incluye validación del YAMNet instalado: existencia, tamaño exacto, cabecera TFLite y SHA-256 completo. | Ejecutar la acción con el modelo real y comprobar el resultado; la clasificación en dispositivo sigue pendiente. |
| DJ-TRANSITIONS-QUEUE | `CrossFadePlayer` pasa el conteo de tracks del álbum desde `MusicPlayerRemote.playingQueue` al detector; un ending requiere ese dato conocido. | Validar opening/ending y crossfade con álbumes reales en dispositivo. |
| UI-A11Y | El borrado de mensajes DJ tiene target de 48 dp y Replay anuncia el cambio de página con una live region polite. `8a72374` agrega descripciones y targets de 48 dp a los controles de audio, descripciones a Jam y targets API para los layouts DJ. | Revisar TalkBack, targets y anuncios en dispositivo. |

### A6. Checkpoints de entrega — 30-dic-2026

| Commit | Punto completado | Verificación local |
|--------|------------------|--------------------|
| `fc00935` | Entrada de texto/enlace precargada en el POC sin iniciar búsquedas automáticas para texto libre. | Pruebas focadas de intent y compilación fdroid. |
| `d9108cd` | Restauración de las etiquetas persistidas del DJ al iniciar la aplicación, sin repetir la lectura en la activity. | Compilación de ambas variantes. |
| `044082a` | Validación de existencia, tamaño, cabecera y SHA-256 del YAMNet instalado. | `AudioModelArtifactValidatorTest` y compilación fdroid. |
| `ecc4f5f` | Campo Plan B para pegar el enlace convertido y transferirlo al POC para revisión. | `PlaylistTransferGuideActivityTest`, `YouTubeDownloadActivityIntentTest` y suites completas. |
| `0ddcaa0` | Documentación de checkpoints, Plan B y validación de modelos. | Sin cambios de código. |
| `be93e05` | Exigencia de `RECORD_AUDIO` para captura de escena y playback capture. | `SceneVolumePolicyTest` y compilación fdroid. |
| `280d948` | Navegación por `OnBackPressedDispatcher` en la revisión de artistas. | Compilación de ambas variantes. |
| `876364a` | Compatibilidad de `AudioRecord` y `MediaFormat` con Android antiguo. | `AudioTagFeatureParserTest`, `SceneVolumePolicyTest` y compilación de ambas variantes. |
| `1eae92d` | Compatibilidad de SAF legacy, codificación UTF-8 y destrucción de procesos. | `TagBackupTest` y compilación de ambas variantes. |
| `58bdc1a` | Restauración de `VaultSong` desde `Parcel` conservando tipo y campos heredados. | `VaultSongPresentationTest` y compilación fdroid. |
| `e0f0ad5` | Eliminación de dominios de backup inválidos y corrección del formato `%3$d` de la cápsula. | Lint de ambas variantes y suites/APK completos. |
| `f2417c9` | Persistencia robusta de pesos aprendidos DJ con JSON correctamente escapado y tolerancia a entradas inválidas. | `LearnedTasteWeightsTest` y suites completas. |
| `3883cbd` | Parser DJ normaliza keywords acentuados y rangos BPM con guiones. | `DjFreeTextParserTest` y suites completas. |
| `b539504` | Romanización aplicada también a letras simples, con alineación por líneas y timestamps. | `RomanizationHelperTest`, compilación fdroid y suites completas. |

| `dd88f6d` | Comandos contextuales de artistas, cantidades, sesiones y playlists por género/vibra compartidos por DJ y asistente. | 12 pruebas focales y compilación normal. |
| `f200fde` | Recomendaciones online abren la búsqueda del POC con metadatos del candidato; fdroid muestra un aviso sin referenciar YouTube. | `RecommendationDownloadContractTest` y compilación fdroid. |
| `cfd93fd` | Tarjetas de versos con selector/edición de versos, estilos, temas y colores. | `LyricVerseShareOptionsTest` y compilación normal. |
| `8283c93` | Penalización suave de artistas recientes y deduplicación online. | `RecommendationEngineTest` y `OnlineMusicPlannerTest`. |
| `a7bfa4b` | Mapeo de Drive, Jam/transferencia, streaming, EQ y visualizador. | Documento de investigación, sin claim de implementación externa. |
| `6c9804e` | `accessibilityHeading` marcado como API 28 para minSdk 24. | Lint normal/fdroid sin errores. |
| `d8a68b3` | Asistente unifica búsqueda local y apertura del baúl con guards. | Pruebas focales de parser y compilación fdroid. |
| `4aa3188` | EQ interno con presets/bandas/persistencia y visualizador real con guards del baúl. | Tests focales de modelos y compilación normal/fdroid; validación de audio en dispositivo pendiente. |
| `0739ef5` | Parser, launcher y accesos compartidos entre DJ y asistente. | Pruebas de parser y compilación normal/fdroid. |
| `3280369` | Conector oficial de Drive con OAuth PKCE, scope `drive.file` y upload resumible de archivos públicos. | Tests de scope/metadatos y compilación normal/fdroid; subida/descarga real pendiente de credenciales. |
| `ef295e0` / `538100e` | Jam Bluetooth con manifiesto, SHA-256, SAF y playlist de coincidencias públicas. | Tests de protocolo y compilación normal/fdroid; transferencia real pendiente de dos dispositivos. |
| `615e84a` | Corrección de “Ayer” entre años detectada por la suite. | `AppActivityDisplayTest` y suite completa en verde. |
| `0367c47` | Drive lista archivos y descarga a SAF con `.part`, verificación de tamaño/hash y rename posterior. | Tests focales de protocolo y compilación fdroid; subida/descarga real pendiente de credenciales. |
| `140ab57` | Limitador nativo con parámetros de dinámica, estilos de color/intensidad del visualizador y presets de audio. | Tests focales de modelos y compilación normal/fdroid; validación de audio en dispositivo pendiente. |
| `8a72374` | Accesibilidad de controles agregados y aislamiento del limitador para API 28+, con deshabilitación explícita en API 24–27. | Suites completas, assemble y lint de ambas variantes en verde; TalkBack/audio real pendientes. |
| `65af3a3` | La sesión reenvía al asistente los comandos de voz no resueltos y los textos libres/no reconocidos. | Pruebas focales de parser/contexto, compilación y suites completas de ambas variantes. |
| `ac28087` | El asistente muestra el feedback específico para comandos desconocidos y evita dejar recursos sin uso. | Suites completas, assemble y lint de ambas variantes en verde. |
| — | Accesibilidad: todos los targets táctiles con dimensión fija <48dp se ampliaron a 48dp en `activity_dj_assistant.xml`, `activity_dj_session.xml`, `activity_recommendations.xml`, `dialog_now_playing_insight.xml`, `item_dj_assistant_message.xml` e `item_playlist_draft_track.xml`. Auditoría estática: 0 targets clickeables con dimensión fija <48dp restantes. | Escaneo estático de layouts (0 issues). Compilación/lint/tests pendientes de CI o entorno local. |
| — | Internacionalización: strings hardcodeados en `fragment_stats.xml` reemplazados por placeholders en nuevo `strings_stats_placeholders.xml`; icono decorativo ⏱ marcado `importantForAccessibility="no"`. | Escaneo estático de layouts. Compilación/lint/tests pendientes de CI o entorno local. |
| — | DJ asistente — lenguaje natural contextual: nuevo `DjNaturalCommandParser` entiende frases completas ("quiero escuchar rock para estudiar", "dame canciones de Bad Bunny", "mis playlists", "cuánto escuché esta semana", "activá el aleatorio", "ayuda") y las convierte en 16 nuevos tipos de `DjAssistantCommand` (Search, PlayArtist, ListPlaylists, OpenPlaylist, DeletePlaylist, RenamePlaylist, FavoriteToggle, QueueList, QueueClear, StatsPeriod, TopArtists/Songs/Genres, Help, ShuffleMode, RepeatMode). Ejecutores implementados en `DjAssistantActivity`; `DjSessionActivity` reenvía los no-sesión al asistente. Chips de sugerencias bajo el input. Tests puros `DjNaturalCommandParserTest` (18 casos). Commits `c474765`, `7979e98`, `e868f8b`. | Verificado local: fdroid/normal suites en verde, assemble y lint OK (ver abajo). Validación en dispositivo pendiente. |
| — | DJ asistente — puente LLM→acción: `DjIntentProtocol` permite que el modelo local clasifique la intención de mensajes libres entre acciones ejecutables no destructivas y las ejecute; fallback al chat local si el modelo no está disponible. Commits `5658848` (fixes compilación), `3264ec1` (puente LLM). | Verificado local: fdroid 1342 / normal 1417 tests en verde; assemble y lint de ambas variantes BUILD SUCCESSFUL, 0 errores de lint. Inferencia GGUF real y validación en dispositivo pendientes. |
| — | Spotify post-OAuth: `SpotifyApiClient.playlistTracks()` con metadatos, `SpotifyImportProtocol` (matching remoto→biblioteca local, tests puros 8 casos) y UI en Ajustes → Spotify con perfil, playlists remotas e importación a playlist local con confirmación. Commits `5df598e`, `e6c5f73`. | Compilación y tests Spotify (46) en verde. Requiere `RETRO_SPOTIFY_CLIENT_ID` configurado y validación real con la cuenta del usuario en dispositivo. |
| — | DJ asistente — expansión de capacidades: comando de renombrado de archivo (`RenameCurrent` vía `RenameService` con preview+confirmación, respeta baúl/colisiones), herramientas de las secciones originales de Retro Music (`DjUnifiedTool.SEARCH/PLAYLISTS/ARTISTS/ALBUMS/GENRES` vía `MainActivity.OPEN_SECTION`) y botones de acceso rápido a Búsqueda/Playlists en la barra de atajos. Regla de plan previo eliminada a pedido del usuario (features grandes se implementan directas). Commits `bcdc9e6`, `2e6ff39`, `d5548ac`, `d93bff1`. | Verificado local sobre el HEAD final: **fdroid 1346 / normal 1421 tests en verde**; `assembleNormalDebug`, `assembleFdroidDebug`, `lintNormalDebug`, `lintFdroidDebug` BUILD SUCCESSFUL con 0 errores de lint. Validación en dispositivo y CI del HEAD pendientes (CI bloqueado con HTTP 403 de la GitHub App; sin ADB conectado). |

La verificación completa sobre el código `d8a68b3` quedó en **1.362 pruebas normal / 1.287 fdroid**, ambas sin fallos, errores ni skipped; `assembleNormalDebug`, `assembleFdroidDebug`, `lintNormalDebug` y `lintFdroidDebug` con `BUILD SUCCESSFUL` y **0 errores de lint**. Quedan warnings no bloqueantes. No hay run de Actions para este SHA ni validación en dispositivo; no se afirma CI verde, descargas reales, GGUF real, Piper real ni identificación externa real.

La verificación completa sobre el código `615e84a` quedó en **1.376 pruebas normal / 1.301 fdroid**, ambas sin fallos, errores ni skipped; `assembleNormalDebug`, `assembleFdroidDebug`, `lintNormalDebug` y `lintFdroidDebug` con `BUILD SUCCESSFUL` y **0 errores de lint** (3.114 / 3.002 warnings no bloqueantes). No hay run de Actions para este SHA ni validación en dispositivo; no se afirma CI verde, subidas Drive reales, transferencias Jam reales, audio EQ/visualizador real, GGUF real, Piper real ni identificación externa real.

La verificación completa sobre el código `8a72374` quedó en **1.379 pruebas normal / 1.304 fdroid**, ambas sin fallos, errores ni skipped; `assembleNormalDebug`, `assembleFdroidDebug`, `lintNormalDebug` y `lintFdroidDebug` con `BUILD SUCCESSFUL` y **0 errores de lint** (3.147 / 3.035 warnings no bloqueantes). No hay validación CI del HEAD ni en dispositivo; no se afirma CI verde, subidas/descargas Drive reales, transferencias Jam reales, audio EQ/dinámica/visualizador real, GGUF real, Piper real ni identificación externa real.

La verificación completa sobre el código `ac28087` quedó en **1.379 pruebas normal / 1.304 fdroid**, ambas sin fallos, errores ni skipped; `assembleNormalDebug`, `assembleFdroidDebug`, `lintNormalDebug` y `lintFdroidDebug` con `BUILD SUCCESSFUL` y **0 errores de lint** (3.147 / 3.035 warnings no bloqueantes). No hay validación CI del HEAD ni en dispositivo; no se afirma CI verde, subidas/descargas Drive reales, transferencias Jam reales, audio EQ/dinámica/visualizador real, GGUF real, Piper real ni identificación externa real.

### B. P0 — validaciones obligatorias en dispositivo

1. **Identificación y duplicados:** canción real sin metadatos, proveedor AudD o AcoustID, resultado por huella y escaneo de duplicados con huellas crudas.
2. **Baúl:** importar a baúl y a biblioteca, cambiar de destino antes de confirmar y verificar que la selección funciona.
3. **C3:** activar captura de reproducción, concesión de proyección, revocación y desactivación sin `SecurityException`.
4. **YouTube:** opt-in, descarga de audio (no video), progreso, resultado final y ubicación del archivo; también probar una publicación fallida.
5. **Piper:** desactivar ElevenLabs y comprobar que la voz offline es Piper, no la voz sintética del sistema.
6. **NVIDIA:** sugerencia de metadatos con la clave configurada; la traducción local offline sigue siendo un trabajo separado.
7. **Estadísticas y baúl:** overflow de exportación, modo privado, importación y una restauración real de backup.

### C. P1 — pendientes de código o decisiones confirmadas

- **Escaneos en segundo plano y notificaciones:** duplicados, salud, playlists DJ y recomendaciones locales/online ya usan `TaskCenter` con cancelación, avisos y resultado en el historial de actividad. El historial de snapshots persiste entre reinicios con metadatos genéricos; las tareas activas recuperadas se marcan como interrumpidas. YouTube conserva sus notificaciones propias; packs, YAMNet y análisis de audio también publican progreso y resultado. Falta validación en dispositivo de permisos, cancelación y reapertura.
- **Privacidad del baúl:** la importación al baúl usa movimiento verificado con SHA-256 y informa si el original no pudo borrarse. La sesión desbloqueada nunca exporta archivos; la interfaz “modo espejo” fue descartada por el usuario.
- **Traducción offline de letras:** ya existe el motor GGUF local y la elección entre offline/cloud; falta validar inferencia real, pack instalado y conservación de timestamps en dispositivo.
- **DJ: orden y shuffle:** el cambio de orden ya está implementado; falta prueba en dispositivo de la pista inicial y el orden aleatorio.
- **Transiciones de audio:** el detector de silencio, marcadores intro/outro, crossfade adaptativo y `AlbumTransitionDetector` están implementados y tienen pruebas puras. Falta validar en dispositivo ending/opening entre álbumes y transiciones especiales; no se reimplementó el motor base.
- **Mejoras 31-dic:** las recomendaciones online abren la búsqueda del POC con los metadatos del candidato y el motor local penaliza suavemente artistas recientes; las tarjetas de versos permiten elegir/editar varios versos y aplicar estilo, tema y color. Las pruebas focales pasaron; falta validación visual y de descargas reales en dispositivo.
- **Accesibilidad integral:** falta auditoría visual/TalkBack completa, alternativas para gestos ocultos y revisión de targets; el arreglo del toolbar no cierra ese punto.
- **Scrobbling C12:** el switch y el permiso de Notification Listener deben verificarse en el dispositivo; no se asume un cambio de código sin reproducirlo.

### D. Features grandes: investigación + implementación directa

Regla vigente (actualizada a pedido del usuario): no requiere plan previo ni confirmación previa para features grandes. Contexto y preferencias del usuario + investigación en GitHub/web/herramientas + implementación directa, completa y total. Solo se consulta ante riesgo irreversible o de seguridad real.

- **DJ integrado tipo Spotify:** la base offline ya está cableada en `DjAssistantActivity` (chat texto/voz, comentarios e historial, cambios revisables, playlists prompt y estadísticas locales). La referencia oficial está en [Spotify DJ](https://support.spotify.com/us/article/dj/) y [pedidos por voz y texto](https://newsroom.spotify.com/2025-10-15/dj-spanish-text-requests-update/). Los comandos contextuales de artistas, cantidades, sesiones y mezclas por género/vibra comparten parser y planner con la sesión; `65af3a3`/`ac28087` completan el reenvío y feedback de comandos no resueltos. Las pantallas visuales permanecen separadas hasta un rediseño integral planificado; falta validación en dispositivo y de inferencia GGUF real; el baúl no se envía a la nube.
- **Mapeo de funciones nuevas:** EQ interno, limitador nativo en API 28+ y visualizador real con estilos ya están implementados y cableados; Drive tiene OAuth oficial, upload resumible y descarga verificada a SAF; Jam tiene protocolo y transporte Bluetooth con SAF y playlist de coincidencias. Las referencias de Spotify/TIDAL/Deezer quedan en `docs/research/14-mapeo-funciones-2026.md`. Drive requiere credenciales y subida/descarga reales; Jam requiere dos dispositivos; EQ/dinámica/visualizador requieren validación de audio en dispositivo. No se afirman validaciones externas.
- **Notificaciones y procesos transversales:** escaneos, recomendaciones locales/online y tareas DJ comparten `TaskCenter`, progreso/cancelación, notificaciones, resultado en actividad y snapshots persistentes. YouTube ya tiene las suyas; falta validación en dispositivo.
- **Baúl modo espejo:** ⛔ descartado por decisión del usuario; se mantiene el baúl original con desbloqueo por sesiones y controles de presentación.
- **Investigación de audio:** la detección de transiciones ya tiene implementación y tests puros. Nuevos modelos locales de reconocimiento y la inferencia GGUF real siguen requiriendo validación técnica en dispositivo; no se afirman resultados no medidos.

### E. Bloqueos externos y configuración

- **Spotify:** el OAuth básico con PKCE quedó validado por el usuario con el redirect `retromusic://oauth/callback` y `RETRO_SPOTIFY_CLIENT_ID` configurado como variable de Actions. La documentación oficial de [scopes](https://developer.spotify.com/documentation/web-api/concepts/scopes) muestra scopes de playlists para el Web API y reserva el requisito Premium para `streaming` del Web Playback SDK; los scopes y operaciones de playlists deben probarse por separado.
- **NVIDIA:** los identificadores actuales están confirmados en el catálogo oficial, pero hacen falta una API key válida y vigente y una prueba de latencia; cambiar de modelo no reemplaza esa validación.
- **YouTube:** NewPipe no necesita API key. La extracción real, PoToken/anti-bot y la disponibilidad de streams siguen siendo externos; no se hacen bypass ni se usan cookies no autorizadas.
- **Piper:** el AAR y los assets ya están incluidos; lo que falta es validación en dispositivo, no descargar otro binario.
- **Last.fm:** no se implementa la importación solicitada previamente; la lectura Pro sigue siendo un bloqueo externo. Deezer/TIDAL/YouTube Music ya tienen conectores oficiales implementados (sección 4) pero requieren credenciales/registro del usuario para activarse.
- **CI/ADB:** el dispatch anterior fue rechazado con HTTP 403 y no hay dispositivo conectado. No se elude esa restricción; hace falta habilitar Actions o conectar el teléfono.

---

## 1. Inventario histórico de implementaciones en esta rama

El inventario siguiente documenta el trabajo previo. No reemplaza las prioridades y los límites de la sección 0.

### Compilación y arquitectura

- `RulePlaylistStore` y `LyricsTranslationStore` usan `@Synchronized`, no la anotación inexistente `@JvmSynchronized`.
- `TaskCenter`/`TaskHandle` y sus llamadores están alineados; la cola ejecuta tareas y publica estados.
- `service/scene` ya no tiene tipos u objetos duplicados; el constructor y el runtime están cableados.
- `AudioHeaderValidator` comprueba AAC antes que MP3 y el test `detectaAacAdts` pasa.
- El TTS del sistema ya no queda inutilizable por un `shutdown()` del singleton al cerrar la sesión DJ.
- Se eliminó código muerto (`DjSessionState`, `PipelineEventBus`, `ResourceBudgetManager`).
- `I4`: el provider HTTP central y la política de red están aplicados a los clientes de la app; YouTube reutiliza el cliente con esa política.

### Tags, metadatos y archivos

- **A1/A2/A9:** limpieza configurable, score multi-señal, descartes, previews y undo están cableados.
- **A3:** selector manual de edición/release y año original/reedición están implementados, incluidos layouts landscape.
- **A4 editor:** batch, ReplayGain, copyright, campos adicionales, SAF y snapshots están implementados. **Decisión adoptada:** se mantiene `jaudiotagger` y el flujo copy-back actual; no se migra a un fork nuevo en este lote. La decisión y sus condiciones de reevaluación están en `docs/PLAN_BC_FUNCIONES_DIFICILES.md`.
- **A5:** resolución mínima de CAA configurable.
- **A6:** logos y fondos de artista se muestran en la ficha, incluidos layouts landscape.
- **Confianza unificada:** portadas y atribución de artistas usan metadatos comparables, identidad exacta, vetoes y niveles HIGH/MEDIUM/LOW; el selector manual muestra fuente y confianza.
- **A7/A8:** export/import, preview, restore, undo y SAF están cableados.
- **H3:** patrones favoritos múltiples, sidecars `.lrc`/`.LRC` y undo de renombrado están implementados.

### Letras y traducción

- **B2:** parser TTML/LRC enhanced/Lyricsfile y render `WordLyricsView` por palabra están cableados.
- **B3:** candidatos LRCLIB, filtro de duración, modo estricto y refresh forzado están implementados.
- **B4:** desfase global y tap-para-sincronizar línea por línea están implementados.
- **B5:** LRCLIB/NetEase y acciones remotas están cableados.
- **B6:** motor remoto de traducción con consentimiento explícito, clave inyectada, rate limiting y cache sólo de traducciones exitosas. El fallback passthrough ya no se presenta como traducción real.
- **N5:** romanización y compartir el verso actual están implementados.

### Identificación, duplicados y pendientes

- **C1:** caché Room persistente de huellas/MBID y resultados por archivo/proveedor.
- **C2:** YAMNet con voz/instrumental, CPU, descarga validada y UI de confianza.
- **C4:** acciones de grupo de duplicados para fusionar metadatos y eliminar del índice, con revisión.
- **C5:** WorkManager cada 15 min prepara candidatos. La escritura automática es **opt-in** (apagada por defecto): al activarla en `TagAutomationActivity`, completa solo campos vacíos/`unknown` con coincidencias ≥ umbral (mínimo duro 85 %, 20 por corrida por defecto, tope 50), nunca escribe sugerencias de IA ni archivos del baúl, rechaza discrepancias de artista de alta confianza, guarda backup previo con `TagSnapshotStore` para deshacer y, si la escritura falla (p. ej. scoped storage en Android 11+), deriva la canción a revisión manual sin reintentar en bucle. Se eliminó la ruta antigua que reescribía tags al abrir la cola.
- **C6:** detección y revisión de artista erróneo están cableadas.
- **C3:** la escena ambiente usa micrófono opt-in y atenuación con fade; se agregaron accesos explícitos a **buscar en biblioteca** y **lista de deseos/favoritos**. `SearchFragment` acepta una consulta inicial. La opción A de **AudioPlaybackCapture** también está implementada con consentimiento `MediaProjection`, captura de `USAGE_MEDIA`, callback de revocación y modos mutuamente excluyentes; requiere validación en dispositivo.

### DJ IA

- **DJ-A1/A2:** marcadores de silencio y reanálisis por `analyzer_version` están cableados.
- **DJ-PACK:** Range/206/416, `.part`, rollback atómico y Wi-Fi-only por defecto.
- **DJ-V-B:** sherpa-onnx 2.0.4 y el modelo Piper `es_ES-davefx-medium` están empaquetados; `PiperTtsManager` copia los assets necesarios a `filesDir`, inicializa `OfflineTts` desde esos archivos en segundo plano, reproduce PCM y mantiene `AndroidTtsEngine` como fallback. La copia y la inicialización pueden reintentarse; la síntesis real requiere validación en dispositivo.
- **DJ-LLM:** `LlmDjAdapter` delega en `LlmEngine`; el motor nativo tiene serialización, cancelación cooperativa y gates de batería/temperatura/modo ahorro. El pack predeterminado sigue siendo Qwen 2.5 1.5B; el 0.5B queda como alternativa más ligera validada por tamaño/SHA-256.
- **DJ-B1/B2:** guardar mix como playlist y compartirlo como texto están implementados.
- **DJ-B3/B4:** embeddings deterministas de metadatos, similaridad coseno, anti-fatiga y curaduría de bloques están cableados. Son embeddings ligeros de metadatos, no embeddings neuronales.
- **DJ-B5/B6:** day-part, comandos de voz y pedidos libres están implementados.
- **DJ-D1/N8:** pesos aprendidos persisten en `SharedPreferences`; la sesión permite aumentar, disminuir o quitar el ajuste por artista y reiniciar todo con confirmación y recálculo.
- **DJ-D2/N1:** salud de biblioteca, score y acciones del radar están implementados.
- **DJ-D4:** cápsula exporta/importa playlists y cambios before/after.
- **N11/N13:** explicación “por qué suena” y centro de tareas están cableados.

### Estadísticas, scrobbling, baúl y red

- **D2:** comparación con el período anterior y exportación de la comparación.
- **D3:** mood persistido con confianza por pista.
- **D6:** reimportación de ListenBrainz deduplicada; Last.fm Pro sigue siendo externo.
- **E1:** se corrigió la acumulación de otras apps cuando `elapsedRealtime` comienza en 0 y se evitó que metadatos incompletos cierren la pista actual. La suite completa pasa.
- **E5/N12:** las salidas externas usan presentación genérica para el baúl; widgets, Auto, letras, red y exportaciones tienen guards. Se eliminaron logs de depuración que copiaban título/artista/álbum del editor.
- **F1–F6/N14:** mover al baúl con SHA-256, crypto-erase/rotación, PIN/FLAG_SECURE, aviso de desinstalación y pantalla “qué sale del teléfono” están implementados.

### Reproductor, accesibilidad y Room

- **G4/G7/G8:** playlists por reglas y backup ampliado compilan y tienen tests.
- **G5:** ecualizador interno reabierto el 31-dic; se puede implementar con las reglas técnicas y de privacidad aplicables. El panel del sistema sigue como alternativa.
- **N6/N7:** normalización, sleep timer, velocidad y tono están cableados; validación de oído/dispositivo sigue pendiente.
- **Accesibilidad:** se agregaron descripciones en notification v31 y controles sueltos, targets de 48 dp en notificaciones y `MotionPreferences` central para reducir movimiento. `AudioFader` ya no divide por una escala cero y completa el fundido inmediatamente cuando el sistema lo requiere.
- **Room:** versión 32, migraciones reales 23→32 y exportación del esquema v32 mediante KSP (`app/schemas/.../32.json`). Se añadieron los JSON históricos reales 27–31 y `RoomSchemaHistoryTest` compara cada migración con el esquema siguiente; las pruebas pasan. Los esquemas 23–26 no existen en el historial del repo y no se fabricaron.

### Online y YouTube

- **N16 Spotify:** Authorization Code + PKCE está implementado con estado aleatorio, redirect `retromusic://oauth/callback`, tokens cifrados en Android Keystore, renewal y perfil `/v1/me`. No hay client secret en la app. Plan A de playlists implementado en código (ver sección 4). Falta que el usuario registre la app y configure `RETRO_SPOTIFY_CLIENT_ID`; Deezer/TIDAL/YouTube Music tienen conectores oficiales implementados pero requieren credenciales/verificación (ver sección 4).
- **YouTube POC:** se corrigió el cierre de respuestas de NewPipe y se endureció la validación de URLs de yt-dlp; no se implementaron bypass de PoToken/anti-bot ni cookies no autorizadas. La extracción real sigue requiriendo validación externa.

---

## 2. Pendientes locales que todavía no se pueden dar por terminados

- **C3 — AudioPlaybackCapture:** el código y el consentimiento están implementados; falta probar en dispositivo la captura real de `USAGE_MEDIA`, la revocación de `MediaProjection` y la interacción con micrófono. Elegir micrófono o `AudioPlaybackCapture` según el caso, con consentimiento cuando corresponda; no hay una sustitución universal.
- **Accesibilidad integral:** la auditoría estática actual encuentra 260 imágenes sin `contentDescription` faltantes, 109 `ImageButton` completos, 11 decorativas excluidas y 0 targets clickeables pequeños positivos. Falta auditoría visual y de movimiento en dispositivo; no se afirma accesibilidad integral verificada.
- **DJ-LLM / modelos:** el pack 1.5B predeterminado y el alternativo 0.5B tienen tamaño/SHA-256 verificados; falta ejecutar inferencia nativa con un GGUF real en dispositivo.
- **T10:** validación en dispositivo de todo lo marcado ✅/📱, incluidos SAF, MP4/WAV, Auto/Asistente, widgets, TTS neuronal y reproducción real.

---

## 3. Bloqueados externamente

- **N16:** el flujo Spotify (OAuth + Plan A de playlists) ya está implementado, pero requiere que el usuario registre la app en Spotify Developer Dashboard y configure `RETRO_SPOTIFY_CLIENT_ID` con el redirect `retromusic://oauth/callback`. YouTube Data API/Google OAuth, Deezer y TIDAL tienen conectores implementados pero requieren credenciales/registro oficial (`RETRO_GOOGLE_CLIENT_ID`, `RETRO_DEEZER_APP_ID`, `RETRO_TIDAL_CLIENT_ID`) y verificación de scopes/redirect en los proveedores.
- **DJ-V-A/N9 neuronal:** stingers, Kokoro y Chromaprint siguen bloqueados por binarios/modelos externos. Piper + sherpa-onnx ya están empaquetados; su única validación restante es en dispositivo.
- **YouTube N2/N4/Y1:** NewPipe no requiere API key; la extracción real, PoToken/anti-bot y las pruebas con streams siguen siendo externos. La publicación y la notificación final ya tienen correcciones de código, pero falta validar la descarga y el archivo en dispositivo.
- **D6 Last.fm:** la lectura Pro está bloqueada externamente; ListenBrainz deduplicación ya está resuelta.
- **CI:** `.github/workflows/build-apk.yml` sólo se dispara manualmente o en `dev`; el dispatch para esta rama fue rechazado con `HTTP 403: Resource not accessible by integration`. No se eludió esa restricción.

---

## 4. Tanda 30-dic-2026 — `vibe/dj-features-0cc467` sobre `51dc3ea`

Estado de los 18 ítems de código/integración/mejora (medido por inspección directa del árbol `app/src`):

### B — Baúl, Para Ti, auditoría N12 y cápsula DJ
- **B1 AmbientSceneController:** ✅ implementado y cableado (`config`, `get()` crea config+detector+controller coherentes, `SceneVolumePolicy.volumeFactorFor` devuelve `DEFAULT_FACTOR`/`previousScene` si `!enabled`; fade y volumen real; test en `SceneVolumePolicyTest`).
- **B2 Baúl mover vs copiar:** ✅ `ImportAssistantDialogFragment` muestra el grupo de acción solo en destino baúl (`radio_vault_action`, `rb_action_move` default / `rb_action_copy`); `VaultRepository.addToVault` cifra, verifica SHA-256 tras descifrar y solo luego borra con `contentResolver.delete()` (`originalDeleted=false` si falla); `MoveToVaultDialog` pide consentimiento `MediaStore.createDeleteRequest`; tests en `VaultRepositoryTest`.
- **B3 Para Ti + baúl:** ✅ `HomeFragment` botón `quickVault` → `VaultUnlockDialogFragment` (8 switches + PIN/biometría); `LibraryViewModel` `VAULT_UNLOCKED`, filtra secciones privadas y mezcla canciones visibles/búsqueda.
- **B4 N12 auditoría:** ✅ `NetworkLogging` seguro (solo método+host+código+ms, solo debug, sin query/headers/body); `RetroGlideExtension.coverDiskCacheStrategy(isVault)` (`NONE` baúl / `RESOURCE` público) y `coverStrategy(song)`; `MetadataRepository.searchByText(song)` y `fetchLyrics` con guards `blockVaultEditor()`/`isVaultMetadataSong`; `LyricsFragment` guarda `isVaultSong`.
- **B5 Cápsula DJ:** ✅ `CapsuleModel` serializa/valida `CapsulePlaylists`/`CapsuleBeforeAfter`, `includesVault:false` forzado; `exportCapsuleToUri` puebla playlists públicas y beforeAfter desde `TagSnapshotStore`, excluye baúl y no recrea `play_events`; tests en `CapsuleTest`.

### D — Conectores oficiales y Spotify Plan A
- **D6 N4 YouTube:** 🟡 código listo (`YouTubeExtractorInfo.VERSION="0.27.1"` alineado a NewPipeExtractor v0.27.1, `YouTubeFailure.FORBIDDEN` detecta potoken/sign in, `YouTubeRetryPolicy` 3 intentos backoff 1/2/4s sin reintentar FORBIDDEN, `YouTubeErrorMessages`, 53 pruebas). Falta evaluación real externa del motor y documentar bloqueo (red/PoToken/cuota).
- **D7 K1-K3 importación asistida:** ✅ `AudioMetadataReader` (`MediaMetadataRetriever`), `AudioHeaderValidator` (`MediaExtractor`), SHA-256 streaming, dedup baúl/lote, `TitleCleaner`, `PlaylistDraftParser/Matcher/Policy`, `PlaylistDraftImportActivity` (umbral 85/margen 5, editar, confirmar, guardar, `openQueue` si `cbPlayAfterSave`), `ImportAssistantDialogFragment`; tests en `ImportAssistantTest`.
- **D8 Spotify Plan A:** ✅ `SpotifyPlaylistProtocol` (match 0.72, `matchSearches`, `planCreate`/`planUpdate`, `chunkUris` 100, `findPlaylistByName`), `SpotifyWebApi` (`SpotifyHttpTransport` inyectable, `/v1/me/playlists` y `/items`, `items.total` con fallback `tracks.total`, 401/403/429/5xx, backoff, cancelación), `SpotifyPlaylistSyncService` (buildPlan lectura + execute dry-run), `SpotifyOAuthProtocol.DEFAULT_SCOPE` ampliado, `SpotifySyncUi` (diálogo dry-run/crear/actualizar/cancelar). **Bloqueado externamente:** requiere `RETRO_SPOTIFY_CLIENT_ID` y registro en Spotify Developer Dashboard.
- **D9 YouTube Data API/Google OAuth:** ✅ `YouTubeDataClient`, `GoogleOAuthService` (PKCE S256, scope `youtube`, redirect `retromusic://oauth/callback`), `ConnectorTokenStore` (Keystore AES/GCM), `ConnectorOAuthRouter`. **Bloqueado externamente:** requiere `RETRO_GOOGLE_CLIENT_ID` y proyecto con YouTube Data API v3.
- **D10 Deezer/TIDAL/YouTube Music:** ✅ `DeezerApiClient` (errores de negocio con HTTP 200 vía `checked`), `TidalApiClient` (OAS v2 oficial, JSON:API, lotes 50), `ConnectorOAuthProtocol` (Google/TIDAL/Deezer), `ConnectorAuthServiceImpls` (Google/TIDAL PKCE, Deezer implícito sin refresh), `ConnectorAuthServices` fábrica. **Bloqueados externamente:** requieren credenciales/verificación oficial (`RETRO_DEEZER_APP_ID`, `RETRO_TIDAL_CLIENT_ID`); no hay descarga de audio.

### E — DJ IA (N8, N10, N11, Smart Mix, Piper)
- **E11 N8 aprendizaje local:** ✅ `LearnedTasteWeights` (JSON en `dj_learned_weights`), `LearnedTasteStore` (mismas prefs, `TasteLearningSink`), `LearnedTastePolicy` (deltas puros, `repeated=true` no anulado por salto temprano), `PlayEventRecorder` con `tasteSink` y notifica al cierre/repeat; `DjSessionActivity` editor de pesos + reinicio con confirmación; tests en `LearnedTastePolicyTest`/`LearnedTasteStoreTest`/`PlayEventRecorderTest`.
- **E12 N10 intención libre:** ✅ `DjFreeTextParser` (duración/mood/estudio/género/década/BPM/idioma) en `DjAssistantActivity`/`DjSessionActivity`; tests en `DjFreeTextParserTest`.
- **E13 N11 reproductor:** ✅ `NowPlayingExplainer`/`NowPlayingInsightDialog` (acepta `songId` de cola y flag `autoPlaySimilar`; botones "Más como esta", "Sumar parecidas a la cola", descartar); `AbsPlayerFragment` acción `action_why_playing`; menú `menu_item_playing_queue_song` con `action_why_playing`/`action_more_like_this`; `PlayingQueueAdapter` abre el diálogo o encadena "Más como esta".
- **E14 Smart Mix:** ✅ `SmartMixPlaylistBuilder`, `saveMixToPlaylist()`/`shareMix()` y diálogo de nombre en `DjSessionActivity` y `DjAssistantActivity` (guardar como playlist y compartir como texto).
- **E15 Piper:** ✅ `TtsEngine.lastError`; `PiperTtsManager.lastError`/`recordError` (log con stacktrace + mensaje, no se traga); copia fallida no permanente (`assetsCopied=false`, reintenta en cada `speak`, fallback TTS sistema); `lastError=null` al obtener motor; tests en `PiperAssetCopierTest`.

### F — UX1 bandeja de actividad
- **F16 UX1:** ✅ `AppActivityRepository`/`AppActivityKind` (`BACKUP_COMPLETED/FAILED`, `SCROBBLE_SENT/FAILED`), `AppActivityCategory` + `category()` + `AppActivityPreferences` (`app_activity_prefs`, todas activas por defecto), `record()` no persiste categorías desactivadas y `entries()` filtra; `AppActivityDisplay` (títulos/detalles/categorías); `AppActivityActivity` menú "Preferencias de actividad" multi-choice; `BackupHelper.createBackup` registra éxito/fallo sin romper backup; `ScrobbleDispatcher` constructor con `activityRepository` opcional al final, registra éxito LB/LastFM y fallo en `markHard`; strings `strings_ux1.xml`; tests en `AppActivityRepositoryTest`/`AppActivityDisplayTest`.

### G — Wrapped y Mood D3
- **G17 Wrapped completo:** ✅ `WrappedMetricsCalculator.kt` puro + tests (minutos por día, rachas, heatmap, novedades vs `priorEvents`, álbumes ≥70%, descubrimientos, topHour/DayOfWeek/Day); `StatsViewModel` integra `wrapped`, `priorEvents` y `albumTrackTotalsProvider`; `MainModule` provee totales desde `AlbumRepository.albums()` con `albumKey`; `WrappedReplayActivity` 10 páginas verticales apiladas (`item_wrapped_card.xml`) y scroll/foco/share; strings `strings_wrapped.xml`.
- **G18 Mood D3:** ✅ `MoodConfidence` con `AudioSignals(energy,bpm,loudness)`, `fromFeature(DjAudioFeaturesEntity?)` y `analyze(title,genre,lyrics,audio)` (letra real→título→género+audio); `PlayEventRecorder` lee género con `MediaMetadataRetriever` y letra embebida con jaudiotagger en modo lectura pura (`AudioFileIO.read(...).tag`, Regla 9) y `audioFeaturesDao.getForSong`; `MainModule` inyecta `audioFeaturesDao`/`tasteSink`; tests en `MoodConfidenceTest`.

### Estado de compilación y pruebas (30-dic-2026)
- **Compilación:** `:app:compileNormalDebugKotlin` + `:app:compileNormalDebugUnitTestKotlin` terminaron con `BUILD SUCCESSFUL in 15m 57s` usando JDK 21 + `LD_PRELOAD=/tmp/opencode/fixexec.so` + aapt2 nativo aarch64. Se corrigieron 2 errores previos (`METADATA_KEY_LYRICS` bajo minSdk 24 en `PlayEventRecorder.resolveTags`, `@Synchronized` en `suspend fun` de `LearnedTasteStore.onPlaybackClosed`).
- **Tests focalizados (verdes):** `WrappedMetricsCalculatorTest` 6/6, `TagAutoWritePolicyTest` 12/12, `TagAutoWriteSettingsStoreTest` 4/4, `PlaylistTransferProtocolTest` 8/8, `PlayEventRecorderTest` 7/7, `MoodConfidenceTest` 13/13, `ImportAssistantTest` 9/9.
- **Suite normal local:** con `-Drobolectric.conscryptMode=OFF` (el jar de Conscrypt solo trae JNI x86_64; sin el workaround fallan 4+ tests de SharedPreferences en aarch64) y excluyendo `RoomMigrationTest`, `RoomSchemaHistoryTest`, `VaultItemDaoTest` y `VaultHistoryPrivacyTest` (SQLite nativo Robolectric no soportado en Linux aarch64), corrieron **1.311 pruebas con 43 fallos**: 37 son `The Robolectric native runtime is not supported on Linux (aarch64)` (entorno, no código) y 6 eran reales, ya corregidos: expectativa de `MoodConfidenceTest` (energía que debía discrepar del género), checkpoint faltante en `PlayEventRecorderTest`, texto de resumen esperado en `PlaylistTransferProtocolTest`, y `ImportAssistant` ahora recorta título embebido y usa el nombre de archivo con extensión como `rawTitle` de respaldo. La corrida completa de esas 4 clases focalizadas quedó verde (37/37).
- **CI en GitHub Actions (30-dic-2026):** run `52868287409` sobre `8eb6867` terminó **success** (7 min 27 s): builds `normal` y `fdroid` OK y **1.328 pruebas** en verde (incluye Room/SQLite nativo y los tests que el aarch64 no puede cargar).
- **APK descargado:** artifact `retro-debug-apk` (id `18290240855`, 534.142.480 bytes) validado con `unzip -t`; APK `normal` debug (340.364.570 bytes) copiado a `/storage/emulated/0/Download/RetroMusic-dj-8eb6867-debug.apk` (sha256 `803e4916515fb1c0c0706f33384f72074c3f1b609a71780977684cd1ca2e649a`).
- **No se afirma validación en dispositivo:** la compilación, los tests y la descarga del APK están verificados; la ejecución en teléfono sigue pendiente porque no hay dispositivo ADB conectado.
- **Rama de UI/UX (31-dic-2026):** worktree `/public/projects/RetroMusicPlayer-uiux`, rama `vibe/ui-ux-polish` basada en `8eb6867`, últimos commits `dc01246` (rediseño inicial) + `76e771d`, `dbcb70c` y `ad87e3f` (aportes de Lovable-UI-DJ y Lovable-UI-Biblioteca: Wrapped tipo historias, DJ y Biblioteca sin degradados, acento del tema Retro, `DjMotion.kt`, `EnergyCurveView`, `DjTickerTextView`, `StatusStackBarView`, vistas de Wrapped). Compilación local `:app:compileNormalDebugKotlin` sobre `ad87e3f` en verde (16m 33s) y CI *Build APK* run `52885535817` **success** (9m 04s): builds normal y fdroid OK y pruebas unitarias normal debug OK. APK `normal` debug copiado a `/storage/emulated/0/Download/RetroMusic-uiux-ad87e3f-debug.apk` (340.635.824 bytes, sha256 `b53ec410a4b2e4a9ab71c6485dcf91e9a03c2baa92ebc6b21bc2801ac31871b5`). Falta validación visual/en dispositivo (sin ADB conectado).

---

## 5. Próxima verificación recomendada

1. Ejecutar CI cuando el usuario habilite el workflow desde la interfaz de GitHub y revisar los logs de `normal` y `fdroid`; no se eludió el 403 del dispatch.
2. Con un dispositivo conectado, validar C3 con consentimiento real, SAF, formatos MP4/WAV, Auto/widgets, TTS neuronal y reproducción.
3. Completar la auditoría visual de accesibilidad y de movimiento; la auditoría XML estática ya está hecha.
4. Probar los scopes y operaciones de playlists de Spotify; el OAuth básico con PKCE ya fue validado por el usuario.
5. Cargar credenciales de Google/Deezer/TIDAL en el build (`RETRO_GOOGLE_CLIENT_ID`, `RETRO_DEEZER_APP_ID`, `RETRO_TIDAL_CLIENT_ID`) y validar redirect/scopes reales; sin credenciales los conectores no se activan.

## 6. Entorno de compilación local (Acode/proot, aarch64) — 30-dic-2026

- El SDK Android local (`/opt/android-sdk-local`, `android-35`/`android-36`, `local.properties` con `sdk.dir`, ignorado por git) trae build-tools x86-64 que no corren en aarch64. Se instaló `aapt2` nativo de Termux (`16.0.0.4-4` + libs en `/tmp/opencode/termux/root/data/data/com.termux/files/usr/`) y un wrapper `/tmp/opencode/aapt2-bin/aapt2` que limpia `LD_PRELOAD` y exporta `LD_LIBRARY_PATH` de Termux + `/system/lib64` + `/apex/com.android.runtime/lib64`.
- JDK 21 (`/usr/lib/jvm/java-21-openjdk`) necesita `LD_PRELOAD=/tmp/opencode/fixexec.so` (shim que remapea `mprotect(PROT_EXEC)` denegado por Android). El wrapper de aapt2 desactiva `LD_PRELOAD` porque el linker bionic no carga el `.so` musl.
- Comando que compila/ejecuta tests: `JAVA_HOME=/usr/lib/jvm/java-21-openjdk LD_PRELOAD=/tmp/opencode/fixexec.so ./gradlew <task> --console=plain --no-parallel --no-daemon --no-configuration-cache -Pkotlin.compiler.execution.strategy=in-process -Pandroid.aapt2FromMavenOverride=/tmp/opencode/aapt2-bin/aapt2 -Dorg.gradle.jvmargs="-Xmx2g -XX:+UseParallelGC -Dfile.encoding=UTF-8"`. Usar `-P` (no `-D`) para forzar Kotlin in-process: el daemon de Kotlin falla de forma intermitente en proot con `Function not implemented` en socket/filesystem.
- Las corridas son lentas (~5–7 min de compilación Kotlin con ~2.5 GB de RAM disponible) y el harness corta comandos a 600 s; lanzar en segundo plano y esperar la notificación.

---

## 7. Tanda 31-dic-2026 / 1-ene-2027 — Pase UI/UX 2 sobre `vibe/ui-ux-polish`

Base: `788b26e` (sincronización fast-forward con `vibe/dj-features-0cc467`). Commit del pase: `1b5328f`. Se trabajó sólo en el worktree `/public/projects/RetroMusicPlayer-uiux`; `vibe/dj-features-0cc467` quedó intacta en `788b26e`.

### Qué se hizo
- **UiFx.kt (kit compartido):** helpers nuevos `applySectionCard`, `applyInsetPanel`, `applyIconBadge`, `applyAccentTint`, `applyAccentSwitch`, `applyFieldStyle`, `staggerChildrenIn` y `setVisibleAnimated`. Todo deriva de `ThemeStore.accentColor` + superficie del tema en colores sólidos (sin degradados, sin neón ni morados); el motion chequea `motionEnabled()` (`MotionPreferences.shouldReduceMotion`).
- **Estudio de audio (`InternalAudioEffectsActivity` + `activity_internal_audio.xml`):** hero con chip de estado y visualizador en vivo, tarjetas tonales EQ/Dinámica/Visualizador, insignias de ícono, sliders con header etiqueta+valor, SeekBars/Switches/Radios/Spinners tintados con el acento, reset/ecualizador del sistema reestilizados y entrada escalonada de bandas/dinámica.
- **WaveformVisualizerView reescrito:** FFT espejado con barras redondeadas y picos con decay, waveform suave con reflejo tenue, retícula guía, estado vacío; interpolación animada sólo con movimiento habilitado, sin invalidaciones ociosas al detenerse la señal.
- **Google Drive (`DriveCloudActivity` + layout):** hero con estado conectado/offline, tarjeta de acciones (subir/descargar/conectar/cancelar), tarjeta de progreso plegable animada; se conservaron permisos/OAuth y lógica de subida/descarga/cancelación.
- **Jam Bluetooth (`JamActivity` + layout):** hero, campo tonal de dispositivos, tarjetas de acciones y progreso animadas; se conservaron permisos, emparejamiento y protocolo.
- **Etiquetas (`TagToolsFragment` + `fragment_tag_tools.xml`):** hero con nota de privacidad en panel inset, grilla 2 columnas de tarjetas con íconos, filas completas para artistas/respaldo, haptics, press spring y stagger de entrada.
- **Tarjeta de versos (`LyricVerseShareActivity` + `LyricVerseShareOptions` + layout):** preview redondeada, selector de verso tonal, chips píldora para estilo/tema/color (con ID para `singleSelection`), botón primario con acento. Opciones renombradas `"Neón"→"Impacto"` y `"Violeta"→"Pizarra"` por la regla sin neón/morados. El export JPEG dibuja la tarjeta sobre un bitmap relleno con el color sólido de fondo para evitar esquinas negras.
- **DJ Assistant (`DjAssistantActivity`):** chips de sugerencia como píldoras tonales con separación, entrada animada del carrusel y `updateSendEnabled()` respetando `motionEnabled()`.
- **Historias a Instagram (`ShareInstagramStory` + drawable/layout):** se quitó el gradiente (fondo sólido oscuro derivado del color de portada), botón con acento y press spring, tarjeta con esquinas 22 dp.
- **YouTube (`YouTubeDownloadActivity` + layouts del flavor `normal`):** hero tonal, búsqueda con `TextInputLayout` + botón primario, resultados en tarjetas planas con borde de selección y miniatura redondeada, estado en panel inset, spinner de calidad con campo tonal, botones jerarquizados y estado deshabilitado atenuado. Se conservaron todos los IDs, tipos y flujos (permisos, SAF, cola del servicio).
- **Recursos nuevos:** `strings_ui2_studio.xml`, `styles_ui2_studio.xml` (`Ui2.SectionLabel/Overline/CardTitle/CardSubtitle/FieldLabel`), `item_ui2_spinner_selected/dropdown.xml`, íconos `ui2_ic_*` (cloud, cloud_upload, cloud_download, link, copy, speed).

### Reglas de diseño respetadas
- Sin degradados, sin emojis, sin neón ni morados: colores sólidos derivados del acento del tema y paleta sobria (`UiTones`, `UiPalette`).
- Movimiento con `ViewPropertyAnimator`/`ObjectAnimator`/custom views, minSdk 24, sin dependencias pesadas nuevas; con movimiento reducido los cambios son inmediatos.
- Privacidad del baúl y lógica de conectores/OAuth/SAF intactas (sólo cambios de presentación y feedback táctil). `LyricVerseShareOptionsTest` valida tamaños y dedupe sin depender de los nombres literales.

### Verificación
- **Compilación local (1-ene-2027):** `:app:compileNormalDebugKotlin` → `BUILD SUCCESSFUL in 21m 30s` (EXIT=0). Sin errores; sólo warnings preexistentes de deprecación (`BluetoothAdapter.getDefaultAdapter`, `TYPE_ANNOUNCEMENT`) y avisos generales del proyecto.
- **CI Build APK:** run `53093359658` sobre `1b5328f` → **success** (7m 33s): build debug `normal` (276 s), build debug `fdroid` (71 s), pruebas unitarias `normal debug` (66 s) y carga del artifact `retro-debug-apk` OK.
- **APK normal debug:** artifact `retro-debug-apk` (id `18382887766`, 534.905.635 bytes) validado con `unzip -t`; APK copiado a `/storage/emulated/0/Download/RetroMusic-uiux-1b5328f-debug.apk` (340.999.961 bytes, sha256 `c1d294d35d1ea22df6b232e9d26969d3b669c8c08e5fda38ae6def9bb1983ddc`).
- **No validado en dispositivo:** sin ADB conectado, no hay capturas ni prueba táctil/visual real de temas claro/oscuro/acentos ni de movimiento reducido; la afirmación se limita a compilación y CI.

---

## 8. Tanda 1-ene-2027 — Pases UI/UX 6 y 7 sobre `vibe/ui-ux-polish`

Base: `d344790` (UI pase 5). Commit de código: `47b5493`. Se trabajó sólo en el worktree `/public/projects/RetroMusicPlayer-uiux`; `vibe/dj-features-0cc467` quedó intacta.

### Pase 6 — Pantallas de análisis y estadísticas
- **Identificación (`AudioIdentifyActivity` + `activity_audio_identify.xml` + `item_identify_result.xml`):** hero + card de acciones, panel inset de estado con `setVisibleAnimated`, resultados en tarjetas con portada redondeada, superficies tonales (`applyDjTonal`/`applyDjOutlined`), press spring, `popIn`/`fadeSlideIn`, botón primario retintado al acento y `installUi2ItemAnimator`. Se conservó toda la lógica de privacidad/identificación.
- **Duplicados (`DuplicateScanActivity` + `activity_duplicate_scan.xml` + `item_duplicate_group.xml` + nuevo `item_duplicate_secondary.xml`):** toolbar Material, hero + card de escaneo con progreso tintado, estados animados, grupos con portada redondeada y filas secundarias con íconos semánticos; adaptadores privados dentro de la activity; límites y acciones intactas.
- **Estadísticas (`StatsFragment` + `fragment_stats.xml` + `card_stats_emotions.xml` + `item_stat_{album,genre,emotion,text}.xml`):** se quitó el emoji de reloj (reemplazado por ícono en badge), superficies planas de hero/tarjetas/paneles inset, FAB con acento, animaciones escalonadas y `installUi2ItemAnimator` en los cinco RecyclerViews, ranking en filas de texto y barras tintadas; IDs, observadores, exportador y gestos intactos. El diálogo de muestras de salud ahora ofrece "Abrir radar de salud".
- **Salud de biblioteca (`LibraryHealthActivity` + `activity_library_health.xml`):** toolbar Material, hero, hallazgos en tarjetas con chip de severidad (`uiTones()`), estado vacío inset, entrada escalonada; tope 200 y `EXTRA_COVER_SCAN` conservados.
- **Nombres de artista (`ArtistMismatchActivity` + `activity_artist_mismatch.xml` + `item_artist_mismatch.xml`):** hero, card de estado, chip de score y botones Material primario/outline; `score`, `btnApply` y `btnDismiss` siguen accesibles.
- **Red saliente (`NetworkOutgoingActivity` + `activity_network_outgoing.xml`):** toolbar Material, hero, switch con acento, resumen inset, filas con host/propósito/counts/fecha y chip de bloqueados, estado vacío; se conserva `KEY_NETWORK_ENABLED = "network_metadata_enabled"` y el diálogo de limpieza.
- Recursos nuevos: `strings_uiux6.xml`, `item_duplicate_secondary.xml`, `item_stat_text.xml`.

### Pase 7 — Arquitectura de información y navegación intuitiva
- **Inicio (`item_quick_tools.xml` + `HomeFragment.adjustPlaylistButtons`):** las 7 herramientas rápidas se agruparon por intención con encabezados (`BIBLIOTECA`: Identificar, Duplicados, Etiquetas y metadatos, Estadísticas; `DJ Y ACTIVIDAD`: Sesiones IA, Actividad reciente; `PRIVACIDAD`: Baúl a ancho completo). Se conservaron todos los IDs `quick*`, los listeners y el texto dinámico de `quickVault`.
- **Ajustes (`fragment_main_settings.xml` + `MainSettingsFragment` + `SettingsFragment`):** secciones "Apariencia y reproducción", "Biblioteca y herramientas", "Cuentas, red y datos" e "Información". Nuevos accesos directos: "Etiquetas y metadatos" (`MusicToolsLauncher.TAG_TOOLS`), "Radar de salud de la biblioteca" (`LibraryHealthActivity`) y "Privacidad de red" (`NetworkOutgoingActivity`). "Otros" pasó a llamarse "Avanzado" y el título del destino se actualizó en `SettingsFragment`.
- **Avanzado (`pref_advanced.xml`):** las 19 claves y listeners se conservaron; quedaron agrupadas en "Biblioteca y listas", "Comportamiento de reproducción", "Red, cuentas y conexiones", "Mantenimiento", "Respaldo de etiquetas" e "Idioma".
- **DJ e IA (`pref_dj_ia.xml`):** el radar de salud salió de Audio IA a su propia sección "Biblioteca y diagnóstico"; sonido ambiente y crossfade adaptativo tienen secciones propias ("Sonido ambiente", "Crossfade adaptativo y transiciones"). Claves e IDs sin cambios.
- **Menú overflow (`menu_main.xml`):** orden estable por frecuencia de uso e íconos semánticos (`ic_trending_up`, `ic_search`, `ui2_ic_copy`, `ic_equalizer`, `ic_playlist_play`, `ic_history`, `ui2_ic_cloud_download`); "Recomendaciones IA" y "Actividad reciente" con strings propias; se conservaron los IDs `action_*`.
- **Herramientas de etiquetas (`fragment_tag_tools.xml`):** título "Etiquetas y metadatos" y fila "Revisar nombres de artista".
- **Accesibilidad (`list_setting_item_view.xml`):** el ícono decorativo de las filas de Ajustes pasó a `contentDescription="@null"` (el título textual ya nombra la acción).
- Recursos nuevos: `strings_uiux7_nav.xml`.

### Verificación
- **Compilación local (1-ene-2027):** `:app:compileNormalDebugKotlin` → `BUILD SUCCESSFUL in 11m 2s` (EXIT=0). Sin errores; sólo warnings preexistentes de deprecación (`onBackPressed`, `capitalize`, Bluetooth/TYPE_ANNOUNCEMENT) y avisos generales.
- **Chequeos estáticos:** XML de layouts/preferencias/menú/strings bien formados; claves de `pref_advanced.xml` y `pref_dj_ia.xml` idénticas a `HEAD`; IDs y refs de recursos de las pantallas nuevas verificados; `git diff --check` sin observaciones.
- **CI Build APK (run `53103208965`, SHA `47b5493`):** **success** (8m 46s): build debug `normal` (323 s), build debug `fdroid` (95 s), pruebas unitarias `normal debug` (70 s) y carga del artifact `retro-debug-apk` OK.
- **APK normal debug:** artifact `retro-debug-apk` (id `18387622114`, 535.474.573 bytes) validado con `unzip -t`; APK copiado a `/storage/emulated/0/Download/RetroMusic-uiux-47b5493-debug.apk` (341.393.698 bytes, sha256 `d59260902e9d4896110c27d659c7ddcde3a32639a9913ae01df744646b864d07`).
- **No validado en dispositivo:** sin ADB conectado, no hay capturas ni prueba táctil/visual real de temas, acentos, contraste ni movimiento reducido; la afirmación se limita a compilación y CI.

---

## 9. Tanda 1-ene-2027 — Pase UI/UX 8 sobre `vibe/ui-ux-polish`

Base: `da77847` + `d52b2ac` (accesos del otro agente). Commits del pase: `2bba3a8` y `2dd4559`. Se trabajó sólo en el worktree `/public/projects/RetroMusicPlayer-uiux`; `vibe/dj-features-0cc467` quedó intacta.

### Tema, paleta y barras
- **Paleta propia `ui8_*` (`values/colors_uiux8.xml`):** escala teal calma y neutros fríos para claro, oscuro y negro AMOLED; acento por defecto `#00897B` (`#80CBC4` en oscuro/negro); guía SAF en teal; apoyo para modo coche. 73 colores nuevos con prefijo propio para no chocar con upstream.
- **Temas base (`styles*.xml` en values, values-v27, values-night, values-night-v27, values-v31 y values-night-v31 + `values-v31/colors.xml` y `bools.xml`):** todos los attrs M3 (`colorPrimary/Container`, `colorSecondary`, `colorTertiary`, `colorSurface*`, `colorOutline*`, `colorOnBackground`, `colorAccent`) usan `ui8_*`; `md3_enabled=false`, `md3_available=true`; `Theme.RetroMusic.Dialog` claro/oscuro, `CarTheme`, `Theme.AppWidget` y Splash v31 alineados. Corregido un `T` sobrante en `styles_parents.xml`.
- **Material You opt-in OFF:** `PreferenceUtil.materialYou` y `ThemeStore.isMD3Enabled` ahora son `false` por defecto (antes `true` en Android 12+); el switch de Ajustes se mantiene para S+.
- **Migración de acento (`App.kt`, `ThemeStore.rawAccentColor`):** configuración v3→v4; sólo se cambia el acento guardado al teal si era el morado por defecto `#7C4DFF`; un acento elegido a mano se respeta.
- **Barra inferior y mini player (`AbsSlidingMusicPanelActivity`, `TintedBottomNavigationView`, `TintedNavigationRailView`):** tinte suave siempre activo derivado del acento (`darkAccentColor()` mezclado con la superficie), ítems/ripple/indicador con el acento elegido; se elimina la dependencia de `materialYou` y la barra ya no queda como bloque morado/saturado.
- **Sin degradados:** `progress_drawable_vertical.xml`, `shadow_pro.xml` y `shadow_up_down.xml` pasan a colores sólidos/attrs del tema.
- **SAF (`SAFGuideActivity.java`):** fondos teal en vez de `md_deep_purple_*`; **Ajustes:** ícono de Audio en teal.

### Pantallas olvidadas pulidas
- **Centro de tareas (`activity_task_center.xml`, `item_task.xml`, `TaskCenterActivity.kt`):** toolbar/superficie del tema, resumen con botón outlined de 48dp, estado vacío centrado, tarjetas M3 con borde y `LinearProgressIndicator` con acento y track del tema; `retintPrimaryToAccent()` en pantalla y filas; IDs intactos.
- **Apoyar el desarrollo (`activity_donation.xml`, `SupportDevelopmentActivity.kt`):** layout vertical con tarjeta Ko-fi ancho completo, ícono 72dp, textos `ui8_*` y botón `kofiButton` cableado a `openUrl(KOFI_URL)`.
- **Restaurar copia (`activity_restore.xml`):** título `restoreTitle`, subtítulo `ui8_restore_subtitle`, `TextInputLayout` outlined, checkboxes de 48dp y botones jerarquizados.
- **Renombrar archivos (`activity_rename_files.xml`, `item_rename_preview.xml`, `empty_rename.xml`, `RenameFilesActivity.kt`):** toolbar/superficie, campo outlined con `startIcon`, botones outlined/primario, preview con divider y colores M3, vacío legible; `<include>` de `emptyGroup` envuelto en `FrameLayout` con constraints para conservar `binding.emptyGroup.root`; `retintPrimaryToAccent()`.
- **Editor de reglas (`activity_rule_playlist_editor.xml`, `RulePlaylistEditorActivity.kt`):** toolbar/superficie, campo y spinner con `applyFieldStyle()` + adaptadores `item_ui2_spinner_*`; `retintPrimaryToAccent()`. Se corrigió el bug preexistente de edición (`ruleId >= 0L && store.get(ruleId) != null`).
- **Novedades (`fragment_whats_new.xml`):** `paddingBottom 88dp`, FAB con colores coherentes.
- **Bloqueo (`activity_lock_screen.xml`, `fragment_lock_screen_playback_controls.xml`):** fondo negro, texto con padding y `TextViewBody2`, controles con tinte blanco (`app:tint="@color/md_white_1000"`), sin `roundSelector` en el FAB.
- **Modo coche (`activity_drive_mode.xml`, `layout-land/activity_drive_mode.xml`, `ui8_circle_bg.xml`):** fondo negro/superficie, botones circulares con `ui8_circle_bg`, íconos blancos (portada sin tinte), slider con thumb/activo blancos y track inactivo `ui8_drive_slider_inactive`.
- **Permisos (`activity_permission.xml`, `PermissionItem.kt`):** raíz con `?attr/colorSurface`; badge numérico con fondo del acento al 22 % y texto `palette.accentText` (contraste ≥ 4.5:1).
- **Recursos nuevos:** `values/colors_uiux8.xml`, `values/strings_uiux8.xml`, `drawable/ui8_circle_bg.xml`.

### Integración con el otro agente
- `d52b2ac` (Vibe Agent) suma accesos en Home (Asistente DJ, Jam, Ecualizador/visualizador, Drive), Ajustes → Avanzado y Tag Tools (Renombrar, Importar playlist). El rebase de este pase encima fue limpio; se revisó su UI y respeta la agrupación y las reglas de diseño.
- **Pulido de las tarjetas nuevas de Tag Tools (`2dd4559`):** se reemplazó el encabezado repetido por `ui8_tags_section_files` ("Archivos y playlists"), se separó la segunda tarjeta 10dp, se les asignaron IDs (`icTagRename`, `icTagRenameChevron`, `icTagPlaylistImport`, `icTagPlaylistImportChevron`) y se sumaron a `setupUiPolish()` para recibir `applySectionCard`, badge de ícono con acento, tinte de chevron, press spring y entrada escalonada como el resto del tablero.

### Verificación
- **Compilación local (1-ene-2027):** `:app:compileNormalDebugKotlin` → `BUILD SUCCESSFUL in 19m 17s` (EXIT=0). Sin errores; sólo warnings preexistentes.
- **Chequeos estáticos:** todos los XML de recursos se parsean; 73 colores `ui8_*` definidos y referenciados correctamente; IDs originales conservados en los layouts tocados; `git diff --check` limpio; sin morados ni degradados nuevos en layouts/drawables/temas.
- **CI Build APK:** run `53142579172` sobre `2dd4559` → **success** (7m 39s): build debug `normal` (271 s), build debug `fdroid` (84 s), pruebas unitarias `normal debug` (70 s) y artifact `retro-debug-apk` OK. El run `53142328985` sobre `2bba3a8` también fue **success** (376 s).
- **APK normal debug:** artifact `retro-debug-apk` (id `18402478213`, 535.490.056 bytes) validado con `unzip -t`; copiado a `/storage/emulated/0/Download/RetroMusic-uiux-2dd4559-debug.apk` (341.415.970 bytes, sha256 `98669d7025cef417b6749623eb7dd401be3ba072460ff4aed226a608c0366110`).
- **No validado en dispositivo:** sin ADB conectado, no hay capturas ni prueba táctil/visual real de temas, acentos, contraste ni movimiento reducido; la afirmación se limita a compilación y CI.

---

## 10. Tanda 2-ene-2027 — Investigación de los 17 repositorios externos

- **Entregable:** `docs/research/16-repositorios-externos-implementacion.md`. Revisa y amplía el catálogo `docs/research/15-repositorios-externos.md` de `build/vibe/dj-features-0cc467` (`38f1aa791`; la rama siguió a `1e9939017`), que había descartado o dejado como referencia a CimBar, CyberJuke, Lumo, Spotify Playlist Downloader, NicotinD, VaultExplorer, Flac-R, los cuatro plugins Vanilla y Marmalade.
- **Decisión de planificación:** los 17 entran como **segundas opciones conmutables desde Ajustes** (`repo_*`, default siempre el comportamiento actual), con port directo o recreación exacta del flujo cuando el código original choca con licencias (AGPL de NicotinD, MPL de Codecobo) o con ToS (scraping de Spotify, YouTube/InnerTubeX en CyberJuke y Unison, endpoint no oficial de Shazam en Audile).
- **Contenido:** mapa de 12 funciones objetivo → repos → pantalla y clave; revisión de los 9 descartes del catálogo 15; 17 fichas con link textual completo, qué hace, uso en RetroMusic Build/Debug, segunda opción (mínimo y completo), licencia/ToS/privacidad y verificación pendiente; 4 lotes con dependencias (lote 0: traer Radar de lanzamientos y Salida de audio solo lectura desde `build/vibe/dj-features-0cc467`, que hoy no están en `vibe/ui-ux-polish`); arquitectura común (pantalla `pref_repos.xml`, `strings_repos.xml`, `THIRD_PARTY_REPOS.md`, guards de baúl/red/`TagWriter`).
- **Estado:** sólo investigación y planificación. No se copió ni integró código de los repositorios, no se compiló ni se probó en dispositivo. La implementación arranca por el lote 0 y el lote 1 según la regla de features grandes (implementación directa, sin plan previo).
