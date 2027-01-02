# AutomaTag — referencias de las 10 capturas

**Fuente:** descripción exhaustiva proporcionada por el usuario a partir de capturas de AutomaTag.
**Uso:** referencia funcional y de interfaz para los agentes de RetroMusicPlayer + TagFlow.
**Alcance de adaptación:** se pueden reutilizar los flujos y campos útiles; no se copian compras, anuncios ni acciones destructivas sin las garantías del proyecto.

> **Reglas de adaptación obligatorias:** no implementar la tienda ni la eliminación de anuncios. No borrar archivos físicos como parte de una mejora de tags. Toda escritura de metadatos o portadas requiere lectura directa del archivo, preview cuando corresponda, backup/undo y confirmación para operaciones destructivas. El baúl privado queda excluido. MediaStore puede usarse para listas y rendimiento, pero el editor debe leer los tags reales del archivo.

---

## 1. Contexto general y diseño

- **App de referencia:** AutomaTag, editor y organizador de metadatos musicales para Android.
- **Plataforma:** Android, interfaz Material Design vertical.
- **Idioma:** español en la interfaz; ayuda/FAQ técnica en inglés.
- **Visual:** Top App Bar azul con texto e íconos blancos, fondo gris claro/blanco, tarjetas redondeadas con sombras suaves, botones principales azules y Bottom Sheets blancos/gris claro.
- **Propósito:** escanear audio local (MP3 y otros formatos), buscar coincidencias en bases de datos musicales, editar etiquetas ID3 y gestionar carátulas, escribiendo los cambios dentro del archivo físico de audio.

## 2. Pantalla 1 — Etiquetado automático por lotes

### Barra y canción actual

- Top App Bar con flecha atrás y título **“Etiquetado automático”**.
- Sección **“CANCIÓN ACTUAL”** con tarjeta horizontal:
  - Portada cuadrada a la izquierda.
  - Título en negrita: **“¿Quién Podrá? (Live)”**.
  - Artista: **“Averly Morillo”**.
  - Álbum: **“Ante Tu Altar (Tour Edition) [Live]”**.
- Debajo, indicador de desplazamiento y ruta truncada del archivo, por ejemplo `...aptube.premium/SnapTube Audio/Quien Podrá(MP3_320K).mp3`.

### Coincidencias

- Sección **“COINCIDENCIAS ENCONTRADAS”** con carrusel horizontal de candidatas.
- Tarjeta visible y otra parcialmente a la derecha:
  - Portada con tonos marrón/naranja y nubes.
  - Título: **“¿Quién Podrá? (Live)”**.
  - Artista: **“Averly Morillo”**.
  - Álbum: **“¿Quién Podrá? (Live) - Single”**.
  - Género/año: **“Christian - 2022”**.
- Progreso central inferior: **“2 out of 1477”**, es decir, canción 2 de 1477 en revisión.
- Botón inferior ancho **“SALTAR”** para omitir la canción actual del lote.

**Adaptación útil:** una cola de revisión con progreso `actual/total`, tarjeta de canción actual, candidatas seleccionables y acción **Saltar** que no modifica el archivo.

## 3. Pantalla 2 — Menú contextual de edición

La pantalla de fondo muestra la canción, portada grande, insignia **“MEJOR COINCIDENCIA DE AUTOMATAG”**, selector de coincidencia y campos. El Bottom Sheet ofrece:

| Acción de referencia | Adaptación segura |
|---|---|
| Remover etiqueta | Permitir con preview, confirmación y snapshot/undo. |
| Eliminar portada | Permitir con confirmación y backup de las imágenes previas. |
| Agregar portada desde galería | Reutilizar el selector de imágenes existente. |
| Pegar URL de portada | Validar URL, descargar solo la imagen y mostrar preview antes de guardar. |
| Buscar carátula en la web | Reutilizar el pipeline de portadas existente. |
| Guardar portada en memoria | Mantener la portada como parte del estado de edición hasta confirmar. |
| Borrar archivo | **Excluido:** no se implementa borrado físico desde esta referencia; Regla 9. |
| Reproducir | Acción local existente, sin modificar el archivo. |

## 4. Pantallas 3, 4 y 5 — Editor completo de metadatos

### Encabezado y coincidencia

- Portada grande tipo banner, flecha atrás y check de guardado.
- Título de pista y subtítulo de artista; menú de tres puntos.
- Insignia **“MEJOR COINCIDENCIA DE AUTOMATAG”**.
- Tarjeta desplegable con la coincidencia seleccionada: miniatura, título, artista, álbum y flecha.
- Botón **“TOCA PARA EDITAR MANUALMENTE”** para pasar de la coincidencia al formulario manual.

