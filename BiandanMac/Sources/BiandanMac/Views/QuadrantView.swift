import SwiftUI

/// 四象限视图，配色与截图一致。P3 只读，P4 起支持拖动改写 isImportant / isUrgency。
struct QuadrantView: View {
    @Environment(AppModel.self) private var model
    /// 点象限空白处选中的象限（没有选中任务时高亮它）。
    @State private var focused: Quadrant?

    /// 要高亮的象限：有选中任务时是它们所在的象限，否则是点过的那个象限。
    private func highlighted(_ groups: [Quadrant: [OccurrenceItem]]) -> Set<Quadrant> {
        var ids = model.multiSelection
        if let id = model.selectedOccurrenceID { ids.insert(id) }
        let lit = Quadrant.allCases.filter { quadrant in
            (groups[quadrant] ?? []).contains { ids.contains($0.id) }
        }
        if !lit.isEmpty { return Set(lit) }
        return focused.map { [$0] } ?? []
    }

    private func cell(_ quadrant: Quadrant, _ groups: [Quadrant: [OccurrenceItem]], _ lit: Set<Quadrant>) -> some View {
        QuadrantCell(quadrant: quadrant, items: groups[quadrant] ?? [], highlighted: lit.contains(quadrant)) {
            focused = quadrant
            model.multiSelection = []
            model.selectedOccurrenceID = nil
        }
    }

    var body: some View {
        let groups = model.quadrantItems()
        let lit = highlighted(groups)
        let hidden = model.quadrantHiddenCount
        VStack(spacing: 12) {
            if hidden > 0 {
                HStack(spacing: 8) {
                    Image(systemName: "line.3.horizontal.decrease.circle")
                    Text(verbatim: "\(model.quadrantRange.title)范围外还有 \(hidden) 条待办")
                    Button("显示全部") { model.quadrantRange = .all }
                        .linkButtonStyle()
                    Spacer()
                }
                .font(.system(size: 12))
                .foregroundStyle(Theme.subtext)
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(RoundedRectangle(cornerRadius: 8).fill(Theme.card))
                .overlay(RoundedRectangle(cornerRadius: 8).stroke(Theme.line))
            }
            HStack(spacing: 12) {
                cell(.importantUrgent, groups, lit)
                cell(.importantNotUrgent, groups, lit)
            }
            HStack(spacing: 12) {
                cell(.notImportantUrgent, groups, lit)
                cell(.neither, groups, lit)
            }
        }
        .padding(.horizontal, 22)
        .padding(.bottom, 20)
    }
}

// MARK: - 象限的毛玻璃和单击效果（G2）

/// 单击象限空白处的反馈。
enum QuadrantTapFeedback: Equatable {
    /// 「完整」档且「卡片弹簧手感」打开：按下压一下、弹回，从点击位置扩散一圈涟漪。
    case ripple
    /// 「精简」档：象限闪一下淡色（0.2 秒内）。
    case flash
    case none

    /// - enabled: 「四象限毛玻璃」开关；关掉后单击没有涟漪 / 闪色（按住压下去另外跟「弹簧效果」走）。
    static func mode(level: MotionLevel, springActive: Bool, enabled: Bool) -> QuadrantTapFeedback {
        guard enabled else { return .none }
        if springActive { return .ripple }
        return level == .off ? .none : .flash
    }
}

/// 象限效果的规则（纯函数，便于测试）。
enum QuadrantCellEffects {
    /// 毛玻璃浓度：选中这个象限、或拖着卡片停在上面时浓；只是鼠标移进来时淡；都不是时不画玻璃。
    static func glassIntensity(hovering: Bool, highlighted: Bool, targeted: Bool) -> FrostedIntensity? {
        if highlighted || targeted { return .selected }
        return hovering ? .hover : nil
    }

    /// 底板缩放：拖着卡片停在上面时放大 1.015（P1），按住空白处时缩 depth（设置里的「弹起幅度」），平时 1。
    static func backdropScale(dropBump: Bool, pressed: Bool, depth: CGFloat = 0.03) -> CGFloat {
        if dropBump { return 1.015 }
        return pressed ? 1 - depth : 1
    }

