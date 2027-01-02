# AGENTS.md

> Las reglas generales vigentes están en `PROJECT_RULES.md`. Esta guía no sobrescribe esas decisiones; las bitácoras históricas se conservan como referencia punto-en-el-tiempo.

Guidance for coding agents working in this repository.

## Project Shape

- This is an Android music player, not a Compose or SwiftUI app.
- Work from the repository root and use the checked-in Gradle wrapper.
- Main modules are `:app` and `:appthemehelper`.
- App code lives under `app/src/main/java/code/name/monkey/retromusic`.
- Product flavors matter:
  - `normal` contains Play Billing, Cast, and Play-only behavior.
  - `fdroid` contains stubs or alternative implementations for store-free builds.
- Keep flavor-specific code in `app/src/normal` or `app/src/fdroid`; do not reference normal-only classes from `main`.

## Build And Verification

- Use Java 21 and the checked-in Gradle wrapper.
- Build local or CI depends on the environment: use local Gradle when JDK 21 and the Android SDK are available; otherwise use GitHub Actions.
- For a faster local loop, use focused module tasks such as:
  - `./gradlew :app:assembleNormalDebug`
  - `./gradlew :app:assembleFdroidDebug`
  - `./gradlew :app:testNormalDebugUnitTest`
  - `./gradlew :app:testFdroidDebugUnitTest`
- The repo has a substantial JVM/Robolectric test suite; run the relevant tests when changing code.
- `.github/workflows/build-apk.yml` builds `normal` and `fdroid` and runs `testNormalDebugUnitTest`.
- General project rules are in `PROJECT_RULES.md`; this guide does not override them.

## Architecture Rules

- `App.kt` owns app startup, Koin startup, billing, crash handling, shortcuts, wallpaper accent setup, and default preferences.
- `MainModule.kt` is the dependency injection map. Add new repositories, services, and ViewModels there instead of constructing them ad hoc in UI code.
- `Repository` and `RealRepository` are the app-level data facade. Prefer repository/ViewModel changes over direct data access from fragments or adapters.
- Room state is in `RetroDatabase` and related DAOs/entities under `db/`. If a schema changes, add a real migration and wire it into `Room.databaseBuilder(...).addMigrations(...)`.
- MediaStore, Room, tag editing, backup/restore, image decoding, and playlist operations must stay off the main thread. Prefer `viewModelScope` or lifecycle-aware scopes with `Dispatchers.IO`.
- Avoid unowned background work from adapters, dialogs, or menu helpers. If existing code uses it, keep new work tighter and lifecycle-aware.
- Keep UI state in ViewModels where possible. Fragments should coordinate views, navigation, and observers rather than becoming data/business logic owners.

## Android UI Rules

- This app uses XML layouts, Fragments, ViewBinding, Material Components, and Navigation/Safe Args. Match those patterns.
- Reuse existing base fragments, adapters, dialogs, extensions, and helper utilities before adding new framework patterns.
- Keep `app/src/main/res/navigation/*.xml` in sync with fragment argument changes.
- Put user-visible strings in resources. Use `donottranslate.xml` only for non-translatable constants.
- Respect the existing theme system: `appthemehelper`, Material attrs, `values/colors*.xml`, `values/styles*.xml`, dimensions, and night/resource qualifiers.
- Avoid introducing Jetpack Compose for isolated screens unless the user explicitly asks for a larger UI migration.

## Playback, Artwork, And Performance

- Treat `MusicPlayerRemote`, `service/`, player fragments, widgets, Android Auto, notifications, and Cast as hot paths.
- Do not block playback or service callbacks with disk, network, MediaStore, Room, or artwork work.
- Use the existing Glide integration and `RetroGlideExtension` patterns for album art, artist art, palettes, widgets, and notifications.
- Clear or replace long-lived Glide targets when updating widgets/notifications to avoid leaking stale targets.
- Be cautious with large libraries: avoid repeated full-list sorting/filtering on the main thread and avoid decoding large artwork directly in render paths.
- Do not add music downloading or streaming behavior; the app is a local music player.

## Dependencies And Generated Files

- Keep dependency versions in `gradle/libs.versions.toml`.
- Use KSP-backed processors already configured for Room and Glide.
- Do not edit generated outputs, `.gradle/`, build folders, IDE metadata, or signing/local property files.
- Do not commit secrets such as `retro.properties`, `public.properties`, keystores, or API keys.

## Change Hygiene

- Start with `git status --short` and preserve unrelated user changes.
- Keep changes scoped; do not perform broad rewrites, dependency upgrades, or style-only churn unless requested.
- Match surrounding Kotlin/Java style and resource organization. This repo has both Kotlin and Java; prefer the local file's existing language and style.
- For significant features or refactors, implement directly and completely without requiring a prior plan or confirmation (user decision); only consult before irreversible or security-risky actions. See `CONTRIBUTING.md`.

