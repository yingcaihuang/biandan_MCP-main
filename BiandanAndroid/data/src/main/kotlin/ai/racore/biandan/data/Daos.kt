package ai.racore.biandan.data
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
@Dao
interface TaskDao {
    @Query("SELECT * FROM task") fun all(): Flow<List<TaskEntity>>
    @Query("SELECT * FROM task") suspend fun list(): List<TaskEntity>
    @Query("SELECT * FROM task WHERE id1 = :id1 LIMIT 1") suspend fun byId1(id1: String): TaskEntity?
    @Query("SELECT * FROM task WHERE cloudId = :cloudId LIMIT 1") suspend fun byCloudId(cloudId: String): TaskEntity?
    @Query("SELECT COUNT(*) FROM task") suspend fun count(): Int
    @Query("DELETE FROM task WHERE cloudId IN (:ids)") suspend fun delete(ids: List<String>)
    @Query("DELETE FROM task") suspend fun clear()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(items: List<TaskEntity>)
}
@Dao
interface ShowTaskDao {
    @Query("SELECT * FROM show_task") fun all(): Flow<List<ShowTaskEntity>>
    @Query("SELECT * FROM show_task") suspend fun list(): List<ShowTaskEntity>
    @Query("SELECT * FROM show_task WHERE id1 = :id1") suspend fun byTask(id1: String): List<ShowTaskEntity>
    @Query("SELECT * FROM show_task WHERE id2 = :id2 LIMIT 1") suspend fun byId2(id2: String): ShowTaskEntity?
    @Query("SELECT * FROM show_task WHERE cloudId = :cloudId LIMIT 1") suspend fun byCloudId(cloudId: String): ShowTaskEntity?
    @Query("SELECT COUNT(*) FROM show_task") suspend fun count(): Int
    @Query("DELETE FROM show_task WHERE cloudId IN (:ids)") suspend fun delete(ids: List<String>)
    @Query("DELETE FROM show_task") suspend fun clear()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(items: List<ShowTaskEntity>)
}
@Dao
interface FavoritesDao {
    @Query("SELECT * FROM favorites") fun all(): Flow<List<FavoritesEntity>>
    @Query("SELECT * FROM favorites") suspend fun list(): List<FavoritesEntity>
    @Query("SELECT * FROM favorites WHERE cloudId = :cloudId LIMIT 1") suspend fun byCloudId(cloudId: String): FavoritesEntity?
    @Query("SELECT COUNT(*) FROM favorites") suspend fun count(): Int
    @Query("DELETE FROM favorites WHERE cloudId IN (:ids)") suspend fun delete(ids: List<String>)
    @Query("DELETE FROM favorites") suspend fun clear()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(items: List<FavoritesEntity>)
}
@Dao
interface TomatoDao {
    @Query("SELECT * FROM tomato") fun all(): Flow<List<TomatoEntity>>
    @Query("SELECT * FROM tomato") suspend fun list(): List<TomatoEntity>
    @Query("SELECT * FROM tomato WHERE cloudId = :cloudId LIMIT 1") suspend fun byCloudId(cloudId: String): TomatoEntity?
    @Query("SELECT COUNT(*) FROM tomato") suspend fun count(): Int
    @Query("DELETE FROM tomato WHERE cloudId IN (:ids)") suspend fun delete(ids: List<String>)
    @Query("DELETE FROM tomato") suspend fun clear()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(items: List<TomatoEntity>)
}
@Dao
interface OutboxDao {
    @Insert suspend fun add(item: OutboxEntity)
    @Query("SELECT COUNT(*) FROM outbox") suspend fun count(): Int
    @Query("SELECT * FROM outbox ORDER BY id") suspend fun pending(): List<OutboxEntity>
    @Query("DELETE FROM outbox WHERE id = :id") suspend fun delete(id: Long)
    @Query("SELECT * FROM outbox WHERE kind = :kind AND cloudId = :cloudId") suspend fun forRecord(kind: String, cloudId: String): List<OutboxEntity>
    @Query("DELETE FROM outbox WHERE kind = :kind AND cloudId = :cloudId") suspend fun deleteForRecord(kind: String, cloudId: String)
    @Query("DELETE FROM outbox") suspend fun clear()
    @Query("UPDATE outbox SET attempts = attempts + 1, lastError = :error WHERE id = :id") suspend fun markFailed(id: Long, error: String)
}
@Dao
interface SyncMetaDao {
    @Query("SELECT * FROM sync_meta") suspend fun all(): List<SyncMetaEntity>
    @Query("SELECT value FROM sync_meta WHERE `key` = :key") suspend fun get(key: String): String?
    @Query("DELETE FROM sync_meta WHERE `key` = :key") suspend fun remove(key: String)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(items: List<SyncMetaEntity>)
}

@Dao
interface ImportDao {
    @Query("SELECT * FROM import_source ORDER BY createdAt") fun sources(): Flow<List<ImportSourceEntity>>
    @Query("SELECT * FROM import_source ORDER BY createdAt") suspend fun sourceList(): List<ImportSourceEntity>
    @Query("SELECT * FROM import_source WHERE id = :id LIMIT 1") suspend fun source(id: String): ImportSourceEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSource(item: ImportSourceEntity)
    @Query("UPDATE import_source SET lastSyncAt = :at WHERE id = :id") suspend fun markSynced(id: String, at: Long)
    @Query("DELETE FROM import_source WHERE id = :id") suspend fun deleteSource(id: String)

    @Query("SELECT * FROM import_item WHERE sourceId = :sourceId") suspend fun items(sourceId: String): List<ImportItemEntity>
    @Query("SELECT * FROM import_item WHERE sourceId = :sourceId AND externalUid = :uid LIMIT 1") suspend fun item(sourceId: String, uid: String): ImportItemEntity?
    @Query("SELECT COUNT(*) FROM import_item WHERE sourceId = :sourceId") suspend fun itemCount(sourceId: String): Int
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putItems(items: List<ImportItemEntity>)
    @Query("DELETE FROM import_item WHERE sourceId = :sourceId AND externalUid IN (:uids)") suspend fun deleteItems(sourceId: String, uids: List<String>)
    @Query("DELETE FROM import_item WHERE sourceId = :sourceId") suspend fun clearItems(sourceId: String)

    @Insert suspend fun addLog(item: ImportLogEntity)
    @Query("SELECT * FROM import_log WHERE sourceId = :sourceId ORDER BY id DESC LIMIT :limit") suspend fun logs(sourceId: String, limit: Int): List<ImportLogEntity>
    @Query("DELETE FROM import_log WHERE sourceId = :sourceId") suspend fun clearLogs(sourceId: String)
}
