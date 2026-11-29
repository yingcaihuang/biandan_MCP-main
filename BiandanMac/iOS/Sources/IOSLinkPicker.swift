import SwiftUI

/// 番茄钟关联事项的筛选范围。
enum IOSLinkScope: Hashable {
    case today, next7, view(SidebarItem), day(LocalDate), all
}

/// 关联候选：只含待完成事项，按范围 + 搜索词筛出，开始日升序、同日按开始时刻，无日期的排在最后。
enum IOSLinkCandidates {
    /// 范围条上显示哪些范围，按显示顺序。「当前视图」只在最近选中的是今天 / 近 7 天 / 全部之外的视图时出现，
    /// 「日历所选」在选中日不是今天时出现。
    static func scopes(lastFilter: SidebarItem?, calendarDay: LocalDate, today: LocalDate) -> [IOSLinkScope] {
        var result: [IOSLinkScope] = [.today, .next7]
        if let filter = lastFilter, ![.today, .next7, .all].contains(filter) { result.append(.view(filter)) }
        if calendarDay != today { result.append(.day(calendarDay)) }
        result.append(.all)
        return result
    }

    /// 打开选择器时默认选哪个范围：用户在今天以外的视图里就沿用它，否则今天。
    static func defaultScope(lastFilter: SidebarItem?) -> IOSLinkScope {
        switch lastFilter {
        case nil, .today?, .all?: return .today
        case .next7?: return .next7
        case let filter?: return .view(filter)
        }
    }

    @MainActor static func items(scope: IOSLinkScope, search: String, model: AppModel) -> [OccurrenceItem] {
        let base: [OccurrenceItem]
        switch scope {
        case .today: base = model.items(for: .today)
        case .next7: base = model.items(for: .next7)
        case .all: base = model.items(for: .all)
        case .view(let filter): base = model.items(for: filter)
        case .day(let day): base = model.items(for: .calendar).filter { IOSCalendarPage.covers($0, day) }
        }
        let query = search.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let pending = base.filter { $0.status == .pending }
        let matched = query.isEmpty ? pending : pending.filter { matches($0, query: query, model: model) }
        return sorted(matched)
    }

    @MainActor static func matches(_ item: OccurrenceItem, query: String, model: AppModel) -> Bool {
        let list = model.snapshot.list(item.task.id3)?.displayName ?? ""
        return [item.task.taskTitle, item.task.taskContent, list].contains { $0.lowercased().contains(query) }
    }

    static func sorted(_ items: [OccurrenceItem]) -> [OccurrenceItem] {
        items.enumerated().sorted { a, b in
            switch (a.element.occurrence.startDate, b.element.occurrence.startDate) {
            case (nil, nil): return a.offset < b.offset
            case (nil, _): return false
            case (_, nil): return true
            case let (x?, y?):
                if x != y { return x < y }
                switch (a.element.occurrence.startClock, b.element.occurrence.startClock) {
                case let (p?, q?) where p != q: return p < q
                case (nil, _?): return true
                case (_?, nil): return false
                default: return a.offset < b.offset
                }
            }
        }.map(\.element)
    }

    /// 同一天的归一组：组标题用开始日，无日期单独一组。
    static func grouped(_ items: [OccurrenceItem]) -> [(day: LocalDate?, items: [OccurrenceItem])] {
        var groups: [(day: LocalDate?, items: [OccurrenceItem])] = []
        for item in items {
            let day = item.occurrence.startDate
            if let last = groups.last, last.day == day { groups[groups.count - 1].items.append(item) }
            else { groups.append((day, [item])) }
        }
        return groups
    }
}

extension IOSLinkScope {
    @MainActor func title(model: AppModel) -> String {
        switch self {
        case .today: return "今天"
        case .next7: return "近 7 天"
        case .all: return "全部待办"
        case .view(let filter): return "当前视图（\(model.title(for: filter))）"
        case .day(let day): return "日历所选（\(IOSDateFormat.day(day, today: model.today))）"
        }
    }

    @MainActor func chipTitle(model: AppModel) -> String {
        switch self {
        case .view(let filter): return model.title(for: filter)
        case .day(let day): return IOSDateFormat.shortDay(day, today: model.today)
        default: return title(model: model)
        }
    }
}

/// 选择关联事项的 sheet：顶部搜索 + 范围胶囊条，按日分组的列表，第一行「不关联」。
struct IOSLinkPickerSheet: View {
    @Environment(AppModel.self) private var model
    @Environment(IOSViewContext.self) private var context
    @Environment(\.dismiss) private var dismiss
    let selected: OccurrenceItem?
    let onPick: (OccurrenceItem?) -> Void
    @State private var scope: IOSLinkScope?
    @State private var search = ""

