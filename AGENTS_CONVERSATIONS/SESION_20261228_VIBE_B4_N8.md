# Sesión Vibe — 28-dic-2026 (continuación: B4, N8/DJ-D1)

## Commits de esta iteración
- `6bea1e4` — B4: LrcOffsetAdjuster para desfase global de letras
- `3733a23` — N8/DJ-D1: LearnedTasteWeights para pesos aprendidos

## Trabajo realizado

### B4 — LrcOffsetAdjuster (`6bea1e4`)
- Creado `LrcOffsetAdjuster.kt`: ajusta desfase global de letras LRC sincronizadas.
- `applyOffset(lrc, offsetMs)`: desplaza todos los timestamps (línea y palabra LRC mejorado)
  por offset en ms, clampeando a 0. Preserva metadatos `[ti:]`, `[ar:]`, etc. y actualiza
  el tag `[offset:±ms]` existente sumando el nuevo offset.
- `computeOffsetForSync(current, target)`: calcula el desfase para «tap para sincronizar».
- `findActiveLineTimestamp(lrc, playbackMs)`: encuentra la línea activa en un tiempo de
  reproducción dado (última marca ≤ playbackMs).
- Tests: `LrcOffsetAdjusterTest.kt` (14 casos).

### N8 / DJ-D1 — LearnedTasteWeights (`3733a23`)
- Creado `LearnedTasteWeights.kt`: gestiona pesos de gusto aprendidos persistentes.
- `LearnedWeight`: clave normalizada, nombre visible, peso (-1..+1), timestamp.
- `adjust()`: acumula delta de peso, clampea a [-1, +1], evicción LRU (máx 200).
- `remove()` / `reset()`: eliminar un peso o reiniciar todos.
- `multiplierFor()`: convierte peso en multiplicador de score (0..2).
- `applyToScores()`: aplica pesos a candidatos (clave, scoreBase) → scores ajustados (0..1).
- `toMap()` / `fromMap()`: serialización simple para persistencia (SharedPreferences/Room).
- Tests: `LearnedTasteWeightsTest.kt` (20 casos).

## Verificación
- `KOTLIN LEXICAL OK` en todos los archivos nuevos.
- `git diff --check`: correcto.
- Push: `8c24e8b..3733a23` en `vibe/dj-features-0cc467`.
- No se ejecutaron build, JUnit, CI ni dispositivo local (sin toolchain Java/Android).

## Pendientes próximos
- DJ-B1/B2: guardar Smart Mix como playlist (requiere wiring en DjSessionActivity + RoomRepository)
- D5b: acciones desde radar de salud (editar/renombrar desde LibraryHealthActivity)
- A3: selector de release/edición (requiere MusicBrainz API con año/fecha)
- B2: UI para importar TTML/Lyricsfile y karaoke por palabra
