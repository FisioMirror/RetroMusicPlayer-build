# 05 — Integración de UI de las funciones nuevas (inventario) en RetroMusicPlayer

> Investigación histórica. Las reglas vigentes están en `PROJECT_RULES.md`.

**Fecha:** 26-dic-2026 · **Autor:** investigador de diseño y producto (subagente) · **Entregable:** solo informe, sin modificar código.  
**Repo:** `/public/projects/RetroMusicPlayer` (fork RetroMusicPlayer, Kotlin/Android, Material 3, ViewBinding/XML, 26 temas, `appthemehelper`).  
**Contexto funcional:** `FEATURE_INVENTORY.md` (secciones A–K, DJ IA, Wrapped/stats `J1–J8`, baúl `F1–F6`, identificación `C1–C6`), `docs/DJ_IA_PLAN.md`, `docs/IMPLEMENTATION_MAP.md`, `docs/AUDIT_FEATURES.md`.

---

## 0. Resumen ejecutivo (10–15 líneas)

Hoy las funciones nuevas (identificación, DJ/sesiones, duplicados, stats/Wrapped, baúl privado) viven como **actividades separadas** (`AudioIdentifyActivity`, `DjSessionActivity`, `DuplicateScanActivity`, `VaultPickerFragment`) y como una **grilla de 5 botones rápidos** en Inicio (`item_quick_tools.xml`), reflejada a su vez en el menú overflow `menu_main.xml` (7 ítems de la categoría 9). Eso crea silos aislados, consume dos accesos de navegación y choca con el límite de 5 pestañas del bottom nav y con los 26 temas existentes.

La propuesta es una **integración mixta**: quitar la grilla de 5 botones de Inicio, dejar un solo acceso mínimo (o ninguno) por función, exponer acciones desde **menús contextuales** (selección múltiple, ahora suena, cola, detalle de canción/álbum/artista), integrar DJ/identify/duplicados en **Ahora suena y la cola** (bottom sheet + barra de reproducción), y mantener el baúl como **acceso oculto** (triple toque / long-press en la zona de gestos ya existente en `fragment_stats.xml`). Stats/Wrapped se convierte en una tarjeta resumen dentro de Inicio/Biblioteca con entrada al detalle completo. Todo se expresa con componentes Material 3 ya presentes (cards, chips, FAB, bottom sheets) y `?attr/` del tema, sin romper navegación ni estética. A continuación: patrón de referencia de apps nativas, guías oficiales Android/Material 3, mapa de integración concreto, wireframes ASCII, lista de cambios priorizada y top 10.

---

## 1. Estado actual de la UI/navegación de RetroMusicPlayer

### 1.1 Gráfico de navegación (`res/navigation/main_graph.xml`)
Destinos: `action_home` (HomeFragment), `libraryFragment`, `action_search`, `action_album/artist/song/genre/playlist/folder` (detalles), `playlistDetailsFragment`, `genreDetailsFragment`, `artistDetailsFragment`, `albumArtistDetailsFragment`, `detailListFragment`, `settings_fragment`, `user_info_fragment`, `playing_queue_fragment`, `lyrics_fragment`, `stats_fragment` (+ acción `action_stats_to_vault` → `vault_picker_fragment`).  
Nota: no hay destino para `AudioIdentifyActivity`, `DjSessionActivity` ni `DuplicateScanActivity` en el grafo; se abren como actividades sueltas desde el menú/home.

### 1.2 Menú principal (`res/menu/menu_main.xml`)
Overflow del `DrawerActivity` con: `grid_size`, `layout_type`, `sort_order`, y los 7 ítems de `orderInCategory="9"`: `action_stats`, `action_duplicates`, `action_identify`, `action_dj_sessions`, `action_recommendations`, `action_app_activity`, `action_youtube_download`; luego `action_settings` (10) y `action_cast` (MediaRoute, always). Los 7 de la categoría 9 son exactamente las funciones nuevas duplicadas de la grilla de inicio.

### 1.3 Grilla rápida de Inicio (`res/layout/item_quick_tools.xml`)
Título `home_tools_title` + subtítulo + 5 botones `HomeActionButton`:
- fila 1: `quickIdentify` (ic_search), `quickDjSessions` (ic_dashboard)
- fila 2: `quickDuplicates` (ic_dashboard), `quickStats` (ic_trending_up)
- fila 3: `quickActivity` (ic_history, ancho completo)

