# AGENTS_CONVERSATIONS — Registro de conversaciones de agentes

> Las notas de sesiones son bitácoras históricas: no se reescriben. Si contradicen el código o las reglas actuales, manda `PROJECT_RULES.md` + `docs/RECONCILIACION_DOCUMENTAL.md`.

**Fecha:** 27-dic-2026  
**Propósito:** Este directorio almacena las conversaciones/sesiones de cada agente que trabaje en el repositorio. Cada agente debe registrar aquí sus conversaciones importantes para que el resto del equipo (y futuros agentes) tengan contexto de lo que se conversó, se decidió y se implementó.

---

## Estructura

```
AGENTS_CONVERSATIONS/
├── README.md                          # Este archivo
├── AGENT-A_conversaciones.md          # Conversaciones del Agente A
├── AGENT-B_conversaciones.md          # Conversaciones del Agente B
├── AGENT-C_conversaciones.md          # Conversaciones del Agente C
├── sesion_20261227_agenteA.md         # Sesión específica del Agente A del 27-dic
└── ...                                # Más archivos según sea necesario
```

---

## Reglas de uso

| Regla | Descripción |
|-------|-------------|
| **Un archivo por agente** | Cada agente debe tener su propio archivo de conversaciones (ej: `AGENT-A_conversaciones.md`) |
| **Una entrada por conversación** | Cada conversación/sesión importante debe tener su propia entrada con fecha, hora y resumen |
| **Formato de entrada** | Usar el formato estándar definido más abajo |
| **No borrar** | Nunca borrar entradas existentes, solo agregar nuevas |
| **Vincular a commits** | Si la conversación resultó en un commit, incluir el hash del commit |

---

## Formato de entrada de conversación

```markdown
## [Fecha] [Hora] — [Tema de la conversación]

**Agente:** [Nombre del agente]  
**Tipo:** [Conversación / Sesión / Reunión / Coordicación]  
**Participantes:** [Quiénes participaron]  
**Commits relacionados:** [Lista de commits, si aplica]  
**Archivos tocados:** [Lista de archivos modificados]  

### Resumen
[Breve descripción de qué se conversó y se decidió]

### Decisiones tomadas
- Decisión 1: ...
- Decisión 2: ...

### Puntos abiertos
- Pregunta 1: ...
- Tarea pendiente: ...

### Archivos modificados
- `archivo1.kt`: qué se cambió
- `archivo2.kt`: qué se cambió
```

---

## Ejemplo de entrada

```markdown
## 27-dic-2026 18:00 — Implementación de T4 (elección de destino)

**Agente:** Agente-A  
**Tipo:** Sesión de implementación  
**Participantes:** Agente-A (soltero)  
**Commits relacionados:** `b76746a`  
**Archivos tocados:** `ImportAssistantDialogFragment.kt`

### Resumen
Se implementó la elección de destino (vault vs biblioteca) en el diálogo de importación asistida. Se agregaron radio buttons para elegir entre guardar en el baúl privado o en la biblioteca general. Cuando el destino es "biblioteca", se usa `SongRepository` para guardar la canción; cuando es "vault", se usa `VaultRepository.addToVault`.

### Decisiones tomadas
- El destino predeterminado es "vault" (baúl privado)
- Los duplicados no se pueden seleccionar para importar

### Puntos abiertos
- Pendiente: validar en dispositivo que el guardado en biblioteca funcione correctamente

### Archivos modificados
- `app/src/main/java/.../fragments/stats/ImportAssistantDialogFragment.kt`: agregó radio buttons y lógica de destino
```

---

## ¿Cuándo crear una nueva entrada?

Crear una nueva entrada cada vez que:

1. Un agente tenga una conversación importante con otro agente o con el usuario
2. Se tomen decisiones de diseño o arquitectura
3. Se completen o bloqueen tareas
4. Se necesite documentar algo que otro agente deba saber

---

**Última actualización:** 27-dic-2026  
**Mantenido por:** Todos los agentes que trabajen en este repositorio