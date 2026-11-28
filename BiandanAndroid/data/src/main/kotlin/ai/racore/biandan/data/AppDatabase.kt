package ai.racore.biandan.data
import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
@Database(
    entities = [TaskEntity::class, ShowTaskEntity::class, FavoritesEntity::class, TomatoEntity::class, OutboxEntity::class, SyncMetaEntity::class],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun tasks(): TaskDao
    abstract fun showTasks(): ShowTaskDao
    abstract fun favorites(): FavoritesDao
    abstract fun tomatoes(): TomatoDao
    abstract fun outbox(): OutboxDao
    abstract fun syncMeta(): SyncMetaDao
    companion object {
        /** Demo data lives here; it is never mixed with the signed-in mirror. */
        const val DEMO_NAME = "biandan-demo.db"
        /** Read-only mirror of the signed-in account's cloud data. */
        const val REAL_NAME = "biandan-real.db"
        /** v2: outbox keeps the cloud version an edit was based on, a retry counter and the last error. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE outbox ADD COLUMN baseVersion INTEGER")
                db.execSQL("ALTER TABLE outbox ADD COLUMN attempts INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE outbox ADD COLUMN lastError TEXT")
            }
        }
        fun open(context: Context, name: String = DEMO_NAME): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(MIGRATION_1_2).build()
        /** Deletes the signed-in mirror file (and its -wal/-shm). Close any open instance first. */
        fun deleteReal(context: Context): Boolean = context.deleteDatabase(REAL_NAME)
    }
}