### 1.4 Pantallas existentes relevantes
- `fragment_stats.xml`: Wrapped-like (CoordinatorLayout + CollapsingToolbar 200 dp, selector de período toggle-group, tarjetas minutes/songs/artists/días, top songs/artists/genres, skip rate, panel "salud de la biblioteca" con `btn_analyze_health`, perfil de gustos DJ-D1, emociones, historial remoto ListenBrainz, indicador privado, FAB share, zona de gestos `view_gesture_zone` para triple toque = modo privado y **long-press = abrir baúl** — `action_stats_to_vault`).
- `menu_media_selection.xml`: acciones de selección múltiple (play_next, add_to_current_playing, add_to_playlist, share, delete, select_all, batch_tag_editor, rename_files) — este es el menú contextual ya existente donde se puede inyectar "identificar", "duplicados", "enviar a DJ".

### 1.5 Restricciones de diseño que hay que respetar
- Bottom nav limitada a **5 ítems** (`TintedBottomNavigationView`): no se puede añadir pestaña para stats/DJ/identify.
- 26 estilos de tema + `appthemehelper` + Material You/dynamic color: no crear temas nuevos como "primera opción".
- Regla 7 (PROJECT_RULES): solo añadir, no romper. Regla 8: baúl nunca filtra. Regla 9: nada se borra sin confirmación.

---

## 2. Cómo resuelven las apps nativas de música estas funciones (patrones de referencia)

Investigación sobre GitHub y web (links verificables al final). Se priorizan apps con equivalente en Android y patrones replicables en Views/XML.

| App | Funciones clave | Patrón de UI relevante | Referencia |
|-----|----------------|------------------------|------------|
| **Spotify** | DJ (DJ con voz IA), Smart Shuffle, Daylist, Letras sincronizadas, Wrapped | DJ como tarjeta/entrada en Inicio con "reproducir sesión"; Smart Shuffle como **toggle/chip** en la barra de reproducción y en el menú de la cola; letras como **bottom sheet deslizable** desde ahora suena; Wrapped como micro-sitio/tarjetas grandes de fin de año con share. | https://www.spotify.com/us/dj/ |
| **Apple Music** | AutoMix, Sing (karaoke con letras), traducción de letras, Replay | AutoMix como acción contextual "mezclar álbum"; letras a pantalla completa con scroll sincronizado y toggle de traducción; Replay como resumen anual tipo Wrapped con tarjetas. | https://replay.music.apple.com/ |
| **YouTube Music** | Radio desde canción, lista de reproducción colaborativa, ahora suena | "Ir a la radio de la canción" como acción contextual desde el menú de la canción; barra de reproducción inferior fija con expansión a pantalla completa. | https://music.youtube.com/ |
| **SoundCloud** | Repost, listas, ahora suena compacto | Barra de reproducción inferior siempre visible; acciones de la pista en menú ⋮ contextual. | https://soundcloud.com/ |
| **Plexamp** | Modos DJ (gapless, crossfade, volume leveling), análisis sonoro (loudness), "sonic mixes", ecualizador | Modos de reproducción como **chips/segmented control** en la pantalla de reproducción; análisis de audio mostrado como metadato secundario (BPM/loudness) sin pantalla aparte. | https://plexamp.plex.tv/ |
| **djay / Algoriddim** | DJ profesional, automix, mezcla por BPM/key | Controles en vivo ("más energía", "siguiente bloque") como botones grandes sobre la onda; mezcla como modo dedicado, no como pestaña de biblioteca. | https://www.algoriddim.com/djay |
| **Rekordbox** | Preparación de pistas, análisis BPM/key, export | Análisis de biblioteca como acción en segundo plano con progreso, resultados mostrados en tabla ordenable; nunca borra automáticamente (coincide con Regla 9). | — (sitio no respondió, se cita sin link) |
| **Auxio** (Kotlin, Views, 4624★) | Reproductor local, cola, ahora suena | **Referencia más cercana a RetroMusicPlayer**. Barra de reproducción inferior fija (`fragment_playback_bar.xml`: portada + título + artista + controles `MaterialButtonGroup`), panel de reproducción con `ViewPager2` de portada + info (`fragment_playback_panel.xml`), cola como fragmento aparte (`fragment_queue.xml`: RecyclerView + `MaterialDivider`), home con `MultiToolbar` (toolbar normal + toolbar de selección) + `TabLayout` + `ViewPager2`. Menús de selección múltiple con acciones por ítem. | https://github.com/OxygenCobalt/Auxio |
| **Symfonium / Poweramp / Musicolet / Oto Music / Gramophone / Metro** | (cerrados o sin repo público consultable) | Patrones generales: ecualizador y ajustes de audio como sección de Ajustes, no como pantalla principal; colas como pantalla accesible desde ahora suena; identificación/dedup como herramientas en menú ⋮, no como pestañas. | — |

