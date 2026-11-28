import SwiftUI
/// iPhone「日历」页：年/月/周切换、周条（农历/节气 + 完成数）、当天待办卡片。
struct IOSCalendarPage: View {
    @Environment(AppModel.self) private var model
    @Environment(\.iosLayoutMode) private var layoutMode
    var onMenu: () -> Void = {}
    var onAI: () -> Void = {}
    var onAvatar: () -> Void = {}
    var showsHeader = true
    enum Scale: String, CaseIterable { case year = "年", month = "月", week = "周" }
    enum StatusFilter: String, CaseIterable { case all = "全部", pending = "待完成", done = "已完成" }
    @State private var scale: Scale = .week
    @State private var selected: LocalDate = .today()
    @State private var status: StatusFilter = .all
    @State private var importantOnly = false
    @State private var panelOverride: Bool?
    @Environment(\.horizontalSizeClass) private var sizeClass
    /// 日面板是否展开：宽屏默认展开，用户点过之后以用户为准。
    private var panelExpanded: Bool { panelOverride ?? layoutMode.isPad }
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
        IOSPhoneStack {
            VStack(spacing: 8) {
                if showsHeader { IOSHeaderBar(title: "日历", onMenu: onMenu, onAI: onAI, onAvatar: onAvatar) }
                IOSTimelineSlot(page: .calendar, item: .all)
                controls
                if scale == .week {
                    weekStrip(all)
                    dayHeading(count: dayItems.count)
                    dayList(dayItems)
                } else {
                    GeometryReader { geo in
                        let expandedHeight = (geo.size.height * (layoutMode.isPad ? 0.38 : 0.42)).rounded()
                        let panelHeight = panelExpanded ? expandedHeight : Self.stripHeight
                        VStack(spacing: 0) {
                            Group {
                                if scale == .month { monthGrid(all.filter(passes)) } else { yearGrid(all.filter(passes), width: geo.size.width) }
                            }
                            .frame(maxWidth: .infinity, maxHeight: .infinity)
                            dayPanel(dayItems)
                                .frame(height: panelHeight)
                        }
                        .animation(.easeInOut(duration: 0.2), value: panelExpanded)
                    }
                }
            }
            .iosBackground()
            .overlay(alignment: .bottomTrailing) {
                if !layoutMode.isPad {
                    IOSFab { model.newTaskPreset = NewTaskPreset(date: selected) }
                        .padding(.trailing, 20)
                        .padding(.bottom, fabBottomPadding)
                }
            }
            .iosHidesPhoneNavBar()
            #if DEBUG
            .onAppear {
                guard IOSDemo.isEnabled else { return }
                if let s = IOSDemo.calendarScale { scale = s == "year" ? .year : (s == "month" ? .month : .week) }
                if IOSDemo.calendarPanelExpanded { panelOverride = true }
            }
            #endif
        }
    }
    static let stripHeight: CGFloat = 44
    /// 月/年视图下面板收起时，+ 按钮要抬到面板条上方，避免盖住展开箭头。
    private var fabBottomPadding: CGFloat {
        scale != .week && !panelExpanded ? Self.stripHeight + 12 : 16
    }
    private var isRegular: Bool { sizeClass == .regular }
    private func selectDay(_ day: LocalDate) {
        selected = day
        panelOverride = true
    }
    // MARK: 当天待办列表
    @ViewBuilder private func dayList(_ dayItems: [OccurrenceItem]) -> some View {
        if layoutMode.isPad {
            IOSCardGrid { columns in
                if dayItems.isEmpty {
                    Text("这一天没有待办").font(.system(size: 14)).foregroundStyle(Theme.subtext)
                        .frame(maxWidth: .infinity).padding(.top, 30)
                } else {
                    LazyVGrid(columns: columns, spacing: IOSGridLayout.spacing) {
                        ForEach(dayItems) { item in
                            IOSOccurrenceRow(item: item).iosOpensDetail(item).hoverEffect(.highlight)
                        }
                    }
                    .padding(.top, 4)
                }
            }
        } else {
            phoneDayList(dayItems)
        }
    }
    private func phoneDayList(_ dayItems: [OccurrenceItem]) -> some View {
        List {
            if dayItems.isEmpty {
                Text("这一天没有待办").font(.system(size: 14)).foregroundStyle(Theme.subtext)
                    .frame(maxWidth: .infinity).padding(.top, 30)
                    .listRowBackground(Color.clear)
                    .listRowSeparator(.hidden)
            }
            ForEach(dayItems) { item in
                IOSOccurrenceRow(item: item)
                    .iosOpensDetail(item)
                    .listRowInsets(EdgeInsets(top: 5, leading: 16, bottom: 5, trailing: 16))
            }
        }
        .listStyle(.plain)
        .scrollContentBackground(.hidden)
        .contentMargins(.bottom, 72, for: .scrollContent)
    }
    // MARK: 日面板（月/年视图）
    private func dayPanel(_ dayItems: [OccurrenceItem]) -> some View {
        VStack(spacing: 0) {
            Button { panelOverride = !panelExpanded } label: {
                HStack(spacing: 6) {
                    Text("\(selected.month)/\(selected.day) \(LocalDate.weekdayNames[selected.weekday]) · \(dayItems.count) 条")
                        .font(.system(size: 14, weight: .semibold)).foregroundStyle(Theme.text)
                    Spacer(minLength: 0)
                    Image(systemName: panelExpanded ? "chevron.down" : "chevron.up")
                        .font(.system(size: 13, weight: .semibold)).foregroundStyle(Theme.subtext)
                }
                .padding(.horizontal, 20)
                .frame(height: Self.stripHeight)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(panelExpanded ? "收起当天列表" : "展开当天列表")
            if panelExpanded { dayList(dayItems) }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .background(.ultraThinMaterial)
        .clipShape(UnevenRoundedRectangle(topLeadingRadius: 18, topTrailingRadius: 18))
        .shadow(color: .black.opacity(0.06), radius: 6, y: -2)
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
    private func monthGrid(_ items: [OccurrenceItem]) -> some View {
        let first = selected.firstOfMonth
        let lead = floorMod(first.weekday - 1, 7)
        let total = LocalDate.daysIn(year: selected.year, month: selected.month)
        let rows = (lead + total + 6) / 7
        let last = first.adding(days: total - 1)
        let index = IOSCalendarAggregate.index(items, from: first, to: last)
        return VStack(spacing: 4) {
            HStack {
                Button { selected = selected.adding(months: -1) } label: { Image(systemName: "chevron.left").frame(width: 36, height: 28) }
                    .accessibilityLabel("上个月")
                Spacer()
                Button { selected = selected.adding(months: 1) } label: { Image(systemName: "chevron.right").frame(width: 36, height: 28) }
                    .accessibilityLabel("下个月")
            }
            .foregroundStyle(Theme.subtext)
            HStack(spacing: 0) {
                ForEach([1, 2, 3, 4, 5, 6, 0], id: \.self) {
                    Text(LocalDate.weekdayShortNames[$0]).font(.system(size: 11)).foregroundStyle(Theme.subtext).frame(maxWidth: .infinity)
                }
            }
            GeometryReader { geo in
                let rowH = geo.size.height / CGFloat(rows)
                VStack(spacing: 0) {
                    ForEach(0..<rows, id: \.self) { row in
                        HStack(spacing: 0) {
                            ForEach(0..<7, id: \.self) { col in
                                let n = row * 7 + col - lead + 1
                                if n >= 1 && n <= total, let day = LocalDate(year: selected.year, month: selected.month, day: n) {
                                    monthCell(day, index[day] ?? [], height: rowH)
                                } else {
                                    Color.clear.frame(maxWidth: .infinity, maxHeight: .infinity)
                                }
                            }
                        }
                        .frame(height: rowH)
                    }
                }
            }
        }
        .padding(.horizontal, 8)
    }
    private func swatch(_ item: OccurrenceItem) -> Color {
        model.snapshot.list(item.task.id3)?.swatch ?? Theme.subtext
    }
    private func monthCell(_ day: LocalDate, _ items: [OccurrenceItem], height: CGFloat) -> some View {
        let isSel = day == selected
        let isToday = day == model.today
        let limit = IOSCalendarAggregate.titleLimit(cellHeight: height, regular: isRegular)
        let bars = items.count <= limit ? items.count : max(limit - 1, 0)
        let parts = IOSCalendarAggregate.split(items, limit: bars)
        let showLunar = height >= 96
        return Button { selectDay(day) } label: {
            VStack(spacing: 2) {
                HStack(spacing: 3) {
                    Text("\(day.day)")
                        .font(.system(size: 13, weight: isSel || isToday ? .bold : .medium))
                        .foregroundStyle(isSel ? .white : (isToday ? IOSColors.selectedOrange : Theme.text))
                        .frame(width: 22, height: 22)
                        .background(isSel ? IOSColors.selectedOrange : Color.clear, in: Circle())
                    if showLunar {
                        Text(Self.lunarText(day)).font(.system(size: 9)).foregroundStyle(Theme.subtext).lineLimit(1)
                    }
                }
                ForEach(parts.shown) { item in
                    let done = item.status != .pending
                    Text(item.task.taskTitle)
                        .font(.system(size: 9.5)).lineLimit(1)
                        .foregroundStyle(done ? Theme.subtext : Theme.text)
                        .padding(.horizontal, 3)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .frame(height: 13)
                        .background(swatch(item).opacity(done ? 0.10 : 0.28), in: RoundedRectangle(cornerRadius: 3))
                        .opacity(done ? 0.7 : 1)
                }
                if parts.more > 0 {
                    Text(bars == 0 ? "\(parts.more)" : "+\(parts.more)")
                        .font(.system(size: 9.5, weight: .medium)).foregroundStyle(Theme.subtext)
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 1)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
            .background(isSel ? IOSColors.selectedOrange.opacity(0.08) : Color.clear)
            .overlay(alignment: .top) { Rectangle().fill(Color.black.opacity(0.06)).frame(height: 0.5) }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(day.month)月\(day.day)日，\(items.count) 条待办")
    }
    // MARK: 年视图
    private func yearGrid(_ items: [OccurrenceItem], width: CGFloat) -> some View {
        let year = selected.year
        let cols = width >= 600 ? 4 : 3
        let first = LocalDate(year: year, month: 1, day: 1) ?? selected.firstOfMonth
        let last = LocalDate(year: year, month: 12, day: 31) ?? first
        let index = IOSCalendarAggregate.index(items, from: first, to: last)
        return VStack(spacing: 4) {
            HStack {
                Button { selected = selected.adding(months: -12) } label: { Image(systemName: "chevron.left").frame(width: 36, height: 28) }
                    .accessibilityLabel("上一年")
                Spacer()
                Text("\(String(year))年").font(.system(size: 17, weight: .semibold))
                Spacer()
                Button { selected = selected.adding(months: 12) } label: { Image(systemName: "chevron.right").frame(width: 36, height: 28) }
                    .accessibilityLabel("下一年")
            }
            .foregroundStyle(Theme.text)
            .padding(.horizontal, 8)
            GeometryReader { geo in
                let rows = 12 / cols
                let cellH = max(112, geo.size.height / CGFloat(rows))
                ScrollView {
                    VStack(spacing: 0) {
                        ForEach(0..<rows, id: \.self) { r in
                            HStack(alignment: .top, spacing: 8) {
                                ForEach(0..<cols, id: \.self) { c in
                                    miniMonth(year: year, month: r * cols + c + 1, index: index)
                                        .frame(maxWidth: .infinity)
                                }
                            }
                            .frame(height: cellH, alignment: .top)
                        }
                    }
                    .padding(.horizontal, 12)
                    // 给右下角 + 按钮留出空间，12 月那一行可以滚到按钮上方。
                    .padding(.bottom, 88)
                }
            }
        }
    }
    private func miniMonth(year: Int, month: Int, index: [LocalDate: [OccurrenceItem]]) -> some View {
        let first = LocalDate(year: year, month: month, day: 1) ?? selected
        let lead = floorMod(first.weekday - 1, 7)
        let total = LocalDate.daysIn(year: year, month: month)
        let rows = (lead + total + 6) / 7
        return VStack(spacing: 2) {
            Button {
                selected = first
                scale = .month
            } label: {
                Text("\(month)月").font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(month == model.today.month && year == model.today.year ? IOSColors.selectedOrange : Theme.text)
                    .frame(maxWidth: .infinity, alignment: .leading).padding(.leading, 2)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("\(month)月，切换到月视图")
            ForEach(0..<rows, id: \.self) { row in
                HStack(spacing: 0) {
                    ForEach(0..<7, id: \.self) { col in
                        let n = row * 7 + col - lead + 1
                        if n >= 1 && n <= total, let day = LocalDate(year: year, month: month, day: n) {
                            miniDay(day, count: index[day]?.count ?? 0)
                        } else {
                            Color.clear.frame(maxWidth: .infinity, minHeight: 15)
                        }
                    }
                }
            }
        }
    }
    private func miniDay(_ day: LocalDate, count: Int) -> some View {
        let level = IOSCalendarAggregate.heat(count)
        let tint = [0.0, 0.2, 0.42, 0.75][level]
        let isSel = day == selected
        let isToday = day == model.today
        return Button { selectDay(day) } label: {
            Text("\(day.day)")
                .font(.system(size: 9, weight: isToday || isSel ? .bold : .regular))
                .foregroundStyle(level == 3 ? Color.white : (isToday ? IOSColors.selectedOrange : Theme.text))
                .frame(maxWidth: 15, minHeight: 15, maxHeight: 15)
                .background(IOSColors.selectedOrange.opacity(tint), in: Circle())
                .overlay(Circle().stroke(IOSColors.selectedOrange, lineWidth: isSel ? 1.5 : 0))
                .frame(maxWidth: .infinity, minHeight: 15)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(day.month)月\(day.day)日，\(count) 条待办")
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
