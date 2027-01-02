# CONTEXTO DEL PROYECTO — RetroMusicPlayer + TagFlow

> Las reglas generales vigentes están en `PROJECT_RULES.md` y las contradicciones resueltas en `docs/RECONCILIACION_DOCUMENTAL.md`. Las secciones históricas de este archivo son referencia punto-en-el-tiempo.

**Fecha:** 27-dic-2026  
**Rama:** `copilot-integracion`  
**Repositorio:** `FisioMirror/RetroMusicPlayer` (fork) + espejo `FisioMirror/RetroMusicPlayer-build` (CI)  
**Dispositivo objetivo:** Poco X4 Pro, Android 13, arm64-v8a  
**ADB:** `127.0.0.1:37333` (puede cambiar, verificar con escaneo 30000-49999)

---

## 1. OBJETIVO GENERAL

Cerrar RetroMusicPlayer + TagFlow al 100%: integrar DJ IA, baúl, inventario completo, completar faltantes y documentar con evidencia real del dispositivo.

**Fase 1 (en orden estricto — Regla 13):** N13 → F6 → A8 → I3 → A7  
**Fase 2 (victorias rápidas):** K1–K3/N3, DJ-B3/5, E1, A2, cablear crossfade/ambient  
**Fase 3:** Análisis  
**Fase 4:** IA (LlmEngine, Qwen3.5, B6, N10–N11)  
**Fase 5:** Avanzado

**Regla 13:** No saltar entre funciones incompletas. Dejar cada función al 100% antes de pasar a la siguiente.

---

## 2. REGLAS GLOBALES (obligatorias)

| Regla | Descripción |
|-------|-------------|
| **Regla 13** | No saltar entre funciones incompletas. Dejar cada función al 100% (verificada en CI o dispositivo) antes de pasar a la siguiente. |
| **Regla 9** | Nada se borra sin confirmación explícita del usuario. Los archivos originales nunca se eliminan sin verificación SHA-256 previa. |
| **Regla 8** | Los eventos del baúl (in_vault) se excluyen de las estadísticas públicas y del scrobbling salvo opt-in explícito. |
| **Regla C2** | Credenciales y preferencias sensibles nunca se escriben en código fuente ni se loguean. |
| **Build local/CI** | Build local o CI según el entorno: local con JDK 21/SDK disponible; GitHub Actions cuando falte toolchain. |
| **Identidad de commit** | `FisioMirror <FisioMirror@users.noreply.github.com>` |
| **Token GitHub** | En `/public/projects/.infra/secrets.env` (no imprimir en logs ni chat) |
| **Token ntfy** | En `/public/.config/opencode/.env` (para avisos push) |
| **No usar** | `am force-stop com.foxdebug.acode`; `pgrep`/`pkill` no fiables en proot (usar escaneo `/proc`) |
| **Idioma de respuesta** | Español riopaltense (voseo), conversacional y directo |

---

## 3. ESTADO DE FUNCIONALIDADES (Fuente de verdad: FEATURE_INVENTORY.md)

### ✅ Fase 1 — base completada; cambios recientes pendientes de verificación

