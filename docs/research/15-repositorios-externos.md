# Catálogo de repositorios externos evaluados

**Fecha de investigación:** 1-ene-2027 · **Actualización de implementación:** 2-ene-2027 · **Rama:** `vibe/dj-features-0cc467`
**Alcance:** los 17 enlaces enviados por el usuario, con nombre real, licencia, arquitectura, uso posible en RetroMusic y decisión de integración.

> Este documento es investigación, no evidencia de validación externa. No se copió código de estos repositorios al APK. Las integraciones deben usar APIs oficiales, consentimiento del usuario, rate limits y las reglas de privacidad del baúl. Los enlaces se incluyen textualmente porque se solicitaron para compartir el catálogo con otros agentes.

## Resumen de decisiones

| Grupo | Repositorios | Decisión |
|---|---|---|
| Transferencia y sesiones | CimBar, Unison | CimBar como referencia para transferencia offline de archivos pequeños; Unison sólo como referencia de sesiones compartidas. No se copian APIs privadas de YouTube Music. |
| Reproductor y estética | CyberJuke | Referencia de UX, cola, letras y temas. No se importa el reproductor ni su ruta de YouTube. |
| IA y voz | Lumo, Marmalade TTS | Lumo es un wrapper WebView de una IA cloud, no un motor local. Marmalade puede evaluarse como motor TTS del sistema, pero requiere auditoría de binarios/modelos y prueba en dispositivo. |
| Descarga de playlists/audio | Spotify Playlist Downloader | **Descartado para integración directa:** scrapea Spotify y obtiene audio de YouTube Music sin la API oficial. Se conserva la importación de metadatos mediante OAuth oficial ya implementada. |
| Metadatos y descubrimiento | MusicSearch, nusic | **Implementable con APIs públicas:** búsqueda de artistas/álbumes y radar de lanzamientos con MusicBrainz. Se implementó una versión aditiva propia. |
| Identificación de audio | Audile, NicotinD | Audile es referencia de UX y proveedores; la ruta oficial AudD ya existe. NicotinD es AGPL y contiene adquisición P2P/streaming: no se copia. |
| Baúl cifrado | VaultExplorer | Referencia de formatos y privacidad local. No se reemplaza el cifrado propio ni se integra un motor nativo sin auditoría y tests de seguridad. |
| Bluetooth y audio | Codecobo | Implementada una versión original de solo lectura con `AudioManager`/`AudioDeviceInfo`: dispositivos, sample rates, canales y encodings. El control LDAC/LHDC, perfiles avanzados y Shizuku quedan bloqueados hasta validación de APIs y hardware. |
| Tags, portadas y letras | Flac-R y plugins Vanilla Music | Buena referencia de edición por lotes y plugins. Retro ya tiene editor, LRCLIB, Cover Art Archive, Deezer/iTunes y AcoustID; se reutilizan esas rutas en vez de duplicarlas. |

## Fichas por repositorio

### 1. CimBar — transferencia de archivos mediante códigos de color

- **URL textual:** https://github.com/mezinster/cimbar
- **Nombre real:** CimBar / CimBar Scanner. No es “TheMnemosyneBar” ni un QR convencional.
- **Licencia:** MIT (código); la aplicación web también documenta componentes LGPL/BSD para decodificación HEIC.
- **Qué hace:** codifica archivos en GIF animado con matrices de colores y formas; la aplicación Android es Flutter y puede escanear en vivo, desde fotos o GIF. Permite compresión y cifrado AES-256-GCM opcional, con frames de reparación.
- **Uso propuesto en RetroMusic:** transferencia offline de playlists, manifiestos y archivos pequeños entre dispositivos con consentimiento. Para canciones enteras es poco práctico por la cantidad de frames; Jam/Bluetooth o SAF siguen siendo mejores para audio.
- **Compatibilidad e integración:** el formato CimBar-XL es independiente y no compatible con libcimbar/CFC. Una integración nativa Java/Kotlin requeriría portar el formato, renderizado, cámara y pruebas de recuperación; no es una integración lista para usar directamente. Como primera etapa se recomienda QR sólo para un token efímero de emparejamiento Jam, nunca metadatos del baúl.
- **Decisión:** referencia para transferencia offline; no se integró el código Flutter.

### 2. CyberJuke — reproductor con estética retro y backend Cyberspace

