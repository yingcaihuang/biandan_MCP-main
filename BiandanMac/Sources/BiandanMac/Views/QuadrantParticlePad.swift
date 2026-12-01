import SwiftUI

// MARK: - 四象限粒子面板
//
// 2×2 色块，排列和四象限页一致；每块飘着自己颜色的光点，选中的那块更亮、更多、微微放大；
// 发光滑块可以拖到别的象限，点一下也能选，Mac 点一下后可以用方向键。
// 用到的地方：Mac CardQuadrantPanel（CardQuickActions.swift）、iPhone IOSQuadrantChooser（IOSRowPickers.swift）。

/// 四象限粒子面板的布局（纯函数，便于测试）。Mac 卡片快捷操作和 iPhone 待办行共用：上排重要、下排不重要，左列紧急、右列不紧急，和四象限页一致。
enum QuadrantPadLayout {
    static let gap: CGFloat = 6

    static func cell(of quadrant: Quadrant) -> (row: Int, column: Int) {
        (quadrant.isImportant ? 0 : 1, quadrant.isUrgent ? 0 : 1)
    }

    static func rect(of quadrant: Quadrant, in size: CGSize, gap: CGFloat = gap) -> CGRect {
        let w = max((size.width - gap) / 2, 0), h = max((size.height - gap) / 2, 0)
        let cell = cell(of: quadrant)
        return CGRect(x: CGFloat(cell.column) * (w + gap), y: CGFloat(cell.row) * (h + gap), width: w, height: h)
    }

    /// 手指所在的象限：按中线分成四块（落在缝里也算最近的那块）。
    static func quadrant(at point: CGPoint, in size: CGSize) -> Quadrant {
        Quadrant(important: point.y < size.height / 2, urgent: point.x < size.width / 2)
    }

    /// 无障碍「调节」时的顺序。
    static let order: [Quadrant] = [.importantUrgent, .importantNotUrgent, .notImportantUrgent, .neither]
}

/// 四象限粒子面板：每个象限是自己颜色的色块，里面飘着同色光点；选中的那块更亮、光点更多、微微放大。
/// 一颗发光的滑块停在选中象限中间，可以拖到别的象限（跨过中线时轻震），松手弹簧吸到那一块中间；点一下也能选。
/// 光点飘动和滑块光晕只在「完整」档、页面正在显示时动（MotionTimeline）。
struct QuadrantParticlePad: View {
    @Binding var selection: Quadrant
    /// 任务当前所在的象限，打 ✓；批量操作时选中的任务各不相同，传 nil。
    let current: Quadrant?
    var height: CGFloat = 170

    /// 拖动中手指的位置；手势结束或被打断时自动复位，滑块弹回到选中象限中间。
    @GestureState private var dragPoint: CGPoint?
    @FocusState private var focused: Bool

    var body: some View {
        let level = MotionSettings.shared.effectiveLevel
        let snap = MotionStyle.snappy.resolved(at: level)?.animation
        let follow: Animation? = level == .off ? nil : .interactiveSpring(response: 0.15, dampingFraction: 0.86)
        GeometryReader { geo in
            let size = geo.size
            let selected = QuadrantPadLayout.rect(of: selection, in: size)
            let target = dragPoint.map { clamp($0, in: size) } ?? CGPoint(x: selected.midX, y: selected.midY)
            MotionTimeline { date, running in
                let t: Double? = running ? date.timeIntervalSinceReferenceDate : nil
                ZStack(alignment: .topLeading) {
                    ForEach(QuadrantPadLayout.order, id: \.self) { quadrant in
                        let rect = QuadrantPadLayout.rect(of: quadrant, in: size)
                        cell(quadrant, selected: quadrant == selection, time: t)
                            .frame(width: rect.width, height: rect.height)
                            .position(x: rect.midX, y: rect.midY)
                    }
                    thumb(color: selection.tint, time: t, pressed: dragPoint != nil)
                        .position(target)
                        .animation(dragPoint == nil ? snap : follow, value: target)
                }
            }
            .frame(width: size.width, height: size.height)
            .contentShape(Rectangle())
            // 手势加在不缩放的外层上，色块放大只改画面。
            .gesture(drag(size: size))
        }
        .frame(height: height)
        .modifier(QuadrantPadKeyboard(focused: $focused) { move(important: $0, urgent: $1) })
        .accessibilityElement()
        .accessibilityLabel("移到象限")
        .accessibilityValue(selection.title)
        .accessibilityAdjustableAction { direction in
            let order = QuadrantPadLayout.order
            let index = order.firstIndex(of: selection) ?? 0
            switch direction {
            case .increment: select(order[min(index + 1, order.count - 1)])
            case .decrement: select(order[max(index - 1, 0)])
            @unknown default: break
            }
        }
    }

    // MARK: 色块

    private func cell(_ quadrant: Quadrant, selected: Bool, time: Double?) -> some View {
        let shape = RoundedRectangle(cornerRadius: 12, style: .continuous)
        return ZStack(alignment: .topLeading) {
            shape.fill(quadrant.fill)
            shape.fill(quadrant.tint.opacity(selected ? 0.16 : 0))
            Canvas { context, size in
                drawMotes(&context, size: size, tint: quadrant.tint, selected: selected,
                          seed: quadrant.rawValue, time: time)
            }
            HStack(spacing: 3) {
                Text(quadrant.title)
                    .font(.system(size: 12, weight: selected ? .bold : .semibold))
                    .foregroundStyle(quadrant.titleColor)
                    .lineLimit(1)
                    .minimumScaleFactor(0.75)
                if quadrant == current {
                    Image(systemName: "checkmark").font(.system(size: 10, weight: .bold))
                        .foregroundStyle(quadrant.tint)
                }
            }
            .padding(.horizontal, 8).padding(.top, 7)
        }
        .clipShape(shape)
        .overlay(shape.stroke(quadrant.tint.opacity(selected ? 1 : 0.45), lineWidth: selected ? 2 : 1))
        .scaleEffect(selected && MotionSettings.shared.cardSpringActive ? 1.03 : 1)
        .motionAnimation(.snappy, value: selected)
        .allowsHitTesting(false)
    }

