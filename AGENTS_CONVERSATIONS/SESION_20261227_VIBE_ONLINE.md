# SESIÓN DE TRABAJO — Vibe Agent — online e identificación

**Fecha:** 27-dic-2026 22:37 UTC
**Agente:** Vibe Agent
**Rama:** `vibe/dj-features-0cc467`
**PR:** #1 — `copilot-integracion`
**Commits relacionados:** `40bcec5`

## Resumen

Se avanzó en las funciones online solicitadas sin dar por terminadas las integraciones que requieren cuentas o OAuth:

- `RecommendationsActivity` permite usar la canción actual como semilla, buscar candidatos Deezer/iTunes, ordenarlos por artista/título/duración y reproducir previews de 30 segundos.
- `OnlineMusicPlanner` agrega el scoring de recomendaciones y el planificador de transferencia de playlists con estados `MATCHED`, `NEEDS_REVIEW` y `UNMATCHED`.
- `CoverArtService` conserva `providerId` para iTunes y Deezer.
- `IdentifyRepository` agrega fallback textual Deezer/iTunes cuando AcoustID no tiene clave, falla, está limitado o no devuelve candidatos. La coincidencia muestra su origen y requiere revisión antes de escribir.
- Se eliminó el bloqueo de AcoustID de los escaneos y se separó «Claves de AcoustID» en el menú del editor.
- Los archivos del baúl se bloquean antes de identificación o fallback de red.
- Se agregaron `N15`, `N16` y `N17` al inventario y la investigación `docs/research/11-online-y-transferencia.md`.

## Verificación realizada

- `git diff --check` y `git diff --cached --check`: sin errores.
- Parseo XML de los 579 archivos de `app/src/main/res`: correcto.
- Delimitadores de los archivos Kotlin modificados/nuevos: correctos.
- No había Java, Kotlin compiler, Gradle ni Android SDK en el sandbox; no se ejecutó build ni suite JUnit.
- No se reintentó el dispatch de Actions porque el intento anterior fue rechazado con `HTTP 403: Resource not accessible by integration`.

## Puntos abiertos

- Compilación, tests y validación en dispositivo pendientes de CI.
- La reproducción online actual son previews; no streaming completo.
- La transferencia de playlists es solo un planificador revisable; no crea playlists en cuentas.
- Spotify/Deezer/YouTube Music/Tidal requieren selección de proveedor, documentación oficial, OAuth y autorización explícita.
- No se modificó el POC de YouTube ni se agregaron descargas.

## Ampliación N18 — texto a playlist offline

**Commit:** `ab570cf`

- Se agregaron `PlaylistDraft`, `PlaylistDraftTrack`, estados de revisión y diff editable.
- `PlaylistDraftParser` acepta listas de texto, CSV con encabezado y JSON con `tracks`.
- `PlaylistDraftMatcher` compara contra candidatos locales y distingue coincidencia, revisión y falta de match.
- Se agregaron tests puros para parser, diff y matcher, más `docs/research/12-texto-a-playlist.md` y la entrada `N18`.
- Verificación estática: diff checks, delimitadores Kotlin y parseo de 579 XML correctos.
- Pendientes: UI de revisión, adaptador de biblioteca, build/tests en CI y OAuth para escritura remota. No se integraron TuneMyMusic, Soundiiz, YouTube Data API ni yt-dlp.

## Estabilidad online y privacidad de superficies

**Commit:** `59ec84b`

- Si la búsqueda online falla o no hay previews, `RecommendationsActivity` vuelve a las recomendaciones locales con aviso.
- Se centralizó `VaultPresentationPolicy`: metadatos reales de `VaultSong` requieren el opt-in explícito de Pano/MediaSession.
- `MusicService` usa esa política y completa el callback al limpiar metadata vacía.
- `AutoMusicProvider` publica título genérico y sin artwork para el baúl en Android Auto cuando no hay permiso.
- Se agregaron tests puros de la política y `docs/research/13-privacidad-superficies.md`.
- Verificación estática: diff checks, delimitadores Kotlin y 579 XML correctos; build/tests siguen pendientes.
- Pendientes: lockscreen, Drive Mode, widgets, caché/compartición, tests de fuga en dispositivo y UI de N18.

