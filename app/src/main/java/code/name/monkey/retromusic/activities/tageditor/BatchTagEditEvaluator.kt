package code.name.monkey.retromusic.activities.tageditor

internal data class BatchTagEditEvaluation<K>(
    val changes: Map<K, String>,
    val invalidField: K? = null
)

internal object BatchTagEditEvaluator {
    fun <K> entriesFor(
        targetPaths: List<String>,
        changes: Map<K, String>
    ): List<Pair<String, Map<K, String>>> = targetPaths.map { path ->
        path to LinkedHashMap(changes)
    }

    fun <K> evaluate(
        values: Map<K, String>,
        initialValues: Map<K, String>,
        clearFields: Set<K>,
        normalize: (K, String) -> String? = { _, value -> value }
    ): BatchTagEditEvaluation<K> {
        val changes = linkedMapOf<K, String>()
        for ((field, rawValue) in values) {
            val initialValue = initialValues[field].orEmpty()
            when {
                field in clearFields -> changes[field] = ""
                rawValue == initialValue -> Unit
                rawValue.isBlank() -> changes[field] = ""
                else -> {
                    val normalized = normalize(field, rawValue) ?: return BatchTagEditEvaluation(emptyMap(), field)
                    changes[field] = normalized
                }
            }
        }
        return BatchTagEditEvaluation(changes)
    }
}