- **URL textual:** https://github.com/IamAndelib/CyberJuke
- **Nombre real:** CyberJuke, no “CyberDuck”.
- **Licencia:** GPL-3.0.
- **Qué hace:** reproductor Android para el Jukebox de Cyberspace, con descubrimiento por personas, artistas, géneros, cola, autoplay, letras sincronizadas, biblioteca local y ocho temas retro. Desde 1.8.3 el Jukebox requiere cuenta y API oficial.
- **Uso propuesto:** referencia de UX para cola, autoplay, letras y temas; eventual conector oficial de Cyberspace si el usuario crea cuenta y acepta sus términos.
- **Compatibilidad e integración:** es una app Android completa, no una biblioteca. Su README admite que la reproducción mediante YouTube/NewPipe puede contravenir los términos de YouTube. No se copia esa ruta ni se replica la estética base de Retro.
- **Decisión:** referencia de diseño y eventual API oficial; código y reproducción YouTube excluidos.

### 3. Lumo Android — wrapper de una IA cloud de Proton

- **URL textual:** https://github.com/ProtonLumo/android-lumo
- **Nombre real:** Lumo Android App.
- **Licencia:** GPL-3.0.
- **Qué hace:** aplicación Android Kotlin/Compose que muestra la aplicación web de Lumo en WebView, con entrada de voz, verificaciones de red y variantes GMS/noGMS. No es un modelo local ni una biblioteca de inferencia.
- **Uso propuesto:** referencia de entrada de voz y experiencias de asistente; no enviar metadatos del baúl ni contenido privado a Lumo o a otro LLM cloud.
- **Compatibilidad e integración:** el backend está en la web de Proton y requiere cuenta/suscripción según el servicio. Copiar el wrapper no aporta comandos DJ locales. Se puede evaluar un enlace externo explícito, pero no se integró.
- **Decisión:** referencia de UX; no se usa como motor del DJ.

### 4. Spotify Playlist Downloader — descarga de playlists y audio

- **URL textual:** https://github.com/supersu-man/spotify-playlist-downloader
- **Nombre real:** Spotify Playlist Downloader.
- **Licencia:** MIT.
- **Qué hace:** scrapea metadatos de playlists de Spotify sin API ni login, busca audio en YouTube Music con NewPipe Extractor, usa FFmpeg para etiquetar/convertir y guarda archivos en SAF.
- **Uso propuesto:** el caso de uso sería importar playlists y obtener audio local; sin embargo, el mecanismo no es apto para este proyecto.
- **Compatibilidad e integración:** scrapeo sin API oficial, fuentes de audio no autorizadas y posible infracción de términos de Spotify/YouTube. Las reglas del repo prohíben bypass de anti-bot, PoToken, cuotas y cookies no autorizadas, y no agregan descarga/streaming de música.
- **Alternativa segura ya existente:** `SpotifyOAuthService`, `SpotifyWebApi`, `SpotifyImportProtocol` y `SpotifyAccountUi` importan metadatos mediante OAuth oficial con confirmación local. No se descarga audio.
- **Decisión:** **descartado para integración directa**; se mantiene la alternativa oficial de metadatos.

### 5. MusicSearch — navegador de MusicBrainz

- **URL textual:** https://github.com/lydavid/MusicSearch
- **Nombre real:** MusicSearch.
- **Licencia:** Apache-2.0 según la ficha de F-Droid; el repo no expone un `LICENSE` en las rutas revisadas, por lo que cualquier copia literal requiere verificar el archivo de licencia antes de adoptarlo.
- **Qué hace:** navegador multiplataforma de canciones, artistas, release groups y otros objetos de la API de MusicBrainz; no es un reproductor.
- **Uso propuesto:** búsqueda y enriquecimiento de artistas/álbumes, descubrimiento de lanzamientos y enlace con el radar de artistas de la biblioteca.
- **Compatibilidad e integración:** la API MusicBrainz ya está usada por Retro con rate limiting de aproximadamente 1 req/s. Se puede implementar una capa propia sin copiar la app; cualquier reutilización de código exige revisar la licencia completa y las dependencias.
- **Decisión:** **reutilizable como referencia y API pública**; el radar se implementó con servicios propios.

### 6. Audile — reconocimiento de música con varios proveedores

