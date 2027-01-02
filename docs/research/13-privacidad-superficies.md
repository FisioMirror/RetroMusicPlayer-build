# Privacidad del baúl en superficies externas

**Estado:** correcciones de código aplicadas en varias superficies; N12 sigue parcial hasta caché/logs y validación en dispositivo.

## Política aplicada

`VaultPresentationPolicy` centraliza la regla ya documentada por las preferencias: una canción pública puede exponer metadatos; una `VaultSong` sólo expone metadatos reales cuando el usuario habilitó explícitamente `vaultPanoScrobbleOptIn`. Sin ese permiso, la superficie debe usar texto genérico y no cargar artwork real.

Este permiso no se confunde con los modos visuales `DISCREET`, `BALANCED` y `COMPLETE` de la notificación. El opt-in de Pano también advierte que otras apps con acceso a MediaSession pueden ver los metadatos.

## Correcciones realizadas

- `MusicService.updateMediaSessionMetaData` usa la política central y ejecuta `onCompletion` también al limpiar metadata de una canción vacía.
- `AutoMusicProvider` ya no publica título, artista ni icono real de `VaultSong` en la cola de Android Auto cuando no hay permiso. Las entradas reproducibles usan la misma política.
- Se agregaron tests puros para la matriz de permiso.
- `Song.isVaultContent()` detecta tanto `VaultSong` como IDs sintéticos, incluso si el tipo se pierde al parcelar.
- `Song.forExternalPresentation()` produce una copia genérica sin ruta, albumId real ni metadatos para lockscreen, Drive Mode y los seis widgets.
- `PersistentStorage` guarda una entrada genérica no reproducible para el baúl sin permiso; `ShareInstagramStory`, los diálogos y los menús de compartir bloquean `VaultSong`.
- MediaService, Android Auto, notificaciones y broadcasts públicos también usan la detección por tipo o ID sintético.
- Se agregaron tests Robolectric para presentación de `VaultSong`, IDs sintéticos y canciones públicas.
- `LyricsFragment`, `CoverLyricsFragment` y `PlayerAlbumCoverFragment` bloquean letras del baúl; `LyricUtil` y `LyricsOrchestrator` agregan guards centrales para no leer archivos ni enviar metadatos a proveedores remotos.
- `RetroGlideExtension.getSongModel()` devuelve el artwork genérico para `VaultSong`/IDs sintéticos en lugar de recibir `song.data`.
- Los menús de una y varias canciones bloquean editor, playlist, borrado, renombrado y otras acciones de exportación cuando incluyen el baúl; `SongDetailDialog` muestra sólo presentación genérica. `AbsTagEditorActivity` y `SongTagEditorActivity` rechazan identificación, IA, metadatos, letras, audio y portadas online cuando el editor recibe un ID/path del baúl.
- `MusicService`, `SongPlayCountHelper`, `TopPlayedRepository` y `LibraryHealthAnalyzer` excluyen contenido privado de historial, play count, cursores y análisis; los logs de salud ya no incluyen título ni mensaje de excepción.
- `DjAssistantContextStore` mantiene sólo datos genéricos para pistas del baúl y reinicia superficie, pista y autorización al cerrar pantallas; `VaultPickerFragment` pierde el estado desbloqueado al salir. `MusicService` actualiza la pista actual y `MetadataRepository` ofrece overloads por `Song` que devuelven `null` para el baúl antes de caché o red.
- La importación asistida del baúl no hace llamadas de red ni exporta metadatos: calcula hashes localmente, conserva los originales y exige confirmación antes de copiar a baúl o biblioteca. La detección de duplicados de MediaStore sólo compara contenido local y no publica información del baúl.
- `DuplicateScanRepository` excluye `VaultSong`/IDs sintéticos del escaneo, clusters y reconstrucción de grupos; descarta la caché de huellas si contiene rutas canónicas del baúl, incluso con blobs eliminados. `VaultCryptoStore.isVaultPath` permite detectar esas rutas sin exigir que el archivo exista.
- Los editors individual y por lotes bloquean rutas del baúl antes de leer tags o resolver URIs; `TagWriter` y `SAFUtil` ya no escriben rutas, URIs, mensajes de excepción ni trazas sensibles en logs/toasts.
- `PendingTagQueueRepository` rechaza entradas del baúl al encolar y purga las entradas persistidas con rutas canónicas al cargar; `RecommendationsActivity`, `AudioIdentifyActivity`, `TagAutomationActivity`, `ArtistMismatchScanRepository` e `IdentifyRepository` aplican filtros canónicos equivalentes.
- `backup_rules.xml` y `data_extraction_rules.xml` excluyen bases de playlists/reproducción/historial/contadores, cola de etiquetas, huellas/duplicados, undo, actividad y cachés de metadatos/voz DJ.
- `PreferenceUtil.networkMetadataEnabled` y los guards de `CoverArtService`/`MetadataRepository` impiden nuevas solicitudes online de metadatos/portadas/identificación/previews/letras cuando el usuario desactiva la preferencia, conservando sólo caché local.
- N14 agrega `NetworkPolicy`, `NetworkPolicyInterceptor` y `OkHttpClient.Builder.withNetworkPolicy()` para aplicar el mismo corte a los clientes HTTP de la app fuera del POC de YouTube, incluidos scrobbling, IA, modelos, letras, portadas y Glide. `LrcUtils` bloquea `HttpURLConnection`; la política falla cerrado si no puede leer la preferencia. `NetworkPolicyTest` cubre bloqueo, permiso y fallo de preferencias.
- `IdentifyRepository` usa `isVaultIdentificationFile`: sin `Context` o ante un error de canonicalización bloquea la identificación en lugar de permitir la subida; las rutas del baúl se detectan aunque el archivo ya no exista.
- `MetadataRepository` guarda el contexto y sus overloads tipados usan `isVaultMetadataSong`: detecta `VaultSong`/IDs sintéticos y rutas canónicas del baúl, con fallo cerrado si no puede verificar el contexto.
- `LyricsFragment` aplica un guard canónico a todas sus lecturas/acciones de letras; `LyricsOrchestrator` recibe contexto y preferencia de red para bloquear rutas del baúl y consultas remotas desactivadas.
- `Song.isVaultContent(context)` centraliza la detección por tipo/ID y ruta canónica con fallo cerrado ante errores. `PlayerAlbumCoverFragment` y `CoverLyricsFragment` la aplican antes de leer letras; si el contexto no está disponible, la superficie se bloquea.
- La misma policy se aplica a `SongDetailDialog`, `SongShareDialog`, `ShareInstagramStory`, `RecommendationsActivity`, `PlaylistDraftImportActivity` y `DjSessionActivity`, evitando que un `Song` plano con ruta privada reaparezca en listas, compartición o acciones DJ.

## Superficies que siguen pendientes

Ya se aplicó presentación genérica o bloqueo de exportación en las superficies anteriores. Todavía falta auditar exhaustivamente la caché binaria de Glide y los logs de terceros, además de validar en dispositivo notificaciones, lockscreen, Android Auto, widgets, recents, letras, colas persistidas y exclusiones de backup con una pista real del baúl. No se debe marcar N12 como completo hasta esas pruebas. N14 tampoco se declara completo: faltan CI/JUnit/dispositivo, la auditoría de red de SDKs de terceros y el alcance del POC de YouTube, que permanece fuera de esta pasada.

## Próximo orden recomendado

1. Ejecutar tests de fuga y validación en dispositivo con una pista real del baúl, incluyendo cachés y logs.
2. Revisar cualquier caller nuevo de `MetadataRepository` para no pasar metadatos del baúl a servicios externos.
3. Mantener N12 parcial hasta evidencia de esas pruebas; N18 local ya está implementado, pero OAuth sigue separado.