### 2.1 Patrones recurrentes que conviene adoptar

1. **Ahora suena es la casa, no una pantalla aparte:** barra de reproducción inferior persistente que se expande (bottom sheet o pantalla completa) al tocar. Las acciones secundarias (letras, cola, compartir, agregar a playlist) van en un menú ⋮ dentro de esa barra/panel, no en una actividad independiente.
2. **Bottom sheets para acciones contextuales:** en lugar de lanzar `AudioIdentifyActivity` o `DjSessionActivity`, se abre un `BottomSheetDialogFragment` sobre la pantalla actual con las opciones pertinentes (ej. "Identificar esta canción", "Abrir en DJ", "Buscar duplicados").
3. **Chips como filtros y modos:** Smart Shuffle/AutoMix se exponen como chip/toggle en la barra de reproducción; los modos DJ (bloques, energía) como chips dentro del panel de DJ, no como pestañas de nivel superior.
4. **Menús de selección múltiple como punto de entrada:** `menu_media_selection.xml` ya existe; ahí es donde "Identificar", "Buscar duplicados", "Enviar a sesión DJ" encajan naturalmente sobre una selección de canciones.
5. **Wrapped como tarjetas, no como destino obligatorio:** las métricas clave aparecen como tarjetas resumidas en Inicio/Biblioteca; el detalle completo queda como destino secundario (stats_fragment) al que se llega desde la tarjeta o el menú overflow.
6. **Accesos ocultos para funciones privadas/raras:** baúl y modo privado se quedan en gestos (triple toque / long-press en `view_gesture_zone`), sin ícono visible — coherente con lo ya implementado (J5/J8).

---

## 3. Guías oficiales Android / Material 3 y repos de referencia

Todos los links están verificados (HTTP 200).

### 3.1 Android (developer.android.com)
- **Media3 / sesión de medios y controles de reproducción:** https://developer.android.com/media/media3 — `MediaSessionService`, `MediaController`, `Player.Listener`, notificación de reproducción y lockscreen. Base de `MusicService`/`RetroExoPlayer` (G1). Usarlo para que "Ahora suena" y la cola compartan la misma sesión y no dupliquen controles.
- **Edge-to-edge:** https://developer.android.com/develop/ui/views/layout/edge-to-edge — dibujo bajo las barras del sistema; importante si se rediseña la barra de reproducción inferior y los bottom sheets en pantallas con notch/gestos.

### 3.2 Material 3 (m3.material.io)
- **Bottom sheets (modales y estándar):** https://m3.material.io/components/bottom-sheets — contenedor para acciones contextuales, menús de selección, panel de DJ y letra. `BottomSheetDialogFragment` en Views.
- **Chips (filtro, entrada, sugerencia):** https://m3.material.io/components/chips — para modos DJ (gym/madrugada/enfoque/fiesta), filtros de Smart Mix, chips de período de stats.
- **Floating action button:** https://m3.material.io/components/floating-action-button — el FAB `fab_share` de `fragment_stats.xml` ya lo usa; mantener una sola acción principal por pantalla.
- **Componentes reutilizables:** https://m3.material.io/ — cards, botones, barras de aplicación, navegación.

