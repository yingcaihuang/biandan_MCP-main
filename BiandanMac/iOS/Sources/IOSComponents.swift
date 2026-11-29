import SwiftUI

/// 页面顶部：菜单圆钮、大标题、AI 彩环、头像。
struct IOSHeaderBar: View {
    @Environment(AppModel.self) private var model
    let title: String
    var onMenu: () -> Void = {}
    var onAI: () -> Void = {}
    var onAvatar: () -> Void = {}
    /// 顶栏整体宽度，用来决定番茄钟倒计时的版式。
    @State private var barWidth: CGFloat = .infinity

    var body: some View {
        HStack(spacing: 12) {
            Button(action: onMenu) {
                Image(systemName: "line.3.horizontal")
                    .font(.system(size: 18, weight: .semibold))
                    .foregroundStyle(Theme.text)
                    .frame(width: 40, height: 40)
                    .iosGlassCapsule()
            }
            .accessibilityLabel("菜单")
            Text(title)
                .font(.system(size: 28, weight: .bold))
                .foregroundStyle(Theme.text)
                .lineLimit(1)
            Spacer(minLength: 0)
            // 去掉菜单、AI、头像三个固定按钮后的可用宽度
            IOSPomodoroChip(availableWidth: barWidth - 120)
            Button(action: onAI) {
                Circle()
                    .strokeBorder(AngularGradient(colors: IOSColors.ring, center: .center), lineWidth: 5)
                    .frame(width: 30, height: 30)
                    .frame(width: 40, height: 40)
            }
            .accessibilityLabel("智能添加")
            Button(action: onAvatar) {
                AccountAvatar(profile: model.profile, size: 36)
            }
            .accessibilityLabel("设置")
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 6)
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { barWidth = $0 }
    }
}

/// 圆角玻璃搜索框。
struct IOSSearchField: View {
    @Binding var text: String
    var placeholder = "搜索待办"

    var body: some View {
        HStack(spacing: 8) {
            Image(systemName: "magnifyingglass").foregroundStyle(Theme.subtext)
            TextField(placeholder, text: $text)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
            if !text.isEmpty {
                Button { text = "" } label: { Image(systemName: "xmark.circle.fill").foregroundStyle(Theme.subtext) }
                    .accessibilityLabel("清除")
            }
        }
        .padding(.horizontal, 14)
        .frame(height: 44)
        .iosGlassCapsule()
        .padding(.horizontal, 16)
    }
}

/// 悬浮的圆形主按钮（外观）。点击用 onTapGesture，方便外层叠加拖动手势而不与 Button 抢事件。
struct IOSFab: View {
    var systemImage = "plus"
    var size: CGFloat = 56
    /// 拖动中：阴影加深。
    var lifted = false
    let action: () -> Void
    var body: some View {
        Image(systemName: systemImage)
            .font(.system(size: size * 0.4, weight: .bold))
            .foregroundStyle(.white)
            .frame(width: size, height: size)
            .background(IOSColors.selectedOrange, in: Circle())
            .shadow(color: IOSColors.selectedOrange.opacity(lifted ? 0.55 : 0.4), radius: lifted ? 14 : 8, y: lifted ? 7 : 3)
            .contentShape(Circle())
            .onTapGesture(perform: action)
            .accessibilityElement()
            .accessibilityLabel(systemImage == "plus" ? "新建待办" : "操作")
            .accessibilityAddTraits(.isButton)
            .accessibilityAction(.default, action)
    }
}
/// 清单里的待办卡片。
struct IOSTodoCard: View {
    let item: OccurrenceItem
    let today: LocalDate
    let color: Color
    var category: (name: String, color: Color)? = nil
    var showsActions = false
    /// 正在为这条待办计时的番茄钟（仅待办状态显示）。
    var focus: PomodoroSession? = nil
    var wideFocus = false
    var onToggle: () -> Void = {}
    @Environment(\.iosToast) private var toast
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private var done: Bool { item.status != .pending }
    /// 本卡片正在显示的锚定提示。
    private var cardToast: String? {
        guard let toast, let message = toast.message, toast.placement == .card(item.id) else { return nil }
        return message
    }
    private var remark: String { item.task.content.remark }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .top, spacing: 12) {
                Button(action: onToggle) {
                    ZStack {
                        Circle().strokeBorder(color, lineWidth: 2)
                        if done { Circle().fill(color).padding(4) }
                    }
                    .frame(width: 24, height: 24)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(done ? "恢复为待办" : "标记完成")
                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 6) {
                        Text(item.task.taskTitle)
                            .font(.system(size: 17, weight: .semibold))
                            .strikethrough(done)
                            .foregroundStyle(done ? Theme.subtext : Theme.text)
                            .lineLimit(2)
                        Spacer(minLength: 0)
                        if let remaining = IOSDateText.remaining(item, today: today) {
                            Text(remaining)
                                .font(.system(size: 12))
                                .foregroundStyle(remaining.hasPrefix("已逾期") ? Theme.overdue : Theme.subtext)
                        }
                    }
                    HStack(spacing: 6) {
                        if item.task.important { icon("exclamationmark.circle.fill", Theme.overdue) }
                        if item.task.collected { icon("pin.fill", IOSColors.selectedOrange) }
                        if item.task.hasTimeReminder { icon("bell.fill", Theme.subtext) }
                        Text(IOSDateText.dateLine(item, today: today))
                            .font(.system(size: 13))
                            .foregroundStyle(Theme.subtext)
                        if let category { IOSCategoryTag(name: category.name, color: category.color) }
                        if let focus, !done { IOSPomodoroRowBadge(session: focus, wide: wideFocus, popIn: cardToast != nil) }
                    }
                    if !remark.isEmpty {
                        Text(remark).font(.system(size: 13)).foregroundStyle(Theme.subtext).lineLimit(2)
                    }
                }
            }
            if item.progress.targetCount > 1 {
                ProgressView(value: item.progress.fraction).tint(color)
            }
            if showsActions {
                IOSRowActionBar(item: item).padding(.top, -6).padding(.bottom, -8)
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .iosGlassCard()
        .overlay {
            if cardToast != nil {
                RoundedRectangle(cornerRadius: 18, style: .continuous)
                    .strokeBorder(IOSColors.selectedOrange, lineWidth: 1.5)
                    .transition(.opacity)
                    .allowsHitTesting(false)
            }
        }
        .overlay(alignment: .bottom) {
            if let cardToast {
                IOSCardToastBubble(message: cardToast)
                    .transition(reduceMotion ? .opacity : .move(edge: .bottom).combined(with: .opacity))
                    .allowsHitTesting(false)
            }
        }
        .animation(.easeOut(duration: 0.25), value: cardToast)
        .onAppear { toast?.cardAppeared(item.id) }
        .onDisappear { toast?.cardDisappeared(item.id) }
        .accessibilityElement(children: .contain)
    }

    private func icon(_ name: String, _ tint: Color) -> some View {
        Image(systemName: name).font(.system(size: 12)).foregroundStyle(tint)
    }
}
