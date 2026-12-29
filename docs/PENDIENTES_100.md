# Pendientes para el 100 % — estado reauditado

- **Rama de trabajo:** `vibe/dj-features-0cc467`.
- **Alcance:** auditoría contra el árbol real de `app/src`, `app/src/normal`, `app/src/fdroid`, tests y Gradle.
- **Verificación local:** `compileNormalDebugKotlin` y `compileFdroidDebugKotlin` compilan; `testFdroidDebugUnitTest` pasa con **1.025 pruebas, 0 fallos** y `testNormalDebugUnitTest` con **1.078 pruebas, 0 fallos**.
- **Límites:** no se afirma validación en dispositivo, APK de producción ni CI de GitHub. El dispatch manual de Actions sigue rechazado con HTTP 403.

Leyenda: ✅ implementado y cableado · 🟡 parcial · ❌ ausente · 🔒 bloqueado externamente · 📱 requiere validación en dispositivo · ⛔ descartado por decisión.

> Esta versión sustituye la foto antigua de `docs/PENDIENTES_100.md`. Las filas históricas que decían que la rama no compilaba están desactualizadas: los bloqueantes de `TaskCenter`, scene, AAC y TTS fueron corregidos y la compilación actual pasa.

---

## 1. Resuelto en código en esta rama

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
- **A4 editor:** batch, ReplayGain, copyright, campos adicionales, SAF y snapshots están implementados. **Decisión adoptada:** se mantiene `jaudiotagger` y el flujo copy-back actual; no se migra a un fork novo en este lote. La decisión y sus condiciones de reevaluación están en `docs/PLAN_BC_FUNCIONES_DIFICILES.md`.
- **A5:** resolución mínima de CAA configurable.
- **A6:** logos y fondos de artista se muestran en la ficha, incluidos layouts landscape.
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
- **C5:** WorkManager cada 15 min prepara candidatos sin escribir tags; el usuario revisa en el editor. Se eliminó la ruta antigua que reescribía tags al abrir la cola.
- **C6:** detección y revisión de artista erróneo están cableadas.
- **C3:** la escena ambiente usa micrófono opt-in y attenuation con fade; se agregaron accesos explícitos a **buscar en biblioteca** y **lista de deseos/favoritos**. `SearchFragment` acepta una consulta inicial.

### DJ IA

- **DJ-A1/A2:** marcadores de silencio y reanálisis por `analyzer_version` están cableados.
- **DJ-PACK:** Range/206/416, `.part`, rollback atómico y Wi-Fi-only por defecto.
- **DJ-LLM:** `LlmDjAdapter` delega en `LlmEngine`; el motor nativo tiene serialización, cancelación cooperativa y gates de batería/temperatura/modo ahorro.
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
- **G5:** ecualizador interno permanece descartado por decisión del usuario.
- **N6/N7:** normalización, sleep timer, velocidad y tono están cableados; validación de oído/dispositivo sigue pendiente.
- **Accesibilidad:** se agregaron descripciones en notification v31 y controles sueltos, targets de 48 dp en notificaciones y `MotionPreferences` central para reducir movimiento. `AudioFader` ya no divide por una escala cero y completa el fundido inmediatamente cuando el sistema lo requiere.
- **Room:** versión 32, migraciones reales 23→32 y exportación del esquema v32 mediante KSP (`app/schemas/.../32.json`). Las pruebas de migración y validación de esquema real pasan.

---

## 2. Pendientes locales que todavía no se pueden dar por terminados

- **C3 — AudioPlaybackCapture:** no está implementado. La función actual captura micrófono, no el playback de otras apps. Incorporarlo requiere un flujo separado con consentimiento `MediaProjection`, configuración de captura y validación en dispositivo; no se sustituye silenciosamente por el micrófono. Las acciones de biblioteca/favoritos sí están resueltas.
- **Accesibilidad integral:** la corrección focalizada está hecha, pero falta una auditoría visual completa de todos los layouts, targets de 48 dp en el resto de controles y revisión de movimiento en cada animación. No se afirma que el 100 % de accesibilidad esté verificado.
- **Graduación unificada de confianza:** tags, letras y mood ya comparten el score multi-señal; las portadas y la atribución todavía no tienen metadatos comparables para aplicar la misma graduación. Las fuentes de portada muestran calidad de fuente, no una confianza de coincidencia equivalente.
- **Room histórico:** el esquema actual v32 se exporta y las migraciones reales pasan; falta una suite automática con todos los JSON históricos para validar cada versión individualmente.
- **DJ-LLM / modelos:** el código del motor nativo existe, pero falta validar con un GGUF real y en dispositivo.
- **T10:** validación en dispositivo de todo lo marcado ✅/📱, incluidos SAF, MP4/WAV, Auto/Asistente, widgets, TTS y reproducción real.

---

## 3. Bloqueados externamente

- **N16:** OAuth de Spotify/Deezer/Tidal/YouTube Music requiere registrar la app y un flujo de autorización del usuario.
- **DJ-V-A/DJ-V-B/N9 neuronal:** faltan binarios/Android AAR de Piper, Kokoro, Chromaprint y sherpa-onnx con datos. Los assets Piper presentes no equivalen al motor.
- **YouTube N2/N4/Y1:** faltan binarios/entorno JS/PoToken y pruebas reales; el POC compila, pero no se afirma descarga funcional.
- **D6 Last.fm:** la lectura Pro está bloqueada externamente; ListenBrainz deduplicación ya está resuelta.
- **CI:** `.github/workflows/build-apk.yml` sólo se dispara manualmente o en `dev`; el dispatch para esta rama fue rechazado con `HTTP 403: Resource not accessible by integration`. No se eludió esa restricción.

---

## 4. Próxima verificación recomendada

1. Ejecutar CI cuando el usuario habilite el workflow y revisar los logs de `normal` y `fdroid`.
2. Validar en dispositivo C3 con consentimiento real, SAF, formatos MP4/WAV, Auto/widgets y TTS.
3. Completar la auditoría visual de accesibilidad y la graduación común de confianza.
4. Si se decide avanzar con `AudioPlaybackCapture`, implementar primero el consentimiento `MediaProjection` y una prueba en dispositivo; mantener el micrófono como opción independiente.