- **URL textual:** https://github.com/AudileTeam/Audile
- **Nombre real:** Audile (no “Audials”).
- **Licencia:** GPL-3.0-or-later (`LICENSE.md`).
- **Qué hace:** identifica canciones con AudD, ACRCloud y Shazam; usa Odesli para enlaces, permite micrófono o audio del dispositivo, reconocimiento en segundo plano, letras y biblioteca de resultados.
- **Uso propuesto:** referencia de UX para consentimiento, captura, cola de reconocimiento y presentación de resultados; eventual proveedor ACRCloud oficial con credenciales del usuario.
- **Compatibilidad e integración:** Retro ya tiene AudD opt-in y AcoustID legado. No se debe sustituir silenciosamente reconocimiento por audio por búsqueda textual. Shazam no debe copiarse como API privada; micrófono y `AudioPlaybackCapture` requieren flujos y consentimientos separados.
- **Decisión:** referencia de UX y proveedores oficiales; no se duplicó el reconocedor existente.

### 7. Marmalade TTS — síntesis de voz offline para Android

- **URL textual:** https://github.com/maxwhipw/marmalade-tts-android
- **Nombre real:** Marmalade TTS.
- **Licencia:** código fuente Apache-2.0; el APK distribuido es GPL-3.0-or-later porque compila espeak-ng. Los modelos y datos tienen licencias propias.
- **Qué hace:** motor TTS neuronal offline que se registra como motor del sistema Android, con voces, efectos, aliases por app y opciones cloud opcionales. Los modelos se descargan por opt-in desde releases.
- **Uso propuesto:** alternativa de voz para las notas del DJ, además de Piper y del TTS del sistema.
- **Compatibilidad e integración:** no es una biblioteca que se pueda pegar directamente en `TtsEngine`. Se puede seleccionar como motor del sistema desde Ajustes de Android o auditar su JNI/modelos para una integración nativa. Los binarios y modelos exigen revisión de licencias y validación real en dispositivo.
- **Decisión:** alternativa a evaluar; no se afirma voz neuronal validada ni se agregaron binarios.

### 8. NicotinD — servidor musical con búsqueda y adquisición

- **URL textual:** https://github.com/kevinch3/NicotinD
- **Nombre real:** NicotinD (no “Nicotine-D” como biblioteca de huellas).
- **Licencia:** AGPL-3.0-only.
- **Qué hace:** servidor self-hosted que escanea, transmite y enriquece bibliotecas; combina búsqueda propia con Soulseek/slskd, YouTube, Spotify y archive.org.
- **Uso propuesto:** referencia de búsqueda unificada y enriquecimiento de biblioteca.
- **Compatibilidad e integración:** AGPL impone copyleft de red y la adquisición P2P/streaming no es compatible con las restricciones del proyecto. No se copia código ni se automatiza descarga de contenido.
- **Alternativa:** MusicBrainz + AcoustID + los proveedores oficiales ya presentes.
- **Decisión:** **descartado para copia/integración**; sólo referencia conceptual.

### 9. Unison — escucha sincronizada entre dispositivos

- **URL textual:** https://github.com/LuckyTheCookie/unison
- **Nombre real:** Unison.
- **Licencia:** GPL-3.0.
- **Qué hace:** reproductor multiplataforma para escuchar la misma música en varios teléfonos, con archivo compartido, letras sincronizadas, Deezer, cuentas/sincronización Supabase y Android/Kotlin/Compose/Media3/Room/InnerTubeX.
- **Uso propuesto:** referencia de sesiones Jam compartidas, letras sincronizadas y sincronización de posición.
- **Compatibilidad e integración:** su README declara uso de API privada de YouTube Music que puede contravenir sus términos y descargas offline. No se copian esa API, Supabase ni el downloader. Una versión local de Jam podría reutilizar el concepto de token efímero y consentimiento, pero requiere protocolo y pruebas con dos dispositivos.
- **Decisión:** referencia de sesiones compartidas; APIs privadas y descargas excluidas.

### 10. VaultExplorer — contenedores cifrados

- **URL textual:** https://github.com/R0b0To/VaultExplorer
- **Nombre real:** VaultExplorer.
- **Licencia:** GPL-3.0.
- **Qué hace:** app Flutter con motor nativo C++ para montar y gestionar contenedores VeraCrypt, LUKS, BitLocker, VHD/VHDX, Cryptomator, gocryptfs y CryFS; descifrado local y sin permiso de internet.
- **Uso propuesto:** referencia para importar/exportar contenedores cifrados y mejorar la privacidad del baúl.
- **Compatibilidad e integración:** es una superficie criptográfica compleja con NDK, formatos y riesgo de pérdida de datos. Retro ya tiene baúl propio AES-GCM/Keystore y backup `.rmvault`; no se reemplaza con código nativo sin auditoría, tests de seguridad y validación en dispositivo.
- **Decisión:** referencia de formatos y privacidad; integración nativa bloqueada hasta auditoría específica.

