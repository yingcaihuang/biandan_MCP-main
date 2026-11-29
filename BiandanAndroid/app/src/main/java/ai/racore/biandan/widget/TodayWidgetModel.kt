package ai.racore.biandan.widget
import ai.racore.biandan.core.*
/** One widget row: time label ("全天" when the task has no clock time) and title. Built from the local snapshot only. */
data class WidgetRow(val time: String, val title: String)
data class WidgetModel(val rows: List<WidgetRow>, val more: Int, val total: Int)
object TodayWidgetModel {
    private val clock = Regex("\\d{2}:\\d{2}")
    /** Today's pending occurrences, all-day first, then by start time; at most [limit] rows. */
    fun build(snap: DataSnapshot, today: LocalDate, limit: Int): WidgetModel {
        val items = snap.items(OccurrenceQuery(today, today)).filter { it.status == OccurrenceStatus.PENDING }
        val rows = items.map { WidgetRow(timeOf(it), it.task.taskTitle.ifBlank { "(无标题)" }) }
            .sortedWith(compareBy<WidgetRow> { it.time != "全天" }.thenBy { it.time })
        return WidgetModel(rows.take(limit), (rows.size - limit).coerceAtLeast(0), rows.size)
    }
    private fun timeOf(i: OccurrenceItem): String {
        if (i.task.haveNoTime == 1 || i.task.undated) return "全天"
        val m = clock.find(i.occurrence.startTime ?: i.task.startTime ?: return "全天")?.value ?: return "全天"
        return if (m == "00:00") "全天" else m
    }
}
