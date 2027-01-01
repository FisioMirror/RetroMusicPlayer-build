# Sesión 1-ene-2027 — Pase UI/UX 2 (`vibe/ui-ux-polish`)

Base: `788b26e` (sincronización fast-forward con `vibe/dj-features-0cc467`, que quedó intacta en ese commit).
Commit del pase: `1b5328f` (worktree `/public/projects/RetroMusicPlayer-uiux`; push a `build/vibe/ui-ux-polish`).

## Reglas aplicadas
- Sin degradados, sin emojis, sin neón ni morados: todo color sale de `ThemeStore.accentColor` mezclado en sólido con la superficie del tema (`UiPalette`/`DjPalette`, semánticos `UiTones`).
- Motion con `ViewPropertyAnimator`/`ObjectAnimator` y vistas custom, siempre respetando `motionEnabled()` (`MotionPreferences.shouldReduceMotion`); minSdk 24; sin librerías nuevas.
- Sin tocar lógica de baúl, OAuth, SAF, cola de descargas ni privacidad.

## Nuevo / modificado
- `extensions/UiFx.kt`: `applySectionCard`, `applyInsetPanel`, `applyIconBadge`, `applyAccentTint`, `applyAccentSwitch`, `applyFieldStyle`, `staggerChildrenIn`, `setVisibleAnimated`.
- `views/WaveformVisualizerView.kt`: FFT espejado con barras redondeadas y picos con decay, waveform suave con reflejo, retícula guía, estado vacío, interpolación animada sólo con movimiento habilitado y limpieza en `onDetachedFromWindow`.
- `InternalAudioEffectsActivity` + `activity_internal_audio.xml`: hero con visualizador y chip de estado; tarjetas tonales EQ/Dinámica/Visualizador; sliders con header etiqueta+valor; SeekBars/Switches/Radios/Spinners tintados; bandas/dinámica con entrada escalonada.
- `DriveCloudActivity` + `activity_drive_cloud.xml`: hero con estado, tarjeta de acciones, tarjeta de progreso plegable animada (el botón Cancelar vive dentro y ya no se anima por separado).
- `JamActivity` + `activity_jam.xml`: hero, campo tonal de dispositivos, acciones, progreso plegable con `animateProgressTo`.
- `TagToolsFragment` + `fragment_tag_tools.xml`: hero, nota de privacidad inset, grilla 2 columnas de tarjetas con íconos, filas completas artistas/respaldo, haptics y stagger.
- `LyricVerseShareActivity` + `LyricVerseShareOptions` + `activity_lyric_verse_share.xml`: preview redondeada, selector de verso tonal, chips píldora con IDs generados (`View.generateViewId()`, necesario para `singleSelection`), botón primario. Opciones renombradas `"Neón"→"Impacto"`, `"Violeta"→"Pizarra"`. Export JPEG dibuja sobre bitmap relleno del color sólido de la tarjeta (evita esquinas negras).
- `DjAssistantActivity`: chips de sugerencia como `MaterialButton` tonal en píldora con margen, entrada animada del contenedor y `updateSendEnabled()` con guarda de movimiento reducido.
- `ShareInstagramStory` + `instagram_story_background.xml` + `activity_share_instagram.xml`: fondo sólido oscuro derivado de la portada (sin gradiente), botón con acento y press spring, imagen 22 dp.
- `YouTubeDownloadActivity` + `activity_youtube_download.xml` + `item_youtube_result.xml` (flavor `normal`): hero tonal, `TextInputLayout` + búsqueda, resultados en tarjetas planas con selección tintada, estado en panel inset, spinner tonal, botones primario/tonal/outline y atenuado al deshabilitar. IDs/tipos conservados (`EditText`, `Button`, `ListView`, `Spinner`, `CheckBox`).
- Recursos: `strings_ui2_studio.xml`, `styles_ui2_studio.xml`, `item_ui2_spinner_selected/dropdown.xml`, `ui2_ic_{cloud,cloud_upload,cloud_download,link,copy,speed}.xml`.

## Verificación
- Local: `:app:compileNormalDebugKotlin` → `BUILD SUCCESSFUL in 21m 30s` (sin errores; warnings preexistentes de deprecaciones Bluetooth/TYPE_ANNOUNCEMENT).
- CI: workflow *Build APK* run `53093359658` sobre `1b5328f` → **success** (normal, fdroid y tests unitarios normal debug).
- APK: `RetroMusic-uiux-1b5328f-debug.apk` en `/storage/emulated/0/Download/` (340.999.961 bytes, sha256 `c1d294d35d1ea22df6b232e9d26969d3b669c8c08e5fda38ae6def9bb1983ddc`).
- Pendiente: validación visual/táctil en dispositivo real (temas, acentos, movimiento reducido, contraste); sin ADB conectado.
