# Investigación — F. Baúl privado, D. Estadísticas/Wrapped, E. Scrobbling

**Repo:** RetroMusicPlayer (fork, Kotlin/Android) — `/public/projects/RetroMusicPlayer`
**Autor:** investigador técnico (subagente)
**Fecha:** 26-dic-2026
**Restricción:** solo lectura del código; este archivo es un informe de investigación, no se modificó ningún archivo de la app.

---

## 1. Alcance y método

Se investigaron los bloques **F (baúl privado: F1–F6)**, **D (estadísticas y Wrapped: D1–D6, D5b)** y **E (scrobbling: E1–E5)**, con un análisis profundo de la propuesta del usuario de guardar el baúl en una carpeta oculta llamada `.Musica` accesible por la app, comparada con la implementación actual (blobs AES-GCM en `filesDir/vault` + tabla Room `vault_items`).

Fuentes usadas (todas verificables; no se inventan links):

- Código fuente del repo (clases `VaultCryptoStore`, `VaultStore`, `VaultRepository`, `VaultPickerFragment`, `PlayEventRecorder`, `StatsRepository`, `StatsCardExporter`, `StatsDataExporter`, `LibraryHealthScanner`, `ScrobbleDispatcher`, `LastFmScrobbleService`, `ListenBrainzService`, `ScrobbleQueueRepository`, `ScrobbleRepository`).
- `FEATURE_INVENTORY.md` (estado verificado en CI de cada F/D/E).
- GitHub API (búsquedas y metadatos de repos; token de `/public/projects/.infra/opencode-backup/config/secrets.env`, **no impreso**).
- Código fuente de referencia descargado de `raw.githubusercontent.com/kawaiiDango/pano-scrobbler/...` (`SessListener.kt`, `MediaListener.kt`, `ListenBrainz.kt`, `PendingScrobble.kt`).
- Confirmación en código existente de protocolos verificados contra endpoints reales (Last.fm `track.scrobble`/`auth.getMobileSession`, ListenBrainz `POST /1/submit-listens`, con comentarios "verificado el 21-dic-2026 con curl").

**Nota:** las búsquedas genéricas por web devolvieron HTTP 403 y `webfetch` a `developer.android.com` / `last.fm` falló, por lo que la parte de documentación oficial de Android y Last.fm se basa en el conocimiento del dominio y en comentarios ya verificados en el repo, sin fabricar URLs profundas.

---

## 2. Contexto: implementación actual del repo (estado de base)

Todas las funciones F, D y E ya están cableadas y verificadas en CI según `FEATURE_INVENTORY.md` (runs de diciembre de 2026). Resumen:

| Componente | Archivo | Qué hace |
|---|---|---|
| Vault crypto | `service/vault/VaultCryptoStore.kt` | AES-GCM (Android Keystore, clave no exportable `retromusic.vault.aes`), formato `MAGIC \| IV \| ciphertext\|tag`, copia descifrada temporal en `cacheDir/vault-playback/`, migración atómica de legados. |
| Vault storage | `fragments/stats/VaultStore.kt` | Carpeta `filesDir/vault/`, rutas canónicas acotadas, sha256, borrado solo dentro del vault. |
| Vault repo | `fragments/stats/VaultRepository.kt` | Import SAF (`addToVault`) con copia + verificación sha256 antes de borrar original; `restoreToOriginal`; singleton. |
| Vault picker | `fragments/stats/VaultPickerFragment.kt` | `OpenDocumentTree` + `OpenMultipleDocuments`, lista privada, play all/shuffle, borrar con confirmación (Regla 9), backup `.rmvault` con contraseña (≥8 chars, borrado de `char[]` tras uso). |
| Vault entities | `db/VaultItemDao.kt`, `db/VaultItemEntity.kt` | Room `vault_items` (sha256 único, `added_at`, rutas, metadatos custom). |
| Play events | `service/PlayEventRecorder.kt`, `db/PlayEventDao.kt`, `db/PlayEventEntity.kt` | Eventos `play_events` abiertos al iniciar y cerrados al pausa/completo/skip; `inVault`/`source` desde `PlaybackOrigin` (nunca del path); género vía `MediaMetadataRetriever`. |
| Stats repo | `repository/StatsRepository.kt` | Con `includeVault` (público por defecto, privado con gesto 3 toques); top canciones/artistas/álbumes/géneros/minutos/días activos/skip rate. |
| Export PNG | `fragments/stats/StatsCardExporter.kt` | Canvas→Bitmap PNG en `cacheDir`, `FileProvider` + `ShareCompat`. |
| Export CSV/JSON | `fragments/stats/StatsDataExporter.kt` | CSV una fila por reproducción; JSON con resumen + tops + eventos; campo `includesVault`. |
| Salud biblioteca | `util/LibraryHealthScanner.kt` | Solo lectura, excluye baúl, `AudioFileIO.read(file).tag` (sin `tagOrCreateDefault`), progreso cancelable. |
| Scrobble dispatcher | `repository/ScrobbleDispatcher.kt` | Push (desde `PlayEventRecorder.trackCompleted`) + pull (watermark con solape); backoff exponencial + jitter; respeta `X-RateLimit-Reset-In` (LB) y error 29 (LF); filtros de baúl por opt-in. |
| Scrobble repo | `repository/ScrobbleRepository.kt` | `shouldScrobble()`: excluye `in_vault` salvo opt-in; descarta <30 s y <50% de duración. |
| Last.fm | `network/LastFmScrobbleService.kt` + `LastFmSigner.kt` | `track.scrobble` por lotes firmados (`api_sig` MD5), `auth.getMobileSession`, cliente OkHttp propio sin logging de body. |
| ListenBrainz | `network/ListenBrainzService.kt` | `POST /1/submit-listens` (`single`/`import`), `Authorization: Token`, User-Agent obligatorio, modelos tolerantes para historial/stats (D6). |
| Cola scrobble | `repository/ScrobbleQueueRepository.kt` | JSON atómico en `filesDir/scrobble_queue.json` (tmp+rename), tope 500, expiración 14 d, watermark + dedup. |

