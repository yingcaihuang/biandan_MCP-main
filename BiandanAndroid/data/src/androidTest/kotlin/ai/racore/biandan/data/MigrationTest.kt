package ai.racore.biandan.data
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    private val tables = listOf("task", "show_task", "favorites", "tomato", "outbox", "sync_meta")
    private val n = 25

    /** Synthetic rows only. [withV2Outbox] adds the v2 outbox columns. */
    private fun seed(db: SupportSQLiteDatabase, withV2Outbox: Boolean) {
        for (i in 1..n) {
            db.execSQL("INSERT INTO task VALUES ('t$i', $i, 1, 2, 3, '{\"k\":$i}', 'a$i', '1', 'title$i')")
            db.execSQL("INSERT INTO show_task VALUES ('o$i', $i, 1, 2, 3, '{}', 'b$i', 'a$i', '2026-01-%02d')".format(i))
            db.execSQL("INSERT INTO favorites VALUES ('f$i', 1, 1, 2, 3, '{}', 'l$i', 'list$i')")
            db.execSQL("INSERT INTO tomato VALUES ('m$i', 1, 1, 2, 3, '{}', '$i', '2026-01-01')")
            if (withV2Outbox) db.execSQL("INSERT INTO outbox (kind, cloudId, op, payload, createdAt, baseVersion, attempts, lastError) VALUES ('Task', 't$i', 'update', 'p$i', $i, $i, 2, 'e')")
            else db.execSQL("INSERT INTO outbox (kind, cloudId, op, payload, createdAt) VALUES ('Task', 't$i', 'update', 'p$i', $i)")
            db.execSQL("INSERT INTO sync_meta VALUES ('k$i', 'v$i')")
        }
    }

    private fun counts(db: SupportSQLiteDatabase) = tables.associateWith { t -> db.query("SELECT COUNT(*) FROM $t").use { it.moveToFirst(); it.getInt(0) } }

    private fun assertValuesIntact(db: SupportSQLiteDatabase) {
        db.query("SELECT cloudId, version, rawAttributes, id1, taskTitle FROM task WHERE cloudId = 't7'").use { c ->
            assertEquals(1, c.count); c.moveToFirst()
            assertEquals(7, c.getInt(1)); assertEquals("{\"k\":7}", c.getString(2)); assertEquals("a7", c.getString(3)); assertEquals("title7", c.getString(4))
        }
        db.query("SELECT id2, id1, startTime FROM show_task WHERE cloudId = 'o9'").use { c -> c.moveToFirst(); assertEquals("b9", c.getString(0)); assertEquals("2026-01-09", c.getString(2)) }
        db.query("SELECT payload, createdAt FROM outbox WHERE cloudId = 't3'").use { c -> c.moveToFirst(); assertEquals("p3", c.getString(0)); assertEquals(3L, c.getLong(1)) }
        db.query("SELECT value FROM sync_meta WHERE `key` = 'k5'").use { c -> c.moveToFirst(); assertEquals("v5", c.getString(0)) }
    }

    @Test fun migrate2To3PreservesEveryRowAndAddsEmptyImportTables() {
        helper.createDatabase("mig-2-3", 2).use { seed(it, true) }
        helper.runMigrationsAndValidate("mig-2-3", 3, true, AppDatabase.MIGRATION_2_3).use { db ->
            assertEquals(tables.associateWith { n }, counts(db))
            assertValuesIntact(db)
            db.query("SELECT attempts, baseVersion, lastError FROM outbox WHERE cloudId = 't4'").use { c -> c.moveToFirst(); assertEquals(2, c.getInt(0)); assertEquals(4, c.getInt(1)); assertEquals("e", c.getString(2)) }
            for (t in listOf("import_source", "import_item", "import_log")) db.query("SELECT COUNT(*) FROM $t").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
        }
    }

    @Test fun migrationChain1To2To3PreservesEveryRow() {
        helper.createDatabase("mig-chain", 1).use { seed(it, false) }
        helper.runMigrationsAndValidate("mig-chain", 3, true, *AppDatabase.MIGRATIONS).use { db ->
            assertEquals(tables.associateWith { n }, counts(db))
            assertValuesIntact(db)
            db.query("SELECT attempts, baseVersion, lastError FROM outbox WHERE cloudId = 't4'").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)); assertTrue(c.isNull(1)); assertTrue(c.isNull(2)) }
        }
    }

    @Test fun roomOpensAV1FileWithTheRealMigrationListAndKeepsRows() {
        helper.createDatabase("mig-room", 1).use { seed(it, false) }
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        // same builder as AppDatabase.open: only explicit migrations, no destructive fallback
        val room = Room.databaseBuilder(ctx, AppDatabase::class.java, "mig-room").addMigrations(*AppDatabase.MIGRATIONS).build()
        try {
            kotlinx.coroutines.runBlocking {
                assertEquals(n, room.tasks().count()); assertEquals(n, room.showTasks().count()); assertEquals(n, room.favorites().count())
                assertEquals(n, room.tomatoes().count()); assertEquals(n, room.outbox().count()); assertEquals(n, room.syncMeta().all().size)
                assertTrue(room.imports().sourceList().isEmpty())
            }
        } finally { room.close(); ctx.deleteDatabase("mig-room") }
    }

    @Test fun missingMigrationFailsInsteadOfWipingData() {
        helper.createDatabase("mig-missing", 1).use { seed(it, false) }
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val room = Room.databaseBuilder(ctx, AppDatabase::class.java, "mig-missing").addMigrations(AppDatabase.MIGRATION_1_2).build()
        try {
            kotlinx.coroutines.runBlocking { room.tasks().count() }
            org.junit.Assert.fail("opening v1 without the 2->3 migration must fail")
        } catch (e: IllegalStateException) {
            // expected: Room refuses to guess
        } finally { room.close(); ctx.deleteDatabase("mig-missing") }
    }

    @Test fun migrationListIsContiguousAndEndsAtTheCurrentVersion() {
        val m = AppDatabase.MIGRATIONS.sortedBy { it.startVersion }
        assertEquals(1, m.first().startVersion)
        m.zipWithNext().forEach { (a, b) -> assertEquals(a.endVersion, b.startVersion) }
        assertEquals(3, m.last().endVersion)
    }
}
