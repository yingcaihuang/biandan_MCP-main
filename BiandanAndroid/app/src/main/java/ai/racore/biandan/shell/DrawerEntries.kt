package ai.racore.biandan.shell
import ai.racore.biandan.core.*
/** One drawer row: [badge] is null for entries without a count (四象限, 日历). */
data class DrawerRowModel(val item: SidebarItem, val badge: Int?, val alert: Boolean)
data class DrawerListRow(val list: TodoList, val count: Int)
/** Drawer rows built only from core counts (Swift IOSDrawerModel), so the UI and the unit test share one source. */
object DrawerEntries {
    fun views(snapshot: DataSnapshot, today: LocalDate, nowMinutes: Int, weekStart: Int = 0): List<DrawerRowModel> {
        val counts = snapshot.counts(today, weekStart)
        val conflicts = ScheduleConflicts.upcoming(snapshot, today, nowMinutes).size
        return SidebarItem.views.map { v ->
            val n = DrawerModel.badge(v, counts, conflicts)
            val noBadge = v == SidebarItem.Quadrant || v == SidebarItem.Calendar
            DrawerRowModel(v, if (noBadge) null else n, DrawerModel.isAlert(v, n))
        }
    }
    fun lists(snapshot: DataSnapshot, today: LocalDate, weekStart: Int = 0): List<DrawerListRow> {
        val counts = snapshot.counts(today, weekStart)
        return snapshot.lists.map { DrawerListRow(it, DrawerModel.listBadge(it.id3, counts)) }
    }
}
