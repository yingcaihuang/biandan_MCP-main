import SwiftUI

// MARK: - 完成率圆环里的液面（P2）
//
// 外圈的渐变圆弧不变，圈内加一层液面：高度 = 完成率，颜色跟着 ProgressPalette 从红走到绿。
// 为了让主窗口空闲时 CPU 接近 0，波浪平时是静止的，只在这几种时候动几秒：
// 完成率刚变化（完成、撤销、新建任务）、鼠标停在圆环上。
// 规划见 docs/macos/motion-plan.md。

/// 圆环某一时刻的数据。label 是统计维度（「今天」「「工作」· 近 7 天」），用来区分「数据变了」和「换了统计范围」。
struct RingSample: Equatable {
    var done: Int
    var total: Int
    var label: String

    var ratio: Double { TodayProgress(done: done, total: total).ratio }
}

/// 完成率变化时液面怎么反应。单独拿出来便于测试。
enum LiquidRingReaction {
    struct Result: Equatable {
        /// 晃动强度（-1…1），正数是液面上涨、负数是下降。
        var slosh: Double
        /// 这次刚好全部完成：圆环往外冒一圈。
        var ripple: Bool
    }

    /// 返回 nil 表示不晃：液面直接跟着完成率平滑升降。
    /// - 切换了统计范围或视图（label 变了）：不晃。
    /// - 只在「完整」档、液面开关打开时晃。
    static func make(from old: RingSample, to new: RingSample, level: MotionLevel, enabled: Bool) -> Result? {
        guard enabled, level == .full, old.label == new.label, new.total > 0 || old.total > 0 else { return nil }
        let delta = new.ratio - old.ratio
        guard abs(delta) > 0.0001 else { return nil }
        let strength = min(1, 0.3 + abs(delta) * 2.5)
        // 只有「完成了一项、正好全部完成」才冒圈；新建任务、撤销、同步带来的总数变化不算。
        let ripple = new.total == old.total && new.done > old.done && new.total > 0 && new.done == new.total
        return Result(slosh: delta > 0 ? strength : -strength, ripple: ripple)
    }
}

// MARK: - 液面形状

/// 正弦波液面。液位、波高、倾斜都能做动画。
struct LiquidWave: Shape {
    /// 0…1
    var level: Double
    /// 波高（pt）
    var amplitude: Double
    /// 倾斜：左右两端的高度差（pt），正数右边低
    var tilt: Double
    /// 波浪相位，由时钟推进；不参与动画
    var phase: Double
    var frequency: Double = 1.2
    /// true 时只画水面那条波浪线，不封口（用来描水面高光）。
    var surfaceOnly = false

    var animatableData: AnimatablePair<Double, AnimatablePair<Double, Double>> {
        get { AnimatablePair(level, AnimatablePair(amplitude, tilt)) }
        set {
            level = newValue.first
            amplitude = newValue.second.first
            tilt = newValue.second.second
        }
    }

    func path(in rect: CGRect) -> Path {
        let lv = min(max(level, 0), 1)
        guard lv > 0.001, rect.width > 0 else { return Path() }
        // 满格时把液面推到顶上外面，波谷不会在顶部露出缝。
        let overflow = lv >= 0.999 ? amplitude + abs(tilt) + 1 : 0
        let surface = Double(rect.maxY) - lv * Double(rect.height) - overflow
        // 快见底时波浪收小，不会露出底部。
        let amp = amplitude * min(1, lv * 8)
        let width = Double(rect.width)

        var path = Path()
        var x = Double(rect.minX)
        var first = true
        while x <= Double(rect.maxX) + 0.5 {
            let rel = (x - Double(rect.minX)) / width
            var y = surface + sin(rel * .pi * 2 * frequency + phase) * amp + (rel - 0.5) * tilt
            y = min(y, Double(rect.maxY))
            let point = CGPoint(x: x, y: y)
            if first { path.move(to: point); first = false } else { path.addLine(to: point) }
            x += 1.5
        }
        if surfaceOnly { return path }
        path.addLine(to: CGPoint(x: rect.maxX, y: rect.maxY))
        path.addLine(to: CGPoint(x: rect.minX, y: rect.maxY))
        path.closeSubpath()
        return path
    }
}

// MARK: - 液面

/// 圆环内圈的液面：后层浅波 + 前层主波，按圆形裁切。
struct LiquidFill: View {
    let ratio: Double
    let color: Color
    /// 波浪是否在动（完整档、刚变化或鼠标停在圆环上时）。
    let waving: Bool
    /// 晃动强度 0…1（弹簧衰减时会短暂为负）。
    let slosh: Double
    /// 晃动方向：1 上涨，-1 下降。
    let direction: Double

    var body: some View {
        GeometryReader { geo in
            let w = Double(geo.size.width)
            MotionTimeline(active: waving) { date, _ in
                // 停下时 date 停在最后一帧，液面停在原处，不会跳。
                let t = date.timeIntervalSinceReferenceDate
                ZStack {
                    LiquidWave(level: ratio,
                               amplitude: w * 0.035 + slosh * w * 0.07,
                               tilt: -slosh * direction * w * 0.18,
                               phase: t * 1.6 + 1.2)
                        .fill(color.opacity(0.20))
                    LiquidWave(level: ratio,
                               amplitude: w * 0.03 + slosh * w * 0.09,
                               tilt: slosh * direction * w * 0.22,
                               phase: -t * 2.1)
                        .fill(LinearGradient(colors: [color.opacity(0.40), color.opacity(0.26)],
                                             startPoint: .top, endPoint: .bottom))
                }
            }
        }
        .clipShape(Circle())
        .allowsHitTesting(false)
    }
}

/// 全部完成时，圆环往外冒的一圈光环。播放一次后停在透明状态。
struct RingRipple: View {
    let color: Color
    let lineWidth: CGFloat
    @State private var spread = false

    var body: some View {
        Circle()
            .stroke(color, lineWidth: lineWidth * 0.6)
            .scaleEffect(spread ? 1.35 : 1)
            .opacity(spread ? 0 : 0.75)
            .allowsHitTesting(false)
            .onAppear {
                withMotion(.easeOut(0.7)) { spread = true }
            }
    }
}