### 11. Codecobo — configuración de audio Bluetooth

- **URL textual:** https://github.com/myuverr/codecobo
- **Nombre real:** Codecobo (el usuario lo describió como “Adjust Bluetooth”).
- **Licencia:** MPL-2.0.
- **Qué hace:** aplica y guarda perfiles de codec, sample rate, bit depth y calidad LDAC/LHDC por dispositivo A2DP; requiere Android 13+ y Shizuku sólo para algunas funciones como volumen absoluto.
- **Uso propuesto:** pantalla de calidad de salida y perfiles por auriculares/altavoz, restauración al reconectar.
- **Compatibilidad e integración:** se implementó `AudioOutputActivity` con APIs públicas `AudioManager` y `AudioDeviceInfo`: lista dispositivos de salida, muestra nombre/tipo, sample rates, canales y encodings, y se actualiza con `AudioDeviceCallback`. No guarda ni muestra direcciones Bluetooth y no modifica la salida. El codec LDAC/LHDC, bit depth, perfiles avanzados y Shizuku requieren APIs del sistema o hardware específico y quedan fuera de esta versión.
- **Decisión:** **implementada como lectura de solo lectura**, con acceso desde Home y Ajustes avanzados. Requiere validación en hardware; no se copió código MPL-2.0 ni se promete control completo.

### 12. Flac-R — editor local de tags y carátulas

- **URL textual:** https://github.com/resurrectdev1/Flac-R
- **Nombre real:** Flac-R.
- **Licencia:** GPL-3.0.
- **Qué hace:** editor de biblioteca local para MP3, FLAC, M4A, OGG, Opus y AAC; edición individual/lote, carátulas embebidas y organización de archivos.
- **Uso propuesto:** referencia de preview, edición por lotes, carátulas y undo.
- **Compatibilidad e integración:** Retro ya tiene `TagWriter`, editors individual/lote, snapshots, undo, SAF y backup. Copiar otra app completa duplicaría lógica y riesgos de escritura.
- **Decisión:** referencia de UX y casos de formato; no se duplicó el editor existente.

### 13. nusic — lanzamientos nuevos de artistas

- **URL textual:** https://github.com/schnatterer/nusic
- **Nombre real:** nusic (“your new music”).
- **Licencia:** GPL-3.0 (F-Droid indica GPL-3.0-only; `LICENSE.txt`).
- **Qué hace:** consulta MusicBrainz para avisar de nuevos álbumes de los artistas de la biblioteca, sin cuenta. El último commit revisado es de 2022 y el proyecto está modularizado en Java/Gradle.
- **Uso propuesto:** radar de lanzamientos de artistas locales, con selección manual, cache, rate limiting y exclusión del baúl.
- **Compatibilidad e integración:** la idea es viable con la API pública y los clientes existentes, pero el código viejo no se copió. La implementación nueva usa servicios propios y tests puros.
- **Decisión:** **inspiración implementada como `ReleaseRadarActivity`**; requiere validación de red y dispositivo.

### 14. Vanilla Music Lyrics Search — plugin de letras

- **URL textual:** https://github.com/vanilla-music/vanilla-music-lyrics-search
- **Nombre real:** Vanilla Music Player Lyrics Search plugin.
- **Licencia:** GPL-3.0-or-later.
- **Qué hace:** plugin antiguo para Vanilla Music que busca letras en lyrics.wikia.com y puede leer/escribir letras en tags.
- **Uso propuesto:** referencia de provider de letras y integración con editor de tags.
- **Compatibilidad e integración:** requiere Vanilla Music y es de 2020; Retro ya usa LRCLIB como primario y NetEase como fallback opt-in. No se agrega lyrics.wikia como proveedor predeterminado sin revisar disponibilidad y términos.
- **Decisión:** referencia de arquitectura; no se copió el plugin.

### 15. Vanilla Music Cover Fetch — plugin de portadas

- **URL textual:** https://github.com/vanilla-music/vanilla-music-cover-fetch
- **Nombre real:** Vanilla Music Player Cover Fetch plugin.
- **Licencia:** GPL-3.0-or-later.
- **Qué hace:** obtiene artwork de MusicBrainz por artista/álbum y puede escribirlo en tags mediante el plugin de edición.
- **Uso propuesto:** referencia de fallback de portadas y escritura confirmada.
- **Compatibilidad e integración:** Retro ya prioriza Cover Art Archive para el release exacto y luego Deezer/iTunes; Fanart.tv/TheAudioDB cubre arte de artista. No hace falta duplicar el plugin.
- **Decisión:** referencia; se conserva la cadena de portadas existente.