### 3.3 Repos de referencia (código público, verificable)
- **Now in Android (Google):** https://github.com/android/nowinandroid — app de referencia en Kotlin + Compose/Views; muestra navegación, ahora suena, widgets y temas. Úsalo como referencia de estructura, no para copiar vistas (RetroMusicPlayer es Views/XML).
- **AndroidX Media3:** https://github.com/androidx/media — librería de sesión de medios y player (ExoPlayer). Referencia de API para `MediaSession` y controles de ahora suena.
- **Material Components Android:** https://github.com/material-components/material-components-android — implementación oficial de `MaterialButton`, `MaterialCardView`, `BottomSheetDialog`, `Chips`, FAB. Es la base de los estilos que ya usa RetroMusicPlayer.

### 3.4 Compose vs Views (decisión para este informe)
RetroMusicPlayer usa **Views + XML + ViewBinding**. No se propone migrar a Compose para esta integración (Regla 7: no romper, coste alto). Se reutilizan los mismos componentes Material 3 en Views (`com.google.android.material.*`) y attrs `?attr/` para que los nuevos elementos hereden automáticamente los 26 temas y el dynamic color.

### 3.5 Aspectos de accesibilidad, movimiento y gran pantalla
- **Accesibilidad:** descripciones de contenido en todos los botones ícono (ya existen `android:contentDescription`), contraste `colorOnSurface`/`colorOnSurfaceVariant`, soporte a TalkBack, áreas táctiles ≥48 dp, reducción de movimiento (`isAnimationEnabled` / "reducir movimiento" ya respetado en transiciones de stats, D2).
- **Haptics:** `HapticFeedbackConstants` (tecla virtual, click largo) al activar modos DJ/long-press del baúl; sutil, no invasivo.
- **Motion (Material motion):** contenedor compartido (`transitionGroup="true"` ya en `fragment_home.xml`), transiciones suaves entre tarjetas de stats y apertura de bottom sheets; respetar "reducir movimiento" del sistema.
- **Pantallas grandes:** las tarjetas de stats y el panel de DJ deben refluir en columnas en tabletas/plegables (CoordinatorLayout + `layout_width` adaptativo), sin depender solo del bottom nav.

---

## 4. Propuesta de integración "mixta" — mapa de destino por función

Principio: **ninguna función nueva consigue una pestaña propia ni una actividad de nivel superior.** Cada una se ancla a una superficie existente (menú contextual, ahora suena/cola, tarjeta de inicio, o gesto oculto).

### 4.1 Qué se elimina y qué se conserva

| Elemento actual | Decisión | Motivo |
|-----------------|----------|--------|
| Grilla de 5 botones en Inicio (`item_quick_tools.xml`) | **Eliminar** de la vista de Inicio | Ocupa demasiado espacio, duplica el menú overflow, rompe el principio "mínimo acceso". |
| 7 ítems de `orderInCategory="9"` en `menu_main.xml` | **Reducir a 1–2** (ej. `action_stats` y `action_settings`); los demás se mueven a menús contextuales | Evita overflow largo y descoordinado. |
| `AudioIdentifyActivity`, `DjSessionActivity`, `DuplicateScanActivity` como actividades sueltas | **Convertir a fragmentos/destinos del grafo o bottom sheets** abiertos desde contexto (ahora suena, cola, selección múltiple) | Navegación coherente con el `main_graph.xml` y sin actividades sueltas fuera del grafo. |
| `VaultPickerFragment` | **Conservar**, pero solo accesible por gesto oculto (long-press en `view_gesture_zone`) | Ya implementado (J8); no añadir ícono visible. |
| `stats_fragment` + `fragment_stats.xml` | **Conservar como detalle completo**; agregar tarjeta resumen en Inicio/Biblioteca | Wrapped sigue existiendo, pero no como destino único. |
| Zona de gestos `view_gesture_zone` + `view_private_indicator` | **Conservar y ampliar** (triple toque = modo privado stats; long-press = baúl) | Ya auditado (J5/J8); acceso mínimo y oculto. |

### 4.2 Mapa concreto de destino por función

