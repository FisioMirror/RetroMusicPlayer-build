# APK Notes — Automatic Tag Editor (AutomaTag)

**Fecha:** 21-dic-2026
**APK analizado:** `/public/projects/TagFlow/AutomaTag.apk (2)` (10.753.836 bytes)
**SHA-256:** `8deb6dfaabd41d79ea44867e04d9da915c8c8a280c714c9d4b5a0c1af98fcb62`
**Copia idéntica:** `/public/projects/TagFlow/AutomaTag.apk` (mismo SHA-256, 5-dic-2026)
**Nota:** `AutomaTag.apk` es el APK de **Automatic Tag Editor** (AutomaTag), la app de referencia para este proyecto.

---

## 1. Identidad

| Campo | Valor |
|---|---|
| Package | `com.fillobotto.mp3tagger` |
| App / marca | **AutomaTag** — Automatic Tag Editor (automatag.com) |
| Versión | `2.2.4.16` (versionCode `771`) — confirmado con pyaxmlparser |
| minSdk / targetSdk | `19` / `34` (Android 4.4 → Android 14) |
| Fabricante / firma | Fillobotto (META-INF/MOD_SIGN.*) |
| Web / comunidad | automatag.com, facebook.com/automatagapp, t.me/AutomaTagOfficial |
| Monetización | Google Play Billing + AdMob + Firebase (Analytics/Crashlytics/Remote Config) |
| Permisos clave | `INTERNET`, `ACCESS_NETWORK_STATE`, `READ_MEDIA_AUDIO`, `READ/WRITE_EXTERNAL_STORAGE`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `WAKE_LOCK`, `QUERY_ALL_PACKAGES`, `BILLING`, `ACCESS_ADSERVICES_*`, `AD_ID` |
| Android | minSdk 19, targetSdk 34; `READ_MEDIA_AUDIO` y `POST_NOTIFICATIONS` para Android 13+; `requestLegacyExternalStorage` presente |

> Observación: el APK está **ofuscado parcialmente**. Los nombres de clases propias se conservan en paquetes `activities`, `services`, `helpers`, `objects`, `fragments`, `adapters`, `cloud`, `tasks`, `ui`; el resto (R8) usa `a`, `b`, `c0`, `d5`, etc. No hay `apktool`/`jadx` en el entorno; el análisis se hizo con `unzip`, `strings` y Python sobre DEX/recursos.

---

## 2. Estructura extraída

- `classes.dex` (8,7 MB), `classes2.dex` (7,7 MB), `classes3.dex` (98 KB).
- `resources.arsc`, `AndroidManifest.xml` binario, `res/`, `assets/` (solo `dexopt`).
- NATIVAS (`lib/arm64-v8a` y `armeabi-v7a`):
  - `libchromaprint.so` + `libchromaprint-wrapper.so` → **Chromaprint** (fingerprint acústico) vía JNI (`objects/Chromaprint`).
  - `libtaglib.so` → **TagLib** nativo para leer/escribir tags (wrapper `helpers/tag/*`).
  - `libucd.so` → soporte de charset/Unicode (`helpers/media/CharsetDetector`).
  - `libauth-2.so` → `Java_helpers_Auth_isOriginal` (verificación de licencia/compra).

---

## 3. Componentes Android

### Actividades
`AutomaActivity`, `HomeActivity`, `MainActivity`, `SongActivity`, `SettingsActivity` (fragmentos `GeneralPrefsFragment`, `TaggingPrefsFragment`, `RenamingPrefsFragment`, `NotificationPrefsFragment`, `CustomizationPrefsFragment`, `AdvancedPrefsFragment`), `IntroActivity`, `PurchaseActivity`, `FeedbackActivity`, `FaqActivity`, `SupportActivity`.

### Servicios
- `services.AutoSearchService` — búsqueda automática de metadatos/portadas.
- `services.AutoTagService` — modo automático (aplica tags en lote).
- `services.MatchService` — emparejamiento canción↔resultado.
- `services.StorageScannerService` — escaneo de almacenamiento.
- `services.TagReaderService` / `services.TagWriterService` — lectura/escritura de tags.
- `services.ContentObserverService` — observa cambios de contenido.
- `cloud.NotificationService` — notificaciones push (Firebase).

