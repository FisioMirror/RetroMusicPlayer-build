# Guía de uso — funciones nuevas (RetroMusicPlayer fork)

> Guía histórica revisada el 31-dic-2026. Las reglas generales vigentes están en `PROJECT_RULES.md`.

**Actualizada:** 21-dic-2026. Esta guía describe cómo se llega a cada función en la app real,
con las entradas exactas (menú, gesto o pantalla) y las limitaciones honestas de cada una.

> Convención: lo que está marcado con ⚠️ tiene una limitación conocida que conviene leer
> antes de depender de esa función.

---

## 1. Estadísticas (Wrapped)

**Entrada:** menú ⋮ (arriba a la derecha) → **Estadísticas**.

- Se abre con las tarjetas de resumen: minutos, canciones, artistas, días activos y porcentaje
  de saltos, más el top de canciones y artistas.
- **Período:** arriba hay cuatro botones — *Hoy*, *Semana*, *Mes*, *Año*. "Hoy" es el día de
  hoy local (desde la medianoche), no las últimas 24 horas.
- **Exportar:**
  - el botón flotante (▶/compartir) genera la **tarjeta como imagen PNG**;
  - el menú ⋮ de esa pantalla tiene **Exportar CSV** (una fila por reproducción, con género,
    duración, si se completó y si se saltó) y **Exportar JSON** (resumen + tops + eventos).
  - Lo exportado respeta el modo en el que estés viendo: en modo público **no** se incluyen
    las canciones del baúl.

### Modo privado (tres toques)

**Gesto:** tres toques seguidos (en menos de ~1,2 s) sobre la **esquina superior derecha**.

- Alterna entre ver todo (incluye el baúl) y ver solo lo público.
- El único aviso de que estás en modo privado es un punto sutil; **no hay botón visible**.
- Sirve para que nadie que te prestel el teléfono vea lo que escuchaste en privado.
- ⚠️ Si se te olvida que lo activaste, vas a ver números que no cuadran con lo público.

⚠️ El gesto es discreto a propósito: si se te olvida que activaste el modo privado, vas a ver
números que no cuadran con lo público. Mirá el punto indicador.

---

## 2. Baúl privado

**Entrada:** **mantené apretado** (long-press) sobre la misma esquina superior derecha de la
pantalla de Estadísticas. No aparece en ningún menú.

- **Agregar:** tocá *Elegir carpeta* (toma una carpeta completa y todo lo que haya adentro,
  hasta 8 niveles de profundidad) o *Elegir archivos*. Los archivos se **copian** al
  almacenamiento privado de la app (`filesDir/vault/`) y se cifran con AES-GCM; el original
  queda donde estaba.
- **Reproducir:** la lista aparece debajo. **Tocar** un ítem lo reproduce. *Reproducir todo*
  y *Aleatorio* arman la cola con todo el baúl.
- **Quitar:** mantené apretado un ítem y confirmá. Borra la copia privada; **tus originales
  no se tocan**.
- **Respaldar/restaurar:** *Respaldo cifrado* crea un archivo portable protegido por contraseña
  (mínimo 8 caracteres). Al restaurarlo, combina canciones y omite duplicados. El respaldo no
  guarda las URIs de origen, que dependen del dispositivo.

### Qué es privado y qué no

| Sí | Todavía no |
|---|---|
| Las canciones del baúl no aparecen en Canciones/Álbumes/Artistas; la notificación usa texto genérico y conserva la acción de favorito | ⚠️ Pano necesita leer la MediaSession con metadatos reales. Los controles multimedia de la pantalla bloqueada o Android Auto podrían mostrarlos; validar en dispositivo |
| No se indexan en MediaStore (otras apps no las ven); los blobs están cifrados con una clave no exportable de Android Keystore | Durante la reproducción se crea una caché descifrada temporal dentro del almacenamiento privado de la app |
| El scrobbling del baúl se configura por destino (ListenBrainz, Last.fm y Pano), apagado por defecto | ⚠️ Al permitir Pano se comparte título/artista en MediaSession; Android, Android Auto y otras apps autorizadas podrían mostrarlos |
| El baúl no emite los broadcasts públicos `com.android.music.*` | |

En Ajustes → Scrobbling podés elegir la privacidad visual **Discreto**, **Equilibrado** o
**Completo**. La acción **Favorito** sigue disponible en la notificación. Discreto oculta los
metadatos de la notificación y su versión pública en lockscreen; Equilibrado muestra los datos
en el panel pero no en esa versión pública; Completo los muestra en ambos. Si habilitás Pano,
la MediaSession real sigue siendo accesible para scrobbling y Android podría mostrar esos datos
en sus propios controles multimedia aunque la notificación de la app esté genérica.

---

## 3. Editor de canciones (tags, metadatos, letras, portadas)

**Entrada:** abrís una canción → editor de tags (el mismo de siempre).

Arriba hay cuatro acciones:

1. **Identificar** (ícono de lupa) — huella acústica: Chromaprint → AcoustID → MusicBrainz.
   La primera vez te pide tu **App key** y **User key** de AcoustID (se guardan en el
   dispositivo, nunca se comparten). A partir de ahí te muestra la coincidencia y podés
   *Aplicar a los campos*.
   ⚠️ AcoustID va a exigir la user key de forma obligatoria desde el 1-ene-2027; por eso el
   campo existe desde ahora.
2. **Buscar metadatos** (menú ⋮) — una sola pasada que busca en **MusicBrainz**, baja la
   **letra** de **LRCLIB** y valida una **portada** (Cover Art Archive → Deezer → iTunes).
   Al aplicar rellena título, artista, álbum, género, año, **la letra** y **carga la portada**.
   ⚠️ Respeta los límites de las APIs (MusicBrainz ~1 búsqueda por segundo): si editás muchos
   archivos seguidos, va a ir pausado a propósito para que no te baneeen.