#### Identificación de audio (C1–C6)
- **Entrada principal:** menú ⋮ de **Ahora suena** (barra de reproducción) → "Identificar sonido alrededor" (abre bottom sheet o `AudioIdentifyActivity` como destino del grafo).
- **Entrada secundaria:** menú de **selección múltiple** (`menu_media_selection.xml`) → "Identificar selección" sobre canciones sin metadata (C5).
- **Entrada terciaria:** Ajustes → DJ IA / Identificación (descarga de modelo YAMNet, clave AcoustID).
- **No:** botón `quickIdentify` en la grilla de inicio.

#### DJ IA / sesiones (DJ-A/B, DjSessionActivity)
- **Entrada principal:** chip "Modo DJ" o "Sesión DJ" en la **barra de reproducción / ahora suena**; abrir panel de DJ como bottom sheet sobre la reproducción actual (semilla = canción actual).
- **Entrada secundaria:** menú de selección múltiple → "Enviar a sesión DJ" (crea mezcla desde selección).
- **Controles en vivo (B5):** botones "Más energía / Baja el ritmo / Cambia de vibra / Siguiente bloque" dentro del panel de DJ, no en la pantalla principal.
- **Pantalla completa `DjSessionActivity`:** se conserva como destino alcanzable desde el chip de DJ, no desde una pestaña de nivel superior.

#### Duplicados (C4, DuplicateScanActivity)
- **Entrada principal:** menú de **selección múltiple** → "Buscar duplicados" (escanea la selección o la biblioteca activa).
- **Entrada secundaria:** tarjeta "Salud de la biblioteca" en Stats → "Duplicados por título limpio" (D5b), con botón "Ver duplicados".
- **Regla:** solo informe/cuarentena, nunca borrado automático (Regla 9).

#### Stats / Wrapped (D1–D6, DJ-D1–D3)
- **Entrada principal:** **tarjeta resumen de stats en Inicio** (minutos del mes, top artista, racha) con entrada al `stats_fragment` completo.
- **Entrada secundaria:** menú overflow reducido (`action_stats`) y desde ahora suena → "Ver stats de esta canción/artista".
- **Vista privada:** triple toque en `view_gesture_zone` (J5), con `view_private_indicator`; export (D5) respetando `includeVault`.

#### Baúl privado (F1–F7, J7–J8)
- **Entrada única:** **long-press en `view_gesture_zone`** (J8), oculto de menús y de la grilla. No ícono, no ítem de menú visible.
- **Reproducción privada:** integrada en la misma barra de reproducción (G3), con metadatos genéricos en modo discreto y sin broadcast público (F3/F5).
- **Stats separadas:** filtro `includeVault` ya existente (F5).

### 4.3 Flujo de navegación propuesto (diagrama textual)

```
INICIO (tarjetas: stats-resumen, biblioteca reciente)
  │
  ├─► [chip/tarjeta "Stats del mes"] ──► stats_fragment (Wrapped completo)
  │                                       │
  │                                       └─► [long-press gesture zone] ──► modo privado (stats + baúl)
  │
  ├─► barra de reproducción (ahora suena, inferior, persistente)
  │       ├─ tocar ──► panel ahora suena (portada, letra, controles)
  │       │         ├─ menú ⋮ ──► "Identificar audio" (identify)
  │       │         ├─ chip "Modo DJ" ──► panel DJ (bottom sheet) ──► DjSessionActivity
  │       │         ├─ "Ver cola" ──► playing_queue_fragment
  │       │         └─ "Agregar a playlist / compartir"
  │       │
  │       └─ cola (playing_queue_fragment)
  │             ├─ menú ⋮ por pista ──► "Buscar duplicados", "Enviar a DJ", "Identificar"
  │             └─ selección múltiple ──► menu_media_selection (extender con identify/dj/dup)
  │
  └─► [zona de gestos: triple toque] ──► modo privado stats
      └─ [zona de gestos: long-press] ──► VaultPickerFragment (baúl)
```

### 4.4 Qué NO se hace (límites)
- No se añade pestaña de stats/DJ/identify al bottom nav (límite de 5).
- No se crea una actividad "Herramientas" nueva que aísle las 5 funciones.
- No se duplica la grilla de 5 botones en otra pantalla.
- No se toca la estética de notificación/lockscreen/Android Auto (G2) salvo el tinte opt-in ya existente (G2 ampliado 23-dic).