### Base de datos local (SQL de strings)
```sql
CREATE TABLE IF NOT EXISTS pending_tag (
  _id INTEGER PRIMARY KEY AUTOINCREMENT,
  file_path TEXT, title TEXT, artist TEXT, album TEXT, album_artist TEXT,
  genre TEXT, year TEXT, track_no TEXT, track_count TEXT, disc_no TEXT,
  disc_count TEXT, art TEXT, lyrics TEXT, status INTEGER DEFAULT 0
)
```
Cola de tags pendientes/por revisar en modo batch.

---

## 4. APIs y fuentes externas detectadas

| Fuente | Uso | Evidencia |
|---|---|---|
| `http://automatag.com/api/get_best_match.php?` | Mejor coincidencia de tag (backend propio) | URL en DEX |
| `http://automatag.com/api/get_fingerprint.php?d=` | Lookup de huella acústica en backend | URL en DEX |
| `http://automatag.com/api/submit.php?` | Envío de tags a la base comunitaria | URL + strings "submission" |
| `http://automatag.com/api/feedback.php`, `log.php`, `verify_purchase.php` | Feedback, logs, verificación de compra | URLs en DEX |
| **AcoustID** | Respuesta de lookup (`objects/acoustIdResponse`, `helpers/Auth`, `getApiKey`) | Clases/objetos |
| **Chromaprint** | Huella local (`objects/Chromaprint`, `libchromaprint*.so`) | JNI |
| **Deezer** | `https://api.deezer.com/2.0/search?q=`, `/2.0/track/` | URLs en DEX |
| **iTunes Search** | `https://itunes.apple.com/search?` (con país configurable `itunesCountries`) | URL + preferencias |
| **TagLib** | Escritura de tags | `libtaglib.so` |
| **Google Play Billing / AdMob / Firebase** | Compras, ads, analítica, crashlytics | Manifest/DEX |

No se detectaron MusicBrainz, Discogs ni Last.fm en el APK.

---

## 5. Funcionalidades (strings y clases)

### Modos de trabajo
- **Fully automatic / Complete automatic**: busca la mejor coincidencia de cada canción, opcionalmente pide revisar la lista y aplica todo; se puede minimizar la app.
- **Semi-automatic**: muestra solo la mejor coincidencia por canción; el usuario salta o aplica.
- **Manual** (`SongActivity`, `SongBottomFragment`, `tagsAdapter`, `coversAdapter`): edición por canción.
- **Batch/fragmentos** `fragments/batch/Automa0Fragment`, `Automa4Fragment`, `Automa5Fragment` (cola y revisión).

### Fingerprinting
- Preferencias: **Use fingerprinting as last chance**, **Always use fingerprinting**, **Fingerprinting disabled**.
- Progreso y estados: "Calculating fingerprint", "Matching fingerprint", "Fingerprint audio", "Fingerprint audio recognition allows AutomaTag to match songs depending on the real audio content even though the songs haven't any metadata yet!".
- Es una función **premium** (`purchase_fingerprint_*`, `alert_buy_fingerprint`, `fingerprint_required`).

### Portadas
- **Cover web lookup**, **Paste cover web URL**, **Download artwork**, **Remove artwork**, **Add cover from gallery**, **Save cover to memory**.
- Búsqueda por iTunes/Deezer; `coverTagsAdapter`, `coversAdapter`, `item_cover`, `item_cover_gallery`.
- Avisos sobre el bug de Android al reutilizar portadas en canciones sin álbum.
- `Artwork resizing` y `cover_size`.

### Letras (BETA)
- `Lyrics (BETA)`, `Lyrics look up`, `lyrics_clipboard_action`, `lyrics_popup`, `song_label_lyrics`.
- Edición/pegado desde portapapeles; no hay indicios de letras sincronizadas (LRC/SYLT) en esta versión.

### Organización de archivos
- **Renombrado automático** al editar un tag (`preference_file_renaming`, `renameModes`, `renameModeValues`, `preference_renaming_patterns`, `preference_renaming_digits`).
- **Corrección automática de extensiones** faltantes/erróneas (`preference_extension_correction`).
- **Filtros de carpetas** (`preference_folder_filters`, `FolderFilterAdapter`) para limitar el escaneo.
- Autocompletado de álbumes/artistas/géneros (`preference_autocomplete_albums/artists/genres`).

### Ajustes y otros
- `SettingsActivity` con pestañas: General, Tagging, Renaming, Notifications, Customization, Advanced.
- Preferencias: `preference_id3`, `preference_match`, `preference_cache`, `preference_itunes_country`, `preference_resize`, `preference_theme`, `preference_log_title`, `preference_translation`, `preference_news_sub`, `preference_notifi_*`.
- Feedback/comunidad: `FeedbackActivity`, `submit.php`, advertencia "tag submissions are rated by other users".
- Intro/onboarding con explicación de permisos SAF ("Show internal storage", selección de SD/interna).