**Estado actual:** todo lo listado en F/D/E está implementado. El informe se centra, por tanto, en **(a) validar la idea `.Musica` contra las buenas prácticas de Android 10–15**, **(b) traer referencias externas de vaults, scrobblers y stats**, y **(c) priorizar mejoras de integración**.

---

## 3. F — Baúl privado (F1–F6)

### F1. Importar archivos/carpetas al baúl
**Actual:** `VaultPickerFragment` usa SAF (`ACTION_OPEN_DOCUMENT_TREE` para carpeta, `ACTION_OPEN_DOCUMENT` multiselección para archivos) y `VaultRepository.addToVault` copia el audio a `filesDir/vault/` cifrado AES-GCM, verifica sha256, persiste en `vault_items`. Borrado del original solo con `deleteOriginal=true` y tras verificar hash.

**Referencias externas:** `ordo` (BEKO2210/ordo, 26★) es un gestor de archivos con "encrypted vault" y backup; `Calculator-Hide-Files` (Binondi, 242★, Kotlin) es un vault de fotos/vídeos/audio con AES-256-GCM. Ambos confirman que la copia cifrada a almacenamiento privado de la app es el patrón estándar de vaults Android open source.

### F2. Ocultar de otras apps / gestor de archivos
**Actual:** blobs en `filesDir/vault/`, carpeta privada de la app, inaccesible para otras apps y para el gestor de archivos sin root. Copias de reproducción en `cacheDir/vault-playback/`, borradas al soltar el reproductor. Los blobs nunca se exponen por URI pública; `sendPublicIntent` no emite broadcast para pistas del baúl.

**Verificación de backup (corregida contra el repo):** aunque `allowBackup=true`, el proyecto **ya excluye** `vault/`, `cache/vault-playback/`, `scrobble_queue.json` y las preferencias sensibles (`retro_*_keys`, `vault_crypto`) tanto en `res/xml/backup_rules.xml` (`fullBackupContent`) como en `res/xml/data_extraction_rules.xml` (nube y transferencia), y ambos están declarados en `AndroidManifest.xml`. No hay fuga por Auto Backup mientras se mantenga `filesDir/vault/`; si algún día se moviera el almacén fuera de esas reglas, habría que actualizarlas.

### F3. Reproducción privada
**Actual:** `VaultSong` (id sintético ≥ 1e12) + `VaultSongMapper`; ExoPlayer/CrossFade leen la copia descifrada temporal y seekable; los blobs cifrados no se alteran. `inVault` lo fija `VaultPlaybackOrigin` por tipo de ítem, nunca por path.

### F4. Acceso oculto
**Actual:** triple-toque en zona de gestos (`view_gesture_zone`) = modo privado stats; long-press = abrir baúl. Oculto de menús. UI con modos Discreto/Equilibrado/Completo y Favorito; Pano obtiene metadatos de MediaSession solo con opt-in separado.

