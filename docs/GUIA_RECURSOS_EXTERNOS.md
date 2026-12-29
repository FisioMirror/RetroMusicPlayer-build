# Guía de Recursos Externos — Cómo resolver los bloqueos

**Fecha:** 28-dic-2026
**Autor:** Vibe Agent
**Propósito:** Guía paso a paso para obtener las keys/tokens/OAuth necesarios y configurarlos de forma segura en la app.

---

## Índice

1. [AudD (identificación por audio)](#1-audd)
2. [AcoustID user key](#2-acoustid)
3. [Fanart.tv / TheAudioDB](#3-fanarttheaudiodb)
4. [NVIDIA API key](#4-nvidia)
5. [Proveedores de streaming (OAuth)](#5-streaming-oauth)
6. [TTS neuronal (Piper/Kokoro)](#6-tts-neuronal)
7. [Last.fm Pro](#7-lastfm-pro)
8. [CI / Toolchain / Dispositivo](#8-ci-toolchain)

---

## 1. AudD

**Para qué:** Identificación de canciones por huella de audio (Shazam-like).
**Estado actual:** Implementado en `AuddService.kt`, requiere token y consentimiento. El APK de CI ya trae el token inyectado desde el secret `RETRO_AUDD_TOKEN` como `BuildConfig.AUDD_API_TOKEN_DEFAULT` (si el usuario guarda otro en la UI, manda el suyo). Cuenta probada (HTTP 200).

### Cómo obtener el token

1. Ir a https://audd.io/
2. Crear cuenta gratuita
3. Generar API token en el dashboard
4. plan gratuito: ~100 requests/día (suficiente para uso personal)

### Configuración en la app

1. Abrir la app → Ajustes → Identificación de audio
2. Activar «Identificación por huella (AudD)»
3. Pegar el token en el campo «Token de AudD»
4. Aceptar el consentimiento de subida de audio (requerido por AudD)

### Consentimiento requerido

AudD requiere que el usuario autorice explícitamente la subida de audio a sus servidores. La app:
- No sube audio hasta que el usuario lo autorice
- Limita subidas a 10 MB por request
- No reintenta subidas automáticamente
- Bloquea contenido del baúl antes de cualquier llamada de red

### Verificación

- [ ] Token configurado en la app
- [ ] Consentimiento de subida aceptado
- [ ] Prueba con una canción conocida
- [ ] Verificar que el resultado es correcto

---

## 2. AcoustID

**Para qué:** Proveedor legado de identificación por huella (Chromaprint).
**Estado actual:** Implementado como fallback. Requiere user key antes de 2027-01-01. App key y user key ya se inyectan desde los secrets `RETRO_ACOUSTID_APP_KEY`/`RETRO_ACOUSTID_USER_KEY` como `BuildConfig.*_DEFAULT`; el error 21 (`user_key_required`) muestra un mensaje con dónde cargarla. Probado: la API acepta las credenciales y valida parámetros (falta prueba con huella real en dispositivo).

### Cómo obtener la user key

1. Ir a https://acoustid.org/
2. Crear cuenta (si no la tenés)
3. Ir a «API Keys» en el dashboard
4. Generar una «User Key»

### Error 21 — user_key_required

A partir del 2027-01-01, AcoustID rechaza requests sin user key con error 21.
La app ya maneja este error y muestra un mensaje claro al usuario.

### Configuración en la app

1. Ajustes → Identificación de audio → Proveedor legado
2. Pegar la «User Key» en el campo correspondiente
3. La app la envía como header `Acoustid-User-Key`

### Verificación

- [ ] User key configurada
- [ ] Prueba de identificación funciona
- [ ] No aparece error 21

---

## 3. Fanart.tv / TheAudioDB

**Para qué:** Portadas de artista, fondos y logos.
**Estado actual:** Implementado en `FanartTvService` y `AudioDbService`. La API key de Fanart.tv se inyecta desde el secret `RETRO_FANART_TV_API_KEY` (`BuildConfig.FANART_TV_API_KEY_DEFAULT`); TheAudioDB usa la key pública `123` por defecto. Probado: Fanart.tv 200 (con `artistbackground`), TheAudioDB 200; logos de artista visibles en la ficha (A6, pendiente validar en dispositivo).

### Fanart.tv

1. Ir a https://fanart.tv/
2. Crear cuenta
3. Generar API key en el dashboard
4. plan gratuito: ~2000 requests/día

### TheAudioDB

1. Ir a https://www.theaudiodb.com/
2. Crear cuenta
3. Generar API key (test key: `123` para desarrollo)
4. plan premium para más requests

### Configuración en la app

1. Ajustes → Portadas de artista
2. Activar «Fanart.tv» y/o «TheAudioDB»
3. Pegar las API keys en los campos correspondientes

### Verificación

- [ ] API keys configuradas
- [ ] Portadas de artista se cargan correctamente
- [ ] Fondos y logos se muestran en la ficha de artista

---

## 4. NVIDIA API key

**Para qué:** Sugerencias de metadatos con IA (DJ-META-AI).
**Estado actual:** Implementado en `NvidiaAiMetadataAssistant`. Modelo vigente: `qwen/qwen4-35b-a3b` (el anterior `meta/llama-3.1-8b-instruct` quedó EOL, HTTP 410). La key se inyecta desde el secret `RETRO_NVIDIA_API_KEY` (`BuildConfig.NVIDIA_API_KEY_DEFAULT`); si el usuario guarda una en la UI, se cifra en Keystore y manda esa; `clear()` desactiva también la default. Probado contra la API: devuelve JSON real.

### Cómo obtener la API key

1. Ir a https://build.nvidia.com/
2. Crear cuenta
3. Generar API key en el dashboard
4. plan gratuito: ~1000 requests/mes

### Configuración en la app

1. Ajustes → DJ IA → Suggestions NVIDIA
2. Activar «Usar NVIDIA AI para metadatos»
3. Pegar la API key
4. La app la almacena cifrada en Android Keystore

### Consentimiento por uso

Cada vez que la app usa NVIDIA AI:
- Muestra qué campos se enviarán (título, artista, álbum, etc.)
- Requiere confirmación del usuario
- Muestra preview antes de aplicar
- Nunca aplica sugerencias en silencio

### Verificación

- [ ] API key configurada y cifrada
- [ ] Consentimiento por uso funciona
- [ ] Preview antes de aplicar
- [ ] No se envían datos del baúl

---

## 5. Proveedores de streaming (OAuth)

**Para qué:** Reproducción online completa, recomendaciones con cuenta, transferencia de playlists.
**Estado actual:** Solo previews de 30s implementados. Requiere proveedor, SDK/OAuth y autorización. Los secrets de Spotify que se habían cargado se eliminaron porque el workflow no los usa y la app no tiene flujo OAuth: N16 sigue bloqueado por decisión/registro de app del usuario.

### Proveedores disponibles

| Proveedor | OAuth | API | Notas |
|-----------|-------|-----|-------|
| Spotify | Sí | Sí | Requiere app registration |
| Deezer | Sí | Sí | Requiere app registration |
| Tidal | Sí | Limitada | Requiere aprobación |
| YouTube Music | Sí | Sí | Requiere Google Cloud project |
| YouTube Data API | Sí | Sí | Para playlists |

### Pasos para configurar un proveedor

1. **Registrar app en el proveedor**
   - Spotify: https://developer.spotify.com/dashboard
   - Deezer: https://developers.deezer.com/
   - YouTube: https://console.cloud.google.com/

2. **Obtener Client ID y Client Secret**

3. **Configurar redirect URI**
   - Para Android: `https://tu-dominio.com/oauth/callback` o schema personalizado

4. **Implementar OAuth flow en la app**
   - La app ya tiene la infraestructura (`PlaylistTransferPlanner`)
   - Falta: SDK del proveedor + tokens seguros

5. **Solicitar scopes mínimos**
   - Solo los necesarios (ej: `playlist-read`, `playlist-write`)

### Seguridad

- Tokens se almacenan en Android Keystore (cifrado)
- Tokens nunca se loguean ni se envían a terceros
- Revocación de tokens al desinstalar o cambiar de cuenta

### Verificación

- [ ] Proveedor elegido
- [ ] App registrada en el proveedor
- [ ] Client ID/Secret configurados
- [ ] OAuth flow probado
- [ ] Tokens almacenados de forma segura

---

## 6. TTS neuronal (Piper/Kokoro)

**Para qué:** Voz del DJ entre bloques (N9, DJ-V-B).
**Estado actual:** Bloqueado externamente. `piper-jni 1.4.1` no trae binarios Android y no hay builds oficiales de Piper/Kokoro/Chromaprint para Android sin compilar con NDK. La app usa el TTS del sistema como fallback (stingers DJ-V-A y voz neuronal DJ-V-B quedan bloqueados hasta que existan binarios).

### Opciones

| Opción | Estado | Notas |
|--------|--------|-------|
| TTS del sistema | ✅ Disponible | Ya implementado como fallback |
| Piper (ONNX) | ❌ Sin binarios Android | Requiere NDK/fork |
| Kokoro (ONNX) | ❌ Sin binarios Android | Requiere NDK/fork |
| sherpa-onnx | ⚠️ Posible | Requiere compilación |

### Alternativa: TTS del sistema

La app ya usa el TTS del sistema Android como fallback. Es:
- Offline
- Sin licenses adicionales
- Disponible en todos los dispositivos

### Si querés TTS neuronal:

1. Compilar binarios ONNX para Android (requiere NDK)
2. O usar un servicio TTS en la nube (requiere API key)
3. O waiting for official Android support

### Verificación

- [ ] TTS del sistema funciona (ya implementado)
- [ ] Selector de voz DJ configurado
- [ ] Notas entre bloques se reproducen

---

## 7. Last.fm Pro

**Para qué:** Importar historial completo y lecturas pagadas.
**Estado actual:** Opcional. Solo necesario si querés funciones pagadas.

### Cómo obtener cuenta Pro

1. Ir a https://www.last.fm/
2. Suscribirse a Last.fm Pro ($3/mes)
3. La API key es la misma que la cuenta gratuita

### Configuración en la app

1. Ajustes → Scrobbling → Last.fm
2. Activar «Last.fm» y pegar API key + secret
3. La app ya soporta scrobbling, now playing y favoritos

### Verificación

- [ ] Cuenta Last.fm configurada
- [ ] Scrobbling funciona
- [ ] Now playing seactualiza
- [ ] Favoritos se sincronizan

---

## 8. CI / Toolchain / Dispositivo

**Para qué:** Build, tests y validación en dispositivo real.
**Estado actual:** Hay toolchain local y las suites `fdroid`/`normal` pasan; CI de GitHub sigue sin ejecutarse para esta rama porque el dispatch fue rechazado con HTTP 403.

### Toolchain local (opcional)

Si querés compilar localmente:

1. **Java 21:** https://adoptium.net/
2. **Android SDK 36:** https://developer.android.com/studio
3. **Gradle:** Ya incluido en el proyecto

### CI de GitHub

El workflow `.github/workflows/build-apk.yml` está configurado para:
- `assembleNormalDebug`
- `assembleFdroidDebug`
- `testNormalDebugUnitTest`

### Despachar CI manualmente

> **Actualización de la sesión actual:** no trabajar en `ci-test-apk`; la rama de trabajo es `vibe/dj-features-0cc467`. El dispatch manual para esta rama fue rechazado con `HTTP 403: Resource not accessible by integration`. El resultado histórico de `ci-test-apk` no valida los commits actuales de esta rama.

```bash
# Desde un terminal con gh CLI autenticado:
gh workflow run build-apk.yml --ref vibe/dj-features-0cc467
```

**Nota:** El dispatch manual fue rechazado con `HTTP 403` en sesiones anteriores.
Puede ser necesario:
- Verificar permisos del GitHub App
- Usar `workflow_dispatch` desde la UI de GitHub
- Push a rama `dev` (el workflow también escucha push a `dev`)

### Dispositivo de pruebas

- Poco X4 Pro (documentado en sesiones anteriores)
- ADB: `127.0.0.1:39689` o `127.0.0.1:37333` (conflicto documentado)
- Requiere: APK firmado + permiso de instalación

### Verificación

- [ ] Toolchain local instalado (opcional)
- [ ] CI despachado y en verde
- [ ] APK generado
- [ ] Prueba en dispositivo real

---

## Checklist general

- [ ] AudD token configurado
- [ ] AcoustID user key configurada
- [ ] Fanart.tv/TheAudioDB keys (si se usan)
- [ ] NVIDIA API key configurada
- [ ] Proveedor de streaming elegido y configurado
- [ ] TTS del sistema verificado
- [ ] Last.fm configurado (opcional)
- [ ] CI en verde
- [ ] Prueba en dispositivo real

---

## Contacto

Para dudas sobre esta guía, revisar:
- `AGENTS_CLAIMS.md` — estado de claims de archivos
- `AGENTS_COORD.md` — coordinación de agentes
- `AGENTS_CONVERSATIONS/` — notas de sesión
- `FEATURE_INVENTORY.md` — inventario de features