---

## 6. Qué sirve de plantilla para RetroMusicPlayer

| Idea de AutomaTag | Aplicación en nuestro proyecto |
|---|---|
| Fingerprint local con Chromaprint + lookup AcoustID | Motor de identificación para A4/C1; JNI o librería Kotlin/NDK |
| Backend de coincidencias + cola `pending_tag` | Inspiración para cola de revisión batch (tag editor A4) |
| Modos automático/semi-automático | UX del tag editor y del flux de IA (Regla 3) |
| Preferencias "fingerprint como último recurso" | Estrategia de fallback: tags → MusicBrainz → huella → IA |
| Lookup de portadas iTunes/Deezer + URL manual | Fallback de portada (A5) |
| Renombrado por patrones + corrección de extensiones | Fase posterior, no destructiva (H3) |
| Filtros de carpetas | Escaneo selectivo y baúl (F1/F2) |
| Letras con lookup/pegado | B3 (descarga online) |
| `pending_tag` y estados | Base para revisión y undo |
| TagLib nativo | Complemento/alternativa a jaudiotagger en RetroMusicPlayer |

---

## 7. Hallazgos de la descompilación (jadx 1.5.0, 91 % de 5040 clases)

- `objects/Chromaprint.java`: wrapper JNI sobre `libchromaprint.so` + `libchromaprint-wrapper.so`. Métodos nativos: `create/destroy/feed/finish/getFingerprint/getRawFingerprint/getApiKey(Context)`. Carga `System.loadLibrary("chromaprint")` y `"chromaprint-wrapper"` en bloque estático.
- `objects/AcoustIDItem.java`: modelo de respuesta AcoustID con Gson: `artists`, `title`, `genre`, `year`, `album`, `group_artists`, `track_position`, `cover` (portada), `meta_id`. Implementa `Parcelable`.
- `objects/MusicbrainzItem.java`: modelo MusicBrainz con `provider = "musicbrainz"`, campos `id`, `score`, `title`, `date`, `artist_credit` (lista de `artist_credit.artist`). Implica que el APK consulta MusicBrainz (aunque la URL de backend principal sea `automatag.com/api/*`).
- `objects/acoustIdResponse.java`: contenedor de respuesta de lookup de huella.
- `services/TagReaderService.java` + `services/TagWriterService.java`: servicios de lectura y escritura de tags en segundo plano (hilo único / Executor single-thread), con `ReadProcess`/`WriteProcess` y receptores de resultado.
- `helpers/tag/`: 3 clases (`a`, `b`, `h`) — wrappers sobre TagLib nativo para leer/escribir tags ID3.
- Backend propio: `http://automatag.com/api/get_best_match.php?`, `get_fingerprint.php?d=`, `submit.php?`, `feedback.php`, `log.php`, `verify_purchase.php`.
- Fuentes externas: Deezer (`api.deezer.com/2.0`), iTunes (`itunes.apple.com/search` con país configurable `itunesCountries`), Firebase (Analytics/Crashlytics/Remote Config), AdMob, Google Play Billing.

## 8. Decisión de UX para la bandeja local

La referencia tiene una pestaña de preferencias de notificaciones y un `NotificationService` push de Firebase; no hay evidencia en los recursos/clases revisados de una bandeja local de resultados de operaciones. La bandeja de actividad UX1 es una extensión propia para análisis, enriquecimiento y descargas locales: no replica push/telemetría ni guarda metadata de canciones.

> Corregido respecto al análisis inicial con solo `strings`: **MusicBrainz SÍ está presente** en el APK (clase `MusicbrainzItem`), no solo AcoustID/Chromaprint.

## 8. Limitaciones del análisis

- No se pudo usar `apktool` ni `aapt` en este entorno (solo `unzip`, `strings`, Python; `jadx 1.5.0` sí se usó para descompilar).
- El código está ofuscado con R8; los nombres de clases propias se conservan, pero la lógica interna no se reconstruyó por completo.
- El APK es de la versión 2.2.4.16; puede haber cambiado en Play Store.
- Los strings de `resources.arsc` están en varios idiomas; se citan los ingleses.
- La app **sí se ejecutó en un dispositivo** el 26-dic-2026; ver secciones 9 y 10 para el flujo real observado.

---

## 8. Evidencia