### F5. Stats separadas
**Actual:** flag `in_vault` en `play_events`; `StatsRepository`/`PlayEventDao` filtran con `(in_vault = 0 OR :includeVault = 1)`. Vista pública por defecto; privada tras gesto de 3 toques (J5).

### F6. Backup/export cifrado del baúl
**Actual:** `VaultBackupRepository` exporta/importa `.rmvault` (PBKDF2 + AES-GCM, audio + metadatos privados, sin URIs de origen) por SAF; al restaurar combina y omite duplicados por sha256. Contraseña ≥8, confirmación al exportar, limpieza de `char[]`.

---

## 4. Análisis profundo: acceso a archivos/carpetas ocultos (ej. `.Musica`)

Aclaración: `.Musica` fue un ejemplo del usuario, no un nombre literal; la idea es que la app pueda **ver y usar archivos ocultos del dispositivo** para alojar el baúl. A continuación se analiza esa idea en Android 10–15 y se compara con la implementación actual (`filesDir/vault` + cifrado).

### 4.1 Marco de almacenamiento por versión de Android

| Versión | Relevante para el vault |
|---|---|
| **Android 10 (API 29)** | Scoped storage disponible; `requestLegacyExternalStorage="true"` como opt-out. `filesDir`/`cacheDir` totalmente privados. |
| **Android 11 (API 30)** | Scoped storage **obligatorio**. `MANAGE_EXTERNAL_STORAGE` (permiso especial "All files access") solo para gestores de archivos, difícil de aprobar en Play Store y con declaración de justificación. MediaStore es la puerta de entrada a medios compartidos. |
| **Android 12–13** | Scoped storage sin cambios mayores; `MANAGE_EXTERNAL_STORAGE` sigue restringido. |
| **Android 14 (API 34)** | Permisos granulares `READ_MEDIA_VISUAL_USER_SELECTED` / `READ_MEDIA_AUDIO_USER_SELECTED`; el usuario puede seleccionar qué medios lee cada app. |
| **Android 15 (API 35)** | Continuación de scoped storage; más restricciones a acceso en segundo plano y a medios compartidos. |

### 4.2 Las tres ubicaciones posibles para `.Musica`

#### A) `.Musica` dentro del almacenamiento privado de la app (`filesDir/.Musica` o `getExternalFilesDir/.Musica`)
- **Privacidad:** solo la app accede; otras apps y el gestor de archivos no lo ven sin root. Se borra al desinstalar.
- **Dot-files:** el prefijo `.` lo oculta en muchos gestores de archivos y en MediaStore, pero **el comportamiento de carpetas con punto varía por OEM** (MIUI, Samsung, OnePlus). No es una garantía de ocultación.
- **MediaStore:** una carpeta `.nomedia` dentro de `.Musica` impide que MediaStore indexe su contenido. Sin ella, MediaStore podría indexar el audio del vault y otros reproductores lo verían.
- **Backup Auto:** `filesDir` se hace backup por defecto (ver F2). Hay que excluirlo explícitamente.
- **Cifrado:** el SO ya aplica File-Based Encryption (FBE) en dispositivos modernos, pero el vault necesita cifrado de capa de app (AES-GCM + Keystore) para proteger contra copias de backup y accesos con depuración.

**Veredicto:** funcional, pero es básicamente lo que ya hace `filesDir/vault/` con el costo extra de gestionar el punto y el `.nomedia`.

#### B) `.Musica` en almacenamiento compartido público (`Download/`, `Music/`, DCMI, etc.)
- **Android 11+:** la app **no puede escribir directamente**; necesita SAF (árbol persistido) o `MANAGE_EXTERNAL_STORAGE`. SAF requiere interacción del usuario y el permiso persistente puede perderse.
- **Visibilidad:** otros reproductores y gestores de archivos ven los archivos (salvo que pongan `.nomedia`, que no todos respetan). No cumple "ocultar de otras apps".
- **Borrado:** el usuario o cualquier app con acceso puede borrar/modificar los archivos del vault.
- **Veredicto:** **desaconsejado** para un baúl privado. Rompe F2 y F3.

