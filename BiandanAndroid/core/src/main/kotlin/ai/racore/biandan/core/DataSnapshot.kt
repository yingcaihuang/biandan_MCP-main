package ai.racore.biandan.core

/** Swift: Store/DataSnapshot.swift (query + counts), App/AppModel.swift SidebarItem, App/OverdueFilter.swift, iOS/IOSDrawerModel.swift. */

class OccurrenceItem(val occurrence: Occurrence, val task: TaskDef) {
    val id: String get() = occurrence.id2
    val status: OccurrenceStatus get() = occurrence.status
    val progress: OccurrenceProgress get() = occurrence.progress(task.goal)

    fun isOverdue(today: LocalDate): Boolean {
        if (status != OccurrenceStatus.PENDING || task.undated) return false
        val end = occurrence.endDate ?: return false
        return end < today
    }
}

enum class QueryStatus { PENDING, COMPLETED, ABANDONED, ALL }

/** Occurrence query, semantics of Python `list_occurrences`. A null start means no date filter. */
data class OccurrenceQuery(
    val start: LocalDate? = null,
    val end: LocalDate? = null,
    val status: QueryStatus = QueryStatus.PENDING,
    val taskId: String? = null,
    val listId: String? = null,
    val important: Boolean? = null,
    val urgent: Boolean? = null,
    val habit: Boolean? = null,
    val repeating: Boolean? = null,
    val collected: Boolean? = null,
    val text: String = "",
    val includeUndated: Boolean = false,
)

data class SidebarCounts(
    var today: Int = 0,
    var next7Days: Int = 0,
    var allPending: Int = 0,
    var undated: Int = 0,
    var collected: Int = 0,
    var important: Int = 0,
    var overdue: Int = 0,
    val overduePerList: MutableMap<String, Int> = HashMap(),
    var overdueImportant: Int = 0,
    var overdueCollected: Int = 0,
    var completed: Int = 0,
    var abandoned: Int = 0,
    val perList: MutableMap<String, Int> = HashMap(),
    var focusThisWeek: Int = 0,
) {
    /** "全部待办" excludes overdue, which has its own entry. */
    val activePending: Int get() = allPending - overdue
    val activeImportant: Int get() = important - overdueImportant
    val activeCollected: Int get() = collected - overdueCollected
    fun activeList(id: String): Int = (perList[id] ?: 0) - (overduePerList[id] ?: 0)
}

class DataSnapshot(
    lists: List<RawRecord> = emptyList(),
    tasks: List<RawRecord> = emptyList(),
    occurrences: List<RawRecord> = emptyList(),
    focus: List<RawRecord> = emptyList(),
) {
    val lists: List<TodoList>
    val tasks: Map<String, TaskDef>
    val occurrences: List<Occurrence>
    val occurrencesByTask: Map<String, List<Occurrence>>
    val focus: List<FocusRecord>
    val warnings = ArrayList<String>()

    init {
        val listOut = ArrayList<TodoList>()
        val seenLists = HashSet<String>()
        for (list in lists.map(::TodoList).filter { it.id3.isNotEmpty() }) {
            if (seenLists.add(list.id3)) listOut += list else warnings += "多个分类使用了同一个 ID ${list.id3}"
        }
        if (TodoList.DEFAULT_ID !in seenLists) listOut += TodoList.synthesizedDefault
        this.lists = listOut.sortedWith(compareBy({ it.color.sortIndex }, { it.id3.toLongOrNull() ?: 0L }))

        val taskMap = LinkedHashMap<String, TaskDef>()
        for (task in tasks.map(::TaskDef).filter { it.id1.isNotEmpty() }) {
            if (task.id1 !in taskMap) taskMap[task.id1] = task else warnings += "多个任务使用了同一个 ID ${task.id1}"
        }
        this.tasks = taskMap

        val seen = HashSet<String>()
        val occList = ArrayList<Occurrence>()
        val byTask = LinkedHashMap<String, MutableList<Occurrence>>()
        var orphans = 0
        for (o in occurrences.map(::Occurrence).filter { it.id2.isNotEmpty() }) {
            if (!seen.add(o.id2)) { warnings += "多个执行实例使用了同一个 ID ${o.id2}"; continue }
            if (o.id1 !in taskMap) orphans++
            occList += o
            byTask.getOrPut(o.id1) { ArrayList() } += o
        }
        if (orphans > 0) warnings += "有 $orphans 个执行实例找不到所属任务"
        for (v in byTask.values) v.sortWith(compareBy({ it.startTime ?: "" }, { it.validStartTime }, { it.id2 }))
        this.occurrences = occList
        this.occurrencesByTask = byTask
        this.focus = focus.map(::FocusRecord).filter { it.time.isNotEmpty() }
            .sortedByDescending { it.time.toLongOrNull() ?: 0L }
    }

    fun list(id3: String): TodoList? = lists.firstOrNull { it.id3 == id3 }
    fun occurrencesOfTask(id1: String): List<Occurrence> = occurrencesByTask[id1] ?: emptyList()

    fun item(occurrenceId: String): OccurrenceItem? {
        val o = occurrences.firstOrNull { it.id2 == occurrenceId } ?: return null
        val t = tasks[o.id1] ?: return null
        return OccurrenceItem(o, t)
    }

    fun items(query: OccurrenceQuery): List<OccurrenceItem> {
        val start = query.start
        val end = query.end ?: query.start
        val result = ArrayList<OccurrenceItem>()
        for (o in occurrences) {
            val task = tasks[o.id1] ?: continue
            if (query.taskId != null && task.id1 != query.taskId) continue
            if (query.listId != null && task.id3 != query.listId) continue
            if (query.important != null && task.important != query.important) continue
            if (query.urgent != null && task.urgent != query.urgent) continue
            if (query.habit != null && task.isHabit != query.habit) continue
            if (query.repeating != null && task.isRepeating != query.repeating) continue
            if (query.collected != null && task.collected != query.collected) continue
            if (!task.matches(query.text)) continue
            val status = o.status
            if (query.status != QueryStatus.ALL && status.wire != query.status.name.lowercase()) continue
            val matches = if (query.status == QueryStatus.COMPLETED) {
                // Completed items filter by actual completion day.
                if (start != null && end != null) {
                    val day = (o.completedAt ?: "").take(10)
                    start.iso <= day && day <= end.iso
                } else true
            } else if (task.undated) {
                query.includeUndated
            } else if (start != null && end != null) {
                (o.startTime ?: "") <= end.iso && (o.endTime ?: "") >= start.iso
            } else true
            if (matches) result += OccurrenceItem(o, task)
        }
        val byCompletion = query.status == QueryStatus.COMPLETED
        return result.sortedWith(compareBy(
            { if (byCompletion) it.occurrence.completedAt ?: "" else it.occurrence.startTime ?: "" },
            { it.occurrence.validStartTime },
            { it.id },
        ))
    }

    fun focusBetween(start: LocalDate?, end: LocalDate?): List<FocusRecord> = focus.filter { r ->
        val day = r.localDate ?: return@filter start == null && end == null
        !(start != null && day < start) && !(end != null && day > end)
    }

    fun counts(today: LocalDate, weekStart: Int = 0): SidebarCounts {
        val c = SidebarCounts()
        val weekEnd = today.plusDays(6)
        for (o in occurrences) {
            val task = tasks[o.id1] ?: continue
            if (o.status == OccurrenceStatus.COMPLETED) { c.completed++; continue }
            if (o.status == OccurrenceStatus.ABANDONED) { c.abandoned++; continue }
            c.allPending++
            c.perList[task.id3] = (c.perList[task.id3] ?: 0) + 1
            if (task.collected) c.collected++
            if (task.important) c.important++
            if (task.undated) { c.undated++; continue }
            if (o.overlaps(today, today)) c.today++
            if (o.overlaps(today, weekEnd)) c.next7Days++
            val last = o.endDate
            if (last != null && last < today) {
                c.overdue++
                c.overduePerList[task.id3] = (c.overduePerList[task.id3] ?: 0) + 1
                if (task.important) c.overdueImportant++
                if (task.collected) c.overdueCollected++
            }
        }
        val monday = today.plusDays(-floorMod(today.weekday - weekStart, 7))
        c.focusThisWeek = focusBetween(monday, monday.plusDays(6)).size
        return c
    }
}