- `unzip -l "/public/projects/TagFlow/AutomaTag.apk (2)"` → OK.
- `sha256sum` → `8deb6dfa…`; idéntico a `AutomaTag.apk`.
- `strings` sobre `classes.dex`, `classes2.dex`, `classes3.dex`, `AndroidManifest.xml`, `resources.arsc`, `libchromaprint-wrapper.so`, `libauth-2.so`.
- Archivos extraídos en `/tmp/opencode/atemap/` (temporales).

---

## 9. Navegación real en dispositivo (26-dic-2026)

**Equipo:** Poco X4 Pro 5G (Android 13, arm64-v8a), ADB inalámbrico. **App:** `com.fillobotto.mp3tagger` 2.2.4.16. **Método:** `uihelper.py dump` (mobilecli) + `dumpsys activity top` (jerarquía de vistas) + `logcat`; volcados en `/tmp/opencode/ate/`. Sin capturas leídas.

**Seguridad:** no se escribió ni guardó ningún tag, portada ni renombre. Se canceló el escaneo masivo y se pulsó **SALTAR** en el único ítem de la cola de prueba.

### 9.1 Flujo observado

| Pantalla / acción | Comportamiento real |
|---|---|
| **Inicio (`HomeActivity`)** | Tabs inferiores: Canciones / Álbumes / Archivos / Menu. Canciones: búsqueda, filtro/orden y refrescar; lista con título, artista y carátula. Aparecen `!RetroVaultTest` y dos copias de `¿Quién Podrá? (Live)` de Averly Morillo (archivos reales del Poco). |
| **Selección múltiple** | Pulsación larga en una fila: barra contextual con “Listo”, “N seleccionado”, **Add to queue** (`action_queue`, ícono +) y **Edit** (`action_edit`). |
| **Add to queue** | Snackbar “Archivo(s) agregado a la cola de etiquetas pendientes”. La cola se persiste y aparece luego como filtro “Cola de etiquetas (N)” en Modos de lotes. |
| **Edit (multi)** | Abre `SongActivity` con encabezado “(multiple values)” y editor por lotes (no edición campo a campo por pista). |
| **Menú (hoja inferior)** | Preferencias · Preguntas frecuentes y ayuda · Contactar a soporte · **Escanear biblioteca** · **Funciones pagadas** · **Modos de lotes** · (en paisaje el último ítem queda tapado por la barra inferior; en retrato se accede bien). |
| **Funciones pagadas (`PurchaseActivity`)** | Dos compras: **Modos de lotes** (+ sin anuncios) y **Huellas digitales de audio** (+ sin anuncios), cada una con “APRENDER MÁS” y “COMPRA AHORA”. Logcat: `Billing response: 0`. |
| **Modos de lotes (`AutomaActivity`, “Etiquetado automático”)** | Spinner **Batch mode**: *Semi-automático* (redirige a la biblioteca y pulsa “aplicar” si la coincidencia es correcta) y *Completamente automático* (aplica si se alcanza cierto grado de similitud). Spinner **Filters**: *Todas las canciones* (etiqueta alfabéticamente todo el audio del dispositivo), *Falta la portada del álbum*, *Falta la etiqueta* (falta título, artista o álbum), y *Cola de etiquetas (N)* si hay pendientes. Checkbox “Incluir canciones que fueron previamente etiquetadas con AutomaTag”. Overflow: **Borrar cola**. El botón para arrancar es un **FAB sin texto/descripción accesible** (solo visible en la jerarquía de vistas). El layout trae además vistas ocultas `adCard`/`adCredits`/`batchProgress`/`watchAd` (ver anuncio para créditos de lote). |
| **Cola en ejecución (semi-automático)** | Muestra “CANCIÓN ACTUAL” (carátula, título, artista, álbum y ruta legacy `/storage/emulated/0/oldSdcard/Android/media/com.snaptube.premium/SnapTube Audio/…mp3`), “COINCIDENCIAS ENCONTRADAS” con estado “Buscando coincidencia…”, luego tarjetas horizontales de candidatos (título/artista/álbum/género) tocables para aplicar; contador `1 out of 1`; botón **SALTAR**. Al saltar: diálogo “Modo automático completado” + CONTINUAR → Inicio. |
| **Logcat del matching** | `startRead: content://media/external_primary/audio/media/…`; fallo de huella: `[ERROR] fingerprinting: java.lang.IllegalStateException: Expected BEGIN_OBJECT but was STRING at line 1 column 1 path $` en `services.MatchService`; luego el match textual (iTunes) devuelve resultado. |
| **Escanear biblioteca** | Diálogo de advertencia con barra de progreso y contador (“Currently scanned: 0” → “Media scanned: 4”) y CANCELAR. Por logcat: `ScannerService: send scan signal <ruta>` + `MediaScannerConnection: Scanned … to content://media/external_primary/audio/media/…`; recorre toda la almacenamiento compartida (incluye `Download`, `Ringtones`, etc.). Al cancelar, algunos escaneos ya encolados igual terminaron. |
| **Canción (`SongActivity`)** | Cabecera con carátula, título y artista; tarjeta “MEJOR COINCIDENCIA DE AUTOMATAG” con título/artista/álbum/género/año, “+ 6 campo de metadatos” y badge `itunes_badge` (fuente visible); tira “IMÁGENES DE PORTADA”; lista horizontal “COINCIDENCIAS ENCONTRADAS”; botón **TOCA PARA EDITAR MANUALMENTE**. |
| **Editor manual** | 16 campos con placeholder: Título, Artista, Nombre del álbum, Género, Número de la canción, Número de canciones, Número de disco, Total del disco, Letras, Comentarios, Álbum del artista, Compositor, Año, Compañía discográfica, Letrista, Derechos de autor. Artista y Género son autocompletables; Letras es multilínea (se precarga del tag embebido). “Hecho” guarda; atrás descarta. |
| **Overflow de canción** | Remover etiqueta · Eliminar portada · Agregar portada desde la galería · Pegar la URL de la portada · **Buscar carátula en la web** · Guardar portada en memoria · Borrar archivo · Reproducir. |
| **Buscar carátula en la web** | Diálogo “Vista previa web de la carátula” con instrucciones (copiar el enlace directo a la imagen con pulsación larga en la barra de direcciones, cerrar la página; si el enlace es válido, la portada se aplica automáticamente) y botón CANCELAR; abre un Chrome Custom Tab con búsqueda de imágenes en Google. |
| **Permiso SAF** | Al intentar acciones de escritura pide “Permiso de acceso al almacenamiento” y manda a DocumentsUI a conceder la carpeta indicando la ruta legacy `/oldSdcard/Android/media/com.snaptube.premium/SnapTube Audio/`. En el Poco el archivo real está en `/storage/emulated/0/.SnapTube Audio`; conceder esa carpeta en DocumentsUI (“USAR ESTA CARPETA” → “PERMITIR”) **no dejó el permiso persistente**: el diálogo volvió a aparecer en la acción siguiente. |
| **Preferencias** | Personalización (tema, página de inicio, filtros de carpeta, personalizar pantalla de edición manual con reordenamiento y checkboxes TITLE/ARTIST/ALBUM/GENRE/ALBUM_ARTIST/COMPOSER/YEAR/RECORD_LABEL/LYRICIST/COPYRIGHT) · Etiquetado (ID3 automático/v2.3/v2.4; redimensionar carátula 250–1000 px; autocompletar artistas/álbumes/géneros; modo de huellas: desactivada / siempre / último recurso; país de búsqueda) · Renombrado (auto-renombrado al editar; corregir extensión; patrones con tokens `%TITLE%`, `%ARTIST%`, `%ALBUM%`, `%ALBUM_ARTIST%`, `%TRACK_NUMBER%`, `%TRACK_TOTAL%`, `%DISC_NUMBER%`, `%DISC_TOTAL%`; ceros en pista: ninguno/uno/dos) · Notificaciones · Avanzado (logs, limpiar caché, traducciones faltantes, ID de usuario UUID). |
| **FAQ** | La FAQ de Batch modes explica: semi-automático aplica de a una canción con un toque; completamente automático hace dos pasos (primero empareja todas, después muestra la lista para marcar buenas/malas y recién ahí aplica). La FAQ de grupos específicos confirma el flujo selección múltiple → “Add to queue” → filtro “tag queue”. |

