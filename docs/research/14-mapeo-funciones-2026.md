# Mapeo de funciones e investigación — 31-dic-2026

> Documento vivo de investigación. No es evidencia de implementación ni de validación en dispositivo. Las reglas de privacidad y flavors de `PROJECT_RULES.md` mandan.

## 1. Google Drive para música en la nube

**Estado en el código:** `DriveModeActivity` es una pantalla de modo de conducción, no un conector de Google Drive. Ya existe infraestructura OAuth Google/PKCE para YouTube Data API, pero su scope no autoriza Drive. No hay subida/descarga de canciones a Drive implementada.

**Referencia oficial:** [Drive API scopes](https://developers.google.com/workspace/drive/api/guides/api-specific-auth), [upload file data](https://developers.google.com/drive/api/guides/manage-uploads) y [OAuth scopes](https://developers.google.com/identity/protocols/oauth2/scopes).

**Ruta viable:** proyecto Google Cloud + OAuth Authorization Code with PKCE, scope mínimo `drive.file`, tokens en Android Keystore, consentimiento explícito y carga resumible. Primero biblioteca pública seleccionada por el usuario; el baúl queda excluido de cualquier conector, prompt o exportación remota. No solicitar scope amplio si no hace falta.

**Pendiente:** registro de la app, redirect, scopes reales, pruebas de subida/descarga y revisión de cuota. No se implementa como una simple variable de entorno sin esos pasos.

## 2. Jam y transferencia entre dispositivos

**Estado en el código:** no hay descubrimiento de pares, QR de emparejamiento, RFCOMM, Wi-Fi Direct ni transferencia de archivos entre instalaciones. Bluetooth actual se usa para detectar altavoces A2DP, no para transferir música.

**Referencia oficial:** [Spotify Jam](https://support.spotify.com/dj-en/article/jam/) documenta QR, enlace y proximidad Bluetooth/Wi-Fi; [Android Bluetooth](https://developer.android.com/guide/topics/connectivity/bluetooth) y [transferencia Bluetooth](https://developer.android.com/develop/connectivity/bluetooth/transfer-data) documentan sockets RFCOMM.

**Diseño recomendado:** un QR sólo transporta un token efímero de emparejamiento, nunca títulos, rutas ni contenido del baúl. La transferencia de archivos requiere consentimiento de ambos lados, hashes SHA-256, límites de tamaño, cancelación y destino SAF. Wi-Fi puede ser una capa local posterior; no se abrirá un servidor público ni se expondrá un recurso del sandbox.

**Pendiente:** protocolo versiónado, permisos Bluetooth cerca/dispositivo, pruebas con dos teléfonos y definición de qué estadísticas se combinan. La mezcla biblioteca/baúl desbloqueada no se comparte.

## 3. Fortalezas de servicios de streaming

| Servicio | Referencia | Aprendizaje viable para Retro |
|---|---|---|
| Spotify | [DJ](https://support.spotify.com/jm/article/dj/) y [Jam](https://support.spotify.com/dj-en/article/jam/) | DJ conversacional, sesiones compartidas y invitación por QR/proximidad. La base local del asistente ya existe; Jam requiere protocolo propio. |
| TIDAL | [Sound Quality](https://tidal.com/sound-quality) y [HiRes FLAC](https://support.tidal.com/hc/en-us/articles/17412130162961-HiRes-FLAC-audio) | Calidad de audio como diferenciador: perfiles de salida y validación de formatos, sin prometer Hi-Res si el dispositivo no lo soporta. |
| Deezer | [Features](https://www.deezer.com/explore/en-us/features/) y [SongCatcher](https://www.deezer.com/explore/en-us/features/songcatcher/) | Flow por estado de ánimo y reconocimiento de canciones; ya hay motor local de humor y identificación por huella, con providers separados. |

No se copian APIs no oficiales ni se descargan streams de servicios sin autorización.

## 4. Ecualizador interno

**Estado actual:** `NavigationUtil.openEqualizer` abre el ecualizador del sistema. `EqualizerBarsView` es una animación decorativa, no procesa audio. La regla 21 reabre el EQ interno.

**Referencia oficial:** [Android Equalizer](https://developer.android.com/reference/android/media/audiofx/Equalizer) y [DynamicsProcessing](https://developer.android.com/reference/android/media/audiofx/DynamicsProcessing).

**Alcance propuesto:** presets Dance/Flat/Folk/Heavy metal/Hip-hop/Jazz/Pop/Rock inspirados en las imágenes aportadas, bandas y preamp, guardado local y fallback al panel del sistema. Compresión/limitador sólo tras investigar `DynamicsProcessing` y probar en dispositivo. Requiere permiso de efecto de audio cuando corresponda, release del efecto y pruebas de no interferencia con vault playback.

## 5. Visualizador de ondas

**Estado actual:** existe `EqualizerBarsView` con ondas sintéticas para la UI, pero no hay `Visualizer` conectado al audio real.

**Referencia oficial:** [Android Visualizer](https://developer.android.com/reference/android/media/audiofx/Visualizer) documenta waveform y FFT.

**Alcance propuesto:** visualizador opt-in con modos onda/FFT, colores y intensidad, lifecycle seguro y release en `onDestroy`. No capturar ni publicar metadatos del baúl; si la fuente es privada, mostrar sólo una animación genérica o desactivar el visualizador real.

## 6. Orden de trabajo

1. EQ y visualizador: implementación acotada con tests puros de presets/estado y validación en dispositivo.
2. Drive: investigación y plan de OAuth antes de código remoto.
3. Jam/transferencia: protocolo y pruebas con dos dispositivos antes de una feature PR grande.
4. strengths de streaming: incorporar sólo funciones viables y licenciadas, sin copiar código ni bypass.
