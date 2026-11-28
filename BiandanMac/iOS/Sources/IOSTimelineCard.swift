import SwiftUI
/// 按页面开关决定是否显示时光轴卡片。
struct IOSTimelineSlot: View {
    let page: IOSTimelinePrefs.Page
    let item: SidebarItem
    @AppStorage private var shown: Bool
    init(page: IOSTimelinePrefs.Page, item: SidebarItem) {
        self.page = page
        self.item = item
        _shown = AppStorage(wrappedValue: true, page.key)
    }
    var body: some View {
        if shown { IOSTimelineCard(item: item) }
    }
}
/// 时光轴卡片：完成率圆环 + 问候 + 时间范围，展开后显示共享的时间条。点圆点弹出气泡。
struct IOSTimelineCard: View {
    @Environment(AppModel.self) private var model
    @Environment(\.horizontalSizeClass) private var sizeClass
    @Environment(\.iosOpenDetail) private var openDetail
    let item: SidebarItem
    @State private var expanded: Bool
    @State private var bubble: OccurrenceItem?
    init(item: SidebarItem) {
        self.item = item
        let compact = UIDevice.current.userInterfaceIdiom == .phone
        _expanded = State(initialValue: IOSTimelinePrefs().isExpanded(compact: compact))
    }
    private var compact: Bool { sizeClass != .regular }
    private var progressNote: String {
        if item == .undated { return "完成率 = 已完成 ÷ 无日期任务总数，不含已放弃" }
        return "完成率 = 已完成 ÷ 安排在" + model.summaryRange.title + "的日程，不含已放弃；逾期的按原定日期计入"
    }
    var body: some View {
        let progress = model.progressSummary(for: item)
        let label = model.progressLabel(for: item)
        let hour = Calendar.current.component(.hour, from: Date())
        let name = model.profile.displayName
        let greeting = name.isEmpty ? Greeting.text(hour: hour) : Greeting.text(hour: hour) + "，" + name
        let timed = item != .undated
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 10) {
                SummaryProgressRing(progress: progress, label: label, size: 44, lineWidth: 5)
                VStack(alignment: .leading, spacing: 2) {
                    Text(greeting).font(.system(size: 15, weight: .bold)).foregroundStyle(Theme.text).lineLimit(1)
                    Text(Greeting.subtitle(progress, label: label))
                        .font(.system(size: 12)).foregroundStyle(Theme.subtext).lineLimit(compact && !expanded ? 1 : 2)
                }
                Spacer(minLength: 4)
                if timed {
                    Button {
                        withAnimation(.easeInOut(duration: 0.15)) { expanded.toggle() }
                        IOSTimelinePrefs().setExpanded(expanded)
                    } label: {
                        Image(systemName: expanded ? "chevron.up" : "chevron.down")
                            .font(.system(size: 12, weight: .bold)).foregroundStyle(Theme.subtext)
                            .frame(width: 30, height: 36).contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(expanded ? "收起时光轴" : "展开时光轴")
                }
            }
            if timed && expanded {
                Picker("时间范围", selection: Binding(get: { model.summaryRange }, set: { model.summaryRange = $0 })) {
                    ForEach(ProgressRange.allCases) { Text($0.title).tag($0) }
                }
                .pickerStyle(.segmented)
                TimelineView(.periodic(from: .now, by: 60)) { context in
                    SummaryTimelineStrip(items: model.timelineItems(for: item), range: model.summaryRange,
                                         today: model.today, now: context.date,
                                         tint: { model.timelineTint(for: $0) }, selectedID: bubble?.id,
                                         onSelect: { bubble = $0 },
                                         onShowConflicts: { model.sidebarSelection = .conflicts })
                }
                .frame(maxHeight: 110)
                Text(verbatim: progressNote).font(.system(size: 11)).foregroundStyle(Theme.fieldName).lineLimit(2)
            }
        }
        .padding(.horizontal, 14).padding(.vertical, 10)
        .iosGlassCard(cornerRadius: 16)
        .padding(.horizontal, 16)
        .popover(item: $bubble) { occurrence in
            let row = IOSTimelineBubble.row(occurrence, today: model.today)
            VStack(alignment: .leading, spacing: 8) {
                HStack(spacing: 8) {
                    Circle().fill(model.timelineTint(for: occurrence)).frame(width: 10, height: 10)
                    Text(row.title).font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text)
                }
                Text(row.detail).font(.footnote).foregroundStyle(row.overdue ? Theme.overdue : Theme.subtext)
                Button("查看详情") {
                    bubble = nil
                    openDetail(occurrence)
                }
                .font(.footnote.weight(.semibold))
            }
            .padding(14)
            .frame(minWidth: 220, alignment: .leading)
            .presentationCompactAdaptation(.popover)
        }
        .onAppear {
            #if DEBUG
            if IOSDemo.timelineBubble, bubble == nil { bubble = model.timelineItems(for: item).first }
            #endif
        }
    }
}
/// 气泡文案（纯函数，便于测试）：标题 + 日期范围 · 状态，逾期时追加「逾期」。
enum IOSTimelineBubble {
    struct Row: Equatable { var title: String; var detail: String; var overdue: Bool }
    static func row(_ item: OccurrenceItem, today: LocalDate) -> Row {
        let base = TimelineStyle.tooltipRow(item, color: .clear, today: today)
        let overdue = item.isOverdue(today: today)
        return Row(title: base.title, detail: base.detail + (overdue ? " · 逾期" : ""), overdue: overdue)
    }
}
