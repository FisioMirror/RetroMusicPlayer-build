# Texto a playlist y transferencia entre servicios

**Estado:** base offline y UI local de revisión implementadas en código; sincronización con cuentas y escritura remota pendientes. Las condiciones de planes, cuotas y APIs de los servicios externos deben verificarse en su documentación vigente. Build, tests en CI y validación en dispositivo siguen pendientes.

## Herramientas de referencia

- **TuneMyMusic:** migra playlists entre servicios, acepta texto, archivos o enlaces y ofrece opciones para uso programático. No está integrado en la app; sus límites del plan gratuito deben consultarse antes de evaluar un connector.
- **Soundiiz:** transferencia de playlists, favoritos y sincronización entre plataformas. No está integrado; los límites por lista del plan gratuito deben verificarse.
- **YouTube Data API v3:** vía oficial para leer y modificar playlists con OAuth 2.0. `playlists.insert` y `playlistItems.insert` requieren consentimiento del usuario para escribir en su cuenta. No hay credenciales ni connector implementado.
- **yt-dlp / extractores similares:** `--flat-playlist` y `--skip-download` pueden servir para investigar metadatos sin bajar audio. No se integró yt-dlp, no se agregaron binarios y no se realizó trabajo sobre el POC de YouTube.

## Base offline agregada

`service/staging/PlaylistDraft.kt` define un formato común inmutable:

- `PlaylistDraft`: nombre, origen, pistas y errores de parseo.
- `PlaylistDraftTrack`: posición, título, artista, álbum, duración, proveedor/ID, match local, score y estado.
- Estados: `PENDING`, `MATCHED`, `NEEDS_REVIEW`, `UNMATCHED` y `EXCLUDED`.
- `editTrack`, `removeTrack`, `addTrack` y `diff`: permiten construir una revisión editable sin modificar la biblioteca.

`PlaylistDraftParser` acepta:

- Listas numeradas o con viñetas y líneas `artista - título`.
- Títulos solos, conservando artista vacío para revisión.
- CSV con encabezado (`artist`, `title`, `album`, `duration`) y campos entre comillas; el CSV separado por comas requiere encabezado. También se admiten tabulados o punto y coma sin encabezado.
- JSON como arreglo o objeto con `tracks`, incluyendo `provider` y `providerId`.
- Duraciones en segundos o `mm:ss`/`hh:mm:ss`.

Los errores se informan por línea o elemento, sin copiar el contenido pegado en el mensaje. Al editar una pista se reinicia su match y se invalidan su score, ID local y proveedor anterior.

`service/djia/PlaylistDraftMatcher.kt` compara contra candidatos locales con artista, título y duración. Devuelve `MATCHED` sobre el umbral, `NEEDS_REVIEW` si hay candidatos dudosos y `UNMATCHED` si no hay candidatos. Preserva coincidencias confirmadas con ID y filas excluidas salvo recálculo forzado.

## UI local de revisión implementada

`activities/PlaylistDraftImportActivity.kt` se abre desde el diálogo «Import playlist». Permite pegar texto/CSV/JSON, analizar, cargar candidatos en `Dispatchers.IO`, editar/eliminar/agregar filas, excluir, elegir manualmente una canción de la biblioteca, consultar el diff y confirmar antes de crear o actualizar una playlist local. `PlaylistDraftLibraryAdapter` excluye `VaultSong` y IDs sintéticos, incluso si se pierde el tipo parcelable; se agregaron tests para duraciones y exclusión. Las filas pendientes, dudosas o excluidas no se insertan.

## Próximos pasos separados por riesgo

1. **UI de revisión:** implementada localmente; falta compilarla, ejecutarla y validarla en dispositivo.
2. **Adaptador de biblioteca:** implementado y excluye contenido privado; falta validación en CI/dispositivo.
3. **Connector oficial:** elegir proveedor, revisar scopes y límites, implementar OAuth y confirmar explícitamente cada escritura. Guardar progreso parcial para no repetir inserciones.
4. **Lotes y cuota:** bloques, backoff, reintentos y orden de posición, sin perder el reporte de pistas sin match.
5. **Manifiesto y staging:** separar IDs, orden, hash y metadatos de los archivos. Validar cualquier asset antes de entrar a Room; no mezclar esta base con descargas.
6. **Puente con tags:** después de una importación confirmada, reutilizar limpieza, portadas, letras, huella/duplicados y las reglas de privacidad del editor.

## Verificación

Se agregaron tests JVM puros para parser, diff, matcher, exclusión y coincidencia manual. No se ejecutaron localmente porque el sandbox no tiene Java, Kotlin/Gradle ni Android SDK; build, tests de la UI y tests en CI quedan pendientes.
