package dev.foxlauncher.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import dev.foxlauncher.core.model.WallpaperTarget
import kotlinx.coroutines.flow.Flow

@Dao
abstract class WallpaperDao {

    @Query("SELECT * FROM wallpaper_sources ORDER BY id")
    abstract fun observeSources(): Flow<List<WallpaperSourceEntity>>

    @Query("SELECT * FROM wallpaper_sources ORDER BY id")
    abstract suspend fun getSources(): List<WallpaperSourceEntity>

    @Query("SELECT * FROM wallpaper_sources WHERE id = :id")
    abstract suspend fun getSource(id: Long): WallpaperSourceEntity?

    @Query("SELECT * FROM wallpaper_sources WHERE type = :type LIMIT 1")
    abstract suspend fun getSourceOfType(type: WallpaperSourceType): WallpaperSourceEntity?

    @Insert
    abstract suspend fun insertSource(source: WallpaperSourceEntity): Long

    @Query("UPDATE wallpaper_sources SET needsReauth = :needsReauth WHERE id = :sourceId")
    abstract suspend fun setNeedsReauth(sourceId: Long, needsReauth: Boolean)

    @Query("UPDATE wallpaper_sources SET enabled = :enabled WHERE id = :sourceId")
    abstract suspend fun setSourceEnabled(sourceId: Long, enabled: Boolean)

    /** The folder was picked again (task 4.7): its tree, possibly a new one, and access are back. */
    @Query("UPDATE wallpaper_sources SET uri = :uri, displayName = :displayName, needsReauth = 0 WHERE id = :sourceId")
    abstract suspend fun reauthorizeSource(sourceId: Long, uri: String, displayName: String)

    /** How many images each source has, enabled or not, less the removed ones; a source with none is missing. */
    @Query("SELECT sourceId, COUNT(*) AS count FROM wallpaper_entries WHERE removed = 0 GROUP BY sourceId")
    abstract fun observeEntryCounts(): Flow<List<SourceEntryCount>>

    /** Removes the source and, by cascade, its entries. */
    @Query("DELETE FROM wallpaper_sources WHERE id = :sourceId")
    abstract suspend fun deleteSource(sourceId: Long)

    /**
     * The entries the rotation walks, in a stable order: those of enabled sources that can still be
     * read (a folder that lost its access is left out, task 4.9), less the ones the user removed. When
     * that leaves nothing, the built-in pictures step in even if turned off or removed, so the
     * wallpaper never goes blank. Private pictures count only when [showPrivate].
     */
    @Query(
        "SELECT e.* FROM wallpaper_entries e JOIN wallpaper_sources s ON s.id = e.sourceId " +
            "WHERE (s.enabled = 1 AND s.needsReauth = 0 AND e.removed = 0 AND (:showPrivate = 1 OR e.isPrivate = 0)) " +
            "OR (s.type = 'BUILT_IN' AND NOT EXISTS (SELECT 1 FROM wallpaper_entries e2 " +
            "JOIN wallpaper_sources s2 ON s2.id = e2.sourceId WHERE s2.enabled = 1 AND s2.needsReauth = 0 AND e2.removed = 0 AND (:showPrivate = 1 OR e2.isPrivate = 0))) " +
            "ORDER BY e.sourceId, e.displayName, e.id",
    )
    abstract fun observeRotationEntries(showPrivate: Boolean): Flow<List<WallpaperEntryEntity>>

    @Query("SELECT * FROM wallpaper_entries WHERE sourceId = :sourceId")
    abstract suspend fun getEntries(sourceId: Long): List<WallpaperEntryEntity>

    @Query("SELECT * FROM wallpaper_entries WHERE id = :id")
    abstract suspend fun getEntry(id: Long): WallpaperEntryEntity?

    @Upsert
    abstract suspend fun upsertAll(entries: List<WallpaperEntryEntity>)

    @Update
    abstract suspend fun updateAll(entries: List<WallpaperEntryEntity>)

    @Query("DELETE FROM wallpaper_entries WHERE id IN (:ids)")
    abstract suspend fun deleteEntries(ids: List<Long>)

    /** Takes a folder's or a built-in picture out of the rotation; its row stays so a rescan keeps it out. */
    @Query("UPDATE wallpaper_entries SET removed = 1 WHERE id = :id")
    abstract suspend fun markRemoved(id: Long)

    @Query("DELETE FROM wallpaper_entries WHERE sourceId = :sourceId")
    abstract suspend fun deleteBySource(sourceId: Long)

    @Query("UPDATE wallpaper_entries SET lastShownAt = :now, failedCount = 0 WHERE id = :id")
    abstract suspend fun markShown(id: Long, now: Long)

    @Query("UPDATE wallpaper_entries SET failedCount = failedCount + 1 WHERE id = :id")
    abstract suspend fun markFailed(id: Long)

    /** The part of the image the user chose to show (ADR-26). */
    @Query("UPDATE wallpaper_entries SET focusX = :focusX, focusY = :focusY, zoom = :zoom WHERE id = :id")
    abstract suspend fun setFraming(id: Long, focusX: Float, focusY: Float, zoom: Float)

    /** Marks the pictures private or not, any number at once. */
    @Transaction
    open suspend fun setPrivate(ids: Collection<Long>, isPrivate: Boolean) {
        ids.chunked(MAX_IDS_PER_QUERY).forEach { setPrivateChunk(it, isPrivate) }
    }

    @Query("UPDATE wallpaper_entries SET isPrivate = :isPrivate WHERE id IN (:ids)")
    protected abstract suspend fun setPrivateChunk(ids: List<Long>, isPrivate: Boolean)

    /** Where the images show: the home screen, the lock screen or both; any number at once. */
    @Transaction
    open suspend fun setTarget(ids: Collection<Long>, target: WallpaperTarget) {
        ids.chunked(MAX_IDS_PER_QUERY).forEach { setTargetChunk(it, target) }
    }

    @Query("UPDATE wallpaper_entries SET target = :target WHERE id IN (:ids)")
    protected abstract suspend fun setTargetChunk(ids: List<Long>, target: WallpaperTarget)

    /** Every image to one target; used once, for users of the old "also change the lock screen" switch. */
    @Query("UPDATE wallpaper_entries SET target = :target")
    abstract suspend fun setAllTargets(target: WallpaperTarget)

    /** Entries that cannot be read at all (their access is gone): skipped like three failures (task 4.9). */
    @Query("UPDATE wallpaper_entries SET failedCount = :failures WHERE id IN (:ids)")
    abstract suspend fun markUnreadable(ids: List<Long>, failures: Int = WallpaperEntryEntity.MAX_FAILURES)

    /** Applies one scan of [sourceId] atomically: new images in, changed ones updated, vanished ones out. */
    @Transaction
    open suspend fun applyScan(sourceId: Long, added: List<WallpaperEntryEntity>, changed: List<WallpaperEntryEntity>, removedIds: List<Long>) {
        if (removedIds.isNotEmpty()) deleteEntries(removedIds)
        if (changed.isNotEmpty()) updateAll(changed)
        if (added.isNotEmpty()) upsertAll(added.map { it.copy(sourceId = sourceId) })
    }

    private companion object {
        /** SQLite before 3.32 (API 29 and 30) takes at most 999 bound values in one statement. */
        const val MAX_IDS_PER_QUERY = 500
    }
}