| ID | Función | Estado | Evidencia |
|----|---------|--------|-----------|
| N13 | Singleton `TaskCenter` en memoria con `TaskHandle.awaitActive()` | 🚧 | Base `bed28eb` verificada históricamente; los fixes `198da8d` y `74be962` evitan bloqueos y cancelan cooperativamente el trabajo al finalizar externamente, con regresiones en `TaskCenterTest`. Requiere CI/dispositivo para validar la iteración |
| F6 | Backup/export del baúl cifrado (PBKDF2 + AES-GCM, `.rmvault`) | ✅ | Verificado 100% en dispositivo: export 1938 B, restore correcto/incorrecto, sin duplicados |
| A8 | Restaurar original al archivo SAF (copia descifrada en documento original) | ✅ | Implementado y cableado. `VaultPickerFragment.startRestoreToOriginal()`, diálogos de permiso/confirmación, `TreeScan` profundidad 32+anti-ciclos, `pendingRestoreItemId`, excluye `vault_saf.xml` de backup/data_extraction |
| I3 | Suite de tests JVM con Robolectric 4.16.1 (547 tests, 0 fallos) | ✅ | CI verde run 52074140189. Tests: TaskCenter (11), ScrobbleRepository (5), ScrobbleDispatcher, ScrobbleKeyProvider, VaultItemDao (9), RoomMigration (23→29), VaultRepository (10), VaultSafAccess, TitleCleaner (7), ScrobbleProtocol |
| F3 | Metadatos genéricos del baúl (título/artista/álbum) | ✅ | Re-verificado en build `bed28eb` |
| F4/N12 | PIN `0000` en `vault_lock.xml`, `FLAG_SECURE` (screencap = 0 bytes) | ✅ | Re-verificado en build `bed28eb` |
| F1 | Importar carpetas/archivos al baúl (SAF + app storage) | ✅ | Auditado 21-dic |

### 🚧 Fase 2 — En curso (Victorias rápidas)

| ID | Función | Estado | Notas |
|----|---------|--------|-------|
| A8 | Restaurar original al archivo SAF | ✅ Hecho | Validación pendiente en dispositivo tras CI verde |
| I3 | Tests JVM (Robolectric 4.16.1) | ✅ Hecho | CI verde 547 tests |
| J7 | Baúl: almacenamiento, importación, acceso oculto | 🚧 | A8 implementado; pendiente paridad visual completa |
| DJ-A1 | Crossfade adaptativo (SilenceDetector) | 🚧 | `CrossFadePlayer` ya aplica `DjAdaptiveCrossfade.plan()` con opt-in; faltan validación en dispositivo y cableado de `AmbientSceneController` |
| DJ-A4 | Silencios/intro-outro | ✅ | Verificado CI run 51260313365 (251 tests) |
| DJ-B1 | Sesiones por bloques | ✅ | Verificado CI run 51241222394 (166 tests) |
| DJ-B2 | Smart Mixes (idioma + similitud offline) | ✅ | Verificado CI run 51232131847 (107 tests) |
| DJ-B3 | Recomendaciones offline | ✅ | Verificado CI run 51318912893 (346 tests) |
| DJ-B4 | Anti-fatiga (decaimiento temporal) | ✅ | Verificado CI run 51241222394 |
| DJ-B5 | Controles en vivo | 🚧 | `DjVoiceCommands` implementado (20 tests), falta validación en dispositivo |
| DJ-B6 | Curaduría temporal (momento del día) | ✅ | Verificado CI run 51241222394 |
| DJ-D1 | Perfil de gustos local | ✅ | Verificado CI run 51239258057 (127 tests) |
| DJ-D2 | Radar de salud de biblioteca | ✅ | Verificado CI run 51241222394 |
| DJ-D3 | Sesión de rescate | ✅ | Verificado CI run 51254624956 (239 tests) |
| DJ-D4 | Modo Cápsula | ✅ | Verificado CI run 51243138633 (186 tests) |
| E1 | Aviso doble scrobble (Pano instalado + nativo activo) | 🚧 | `PanoScrobblerDetector`, `hasDoubleScrobbleRisk()`, `avoid_double_scrobble`, UI en `ScrobbleSettingsFragment` |
| A2 | Persistir descartes (skip/dismiss) | 🚧 | `PreferenceUtil.dismissedSongIds`, `TasteProfile.fromEvents()` filtra descartados |
| K1-K3/N3 | Importación asistida (bloque Y) | 🚧 | `ImportAssistant`, diálogo conectado a `VaultPickerFragment`, selección/progreso/resultados, duplicados SHA-256 y destino baúl/biblioteca implementados en `30aeba2`; faltan build/tests CI y validación en dispositivo |
| N14 | Corte de conexiones HTTP de la app | 🚧 | `NetworkPolicy` y `withNetworkPolicy()` aplicadas a los clientes HTTP fuera del POC de YouTube, incluido scrobbling, IA y modelos; `LrcUtils` bloquea `HttpURLConnection`. Falta CI/JUnit/dispositivo y auditoría de SDKs de terceros |

