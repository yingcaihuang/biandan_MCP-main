import SwiftUI

// MARK: - 番茄钟倒计时的另外两种样式（液体 / 星点）
//
// 用在 PomodoroDial 里，所以工具栏倒计时、卡片和列表上的番茄钟标记、番茄钟面板 / 番茄钟页的大圆环都会跟着变。
// 样式在「设置 → 动画 →（番茄钟）倒计时样式」里选，默认「液体」。
// 水位、星点亮几颗是数据，任何档位都显示；只有大圆环的波浪、星点闪烁是动画，
// 只在「完整」档、页面正在显示、没有暂停时才动（MotionTimeline 负责）。小圆环一律静止，列表里再多也不耗电。

enum PomodoroDialStyle: String, CaseIterable, Identifiable {
    case classic, liquid, stars

    var id: String { rawValue }

    var title: String {
        switch self {
        case .classic: return "经典"
        case .liquid: return "液体"
        case .stars: return "星点"
        }
    }

    /// 至少这么大才算「大圆环」：有波浪、闪烁、晃动；更小的（工具栏、列表、卡片上的标记）静止显示。
    static let bigSize: CGFloat = 60
}

// MARK: - 液体

/// 圆圈里的水随剩余时间慢慢流走。每过 1/4（颜色从绿 → 蓝 → 黄 → 红变化时），大圆环里的水晃一下。
struct PomodoroLiquidDial: View {
    let fraction: Double
    let color: Color
    let size: CGFloat
    let lineWidth: CGFloat
    /// PomodoroSession.phase：0…3，变了就晃一下。
    let phase: Int
    let paused: Bool

    @State private var slosh: Double = 0

    private var big: Bool { size >= PomodoroDialStyle.bigSize }

    var body: some View {
        let inset = big ? lineWidth * 0.9 : max(1.5, lineWidth * 0.7)
        ZStack {
            Circle()
                .stroke(color.opacity(big ? 0.35 : 0.5), lineWidth: big ? lineWidth * 0.45 : max(1, lineWidth * 0.55))
            Circle()
                .fill(color.opacity(0.07))
                .padding(inset)
            Group {
                if big {
                    // 暂停时不动；停下后 date 停在最后一帧，水面停在原处，不会跳。
                    MotionTimeline(active: !paused) { date, running in
                        waves(time: running ? date.timeIntervalSinceReferenceDate : 0)
                    }
                } else {
                    waves(time: 0)
                }
            }
            .clipShape(Circle())
            .padding(inset)
            .allowsHitTesting(false)
        }
        .onChange(of: phase) { _, _ in kick() }
    }

    /// 画出来的水位。留出余量：刚开始（剩余 100%）时水面在圆圈 88% 高的地方，水面够宽，波浪看得清。
    /// 以前直接用剩余比例，开头水几乎灌满，只在圆圈顶上露出很窄的一段弧，波浪基本看不出来。
    static func visualLevel(_ fraction: Double) -> Double {
        let f = min(max(fraction, 0), 1)
        return f <= 0 ? 0 : 0.06 + 0.82 * f
    }

    private func waves(time t: Double) -> some View {
        let w = Double(size)
        let level = Self.visualLevel(fraction)
        // 大圆环平时左右轻轻摇（大约 7 秒一个来回），每过 1/4 再额外晃一下（slosh）。
        let sway = big ? sin(t * 0.9) * w * 0.05 : 0
        return ZStack {
            if big {
                // 后层：波长更长、往反方向摇，和前层错开，看起来有纵深。
                LiquidWave(level: level + 0.015,
                           amplitude: w * 0.04 + slosh * w * 0.06,
                           tilt: -sway * 0.7 - slosh * w * 0.14,
                           phase: t * 1.7 + 1.1,
                           frequency: 0.85)
                    .fill(color.opacity(0.24))
            }
            frontWave(level: level, time: t, sway: sway)
                // 小圆环里水是唯一的信息，颜色深一些；大圆环上面压着倒计时文字，浅一些。
                .fill(LinearGradient(colors: [color.opacity(big ? 0.55 : 0.85), color.opacity(big ? 0.32 : 0.6)],
                                     startPoint: .top, endPoint: .bottom))
            if big {
                // 水面高光：沿前层波浪描一条亮线。
                frontWave(level: level, time: t, sway: sway, surfaceOnly: true)
                    .stroke(Theme.card.opacity(0.75),
                            style: StrokeStyle(lineWidth: max(1.2, lineWidth * 0.22), lineCap: .round, lineJoin: .round))
            }
        }
    }

    /// 前层主波。大圆环波高约为圆圈直径的 4.5%（150pt 时约 7pt，以前约 2.7pt），晃动时再加 7%。
    private func frontWave(level: Double, time t: Double, sway: Double, surfaceOnly: Bool = false) -> LiquidWave {
        let w = Double(size)
        return LiquidWave(level: level,
                          amplitude: big ? w * 0.045 + slosh * w * 0.07 : w * 0.06,
                          tilt: big ? sway + slosh * w * 0.16 : 0,
                          phase: big ? -t * 2.3 : 0.6,
                          frequency: big ? 1.25 : 1,
                          surfaceOnly: surfaceOnly)
    }