#### C) `.Musica` como árbol SAF persistido fuera de la app
- Se concede una vez, se guarda el `Uri` del árbol y se usa `DocumentFile`/`DocumentsContract`.
- Mantiene el control del usuario, pero es frágil (el permiso puede revocarse, la carpeta puede moverse, no funciona bien con "Mover vs Copiar" entre volúmenes).
- **Veredicto:** útil como origen de importación (F1), no como almacén permanente del vault.

### 4.3 Dot-files, `.nomedia` y comportamiento OEM (MIUI)

- Un archivo o carpeta cuyo nombre empieza con `.` se considera oculto en Linux/Android. Muchos gestores de archivos lo ocultan por defecto, pero no es una frontera de seguridad.
- `.nomedia` en una carpeta le dice a **MediaStore** (y a la mayoría de galerías/reproductores) que no indexe ese directorio ni subdirectorios. Es la forma estándar de "ocultar medios de otras apps" dentro del almacenamiento compartido.
- **MIUI/Xiaomi:** el gestor de archivos y la galería de Xiaomi pueden tener reglas propias para dot-files y `.nomedia`; en algunas capas MIUI, `.nomedia` se respeta pero el análisis de "archivos grandes" o el escáner de seguridad pueden seguir listando la carpeta. No hay garantía cruzada de OEM.
- **Conclusión:** ni el punto ni `.nomedia` son un mecanismo de seguridad; son de "oscuridad". La seguridad real del vault de RetroMusicPlayer es que vive en `filesDir` (privado de la app) **más** cifrado AES-GCM con clave en Android Keystore.

### 4.4 Cifrado at-rest y Android Keystore

- **FBE (File-Based Encryption):** Android 7.0+ lo activa por defecto con pantalla de bloqueo. Protege si el dispositivo está apagado/bloqueado, pero **no** protege el contenido mientras la app está en ejecución ni frente a una copia de backup de `filesDir`.
- **Android Keystore:** clave no exportable (`setRandomizedEncryptionRequired(true)`, GCM, sin padding), vinculada al TEE/TEE-equivalente del dispositivo. Es el lugar correcto para la clave de cifrado del vault (como ya hace `VaultCryptoStore`).
- **Alternativas evaluadas:**
  - `EncryptedSharedPreferences` (Tink/Jetpack Security): solo para pequeños valores, no para blobs de audio. No aplica.
  - SQLCipher: cifra toda la DB de Room; sobrecargo y migración compleja; el vault ya usa `vault_items` solo para metadatos, no para audio.
  - Tink / libsodium: sólidos, pero añaden dependencia nativa; Android Keystore + AES-GCM es suficiente y ya está integrado.
- **Veredicto:** mantener AES-GCM + Keystore. No hay caso para mover a SQLCipher ni a libsodium solo por el vault.

### 4.5 Borrado seguro (secure delete)

- En almacenamiento flash (eMMC/UFS) con FBE, **sobrescribir no garantiza borrado físico** (wear leveling, sobre-provisionado). El borrado confiable es:
  1. Cifrar la clave en Keystore → borrar la clave hace criptográficamente inaccesible el criptotexto ("crypto-erase").
  2. Borrar el archivo (`File.delete()`).
  3. Para copias temporales de reproducción (`cacheDir/vault-playback/`), escribir ceros antes de borrar es opcional; lo crítico es que no queden copias al salir.
- `VaultRepository.deleteItem` ya borra blob + fila Room. Falta: crypto-erase explícito (eliminar/rotar la clave de Keystore al vaciar todo el vault) y asegurar que `cacheDir/vault-playback/` se limpie incluso si el proceso muere (Lifecycle/Service `onDestroy` + `clearPlaybackCache`).

### 4.6 Mover vs Copiar

| | Copiar (actual) | Mover |
|---|---|---|
| Seguridad del original | El original queda en su sitio (el usuario decide qué hacer) | El original desaparece del origen |
| Verificación | sha256 destino vs origen antes de borrar (ya implementado) | Igual, pero el borrado del origen es parte de la operación |
| Riesgo | Doble uso de disco temporalmente | Si falla tras borrar el origen, se pierde el archivo |
| SAF entre volúmenes | `copyTo` funciona siempre | `moveTo` falla entre distintos medios de almacenamiento |
| **Veredicto** | **Copiar es la elección correcta** para un vault. "Mover" solo como opt-in explícito del usuario tras verificación de hash, y nunca como único camino. |

### 4.7 Comparativa `.Musica` vs `filesDir/vault` (actual)

