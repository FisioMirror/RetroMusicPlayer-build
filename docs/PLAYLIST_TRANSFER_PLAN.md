# Plan de transferencia de playlists y descarga por lote

## Alcance

Esta función separa dos operaciones que suelen confundirse:

1. **Transferencia de metadatos:** leer una lista, normalizarla, resolver coincidencias y crear o actualizar una playlist en un servicio.
2. **Descarga de audio:** resolver videos de YouTube y ponerlos en la cola del POC de descarga.

La primera operación puede apoyarse en APIs oficiales con OAuth. La segunda es independiente y está sujeta a la disponibilidad de streams, los términos de YouTube y las restricciones del POC. No se automatizan las webs de convertidores, no se guardan cookies y no se eluden controles anti-bot, PoToken o cuotas.

## Plan A — APIs oficiales y resolución local

### Flujo

1. El usuario pega texto `Artista - Canción`, CSV o JSON, o elige una playlist desde un proveedor oficial conectado.
2. `PlaylistDraftParser` normaliza las entradas y conserva errores por línea.
3. `PlaylistTransferPlanner` clasifica cada pista como `MATCHED`, `NEEDS_REVIEW` o `UNMATCHED`.
4. La pantalla muestra una simulación antes de cualquier escritura remota.
5. El usuario revisa coincidencias dudosas, excluye pistas y confirma el destino.
6. Un conector oficial crea o actualiza la playlist y devuelve los IDs de destino.
7. El mapeo local se guarda sin tokens para calcular diffs posteriores.
8. Opcionalmente, el manifiesto se envía al POC de YouTube para resolver videos y encolar descargas.

### Proveedores y condiciones