## Iteración masiva — AudD, privacidad y N18

- Se reemplazó la ruta predeterminada de AcoustID por `AuddService`: token y consentimiento explícitos, multipart con nombre genérico, límite de 10 MB, sin reintentos automáticos de subida y fallback textual. AcoustID queda solo como proveedor legado seleccionado manualmente.
- Se actualizó la configuración del editor, los gates de identificación y los textos; se agregaron `AuddResponseMapper` y tests de respuestas.
- Se aplicó `Song.isVaultContent()` y `Song.forExternalPresentation()` a lockscreen, Drive Mode, widgets, recents, MediaService, Android Auto, notificaciones y broadcasts. La compartición del baúl se bloquea y `PersistentStorage` no persiste metadatos reales sin permiso.
- Se implementó `PlaylistDraftImportActivity` con UI offline para texto/CSV/JSON, edición, eliminación, agregado, exclusión, selector manual, diff y guardado local confirmado; se agregó `PlaylistDraftLibraryAdapter` que excluye el baúl.
- Se actualizaron `FEATURE_INVENTORY.md`, `docs/IMPLEMENTATION_MAP.md`, investigación 02/12/13, `AGENTS_COORD.md` y esta conversación.
- Verificación local: 583 XML válidos, `git diff --check` y chequeo léxico de delimitadores Kotlin en 38 archivos. No había Java/Kotlin/Gradle/Android SDK; build, JUnit y validación en dispositivo siguen pendientes. No se reintentó el dispatch de Actions rechazado con 403.
- Pendientes explícitos: prueba real de AudD con token, caché/logs de privacidad, tests de fuga en dispositivo, CI y connectors OAuth para servicios externos. N12 y N18 no se marcan completamente verificados.

## Iteración de contexto DJ y endurecimiento de privacidad

- Se agregó `DjAssistantContextStore` en memoria con superficie, pista genérica, mood, pendientes y autorización de subida; `DjAssistantPolicy` aplica confirmación/bloqueo para baúl, escritura y identificación. Main, editor, identificación, baúl y sesiones DJ actualizan o reinician ese estado al entrar y salir.
- `MusicService` actualiza la pista actual del contexto y Main/player actualizan la superficie al cambiar de destino; cambiar entre reproducción, estadísticas y otras pantallas conserva el contexto sin depender de la sesión DJ. `MetadataRepository` agrega overloads por `Song` que bloquean el baúl antes de caché/red y Smart Mixes ya los usa.
- Se excluyeron contenido del baúl de historial, play count, cursores de más reproducidas, salud de biblioteca, Smart Mixes y candidatos de playlists. La detección usa tipo de `VaultSong` o ID sintético, no sólo el path.
- Se bloquearon letras locales/remotas del baúl en `LyricsFragment`, `CoverLyricsFragment` y `PlayerAlbumCoverFragment`, con guards centrales en `LyricUtil` y `LyricsOrchestrator`. `RetroGlideExtension` no recibe `song.data` del baúl y los menús/ficha técnica evitan exportar metadatos o rutas. Los editores rechazan identificación, IA, metadatos, letras, audio y portadas online si reciben ID/path del baúl.
- Se agregaron tests para política del asistente, exclusión de baúl en el adaptador de playlists, letras y orquestador de letras. La verificación local fue: 582 XML válidos, `git diff --check`, `git diff --cached --check` y delimitadores léxicos de 25 archivos Kotlin correctos.
- No había Java, Kotlin compiler, Gradle ni Android SDK; build, JUnit, CI y validación en dispositivo siguen pendientes. No se reintentó el dispatch de Actions rechazado con `HTTP 403: Resource not accessible by integration`.
- N12 permanece parcial hasta auditoría de cachés/logs de terceros y pruebas de fuga en dispositivo. N15/N16 y los connectors remotos de N18 siguen bloqueados por proveedor, documentación oficial, OAuth y autorización explícita; no se escribió en cuentas ni se tocó el POC de YouTube.