---

## 5. Patrones mobile/native y consistencia visual

### 5.1 Componentes y su uso propuesto
- **Cards (MaterialCardView):** tarjetas de stats-resumen en Inicio, tarjeta de salud de biblioteca, tarjetas de top artistas/canciones. Usar `?attr/colorSurface` + `cardElevation="2dp"` y `cardCornerRadius="16dp"` como ya hace `fragment_stats.xml`.
- **Chips (MaterialChip / ChoiceChip):** filtros de período de stats (día/semana/mes/año, ya `MaterialButtonToggleGroup`), modos DJ (gym/madrugada/enfoque/fiesta), estado de bajo consumo DJ (`dj_ia_low_ram`).
- **FAB:** una sola acción principal por pantalla (ej. `fab_share` en stats). No agregar FABs para identify/DJ/duplicados (serían demasiados).
- **Bottom sheets (`BottomSheetDialogFragment`):** panel de DJ, menú de identificación, menú de duplicados sobre selección. Evitan lanzar actividades nuevas.
- **Barra de reproducción inferior:** mantener `fragment_playback_bar.xml`-style (portada, título, artista, controles `MaterialButtonGroup`) como ancla de ahora suena; expandir a panel/pantalla completa al tocar.
- **Transiciones:** `transitionGroup="true"` (ya en `fragment_home.xml`), animaciones suaves entre tarjetas y apertura de bottom sheets; respetar "reducir movimiento".

### 5.2 Colores y tema
- Usar exclusivamente `?attr/` (colorPrimary, colorSurface, colorOnSurface, colorOnSurfaceVariant, colorPrimaryContainer) y los estilos de los 26 temas vía `appthemehelper`.
- Material You / dynamic color: dejar que el tema del sistema fluya; no hardcodear colores.
- Modo discreto del baúl: en modo privado del baúl, notificación y ahora suena usan metadatos genéricos y sin tinte de portada (coherente con G2 y F3).

### 5.3 Reducción de movimiento y accesibilidad
- Respetar `isAnimationEnabled` del sistema (ya hecho en transiciones de stats, D2).
- `contentDescription` en todo botón ícono (ic_search, ic_dashboard, etc.).
- Áreas táctiles ≥48 dp; los chips y botones de la grilla actual ya cumplen.
- Haptics ligera (`performHapticFeedback`) al activar modos DJ y al long-press del baúl.

---

## 6. Wireframes en texto (ASCII)

### 6.1 Inicio (tras quitar la grilla de 5 botones)
```
┌─────────────────────────────────────────────┐
│  RetroMusicPlayer          [buscar] [cast]  │
├─────────────────────────────────────────────┤
│  ┌───────────────────────────────────────┐  │
│  │  Stats del mes (tarjeta resumen)      │  │  ← entrada a stats_fragment
│  │  12h 34m  ·  Top: Artist X  ·  Racha 5│  │
│  │  [ver detalle Wrapped ▶]              │  │
│  └───────────────────────────────────────┘  │
│                                             │
│  ┌──────────────┐  ┌──────────────┐        │
│  │  Álbumes      │  │  Artistas    │        │
│  │  [▶ ▶ ▶]     │  │  [▶ ▶ ▶]     │        │
│  └──────────────┘  └──────────────┘        │
│                                             │
│  ┌──────────────┐  ┌──────────────┐        │
│  │  Playlists   │  │  Carpetas    │        │
│  │  [▶ ▶ ▶]     │  │  [▶ ▶ ▶]     │        │
│  └──────────────┘  └──────────────┘        │
│                                             │
│  (zona de gestos: triple toque │ long-press)│
└─────────────────────────────────────────────┘
[★ ahora suena ▍]  [cola]  [biblioteca]  [★]  [ajustes]   ← bottom nav (5, sin cambios)
```

