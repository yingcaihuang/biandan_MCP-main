package ai.racore.biandan.data
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
/** Opens the exported schemas and validates the migrations against the current entities. */
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)
    @Test fun v1SchemaMatchesEntities() {
        helper.createDatabase("migration-test", 1).close()
        helper.runMigrationsAndValidate("migration-test", 1, true).close()
    }
    @Test fun migrate1To2KeepsOutboxRowsAndAddsColumns() {
        helper.createDatabase("migration-test-2", 1).use { db ->
            db.execSQL("INSERT INTO outbox (kind, cloudId, op, payload, createdAt) VALUES ('Task', 'c1', 'update', '{}', 5)")
            db.execSQL("INSERT INTO task (cloudId, version, createdTime, editedTime, syncedAt, rawAttributes, id1, id3, taskTitle) VALUES ('c1', 3, 1, 1, 1, '{}', 'a', '1', 't')")
        }
        helper.runMigrationsAndValidate("migration-test-2", 2, true, AppDatabase.MIGRATION_1_2).use { db ->
            db.query("SELECT kind, cloudId, op, createdAt, baseVersion, attempts, lastError FROM outbox").use { c ->
                assertEquals(1, c.count); c.moveToFirst()
                assertEquals("c1", c.getString(1)); assertEquals(5L, c.getLong(3))
                assertEquals(true, c.isNull(4)); assertEquals(0, c.getInt(5)); assertEquals(true, c.isNull(6))
            }
            db.query("SELECT COUNT(*) FROM task").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
        }
    }
}