### Campos de metadatos

| Campo | Valor visible en la referencia |
|---|---|
| Título | ¿Quién Podrá? (Live) |
| Artista | Averly Morillo |
| Nombre del álbum | Ante Tu Altar (Tour Edition) [Live] |
| Género | Christian |
| Número de la canción | 1 |
| Número de canciones | 1 |
| Número de disco | 1 |
| Total del disco | 1 |
| Letras | Texto de letra truncado visualmente |
| Comentarios | Vacío |
| Álbum del artista | Averly Morillo |
| Compositor | Vacío |
| Año | 2023 |
| Compañía discográfica | Vacío |
| Letrista | Vacío |
| Derechos de autor | Vacío |

### Información técnica del archivo

- Tasa de bits: **320 kbps**.
- Ruta completa del archivo mostrada en la captura, por ejemplo `/storage/emulated/0/oldSdcard/Android/media/com.snaptube.premium/SnapTube Audio/Quien Podrá(MP3_320K).mp3`.

### Imágenes de portada

- Fila horizontal con tres miniaturas incrustadas/disponibles.
- Dos portadas relacionadas con la canción y una imagen no relacionada.
- La referencia demuestra la necesidad de **listar, seleccionar y eliminar imágenes erróneas individualmente**, no solo reemplazar una única portada.

### Coincidencias encontradas

Lista vertical con artista en mayúsculas/gris, título en negrita, álbum/EP/single y género-año. Los 20 resultados visibles fueron:

