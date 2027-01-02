# Reglas del proyecto — RetroMusicPlayer + TagFlow

**Fecha de revisión:** 31-dic-2026
**Fuente de verdad:** este archivo + el código real + la instrucción más reciente del usuario.
**Documentación histórica:** las bitácoras, auditorías y documentos de investigación se conservan como referencia punto-en-el-tiempo; no se reescriben. Ver `docs/RECONCILIACION_DOCUMENTAL.md`.

---

## 1. Reglas generales del proyecto

### Regla 1 — Revisar el APK de Automatic Tag Editor antes de cada paso

Antes de diseñar o implementar cualquier función, consultar el APK original como plantilla funcional cuando esté disponible. Si no está localizado, la primera tarea es buscarlo/descompilarlo o documentar por qué no se puede.

### Regla 2 — Siempre existe una alternativa

Para cada función que no se haya logrado al 100%, investigar la mejor herramienta alternativa open source o gratuita antes de rendirse. También aplica a funciones ya funcionando: documentar plan B y plan C, priorizar APIs públicas y bibliotecas mantenidas, y verificar límites, autenticación, licencias y costos.

### Regla 3 — Reconocimiento de audio con IA, no solo huellas

Además de huellas (Chromaprint/AcoustID), investigar y evaluar modelos de IA que reconozcan audio: PANNs, YAMNet, MERT, CLAP, Essentia/EffNet y APIs como ACRCloud, AudD o ShazamIO experimental. La IA debe ser opt-in y respetar privacidad; el reproductor es local.

### Regla 4 — Descompilar e investigar el APK al máximo

Descompilar con apktool, jadx, unzip o androguard cuando esté disponible. Extraer manifesto, recursos, strings, layouts y smali; complementar con investigación web y documentar hallazgos en `docs/APK_NOTES.md` o similar.

### Regla 5 — Inventario vivo de funcionalidades

Mantener `FEATURE_INVENTORY.md` como inventario vivo. Toda idea, función o requisito se registra con ID, nombre, descripción, estado, herramienta principal, alternativas, riesgos y dueño/rama si aplica. Ninguna función se pierde por cambio de rumbo.

### Regla 6 — Diseñar el máximo potencial antes de implementar

Antes de codificar, definir alcance completo: casos de uso, datos, UI, rendimiento, privacidad, exportación, integración y pruebas. Para features grandes o investigación profunda: contexto y preferencias del usuario + investigación en GitHub/web/herramientas + implementación directa, completa y total. **No requiere plan previo ni confirmación previa** (decisión del usuario): se implementa de una vez, completo; solo se consulta ante riesgo irreversible o de seguridad real.

### Regla 7 — Solo añadir; no romper lo existente

No modificar la estética, temas, animaciones ni funciones actuales de RetroMusicPlayer salvo que sea imprescindible para evitar duplicación. Añadir pantallas, menús, servicios y preferencias nuevas; si hay que tocar algo existente, hacerlo de forma mínima, justificada y con prueba de no regresión. Para UI/UX, modificar sólo las funciones y pantallas agregadas; las referencias a Apple Music, iTunes, Spotify o YouTube Music son de patrón, no de copia visual.

### Regla 8 — Privacidad del baúl y estadísticas separadas

- Los archivos del baúl no deben aparecer en otras apps ni en el gestor de archivos del sistema.
- La reproducción desde el baúl no debe filtrar título/artista/portada en notificaciones, lockscreen, MediaSession ni scrobbling externo.
- Estadísticas: vista pública por defecto con `includeVault=false`; vista privada con baúl sólo tras gesto designado.
- Todo evento de reproducción debe llevar flag `in_vault`.
- El baúl nunca aparece en exports públicos, parsers remotos, conectores, estadísticas públicas ni prompts cloud de LLM.
- La presentación externa es genérica salvo opt-in explícito. La mezcla biblioteca/baúl desbloqueada ocurre sólo dentro de la app.

### Regla 9 — Nada se borra sin confirmación

Duplicados y archivos conflictivos van a cuarentena/respaldo, no a borrado directo. Operaciones destructivas requieren confirmación explícita y respaldo previo. Los archivos originales se verifican con SHA-256 antes de cualquier borrado. Respetar el trabajo ya hecho en Music2.

### Regla 10 — Verificar antes de declarar “hecho”

Una función se considera terminada sólo cuando el usuario puede usarla de punta a punta. Compilar no basta: correr tests y, cuando corresponde, CI y validación en dispositivo o servicio real. Para cambios de datos, migración Room probada y reversible; para funciones de red, probar rate limits, timeouts y modo offline. Documentar comandos, exit codes y riesgos.

### Regla 11 — Continuidad sin pausa