    /// 按下的位置是不是空白处：不在任何一张卡片上。卡片被滚动区域裁掉的部分不算
    /// （滚到顶上被遮住一半的卡片，露在标题那一带的部分其实看不见）。
    static func isBlank(_ point: CGPoint, cards: [CGRect], visible: CGRect?) -> Bool {
        for frame in cards {
            let shown = visible.map { frame.intersection($0) } ?? frame
            if !shown.isNull && shown.contains(point) { return false }
        }
        return true
    }

    /// 涟漪要扩散到多大：从点击位置到最远的那个角，保证盖满整个象限。
    static func rippleRadius(origin: CGPoint, size: CGSize) -> CGFloat {
        let dx = max(origin.x, size.width - origin.x)
        let dy = max(origin.y, size.height - origin.y)
        return (dx * dx + dy * dy).squareRoot()
    }
}

/// 一次单击的涟漪。
struct QuadrantRipple: Equatable {
    let id: Int
    /// 点击位置（单位坐标）。
    let origin: UnitPoint
}

/// 从点击位置扩散开的一圈象限色涟漪，播放一次（0.55 秒）后停在透明状态。
private struct QuadrantRippleView: View {
    let ripple: QuadrantRipple
    let tint: Color
    @State private var spread = false

    var body: some View {
        GeometryReader { geo in
            let size = geo.size
            let origin = CGPoint(x: ripple.origin.x * size.width, y: ripple.origin.y * size.height)
            let radius = QuadrantCellEffects.rippleRadius(origin: origin, size: size)
            ZStack {
                Circle().fill(tint.opacity(0.14))
                Circle().stroke(tint.opacity(0.7), lineWidth: 2)
            }
            .frame(width: radius * 2, height: radius * 2)
            .scaleEffect(spread ? 1 : 0.04)
            .opacity(spread ? 0 : 1)
            .position(origin)
        }
        .allowsHitTesting(false)
        .onAppear {
            withMotion(.easeOut(0.55)) { spread = true }
        }
    }
}

/// 象限里每张卡片的位置（象限自己的坐标），只用来判断按下的是不是空白处。
/// 放在普通的类里而不是 @State 字典：滚动时卡片位置每帧都在变，写进这里不会让象限重绘。
private final class QuadrantCardFrames {
    var frames: [String: CGRect] = [:]
    /// 滚动区域露出来的范围。
    var visible: CGRect?
}

struct QuadrantCell: View {
    @Environment(AppModel.self) private var model
    let quadrant: Quadrant
    let items: [OccurrenceItem]
    /// 选中的任务在这个象限里，或点选了这个象限。
    var highlighted = false
    var onFocus: () -> Void = {}
    @State private var isTargeted = false
    @State private var hovering = false
    /// 跟手高光的位置（单位坐标）；鼠标不在象限上时为 nil。
    @State private var hoverPoint: UnitPoint?
    @State private var cellSize: CGSize = .zero
    /// 在空白处按住：象限压下去，松开弹回。用 @GestureState，手势结束或被打断时自动复位。
    @GestureState private var holding = false
    @State private var cardFrames = QuadrantCardFrames()
    @State private var ripple: QuadrantRipple?
    @State private var rippleCount = 0
    /// 「精简」档的单击：闪一下淡色。
    @State private var flash = false

    private var borderWidth: CGFloat {
        if isTargeted { return 4 }
        if highlighted { return 3 }
        return hovering ? 2.5 : 2
    }

    private var glow: Color {
        if isTargeted { return quadrant.tint.opacity(0.5) }
        return highlighted ? quadrant.tint.opacity(0.38) : Color.clear
    }

    /// 拖着卡片停在这个象限上时，象限底板微微放大（「卡片弹簧手感」打开、「完整」档时），松手后弹回。
    private var dropBump: Bool { isTargeted && MotionSettings.shared.cardSpringActive }

