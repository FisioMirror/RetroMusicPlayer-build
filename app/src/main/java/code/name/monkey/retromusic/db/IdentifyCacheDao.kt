/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface IdentifyCacheDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: IdentifyCacheEntity)

    @Query("SELECT * FROM identify_cache WHERE cache_key = :cacheKey LIMIT 1")
    suspend fun get(cacheKey: String): IdentifyCacheEntity?

    @Query(
        "SELECT * FROM identify_cache WHERE fingerprint = :fingerprint AND fingerprint != '' " +
            "ORDER BY updated_at DESC LIMIT 1"
    )
    suspend fun getByFingerprint(fingerprint: String): IdentifyCacheEntity?

    @Query(
        "SELECT * FROM identify_cache WHERE mbid = :mbid AND mbid != '' " +
            "ORDER BY updated_at DESC LIMIT 1"
    )
    suspend fun getByMbid(mbid: String): IdentifyCacheEntity?

    @Query("DELETE FROM identify_cache")
    suspend fun clear()

    @Query("DELETE FROM identify_cache WHERE updated_at < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long)
}