    private var scopes: [IOSLinkScope] {
        IOSLinkCandidates.scopes(lastFilter: context.lastFilter, calendarDay: context.calendarDay, today: model.today)
    }
    private var activeScope: IOSLinkScope { scope ?? IOSLinkCandidates.defaultScope(lastFilter: context.lastFilter) }

    var body: some View {
        let items = IOSLinkCandidates.items(scope: activeScope, search: search, model: model)
        NavigationStack {
            VStack(spacing: 0) {
                chipBar
                List {
                    Button { onPick(nil); dismiss() } label: {
                        HStack {
                            Image(systemName: "link.badge.plus").foregroundStyle(Theme.subtext)
                            Text("不关联").foregroundStyle(Theme.text)
                            Spacer()
                            if selected == nil { Image(systemName: "checkmark").foregroundStyle(IOSColors.selectedOrange) }
                        }
                    }
                    if items.isEmpty { emptyState }
                    ForEach(Array(IOSLinkCandidates.grouped(items).enumerated()), id: \.offset) { _, group in
                        Section {
                            ForEach(group.items) { item in row(item) }
                        } header: { header(group.day) }
                    }
                }
                .listStyle(.insetGrouped)
                .scrollContentBackground(.hidden)
            }
            .background(IOSColors.backgroundBottom)
            .navigationTitle("关联事项").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } } }
            .searchable(text: $search, placement: .navigationBarDrawer(displayMode: .always), prompt: "搜索标题、备注、分类")
        }
        #if DEBUG
        .onAppear {
            // 仅 Debug：BIANDAN_IOS_LINK_SCOPE / BIANDAN_IOS_LINK_SEARCH 预置范围和搜索词（截图用）。
            guard IOSLaunchSheet.current == "focus-picker" else { return }
            switch IOSDemo.linkScope {
            case "next7": scope = .next7
            case "all": scope = .all
            case "day": scope = .day(context.calendarDay)
            case "view": if let filter = context.lastFilter { scope = .view(filter) }
            default: break
            }
            if let text = IOSDemo.linkSearch { search = text }
        }
        #endif
        .iosChineseDatePicker()
        .presentationDetents(IOSLaunchSheet.current == "focus-picker" ? [.large] : [.medium, .large])
        .presentationDragIndicator(.visible)
    }

    private var chipBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(scopes, id: \.self) { item in
                    let on = item == activeScope
                    Button { scope = item } label: {
                        Text(item.chipTitle(model: model))
                            .font(.system(size: 14, weight: .medium)).lineLimit(1)
                            .foregroundStyle(on ? Color.white : Theme.text)
                            .padding(.horizontal, 14).frame(height: 34)
                            .background(on ? IOSColors.selectedOrange : Color.primary.opacity(0.06), in: Capsule())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(item.title(model: model))
                    .accessibilityAddTraits(on ? .isSelected : [])
                }
            }
            .padding(.horizontal, 16).padding(.vertical, 8)
        }
    }

    private var emptyState: some View {
        ContentUnavailableView(search.isEmpty ? "这个范围没有待办" : "没有匹配的待办",
                               systemImage: search.isEmpty ? "tray" : "magnifyingglass",
                               description: Text("换一个范围，例如「近 7 天」或「全部待办」。"))
            .listRowBackground(Color.clear)
    }

    @ViewBuilder private func header(_ day: LocalDate?) -> some View {
        if let day {
            HStack(spacing: 6) {
                Text(IOSDateFormat.day(day, today: model.today))
                Text(IOSDateFormat.relative(day, today: model.today)).foregroundStyle(IOSColors.selectedOrange)
            }
        } else {
            Text("无日期")
        }
    }

    private func row(_ item: OccurrenceItem) -> some View {
        let color = model.snapshot.list(item.task.id3)?.swatch ?? IOSColors.selectedOrange
        let time = item.occurrence.startClock.flatMap { $0 == .startOfDay ? nil : $0.shortText }
        return Button { onPick(item); dismiss() } label: {
            HStack(spacing: 10) {
                Circle().fill(color).frame(width: 10, height: 10)
                Text(item.task.taskTitle).foregroundStyle(Theme.text).lineLimit(2)
                Spacer(minLength: 8)
                if let time { Text(time).font(.system(size: 13)).foregroundStyle(Theme.subtext).monospacedDigit() }
                if selected?.id == item.id { Image(systemName: "checkmark").foregroundStyle(IOSColors.selectedOrange) }
            }
        }
    }
}