| # | Artista | Título | Álbum / edición | Género - año |
|---|---|---|---|---|
| 1 | AVERLY MORILLO | ¿Quién Podrá? (Live) | ¿Quién Podrá? (Live) - Single | Christian - 2022 |
| 2 | AVERLY MORILLO | ¿Quién Podrá? (Live) | ¿Quién Podrá? (Live) - Single | Christian - 2022 (duplicado) |
| 3 | CHEKY O | ¿Quién Podrá? (feat. Avery Morillo) [Drill] | ¿Quién Podrá? (feat. Avery Morillo) [Drill] - Single | Christian - 2023 |
| 4 | AVERLY MORILLO | ¿Quién Podrá? (Acústico) | Mas intimo (Acústico) - EP | Christian - 2023 |
| 5 | AVERLY MORILLO | ¿Quién Podrá? (Live) | Ante Tu Altar (Tour Edition) [Live] | Christian - 2023 |
| 6 | AVERLY MORILLO | Quien Podra | Corro a Ti | Latin - 2022 |
| 7 | R13 PROD | Avery Morillo: Quién Podrá? (feat. Avery Morillo) [...] | Avery Morillo: Quién podrá? (Drill) [feat. Avery Morillo] - Single | Christian Rap - 2023 |
| 8 | AVERLY MORILLO | Tuyo Es El Reino (feat. Yesenia Then) [Live] | Tuyo Es El Reino (feat. Yesenia Then) [Live] - Single | Christian - 2023 |
| 9 | AVERLY MORILLO | Tuyo Es El Reino (Acústico) | Mas intimo (Acústico) - EP | Christian - 2023 |
| 10 | VIRGINIA BRITO | Quien Podrá? (En Vivo) | Quien Podrá? (En Vivo) - EP | Christian - 2024 |
| 11 | SAMY GALI | ¿Quién Podrá? (Piano Instrumental) | ¿Quién Podrá? (Piano Instrumental) - Single | Christian - 2023 |
| 12 | RUTH HADASSAH | ¿Quién Podrá? | ¿Quién Podrá? - Single | Christian - 2023 |
| 13 | JHAY ROSE | ¿ Quien Podra ? (Drill) | ¿ Quien Podra ? (Drill) - Single | Hip-Hop/Rap - 2023 |
| 14 | JHAY ROSE | ¿ Quien Podra ? (Drill) | ¿ Quien Podra ? (Drill) - Single | Latin - 2023 |
| 15 | VICTORY HOUSE WORSHIP | ¿Quién Podrá? | Más Santo | Christian - 2025 |
| 16 | NEW WINE | ¿Quién Podrá? - En Vivo | Ven Y Llena Esta Casa (En Vivo) / ¿Quién Podrá? - En Vivo / Ven Y Llena Esta Casa (En Vivo) | Devotional & Spiritual - 2024 |
| 17 | FRAY NACHO | ¿Quién Podrá? (Acapella) | Eternamente Tú | Singer/Songwriter - 2016 |
| 18 | AVERLY MORILLO | Tuyo Es El Reino (feat. Pastora Yesenia Then) [Live] | Ante Tu Altar (Tour Edition) [Live] | Christian - 2023 |
| 19 | WORSHIP MUSIC | ¿Quién Podrá? (En Vivo) | La Gloria Y El Poder (En Vivo) | Christian - 2024 |
| 20 | R13 PROD | Avery Morillo: Quién Podrá? (feat. Avery Morillo... | Avery Morillo: Quién Podrá? (Drill Remix) [feat. Avery Morillo &... | Christian Rap - 2025 |

## 5. Pantallas 6 y 7 — Configuración del etiquetado automático

### Batch mode

- **Semi-automático:** el usuario es redirigido a la biblioteca y presiona **aplicar** solo cuando la coincidencia mostrada es correcta.
- **Completamente automático:** se aplican etiquetas cuando se alcanza un grado de similitud configurado.

### Filters

- **Todas las canciones:** etiquetar alfabéticamente todos los audios encontrados.
- **Falta la portada del álbum:** solo audios sin portada.
- **Falta la etiqueta:** solo audios sin título, artista o álbum.
- Checkbox **“Incluir canciones que fueron previamente etiquetadas”**.
- Botón de acción flotante con check para iniciar/confirmar.

**Adaptación útil:** reutilizar los modos automático/semiautomático ya presentes, agregar filtros por portada/metadatos y la opción explícita de reprocesar canciones ya etiquetadas. Mantener la confirmación global del modo automático por seguridad.

## 6. Pantalla 8 — Tienda / compras

La referencia muestra dos tarjetas de compra:

1. **Modos de lotes**, con descripción de etiquetado masivo y botones **APRENDER MÁS / COMPRA AHORA**.
2. **Huellas digitales de audio**, con reconocimiento por contenido aunque falten metadatos y los mismos botones.

**Decisión de adaptación:** se documenta como referencia de producto, pero **no se implementa monetización, purchases ni eliminación de anuncios** en esta tarea.

## 7. Pantallas 9 y 10 — Ayuda técnica

### MediaStore

La ayuda inglesa explica que MediaStore escanea y cachea metadatos de medios para que el reproductor muestre título, artista y portada rápidamente. advierte que puede quedar desactualizado cuando se edita el archivo físico: el reproductor puede seguir mostrando el artista viejo porque consultó la caché. Recomienda abrir la página de edición para leer los tags reales del archivo y no confiar ciegamente en MediaStore para verificar una escritura.

Textos clave de la referencia:

> “MediaStore works like a caching system...”
> “Sometimes MediaStore stops working so you change the artist name inside the physical audio file, but the MediaStore does not update its records.”
> “When you open a song or album for editing ... it shows information that are actually contained into the file, without any help from the MediaStore.”

**Adaptación útil:** después de escribir tags, solicitar `MediaScannerConnection` y refrescar la biblioteca; el editor y las snapshots deben leer directamente con jaudiotagger.

### Portabilidad

La referencia pregunta qué ocurre al mover audios etiquetados a una PC u otro dispositivo y responde que los metadatos viajan dentro de los archivos. Por eso la escritura debe ser real en el archivo, no solamente en la base de datos de la app.

## 8. Requisitos funcionales clave extraídos

1. Escaneo local con filtros: todas, falta portada o faltan título/artista/álbum.
2. Lectura y escritura directa de tags incrustados; MediaStore solo como caché y para refrescar listas.
3. Múltiples coincidencias con título, artista, álbum, género, año y portada.
4. Lote semiautomático con revisión, **SALTAR** y contador `X out of Y`; modo automático por umbral.
5. Editor completo: título, artista, álbum, género, pista/total, disco/total, letras, comentarios, álbum del artista, compositor, año, discográfica, letrista y derechos de autor.
6. Gestión de múltiples portadas: listar, eliminar las erróneas, agregar desde galería, pegar URL, buscar en web y mantener en memoria antes de confirmar.
7. Acciones locales de remover etiqueta y reproducir; el borrado físico queda fuera por Regla 9.
8. Monetización de la referencia queda excluida.

## 9. Mapa de implementación recomendado

| Referencia | Estado esperado en RetroMusicPlayer |
|---|---|
| Candidates + progress + skip | Completar el flujo de automatización con una cola visible y acción Saltar. |
| Campos completos | Agregar total de pistas/discos, discográfica, letrista y derechos de autor al editor y al lote. |
| Múltiples portadas | Pendiente: listar y eliminar selecciones requiere snapshots binarios de cada imagen para cumplir Regla 9; no reemplazar ciegamente todas las imágenes. La carga por URL ya está cableada con preview al guardar. |
| MediaStore | Mantener lectura directa en edición y escaneo posterior de la biblioteca. |
| Compras/anuncios/borrado físico | Excluidos deliberadamente. |
