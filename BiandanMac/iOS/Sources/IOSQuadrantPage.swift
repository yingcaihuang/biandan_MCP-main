import SwiftUI
/// iPhone「四象限」页：2×2 彩色面板，范围菜单（近1天/近3天/近7天/全部）。
struct IOSQuadrantPage: View {
    @Environment(AppModel.self) private var model
    @Environment(\.iosLayoutMode) private var layoutMode
    var onMenu: () -> Void = {}
    var onAI: () -> Void = {}
    var onAvatar: () -> Void = {}
    var showsHeader = true
    /// 宽屏下字号与内边距放大。
    private var k: CGFloat { layoutMode.isPad ? 1.3 : 1 }
    @State private var targeted: Quadrant?
    @State private var moveCount = 0
    var body: some View {
        @Bindable var model = model
        let groups = model.quadrantItems()
        let today = model.today
        IOSPhoneStack {
            VStack(spacing: 10) {
                if showsHeader { IOSHeaderBar(title: "四象限", onMenu: onMenu, onAI: onAI, onAvatar: onAvatar) }
                IOSTimelineSlot(page: .quadrant, item: .all)
                HStack {
                    let lunar = LunarCalendar.headerText(for: today)
                    Text(String(format: "%d/%02d/%02d", today.year, today.month, today.day) + (lunar.isEmpty ? "" : " \(lunar)"))
                        .font(.system(size: 14, weight: .semibold)).foregroundStyle(Theme.text)
                    Spacer()
                    Menu {
                        Picker("范围", selection: $model.quadrantRange) {
                            ForEach(QuadrantRange.allCases) { Text($0.title).tag($0) }
                        }
                    } label: {
                        HStack(spacing: 4) {
                            Text(model.quadrantRange.title)
                            Image(systemName: "chevron.down").font(.system(size: 10, weight: .bold))
                        }
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(Theme.text)
                        .padding(.horizontal, 12).frame(height: 34)
                        .iosGlassCapsule()
                    }
                    .accessibilityLabel("时间范围")
                }
                .padding(.horizontal, 20)
                VStack(spacing: 10) {
                    HStack(spacing: 10) {
                        panel(.importantUrgent, groups)
                        panel(.importantNotUrgent, groups)
                    }
                    HStack(spacing: 10) {
                        panel(.notImportantUrgent, groups)
                        panel(.neither, groups)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.bottom, 8)
            }
            .iosBackground()
            .overlay(alignment: .bottomTrailing) {
                if !layoutMode.isPad {
                    IOSFab { model.newTaskPreset = NewTaskPreset(important: false, urgent: false, date: today) }
                        .padding(.trailing, 20)
                        .padding(.bottom, 16)
                }
            }
            .iosHidesPhoneNavBar()
            .sensoryFeedback(.impact, trigger: targeted) { _, new in new != nil }
            .sensoryFeedback(.success, trigger: moveCount)
            #if DEBUG
            .task {
                // 仅 Debug：BIANDAN_IOS_SHEET=quadrant-drop-hover 时高亮一个象限（截图用）。
                if IOSLaunchSheet.current == "quadrant-drop-hover" { targeted = .importantNotUrgent }
            }
            #endif
        }
    }

    private func drop(_ payloads: [String], onto quadrant: Quadrant) -> Bool {
        for payload in payloads {
            if let id = IOSQuadrantDrop.resolve(payload: payload, target: quadrant, snapshot: model.snapshot) {
                moveCount += 1
                Task { await model.moveToQuadrant(occurrenceID: id, quadrant) }
                return true
            }
        }
        return false
    }
    private func panel(_ quadrant: Quadrant, _ groups: [Quadrant: [OccurrenceItem]]) -> some View {
        let items = groups[quadrant] ?? []
        let isTarget = targeted == quadrant
        return VStack(spacing: 6) {
            HStack(spacing: 6) {
                Text(quadrant.title).font(.system(size: 14 * k, weight: .heavy)).foregroundStyle(quadrant.titleColor)
                if !items.isEmpty {
                    Text("\(items.count)").font(.system(size: 11 * k, weight: .semibold)).foregroundStyle(quadrant.titleColor.opacity(0.8))
                }
                Spacer(minLength: 0)
                Button {
                    model.newTaskPreset = NewTaskPreset(important: quadrant.isImportant, urgent: quadrant.isUrgent, date: model.today)
                } label: {
                    Image(systemName: "plus").font(.system(size: 12 * k, weight: .bold)).foregroundStyle(quadrant.tint)
                        .frame(width: 24 * k, height: 24 * k)
                }
                .accessibilityLabel("在「\(quadrant.title)」新建")
            }
            .padding(.top, 8 * k).padding(.horizontal, 10 * k)
            if items.isEmpty {
                Spacer()
                Text("暂无待办").font(.system(size: 12 * k)).foregroundStyle(quadrant.titleColor.opacity(0.45))
                Spacer()
            } else {
                ScrollView {
                    LazyVStack(spacing: 6 * k) {
                        ForEach(items) { item in
                            row(item, quadrant).iosQuickActions(item, mode: .longPressOnly).iosOpensDetail(item)
                                .draggable(IOSQuadrantDragItem(text: IOSQuadrantDrop.payload(for: item))) { row(item, quadrant).frame(width: 180) }
                        }
                    }
                    .padding(.horizontal, 8 * k).padding(.bottom, 8 * k)
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(quadrant.fill))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(quadrant.tint.opacity(isTarget ? 0.18 : 0)))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(quadrant.tint, lineWidth: isTarget ? 3.5 : 1.5))
        .scaleEffect(isTarget ? 1.01 : 1)
        .animation(.snappy(duration: 0.15), value: isTarget)
        .contentShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        .hoverEffect(.highlight, isEnabled: layoutMode.isPad)
        .dropDestination(for: IOSQuadrantDragItem.self) { items, _ in
            drop(items.map(\.text), onto: quadrant)
        } isTargeted: { inside in
            if inside { targeted = quadrant } else if targeted == quadrant { targeted = nil }
        }
    }
    private func row(_ item: OccurrenceItem, _ quadrant: Quadrant) -> some View {
        let done = item.status != .pending
        let category = model.snapshot.list(item.task.id3).map { (name: $0.displayName, color: $0.swatch) }
        return HStack(spacing: 6) {
            Button { Task { await model.toggleCompletion(item) } } label: {
                ZStack {
                    Circle().strokeBorder(quadrant.tint, lineWidth: 1.5)
                    if done { Circle().fill(quadrant.tint).padding(3) }
                }
                .frame(width: 18 * k, height: 18 * k)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(done ? "恢复为待办" : "标记完成")
            if let category { Circle().fill(category.color).frame(width: 7 * k, height: 7 * k) }
            Text(item.task.taskTitle).font(.system(size: 13 * k)).strikethrough(done)
                .foregroundStyle(done ? Theme.subtext : Theme.text).lineLimit(2)
            Spacer(minLength: 0)
            if !done, let session = model.pomodoro, IOSPomodoroState(session: session, now: Date()).isLinked(to: item) {
                IOSPomodoroRowBadge(session: session, wide: layoutMode.isPad, size: 16 * k)
            }
            if item.task.collected { Image(systemName: "pin.fill").font(.system(size: 10 * k)).foregroundStyle(IOSColors.selectedOrange) }
            if item.task.hasTimeReminder { Image(systemName: "bell.fill").font(.system(size: 10 * k)).foregroundStyle(Theme.subtext) }
            IOSRowMoreButton(size: 24 * k)
        }
        .padding(8 * k)
        .background(Color.white.opacity(0.75), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        .accessibilityElement(children: .contain)
        .accessibilityLabel(category.map { "\(item.task.taskTitle)，分类\($0.name)" } ?? item.task.taskTitle)
    }
}