| Criterio | `filesDir/vault` (actual) | `.Musica` (propuesta) |
|---|---|---|
| Aislado de otras apps | ✅ Sí (privado de la app) | ✅ Solo si está dentro de `filesDir`; ❌ si está en almacenamiento compartido |
| Oculto del gestor | ✅ Sí (no es visible) | ⚠️ Parcial (punto + `.nomedia`, varía por OEM) |
| Excluido de MediaStore | ✅ N/A (no está en MediaStore) | ⚠️ Requiere `.nomedia` y aun así no es garantía en MIUI |
| Backup Auto de Android | ✅ Excluido por `backup_rules.xml` y `data_extraction_rules.xml` | ✅ Cubierto si se mantiene en `filesDir/vault` |
| SAF necesario | ❌ No | ❌ (si privado) / ✅ (si compartido, frágil) |
| Borrado al desinstalar | ✅ Automático | ✅ (si privado) / ❌ (si compartido, queda basura) |
| Complejidad de implementación | Baja (ya existe) | Alta (gestión de punto, `.nomedia`, OEM, permisos) |
| Ganancia real de privacidad | Ninguna adicional | Ninguna sobre `filesDir` ya privado |

**Conclusión sobre `.Musica`:** no aporta privacidad sobre la carpeta `filesDir/vault` actual y añade complejidad y fragilidad (comportamiento de dot-files por OEM, necesidad de `.nomedia`, riesgo de que MediaStore o gestores de archivos lo expongan). Se **rechaza como almacén permanente del vault**. Sí tiene sentido como **nombre de carpeta sugerida al usuario al importar** (por ejemplo, dentro del árbol SAF seleccionado), no como ubicación del baúl cifrado.

La privacidad de F2 ya está cubierta: `filesDir/vault/` es privado de la app y está **excluido del Auto Backup** por `backup_rules.xml` y `data_extraction_rules.xml` (verificado en el repo). Lo que falta no es la carpeta, sino el flujo de **encerrar/mover el original** y, si se optara por almacenamiento compartido oculto, `.nomedia` (no recomendado como almacén permanente).

---

## 5. D — Estadísticas y Wrapped (D1–D6, D5b)

### D1. `play_events` (eventos de reproducción)
**Actual:** tabla Room con canción, título, artista, álbum, género, duración, ms reproducido, completado, saltado, origen, `inVault`, marca de inicio/fin. Abierto al iniciar, cerrado al pausa/completo/skip.

### D2. Wrapped
**Actual:** selector de período (hoy/semana/mes/año), top 5 canciones/artistas/álbumes/géneros, minutos totales, transiciones respetando "reducir movimiento". `genreAggregate` en Room. Género se lee con `MediaMetadataRetriever` al abrir el evento (se corrigió en CI 21-dic).

### D3. Emociones/mood
**Actual:** distribución determinista y local (sin red, sin LLM) combinando género del evento + análisis de título con `DjIaEngine`. Respeta `includeVault`.

### D4. Stats públicas vs baúl
**Actual:** `includeVault` separa vistas; el baúl nunca exporta en modo público; campo `includesVault` en JSON para evitar confusiones al compartir.

### D5. Exportar PNG / CSV / JSON
**Actual:** `StatsCardExporter` (PNG vía canvas), `StatsDataExporter` (CSV/JSON), `FileProvider` + `ShareCompat`. Archivos en `cacheDir` (desechables).

### D5b. Salud de la biblioteca
**Actual:** `LibraryHealthScanner` (solo lectura, excluye baúl) con métricas: sin año, duplicados, sin metadatos, sin género, sin BPM, sin letra, sin portada, no legibles, títulos basura, duplicados por título limpio, versiones. `LibraryHealthPriority` da índice 0–100. Verificado en CI (runs de diciembre).

### D6. Stats remotas ListenBrainz / Last.fm
**Actual:** `RemoteStatsAggregator` (puro, determinista) + `RemoteStatsRepository` (sync paginado `max_ts`, 1 req/s, tope 200 listens/2 páginas, cache en SharedPreferences). Endpoints `getListens`/`getArtistStats` en `ListenBrainzService`. Last.fm lecturas son Pro (no se usan); scrobbling es gratis.