    private struct Mote {
        let x: Double, speed: Double, phase: Double, size: Double, sway: Double
    }

    private static let motes: [Mote] = (0..<16).map { i in
        func rnd(_ k: Double) -> Double { let v = sin(Double(i) * k) * 43758.5453; return v - floor(v) }
        return Mote(x: rnd(12.9898), speed: 0.08 + 0.16 * rnd(78.233), phase: rnd(39.3468),
                    size: 0.8 + 1.2 * pow(rnd(93.989), 2), sway: rnd(17.135) * .pi * 2)
    }

    /// 选中的象限 16 颗、亮；其余 6 颗、淡。time 为 nil 时静止。
    private func drawMotes(_ context: inout GraphicsContext, size: CGSize, tint: Color, selected: Bool,
                           seed: Int, time: Double?) {
        let w = Double(size.width), h = Double(size.height)
        let shown = selected ? Self.motes.count : 6
        for (index, mote) in Self.motes.prefix(shown).enumerated() {
            // 每个象限错开一点，看起来不是同一套。
            let phase = PixelMath.frac(mote.phase + Double(seed) * 0.27)
            let rise = time.map { PixelMath.frac($0 * mote.speed + phase) } ?? phase
            let x = PixelMath.frac(mote.x + Double(seed) * 0.31) * w + sin((time ?? 0) * 1.1 + mote.sway) * 4
            let y = h * (1.05 - rise * 1.1)
            let fade = sin(min(max(rise, 0), 1) * .pi)
            let twinkle = time.map { 0.65 + 0.35 * sin($0 * (2 + mote.speed * 8) + mote.sway + Double(index)) } ?? 0.85
            let alpha = (selected ? 0.85 : 0.35) * fade * twinkle
            let r = mote.size * (selected ? 1.7 : 1.1)
            context.fill(Path(ellipseIn: CGRect(x: x - r, y: y - r, width: r * 2, height: r * 2)),
                         with: .color(tint.opacity(alpha)))
        }
    }

    // MARK: 滑块

    private func thumb(color: Color, time: Double?, pressed: Bool) -> some View {
        let d: CGFloat = 28
        let breathe = time.map { 0.55 + 0.2 * sin($0 * 2.4) } ?? 0.6
        return ZStack {
            Circle()
                .fill(color.opacity(0.5))
                .frame(width: d * 1.8, height: d * 1.8)
                .blur(radius: d * 0.3)
                .opacity(breathe)
            Circle()
                .fill(Theme.card)
                .frame(width: d, height: d)
                .overlay(Circle().stroke(color, lineWidth: 2.5))
            Circle()
                .fill(color)
                .frame(width: d * 0.36, height: d * 0.36)
        }
        .scaleEffect(pressed && MotionSettings.shared.cardSpringActive ? 1.15 : 1)
        .motionAnimation(.snappy, value: pressed)
        .shadow(color: Color.black.opacity(0.15), radius: 3, y: 1.5)
        .allowsHitTesting(false)
    }

    // MARK: 交互

    private func drag(size: CGSize) -> some Gesture {
        DragGesture(minimumDistance: 0, coordinateSpace: .local)
            .updating($dragPoint) { value, state, _ in state = value.location }
            .onChanged { value in
                focused = true
                let quadrant = QuadrantPadLayout.quadrant(at: value.location, in: size)
                if quadrant != selection {
                    selection = quadrant
                    PlatformActions.hapticTap()
                }
            }
    }

    private func clamp(_ point: CGPoint, in size: CGSize) -> CGPoint {
        CGPoint(x: min(max(point.x, 14), size.width - 14), y: min(max(point.y, 14), size.height - 14))
    }

    /// 方向键：↑↓ 换重要 / 不重要，←→ 换紧急 / 不紧急。
    private func move(important: Bool?, urgent: Bool?) {
        select(Quadrant(important: important ?? selection.isImportant, urgent: urgent ?? selection.isUrgent))
    }

    private func select(_ quadrant: Quadrant) {
        guard quadrant != selection else { return }
        withMotion(.snappy) { selection = quadrant }
        PlatformActions.hapticTap()
    }
}

/// Mac：点一下面板后可以用方向键换象限。iOS 没有键盘焦点，什么也不做。
private struct QuadrantPadKeyboard: ViewModifier {
    var focused: FocusState<Bool>.Binding
    let move: (_ important: Bool?, _ urgent: Bool?) -> Void

    func body(content: Content) -> some View {
        #if os(macOS)
        content
            .focusable()
            .focused(focused)
            .focusEffectDisabled()
            .onKeyPress(.upArrow) { move(true, nil); return .handled }
            .onKeyPress(.downArrow) { move(false, nil); return .handled }
            .onKeyPress(.leftArrow) { move(nil, true); return .handled }
            .onKeyPress(.rightArrow) { move(nil, false); return .handled }
        #else
        content
        #endif
    }
}
