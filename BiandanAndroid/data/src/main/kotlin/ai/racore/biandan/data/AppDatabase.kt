package ai.racore.biandan.data
import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
@Database(
    entities = [TaskEntity::class, ShowTaskEntity::class, FavoritesEntity::class, TomatoEntity::class, OutboxEntity::class, SyncMetaEntity::class,
        ImportSourceEntity::class, ImportItemEntity::class, ImportLogEntity::class],
    version = 3,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun tasks(): TaskDao
    abstract fun showTasks(): ShowTaskDao
    abstract fun favorites(): FavoritesDao
    abstract fun tomatoes(): TomatoDao
    abstract fun outbox(): OutboxDao
    abstract fun syncMeta(): SyncMetaDao
    abstract fun imports(): ImportDao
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
        /** v3: calendar import tables (sources with their own sync period, uid -> task mapping, run log). Existing tables are untouched. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `import_source` (`id` TEXT NOT NULL, `kind` TEXT NOT NULL, `name` TEXT NOT NULL, `url` TEXT NOT NULL, `username` TEXT, `listId` TEXT NOT NULL, `syncIntervalMinutes` INTEGER NOT NULL, `lastSyncAt` INTEGER, `enabled` INTEGER NOT NULL DEFAULT 1, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `import_item` (`sourceId` TEXT NOT NULL, `externalUid` TEXT NOT NULL, `taskId` TEXT NOT NULL, `contentHash` TEXT, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`sourceId`, `externalUid`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_import_item_taskId` ON `import_item` (`taskId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `import_log` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sourceId` TEXT NOT NULL, `at` INTEGER NOT NULL, `added` INTEGER NOT NULL, `updated` INTEGER NOT NULL, `removed` INTEGER NOT NULL, `error` TEXT)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_import_log_sourceId` ON `import_log` (`sourceId`)")
            }
        }
        /** Every step from v1; there is deliberately no destructive fallback. */
        val MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3)
        fun open(context: Context, name: String = DEMO_NAME): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*MIGRATIONS).build()
        /** Deletes the signed-in mirror file (and its -wal/-shm). Close any open instance first. */
        fun deleteReal(context: Context): Boolean = context.deleteDatabase(REAL_NAME)
    }
}