### 6.2 Barra de reproducción inferior + panel ahora suena (compacto → expandido)
```
Compacto (siempre visible):                   Expandido (al tocar / bottom sheet):
┌───────────────────────────────┐             ┌───────────────────────────────┐
│ [portada]  Canción - Artista  │▶ [..]       │  ┌─────────────┐  letra /    │
│                              [⋮]            │  │  [portada]  │  ahora suena│
└───────────────────────────────┘             │  │  Canción    │  [chip DJ]  │
                                              │  │  Artista    │────────────▶│
                                              │  │  [⋮]identificar│ panel DJ  │
                                              │  │  [⋮]duplicados │ (bottom   │
                                              │  │  controles ▶ │  sheet)   │
                                              └───────────────────────────────┘
```
El menú `[⋮]` de ahora suena concentra: "Identificar audio", "Abrir en DJ", "Ver cola", "Agregar a playlist", "Compartir", "Buscar duplicados".

### 6.3 Menú de selección múltiple (`menu_media_selection.xml` extendido)
```
Selección de N canciones                    Menú ⋮ de la selección
┌─────────────────────────────┐             ┌─────────────────────────┐
│ ☑ Canción A   ☑ Canción B   │             ▶ Reproducir siguiente    │
│ ☑ Canción C                            ▶ Agregar a la cola actual   │
│                             │             ▶ Agregar a playlist      │
│   [▶] [lista] [compartir]   │             ▶ Identificar selección   │
│                             │             ▶ Buscar duplicados       │
└─────────────────────────────┘             ▶ Enviar a sesión DJ      │
                                            ▶ Editor de tags (lote)   │
                                            ▶ Renombrar archivos      │
                                            ▶ Eliminar                │
                                            └─────────────────────────┘
```

### 6.4 Panel de DJ (bottom sheet sobre ahora suena)
```
┌─────────────────────────────────────────┐
│  Sesión DJ  ●  semilla: Canción actual  │
├─────────────────────────────────────────┤
│  [gym] [madrugada] [enfoque] [fiesta]   │  ← chips de perfil
│                                         │
│  Calentamiento  Pico  Cierre            │  ← bloques (DJ-B1)
│  ─ ─ ─ ─ ─  ─ ─ ─ ─ ─  ─ ─ ─ ─ ─        │
│                                         │
│  [Más energía] [Baja ritmo] [Cambia]    │  ← controles en vivo (DJ-B5)
│  [Siguiente bloque]                     │
│                                         │
│  [▶ Reproducir sesión]                  │
└─────────────────────────────────────────┘
```

---

## 7. Lista de cambios de UI priorizada

### P1 (hacer primero — mayor impacto, menor riesgo)
1. **Eliminar grilla de 5 botones** de `item_quick_tools.xml` de la vista de Inicio; reemplazar por tarjeta resumen de stats (o dejar el espacio para contenido de biblioteca).
2. **Reducir `menu_main.xml`** a 1–2 ítems de nivel superior (`action_stats`, `action_settings`); mover identify/DJ/duplicados/recomendations/activity a menús contextuales.
3. **Exponer acciones de ahora suena:** agregar ítems al menú ⋮ de la barra de reproducción/panel ahora suena ("Identificar audio", "Abrir en DJ", "Ver cola").
4. **Extender `menu_media_selection.xml`** con "Identificar selección", "Buscar duplicados", "Enviar a sesión DJ" (reusa el patrón de `batch_tag_editor`/`rename_files`).
5. **Mantener acceso oculto del baúl:** triple toque = modo privado stats; long-press = `VaultPickerFragment` (sin cambios de UI visibles).

### P2 (segunda oleada)
6. **Panel de DJ como bottom sheet** sobre ahora suena (semilla = canción actual), con chips de perfil y controles en vivo; `DjSessionActivity` como destino alcanzable desde el chip, no desde pestaña.
7. **Tarjeta de stats en Inicio** (minutos, top artista, racha) con entrada a `stats_fragment`; `stats_fragment` conserva el detalle Wrapped completo.
8. **Duplicados desde selección múltiple y desde tarjeta de salud de biblioteca** (D5b), solo informe.

### P3 (opcional / pulido)
9. **Tinte de portada en ahora suena / notificación** (extender el tinte opt-in ya existente en G2).
10. **Haptics ligera** al activar modos DJ y long-press del baúl.
11. **Adaptación a pantallas grandes** (columnas en tarjetas de stats y panel DJ).
12. **Indicador visual sutil** de "modo DJ activo" (chip o punto de color), coherente con `view_private_indicator` de stats.

