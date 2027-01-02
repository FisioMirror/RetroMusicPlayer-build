package code.name.monkey.retromusic.service.djia

/**
 * D5b — Planificador de acciones desde el radar de salud de biblioteca.
 *
 * Mapea cada [LibraryHealthAnalyzer.HealthIssue] a las acciones recomendadas que el
 * usuario puede tomar para resolver el problema. Lógica 100 % pura: no navega, no
 * edita, no borra. Solo devuelve qué acciones están disponibles y su prioridad.
 *
 * Reglas:
 *  - Nunca sugiere borrado físico de archivos.
 *  - Las acciones siempre requieren confirmación del usuario.
 *  - Las pistas del baúl están excluidas por [LibraryHealthAnalyzer] antes de llegar aquí.
 */
object HealthIssueActionPlanner {

    enum class ActionType {
        EDIT_TAGS,          // Abrir editor de tags
        RENAME_FILE,        // Renombrar archivo (limpieza de nombre)
        FETCH_COVER,        // Buscar portada online
        FETCH_LYRICS,       // Buscar letra online
        REENCODE,           // Recomendar recomprimir (bitrate bajo)
        MARK_UNREADABLE,    // Marcar como no legible (ignorar en futuros scans)
        DISMISS             // Descartar el aviso
    }

    data class SuggestedAction(
        val type: ActionType,
        val label: String,
        val priority: Int,      // 1 = más alta, menor número = más prioritario
        val requiresConfirmation: Boolean = true,
        val description: String
    )

    data class IssueActionPlan(
        val issue: LibraryHealthAnalyzer.HealthIssue,
        val actions: List<SuggestedAction>
    ) {
        val primaryAction: SuggestedAction? get() = actions.minByOrNull { it.priority }
        val hasDestructiveAction: Boolean get() = actions.any { it.type == ActionType.MARK_UNREADABLE }
    }

    /**
     * Genera el plan de acciones para un issue de salud.
     *
     * @param issue Issue detectado por [LibraryHealthAnalyzer].
     * @return Plan con acciones ordenadas por prioridad.
     */
    fun planForIssue(issue: LibraryHealthAnalyzer.HealthIssue): IssueActionPlan {
        val actions = mutableListOf<SuggestedAction>()

        when (issue.type) {
            LibraryHealthAnalyzer.IssueType.NO_COVER -> {
                actions += SuggestedAction(
                    type = ActionType.FETCH_COVER,
                    label = "Buscar portada",
                    priority = 1,
                    description = "Buscar portada en Cover Art Archive, Deezer o iTunes"
                )
                actions += SuggestedAction(
                    type = ActionType.EDIT_TAGS,
                    label = "Editar manualmente",
                    priority = 2,
                    description = "Agregar portada desde el editor de tags"
                )
            }

            LibraryHealthAnalyzer.IssueType.LOW_RES_COVER -> {
                actions += SuggestedAction(
                    type = ActionType.FETCH_COVER,
                    label = "Buscar portada HD",
                    priority = 1,
                    description = "Buscar una versión de mayor resolución de la portada"
                )
                actions += SuggestedAction(
                    type = ActionType.EDIT_TAGS,
                    label = "Editar manualmente",
                    priority = 2,
                    description = "Reemplazar la portada desde el editor"
                )
            }

            LibraryHealthAnalyzer.IssueType.NO_LYRICS -> {
                actions += SuggestedAction(
                    type = ActionType.FETCH_LYRICS,
                    label = "Buscar letra",
                    priority = 1,
                    description = "Buscar letra en LRCLIB o NetEase"
                )
                actions += SuggestedAction(
                    type = ActionType.EDIT_TAGS,
                    label = "Agregar letra manualmente",
                    priority = 2,
                    description = "Escribir la letra desde el editor de tags"
                )
            }

            LibraryHealthAnalyzer.IssueType.LOW_BITRATE -> {
                actions += SuggestedAction(
                    type = ActionType.REENCODE,
                    label = "Recomprimir audio",
                    priority = 1,
                    description = "El bitrate es bajo; considera recomprimir a 320 kbps o superior"
                )
                actions += SuggestedAction(
                    type = ActionType.DISMISS,
                    label = "Ignorar",
                    priority = 3,
                    description = "Descartar este aviso de bitrate"
                )
            }

            LibraryHealthAnalyzer.IssueType.DIRTY_NAME -> {
                actions += SuggestedAction(
                    type = ActionType.RENAME_FILE,
                    label = "Limpiar nombre",
                    priority = 1,
                    description = "Renombrar el archivo eliminando caracteres sucios (%20, [320K], etc.)"
                )
                actions += SuggestedAction(
                    type = ActionType.EDIT_TAGS,
                    label = "Limpiar tags",
                    priority = 2,
                    description = "Limpiar los metadatos del archivo"
                )
            }

            LibraryHealthAnalyzer.IssueType.CORRUPTED -> {
                actions += SuggestedAction(
                    type = ActionType.MARK_UNREADABLE,
                    label = "Marcar como no legible",
                    priority = 1,
                    description = "El archivo no se puede leer; marcarlo para ignorarlo en futuros escaneos",
                    requiresConfirmation = true
                )
                actions += SuggestedAction(
                    type = ActionType.DISMISS,
                    label = "Ignorar por ahora",
                    priority = 2,
                    description = "Descartar este aviso sin marcar el archivo"
                )
            }
        }

        // Siempre ofrecer descartar el aviso
        if (actions.none { it.type == ActionType.DISMISS }) {
            actions += SuggestedAction(
                type = ActionType.DISMISS,
                label = "Descartar aviso",
                priority = 99,
                description = "Ocultar este aviso de la lista de salud"
            )
        }

        return IssueActionPlan(issue, actions.sortedBy { it.priority })
    }

    /**
     * Genera planes para múltiples issues, agrupados por tipo.
     *
     * @param issues Lista de issues detectados.
     * @return Mapa de tipo de issue → plan de acciones.
     */
    fun planForIssues(
        issues: List<LibraryHealthAnalyzer.HealthIssue>
    ): Map<LibraryHealthAnalyzer.IssueType, List<IssueActionPlan>> =
        issues.groupBy { it.type }
            .mapValues { (_, groupIssues) -> groupIssues.map { planForIssue(it) } }

    /**
     * Resume las acciones más comunes para un conjunto de issues.
     *
     * @param issues Lista de issues.
     * @return Mapa de tipo de acción → cantidad de issues que la requieren.
     */
    fun summarizeActions(issues: List<LibraryHealthAnalyzer.HealthIssue>): Map<ActionType, Int> {
        val counts = mutableMapOf<ActionType, Int>()
        for (issue in issues) {
            val plan = planForIssue(issue)
            plan.primaryAction?.let { primary ->
                counts[primary.type] = (counts[primary.type] ?: 0) + 1
            }
        }
        return counts
    }
}
