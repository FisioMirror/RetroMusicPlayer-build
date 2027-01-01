# Lovable-UI-DJ — Pase 2 UI/UX (01-ene-2027)

Rama: `vibe/ui-ux-polish`. Sin compilar ni probar (por orden del usuario; lo hace otro agente).
Reglas: sin degradados, sin emojis, sin neón/morado, colores del tema Retro, no tocar código original de Retro.

## Coordinación
- Lovable-UI-Biblioteca hizo en paralelo (367b93f) la paleta adaptable del kit (`UiFx.kt`: `UiTones` por modo,
  `ensureContrast`, `accentText`) y `Ui2Motion.kt`. **No se tocó `UiFx.kt`**: DJ reutiliza su `ensureContrast`.
- Los naranjas/azules fijos que pidió quitar el usuario ya quedaron resueltos en ese commit (UiTones).

## Cambios
- **Tema vivo**: `DjSessionActivity`, `DjAssistantActivity`, `RecommendationsActivity` heredan `AbsThemeActivity`
  (recrean al cambiar tema/acento/Material You/idioma, barras del sistema y pantalla completa de Retro).
  Layouts raíz con `fitsSystemWindows="true"` (mismo patrón que `PlaylistDraftImportActivity`).
- **DjPalette** (`DjMotion.kt`): acento de Retro con luminosidad corregida por modo (≥3:1 gráficos, `accentText` ≥4.5:1),
  tintes ajustados en claro/oscuro/negro AMOLED, `djBestOnColor()`. `DjMotionTokens` con curvas M3 (spatial/effects/enter/exit).
  Nuevos: `djSpringIn`, `djSkeletonPulse`/`djStopSkeleton`; chips de ánimo con tic háptico + rebote.
- **DjExperience.kt** (nuevo): `DjPlaybackWatcher` (LocalBroadcast META_CHANGED / PLAY_STATE_CHANGED, ligado al ciclo de vida;
  NO usa AbsMusicServiceActivity para no duplicar historial/conteos), transiciones de pantalla (`res/anim/dj_*`),
  toolbar que se asienta al desplazar + parallax del hero.
- **EnergyCurveView**: lo sonado en acento pleno y lo que viene atenuado, cabezal que se desliza con spring,
  anillo "en vivo" mientras suena, exploración arrastrando con etiqueta `n / N` y háptica; al soltar reproduce desde ahí.
- **Sesión DJ**: sincroniza en vivo lista/curva/barras del hero; fila que suena muestra barras animadas (pausa = quietas);
  tocar fila o curva → `playFromIndex()` con rebote de la fila. Curva 84 dp.
- **Asistente**: burbujas brotan desde su esquina (pivot por rol, spring M3), indicador «el DJ está escribiendo»
  (`DjTypingDotsView`) junto al compositor, 6 acciones prioritarias + botón «Más/Menos» con despliegue escalonado.
- **Recomendaciones**: esqueleto de carga plano que respira (reemplaza al spinner visualmente; sigue su visibilidad).
- **¿Por qué suena?**: tarjetas con `djSpringIn`.

## Para el agente revisor (compilación)
- Verificar `AbsThemeActivity` en las 3 pantallas (insets con teclado en el Asistente; `adjustResize`).
- `EnergyCurveView.onScrubSelect`, `DjPlaybackWatcher` y `DjTypingDotsView` son nuevos.
- Strings nuevos en `strings_dj_ui.xml`; id `dj_ui_tag_skeleton` en `ids_dj_ui.xml`.