/** Sidebar entries (Swift SidebarItem). `List` carries the list id. */
sealed class SidebarItem(val title: String) {
    object Overdue : SidebarItem("逾期")
    object Today : SidebarItem("今天")
    object Next7 : SidebarItem("近 7 天")
    object All : SidebarItem("全部待办")
    object Important : SidebarItem("重要待办")
    object Quadrant : SidebarItem("四象限")
    object Calendar : SidebarItem("日历")
    object Undated : SidebarItem("无日期")
    object Collected : SidebarItem("收藏")
    object Completed : SidebarItem("已完成")
    object Abandoned : SidebarItem("已放弃")
    object Focus : SidebarItem("专注记录")
    object Habits : SidebarItem("习惯打卡")
    object Stats : SidebarItem("统计")
    object Importer : SidebarItem("导入日程")
    object Conflicts : SidebarItem("日程冲突")
    data class List(val id3: String) : SidebarItem("分类")

    companion object {
        /** Same order as the macOS sidebar "视图" group. */
        // Getter, not a stored val: a stored list is built while SidebarItem is still initializing and captures null objects.
        val views: kotlin.collections.List<SidebarItem>
            get() = listOf(Overdue, Today, Next7, All, Important, Quadrant, Calendar, Conflicts, Undated, Collected, Completed, Abandoned)
    }
}

/** Overdue items live only under 逾期; calendar/completed/abandoned show everything. */
object OverdueFilter {
    fun apply(items: List<OccurrenceItem>, item: SidebarItem, today: LocalDate): List<OccurrenceItem> = when (item) {
        SidebarItem.Overdue -> items.filter { it.isOverdue(today) }
        SidebarItem.Calendar, SidebarItem.Completed, SidebarItem.Abandoned -> items
        else -> items.filter { !it.isOverdue(today) }
    }
}

/** Drawer / tablet sidebar logic: counts per entry (same口径 as macOS SidebarView.badge). */
object DrawerModel {
    fun badge(item: SidebarItem, counts: SidebarCounts, conflictCount: Int): Int = when (item) {
        SidebarItem.Today -> counts.today
        SidebarItem.Next7 -> counts.next7Days
        SidebarItem.All -> counts.activePending
        SidebarItem.Undated -> counts.undated
        SidebarItem.Collected -> counts.activeCollected
        SidebarItem.Important -> counts.activeImportant
        SidebarItem.Completed -> counts.completed
        SidebarItem.Abandoned -> counts.abandoned
        SidebarItem.Overdue -> counts.overdue
        SidebarItem.Conflicts -> conflictCount
        else -> 0
    }

    fun listBadge(id3: String, counts: SidebarCounts): Int = counts.activeList(id3)

    /** Overdue / conflicts turn red when non-zero. */
    fun isAlert(item: SidebarItem, count: Int): Boolean = (item == SidebarItem.Overdue || item == SidebarItem.Conflicts) && count > 0
}