### 16. Vanilla Music Tag Editor — plugin de edición de tags

- **URL textual:** https://github.com/vanilla-music/vanilla-music-tag-editor
- **Nombre real:** Vanilla Music player Tag Editor plugin.
- **Licencia:** GPL-3.0-or-later.
- **Qué hace:** editor liviano para MP3, M4A, OGG y FLAC, con campos personalizados, letras y track number; requiere Vanilla Music y tiene trabajo en intents personalizados.
- **Uso propuesto:** referencia de campos y plugin de tags.
- **Compatibilidad e integración:** el editor actual de Retro es más completo y ya incluye preview, undo, SAF y backups. No se adoptó el plugin antiguo.
- **Decisión:** referencia histórica; no integrada.

### 17. Vanilla Music Metadata Fetch — plugin de metadatos y huellas

- **URL textual:** https://github.com/vanilla-music/vanilla-music-metadata-fetch
- **Nombre real:** Vanilla Music player Metadata Fetch plugin.
- **Licencia:** GPL-3.0-or-later.
- **Qué hace:** plugin de 2020 que obtiene metadatos de MP3/OGG/FLAC, portada y escritura mediante Tag Editor; sus topics incluyen AcoustID/fingerprinting. Documenta un problema en x86.
- **Uso propuesto:** referencia de pipeline AcoustID → metadatos → portada → tags.
- **Compatibilidad e integración:** Retro ya tiene `IdentifyRepository`, AudD/AcoustID, `MetadataRepository` y guards de baúl. El plugin está desactualizado y no debe reemplazar el reconocimiento por audio por coincidencias textuales.
- **Decisión:** referencia histórica; no integrado.

## Mapa de implementación priorizada

1. **Radar de lanzamientos (implementación original agregada en `ddee7f2`):** selección de hasta 10 artistas públicos de la biblioteca, opt-in y confirmación antes de consultar MusicBrainz, rate limiting, filtro de fechas completas de los últimos 30 días, resultados ordenados y enlaces externos a MusicBrainz. El baúl se filtra también en el repositorio antes de cualquier llamada. La verificación completa conocida corresponde a `38f1aa7` (1.359 pruebas fdroid / 1.434 normal, assemble y lint de ambas variantes en verde con 0 errores de lint); faltan CI del HEAD actual, consulta de red real y validación en dispositivo.
2. **QR efímero para Jam (propuesta, no implementado):** token de emparejamiento, no títulos/rutas/archivos ni contenido del baúl. Requiere una biblioteca QR aprobada por las reglas del proyecto, protocolo propio y prueba con dos dispositivos; CimBar no se copió.
3. **Proveedores oficiales adicionales:** ACRCloud u otros proveedores de reconocimiento sólo con credenciales del usuario, consentimiento y términos revisados. AudD ya existe.
4. **Salida de audio de solo lectura (implementada en `67433db`):** `AudioOutputActivity` usa APIs públicas para listar dispositivos y capacidades, con callback de cambios y acceso desde Home/Ajustes. La verificación completa conocida corresponde a `38f1aa7` (1.359 pruebas fdroid / 1.434 normal, assemble y lint en verde). Falta validación en hardware y CI del HEAD actual; LDAC/LHDC, bit depth, perfiles avanzados y Shizuku siguen bloqueados.
5. **TTS Marmalade (evaluación):** selector de motor del sistema o auditoría de JNI/modelos; no se declara implementación sin prueba de voz real.
6. **VaultExplorer (auditoría separada):** sólo después de definir formatos compatibles, riesgo de pérdida de datos, NDK, pruebas criptográficas y restauración.

## Reglas aplicadas al catálogo

- No se copió código de repos AGPL ni de APIs privadas.
- No se implementó descarga no autorizada de Spotify/YouTube ni bypass de anti-bot, PoToken, cuotas o cookies.
- El baúl nunca se envía a MusicBrainz, LRCLIB, AudD, LLM cloud, exports públicos o conectores remotos.
- Las operaciones de tags/archivos conservan preview, confirmación, backup/undo y protección de originales.
- GPL/MPL/Apache requieren atribución y revisión de dependencias antes de copiar código literal; la implementación nueva es original y usa APIs públicas.