- **Spotify:** la [API de crear playlists](https://developer.spotify.com/documentation/web-api/reference/create-playlist) y los [scopes](https://developer.spotify.com/documentation/web-api/concepts/scopes) requieren autorización según la operación. Premium no es un requisito universal para leer o crear playlists, pero el endpoint, los scopes, el modo de la app y las cuotas deben verificarse. El redirect actual debe registrarse exactamente como `retromusic://oauth/callback`.
- **YouTube:** [playlistItems.list](https://developers.google.com/youtube/v3/docs/playlistItems/list) puede leer items públicos sin OAuth y los privados con autorización; [playlistItems.insert](https://developers.google.com/youtube/v3/docs/playlistItems/insert) exige OAuth para agregar videos. Estas APIs no descargan audio.
- **Deezer:** el catálogo público y los previews no equivalen a descarga de audio completo. Lectura/escritura de playlists requiere verificar la API y los permisos de OAuth disponibles.
- **TIDAL:** cualquier conector queda condicionado a la documentación oficial y a los scopes disponibles; no se da por habilitada la descarga de audio.
- **Texto/CSV/JSON:** es el camino local inicial y no necesita credenciales.

### Estado de implementación actual

- Parser, planner, revisión local y guardado de playlist local: implementados y conservados.
- Plan B: botones explícitos hacia Tune My Music y Soundiiz, campo de enlace convertido y transferencia segura al POC de YouTube; no automatizan las webs externas.
- POC de YouTube: resolución de playlists con paginación, selección múltiple y cola por lotes. El manifiesto acepta URLs, IDs y líneas `Artista - Canción`; las búsquedas de texto se revisan antes de encolar y están limitadas a 50 por lote.
- Post-procesado: metadatos, letras y portada se aplican best-effort; la portada se incrusta y la miniatura de YouTube sirve como fallback.
- Plan A implementado en código y cableado en la UI (menú detalle de playlist, `PlaylistDetailsFragment`, `SpotifySyncUi` y `PlaylistConnectorUi`):
  - Spotify: `SpotifyPlaylistProtocol` (match 0.72, `planCreate`/`planUpdate`, `chunkUris` 100), `SpotifyWebApi` (`SpotifyHttpTransport` inyectable, `/v1/me/playlists` y `/items`, `items.total` con fallback `tracks.total`, 401/403/429/5xx, backoff, cancelación), `SpotifyPlaylistSyncService` (buildPlan lectura + execute dry-run), `SpotifyOAuthProtocol.DEFAULT_SCOPE` ampliado a read/write de playlists.
  - YouTube Music vía YouTube Data API v3 + Google OAuth PKCE: `YouTubeDataClient`, `GoogleOAuthService`, `ConnectorTokenStore` (Keystore AES/GCM), `ConnectorOAuthRouter`.
  - Deezer: `DeezerApiClient` (errores de negocio con HTTP 200 vía `checked`), OAuth implícito oficial móvil (`response_type=token`, token en fragmento).
  - TIDAL API v2: `TidalApiClient` (OAS oficial, JSON:API, `accessType UNLISTED/PUBLIC`, lotes 50), `TidalOAuthService` PKCE.
  - `ConnectorSyncService` (buildPlan solo lectura + execute dry-run/real, cancelación cooperativa, reintentos 408/429/5xx), `PlaylistTransferProtocol` (matching 0.72, chunks Deezer/TIDAL 50, YouTube max 5), `TransferHttpClient`, clientes, token store y OAuth.
- Estado: todo el código compila a nivel de fuentes; los conectores están **bloqueados externamente** porque requieren credenciales/registro que el usuario debe configurar (`RETRO_SPOTIFY_CLIENT_ID`, `RETRO_GOOGLE_CLIENT_ID`, `RETRO_DEEZER_APP_ID`, `RETRO_TIDAL_CLIENT_ID`) y no se activan sin ellas. No se implementa descarga de audio desde ningún servicio.
- Descarga de audio desde otros servicios: no se implementa; sólo se transfieren referencias cuando el proveedor lo permita.

## Plan B — herramientas externas manuales

La pantalla de transferencia incluye enlaces externos explícitos a:

- [Tune My Music](https://www.tunemymusic.com/).
- [Soundiiz](https://soundiiz.com/).

El flujo manual es:

1. El usuario abre una herramienta externa desde la app y realiza la transferencia allí.
2. Si el destino es YouTube o YouTube Music, copia el enlace de la playlist creada.
3. Vuelve a la guía de transferencia y pega ese enlace en el campo Plan B.
4. El botón «Cargar en el descargador POC» transfiere el texto sin compartir metadatos del baúl. El POC precarga el enlace para revisión; una playlist YouTube válida se resuelve y el texto libre no inicia búsquedas automáticas.
5. La app resuelve los videos de la playlist, muestra el lote para revisión y lo encola con calidad elegida.

Los enlaces se abren con consentimiento del usuario y no comparten tokens, rutas del baúl ni metadatos privados. Las herramientas externas no se automatizan desde la app.

## Interfaz y experiencia

- Tarjeta **Plan A** con entrada local, proveedor, simulación y revisión.
- Tarjeta **Plan B** con los dos enlaces y una explicación corta del flujo manual.
- Lista de tracks con estado, score, edición, exclusión y reintento.
- Resumen de origen/destino y contador de pendientes antes de confirmar.
- Botón para abrir el POC de YouTube con el enlace o manifiesto cargado.
- Estados de error, offline, falta de configuración y resultado parcial.
- Componentes Material 3 y temas existentes; sin Compose ni cambios de estética base.

## Privacidad y seguridad

- El baúl queda excluido de parsers remotos, exports, conectores y manifests.
- Los tokens permanecen en Android Keystore; nunca se escriben en logs, JSON de exportación o manifests.
- Toda escritura remota requiere confirmación explícita y dry-run.
- Las descargas respetan opt-in, red, rate limits y controles externos.
- No se implementan bypass, cookies no autorizadas ni automatización de sitios terceros.

## Etapas de entrega

1. Diseño e inventario.
2. Parser/manifiesto y pruebas puras.
3. Plan B y entrada por lotes al POC.
4. Spotify read/write con scopes y dry-run, si la configuración está disponible.
5. UI Material de transferencias, recomendaciones, YouTube y estadísticas.
6. Mejoras de DJ, identificación, duplicados, baúl, letras, tags, tareas y privacidad.
7. Features avanzadas como investigación o conectores condicionados, nunca marcados como terminados sin validación.
8. Tests, build de ambas variantes, lint y entrega en la PR existente.

## Verificación local de esta tanda

- `testNormalDebugUnitTest` (código `b539504`): 1.160 pruebas, 0 fallos, 0 errores, 0 skipped.
- `testFdroidDebugUnitTest` (código `b539504`): 1.088 pruebas, 0 fallos, 0 errores, 0 skipped.
- `assembleNormalDebug` y `assembleFdroidDebug`: `BUILD SUCCESSFUL`.
- `lintNormalDebug` y `lintFdroidDebug`: `BUILD SUCCESSFUL`, 0 errores; conservan 2.614 y 2.509 warnings, respectivamente.
- Falta validación en dispositivo y CI; no hay ADB conectado ni un dispatch de Actions disponible en esta sesión.

## Referencias

- [Spotify: crear playlist](https://developer.spotify.com/documentation/web-api/reference/create-playlist)
- [Spotify: scopes](https://developer.spotify.com/documentation/web-api/concepts/scopes)
- [YouTube: playlistItems.list](https://developers.google.com/youtube/v3/docs/playlistItems/list)
- [YouTube: playlistItems.insert](https://developers.google.com/youtube/v3/docs/playlistItems/insert)
- [Tune My Music](https://www.tunemymusic.com/)
- [Soundiiz](https://soundiiz.com/)