3. **Analizar con DJ IA** (menú ⋮) — análisis de la letra y el título con el modelo local.
   Si no instalaste el pack, avisa que está en modo determinista (más burdo) y cómo mejorarlo.
   ⚠️ El botón "usar como género" aplica el *tema* detectado (2 palabras), que es aproximado.
4. **Analizar audio con IA** (menú ⋮) — clasificación del audio real con YAMNet: género,
   ambiente, instrumentos y escena. Necesita el modelo descargado (ver punto 4).

---

## 4. DJ IA (Ajustes → DJ IA)

**Entrada:** Ajustes → **DJ IA**.

Acá hay dos descargas de modelos. Ninguna va dentro del APK: se descargan a la carpeta
privada de la app y las podés borrar para liberar espacio.

### Pack DJ-LLM (~1 GB)

Es el "cerebro" del DJ: analiza letras con un modelo de lenguaje y nombrar sesiones.

- **Descargar / Actualizar Pack DJ-LLM** baja un Qwen2.5-1.5B cuantizado, verifica tamaño y
  **SHA-256**, y recién entonces lo instala.
- Se **carga en el momento** en que hace falta (no está en memoria todo el tiempo) y se libera
  al terminar o al irte a segundo plano.
- Si la memoria disponible es insuficiente, el DJ **no intenta** cargar el modelo y cae al modo
  determinista automáticamente.
- **Descargar pack compacto (0.5B)** baja una alternativa liviana (~469 MB) para equipos con poca
  RAM o como respaldo: se usa sola si el pack principal no entra en memoria o falla al iniciar.

### Modelo de clasificación de audio (~4 MB)

Es el que usa *Analizar audio con IA* del editor de canciones. Es el modelo oficial de Google
(YAMNet) y se verifica con hash.

⚠️ En Android 7 y anterior esta sección **no aparece**: MediaPipe necesita Android 9 o
superior, y bajar 4 MB de un modelo que no se puede usar sería desperdiciar espacio.

### Sesión DJ: hablar o escribir comandos

En la pantalla de sesión DJ hay un campo de texto y un botón de micrófono (push-to-talk).
El micrófono solo se activa al tocarlo, pide permiso la primera vez y nunca escucha en
segundo plano. El comando se interpreta **en el dispositivo** con un parser determinista
(no usa red ni LLM) y tolera acentos, mayúsculas y frases largas como las del dictado.

Comandos que entiende (español e inglés):

| Querés… | Decí o escribí |
|---|---|
| Reproducir / pausar | «play», «pausa», «reanudar», «continuar» |
| Cambiar de tema | «siguiente», «anterior», «siguiente bloque» |
| Controlar volumen | «volumen 70», «subí el volumen», «bajá el volumen», «louder» |
| Modos | «aleatorio», «repetir» (cicla una/todas/ninguna) |
| Buscar y reproducir | «poné Bohemian Rhapsody», «play Imagine» |
| Sesión DJ | «más energía», «baja el ritmo», «cambia de vibra» |
| Estado y baúl | «qué está sonando», «abrí el baúl» |

La respuesta se muestra como texto de estado. Si activás **Voz del DJ** (Ajustes → DJ IA,
apagada por defecto), además la lee el sintetizador del sistema; si no, queda solo el
subtítulo. Los comandos de sesión («más energía», etc.) siguen teniendo sus botones.

### Privacidad

Ninguno de estos análisis sube nada a la nube. Todo ocurre en el dispositivo.

---

## 5. Scrobbling (Ajustes → Scrobbling)

**Entrada:** Ajustes → **Scrobbling**.

Envía lo que escuchaste a ListenBrainz, a Last.fm, o a ambos. Cada destino se activa aparte.

### ListenBrainz (gratis, abierto)

1. Entrá a `listenbrainz.org/settings`, copiá tu **user token**.
2. Activá el interruptor y pegá el token.

### Last.fm (scrobblear es gratis)

1. Creá una aplicación en `last.fm/api/account/create` y anotá la **API key** y el **API secret**.
2. Cargá ambos en la pantalla.
3. Tocá **Iniciar sesión** y poné tu usuario y contraseña. La contraseña se usa **una sola vez**
   para obtener la *session key* y **no se guarda en ningún lado**.

⚠️ Las **lecturas** de la API de Last.fm (tu perfil, tus datos) requieren cuenta Pro. El
scrobbling —escribir lo que escuchaste— es gratis y es lo único que usa esta app.

### Cola offline y baúl

- Si no hay red, los scrobbles **se guardan** y se reintentan solos (con espera creciente).
  La cantidad que está esperando se muestra en *Scrobbles en cola*.
- **Las canciones del baúl NO se scrobblean por defecto.** En Ajustes → Scrobbling podés
  autorizar ListenBrainz, Last.fm y Pano por separado; cada activación pide confirmación.
  Pano recibe los metadatos de la MediaSession, que Android o Android Auto también podrían
  mostrar.

---

## 6. Cosas que todavía no están

Para que no los busques:

- Campos avanzados en el editor de tags: ReplayGain, BPM y comentario (el editor por lotes sí tiene preview y deshacer, y limpieza de títulos basura).
- Deshacer en el editor de una sola canción (por ahora el deshacer está en el editor por lotes).
- Letras sincronizadas en el frame ID3 **SYLT** embebido (sí funcionan los archivos `.lrc` y la letra con timestamps dentro del tag de letra).
- Ecualizador interno (decisión reabierta el 31-dic; todavía no implementado; el panel del sistema sigue como alternativa).
- Paridad visual completa entre el baúl y el reproductor público.