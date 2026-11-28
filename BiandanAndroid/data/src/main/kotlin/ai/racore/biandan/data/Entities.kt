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
