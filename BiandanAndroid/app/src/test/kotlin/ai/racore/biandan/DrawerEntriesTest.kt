package ai.racore.biandan
import ai.racore.biandan.core.*
import ai.racore.biandan.data.DemoDataRepository
import ai.racore.biandan.shell.DrawerEntries
import org.junit.Assert.*
import org.junit.Test
class DrawerEntriesTest {
    private val today = LocalDate.of(2026, 3, 18)!!
    private fun demo(): DataSnapshot {
        val recs = DemoDataRepository.records(today)
        fun of(k: RecordKind) = recs.filter { it.kind == k }
        return DataSnapshot(of(RecordKind.FAVORITES), of(RecordKind.TASK), of(RecordKind.SHOW_TASK), of(RecordKind.TOMATO))
    }
    @Test fun viewsAppearInIosOrderWithoutBadgesOnQuadrantAndCalendar() {
        val rows = DrawerEntries.views(demo(), today, 600)
        assertEquals(SidebarItem.views, rows.map { it.item })
        assertNull(rows.single { it.item == SidebarItem.Quadrant }.badge)
        assertNull(rows.single { it.item == SidebarItem.Calendar }.badge)
    }
    @Test fun demoBadgesEqualCoreCounts() {
        val snap = demo()
        val counts = snap.counts(today)
        val conflicts = ScheduleConflicts.upcoming(snap, today, 600).size
        val rows = DrawerEntries.views(snap, today, 600).associateBy { it.item }
        assertEquals(counts.today, rows.getValue(SidebarItem.Today).badge)
        assertEquals(counts.next7Days, rows.getValue(SidebarItem.Next7).badge)
        assertEquals(counts.activePending, rows.getValue(SidebarItem.All).badge)
        assertEquals(counts.overdue, rows.getValue(SidebarItem.Overdue).badge)
        assertEquals(counts.activeImportant, rows.getValue(SidebarItem.Important).badge)
        assertEquals(counts.undated, rows.getValue(SidebarItem.Undated).badge)
        assertEquals(counts.activeCollected, rows.getValue(SidebarItem.Collected).badge)
        assertEquals(counts.completed, rows.getValue(SidebarItem.Completed).badge)
        assertEquals(counts.abandoned, rows.getValue(SidebarItem.Abandoned).badge)
        assertEquals(conflicts, rows.getValue(SidebarItem.Conflicts).badge)
        assertEquals(counts.overdue > 0, rows.getValue(SidebarItem.Overdue).alert)
        assertEquals(conflicts > 0, rows.getValue(SidebarItem.Conflicts).alert)
    }
    @Test fun listCountsEqualCoreCounts() {
        val snap = demo()
        val counts = snap.counts(today)
        val rows = DrawerEntries.lists(snap, today)
        assertEquals(snap.lists.size, rows.size)
        rows.forEach { assertEquals(counts.activeList(it.list.id3), it.count) }
    }
}
