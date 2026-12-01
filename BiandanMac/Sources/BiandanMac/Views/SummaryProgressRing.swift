import SwiftUI

/// 完成率圆环：圆弧从 12 点钟的红色起笔，沿渐变走到当前完成率对应的颜色（越接近 100% 越绿）。
struct SummaryProgressRing: View {
    let progress: TodayProgress
    let label: String
    var size: CGFloat = 52
    var lineWidth: CGFloat = 6

    /// 液面晃动强度（数值变化时拉高，再用弹簧衰减到 0）。
    @State private var slosh: Double = 0
    @State private var sloshDirection: Double = 1
    /// 刚变化后的几秒里波浪在动。
    @State private var waving = false
    @State private var waveGeneration = 0
    @State private var hovering = false
    /// 每次全部完成加一，重新播放一次光环。
    @State private var ripple = 0

    var body: some View {
        let ratio = progress.ratio
        let liquid = MotionSettings.shared.liquidRingActive && progress.total > 0
        let tip = ProgressPalette.color(at: ratio)
        let gradient = AngularGradient(gradient: ProgressPalette.gradient, center: .center,
                                       startAngle: .degrees(-90), endAngle: .degrees(270))
        ZStack {
            if liquid {
                Circle()
                    .fill(tip.opacity(0.05))
                    .padding(lineWidth)
                LiquidFill(ratio: ratio, color: tip, waving: waving || hovering,
                           slosh: slosh, direction: sloshDirection)
                    .padding(lineWidth + 1)
            } else {
                Circle()
                    .fill(tip.opacity(progress.total > 0 ? 0.10 : 0))
                    .padding(lineWidth)
            }
            Circle()
                .stroke(Theme.line, lineWidth: lineWidth)
            if ratio >= 1 {
                // 满分时整圈纯绿，避免 12 点钟处红绿接缝。
                Circle()
                    .stroke(ProgressPalette.color(at: 1), lineWidth: lineWidth)
            } else if ratio > 0 {
                RingArc(progress: ratio, lineWidth: lineWidth)
                    .stroke(gradient, style: StrokeStyle(lineWidth: lineWidth, lineCap: .butt))
                // 起笔圆头（红）与末端圆头（当前颜色）；100% 时末端绿色盖住起笔。
                RingCap(progress: 0, lineWidth: lineWidth)
                    .fill(ProgressPalette.color(at: 0))
                RingCap(progress: ratio, lineWidth: lineWidth)
                    .fill(tip)
                    .shadow(color: .black.opacity(0.18), radius: 0.8, y: 0.4)
            }
            Text(progress.percentText)
                .font(.system(size: size * 0.23, weight: .heavy))
                .monospacedDigit()
                .foregroundStyle(Theme.text)
        }
        .frame(width: size, height: size)
        .motionAnimation(.easeInOut(0.35), value: ratio)
        .overlay {
            if ripple > 0 {
                RingRipple(color: ProgressPalette.color(at: 1), lineWidth: lineWidth)
                    .id(ripple)
            }
        }
        .onHover { hovering = $0 }
        .onChange(of: RingSample(done: progress.done, total: progress.total, label: label)) { old, new in
            react(from: old, to: new)
        }
        .help("\(label)：已完成 \(progress.done) / \(progress.total)")
    }

    /// 完成率变了：液面晃一下、波浪动几秒；正好全部完成时冒一圈光环。
    private func react(from old: RingSample, to new: RingSample) {
        let motion = MotionSettings.shared
        guard let reaction = LiquidRingReaction.make(from: old, to: new, level: motion.effectiveLevel,
                                                     enabled: motion.liquidRing) else { return }
        withoutMotion {
            slosh = abs(reaction.slosh)
            sloshDirection = reaction.slosh >= 0 ? 1 : -1
        }
        if reaction.ripple { ripple += 1 }
        waveGeneration += 1
        let generation = waveGeneration
        waving = true
        Task { @MainActor in
            // 等晃动的起始状态先画出来，再用弹簧衰减（Q弹会来回摆一两下）。
            try? await Task.sleep(for: .milliseconds(16))
            withMotion(.bouncy) { slosh = 0 }
            try? await Task.sleep(for: .seconds(2.5))
            if generation == waveGeneration { waving = false }
        }
    }
}

/// 从 12 点钟方向顺时针画到 progress 处的圆弧，可动画。
struct RingArc: Shape {
    var progress: Double
    var lineWidth: CGFloat

    var animatableData: Double {
        get { progress }
        set { progress = newValue }
    }

    func path(in rect: CGRect) -> Path {
        let radius = min(rect.width, rect.height) / 2 - lineWidth / 2
        var path = Path()
        path.addArc(center: CGPoint(x: rect.midX, y: rect.midY), radius: radius,
                    startAngle: .degrees(-90), endAngle: .degrees(-90 + 360 * min(max(progress, 0), 1)),
                    clockwise: false)
        return path
    }
}

/// 圆弧在 progress 处的圆头，跟着圆弧一起动画。
struct RingCap: Shape {
    var progress: Double
    var lineWidth: CGFloat

    var animatableData: Double {
        get { progress }
        set { progress = newValue }
    }

    func path(in rect: CGRect) -> Path {
        let radius = min(rect.width, rect.height) / 2 - lineWidth / 2
        let angle = (-90 + 360 * min(max(progress, 0), 1)) * Double.pi / 180
        let center = CGPoint(x: rect.midX + radius * CGFloat(cos(angle)), y: rect.midY + radius * CGFloat(sin(angle)))
        return Path(ellipseIn: CGRect(x: center.x - lineWidth / 2, y: center.y - lineWidth / 2,
                                      width: lineWidth, height: lineWidth))
    }
}
