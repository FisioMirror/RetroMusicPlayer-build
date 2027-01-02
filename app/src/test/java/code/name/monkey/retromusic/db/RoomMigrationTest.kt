/*
 * Copyright (c) 2020 Hemanth Savarla.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 */
package code.name.monkey.retromusic.db

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * I3 — cadena de migraciones Room 23 → 32.
 *
 * Crea una base v23 mínima con datos, abre una v29 con el helper framework y verifica que
 * las migraciones crean las tablas nuevas, conservan las ajenas y eliminan las obsoletas.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class RoomMigrationTest {

    private val dbName = "room-migration-test.db"
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(dbName)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun versionDeRoomYCadenaDeMigracionesCubrenDe23A32() {
        assertEquals(23 to 24, MIGRATION_23_24.startVersion to MIGRATION_23_24.endVersion)
        assertEquals(24 to 25, MIGRATION_24_25.startVersion to MIGRATION_24_25.endVersion)
        assertEquals(25 to 26, MIGRATION_25_26.startVersion to MIGRATION_25_26.endVersion)
        assertEquals(26 to 27, MIGRATION_26_27.startVersion to MIGRATION_26_27.endVersion)
        assertEquals(27 to 28, MIGRATION_27_28.startVersion to MIGRATION_27_28.endVersion)
        assertEquals(28 to 29, MIGRATION_28_29.startVersion to MIGRATION_28_29.endVersion)
        assertEquals(29 to 30, MIGRATION_29_30.startVersion to MIGRATION_29_30.endVersion)
        assertEquals(30 to 31, MIGRATION_30_31.startVersion to MIGRATION_30_31.endVersion)
        assertEquals(31 to 32, MIGRATION_31_32.startVersion to MIGRATION_31_32.endVersion)

        // La base real que genera Room (RetroDatabase_Impl) declara versión 32.
        val db = Room.databaseBuilder(context, RetroDatabase::class.java, dbName)
            .addMigrations(
                MIGRATION_23_24, MIGRATION_24_25, MIGRATION_25_26,
                MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
                MIGRATION_31_32
            )
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(32, db.openHelper.readableDatabase.version)
        } finally {
            db.close()
        }
    }

    @Test
    fun migracion31a32_pasaValidacionDeEsquemaReal() {
        val initial = Room.databaseBuilder(context, RetroDatabase::class.java, dbName).build()
        initial.openHelper.writableDatabase
        initial.close()
        val raw = context.openOrCreateDatabase(dbName, 0, null)
        try {
            raw.execSQL("DROP TABLE `identify_cache`")
            raw.version = 31
        } finally {
            raw.close()
        }

        val migrated = Room.databaseBuilder(context, RetroDatabase::class.java, dbName)
            .addMigrations(MIGRATION_31_32)
            .build()
        try {
            assertEquals(32, migrated.openHelper.readableDatabase.version)
        } finally {
            migrated.close()
        }
    }

    @Test
    fun migracion23a32_creaTablasNuevasConservaDatosYEliminaObsoletas() {
        val factory = FrameworkSQLiteOpenHelperFactory()

        // 1) Base v23 con tablas obsoletas y una tabla de usuario que debe sobrevivir intacta.
        val oldHelper = factory.create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(23) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE `LyricsEntity` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL)")
                        db.execSQL("CREATE TABLE `BlackListStoreEntity` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL)")
                        db.execSQL("CREATE TABLE `PlaylistEntity` (`playlist_id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `playlist_name` TEXT NOT NULL)")
                        db.execSQL("INSERT INTO `PlaylistEntity` (`playlist_name`) VALUES ('Favoritos')")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        oldHelper.writableDatabase.close()
        oldHelper.close()

        // 2) Abrir la misma base como v32 aplicando toda la cadena real.
        val newHelper = factory.create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(32) {
                    override fun onCreate(db: SupportSQLiteDatabase) = Unit
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                        var version = oldVersion
                        while (version < newVersion) {
                            when (version) {
                                23 -> { MIGRATION_23_24.migrate(db); version = 24 }
                                24 -> { MIGRATION_24_25.migrate(db); version = 25 }
                                25 -> { MIGRATION_25_26.migrate(db); version = 26 }
                                26 -> { MIGRATION_26_27.migrate(db); version = 27 }
                                27 -> { MIGRATION_27_28.migrate(db); version = 28 }
                                28 -> { MIGRATION_28_29.migrate(db); version = 29 }
                                29 -> { MIGRATION_29_30.migrate(db); version = 30 }
                                30 -> { MIGRATION_30_31.migrate(db); version = 31 }
                                31 -> { MIGRATION_31_32.migrate(db); version = 32 }
                            }
                        }
                    }
                })
                .build()
        )
        val db = newHelper.writableDatabase
        try {
            val tables = mutableSetOf<String>()
            db.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { cursor ->
                while (cursor.moveToNext()) tables.add(cursor.getString(0))
            }
            assertFalse("LyricsEntity debe eliminarse en 23→24", tables.contains("LyricsEntity"))
            assertFalse("BlackListStoreEntity debe eliminarse en 23→24", tables.contains("BlackListStoreEntity"))
            assertTrue(tables.contains("PlaylistEntity"))
            assertTrue(tables.contains("play_events"))
            assertTrue(tables.contains("vault_items"))
            assertTrue(tables.contains("dj_audio_features"))
            assertTrue(tables.contains("dj_intro_outro_markers"))
            assertTrue(tables.contains("identify_cache"))

            // Los datos ajenos a las migraciones se conservan.
            db.query("SELECT playlist_name FROM PlaylistEntity").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Favoritos", cursor.getString(0))
            }

            // La tabla de features tiene la columna language agregada en 27→28.
            val featureColumns = mutableSetOf<String>()
            db.query("PRAGMA table_info(`dj_audio_features`)").use { cursor ->
                val nameIndex = cursor.getColumnIndex("name")
                assertTrue(nameIndex >= 0)
                while (cursor.moveToNext()) featureColumns.add(cursor.getString(nameIndex))
            }
            assertTrue(featureColumns.contains("language"))
            assertTrue(featureColumns.contains("bpm"))
            assertTrue(featureColumns.contains("energy"))
            // 29→30: versión del analizador para DJ-A2.
            assertTrue(featureColumns.contains("analyzer_version"))

            // Los índices de vault_items (sha256 único, added_at) existen.
            val indexes = mutableSetOf<String>()
            db.query("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'vault_items'").use { cursor ->
                while (cursor.moveToNext()) indexes.add(cursor.getString(0))
            }
            assertTrue(indexes.contains("index_vault_items_sha256"))
            assertTrue(indexes.contains("index_vault_items_added_at"))

            // Insertar dos filas con distinto sha funciona y la restricción única protege.
            db.execSQL(
                "INSERT INTO vault_items (sha256, blob_path, size_bytes, duration_ms, added_at, original_deleted) " +
                    "VALUES ('sha-a', '/vault/a', 1, 2, 3, 0)"
            )
            db.execSQL(
                "INSERT INTO vault_items (sha256, blob_path, size_bytes, duration_ms, added_at, original_deleted) " +
                    "VALUES ('sha-b', '/vault/b', 1, 2, 3, 0)"
            )
            db.query("SELECT COUNT(*) FROM vault_items").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(2, cursor.getInt(0))
            }

            // La tabla play_events acepta filas con el esquema creado en 24→25.
            db.execSQL(
                "INSERT INTO play_events (song_id, title, artist, album, genre, started_at, ended_at, " +
                    "ms_played, duration_ms, completed, skipped, in_vault, source) " +
                    "VALUES (1, 'T', 'A', 'B', 'g', 10, 20, 30, 40, 0, 0, 0, 'queue')"
            )

            // 29→30: las filas viejas quedan con origin='unknown' y pause_count=0.
            db.query("SELECT origin, pause_count FROM play_events WHERE song_id = 1").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("unknown", cursor.getString(0))
                assertEquals(0, cursor.getInt(1))
            }
            db.query("SELECT mood, mood_confidence FROM play_events WHERE song_id = 1").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("", cursor.getString(0))
                assertEquals(0f, cursor.getFloat(1), 0.001f)
            }
            db.execSQL(
                "INSERT INTO identify_cache (cache_key, file_path, file_modified, fingerprint, " +
                    "duration_seconds, mbid, updated_at) VALUES ('key', '/music/a.mp3', 1, 'fp', 120, 'mbid', 2)"
            )
            db.query("SELECT fingerprint, duration_seconds, mbid FROM identify_cache WHERE cache_key = 'key'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("fp", cursor.getString(0))
                assertEquals(120, cursor.getInt(1))
                assertEquals("mbid", cursor.getString(2))
            }
            db.query("SELECT analyzer_version FROM dj_audio_features").use { cursor ->
                // Tabla vacía: solo se verifica que la columna exista y sea consultable.
                assertFalse(cursor.moveToFirst())
            }
        } finally {
            db.close()
            newHelper.close()
        }
    }
}
