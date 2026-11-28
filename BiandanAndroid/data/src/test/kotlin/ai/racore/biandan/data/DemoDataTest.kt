package ai.racore.biandan.data

import ai.racore.biandan.core.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class DemoDataTest {
    private val today = LocalDate.of(2026, 11, 28)!!

    @Test fun demoSnapshotHasExpectedShape() {
        val s = DemoDataRepository.snapshot(today)
        assertEquals(6, s.lists.size)
        assertEquals(64, s.tasks.size)
        assertEquals(64, s.occurrences.size)
        assertTrue("warnings: ${s.warnings}", s.warnings.isEmpty())
        val c = s.counts(today)
        assertEquals(1, c.completed)
        assertEquals(1, c.abandoned)
        assertTrue(c.today >= 4)
        assertEquals(3, s.focus.size)
    }

    @Test fun quadrantsAreCovered() {
        val s = DemoDataRepository.snapshot(today)
        assertEquals(Quadrant.entries.toSet(), s.tasks.values.map { it.quadrant }.toSet())
    }

    /** Room schema v1 is exported to data/schemas and keeps cloud_id as PK with non-unique business-id indices. */
    @Test fun exportedSchemaV1HasExpectedTables() {
        val file = File("schemas/ai.racore.biandan.data.AppDatabase/1.json")
        assertTrue("schema missing: ${file.absolutePath}", file.exists())
        val text = file.readText()
        for (t in listOf("task", "show_task", "favorites", "tomato", "outbox", "sync_meta")) assertTrue("table $t", text.contains("\"tableName\": \"$t\""))
        assertTrue(text.contains("\"fieldPath\": \"cloudId\""))
        // no UNIQUE index on business ids
        assertFalse(text.contains("CREATE UNIQUE INDEX"))
        assertTrue(text.contains("index_task_id1"))
    }
    /** Room schema v2 exports the new outbox columns. */
    @Test fun exportedSchemaV2HasOutboxColumns() {
        val file = File("schemas/ai.racore.biandan.data.AppDatabase/2.json")
        assertTrue("schema missing: ${file.absolutePath}", file.exists())
        val text = file.readText()
        for (c in listOf("baseVersion", "attempts", "lastError")) assertTrue("column $c", text.contains("\"columnName\": \"$c\""))
    }
}