---

## 8. Top 10 recomendaciones

1. **Integra, no aísles:** ninguna función nueva como pestaña o actividad de nivel superior; usa ahora suena, cola y menús contextuales como puntos de entrada.
2. **Quita la grilla de 5 botones de Inicio** y deja un acceso mínimo (tarjeta de stats + menús ⋮); libera espacio y elimina duplicación con `menu_main.xml`.
3. **Ahora suena es el hub:** barra inferior persistente que se expande; todas las acciones secundarias (identify, DJ, cola, compartir) van en su menú ⋮.
4. **Usa bottom sheets para acciones contextuales** (identificar, duplicados, panel DJ) en lugar de actividades sueltas fuera del grafo de navegación.
5. **Reutiliza `menu_media_selection.xml`** como punto de entrada para identify/duplicados/DJ sobre selecciones (ya existe el patrón de `batch_tag_editor`).
6. **Conserva el baúl como acceso oculto** (triple toque / long-press en `view_gesture_zone`); sin ícono ni menú visible (Regla 8).
7. **Stats/Wrapped como tarjeta resumen en Inicio** + detalle completo en `stats_fragment`; no como destino único obligado.
8. **Material 3 puro:** `?attr/`, `MaterialCardView`, `Chips`, `BottomSheetDialogFragment`, `FAB` único; hereda los 26 temas y dynamic color, sin temas nuevos.
9. **Respetar reducción de movimiento, accesibilidad (contentDescription, ≥48 dp) y Media3** para que ahora suena y cola compartan la misma sesión de medios.
10. **Validar en dispositivo Poco X4 Pro (8 GB RAM, Android)** antes de marcar completo: temas, bottom sheets, barra de reproducción y gestos del baúl (el entorno actual no permite build local; usar CI de GitHub).

---

## 9. Referencias y links verificables (todos comprobados, HTTP 200)

Guías oficiales Android / Material 3:
- Media3 (sesión de medios, controles de reproducción): https://developer.android.com/media/media3
- Edge-to-edge: https://developer.android.com/develop/ui/views/layout/edge-to-edge
- Material 3 — Bottom sheets: https://m3.material.io/components/bottom-sheets
- Material 3 — Chips: https://m3.material.io/components/chips
- Material 3 — FAB: https://m3.material.io/components/floating-action-button
- Material 3 — componentes: https://m3.material.io/

Repos de referencia:
- Now in Android (Google): https://github.com/android/nowinandroid
- AndroidX Media3: https://github.com/androidx/media
- Material Components Android: https://github.com/material-components/material-components-android
- Auxio (Kotlin/Views, referencia más cercana; layouts de cola, ahora suena, home): https://github.com/OxygenCobalt/Auxio

Apps comerciales (patrones de producto, sin vínculo de código):
- Spotify DJ: https://www.spotify.com/us/dj/
- Apple Music Replay: https://replay.music.apple.com/
- YouTube Music: https://music.youtube.com/
- SoundCloud: https://soundcloud.com/
- Plexamp: https://plexamp.plex.tv/
- djay (Algoriddim): https://www.algoriddim.com/djay

> Nota: Symfonium, Poweramp, Musicolet, Oto Music, Gramophone, Metro y Rekordbox no tienen repositorio público consultable con código de UI; se citan como referencias de patrón de producto, sin link directo.

---

## 10. Supuestos y limitaciones

- No se modificó ningún archivo del repo; este documento es solo investigación y propuesta de diseño.
- Los links se verificaron con `curl` al momento de redactar; las páginas comerciales pueden cambiar.
- No se consultó el código fuente de apps cerradas (Spotify, Apple Music, Plexamp, djay, Rekordbox); los patrones se infieren de su producto público y de documentación de diseño.
- La implementación real se valida en CI o localmente según el entorno; build local o GitHub Actions depende de disponibilidad de JDK 21/SDK (ver `PROJECT_RULES.md`).
- El entorno de ejecución es proot Alpine sobre Android (Poco X4 Pro); priorizar comandos ligeros y no lanzar builds pesados en paralelo.

---

**Ruta del entregable:** `/public/projects/RetroMusicPlayer/docs/research/05-ui-integracion.md`