### ⛔ Bloqueados / Descartados

| ID | Función | Estado | Motivo |
|----|---------|--------|--------|
| G5 | Ecualizador interno | 🟡 Reabierto | La decisión de no implementar queda reabierta; se puede implementar con las reglas técnicas y de privacidad aplicables |
| I2 | Build local aarch64 | ⛔ | Faltan SDK 36/aapt2 x86-64/JDK 21; solo CI de GitHub |
| C3 | Reconocimiento del entorno | 🚧 | Requiere RECORD_AUDIO + spec; no en manifest |
| DJ-V-B | TTS neuronal local (Piper/sherpa-onnx) | 🚧 | AAR y assets empaquetados; fallback al TTS del sistema; falta validar síntesis real en dispositivo. Kokoro no está implementado |
| DJ-V-C | ElevenLabs API | ✅ | Opt-in, desactivada por defecto, API key del usuario |
| C3 | Recomendación del entorno | 🚧 | Requiere permiso RECORD_AUDIO |

---

## 4. ARCHIVOS RELEVANTES (rutas en el repo)

| Archivo | Propósito |
|---------|-----------|
| `app/src/main/java/code/name/monkey/retromusic/fragments/stats/VaultPickerFragment.kt` | Baúl privado: importación SAF, restauración original, menú de opciones (4 ítems) |
| `app/src/main/java/code/name/monkey/retromusic/fragments/stats/VaultRepository.kt` | Copia cifrada, verificación SHA-256, addToVault, restoreToOriginal, markOriginalRestored, deleteItem |
| `app/src/main/java/code/name/monkey/retromusic/service/vault/VaultSafAccess.kt` | Permisos SAF persistibles (árbol + documento) |
| `app/src/main/java/code/name/monkey/retromusic/service/vault/VaultCipher.kt` | Interfaz de cifrado para tests JVM |
| `app/src/main/java/code/name/monkey/retromusic/service/vault/VaultCryptoStore.kt` | Implementación de cifrado (Android Keystore, AES-GCM) |
| `app/src/main/java/code/name/monkey/retromusic/service/staging/StagingAssetDraft.kt` | Borrador temporal de ingesta (K1–K3/N3) |
| `app/src/main/java/code/name/monkey/retromusic/service/staging/ImportAssistant.kt` | Orquestador de ingesta asistida |
| `app/src/main/java/code/name/monkey/retromusic/fragments/stats/ImportAssistantDialogFragment.kt` | UI de hoja de importación asistida |
| `app/src/main/java/code/name/monkey/retromusic/util/PanoScrobblerDetector.kt` | Detección de Pano Scrobbler instalado (E1) |
| `app/src/main/java/code/name/monkey/retromusic/util/ScrobbleKeyProvider.kt` | Credenciales y preferencias de scrobbling (E2/E3/E4/E1) |
| `app/src/main/java/code/name/monkey/retromusic/repository/ScrobbleDispatcher.kt` | Orquestador de envío de scrobbles (LB/Last.fm, backoff, cola) |
| `app/src/main/java/code/name/monkey/retromusic/repository/ScrobbleRepository.kt` | Filtro `shouldScrobble` (duración, baúl, opt-in) |
| `app/src/main/java/code/name/monkey/retromusic/repository/ScrobbleQueueRepository.kt` | Cola persistente JSON en `filesDir` |
| `app/src/main/java/code/name/monkey/retromusic/service/djia/TasteProfile.kt` | Perfil de gustos local (DJ-D1) |
| `app/src/main/java/code/name/monkey/retromusic/service/djia/DjIaEngine.kt` | Motor determinista DJ (DJ-LLM-C) |
| `app/src/main/java/code/name/monkey/retromusic/service/djia/DjAdaptiveCrossfade.kt` | Crossfade adaptativo (DJ-A1) |
| `app/src/main/java/code/name/monkey/retromusic/service/djia/DayPartMixPlanner.kt` | Planificador por momento del día (DJ-B6) |
| `app/src/main/java/code/name/monkey/retromusic/service/djia/ArtistFatigueDecay.kt` | Decaimiento temporal anti-fatiga (DJ-B4) |
| `app/src/main/java/code/name/monkey/retromusic/service/djia/DjVoiceCommands.kt` | Parser de comandos de voz (DJ-B5) |
| `app/src/main/java/code/name/monkey/retromusic/service/djia/SilenceDetector.kt` | Detección de silencios/intro-outro (DJ-A4) |
| `app/src/main/java/code/name/monkey/retromusic/service/djia/TrackSimilarity.kt` | Similitud offline (DJ-B2/B3) |
| `app/src/main/java/code/name/monkey/retromusic/service/djia/RecommendationEngine.kt` | Recomendaciones offline (DJ-B3) |
| `app/src/main/java/code/name/monkey/retromusic/service/djia/CapsuleModel.kt` / `CapsuleExportImport.kt` | Modo Cápsula DJ (DJ-D4) |
| `app/src/main/java/code/name/monkey/retromusic/repository/DuplicateScanRepository.kt` | Dedup por huella (C4) |
| `app/src/main/java/code/name/monkey/retromusic/service/tasks/TaskCenter.kt` | Centro de tareas (N13) |
| `app/src/main/java/code/name/monkey/retromusic/db/RoomMigrations.kt` | Migraciones Room 23→29 |
| `app/src/main/java/code/name/monkey/retromusic/service/vault/VaultStore.kt` | Capa de bajo nivel del vault (`filesDir/vault/`) |
| `app/src/main/java/code/name/monkey/retromusic/service/vault/VaultLockManager.kt` / `VaultPinHasher.kt` | Bloqueo PIN del baúl |
| `app/src/main/res/xml/pref_scrobble.xml` | Preferencias de scrobbling (incluye `avoid_double_scrobble` E1) |
| `app/src/main/res/xml/pref_dj_ia.xml` | Preferencias de DJ IA |
| `app/src/main/res/values/strings.xml` | Strings de la app |
| `app/src/main/AndroidManifest.xml` | Manifiesto (incluye `tools:overrideLibrary` para MediaPipe minSdk 28) |
| `app/src/test/AndroidManifest.xml` | Manifiesto de tests (overrideLibrary para tests) |
| `app/build.gradle.kts` | Build de la app (incluye Robolectric 4.16.1, `testOptions.unitTests.isIncludeAndroidResources = true`) |
| `FEATURE_INVENTORY.md` | Inventario completo de funcionalidades (fuente de verdad) |
| `docs/IMPLEMENTATION_MAP.md` | Mapa de implementación (cómo exprimir cada función) |
| `docs/AUDIT_FEATURES.md` | Auditoría funcional (veredicto por ID) |
| `docs/DJ_IA_PLAN.md` | Plan DJ IA (bloques A/B/C, roadmap) |
| `docs/APK_NOTES.md` | Notas de APK de referencia (AutomaTag) |
| `docs/research/01`–`09` | Investigación detallada por tema |
| `CONTEXTO.md` | Este archivo |

