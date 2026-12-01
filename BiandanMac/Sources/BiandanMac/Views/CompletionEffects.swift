import SwiftUI

// MARK: - 完成任务时的反馈（P1）
//
// 只有「点完成圆圈」会触发：批量完成、右键菜单、键盘、⌘Z 撤销、同步、离线补发都直接改状态，不播放。
// 规划见 docs/macos/motion-plan.md 第 3.4 节。

/// 点完成圆圈时播放哪种反馈。
enum CompletionFeedback: Equatable {
    /// 不播放：直接完成（庆祝效果关掉、档位为「关闭」、或者这次是撤销完成 / 恢复）。
    case none
    /// 「精简」档：对勾立即出现，停 0.15 秒再完成，卡片淡出。
    case quick
    /// 「完整」档：对勾弹簧画出 + 一圈小光点 + 轻震，停 0.38 秒再完成，卡片往右滑出。
    case full

    static func mode(level: MotionLevel, celebrate: Bool, status: OccurrenceStatus) -> CompletionFeedback {
        guard celebrate, status == .pending else { return .none }
        switch level {
        case .full: return .full
        case .reduced: return .quick
        case .off: return .none
        }
    }

    /// 画完对勾后等多久再真正完成。
    var delay: Duration {
        switch self {
        case .none: return .zero
        case .quick: return .milliseconds(150)
        case .full: return .milliseconds(380)
        }
    }
}

// MARK: - 对勾

/// 完成圆圈里的对勾，可以用 trim 画出来。
struct CheckmarkShape: Shape {
    func path(in rect: CGRect) -> Path {
        var path = Path()
        path.move(to: CGPoint(x: rect.minX + rect.width * 0.14, y: rect.minY + rect.height * 0.54))
        path.addLine(to: CGPoint(x: rect.minX + rect.width * 0.40, y: rect.minY + rect.height * 0.78))
        path.addLine(to: CGPoint(x: rect.minX + rect.width * 0.86, y: rect.minY + rect.height * 0.24))
        return path
    }
}

// MARK: - 小光点

/// 完成时从圆圈往外冒的一圈小光点和一道光环。只在「完整」档出现，播放一次后停在透明状态。
struct CompletionBurst: View {
    let colors: [Color]
    var size: CGFloat = 16
    @State private var spread = false

    var body: some View {
        ZStack {
            Circle()
                .stroke(colors.first ?? Theme.done, lineWidth: 1.5)
                .scaleEffect(spread ? 2.0 : 1)
                .opacity(spread ? 0 : 0.7)
            ForEach(0..<8, id: \.self) { index in
                Capsule()
                    .fill(colors.isEmpty ? Theme.done : colors[index % colors.count])
                    .frame(width: 2.2, height: spread ? 2.5 : 5)
                    .offset(y: -(spread ? size * 1.15 : size * 0.6))
                    .rotationEffect(.degrees(Double(index) * 45 + 22.5))
                    .opacity(spread ? 0 : 1)
            }
        }
        .frame(width: size, height: size)
        .allowsHitTesting(false)
        .onAppear {
            withMotion(.easeOut(0.45)) { spread = true }
        }
    }
}

// MARK: - 按下回弹

/// 完成圆圈的按钮样式：按下时圆圈缩小，松开弹回（「卡片弹簧手感」打开、「完整」档时）。
/// 点击区域固定为原来的大小，不跟着缩小：否则按在圆圈边缘、圆圈缩小后松手会落在外面，点击不生效。
struct CirclePressStyle: ButtonStyle {
    var active: Bool

    func makeBody(configuration: Configuration) -> some View {
        ZStack {
            configuration.label
                .scaleEffect(active && configuration.isPressed ? 0.78 : 1)
        }
        .contentShape(Rectangle())
        .motionAnimation(.snappy, value: configuration.isPressed)
    }
}

// MARK: - 卡片底板

/// 底板缩放（纯函数，便于测试）：平时取悬停抬起（1.02）和选中浮起（1.01）里大的那个；
/// 「弹一下」在这个基础上再放大 popExtra（设置里的「弹起幅度」）。
/// 以前弹一下固定 1.03，点击时鼠标就在卡片上、卡片已经抬到 1.02，只差 1%，几乎看不出来。
enum CardPlateScale {
    static func value(lifted: Bool, raised: Bool, popping: Bool, popExtra: CGFloat = 0.06) -> CGFloat {
        let base = max(lifted ? 1.02 : 1, raised ? 1.01 : 1)
        return popping ? base + popExtra : base
    }
}