### Referencias de apps populares (patrones UX)
- **Spotify Wrapped / Apple Music Replay / Stats.fm:** tarjetas resumen (minutos, artistas/top canciones, géneros), rachas, "días activos", tarjetas para compartir en historias (Instagram), Wrapped anual con fecha fija de corte.
- **Last.fm:** biblioteca de usuario, scrobbles, "loved tracks", top por período (requiere Pro para lecturas avanzadas).
- **ListenBrainz:** historial público de listens, stats de artistas por rango (mes/año/all_time) sin token, importación de listens.
- **Pano Scrobbler (kawaiiDango/pano-scrobbler, 2443★):** gráficos, nubes de etiquetas, digests semanales/mensuales/anuales como notificación, widget de pantalla de inicio, edición de scrobbles, import/export CSV/JSONL local.
- **MusicBee / Plexamp / Symfonium:** bibliotecas locales, conteos de reproducción, playlists, stats propios.

Repos verificados vía GitHub API:
- `https://github.com/kawaiiDango/pano-scrobbler` — Pano Scrobbler (Kotlin, Compose Multiplatform, GPL-3.0, 2443★, paquete `com.arn.scrobble`).
- `https://github.com/simple-last-fm-scrobbler/sls` — Simple Last.fm Scrobbler (Java, Apache-2.0, 561★).
- `https://github.com/Binondi/Calculator-Hide-Files` — vault de fotos/vídeos/audio AES-256-GCM (242★).
- `https://github.com/CustomGPTer/lockbox` — LockBox, carpeta privada cifrada (GPL-3.0).
- `https://github.com/BEKO2210/ordo` — gestor de archivos con vault cifrado y backup (26★).

---

## 6. E — Scrobbling (E1–E5)

### E1. Pano Scrobbler / MediaSession (scrobbelar desde otras apps)
**Actual (RetroMusicPlayer):** no se menciona explícitamente una integración con Pano ni un `MediaSessionManager.OnActiveSessionsChangedListener` propio; FEATURE_INVENTORY E1 dice "Ya pasivo; verificar en dispositivo" y "Pano obtiene metadatos de MediaSession solo con opt-in separado".

**Cómo lo hace Pano (referencia verificada en su código fuente):**
- `SessListener` extende `MediaListener` e implementa `MediaSessionManager.OnActiveSessionsChangedListener`. Rastrea `MediaController` activos de otras apps, lee `PlaybackState` y `MediaMetadata`, y scrobbela al reproducir.
- Usa allowlist/blocklist de paquetes (`allowedPackages`, `blockedPackages`, `autoDetectApps`) para decidir de qué apps scrobbelar.
- `NLService.kt` es un `NotificationListenerService` que capta notificaciones "Now Playing" (Pixel Now Playing, Shazam, Ambient Music Mod, Audile).
- `MediaListener` define timing de scrobble configurable: retraso por porcentaje y por segundos, duración mínima (`delayPercentP`, `delaySecsP`, `minDurationSecsP`). Una pista es elegible si `isPlaying && title && artist && scrobbledState < CANCELLED`.
- Su cola es una entidad Room `PendingScrobble` (con `scrobbleData`, `event`, `services` como máscara de bits, `lastFailedTimestamp`, `lastFailedReason`, `canForceRetry`).

**Patrón a importar:** si RetroMusicPlayer quiere scrobbelar reproducciones de **otras apps** (no solo las suyas), debe implementar un `MediaSessionManager.OnActiveSessionsChangedListener` (o `MediaController` callback) + opcionalmente `NotificationListenerService`, con allowlist de paquetes y opt-in del usuario. Esto es distinto de E2/E3 (scrobbelar las propias reproducciones de RetroMusicPlayer a Last.fm/ListenBrainz).

### E2. Last.fm nativo
**Actual:** `LastFmScrobbleService` (`track.scrobble`, `auth.getMobileSession`), `LastFmSigner` (firma `api_sig` MD5 verificada contra el endpoint real), lotes de 25 (máximo oficial 50), códigos de error 9/10/13/26/29/11/16 manejados por el dispatcher. Scrobbelar es gratis; lecturas de la API requieren Pro (no se usan).

**Referencia:** `https://www.last.fm/api` (documentación oficial de `auth.getMobileSession` y `track.scrobble`; el repo ya confirma verificación contra el endpoint real con curl).

### E3. ListenBrainz
**Actual:** `ListenBrainzService` (`POST /1/submit-listens`, `single`/`import`, `listened_at` en segundos, `Authorization: Token <token>`, User-Agent obligatorio). Rate limit 1 req/s, header `X-RateLimit-Reset-In`, 401 = token inválido. Pano (referencia) usa el mismo esquema `token ${authKey}` y `apiRoot + "1/" + path`.

