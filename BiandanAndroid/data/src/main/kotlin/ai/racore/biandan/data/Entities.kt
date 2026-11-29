package ai.racore.biandan.data

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Swift: Store/LocalStore.swift. One table per record kind; cloud_id is the primary key and the business ID
 * (id1/id2/id3/time) is an ordinary non-unique column, because the cloud may contain duplicates.
 */
@Entity(tableName = "task", indices = [Index("id1"), Index("id3")])
data class TaskEntity(
    @PrimaryKey val cloudId: String,
    val version: Int?, val createdTime: Long?, val editedTime: Long?, val syncedAt: Long?,
    val rawAttributes: String,
    val id1: String, val id3: String, val taskTitle: String,
)

@Entity(tableName = "show_task", indices = [Index("id2"), Index("id1")])
data class ShowTaskEntity(
    @PrimaryKey val cloudId: String,
    val version: Int?, val createdTime: Long?, val editedTime: Long?, val syncedAt: Long?,
    val rawAttributes: String,
    val id2: String, val id1: String, val startTime: String?,
)

@Entity(tableName = "favorites", indices = [Index("id3")])
data class FavoritesEntity(
    @PrimaryKey val cloudId: String,
    val version: Int?, val createdTime: Long?, val editedTime: Long?, val syncedAt: Long?,
    val rawAttributes: String,
    val id3: String, val favoritesName: String,
)

@Entity(tableName = "tomato", indices = [Index("time")])
data class TomatoEntity(
    @PrimaryKey val cloudId: String,
    val version: Int?, val createdTime: Long?, val editedTime: Long?, val syncedAt: Long?,
    val rawAttributes: String,
    val time: String, val date: String,
)

@Entity(tableName = "outbox")
data class OutboxEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String, val cloudId: String, val op: String, val payload: String, val createdAt: Long,
    /** Cloud version the edit was based on (`baseversion` of the update/delete request). */
    val baseVersion: Int? = null,
    @ColumnInfo(defaultValue = "0") val attempts: Int = 0,
    val lastError: String? = null,
)

@Entity(tableName = "sync_meta")
data class SyncMetaEntity(@PrimaryKey val key: String, val value: String)

/**
 * An imported calendar (ICS subscription, CalDAV, file). [syncIntervalMinutes] is per source; 0 means one-time (never re-synced).
 * Passwords are never stored here: they live in the Keystore-backed SecretStore under [SecretNames.caldavPassword].
 */
@Entity(tableName = "import_source")
data class ImportSourceEntity(
    @PrimaryKey val id: String,
    val kind: String, val name: String, val url: String, val username: String?, val listId: String,
    val syncIntervalMinutes: Int, val lastSyncAt: Long?,
    @ColumnInfo(defaultValue = "1") val enabled: Boolean = true,
    val createdAt: Long,
)

/** Maps one external event (uid) of a source to the local task it created, so a re-sync updates instead of duplicating. */
@Entity(tableName = "import_item", primaryKeys = ["sourceId", "externalUid"], indices = [Index("taskId")])
data class ImportItemEntity(
    val sourceId: String, val externalUid: String, val taskId: String, val contentHash: String?, val updatedAt: Long,
)

/** One line per import run. [error] must already be redacted. */
@Entity(tableName = "import_log", indices = [Index("sourceId")])
data class ImportLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceId: String, val at: Long, val added: Int, val updated: Int, val removed: Int, val error: String?,
)