/// 卡片跟着鼠标倾斜的角度（度）。
struct CardTiltAngles: Equatable {
    /// 绕横轴：鼠标在上半部分时上沿往后倒。
    var x: Double
    /// 绕竖轴：鼠标在右半部分时右边往后倒。
    var y: Double

    static let zero = CardTiltAngles(x: 0, y: 0)
}

/// 卡片倾斜（纯函数，便于测试）。
enum CardTilt {
    /// 最多倾斜 4°：卡片又宽又矮，太大会让文字跟着晃。
    static let maxDegrees = 4.0

    /// point 是鼠标在卡片上的单位坐标（0…1）；nil（鼠标不在卡片上）时不倾斜。
    static func angles(_ point: UnitPoint?, maxDegrees: Double = maxDegrees) -> CardTiltAngles {
        guard let point else { return .zero }
        let dx = min(max(Double(point.x), 0), 1) - 0.5
        let dy = min(max(Double(point.y), 0), 1) - 0.5
        return CardTiltAngles(x: -dy * 2 * maxDegrees, y: dx * 2 * maxDegrees)
    }
}

/// 卡片被单选时要不要「弹一下」（G1）。
enum CardSelectionPulse {
    /// 两次单选间隔不到这么久（用方向键快速往下翻）就不弹，只切换玻璃，免得整列一直抖。
    static let minimumInterval: TimeInterval = 0.15

    /// 上一次有卡片变成单选的时间。所有卡片共用一个。
    @MainActor static var lastSelection: Date?

    /// - sinceLast: 距上一次有卡片被单选过了多久；nil 表示这是第一次。
    static func shouldPop(becameSelected: Bool, sinceLast: TimeInterval?, springActive: Bool) -> Bool {
        guard becameSelected, springActive else { return false }
        guard let sinceLast else { return true }
        return sinceLast >= minimumInterval
    }
}

/// 任务卡片的底板（填充 + 选中描边 + 阴影）。
/// 悬停抬起、选中浮起和「弹一下」都只放大底板、改阴影，卡片里的文字、按钮和点击区域都不动。
/// 单选时（frostedTint 不为 nil）底板换成分类色的毛玻璃（FrostedSurface）；⌘ 多选仍是浅黄底，一眼分得清。
struct CardPlate: View {
    let fill: Color
    let border: Color
    var borderWidth: CGFloat = 2
    var lifted = false
    /// 单选时的毛玻璃垫底色（分类色）；nil 时用普通填充。
    var frostedTint: Color? = nil
    /// 选中后停在微微浮起的状态。
    var raised = false
    /// 刚被选中的那一下。
    var popping = false
    /// 弹一下时在当前大小上再放大多少（设置里的「弹起幅度」）。
    var popExtra: CGFloat = 0.06
    /// 跟着鼠标走的高光；nil 时不画。
    var highlight: UnitPoint? = nil
    var highlightTint: Color = Theme.accent

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: 9, style: .continuous)
        let frosted = frostedTint != nil
        let up = lifted || raised || popping
        ZStack {
            if let frostedTint {
                FrostedSurface(shape: shape, tint: frostedTint, intensity: .selected, highlight: highlight)
            } else {
                shape.fill(fill)
                if let highlight {
                    // 米色卡片上白光看不出来，用分类色的淡光。
                    shape.fill(RadialGradient(colors: [highlightTint.opacity(0.13), .clear], center: highlight,
                                              startRadius: 0, endRadius: 150))
                }
            }
            shape.stroke(border, lineWidth: borderWidth)
        }
        .shadow(color: frosted ? (frostedTint ?? .black).opacity(up ? 0.30 : 0.22) : .black.opacity(up ? 0.12 : 0.05),
                radius: frosted ? (up ? 9 : 6) : (up ? 7 : 1),
                y: frosted ? 3 : (up ? 4 : 1))
        .scaleEffect(CardPlateScale.value(lifted: lifted, raised: raised, popping: popping, popExtra: popExtra))
    }
}