### 9.2 Hallazgos aprovechables

1. **Cola persistente + filtro “Cola de etiquetas (N)”**: separa “elegir canciones” de “ejecutar el lote”; se puede armar la cola en distintas sesiones y vaciarla con “Borrar cola”.
2. **Dos modos de lote reales**: semi-automático (cola 1 a 1, aplicar/saltar con contador) y completamente automático (match masivo → revisión humana → aplicación). El “grado de similitud” de AutomaTag es una caja negra; en un motor propio conviene exponer el score y el origen.
3. **Escaneo de biblioteca por MediaScanner** con progreso/cancelación y filtros de faltantes (portada / etiqueta).
4. **Matching**: huella primero (en la prueba falló por respuesta no-JSON del backend) y fallback a búsqueda textual; el badge de fuente (iTunes) se muestra en la UI.
5. **Edición manual rica** (16 campos, autocompletado, letras embebidas) y personalización de campos visibles; la edición múltiple abre un editor de valores “(multiple values)” en vez de obligar a abrir pista por pista.
6. **Portadas**: galería de imágenes online, URL manual, búsqueda web asistida y “guardar portada en memoria”; acciones destructivas (eliminar portada, borrar archivo, remover etiqueta) en el mismo menú.
7. **Permisos SAF por carpeta**: fricción real y bug de ruta legacy; para una app nueva conviene MediaStore + `createWriteRequest` y, si hay SAF, resolver rutas reales y persistir el permiso con `takePersistableUriPermission`.
8. **Deuda de accesibilidad**: el FAB de iniciar lote no tiene contentDescription y en paisaje el menú queda tapado por la barra inferior; el botón “COMPRA AHORA” y la tarjeta de anuncios no son un patrón a copiar.