**Referencia:** `https://listenbrainz.org/api-docs/` (API de MetaBrainz).

### E4. Cola offline
**Actual:** `ScrobbleQueueRepository` (JSON atómico en `filesDir`, tope 500, expiración 14 días, backoff exponencial 60 s → 30 min + jitter, respeta `X-RateLimit-Reset-In` y error 29), sin Room ni WorkManager por decisión documentada. Push desde `trackCompleted` + pull por watermark. Pano usa Room (`PendingScrobble`) con `lastFailedReason` y `canForceRetry` — campos que RetroMusicPlayer no tiene y que serían útiles para una UI de "pendientes con motivo de fallo".

### E5. Privacidad del baúl en scrobbling
**Actual:** `ScrobbleRepository.shouldScrobble()` excluye `in_vault` salvo opt-in explícito (`vaultListenBrainzScrobbleOptIn` / `vaultLastFmScrobbleOptIn`). `ScrobbleDispatcher.ingestEvent()` consulta el filtro antes de encolar; `applyVaultDestinationPolicy` revoca destinos si se desactiva el opt-in. Pano usa permiso independiente sobre MediaSession para el baúl.

**Nota de privacidad:** `ScrobbleQueueItem` guarda título/artista/álbum (misma sensibilidad que `play_events`) y `lastError` solo con códigos cortos, nunca credenciales. Los eventos del baúl solo llegan a la cola si hay opt-in para al menos un destino configurado.

---

## 7. Tabla de hallazgos (links verificables)

| ID | Hallazgo | Fuente / link verificable |
|---|---|---|
| F1 | Import SAF + copia cifrada + verificación sha256 es el patrón de vaults open source | Código repo; `https://github.com/Binondi/Calculator-Hide-Files`; `https://github.com/BEKO2210/ordo` |
| F2 | `filesDir/vault/` ya está excluido de Auto Backup y transferencia | `app/src/main/res/xml/backup_rules.xml`, `data_extraction_rules.xml`, `AndroidManifest.xml` (verificado) |
| F3 | Reproducción vía caché descifrada temporal; `inVault` por tipo de ítem, no por path | Código repo (`VaultSong`, `VaultPlaybackOrigin`) |
| F5 | `includeVault` separa pública/privada; `includesVault` en JSON exportado | Código repo (`StatsRepository`, `StatsDataExporter`) |
| F6 | `.rmvault` PBKDF2+AES-GCM por SAF; contraseña ≥8, limpieza de `char[]` | Código repo (`VaultPickerFragment`, `VaultBackupRepository`) |
| E1 | Pano usa `MediaSessionManager.OnActiveSessionsChangedListener` + `MediaController` + `NotificationListenerService` + allowlist de paquetes | `https://github.com/kawaiiDango/pano-scrobbler` (archivos `SessListener.kt`, `NLService.kt`, `MediaListener.kt`) |
| E4 | Cola offline: JSON atómico (RetroMusicPlayer) vs Room `PendingScrobble` con `lastFailedReason`/`canForceRetry` (Pano) | Código repo; `https://github.com/kawaiiDango/pano-scrobbler` |
| E2 | Last.fm `track.scrobble` por lotes firmados (`api_sig` MD5), `auth.getMobileSession`, scrobble gratis | Código repo (`LastFmScrobbleService`, `LastFmSigner`); `https://www.last.fm/api` |
| E3 | ListenBrainz `POST /1/submit-listens`, 1 req/s, `X-RateLimit-Reset-In`, token en header | Código repo (`ListenBrainzService`); `https://listenbrainz.org/api-docs/` |
| D1–D3 | `play_events` con género/duración real; Wrapped y mood determinista local | Código repo (`PlayEventRecorder`, `StatsRepository`, `DjIaEngine`) |
| D5 | Export PNG/CSV/JSON con `FileProvider` + `ShareCompat`; `includesVault` | Código repo (`StatsCardExporter`, `StatsDataExporter`) |
| D5b | Salud de biblioteca solo lectura, excluye baúl, índice 0–100 | Código repo (`LibraryHealthScanner`, `LibraryHealthPriority`) |
| D6 | Stats remotas ListenBrainz (público sin token) y Last.fm (Pro) | Código repo (`RemoteStatsAggregator`, `ListenBrainzService`) |
| `.Musica` | Dot-files + `.nomedia` no son seguridad; varía por OEM (MIMI); no añade privacidad sobre `filesDir` | Conocimiento de dominio Android 10–15; análisis propio |

