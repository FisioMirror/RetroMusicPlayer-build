# Pendientes para el 100 % — estado reauditado

- **Rama de trabajo:** `vibe/dj-features-0cc467`.
- **Alcance:** auditoría contra el árbol real de `app/src`, `app/src/normal`, `app/src/fdroid`, tests y Gradle.
- **Verificación local actual:** `compileNormalDebugKotlin` y `compileFdroidDebugKotlin` compilan; `testFdroidDebugUnitTest` pasa con **1.037 pruebas, 0 fallos** y `testNormalDebugUnitTest` con **1.091 pruebas, 0 fallos**. `assembleNormalDebug` genera el APK debug y verifica que incluye las librerías nativas de sherpa-onnx y los assets Piper.
- **Límites:** ADB está disponible pero no hay dispositivos conectados; no se afirma validación en dispositivo ni CI de GitHub. El dispatch manual de Actions sigue rechazado con HTTP 403.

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
- **C5:** WorkManager cada 15 min prepara candidatos sin escribir tags; el usuario revisa en el editor. Se eliminó la ruta antigua que reescribía tags al abrir la cola.
- **C6:** detección y revisión de artista erróneo están cableadas.
- **C3:** la escena ambiente usa micrófono opt-in y attenuation con fade; se agregaron accesos explícitos a **buscar en biblioteca** y **lista de deseos/favoritos**. `SearchFragment` acepta una consulta inicial. La opción A de **AudioPlaybackCapture** también está implementada con consentimiento `MediaProjection`, captura de `USAGE_MEDIA`, callback de revocación y modos mutuamente excluyentes; requiere validación en dispositivo.

### DJ IA

- **DJ-A1/A2:** marcadores de silencio y reanálisis por `analyzer_version` están cableados.
- **DJ-PACK:** Range/206/416, `.part`, rollback atómico y Wi-Fi-only por defecto.
- **DJ-V-B:** sherpa-onnx 2.0.4 y el modelo Piper `es_ES-davefx-medium` están empaquetados; `PiperTtsManager` copia solo los assets necesarios, inicializa `OfflineTts` en segundo plano, reproduce PCM y mantiene `AndroidTtsEngine` como fallback. La síntesis real requiere validación en dispositivo.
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
- **G5:** ecualizador interno permanece descartado por decisión del usuario.
- **N6/N7:** normalización, sleep timer, velocidad y tono están cableados; validación de oído/dispositivo sigue pendiente.
- **Accesibilidad:** se agregaron descripciones en notification v31 y controles sueltos, targets de 48 dp en notificaciones y `MotionPreferences` central para reducir movimiento. `AudioFader` ya no divide por una escala cero y completa el fundido inmediatamente cuando el sistema lo requiere.
- **Room:** versión 32, migraciones reales 23→32 y exportación del esquema v32 mediante KSP (`app/schemas/.../32.json`). Se añadieron los JSON históricos reales 27–31 y `RoomSchemaHistoryTest` compara cada migración con el esquema siguiente; las pruebas pasan. Los esquemas 23–26 no existen en el historial del repo y no se fabricaron.

### Online y YouTube

- **N16 Spotify:** Authorization Code + PKCE está implementado con estado aleatorio, redirect `retromusic://oauth/callback`, tokens cifrados en Android Keystore, renewal y perfil `/v1/me`. No hay client secret en la app. Falta que el usuario registre la app y configure `RETRO_SPOTIFY_CLIENT_ID`; Deezer/Tidal/YouTube Music siguen pendientes.
- **YouTube POC:** se corrigió el cierre de respuestas de NewPipe y se endureció la validación de URLs de yt-dlp; no se implementaron bypass de PoToken/anti-bot ni cookies no autorizadas. La extracción real sigue requiriendo validación externa.

---

## 2. Pendientes locales que todavía no se pueden dar por terminados

- **C3 — AudioPlaybackCapture:** el código y el consentimiento están implementados; falta probar en dispositivo la captura real de `USAGE_MEDIA`, la revocación de `MediaProjection` y la interacción con micrófono. No se sustituye el playback por micrófono.
- **Accesibilidad integral:** la auditoría estática actual encuentra 260 imágenes sin `contentDescription` faltantes, 109 `ImageButton` completos, 11 decorativas excluidas y 0 targets clickeables pequeños positivos. Falta auditoría visual y de movimiento en dispositivo; no se afirma accesibilidad integral verificada.
- **DJ-LLM / modelos:** el pack 1.5B predeterminado y el alternativo 0.5B tienen tamaño/SHA-256 verificados; falta ejecutar inferencia nativa con un GGUF real en dispositivo.
- **T10:** validación en dispositivo de todo lo marcado ✅/📱, incluidos SAF, MP4/WAV, Auto/Asistente, widgets, TTS neuronal y reproducción real.

---

## 3. Bloqueados externamente

- **N16:** el flujo Spotify ya está implementado, pero requiere que el usuario registre la app en Spotify Developer Dashboard y configure `RETRO_SPOTIFY_CLIENT_ID` con el redirect `retromusic://oauth/callback`. Deezer/Tidal/YouTube Music aún requieren sus propios registros y flujos.
- **DJ-V-A/N9 neuronal:** stingers, Kokoro y Chromaprint siguen bloqueados por binarios/modelos externos. Piper + sherpa-onnx ya están empaquetados; su única validación restante es en dispositivo.
- **YouTube N2/N4/Y1:** faltan binarios/entorno JS/PoToken y pruebas reales; el POC compila, pero no se afirma descarga funcional.
- **D6 Last.fm:** la lectura Pro está bloqueada externamente; ListenBrainz deduplicación ya está resuelta.
- **CI:** `.github/workflows/build-apk.yml` sólo se dispara manualmente o en `dev`; el dispatch para esta rama fue rechazado con `HTTP 403: Resource not accessible by integration`. No se eludió esa restricción.

---

## 4. Próxima verificación recomendada

1. Ejecutar CI cuando el usuario habilite el workflow desde la interfaz de GitHub y revisar los logs de `normal` y `fdroid`; no se eludió el 403 del dispatch.
2. Con un dispositivo conectado, validar C3 con consentimiento real, SAF, formatos MP4/WAV, Auto/widgets, TTS neuronal y reproducción.
3. Completar la auditoría visual de accesibilidad y de movimiento; la auditoría XML estática ya está hecha.
4. Registrar la app Spotify, configurar `RETRO_SPOTIFY_CLIENT_ID` como variable de Actions o variable de entorno local y probar el OAuth con PKCE.