---

## 📋 TRABAJO EN ESTE REPOSITORIO — Guía para Agentes

Si vas a trabajar en este repositorio, lee **primero** `CONTEXTO.md` y `AGENTS_COORD.md`. A continuación un resumen rápido de las reglas más importantes.

### 🎯 Estado actual del proyecto

| Fase | Funciones | Estado |
|------|-----------|--------|
| **Fase 1** | N13 (Centro de tareas), F6 (backup cifrado), A8 (restaurar original SAF), I3 (suite de tests JVM con Robolectric), F3 (metadatos del baúl), F4 (PIN/bloqueo), F1 (importar al baúl) | ✅ **100% cerrada** — CI verde, 547 tests, 0 fallos |
| **Fase 2** | DJ-A1 (crossfade adaptativo), DJ-A4 (silencios/intro-outro), DJ-B1 a DJ-B6, DJ-D1 a DJ-D4, E1 (aviso doble scrobble Pano), A2 (persistir descartes), K1-K3/N3 (importación asistida) | 🚧 **En curso** — algunas funciones implementadas, otras pendientes |

### 📜 Reglas globales (obligatorias)

| Regla | Qué significa |
|-------|---------------|
| **Regla 13** | No saltar entre funciones incompletas. Dejar cada función al 100% (verificada en CI o dispositivo) antes de pasar a la siguiente. |
| **Regla 9** | Nada se borra sin confirmación explícita del usuario. Los archivos originales nunca se eliminan sin verificación SHA-256 previa. |
| **Regla C2** | Credenciales y preferencias sensibles nunca se escriben en código fuente ni se loguean. |
| **Build local** | Build local o CI según el entorno: local con JDK 21/SDK disponible; GitHub Actions cuando falte toolchain. Ver `PROJECT_RULES.md`. |
| **Identidad de commit** | `FisioMirror <FisioMirror@users.noreply.github.com>` |
| **Token GitHub** | En `/public/projects/.infra/secrets.env` (no imprimir en logs ni chat) |
| **Token ntfy** | En `/public/.config/opencode/.env` (para avisos push) |
| **ADB del dispositivo** | Poco X4 Pro, Android 13, arm64-v8a. Puerto variable (buscar en 30000-49999 si cambia). Actualmente: `127.0.0.1:39689` |
| **No usar** | `am force-stop com.foxdebug.acode`; `pgrep`/`pkill` no fiables en proot (usar escaneo `/proc`) |

---

## 🗂️ Archivos que todo agente debe conocer

| Archivo | Propósito |
|---------|-----------|
| `CONTEXTO.md` | Reglas globales, estado de funcionalidades, archivos relevantes, flujo de trabajo CI+dispositivo |
| `AGENTS_COORD.md` | Tablero de tareas (quién hace qué, estado, bloqueos) |
| `AGENTS_CLAIMS.md` | Reclamos de archivos (quién está tocando qué, para no pisarse) |
| `AGENTS_COORD_STRATEGY.md` | Estrategia de trabajo multi-agente (claims, plantillas, checkpoints) |
| `FEATURE_INVENTORY.md` | Inventario completo de funcionalidades con estados |
| `docs/IMPLEMENTATION_MAP.md` | Cómo implementar cada función (más eficiente) |
| `docs/AUDIT_FEATURES.md` | Auditoría funcional (veredicto por ID) |
| `docs/DJ_IA_PLAN.md` | Plan DJ IA (bloques A/B/C, roadmap) |
| `docs/research/01`–`09` | Investigación detallada por tema |

---

## 🔧 Flujo de trabajo (CI + dispositivo)

### 1. Commit y push
```bash
git add -A <archivos>
git -c user.name=FisioMirror -c user.email=FisioMirror@users.noreply.github.com commit -m "feat(T2): descripción"
git push fork copilot-integracion
git push "https://x-access-token:${GITHUB_TOKEN}@github.com/FisioMirror/RetroMusicPlayer-build.git" HEAD:refs/heads/copilot-integracion
```

### 2. Disparar CI
```bash
curl -sS -X POST -H "Authorization: Bearer $GITHUB_TOKEN" -H "Accept: application/vnd.github+json" "https://api.github.com/repos/FisioMirror/RetroMusicPlayer-build/actions/workflows/build-apk.yml/dispatches" -d '{"ref":"copilot-integracion"}'
```

### 3. Verificar CI
```bash
curl -sS -H "Authorization: Bearer $GITHUB_TOKEN" "https://api.github.com/repos/FisioMirror/RetroMusicPlayer-build/actions/workflows/463330553/runs?per_page=1"
```

