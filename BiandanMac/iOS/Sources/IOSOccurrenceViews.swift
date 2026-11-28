import SwiftUI

struct IOSOccurrenceRow: View {
    @Environment(AppModel.self) private var model
    @Environment(\.iosLayoutMode) private var layoutMode
    let item: OccurrenceItem
    /// 当前正在看的清单 id；该清单内的待办不再重复显示分类标签。
    var hideListID: String?
    var body: some View {
        IOSTodoCard(item: item, today: model.today,
                    color: model.snapshot.list(item.task.id3)?.swatch ?? IOSColors.selectedOrange,
                    category: IOSCategoryLabel.make(item, snapshot: model.snapshot, hideListID: hideListID),
                    showsActions: true,
                    focus: IOSPomodoroState(session: model.pomodoro, now: Date()).isLinked(to: item) ? model.pomodoro : nil,
                    wideFocus: layoutMode.isPad) {
            Task { await model.toggleCompletion(item) }
        }
        .iosQuickActions(item, mode: layoutMode.isPad ? .noSwipe : .full)
        .listRowBackground(Color.clear)
        .listRowSeparator(.hidden)
    }
}
enum IOSFormat {
    static func dateText(_ item: OccurrenceItem) -> String? {
        guard !item.task.undated, let start = item.occurrence.startDate else { return nil }
        if let end = item.occurrence.endDate, end != start { return "\(start) – \(end)" }
        return "\(start)"
    }
}

/// 旧名称，保留给既有调用。详情编辑见 `IOSTaskDetailView`。
typealias IOSOccurrenceDetail = IOSTaskDetailView

/// 日历日期转换（日历页本身见 IOSCalendarPage）。
enum IOSCalendarView {
    static func localDate(_ date: Date) -> LocalDate {
        let c = Calendar.current.dateComponents([.year, .month, .day], from: date)
        return LocalDate(year: c.year ?? 1970, month: c.month ?? 1, day: c.day ?? 1) ?? .today()
    }
}

/// 日程冲突：近 30 天时间重叠的日程，按日期分组；点任务打开详情。
struct IOSConflictList: View {
    @Environment(AppModel.self) private var model
    @Environment(\.iosLayoutMode) private var layoutMode
    var body: some View {
        let groups = model.scheduleConflicts
        if groups.isEmpty {
            ContentUnavailableView("近 30 天没有日程冲突", systemImage: "checkmark.seal",
                                   description: Text("待完成的定时日程时间段有交叉时，会在这里列出"))
        } else if layoutMode.isPad {
            IOSCardGrid { columns in
                LazyVStack(alignment: .leading, spacing: 16) {
                    ForEach(groups) { group in
                        VStack(alignment: .leading, spacing: 8) {
                            Label {
                                Text(verbatim: ScheduleConflicts.dayText(group.day, today: model.today)
                                     + " · " + ScheduleConflicts.rangeText(group.start, group.end))
                            } icon: {
                                Image(systemName: "exclamationmark.triangle.fill")
                            }
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(Theme.overdue)
                            LazyVGrid(columns: columns, spacing: IOSGridLayout.spacing) {
                                ForEach(group.slots, id: \.item.id) { slot in
                                    VStack(alignment: .leading, spacing: 4) {
                                        Text(verbatim: ScheduleConflicts.rangeText(slot.start, slot.end))
                                            .font(.footnote.weight(.semibold)).monospacedDigit()
                                            .foregroundStyle(Theme.overdue)
                                        IOSOccurrenceRow(item: slot.item, hideListID: nil)
                                    }
                                    .iosOpensDetail(slot.item)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            List {
                ForEach(groups) { group in
                    Section {
                        ForEach(group.slots, id: \.item.id) { slot in
                            VStack(alignment: .leading, spacing: 4) {
                                Text(verbatim: ScheduleConflicts.rangeText(slot.start, slot.end))
                                    .font(.footnote.weight(.semibold)).monospacedDigit()
                                    .foregroundStyle(Theme.overdue)
                                IOSOccurrenceRow(item: slot.item, hideListID: nil)
                            }
                            .iosOpensDetail(slot.item)
                            .listRowInsets(EdgeInsets(top: 5, leading: 16, bottom: 5, trailing: 16))
                        }
                    } header: {
                        Label {
                            Text(verbatim: ScheduleConflicts.dayText(group.day, today: model.today)
                                 + " · " + ScheduleConflicts.rangeText(group.start, group.end))
                        } icon: {
                            Image(systemName: "exclamationmark.triangle.fill")
                        }
                        .foregroundStyle(Theme.overdue)
                    }
                }
            }
            .listStyle(.plain)
            .scrollContentBackground(.hidden)
            .contentMargins(.bottom, 72, for: .scrollContent)
        }
    }
}
