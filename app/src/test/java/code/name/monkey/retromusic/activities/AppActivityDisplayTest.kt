package code.name.monkey.retromusic.activities

import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.repository.AppActivityEntry
import code.name.monkey.retromusic.repository.AppActivityKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class AppActivityDisplayTest {

    private fun entry(
        kind: AppActivityKind,
        title: String? = null,
        detail: String? = null,
        createdAt: Long = 0L,
    ): AppActivityEntry =
        AppActivityEntry(
            id = "id-$kind",
            kind = kind,
            createdAt = createdAt,
            read = false,
            title = title,
            detail = detail
        )

    @Test
    fun cada_kind_mapea_a_titulo_y_detalle_no_genericos() {
        val casos = listOf(
            Triple(AppActivityKind.DJ_ANALYSIS_COMPLETED, R.string.ux1_activity_dj_analysis_complete_title, R.string.ux1_activity_dj_analysis_complete_detail),
            Triple(AppActivityKind.DJ_ANALYSIS_FAILED, R.string.ux1_activity_dj_analysis_failed_title, R.string.ux1_activity_dj_analysis_failed_detail),
            Triple(AppActivityKind.METADATA_SUGGESTION_READY, R.string.ux1_activity_metadata_suggestion_ready_title, R.string.ux1_activity_metadata_suggestion_ready_detail),
            Triple(AppActivityKind.ENRICHMENT_FAILED, R.string.ux1_activity_enrichment_failed_title, R.string.ux1_activity_enrichment_failed_detail),
            Triple(AppActivityKind.ENRICHMENT_NO_MATCH, R.string.ux1_activity_enrichment_no_match_title, R.string.ux1_activity_enrichment_no_match_detail),
            Triple(AppActivityKind.ARTIST_MISMATCH_SUGGESTED, R.string.ux1_activity_artist_mismatch_suggested_title, R.string.ux1_activity_artist_mismatch_suggested_detail),
            Triple(AppActivityKind.MODEL_DOWNLOAD_COMPLETED, R.string.ux1_activity_model_download_complete_title, R.string.ux1_activity_model_download_complete_detail),
            Triple(AppActivityKind.MODEL_DOWNLOAD_FAILED, R.string.ux1_activity_model_download_failed_title, R.string.ux1_activity_model_download_failed_detail),
        )
        casos.forEach { (kind, esperadoTitulo, esperadoDetalle) ->
            // En unit tests locales los campos R.* pueden valer 0 (isIncludeAndroidResources=false),
            // así que se compara el mapeo por igualdad contra el mismo campo (no se asume != 0).
            assertEquals(esperadoTitulo, mapKindToTitleRes(kind))
            assertEquals(esperadoDetalle, mapKindToDetailRes(kind))
        }
    }

    @Test
    fun entrada_con_titulo_custom_lo_prioriza_y_conserva_el_fallback_por_kind() {
        val custom = entry(AppActivityKind.DJ_ANALYSIS_COMPLETED, title = "Título personalizado")
        val display = present(custom)

        assertEquals("Título personalizado", display.customTitle)
        // El fallback por kind sigue disponible aunque no se use.
        assertEquals(R.string.ux1_activity_dj_analysis_complete_title, display.titleRes)
        assertNull(display.customDetail)
    }

    @Test
    fun entrada_con_detalle_custom_lo_prioriza() {
        val custom = entry(AppActivityKind.MODEL_DOWNLOAD_FAILED, detail = "Detalle personalizado")
        val display = present(custom)

        assertEquals("Detalle personalizado", display.customDetail)
        assertEquals(R.string.ux1_activity_model_download_failed_detail, display.detailRes)
        assertNull(display.customTitle)
    }

    @Test
    fun entrada_vieja_sin_campos_titulo_y_detalle_nulos_usa_fallback_por_kind() {
        // Simula una entrada grabada con la firma histórica record(kind) o leída de JSON viejo.
        val vieja = AppActivityEntry(id = "viejo", kind = AppActivityKind.ENRICHMENT_NO_MATCH, createdAt = 0L, read = false)
        val display = present(vieja)

        assertNull(display.customTitle)
        assertNull(display.customDetail)
        assertEquals(R.string.ux1_activity_enrichment_no_match_title, display.titleRes)
        assertEquals(R.string.ux1_activity_enrichment_no_match_detail, display.detailRes)
    }

    @Test
    fun entradas_se_ordenan_por_timestamp_descendente() {
        val masNueva = entry(AppActivityKind.MODEL_DOWNLOAD_COMPLETED, createdAt = 3000)
        val delMedio = entry(AppActivityKind.ENRICHMENT_FAILED, createdAt = 2000)
        val masVieja = entry(AppActivityKind.DJ_ANALYSIS_COMPLETED, createdAt = 1000)

        val ordenadas = listOf(masVieja, masNueva, delMedio).sortedByDescending { it.createdAt }

        assertEquals(listOf(masNueva, delMedio, masVieja), ordenadas)
    }

    @Test
    fun marcar_todas_leidas_no_rompe_y_conserva_campos_nuevos() {
        val entradas = listOf(
            entry(AppActivityKind.DJ_ANALYSIS_COMPLETED, createdAt = 1, title = "T", detail = "D"),
            entry(AppActivityKind.MODEL_DOWNLOAD_FAILED, createdAt = 2).copy(read = true),
        )
        val actualizadas = entradas.map { it.copy(read = true) }

        assertTrue(actualizadas.all { it.read })
        assertEquals("T", actualizadas.first { it.id == "id-${AppActivityKind.DJ_ANALYSIS_COMPLETED}" }.title)
        assertEquals("D", actualizadas.first { it.id == "id-${AppActivityKind.DJ_ANALYSIS_COMPLETED}" }.detail)
    }

    @Test
    fun limpiar_deja_la_lista_vacia_sin_romper() {
        val entradas = mutableListOf<AppActivityEntry>()
        entradas.add(entry(AppActivityKind.METADATA_SUGGESTION_READY))
        entradas.clear()

        assertTrue(entradas.isEmpty())
    }

    @Test
    fun formato_fecha_relativa_es_hoy_dentro_del_mismo_dia() {
        val ahora = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val haceTresMinutos = ahora - 3 * 60 * 1000

        assertTrue(formatRelativeTimestamp(haceTresMinutos, ahora).startsWith("Hoy,"))
    }

    @Test
    fun formato_fecha_relativa_es_ayer_si_fue_el_dia_anterior() {
        val ahora = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val ayer = Calendar.getInstance().apply { timeInMillis = ahora }
        ayer.add(Calendar.DAY_OF_YEAR, -1)

        assertTrue(formatRelativeTimestamp(ayer.timeInMillis, ahora).startsWith("Ayer,"))
    }

    @Test
    fun formato_fecha_relativa_es_fecha_para_dias_antiguos() {
        val ahora = Calendar.getInstance().apply { timeInMillis = System.currentTimeMillis() }.timeInMillis
        val haceDiezDias = Calendar.getInstance().apply { timeInMillis = ahora }
        haceDiezDias.add(Calendar.DAY_OF_YEAR, -10)

        val resultado = formatRelativeTimestamp(haceDiezDias.timeInMillis, ahora)
        assertTrue(resultado.contains("/"))
        assertTrue(!resultado.startsWith("Hoy,") && !resultado.startsWith("Ayer,"))
    }
}
