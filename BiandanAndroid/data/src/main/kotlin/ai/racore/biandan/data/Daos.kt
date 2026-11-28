package ai.racore.biandan.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
    @Query("SELECT * FROM task") fun all(): Flow<List<TaskEntity>>
    @Query("SELECT * FROM task WHERE id1 = :id1 LIMIT 1") suspend fun byId1(id1: String): TaskEntity?
    @Query("SELECT COUNT(*) FROM task") suspend fun count(): Int
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(items: List<TaskEntity>)
}

@Dao
interface ShowTaskDao {
    @Query("SELECT * FROM show_task") fun all(): Flow<List<ShowTaskEntity>>
    @Query("SELECT * FROM show_task WHERE id1 = :id1") suspend fun byTask(id1: String): List<ShowTaskEntity>
    @Query("SELECT * FROM show_task WHERE id2 = :id2 LIMIT 1") suspend fun byId2(id2: String): ShowTaskEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(items: List<ShowTaskEntity>)
}

@Dao
interface FavoritesDao {
    @Query("SELECT * FROM favorites") fun all(): Flow<List<FavoritesEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(items: List<FavoritesEntity>)
}

@Dao
interface TomatoDao {
    @Query("SELECT * FROM tomato") fun all(): Flow<List<TomatoEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(items: List<TomatoEntity>)
}

@Dao
interface OutboxDao {
    @Insert suspend fun add(item: OutboxEntity)
    @Query("SELECT COUNT(*) FROM outbox") suspend fun count(): Int
}