### 4. Descargar APK
```bash
# Obtener ID del artifact
curl -sS -H "Authorization: Bearer $GITHUB_TOKEN" "https://api.github.com/repos/FisioMirror/RetroMusicPlayer-build/actions/runs/<RUN_ID>/artifacts"
# Descargar ZIP
curl -sS -L -H "Authorization: Bearer $GITHUB_TOKEN" -H "Accept: application/vnd.github+json" "https://api.github.com/repos/FisioMirror/RetroMusicPlayer-build/actions/artifacts/<ARTIFACT_ID>/zip" -o retro_apk.zip
```

### 5. Instalar en el Poco X4 Pro
```bash
adb kill-server && adb start-server && adb connect 127.0.0.1:39689
adb -s 127.0.0.1:39689 install -r retro_apk/normal/debug/app-normal-debug.apk
```

### 6. Verificar en dispositivo
```bash
# Ver si la app está en primer plano
adb -s 127.0.0.1:39689 shell dumpsys activity activities | grep -E "ResumedActivity|topResumedActivity"

# Dump de UI (accesibilidad)
ADB_DEV=127.0.0.1:39689 python3 /tmp/opencode/uihelper.py dump

# Ver base de datos (copiar WAL+SHM+DB juntos)
adb -s 127.0.0.1:39689 exec-out "run-as code.name.monkey.retromusic.debug cat databases/playlist.db" > /tmp/playlist.db
python3 -c "import sqlite3; con = sqlite3.connect('/tmp/playlist.db'); print(list(con.execute('SELECT * FROM vault_items')))"
```

---

## 🔧 Coordinación multi-agente

Si vas a trabajar en este repositorio junto con otros agentes:

1. **Lee primero** `AGENTS_COORD.md` y `AGENTS_CLAIMS.md`.
2. **Reclama el archivo** que vas a tocar en `AGENTS_CLAIMS.md` antes de empezar.
3. **Cuando termines**, marca el archivo como `✅ Completo` en `AGENTS_CLAIMS.md`.
4. **Si necesitas un archivo que otro agente tiene**, espera a que lo libere o coordina directamente.
5. **Inactividad > 3 horas = derecho parcial perdido (regla del usuario, 28-dic-2026)**: si un agente está inactivo en su trabajo por más de 3 horas, pierde el derecho parcial sobre sus archivos reclamados y otro agente puede tomarlos. Recuperar ese derecho requiere autorización explícita del usuario. Ver `AGENTS_CLAIMS.md`.
6. **Commits atómicos**: cada agente commitea sus propios cambios con mensaje descriptivo.
7. **CI antes de declarar completo**: espera a que el CI pase antes de marcar una tarea como terminada.

---

## 📂 Estructura principal del código

| Ruta | Qué contiene |
|------|-------------|
| `app/src/main/java/code/name/monkey/retromusic/fragments/stats/` | Baúl privado, estadísticas, Wrapped, importación asistida |
| `app/src/main/java/code/name/monkey/retromusic/service/vault/` | Cifrado del baúl (AES-GCM, Android Keystore) |
| `app/src/main/java/code/name/monkey/retromusic/service/djia/` | Motor DJ IA (sesiones, smart mix, anti-fatiga, voz) |
| `app/src/main/java/code/name/monkey/retromusic/repository/` | Scrobbling (ListenBrainz/Last.fm), colas, duplicados |
| `app/src/main/java/code/name/monkey/retromusic/service/` | Reproductor, crossfade, ambiente (C3) |
| `app/src/main/java/code/name/monkey/retromusic/service/tasks/` | Centro de tareas (N13) |
| `app/src/main/java/code/name/monkey/retromusic/db/` | Room Database, migraciones, entidades |
| `app/src/main/java/code/name/monkey/retromusic/util/` | Utilidades (TitleCleaner, ScrobbleKeyProvider, PanoScrobblerDetector) |
| `app/src/main/res/xml/pref_scrobble.xml` | Preferencias de scrobbling |
| `app/src/main/res/values/strings.xml` | Strings de la app |
| `app/src/main/AndroidManifest.xml` | Manifiesto (incluye `tools:overrideLibrary` para MediaPipe) |
| `app/build.gradle.kts` | Build (incluye Robolectric 4.16.1) |

---

## ✅ Checklist antes de commitear

- [ ] `python3 /tmp/opencode/validate_kotlin.py <archivos_modificados>` pasa
- [ ] No hay archivos en conflicto con otros agentes (revisar `AGENTS_CLAIMS.md`)
- [ ] El commit tiene mensaje descriptivo con el ID de la tarea (ej: `feat(T2): ...`)
- [ ] Se actualizó `AGENTS_CLAIMS.md` liberando los archivos reclamados
- [ ] El CI pasó (verificar en GitHub Actions)

---

**Última actualización:** 27-dic-2026  
**Rama:** `copilot-integracion`  
**Último commit verde:** `bed28eb` (Fase 1 completa)
