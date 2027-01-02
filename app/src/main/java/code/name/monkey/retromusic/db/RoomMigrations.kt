package code.name.monkey.retromusic.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_23_24 = object : Migration(23, 24) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL("DROP TABLE LyricsEntity")
        database.execSQL("DROP TABLE BlackListStoreEntity")
    }
}

/**
 * Adds the `play_events` table used by the offline statistics / Wrapped feature.
 * Existing tables (HistoryEntity, PlayCountEntity, ...) are left untouched.
 */
val MIGRATION_24_25 = object : Migration(24, 25) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `play_events` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `song_id` INTEGER NOT NULL,
                `title` TEXT NOT NULL,
                `artist` TEXT NOT NULL,
                `album` TEXT NOT NULL,
                `genre` TEXT NOT NULL,
                `started_at` INTEGER NOT NULL,
                `ended_at` INTEGER NOT NULL,
                `ms_played` INTEGER NOT NULL,
                `duration_ms` INTEGER NOT NULL,
                `completed` INTEGER NOT NULL,
                `skipped` INTEGER NOT NULL,
                `in_vault` INTEGER NOT NULL,
                `source` TEXT NOT NULL
            )
            """.trimIndent()
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_play_events_started_at` ON `play_events` (`started_at`)"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_play_events_song_id` ON `play_events` (`song_id`)"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_play_events_in_vault_started_at` ON `play_events` (`in_vault`, `started_at`)"
        )
    }
}

/**
 * Adds the `vault_items` table used by the private vault feature.
 * Existing tables (play_events, HistoryEntity, PlayCountEntity, ...) are left untouched.
 */
val MIGRATION_25_26 = object : Migration(25, 26) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `vault_items` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `sha256` TEXT NOT NULL,
                `blob_path` TEXT NOT NULL,
                `uri` TEXT,
                `size_bytes` INTEGER NOT NULL,
                `duration_ms` INTEGER NOT NULL,
                `added_at` INTEGER NOT NULL,
                `original_deleted` INTEGER NOT NULL,
                `custom_title` TEXT,
                `custom_artist` TEXT,
                `custom_album` TEXT,
                `mime_type` TEXT
            )
            """.trimIndent()
        )
        database.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_vault_items_sha256` ON `vault_items` (`sha256`)"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_vault_items_added_at` ON `vault_items` (`added_at`)"
        )
    }
}

/**
 * DJ IA (fase 0, Plan C): tabla `dj_audio_features` con features calculadas localmente.
 * No depende de modelos descargables; si faltan valores el motor usa heurísticas.
 */
val MIGRATION_26_27 = object : Migration(26, 27) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `dj_audio_features` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `song_id` INTEGER NOT NULL,
                `bpm` INTEGER NOT NULL,
                `key` TEXT NOT NULL,
                `loudness` REAL NOT NULL,
                `energy` REAL NOT NULL,
                `mood` TEXT NOT NULL,
                `genre` TEXT NOT NULL,
                `source` TEXT NOT NULL,
                `analyzed_at` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        database.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_dj_audio_features_song_id` ON `dj_audio_features` (`song_id`)"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_dj_audio_features_energy` ON `dj_audio_features` (`energy`)"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_dj_audio_features_bpm` ON `dj_audio_features` (`bpm`)"
        )
    }
}

/**
 * DJ-B2 idioma: agrega la columna `language` (código ISO 639-1 detectado por stopwords o vacío)
 * a las features de audio. Default '' = neutral: no excluye pistas en Smart Mix.
 */
val MIGRATION_27_28 = object : Migration(27, 28) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "ALTER TABLE `dj_audio_features` ADD COLUMN `language` TEXT NOT NULL DEFAULT ''"
        )
    }
}

/**
 * DJ-A4: tabla de marcadores de silencios e intro/outro por canción.
 * Solo metadata (Regla 9): no recorta ni modifica audio. `song_id` es único (upsert por canción).
 */
val MIGRATION_28_29 = object : Migration(28, 29) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `dj_intro_outro_markers` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `song_id` INTEGER NOT NULL,
                `intro_ms` INTEGER NOT NULL,
                `outro_ms` INTEGER NOT NULL,
                `duration_ms` INTEGER NOT NULL,
                `internal_silences` TEXT NOT NULL,
                `threshold_db` REAL NOT NULL,
                `min_silence_ms` INTEGER NOT NULL,
                `confidence` REAL NOT NULL,
                `source` TEXT NOT NULL,
                `analyzed_at` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        database.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_dj_intro_outro_markers_song_id` ON `dj_intro_outro_markers` (`song_id`)"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_dj_intro_outro_markers_analyzed_at` ON `dj_intro_outro_markers` (`analyzed_at`)"
        )
    }
}

/**
 * D1/J1/J2 + DJ-A2 (salto único 29→30, dueño: Lovable-Stats).
 *
 * - `play_events.origin`: origen explícito de la reproducción (`manual`, `playlist`, `dj`, `poc`).
 *   Las filas viejas quedan como `unknown` porque no hay forma honesta de reconstruirlo.
 * - `play_events.pause_count`: cuántas veces se pausó la pista dentro del mismo evento.
 * - `dj_audio_features.analyzer_version`: versión del analizador DSP que produjo la fila; 0 = legado
 *   (permite al agente DJ reanalizar solo lo viejo en DJ-A2).
 *
 * Solo `ALTER TABLE ADD COLUMN`: no se pierde ni se reescribe ningún dato (Regla 9).
 */
val MIGRATION_29_30 = object : Migration(29, 30) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "ALTER TABLE `play_events` ADD COLUMN `origin` TEXT NOT NULL DEFAULT 'unknown'"
        )
        database.execSQL(
            "ALTER TABLE `play_events` ADD COLUMN `pause_count` INTEGER NOT NULL DEFAULT 0"
        )
        database.execSQL(
            "ALTER TABLE `dj_audio_features` ADD COLUMN `analyzer_version` INTEGER NOT NULL DEFAULT 0"
        )
    }
}

val MIGRATION_30_31 = object : Migration(30, 31) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL("ALTER TABLE `play_events` ADD COLUMN `mood` TEXT NOT NULL DEFAULT ''")
        database.execSQL(
            "ALTER TABLE `play_events` ADD COLUMN `mood_confidence` REAL NOT NULL DEFAULT 0.0"
        )
    }
}

/** C1 — caché persistente de huellas, MBID y resultados de identificación. */
val MIGRATION_31_32 = object : Migration(31, 32) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `identify_cache` (
                `cache_key` TEXT NOT NULL,
                `file_path` TEXT NOT NULL,
                `file_modified` INTEGER NOT NULL,
                `fingerprint` TEXT NOT NULL DEFAULT '',
                `duration_seconds` INTEGER NOT NULL DEFAULT 0,
                `mbid` TEXT NOT NULL DEFAULT '',
                `result_json` TEXT NOT NULL DEFAULT '',
                `candidates_json` TEXT NOT NULL DEFAULT '',
                `updated_at` INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY(`cache_key`)
            )
            """.trimIndent()
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_identify_cache_fingerprint` ON `identify_cache` (`fingerprint`)"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_identify_cache_mbid` ON `identify_cache` (`mbid`)"
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_identify_cache_updated_at` ON `identify_cache` (`updated_at`)"
        )
    }
}