Seguir siempre con lo que falte, sin detenerse a preguntar, siguiendo el orden por importancia o complejidad. Las dudas se resuelven con la mejor decisión justificada y se anotan en el inventario/mapa; no bloquean el avance. Consultar sólo ante acción destructiva/irreversible, riesgo de seguridad real o cambio de alcance que no se pueda resolver con criterio técnico.

### Regla 12 — Nada se queda a medias ni como “esqueletos”

Está prohibido dejar repositorio/servicio sin botón o pantalla que lo dispare; modelo o dataset sin descargador; entidad de Room o DataSource sin ruta de UI; TODO/placeholder visible o usable. Si algo pasó de idea/diseño a “código escrito”, hay que llegar a “cableado” en la misma tanda o anotar explícitamente el bloque restante como siguiente tarea obligatoria.

## 2. Reglas técnicas

### Regla 13 — Stack y build

Usar Java 21, Gradle wrapper, XML/ViewBinding, Koin y `Dispatchers.IO` para disco/red/Room. No usar Compose para estos cambios. Build local o CI según entorno: local con JDK 21/Gradle/Android SDK disponible; GitHub Actions cuando falte toolchain. No es una restricción permanente del repo.

### Regla 14 — Flavors

Simplificar código compartido sin romper el aislamiento: `normal` contiene YouTube y `fdroid` no referencia desde `main` clases exclusivas de `normal`.

### Regla 15 — Room

Room usa migraciones reales registradas en `addMigrations(...)` y versión incrementada. Evitar migraciones innecesarias y nunca editar manualmente esquemas generados.

### Regla 16 — Credenciales

Las credenciales nunca se escriben en código fuente, commits ni logs. Usar variables de entorno o Android Keystore con consentimiento del usuario.

## 3. Integración online y medios

### Regla 17 — OAuth y conectores

Usar sólo APIs oficiales, con credenciales del usuario, consentimiento, dry-run y pruebas de scopes/operaciones antes de marcar un conector como completo.

### Regla 18 — Identificación por audio

C1 usa AudD o AcoustID para reconocimiento por audio. No sustituir silenciosamente ese reconocimiento por coincidencias textuales de etiquetas. La búsqueda textual de metadatos, portadas y previews es una ruta separada.

### Regla 19 — Piper/TTS

Piper/sherpa-onnx y los assets están empaquetados. Mantener el TTS del sistema como alternativa y exigir validación en dispositivo antes de declarar voz neuronal terminada. Kokoro no está implementado.

### Regla 20 — YouTube

`normal` usa NewPipe como motor real; `fdroid` no incluye YouTube. yt-dlp/ffmpeg binarios siguen ausentes. Las descargas reales requieren validación externa/dispositivo. No hacer bypass de anti-bot, PoToken, cuotas ni usar cookies no autorizadas.

### Regla 21 — EQ interno

La decisión de no implementar EQ interno queda reabierta. Se puede implementar con las reglas técnicas y de privacidad aplicables; el panel del sistema sigue como alternativa.

### Regla 22 — Convertidores externos

Se permite automatizar TuneMyMusic/Soundiiz u otros convertidores sólo con consentimiento explícito del usuario y sin compartir datos del baúl. Si no hay consentimiento, conservar enlaces manuales.

### Regla 23 — Micrófono vs AudioPlaybackCapture

Elegir según el caso: `AudioPlaybackCapture` con consentimiento cuando corresponda y micrófono para otras escenas. No hay una sustitución universal.

### Regla 24 — Last.fm

No implementar importación de Last.fm.

## 4. Coordinación y entrega

### Regla 25 — Multi-agente

Un dueño por archivo, claims actualizados y commits atómicos. Si un agente está inactivo más de 3 horas, otro puede tomar sus archivos según `AGENTS_CLAIMS.md`.

### Regla 26 — Entrega en Git

Actualizar sólo la rama `vibe/dj-features-0cc467` y el PR #1 existente. Commits lógicos separados, stage explícito de rutas y push. No force-push, rebase remoto ni reescritura de historial.

### Regla 27 — Documentación

No reescribir bitácoras históricas. Marcarlas como referencia punto-en-el-tiempo y corregir los documentos vivos contra usuario actual + código. `docs/RECONCILIACION_DOCUMENTAL.md` centraliza las contradicciones resueltas.

## 5. Documentos relacionados

- `ANALYSIS.md` — análisis técnico del repo RetroMusicPlayer.
- `FEATURE_INVENTORY.md` — inventario vivo de funcionalidades.
- `docs/IMPLEMENTATION_MAP.md` — mapa de implementación.
- `docs/AUDIT_FEATURES.md` — auditoría histórica.
- `docs/DJ_IA_PLAN.md` — plan DJ IA.
- `docs/RECONCILIACION_DOCUMENTAL.md` — contradicciones resueltas y reglas acordadas.
