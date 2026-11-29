package ai.racore.biandan.ui
import ai.racore.biandan.core.*
/** Pure draft/validation logic for the compose and edit sheets (no Android types, unit tested in app/src/test). */
enum class RepeatPreset(val title: String) {
    NONE("不重复"), DAILY("每天"), WORKDAYS("工作日"), WEEKLY("每周"), MONTHLY("每月"), YEARLY("每年"), CUSTOM("自定义")
}
/** Custom repeat editor state. [dates] are the codes the core expects: weekday 0-6 (0 = Sunday), day 1-32 (32 = month end), MM-DD. */
data class CustomRepeat(
    val unit: LoopUnitKind = LoopUnitKind.DAY,
    val interval: Int = 1,
    val dates: Set<String> = emptySet(),
    val filter: DayFilter = DayFilter.ALL,
    val durationDays: Int = 1,
) {
    fun toRule(start: LocalDate): RepeatRule {
        val picked = dates.ifEmpty {
            when (unit) {
                LoopUnitKind.WEEK -> setOf(start.weekday.toString())
                LoopUnitKind.MONTH -> setOf(start.day.toString())
                LoopUnitKind.YEAR -> setOf("%02d-%02d".format(start.month, start.day))
                else -> emptySet()
            }
        }
        return RepeatRule(LoopSet.CUSTOM, unit, interval, picked.sorted().takeIf { it.isNotEmpty() }, filter, durationDays)
    }
    companion object {
        fun of(rule: RepeatRule) = CustomRepeat(
            rule.unit ?: LoopUnitKind.DAY, rule.interval ?: 1, rule.dates.orEmpty().toSet(), rule.dayFilter ?: DayFilter.ALL, rule.durationDays ?: 1,
        )
    }
}
data class RepeatChoice(val preset: RepeatPreset = RepeatPreset.NONE, val custom: CustomRepeat = CustomRepeat(), val endDate: LocalDate? = null) {
    /** The rule this choice stands for when the series starts on [start]; null for [RepeatPreset.NONE]. */
    fun rule(start: LocalDate): RepeatRule? = when (preset) {
        RepeatPreset.NONE -> null
        RepeatPreset.DAILY -> QuickAddParser.resolveRepeat(QuickAddParser.RepeatSpec.Daily, start, start).rule
        RepeatPreset.WORKDAYS -> QuickAddParser.resolveRepeat(QuickAddParser.RepeatSpec.Workdays, start, start).rule
        RepeatPreset.WEEKLY -> QuickAddParser.resolveRepeat(QuickAddParser.RepeatSpec.Custom(LoopUnitKind.WEEK, 1, null), start, start).rule
        RepeatPreset.MONTHLY -> QuickAddParser.resolveRepeat(QuickAddParser.RepeatSpec.Custom(LoopUnitKind.MONTH, 1, null), start, start).rule
        RepeatPreset.YEARLY -> QuickAddParser.resolveRepeat(QuickAddParser.RepeatSpec.Custom(LoopUnitKind.YEAR, 1, null), start, start).rule
        RepeatPreset.CUSTOM -> custom.toRule(start)
    }
    companion object {
        /** Reads a task's stored rule back into a choice (a rule equal to a preset shows as that preset). */
        fun of(task: TaskDef): RepeatChoice {
            val rule = RepeatRule.of(task) ?: return RepeatChoice()
            val start = task.startDate
            val preset = RepeatPreset.entries.firstOrNull { p -> p != RepeatPreset.NONE && p != RepeatPreset.CUSTOM && start != null && RepeatChoice(p).rule(start) == rule }
            val end = task.endDate
            return if (preset != null) RepeatChoice(preset, endDate = end) else RepeatChoice(RepeatPreset.CUSTOM, CustomRepeat.of(rule), end)
        }
    }
}
/** When to remind. [Fixed] is stored as is; [MinutesBefore] is turned into a fixed time from the start. */
sealed interface ReminderChoice {
    data object None : ReminderChoice
    data class MinutesBefore(val minutes: Int) : ReminderChoice
    data class Fixed(val date: LocalDate, val time: LocalTime) : ReminderChoice
    /** Absolute (date, time) or null when there is no reminder. All-day tasks use 09:00 as the base time. */
    fun resolve(startDate: LocalDate?, startTime: LocalTime?): Pair<LocalDate, LocalTime>? = when (this) {
        None -> null
        is Fixed -> date to time
        is MinutesBefore -> {
            if (startDate == null) null else {
                val base = startTime ?: LocalTime.of(9, 0)!!
                val total = startDate.daysSinceEpoch.toLong() * 1440 + base.hour * 60 + base.minute - minutes
                val day = Math.floorDiv(total, 1440L).toInt()
                val minute = Math.floorMod(total, 1440L).toInt()
                LocalDate.fromEpochDays(day) to LocalTime.of(minute / 60, minute % 60)!!
            }
        }
    }
    companion object {
        val minuteOptions = listOf(0, 5, 10, 15, 30, 60, 1440)
        fun label(minutes: Int) = when (minutes) { 0 -> "准时"; 60 -> "提前 1 小时"; 1440 -> "提前 1 天"; else -> "提前 $minutes 分钟" }
        fun of(task: TaskDef): ReminderChoice {
            if (!task.hasTimeReminder) return None
            val d = LocalDate.parse(task.remindDate) ?: return None
            return Fixed(d, LocalTime.parse(task.remindTime ?: "") ?: return None)
        }
    }
}
/** A place: name plus coordinates (either may be missing). */
data class Place(val name: String = "", val latitude: Double? = null, val longitude: Double? = null) {
    val isEmpty: Boolean get() = name.isBlank() && latitude == null && longitude == null
}
/** Compose-sheet options on top of the quick-add text; every field's default means "leave to the parser". */
data class ComposeExtras(
    val repeat: RepeatChoice = RepeatChoice(),
    val reminder: ReminderChoice? = null,
    val subtasks: List<String> = emptyList(),
    val place: Place = Place(),
    val date: LocalDate? = null,
    val undated: Boolean = false,
)
object ComposeLogic {
    /** Quick-add parse result with the form options applied. Null when there is no title yet. */
    fun build(draft: QuickAddDraft, preset: NewTaskPreset, extras: ComposeExtras, today: LocalDate, weekStart: Int, chinaMakeup: Boolean): CreateTaskInput? {
        val adjusted = if (extras.undated) draft.copy(dateSet = true, date = null, startTime = null, repeatRule = null) else if (extras.date != null) draft.copy(dateSet = true, date = extras.date) else draft
        val input = QuickAddParser.input(adjusted, preset) ?: return null
        input.weekStart = weekStart; input.chinaMakeup = chinaMakeup
        val start = input.startDate
        if (extras.repeat.preset != RepeatPreset.NONE && start != null) {
            val rule = extras.repeat.rule(start)
            input.repeatRule = rule
            input.endDate = extras.repeat.endDate ?: rule?.let { QuickAddParser.seriesEnd(start, it) } ?: start
        }
        if (start != null) extras.reminder?.let { choice ->
            val at = choice.resolve(start, input.startTime)
            input.reminderDate = at?.first; input.reminderTime = at?.second
        }
        if (extras.subtasks.isNotEmpty()) input.subtasks = extras.subtasks.map { it.trim() }
        if (!extras.place.isEmpty) input.location = LocationInput(extras.place.name.trim().ifEmpty { null }, extras.place.latitude, extras.place.longitude)
        return input
    }
    /** User-facing reason this input cannot be created, or null. Runs the same core planner the data layer uses. */
    fun problem(input: CreateTaskInput): String? = try {
        TaskPlanner.plan(input, "1000000000000", input.listId.toLongOrNull() ?: 1L); null
    } catch (e: TaskInputException) { e.message } catch (e: RecurrenceError) { e.message }
    /** Dates the saved task will occupy (same expansion the data layer stores). */
    fun occurrenceDays(input: CreateTaskInput): List<String> =
        try { TaskPlanner.plan(input, "1000000000000", input.listId.toLongOrNull() ?: 1L).occurrences.mapNotNull { it.string("startTime") } } catch (_: Exception) { emptyList() }
    fun isDirty(text: String, extras: ComposeExtras, preset: NewTaskPreset, important: Boolean, urgent: Boolean, listId: String) =
        text.isNotBlank() || extras != ComposeExtras() || important != preset.important || urgent != preset.urgent || listId != preset.listId
}
/** Everything the edit sheet can change on one task. */
data class EditDraft(
    val title: String,
    val remark: String,
    val important: Boolean,
    val urgent: Boolean,
    val listId: String,
    val collected: Boolean,
    val subtasks: List<String>,
    val reminder: ReminderChoice,
    val repeat: RepeatChoice,
    val place: Place,
) {
    val quadrant: Quadrant get() = Quadrant.of(important, urgent)
    companion object {
        fun of(task: TaskDef) = EditDraft(
            task.taskTitle, task.content.remark, task.important, task.urgent, task.id3, task.collected, task.content.subtasks,
            ReminderChoice.of(task), RepeatChoice.of(task),
            Place(task.location, task.latitude.takeIf { task.hasCoordinate }, task.longitude.takeIf { task.hasCoordinate }),
        )
    }
}
sealed interface EditOp {
    data class Text(val title: String, val remark: String) : EditOp
    data class SetQuadrant(val important: Boolean, val urgent: Boolean) : EditOp
    data class SetList(val listId: String) : EditOp
    data class SetCollected(val collected: Boolean) : EditOp
    data class Subtasks(val titles: List<String>) : EditOp
    data class Reminder(val date: LocalDate?, val clock: String?) : EditOp
    data class Repeat(val rule: RepeatRule?, val endDate: LocalDate?) : EditOp
    data class Location(val place: Place) : EditOp
}
object EditLogic {
    /** Operations needed to turn [initial] into [now] on a task starting at [start]; nothing for unchanged fields. */
    fun diff(initial: EditDraft, now: EditDraft, start: LocalDate?, startTime: LocalTime?): List<EditOp> = buildList {
        val title = now.title.trim().ifEmpty { initial.title }
        if (title != initial.title || now.remark != initial.remark) add(EditOp.Text(title, now.remark))
        if (now.important != initial.important || now.urgent != initial.urgent) add(EditOp.SetQuadrant(now.important, now.urgent))
        if (now.listId != initial.listId) add(EditOp.SetList(now.listId))
        if (now.collected != initial.collected) add(EditOp.SetCollected(now.collected))
        val subs = now.subtasks.map { it.trim() }.filter { it.isNotEmpty() }
        if (subs != initial.subtasks) add(EditOp.Subtasks(subs))
        val at = now.reminder.resolve(start, startTime)
        if (at != initial.reminder.resolve(start, startTime)) add(EditOp.Reminder(at?.first, at?.second?.text))
        if (now.repeat != initial.repeat && start != null) add(EditOp.Repeat(now.repeat.rule(start), now.repeat.endDate))
        if (now.place != initial.place) add(EditOp.Location(now.place))
    }
    fun isDirty(initial: EditDraft, now: EditDraft) = initial != now
}
/** The 改期 choices of the quick-action panel. */
object QuickDates {
    enum class Choice(val title: String) { TODAY("今天"), TOMORROW("明天"), NEXT_MONDAY("下周一"), NONE("无日期") }
    fun date(choice: Choice, today: LocalDate): LocalDate? = when (choice) {
        Choice.TODAY -> today
        Choice.TOMORROW -> today.plusDays(1)
        Choice.NEXT_MONDAY -> today.plusDays(((1 - today.weekday + 6) % 7) + 1) // weekday: 0 = Sunday, so Monday is 1
        Choice.NONE -> null
    }
    /** Choices that make sense for [item]: same-day choices are hidden, clearing needs a dated non-repeating task. */
    fun available(item: OccurrenceItem, today: LocalDate): List<Choice> = Choice.entries.filter { c ->
        val target = date(c, today)
        when {
            c == Choice.NONE -> !item.task.isRepeating && !item.task.undated
            else -> target != item.occurrence.startDate
        }
    }
}
