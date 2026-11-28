package ai.racore.biandan
import ai.racore.biandan.core.*
import ai.racore.biandan.data.DemoDataRepository
import ai.racore.biandan.widget.TodayWidgetModel
import org.junit.Assert.*
import org.junit.Test
class TodayWidgetModelTest {
    private val today = LocalDate.of(2026, 3, 18)!!
    private fun demo(): DataSnapshot {
        val recs = DemoDataRepository.records(today)
        fun of(k: RecordKind) = recs.filter { it.kind == k }
        return DataSnapshot(of(RecordKind.FAVORITES), of(RecordKind.TASK), of(RecordKind.SHOW_TASK), of(RecordKind.TOMATO))
    }
    @Test fun emptySnapshotHasNoRows() {
        val m = TodayWidgetModel.build(DataSnapshot(), today, 5)
        assertEquals(0, m.total); assertTrue(m.rows.isEmpty()); assertEquals(0, m.more)
    }
    @Test fun demoRowsMatchPendingTodayAndRespectLimit() {
        val snap = demo()
        val pending = snap.items(OccurrenceQuery(today, today)).count { it.status == OccurrenceStatus.PENDING }
        val m = TodayWidgetModel.build(snap, today, 3)
        assertEquals(pending, m.total)
        assertEquals(minOf(3, pending), m.rows.size)
        assertEquals((pending - 3).coerceAtLeast(0), m.more)
        val all = TodayWidgetModel.build(snap, today, 100).rows
        assertEquals(all.sortedWith(compareBy({ it.time != "全天" }, { it.time })), all)
    }
}
