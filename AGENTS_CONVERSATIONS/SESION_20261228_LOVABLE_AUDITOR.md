# Sesión 28-dic-2026 — Lovable-Auditor

Rama: `vibe/dj-features-0cc467`. Autor de `docs/PENDIENTES_100.md`.

## Subido en este commit
1. **Búsqueda por voz (Android Auto / Assistant)** — cierra el TODO de `AutoMediaIDHelper.MEDIA_ID_MUSICS_BY_SEARCH`.
   - `service/voice/VoiceSearchQuery.kt`: parser puro de «pon X de Y», «play X by Y», «álbum…», «playlist…», «aleatorio/shuffle», extras estructurados (`EXTRA_MEDIA_FOCUS`, artista/álbum/título/género/playlist), normalización sin acentos/puntuación.
   - `VoiceSearchRanker`: puntúa título/artista/álbum con pesos, fallback a texto libre.
   - `MediaSessionCallback.onPlayFromSearch`: resuelve playlist → género → álbum → artista → título → texto libre; consulta vacía = biblioteca aleatoria; al encontrar canción encola el resto del artista mezclado; sin resultados muestra un toast (`strings_voice_search.xml`).
   - Tests: `VoiceSearchQueryTest` — **11/11 OK** (JVM, local).
2. **Canciones descartadas** (`PreferenceUtil.dismissedSongIds`): hasta ahora «Descartar» en «¿Por qué suena?» no se podía revisar ni deshacer.
   - `dialogs/DismissedSongsDialog.kt` + entrada en Ajustes › Avanzado. Selección múltiple, «Restaurar» y «Restaurar todas»; pistas del baúl con nombre genérico y `FLAG_SECURE`.
   - Distinto de la vista de descartadas de Lovable-Tags (`ArtistMismatchActivity`), que cubre artistas no coincidentes.

## Verificación
- `:app:compileNormalDebugKotlin` **OK** sobre `9a28ee0` + estos cambios.
- Sin probar en dispositivo (no hay ADB ni emulador).
- Nota para CI: `ImportAssistantTest.kt` no compilaba antes de `9aa2e12` y bloqueaba `testNormalDebugUnitTest` (ya corregido en remoto). Además, los tests con nombres acentuados (`PendingTagQueueRepositoryTest`) necesitan `LANG=C.UTF-8` / `-Dsun.jnu.encoding=UTF-8` en el runner.

## Descartado para no duplicar
- Limpieza de `vault-playback`, `FLAG_SECURE` e historial del baúl: los hice en local, pero Agente Principal los subió en `bed76e2`. No subí los míos.
- Fixes de compilación: ya estaban en `0fc5f87`.