---

## 5. TESTS (I3 — Suite JVM con Robolectric)

| Archivo de test | Tests | Qué cubre |
|-----------------|-------|-----------|
| `service/tasks/TaskCenterTest.kt` | 11 | start/update/complete/fail/togglePause/awaitActive pausa y cancel/TaskCancelledException/cancel callback+idempotencia/clearFinished/remove/trimFinished 30 |
| `repository/ScrobbleRepositoryTest.kt` | 5 | dur<=0 exige ≥30 s, evento del baúl sin opt-in no scrobblea |
| `repository/ScrobbleDispatcherTest.kt` | ~8 | envío LB/LF, 401/429/29/10, backoff, `ingestPendingEvents` primer watermark 0 no backfill |
| `util/ScrobbleKeyProviderTest.kt` | ~7 | preferencias, opt-in baúl, clear, opt-in legacy |
| `db/VaultItemDaoTest.kt` | 9 | Room en memoria, insert/dup SHA/listAll/find/delete/setOriginalDeleted/updateCustomMetadata/clearAll |
| `db/RoomMigrationTest.kt` | 1 | migración 23→29 con `FrameworkSQLiteOpenHelperFactory`, tabla `PlaylistEntity`/`playlist_id`/`playlist_name` |
| `fragments/stats/VaultRepositoryTest.kt` | 10 | copy+sha256+tamaño+título "audio"+migra, dedup por sha, deleteItem borra blob+fila, verificación fallida limpia blob, restoreToOriginal escribe y borra copia temporal, markOriginalRestored, listByIds vacío no consulta DAO |
| `service/vault/VaultSafAccessTest.kt` | 4 | persistencia árbol, permiso perdido, acceso persistido |
| `util/TitleCleanerTest.kt` | 7 | limpieza de sufijos basura, `clean("   ")==""` |
| `network/ScrobbleProtocolTest.kt` | 4 | firma Last.fm MD5, parser éxito/error/texto plano |

