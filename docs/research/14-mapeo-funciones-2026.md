# Mapeo de funciones e investigación — 31-dic-2026

> Documento vivo de investigación. No es evidencia de implementación ni de validación en dispositivo. Las reglas de privacidad y flavors de `PROJECT_RULES.md` mandan.

## 1. Google Drive para música en la nube

**Estado en el código:** `DriveModeActivity` sigue siendo modo de conducción. El conector está en `DriveCloudActivity` + `GoogleDriveOAuthService` + `DriveCloudApiClient`: OAuth Authorization Code + PKCE con scope mínimo `drive.file`, tokens cifrados en Android Keystore, carpeta propia, upload resumible con SHA-256 y descarga a SAF con `.part`, verificación de tamaño/hash y rename posterior. Solo se suben o descargan archivos públicos elegidos; el baúl queda excluido. Las operaciones reales requieren `RETRO_DRIVE_CLIENT_ID` o un cliente Google compatible y validación con la cuenta del usuario.

**Referencia oficial:** [Drive API scopes](https://developers.google.com/workspace/drive/api/guides/api-specific-auth), [upload file data](https://developers.google.com/drive/api/guides/manage-uploads) y [OAuth scopes](https://developers.google.com/identity/protocols/oauth2/scopes).

**Ruta viable:** proyecto Google Cloud + OAuth Authorization Code with PKCE, scope mínimo `drive.file`, tokens en Android Keystore, consentimiento explícito y carga resumible. Primero biblioteca pública seleccionada por el usuario; el baúl queda excluido de cualquier conector, prompt o exportación remota. No solicitar scope amplio si no hace falta.

**Pendiente:** registro de la app, redirect, scopes reales, pruebas de subida y descarga con cuenta y revisión de cuota. El código está cableado, pero no se marca como validación externa hasta ejecutarlo con credenciales reales.

## 2. Jam y transferencia entre dispositivos

**Estado en el código:** `JamActivity` implementa emparejamiento con dispositivos Bluetooth conocidos y transferencia RFCOMM entre instalaciones. El protocolo versionado incluye token efímero, manifiesto sin rutas, frames acotados, SHA-256, consentimiento, cancelación, destino SAF y playlist de coincidencias públicas. QR y Wi-Fi Direct no están implementados en esta tanda; la validación real requiere dos teléfonos.

**Referencia oficial:** [Spotify Jam](https://support.spotify.com/dj-en/article/jam/) documenta QR, enlace y proximidad Bluetooth/Wi-Fi; [Android Bluetooth](https://developer.android.com/guide/topics/connectivity/bluetooth) y [transferencia Bluetooth](https://developer.android.com/develop/connectivity/bluetooth/transfer-data) documentan sockets RFCOMM.

**Diseño recomendado:** un QR sólo transporta un token efímero de emparejamiento, nunca títulos, rutas ni contenido del baúl. La transferencia de archivos requiere consentimiento de ambos lados, hashes SHA-256, límites de tamaño, cancelación y destino SAF. Wi-Fi puede ser una capa local posterior; no se abrirá un servidor público ni se expondrá un recurso del sandbox.

**Pendiente:** pruebas con dos teléfonos, permisos Bluetooth cerca/dispositivo y definición de qué estadísticas se combinan. La mezcla biblioteca/baúl desbloqueada no se comparte; la playlist Jam usa sólo coincidencias públicas.

## 3. Fortalezas de servicios de streaming

| Servicio | Referencia | Aprendizaje viable para Retro |
|---|---|---|
| Spotify | [DJ](https://support.spotify.com/jm/article/dj/) y [Jam](https://support.spotify.com/dj-en/article/jam/) | DJ conversacional, sesiones compartidas y invitación por QR/proximidad. La base local del asistente ya existe; Jam requiere protocolo propio. |
| TIDAL | [Sound Quality](https://tidal.com/sound-quality) y [HiRes FLAC](https://support.tidal.com/hc/en-us/articles/17412130162961-HiRes-FLAC-audio) | Calidad de audio como diferenciador: perfiles de salida y validación de formatos, sin prometer Hi-Res si el dispositivo no lo soporta. |
| Deezer | [Features](https://www.deezer.com/explore/en-us/features/) y [SongCatcher](https://www.deezer.com/explore/en-us/features/songcatcher/) | Flow por estado de ánimo y reconocimiento de canciones; ya hay motor local de humor y identificación por huella, con providers separados. |

No se copian APIs no oficiales ni se descargan streams de servicios sin autorización.

## 4. Ecualizador interno

**Estado actual:** `NavigationUtil.openEqualizer` abre `InternalAudioEffectsActivity`, con EQ interno, 8 presets, bandas, persistencia y fallback al panel del sistema. `EqualizerBarsView` sigue siendo una animación decorativa, no procesa audio. La regla 21 queda cubierta por código; la validación de efectos reales requiere dispositivo.

**Referencia oficial:** [Android Equalizer](https://developer.android.com/reference/android/media/audiofx/Equalizer) y [DynamicsProcessing](https://developer.android.com/reference/android/media/audiofx/DynamicsProcessing).

**Alcance implementado:** presets Dance/Flat/Folk/Heavy metal/Hip-hop/Jazz/Pop/Rock, bandas, guardado local, limitador con umbral/ratio/attack/release/makeup gain y fallback al panel del sistema. `DynamicsProcessing` está aislado en `PlatformDynamicsController` y requiere API 28; en API 24–27 la pantalla deshabilita la dinámica y muestra un mensaje explícito. El controller libera efectos y pausa el visualizador cuando la fuente es privada. Falta validar el procesamiento real en dispositivo.

## 5. Visualizador de ondas

**Estado actual:** `InternalAudioEffectsController` conecta `android.media.audiofx.Visualizer` con waveform y FFT, y `WaveformVisualizerView` dibuja los datos reales. `EqualizerBarsView` sigue siendo decorativo. El visualizador real se pausa para contenido del baúl y se libera con el lifecycle.

**Referencia oficial:** [Android Visualizer](https://developer.android.com/reference/android/media/audiofx/Visualizer) documenta waveform y FFT.

**Alcance implementado:** visualizador opt-in con modos onda/FFT, colores `ACCENT`/`CYAN`/`MAGENTA`/`AMBER`, intensidad persistente, lifecycle seguro y release en `onDestroy`. No captura ni publica metadatos del baúl; si la fuente es privada, desactiva el visualizador real. Falta validar la señal y los estilos en dispositivo.

## 6. Orden de trabajo

1. EQ, dinámica y visualizador: implementados con tests puros; validación de audio y estilos en dispositivo pendiente.
2. Drive: código OAuth/upload/descarga implementado; pruebas con credenciales y cuenta real pendientes.
3. Jam/transferencia: protocolo y Bluetooth implementados; prueba con dos dispositivos pendiente.
4. strengths de streaming: incorporar sólo funciones viables y licenciadas, sin copiar código ni bypass.

## 7. DJ y asistente

**Estado en el código:** `DjAssistantCommandParser`, `DjContextualCommandParser`, `DjContextualLibraryPlanner` y `MusicToolsLauncher` comparten comandos contextuales, navegación y herramientas entre `DjSessionActivity` y `DjAssistantActivity`. `65af3a3` reenvía los comandos de voz no resueltos por la sesión y los textos libres/no reconocidos; `ac28087` mejora el feedback de comandos desconocidos. Las pantallas visuales permanecen separadas: una unificación integral de interfaces es un rediseño grande que requiere plan, priorización y confirmación. El baúl sigue excluido de prompts cloud y de las superficies públicas.