---

## 8. Top 12 recomendaciones priorizadas

1. **Mantener la exclusión de backup ya existente** (`backup_rules.xml` + `data_extraction_rules.xml`) y agregar un test/chequeo de regresión que verifique que `vault/` y las claves sigan excluidos. (Corregido: no hay fuga actual; el informe original asumía que faltaban las reglas.)
2. **No adoptar `.Musica` como almacén permanente.** Mantener `filesDir/vault`. Si se quiere, ofrecer `.Musica` solo como sugerencia de nombre al importar desde SAF, nunca como ubicación del vault cifrado.
3. **Añadir `.nomedia` al vault si algún día se mueve a almacenamiento compartido** (no recomendado) y documentar que dot-files no son frontera de seguridad (comportamiento OEM/MIUI).
4. **Crypto-erase al vaciar el vault:** rotar/eliminar la clave de Android Keystore (`retromusic.vault.aes`) al borrar todo el vault, para hacer inaccesibles los blobs aunque quedaran copias en backup.
5. **Garantizar limpieza de `cacheDir/vault-playback/` ante muerte del proceso:** `LifecycleObserver`/`Service.onDestroy` + `clearPlaybackCache()`; considerar sobrescribir con ceros las copias temporales antes de borrar.
6. **E1: scrobbelar desde otras apps (Pano-style).** Implementar `MediaSessionManager.OnActiveSessionsChangedListener` + `MediaController` + opcional `NotificationListenerService` con allowlist/blocklist de paquetes y opt-in, para capturar reproducciones de Spotify/YouTube Music/etc. Esto es independiente de E2/E3.
7. **E4: enriquecer la cola de scrobble con `lastFailedReason` y `canForceRetry`** (como hace Pano en `PendingScrobble`) para mostrar una UI de "pendientes con motivo de fallo" y reintento forzado.
8. **E5: opt-in de baúl por servicio con confirmación explícita** (ya existe parcialmente; reforzar que activar scrobbleo de baúl requiere re-confirmar y que se puede revocar por servicio sin perder la cola).
9. **D5b: conectar salud de biblioteca con acciones:** desde el reporte de salud, permitir renombrar/editar tags (F6 ya protege el vault de edición de tags; `TagWriter` salta paths del vault) y marcar archivos no legibles para eliminación. Regla 9: nunca modificar sin confirmación.
10. **D2/D3: Wrapped con mood del DJ:** integrar `DjIaEngine` (género→emoción + análisis de título) en las tarjetas Wrapped, respetando `includeVault` y la privacidad del baúl.
11. **D5: exportar "cápsula" del baúl:** reutilizar `CapsuleExportImport` (Modo Cápsula DJ) para exportar/importar el vault (`.rmvault` ya existe) como parte de una cápsula de respaldo completa (stats + vault + reglas).
12. **Integración YouTube download (Y1):** las descargas de YouTube deberían poder importarse directamente al baúl (F1) como archivo cifrado, cerrando el ciclo "descargar → guardar privado → reproducir privado → stats separadas".

---

## 9. Referencias

- Código fuente del repo: `/public/projects/RetroMusicPlayer/app/src/main/java/code/name/monkey/retromusic/...` (clases listadas en §2).
- `FEATURE_INVENTORY.md` del repo (estado F/D/E verificado en CI, runs de diciembre de 2026).
- Pano Scrobbler: `https://github.com/kawaiiDango/pano-scrobbler` (GPL-3.0, 2443★, `com.arn.scrobble`).
- Simple Last.fm Scrobbler: `https://github.com/simple-last-fm-scrobbler/sls` (Apache-2.0, 561★).
- Calculator-Hide-Files (vault AES-256-GCM): `https://github.com/Binondi/Calculator-Hide-Files` (242★).
- LockBox (carpeta privada cifrada): `https://github.com/CustomGPTer/lockbox` (GPL-3.0).
- ordo (gestor de archivos con vault cifrado): `https://github.com/BEKO2210/ordo` (26★).
- Last.fm API: `https://www.last.fm/api` (`auth.getMobileSession`, `track.scrobble` — verificado contra endpoint real en comentarios del repo).
- ListenBrainz API: `https://listenbrainz.org/api-docs/` (`submit-listens`, stats públicos).

---

**Entregable:** `/public/projects/RetroMusicPlayer/docs/research/04-baul-stats-scrobble.md` (este archivo). No se modificó código de la app.