**Total: 547 tests, 0 fallos, 0 errores (CI run 52074140189)**

---

## 6. FLUJO DE TRABAJO (CI + Dispositivo)

### Commit y Push
```bash
git add -A <archivos>
git -c user.name=FisioMirror -c user.email=FisioMirror@users.noreply.github.com commit -m "feat(...): descripción"
git push fork copilot-integracion
git push "https://x-access-token:${GITHUB_TOKEN}@github.com/FisioMirror/RetroMusicPlayer-build.git" HEAD:refs/heads/copilot-integracion
curl -sS -X POST -H "Authorization: Bearer $GITHUB_TOKEN" -H "Accept: application/vnd.github+json" "https://api.github.com/repos/FisioMirror/RetroMusicPlayer-build/actions/workflows/build-apk.yml/dispatches" -d '{"ref":"copilot-integracion"}'
```

### Verificar CI
```bash
curl -sS -H "Authorization: Bearer $GITHUB_TOKEN" "https://api.github.com/repos/FisioMirror/RetroMusicPlayer-build/actions/workflows/463330553/runs?per_page=1"
```

### Descargar APK
```bash
# Obtener ID del artifact
curl -sS -H "Authorization: Bearer $GITHUB_TOKEN" "https://api.github.com/repos/FisioMirror/RetroMusicPlayer-build/actions/runs/<RUN_ID>/artifacts"
# Descargar ZIP
curl -sS -L -H "Authorization: Bearer $GITHUB_TOKEN" -H "Accept: application/vnd.github+json" "https://api.github.com/repos/FisioMirror/RetroMusicPlayer-build/actions/artifacts/<ARTIFACT_ID>/zip" -o retro_apk.zip
```

### Instalar en dispositivo (Poco X4 Pro, ADB en 39689)
```bash
adb kill-server && adb start-server && adb connect 127.0.0.1:39689
adb -s 127.0.0.1:39689 install -r retro_apk/normal/debug/app-normal-debug.apk
```

### Verificar en dispositivo
```bash
# Ver si la app está en primer plano
adb -s 127.0.0.1:39689 shell dumpsys activity activities | grep -E "ResumedActivity|topResumedActivity"

# Ver UI (dump de accesibilidad)
python3 /tmp/opencode/uihelper.py dump  # requiere ADB_DEV=127.0.0.1:39689

# Ver base de datos (copiar WAL+SHM+DB juntos)
adb -s 127.0.0.1:39689 exec-out "run-as code.name.monkey.retromusic.debug cat databases/playlist.db" > /tmp/playlist.db
adb -s 127.0.0.1:39689 exec-out "run-as code.name.monkey.retromusic.debug cat databases/playlist.db-wal" > /tmp/playlist.db-wal
adb -s 127.0.0.1:39689 exec-out "run-as code.name.monkey.retromusic.debug cat databases/playlist.db-shm" > /tmp/playlist.db-shm
python3 -c "import sqlite3; con = sqlite3.connect('/tmp/playlist.db'); print(list(con.execute('SELECT * FROM vault_items')))"
```

