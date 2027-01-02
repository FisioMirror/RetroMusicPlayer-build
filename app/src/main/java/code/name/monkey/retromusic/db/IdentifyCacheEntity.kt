/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Caché local de identificación; nunca se guarda audio ni credenciales. */
@Entity(
    tableName = "identify_cache",
    indices = [
        Index(value = ["fingerprint"]),
        Index(value = ["mbid"]),
        Index(value = ["updated_at"])
    ]
)
data class IdentifyCacheEntity(
    @PrimaryKey
    @ColumnInfo(name = "cache_key")
    val cacheKey: String,
    @ColumnInfo(name = "file_path")
    val filePath: String,
    @ColumnInfo(name = "file_modified")
    val fileModified: Long,
    @ColumnInfo(defaultValue = "''")
    val fingerprint: String = "",
    @ColumnInfo(name = "duration_seconds", defaultValue = "0")
    val durationSeconds: Int = 0,
    @ColumnInfo(defaultValue = "''")
    val mbid: String = "",
    @ColumnInfo(name = "result_json", defaultValue = "''")
    val resultJson: String = "",
    @ColumnInfo(name = "candidates_json", defaultValue = "''")
    val candidatesJson: String = "",
    @ColumnInfo(name = "updated_at", defaultValue = "0")
    val updatedAt: Long = 0L
)
