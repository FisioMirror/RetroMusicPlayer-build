# Sesión 31-dic-2026 — Lovable-UI-DJ (rama `vibe/ui-ux-polish`)

Parte 1 UI/UX: Sesión DJ, Asistente DJ, Recomendaciones y «¿Por qué suena?».
Sólo capa visual/UX. **No se compiló ni se ejecutaron tests** (orden expresa del dueño: lo hace otro agente).

## Reglas aplicadas
- Sin degradados: se quitaron todas las llamadas a `applyHeroGradient` en estas 4 pantallas.
- Sin emojis. Sin neón ni morados: todo sale de `ThemeStore.accentColor` (acento de Retro Music)
  mezclado en sólido con la superficie. Se dejó de usar `colorSecondary/colorTertiary` de M3
  (morados en la paleta base).
- Motion corto y fluido, respetando "reducir animaciones" (`motionEnabled()`).
- No se tocó `extensions/UiFx.kt` (kit de Lovable-UI-Biblioteca) ni lógica de mezcla.

## Nuevo
- `extensions/DjMotion.kt`: `DjPalette` (acento, tintes sólidos, hairline, onAccent) y helpers
  `applyDjHeroSurface`, `applyDjCardSurface`, `applyDjPrimary/Tonal/Outlined`, `applyDjChips`,
  `djCrossfadeText`, `djBreathe/djStopBreathe`, `djSetExpanded`, `djRotateChevron`, `djConfirmPulse`.
  Nombres con prefijo `dj` para no chocar con `UiFx.kt` (que ya define `crossfadeText`).
- `views/dj/EnergyCurveView.kt`: curva de energía de la sesión (un punto por canción, separadores de bloque,
  trazo animado izquierda→derecha, resalta lo que suena).
- `views/dj/DjTickerTextView.kt`: TextView para nota/estado del DJ con fundido al cambiar y auto-ocultado si está vacío.
- Recursos: `strings_dj_ui.xml`, `dimens_dj_ui.xml`, `styles_dj_ui.xml`, `ids_dj_ui.xml`,
  `drawable/dj_ic_{tune,lock,music_note,spark,chevron_right}.xml`.

## Cambios por pantalla
- **Sesión DJ**: hero con arco (marcas de dial + halo), curva de energía y botón Reproducir en pastilla;
  guardar como icono. Nota del DJ visible bajo el hero (`tvAnalysisStatus` ahora `DjTickerTextView`).
  Orden: Ánimo → En vivo (+ pesos aprendidos) → Hablar al DJ (+ fila al Asistente) → Herramientas
  **plegadas** (se abren solas si aparece "Abrir editor de etiquetas") → Mezcla con contador.
  Filas planas con número, portada, barra de energía y "sonando ahora"; **tocar una fila reproduce
  desde ahí** (nuevo). Cabeceras de bloque separan título y justificación del narrador.
  El arco sigue también a los comandos en vivo/voz (se sincroniza tras cada rebuild).
- **Asistente DJ**: chat con `reverseLayout` (lo nuevo abajo, junto al compositor). Burbujas: usuario en
  acento sólido a la derecha (antes no se alineaba: el root era horizontal y se usaba `lp.gravity`),
  asistente tintada, comentario con contorno, sistema discreto; esquina de cola. Avatar con ecualizador
  que sólo se mueve mientras trabaja; enviar deshabilitado sin texto; voz activa marcada en acento.
- **Recomendaciones**: hero sólido con anillo de mejor afinidad y contador; Reproducir todas en pastilla;
  tarjetas con motivo + icono; toda la tarjeta local reproduce. Anillos en acento.
- **¿Por qué suena?**: hero sólido, **portada oculta con candado si la canción es del baúl** (ya no se
  carga con Glide), botón de cierre propio (se quitó "Cancelar" del diálogo), secciones con icono y
  puntos de acento en lugar de "•".

## Para el agente que compile
- IDs/tipos de ViewBinding conservados; nuevos IDs: `djScroll, djHeroOverline, djEnergyCurve, djCommandLayout,
  djToolsHeader/Icon/Chevron/Content, djMixCount, djMixEmpty, assistantAvatar, assistantOverline, emptyBadge,
  emptyIcon, composer, recOverline, recCount, insightCoverLock, insightOverline, btnInsightClose, sectionIcon,
  messageRow, kindRow, dj_track_row/index/cover_card/energy/play, dj_header_meta/subtitle`.
- Tipos cambiados: `tvAnalysisStatus` y `tvAssistantStatus` → `views.dj.DjTickerTextView` (subclase de MaterialTextView).
- Puntos a vigilar: `super.setText` dentro de lambda en `DjTickerTextView`; `setProgressCompat`/`trackColor`
  de `LinearProgressIndicator`; atributos API 26/28 (`tooltipText`, `accessibilityHeading`) sólo dan warning con minSdk 24.
