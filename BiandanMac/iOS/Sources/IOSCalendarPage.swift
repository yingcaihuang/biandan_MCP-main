import SwiftUI
/// iPhone「日历」页：年/月/周切换、周条（农历/节气 + 完成数）、当天待办卡片。
struct IOSCalendarPage: View {
    @Environment(AppModel.self) private var model
    var onMenu: () -> Void = {}
    var onAI: () -> Void = {}
    var onAvatar: () -> Void = {}
    enum Scale: String, CaseIterable { case year = "年", month = "月", week = "周" }
    enum StatusFilter: String, CaseIterable { case all = "全部", pending = "待完成", done = "已完成" }
    @State private var scale: Scale = .week
    @State private var selected: LocalDate = .today()
    @State private var status: StatusFilter = .all
    @State private var importantOnly = false
    private var filterActive: Bool { status != .all || importantOnly }
    /// 与 IOSCalendarView 相同的重叠判断：开始日 ≤ 当天 ≤ 结束日。
    static func covers(_ item: OccurrenceItem, _ day: LocalDate) -> Bool {
        guard let s = item.occurrence.startDate else { return false }
        let e = item.occurrence.endDate ?? s
        return s <= day && day <= e
    }
    var body: some View {
        let all = model.items(for: .calendar)
        let dayItems = all.filter { Self.covers($0, selected) }.filter(passes)
        NavigationStack {
            VStack(spacing: 8) {
                IOSHeaderBar(title: "日历", onMenu: onMenu, onAI: onAI, onAvatar: onAvatar)
                controls
                switch scale {
                case .year: yearList
                case .month: monthGrid(all)
                case .week: weekStrip(all)
                }
                if scale != .year { dayHeading(count: dayItems.count) }
                if scale != .year {
                    ScrollView {
                        LazyVStack(spacing: 10) {
                            if dayItems.isEmpty {
                                Text("这一天没有待办").font(.system(size: 14)).foregroundStyle(Theme.subtext).padding(.top, 30)
                            }
                            ForEach(dayItems) { item in
                                NavigationLink { IOSOccurrenceDetail(item: item) } label: {
                                    IOSTodoCard(item: item, today: model.today,
                                                color: model.snapshot.list(item.task.id3)?.swatch ?? IOSColors.selectedOrange) {
                                        Task { await model.toggleCompletion(item) }
                                    }
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(.horizontal, 16)
                        .padding(.bottom, 120)
                    }
                }
            }
            .iosBackground()
            .overlay(alignment: .bottomTrailing) {
                IOSFab { model.newTaskPreset = NewTaskPreset(date: selected) }
                    .padding(.trailing, 20)
                    .padding(.bottom, 96)
            }
            .toolbar(.hidden, for: .navigationBar)
        }
    }
    private func passes(_ item: OccurrenceItem) -> Bool {
        if importantOnly && !item.task.important { return false }
        switch status {
        case .all: return true
        case .pending: return item.status == .pending
        case .done: return item.status == .completed
        }
    }
    // MARK: 控件行
    private var controls: some View {
        HStack(spacing: 10) {
            VStack(alignment: .leading, spacing: 0) {
                Text(String(format: "%d/%02d", selected.year, selected.month))
                    .font(.system(size: 20, weight: .bold)).foregroundStyle(Theme.text)
                if let lunar = LunarCalendar.lunarDay(for: selected) {
                    Text(LunarCalendar.ganzhi(year: lunar.year) + LunarCalendar.monthName(lunar.month, leap: lunar.isLeap))
                        .font(.system(size: 12)).foregroundStyle(Theme.subtext)
                }
            }
            Spacer(minLength: 0)
            Picker("范围", selection: $scale) {
                ForEach(Scale.allCases, id: \.self) { Text($0.rawValue).tag($0) }
            }
            .pickerStyle(.segmented)
            .frame(width: 130)
            Button { selected = model.today } label: {
                Text("今").font(.system(size: 14, weight: .semibold)).foregroundStyle(Theme.text)
                    .frame(width: 36, height: 36).iosGlassCapsule()
            }
            .accessibilityLabel("回到今天")
            Menu {
                Picker("状态", selection: $status) { ForEach(StatusFilter.allCases, id: \.self) { Text($0.rawValue).tag($0) } }
                Toggle("仅重要", isOn: $importantOnly)
            } label: {
                Image(systemName: filterActive ? "line.3.horizontal.decrease.circle.fill" : "line.3.horizontal.decrease.circle")
                    .font(.system(size: 18))
                    .foregroundStyle(filterActive ? IOSColors.selectedOrange : Theme.text)
                    .frame(width: 36, height: 36).iosGlassCapsule()
            }
            .accessibilityLabel("筛选")
        }
        .padding(.horizontal, 16)
    }
    // MARK: 周条
    private func weekStart(of day: LocalDate) -> LocalDate {
        day.adding(days: -floorMod(day.weekday - 1, 7)) // 周一为首
    }
    private func counts(_ all: [OccurrenceItem], _ day: LocalDate) -> (done: Int, total: Int) {
        let hit = all.filter { Self.covers($0, day) }
        return (hit.filter { $0.status == .completed }.count, hit.count)
    }
    /// 农历日名；每月初一显示月名；当天是节气时显示节气。覆盖范围外返回空串。
    static func lunarText(_ day: LocalDate) -> String {
        if let term = SolarTerm.name(on: day) { return term }
        guard let lunar = LunarCalendar.lunarDay(for: day) else { return "" }
        return lunar.day == 1 ? LunarCalendar.monthName(lunar.month, leap: lunar.isLeap) : LunarCalendar.dayName(lunar.day)
    }
    private func dayCell(_ day: LocalDate, _ all: [OccurrenceItem], showWeekday: Bool) -> some View {
        let c = counts(all, day)
        let isSel = day == selected
        return Button { selected = day } label: {
            VStack(spacing: 4) {
                if showWeekday {
                    Text(LocalDate.weekdayNames[day.weekday]).font(.system(size: 11)).foregroundStyle(Theme.subtext)
                }
                Text("\(day.day)")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(isSel ? .white : (day == model.today ? IOSColors.selectedOrange : Theme.text))
                    .frame(width: 34, height: 34)
                    .background(isSel ? IOSColors.selectedOrange : Color.clear, in: Circle())
                Text(Self.lunarText(day)).font(.system(size: 10)).foregroundStyle(Theme.subtext).lineLimit(1)
                if c.total > 0 {
                    Text("\(c.done)/\(c.total)")
                        .font(.system(size: 10, weight: .medium))
                        .foregroundStyle(c.done == c.total ? .white : Theme.text)
                        .padding(.horizontal, 6).padding(.vertical, 1)
                        .background(c.done == c.total ? IOSColors.selectedOrange : Color.black.opacity(0.07), in: Capsule())
                } else {
                    Color.clear.frame(height: 16)
                }
            }
            .frame(maxWidth: .infinity)
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(day.month)月\(day.day)日，\(c.total) 条待办")
    }
    private func weekStrip(_ all: [OccurrenceItem]) -> some View {
        let start = weekStart(of: selected)
        return HStack(spacing: 0) {
            Button { selected = selected.adding(days: -7) } label: { Image(systemName: "chevron.left").foregroundStyle(Theme.subtext) }
                .accessibilityLabel("上一周")
            ForEach(0..<7, id: \.self) { dayCell(start.adding(days: $0), all, showWeekday: true) }
            Button { selected = selected.adding(days: 7) } label: { Image(systemName: "chevron.right").foregroundStyle(Theme.subtext) }
                .accessibilityLabel("下一周")
        }
        .padding(.vertical, 10).padding(.horizontal, 6)
        .iosGlassCard()
        .padding(.horizontal, 16)
    }
    // MARK: 月视图
    private func monthGrid(_ all: [OccurrenceItem]) -> some View {
        let first = selected.firstOfMonth
        let lead = floorMod(first.weekday - 1, 7)
        let total = LocalDate.daysIn(year: selected.year, month: selected.month)
        let rows = (lead + total + 6) / 7
        return VStack(spacing: 6) {
            HStack {
                Button { selected = selected.adding(months: -1) } label: { Image(systemName: "chevron.left") }
                    .accessibilityLabel("上个月")
                Spacer()
                Button { selected = selected.adding(months: 1) } label: { Image(systemName: "chevron.right") }
                    .accessibilityLabel("下个月")
            }
            .foregroundStyle(Theme.subtext).padding(.horizontal, 8)
            HStack(spacing: 0) {
                ForEach([1, 2, 3, 4, 5, 6, 0], id: \.self) {
                    Text(LocalDate.weekdayShortNames[$0]).font(.system(size: 11)).foregroundStyle(Theme.subtext).frame(maxWidth: .infinity)
                }
            }
            ForEach(0..<rows, id: \.self) { row in
                HStack(spacing: 0) {
                    ForEach(0..<7, id: \.self) { col in
                        let n = row * 7 + col - lead + 1
                        if n >= 1 && n <= total, let day = LocalDate(year: selected.year, month: selected.month, day: n) {
                            dayCell(day, all, showWeekday: false)
                        } else {
                            Color.clear.frame(maxWidth: .infinity, minHeight: 1)
                        }
                    }
                }
            }
        }
        .padding(10)
        .iosGlassCard()
        .padding(.horizontal, 16)
    }
    // MARK: 年视图
    private var yearList: some View {
        ScrollView {
            VStack(spacing: 8) {
                HStack {
                    Button { selected = selected.adding(months: -12) } label: { Image(systemName: "chevron.left") }
                        .accessibilityLabel("上一年")
                    Spacer()
                    Text("\(String(selected.year))年").font(.system(size: 17, weight: .semibold))
                    Spacer()
                    Button { selected = selected.adding(months: 12) } label: { Image(systemName: "chevron.right") }
                        .accessibilityLabel("下一年")
                }
                .padding(.horizontal, 20)
                ForEach(1...12, id: \.self) { m in
                    Button {
                        selected = LocalDate(year: selected.year, month: m, day: 1) ?? selected
                        scale = .month
                    } label: {
                        HStack {
                            Text("\(m)月").font(.system(size: 16, weight: .medium)).foregroundStyle(Theme.text)
                            Spacer()
                            Image(systemName: "chevron.right").font(.system(size: 12)).foregroundStyle(Theme.subtext)
                        }
                        .padding(14).iosGlassCard()
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 16).padding(.bottom, 120)
        }
    }
    private func dayHeading(count: Int) -> some View {
        let lunar = LunarCalendar.headerText(for: selected)
        let text = String(format: "%d/%02d/%02d", selected.year, selected.month, selected.day)
            + (lunar.isEmpty ? "" : " \(lunar)") + "·" + LocalDate.weekdayNames[selected.weekday].replacingOccurrences(of: "周", with: "周")
        return HStack {
            Text(text).font(.system(size: 14, weight: .semibold)).foregroundStyle(Theme.text)
            Spacer()
            Text("\(count) 条").font(.system(size: 12)).foregroundStyle(Theme.subtext)
        }
        .padding(.horizontal, 20)
    }
}