---

## 10. Traducción a mejoras de TagFlow

| Hallazgo en AutomaTag | Lo que ya tiene TagFlow | Mejora concreta propuesta |
|---|---|---|
| Cola de etiquetas persistente + filtro “Cola (N)” | AutoFix en memoria por sesión; `BatchEditDialog` aplica un parche fijo a pistas seleccionadas | Cola de revisión persistente (Room) con estados pendiente/revisado/descartado y filtro “En cola”; botón “Limpiar cola”. |
| Lote semi-automático 1 a 1 | AutoFix corre y aplica sin revisión por pista | Modo “revisar coincidencias”: mostrar pista actual, candidato con score/fuente, Aplicar / Saltar / Detener, contador X de Y. |
| Lote completamente automático en 2 fases | AutoFix aplica solo si confianza ≥ 0.55 y completa campos vacíos | Fase 1: emparejar todo y guardar propuestas (sin escribir); fase 2: lista revisable con checkboxes y “Aplicar seleccionadas”. |
| Filtros: faltan portada / faltan tags | `LibraryFilter`: Todas / Con letra / Sin tags / Completos; no hay filtro por portada | Agregar presets de lote “Solo sin portada” y “Solo sin título/artista/álbum”. |
| Edición múltiple “(multiple values)” y 16 campos | 11 `TagField`; batch con un formulario por campo | Sumar campos que faltan (Compositor, Letrista, Copyright, Sello, Letras embebidas) y edición múltiple parcial con “dejar como está” por campo. |
| Letras embebidas editables y autocompletado de artista/género | Editor con letras LRC/texto y búsqueda online | Autocompletado de artista/género/álbum con datos de la biblioteca local; mostrar origen de letra. |
| Badge de fuente + lista de coincidencias | `OnlineMetadata` con `source` y confianza; candidatos de portada | Mostrar chip de fuente y score en cada candidato; permitir elegir entre varios matches de metadata, no solo el primero. |
| Renombrado por patrones + corrección de extensión | (no implementado en TagFlow) | Fase posterior (H3): renombrar con patrón y preview, con backup/undo; no bloquea el lote. |
| Portada por URL y búsqueda web | Galería de candidatos iTunes | Agregar pegar URL de imagen y validación MIME/tamaño; mantener crédito de fuente. |
| Escaneo con MediaScanner y progreso | Repositorio MediaStore + refresh | Refrescar con `MediaScannerConnection` tras escribir y mostrar progreso/cancelar en el escaneo. |
| Permisos SAF por carpeta con ruta legacy | `MediaStoreWritePermission` + `createWriteRequest` | Mantener MediaStore como vía principal; si se agrega SAF, persistir URI y nunca confiar en rutas hardcodeadas. |
| FAB de iniciar lote sin etiqueta y menú tapado en paisaje | UI Compose con Material 3 | Todo botón con `contentDescription`; probar landscape y tamaños chicos antes de cerrar. |

**Siguiente paso sugerido en TagFlow (prioridad):** implementar la cola de revisión persistente con los dos modos de lote (semi y full con revisión), reutilizando `AutoFixEngine` como generador de propuestas sin escribir, y recién después aplicar en bloque con permiso `createWriteRequest`. Requiere migración Room (hoy TagFlow está en versión 3; ver `TagFlowDatabase.kt`).
