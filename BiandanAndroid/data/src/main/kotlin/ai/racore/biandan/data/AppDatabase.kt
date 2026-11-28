package ai.racore.biandan.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [TaskEntity::class, ShowTaskEntity::class, FavoritesEntity::class, TomatoEntity::class, OutboxEntity::class, SyncMetaEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun tasks(): TaskDao
    abstract fun showTasks(): ShowTaskDao
    abstract fun favorites(): FavoritesDao
    abstract fun tomatoes(): TomatoDao
    abstract fun outbox(): OutboxDao

    companion object {
        const val NAME = "biandan.db"
        fun open(context: Context): AppDatabase = Room.databaseBuilder(context, AppDatabase::class.java, NAME).build()
    }
}