### Ver archivos del baúl
```bash
adb -s 127.0.0.1:39689 shell "run-as code.name.monkey.retromusic.debug ls -la files/vault/"
adb -s 127.0.0.1:39689 shell "run-as code.name.monkey.retromusic.debug cat shared_prefs/vault_lock.xml"
```

---

## 7. CÓMO PROBAR EN DISPOSITIVO (Poco X4 Pro)

### Pantalla del baúl
1. Abrir app → Estadísticas (botón en navegación inferior)
2. Zona de gestos (esquina superior derecha): **long-press** abre el baúl
3. Si está bloqueado: ingresar PIN `0000` → tocar "Desbloquear"
4. Una vez desbloqueado: ver lista de ítems del baúl

### Menú de opciones del baúl (long-press en un ítem)
1. Reproducir en privado
2. Editar metadatos (título/artista/álbum)
3. Restaurar original (diálogo de confirmación)
4. Quitar del baúl (con confirmación)

### Restaurar original (A8)
1. Long-press en ítem → "Restaurar original"
2. Si no tiene URI SAF → diálogo "Sin archivo original"
3. Si tiene URI SAF pero sin permiso de escritura → diálogo "Permiso de carpeta" → "Elegir carpeta" → seleccionar Download → reintenta
4. Si tiene permiso → escribe copia descifrada en ubicación original → "Archivo original restaurado"

### Importar al baúl (F1)
1. "Elegir carpeta" o "Elegir archivos" en pantalla del baúl
2. Seleccionar árbol SAF o archivos sueltos
3. Los archivos se copian cifrados a `filesDir/vault/` con SHA-256 verificado

---

## 7. PRÓXIMOS PASOS (Fase 2)

| ID | Tarea | Estado |
|----|-------|--------|
| T2 | Hoja de importación asistida con pasos saltables (UI) | `ImportAssistantDialogFragment` creado; faltan layouts completos y wiring |
| T3 | Detección de duplicados previo en hoja de importación | `ImportAssistant` ya detecta duplicados por SHA-256 |
| T4 | Elección de destino (vault vs biblioteca) | Pendiente |
| T10 | Validar en dispositivo (Poco X4 Pro) | Pendiente (ADB en 39689) |

### Tareas en CI (pendiente verificación)
- Run 52155435667 (commit d7054de): `in_progress` — incluye todos los cambios de Fase 2 (ImportAssistantDialogFragment, PreferenceUtil, TasteProfile, Constants, CrossFadePlayer fix)

---

## 8. CONTACTO Y RECURSOS

- **Repo principal:** https://github.com/FisioMirror/RetroMusicPlayer (rama `copilot-integracion`)
- **Espejo CI:** https://github.com/FisioMirror/RetroMusicPlayer-build (rama `copilot-integracion`)
- **CI Workflow:** `.github/workflows/build-apk.yml` (disparado por `workflow_dispatch` o push a `copilot-integracion`)
- **APKs archivados:** `/public/projects/RetroMusicPlayer-APK/`
- **Backups:** `/public/projects/.infra/opencode-backup/` (automáticos cada 30 min y por mensaje)
- **NTFY (avisos):** topic configurado en `/public/.config/opencode/.env`

---

**Regla de oro:** No marcar ✅ sin prueba en dispositivo o CI verde. No saltar entre funciones incompletas (Regla 13). Nada se borra sin confirmación explícita (Regla 9).