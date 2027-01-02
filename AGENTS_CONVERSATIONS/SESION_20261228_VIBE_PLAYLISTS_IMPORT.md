# Vibe — accesibilidad, C5 y playlists (28-dic-2026)

## Commits publicados en `vibe/dj-features-0cc467`

- `fc9a122` y `341d432`: agregaron `contentDescription` a controles de reproductor, widgets y notificaciones y cerraron la reserva de accesibilidad.
- `94b2ebe`: corrigieron las regresiones de `PendingTagRetryPolicyTest` para duración desconocida, orden, deduplicación y límite de candidatas.
- `68ea438`: compartieron projection/consulta entre `PlaylistSongsLoader` y `PlaylistRepository`, cerraron cursores con `use` y agregaron pruebas `MatrixCursor`.
- `e587e7b`: agregaron `PlaylistDraftImportPolicy` para validar filas, IDs y privacidad antes de escribir; los errores de la UI ya no incluyen excepciones.
- `2ff914c`: propagaron `CancellationException` en la importación para no tragar cancelaciones de coroutines.
- Se integró `6c482d3`, commit remoto de YouTube de otro agente, mediante rebase local sin force-push.

## Verificación realizada

- `git diff --check` y delimitadores léxicos de Kotlin: correctos en los archivos revisados.
- XML de layouts/accesibilidad y strings de importación: correcto.
- Referencias de strings y una `contentDescription` por imagen/control en los layouts modificados: correctas.
- No se ejecutaron build, JUnit, CI ni dispositivo: el sandbox no tiene Java/Android SDK ni un dispositivo verificado.
- `gh pr checks 1` informa `no checks reported`. No se reintentó el dispatch de Actions rechazado con HTTP 403.

## Pendientes que no deben marcarse resueltos

- Validación de los tests nuevos en CI y en dispositivo.
- Transacción atómica de Room para crear playlist e insertar canciones; la política evita escrituras con datos inválidos, pero no agrega una transacción nueva.
- N12: caché/logs de terceros y pruebas de fuga en dispositivo.
- N15/N16/N18 remoto: proveedor, OAuth y autorización explícita siguen bloqueados.
