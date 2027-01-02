# ESTRATEGIA DE COORDINACIÓN — MÚLTIPLES AGENTES

> Las reglas generales vigentes están en `PROJECT_RULES.md`. La entrega actual es sólo `vibe/dj-features-0cc467` + PR #1; no crear ramas/PR nuevos para cada tarea.

**Fecha:** 27-dic-2026  
**Propósito:** Permitir que varios agentes/subagentes trabajen en paralelo sobre el mismo repositorio sin pisarse entre sí.

---

## 1. SISTEMA DE "CLAIMS" (RECLAMOS) DE ARCHIVOS

Antes de tocar cualquier archivo, el agente debe **reclamarlo** agregando una línea al archivo `AGENTS_CLAIMS.md`. Si otro agente ya reclamó ese archivo, debe esperar o coordinar primero.

### Archivo: `AGENTS_CLAIMS.md`

```markdown
# CLAIMS DE ARCHIVOS — Activos

| Archivo | Reclamado por | Desde | Para qué | Estado |
|---------|--------------|-------|----------|--------|
| app/src/main/java/.../VaultPickerFragment.kt | Agente-A | 27-dic 18:00 | A8 restaurar original | 🚧 En curso |
| app/src/main/java/.../TasteProfile.kt | Agente-B | 27-dic 18:05 | A2 descartes | ✅ Completo |
```

**Regla:** Si un archivo está en la tabla con estado `🚧 En curso`, ningún otro agente debe tocarlo hasta que pase a `✅ Completo` o se elimine la fila.

---

## 2. PLANTILLA DE INICIO DE TAREA

Cada agente, antes de empezar a trabajar en algo, debe anunciar (en el chat o en un archivo de notas):

```
[TASK] ID: T4
[TASK] Nombre: Elección de destino (vault vs biblioteca)
[TASK] Archivos que tocaré:
  - app/src/main/java/.../fragments/stats/ImportAssistantDialogFragment.kt
  - app/src/main/java/.../fragments/stats/VaultRepository.kt
[TASK] Bloqueado por: T2 (hoja de importación base)
[TASK] Estimado: 30 min
```

Al terminar:
```
[TASK] ID: T4
[TASK] Estado: COMPLETO
[TASK] Qué hice: Agregué radio buttons para elegir destino vault/biblioteca en el diálogo de importación
[TASK] Archivos modificados: ...
[TASK] Listo para CI
```

---

## 3. PUNTOS DE SINCRONIZACIÓN (CHECKPOINTS)

Cada 30-45 minutos de trabajo, todos los agentes deben:

1. Hacer `git pull` en su rama local
2. Verificar que no hay archivos en conflicto con lo que otros están tocando
3. Si hay conflicto, comunicarlo inmediatamente y resolver antes de seguir

### Comando rápido para verificar conflictos potenciales:
```bash
git fetch origin copilot-integracion
git diff HEAD origin/copilot-integracion --name-only
```

---

## 4. ENTREGA ACTUAL

Trabajar sólo en `vibe/dj-features-0cc467` y actualizar el PR #1 existente. Hacer commits lógicos separados y push con stage explícito de rutas. No crear ramas/PR nuevos para cada tarea, no force-push y no reescribir historial remoto.

---

## 5. CHECKLIST PRE-COMMIT

Antes de hacer commit, cada agente debe verificar:

- [ ] `python3 /tmp/opencode/validate_kotlin.py <archivos_modificados>` pasa
- [ ] No hay archivos en conflicto con otros agentes (revisar `AGENTS_CLAIMS.md`)
- [ ] El commit tiene mensaje descriptivo con el ID de la tarea (ej: `feat(T4): ...`)
- [ ] Se actualizó `AGENTS_CLAIMS.md` liberando los archivos reclamados

---

## 6. FLUJO DE TRABAJO RECOMENDADO

```
1. Reclamar archivo en AGENTS_CLAIMS.md
2. Crear rama propia: git checkout -b feature/T<id>-<nombre>
3. Trabajar en el código
4. Validar con validate_kotlin.py
5. Commit con identidad FisioMirror
6. Push a fork y a fork-build
7. Disparar CI (workflow_dispatch)
8. Esperar a que CI pase
9. Si CI pasa: merge a copilot-integracion, liberar archivo en AGENTS_CLAIMS.md
10. Si CI falla: corregir, repetir desde el paso 4
```

---

## 7. COMANDOS ÚTILES

```bash
# Ver quién está tocando qué
cat AGENTS_CLAIMS.md

# Ver cambios remotos antes de empezar
git fetch origin copilot-integracion
git log HEAD..origin/copilot-integracion --oneline

# Verificar que no hay conflictos con mi rama
git diff HEAD origin/copilot-integracion --name-only

# Validar Kotlin antes de commitear
python3 /tmp/opencode/validate_kotlin.py <archivos>
```

---

**Última actualización:** 27-dic-2026  
**Basado en:** AGENTS_COORD.md (tablero de tareas) y CONTEXTO.md (reglas globales)