    private func kick() {
        guard big, !paused, MotionSettings.shared.effectiveLevel == .full else { return }
        withoutMotion { slosh = 1 }
        Task { @MainActor in
            // 等晃动的起始状态先画出来，再用 Q弹 弹簧衰减（会来回摆一两下）。
            try? await Task.sleep(for: .milliseconds(16))
            withMotion(.bouncy) { slosh = 0 }
        }
    }
}

// MARK: - 星点

/// 星点圆环的计算（纯函数，便于测试）。星点从 12 点钟方向顺时针排，和经典圆环的弧一样。
enum PomodoroStars {
    /// 大圆环 48 颗，小圆环 12 颗。
    static func count(size: CGFloat) -> Int { size >= PomodoroDialStyle.bigSize ? 48 : 12 }

    /// 第 index 颗的亮度（0…1）：剩余比例覆盖到的全亮，正好在边界上的那颗按比例半亮，所以熄灭是渐变的。
    static func brightness(index: Int, count: Int, fraction: Double) -> Double {
        let filled = min(max(fraction, 0), 1) * Double(count)
        return min(max(filled - Double(index), 0), 1)
    }

    /// 最前面那颗还亮着的星（剩余时间的「尖端」），会更大、发光；全部熄灭时为 nil。
    static func tipIndex(count: Int, fraction: Double) -> Int? {
        let filled = min(max(fraction, 0), 1) * Double(count)
        guard filled > 0.0001 else { return nil }
        return min(Int(ceil(filled)) - 1, count - 1)
    }
}

/// 圆环由一圈星点组成，剩余时间越少亮着的越少；最前面那颗更大、发光，大圆环里亮着的星会轻轻闪。
/// 遵循 Animatable：剩余比例的平滑过渡（PomodoroDial 的 0.9 秒线性动画）也能传进 Canvas，边界那颗星是慢慢暗下去的。
struct PomodoroStarDial: View, Animatable {
    var fraction: Double
    let color: Color
    let size: CGFloat
    let lineWidth: CGFloat
    let paused: Bool

    var animatableData: Double {
        get { fraction }
        set { fraction = newValue }
    }

    private var big: Bool { size >= PomodoroDialStyle.bigSize }

    var body: some View {
        Group {
            if big {
                MotionTimeline(active: !paused) { date, running in
                    stars(time: running ? date.timeIntervalSinceReferenceDate : nil)
                }
            } else {
                stars(time: nil)
            }
        }
        .allowsHitTesting(false)
    }

    /// time 为 nil 时静止（小圆环、暂停、「精简」「关闭」档、页面在后台）。
    private func stars(time: Double?) -> some View {
        let count = PomodoroStars.count(size: size)
        let fraction = self.fraction
        let color = self.color
        let lineWidth = self.lineWidth
        let big = self.big
        let tip = PomodoroStars.tipIndex(count: count, fraction: fraction)
        return Canvas { context, canvasSize in
            let radius = min(canvasSize.width, canvasSize.height) / 2 - lineWidth / 2
            let center = CGPoint(x: canvasSize.width / 2, y: canvasSize.height / 2)
            let dot = lineWidth * 0.42
            for index in 0..<count {
                let angle = (-90 + 360 * (Double(index) + 0.5) / Double(count)) * .pi / 180
                let point = CGPoint(x: center.x + radius * CGFloat(cos(angle)), y: center.y + radius * CGFloat(sin(angle)))
                // 熄灭的星：淡淡的小点，看得出整圈有多长。
                let off = dot * 0.65
                context.fill(Path(ellipseIn: CGRect(x: point.x - off, y: point.y - off, width: off * 2, height: off * 2)),
                             with: .color(color.opacity(0.18)))
                let brightness = PomodoroStars.brightness(index: index, count: count, fraction: fraction)
                guard brightness > 0 else { continue }
                var alpha = brightness
                if let t = time {
                    alpha *= 0.7 + 0.3 * sin(t * (1.6 + Double(index % 5) * 0.37) + Double(index) * 1.3)
                }
                let isTip = index == tip
                let r = dot * (isTip ? (big ? 1.7 : 1.35) : 1)
                if isTip && big {
                    let pulse = time.map { 0.75 + 0.25 * sin($0 * 3.2) } ?? 1
                    context.drawLayer { layer in
                        layer.addFilter(.blur(radius: lineWidth * 0.8))
                        let g = r * 2.2
                        layer.fill(Path(ellipseIn: CGRect(x: point.x - g, y: point.y - g, width: g * 2, height: g * 2)),
                                   with: .color(color.opacity(0.55 * brightness * pulse)))
                    }
                }
                context.fill(Path(ellipseIn: CGRect(x: point.x - r, y: point.y - r, width: r * 2, height: r * 2)),
                             with: .color(color.opacity(alpha)))
                if isTip && big {
                    // 十字星芒。
                    let length = r * (time.map { 2.2 + 0.6 * sin($0 * 3.2) } ?? 2.5)
                    var spark = Path()
                    spark.move(to: CGPoint(x: point.x - length, y: point.y))
                    spark.addLine(to: CGPoint(x: point.x + length, y: point.y))
                    spark.move(to: CGPoint(x: point.x, y: point.y - length))
                    spark.addLine(to: CGPoint(x: point.x, y: point.y + length))
                    context.stroke(spark, with: .color(Theme.card.opacity(0.9 * brightness)), lineWidth: max(1, lineWidth * 0.12))
                }
            }
        }
    }
}