    var body: some View {
        let motion = MotionSettings.shared
        let shape = RoundedRectangle(cornerRadius: 14, style: .continuous)
        let glass = motion.frostedQuadrants
            ? QuadrantCellEffects.glassIntensity(hovering: hovering, highlighted: highlighted, targeted: isTargeted)
            : nil
        // 按下去 / 弹回跟「弹簧效果」走；涟漪、闪色跟「四象限毛玻璃」走（见 tapBlank）。
        let press = holding && motion.cardSpringActive
        let scale = QuadrantCellEffects.backdropScale(dropBump: dropBump, pressed: press,
                                                      depth: motion.popAmount.quadrantDepth)
        VStack(spacing: 6) {
            HStack(spacing: 6) {
                Text(quadrant.title)
                    .font(.system(size: 15, weight: .heavy))
                    .foregroundStyle(quadrant.titleColor)
                if !items.isEmpty {
                    Text("\(items.count)")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(quadrant.titleColor.opacity(0.8))
                }
                if highlighted {
                    CurrentQuadrantTag(tint: quadrant.tint)
                        .motionTransition(.opacity.combined(with: .scale(scale: 0.8)))
                }
            }
            .padding(.top, 10)

            if items.isEmpty {
                Spacer()
                Text("暂无待办")
                    .font(.system(size: 12))
                    .foregroundStyle(quadrant.titleColor.opacity(0.45))
                Spacer()
            } else {
                ScrollViewReader { proxy in
                    ScrollView {
                        LazyVStack(spacing: 7) {
                            ForEach(items) { item in
                                OccurrenceCard(item: item)
                                    .motionTransition(.cardRemoval)
                                    // 记下卡片位置：按在卡片上时象限不压下去。
                                    .onGeometryChange(for: CGRect.self) { $0.frame(in: .named(spaceName)) } action: {
                                        cardFrames.frames[item.id] = $0
                                    }
                                    .onDisappear { cardFrames.frames[item.id] = nil }
                            }
                        }
                        .padding(.horizontal, 10)
                        .padding(.bottom, 10)
                    }
                    .onGeometryChange(for: CGRect.self) { $0.frame(in: .named(spaceName)) } action: {
                        cardFrames.visible = $0
                    }
                    // 键盘移动或从冲突浮层跳转时，滚动到这一项。
                    .onChange(of: model.keyboardScrollTarget) { _, target in
                        guard let target, items.contains(where: { $0.id == target }) else { return }
                        withMotion(.scroll(0.15)) { proxy.scrollTo(target, anchor: .center) }
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .coordinateSpace(.named(spaceName))
        // 卡片完成离开、拖进拖出时，其余卡片用弹簧补位。
        .motionRows(items.map(\.id))
        // 底板：象限底色 → 毛玻璃（鼠标移进来淡、选中浓，柔光只在鼠标在上面时漂动，平时静止不耗电）
        // → 单击的压暗 / 闪色 / 涟漪。缩放只加在底板和描边上，里面的卡片、点击区域都不动。
        .background {
            ZStack {
                shape.fill(quadrant.fill)
                    .shadow(color: glow, radius: 10)
                if let glass {
                    FrostedSurface(shape: shape, tint: quadrant.tint, intensity: glass, drifting: hovering,
                                   highlight: hovering ? hoverPoint : nil)
                        .motionTransition(.opacity)
                }
                shape.fill(Color.black.opacity(press ? 0.05 : 0))
                shape.fill(quadrant.tint.opacity(flash ? 0.12 : 0))
                if let ripple {
                    QuadrantRippleView(ripple: ripple, tint: quadrant.tint)
                        .id(ripple.id)
                        .clipShape(shape)
                }
            }
            .scaleEffect(scale)
            .allowsHitTesting(false)
        }
        .overlay(shape.stroke(quadrant.tint, lineWidth: borderWidth)
            .scaleEffect(scale)
            .allowsHitTesting(false))
        .motionAnimation(motion.glassSpring, value: isTargeted)
        .motionAnimation(.easeOut(0.18), value: highlighted)
        .motionAnimation(.easeOut(0.12), value: hovering)
        .motionAnimation(.easeOut(0.2), value: glass)
        .motionAnimation(.easeOut(0.2), value: flash)
        // 压下去要快，松开用「灵动」弹簧弹回。
        .motionAnimation(press ? .easeOut(0.08) : motion.glassSpring, value: press)
        .contentShape(shape)
        .onGeometryChange(for: CGSize.self) { $0.size } action: { cellSize = $0 }
        .onContinuousHover { phase in hover(phase) }
        // 点空白处选中这个象限，并播放涟漪；点卡片时卡片自己处理，不会触发这里。
        .onTapGesture { location in tapBlank(at: location) }
        // 按住空白处时压下去。用 simultaneousGesture：只在旁边「看着」，不接管按下，
        // 所以卡片的点击、拖动（.draggable）、拖入（dropDestination）、滚动都照常；按在卡片上时自己判断后忽略。
        .simultaneousGesture(holdGesture(enabled: motion.cardSpringActive))
        // 拖入卡片：改写该任务的重要 / 紧急。
        .dropDestination(for: String.self) { identifiers, _ in
            guard !identifiers.isEmpty else { return false }
            let target = quadrant
            Task { await model.dropOnQuadrant(identifiers, target) }
            return true
        } isTargeted: { targeted in
            isTargeted = targeted
        }
        .themedContextMenu { close in
            ThemedMenuPanel(title: quadrant.title, subtitle: "\(items.count) 条待办", tint: quadrant.tint) {
                ThemedMenuGroup {
                    ThemedMenuRow(icon: "plus", title: "在这里新建任务", detail: "自动设为「\(quadrant.title)」",
                                  tint: quadrant.tint, shortcut: "⌘N") {
                        close()
                        afterMenuCloses {
                            model.newTaskPreset = NewTaskPreset(important: quadrant.isImportant, urgent: quadrant.isUrgent,
                                                                date: model.today)
                        }
                    }
                }
            }
            .environment(model)
        }
    }

    /// 鼠标在象限上移动：记下跟手高光的位置。移动很小时不更新，减少重绘。
    private func hover(_ phase: HoverPhase) {
        switch phase {
        case .active(let location):
            if !hovering { hovering = true }
            guard MotionSettings.shared.frostedQuadrants else { return }
            let point = FrostedSurfaceRules.highlightPoint(location: location, size: cellSize)
            if let old = hoverPoint, abs(old.x - point.x) + abs(old.y - point.y) < 0.02 { return }
            hoverPoint = point
        case .ended:
            hovering = false
            hoverPoint = nil
        }
    }

    private var spaceName: String { "quadrant-cell-\(quadrant.rawValue)" }

    /// 按住空白处：象限压下去，松开（或拖出去 8pt 以上）弹回。按在卡片上不压。
    /// - enabled: 「完整」档 +「弹簧效果」打开时才压。
    private func holdGesture(enabled: Bool) -> some Gesture {
        let frames = cardFrames
        return DragGesture(minimumDistance: 0, coordinateSpace: .named(spaceName))
            .updating($holding) { value, state, _ in
                guard enabled else { return }
                let blank = QuadrantCellEffects.isBlank(value.startLocation, cards: Array(frames.frames.values),
                                                        visible: frames.visible)
                let moved = hypot(value.translation.width, value.translation.height)
                state = blank && moved < 8
            }
    }

    /// 单击空白处：选中这个象限，再按档位播放反馈。
    private func tapBlank(at location: CGPoint) {
        onFocus()
        let motion = MotionSettings.shared
        switch QuadrantTapFeedback.mode(level: motion.effectiveLevel, springActive: motion.cardSpringActive,
                                        enabled: motion.frostedQuadrants) {
        case .ripple:
            rippleCount += 1
            let id = rippleCount
            // 压下 / 弹回由 holdGesture 负责（按多久压多久），这里只放涟漪。
            ripple = QuadrantRipple(id: id, origin: FrostedSurfaceRules.highlightPoint(location: location, size: cellSize))
            Task { @MainActor in
                try? await Task.sleep(for: .milliseconds(700))
                if ripple?.id == id { ripple = nil }
            }
        case .flash:
            withMotion(.easeOut(0.08)) { flash = true }
            Task { @MainActor in
                try? await Task.sleep(for: .milliseconds(100))
                withMotion(.easeOut(0.12)) { flash = false }
            }
        case .none:
            break
        }
    }
}

/// 象限标题旁的「当前象限」标签。
private struct CurrentQuadrantTag: View {
    let tint: Color

    var body: some View {
        HStack(spacing: 3) {
            Circle().fill(tint).frame(width: 6, height: 6)
            Text("当前象限").font(.system(size: 10.5, weight: .bold))
        }
        .foregroundStyle(tint)
        .padding(.horizontal, 7)
        .frame(height: 18)
        .floatingSurface(Capsule(), fill: tint.opacity(0.14), border: tint.opacity(0.5), shadowRadius: 0,
                         glassTint: tint.opacity(0.22), glassBorder: true)
    }
}
