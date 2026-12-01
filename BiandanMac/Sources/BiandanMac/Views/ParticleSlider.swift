import SwiftUI

// MARK: - 粒子档位滑杆（通用）
//
// 米色轨道，已选部分是渐变色，里面飘着往上升的光点；白色圆形滑块上写着短字（分钟数、几号）。
// 拖动跟手，松手弹簧吸附，跨档轻震；点档位文字直接跳过去；Mac 点一下后可以用 ← → 换档。
// 光点飘动、闪烁、滑块光晕呼吸只在「完整」档、页面正在显示时动（MotionTimeline）；按下放大跟「卡片弹簧手感」。
//
// 用到的地方：
// - 番茄钟时长：PomodoroDurationSlider（PomodoroDurationSlider.swift，配色 .warm）
// - 改期：Mac CardReschedulePanel（CardQuickActions.swift）、iPhone IOSRescheduleSlider（IOSRowPickers.swift），配色 .days
// 四象限用的是另一个组件 QuadrantParticlePad（QuadrantParticlePad.swift）。规则见 DESIGN.md「动效」。

// MARK: - 粒子配色

/// 粒子滑杆的配色：按位置（0…1）在几个颜色之间线性插值。颜色都取自 Theme / 四象限色，不新增颜色。
struct ParticlePalette {
    let stops: [(location: Double, hex: UInt32)]

    func components(at t: Double) -> (r: Double, g: Double, b: Double) {
        let x = min(max(t, 0), 1)
        guard let first = stops.first else { return (0, 0, 0) }
        if stops.count == 1 || x <= first.location { return ProgressPalette.rgb(first.hex) }
        for index in 1..<stops.count where x <= stops[index].location {
            let lower = stops[index - 1], upper = stops[index]
            let span = upper.location - lower.location
            let f = span > 0 ? (x - lower.location) / span : 0
            let a = ProgressPalette.rgb(lower.hex), b = ProgressPalette.rgb(upper.hex)
            return (a.r + (b.r - a.r) * f, a.g + (b.g - a.g) * f, a.b + (b.b - a.b) * f)
        }
        return ProgressPalette.rgb(stops[stops.count - 1].hex)
    }

    func color(at t: Double) -> Color {
        let c = components(at: t)
        return Color(red: c.r, green: c.g, blue: c.b)
    }

    var gradient: Gradient {
        Gradient(stops: stops.map { .init(color: Color(hex: $0.hex), location: $0.location) })
    }

    /// 暖色：黄（Theme.accent）→ 橙（ProgressPalette 的橙）→ 番茄红（四象限红）。番茄钟时长用。
    static let warm = ParticlePalette(stops: [(0, 0xF5B800), (0.5, 0xF08A24), (1, 0xE5483A)])
    /// 日期：今天黄（Theme.accent）→ 绿（Theme.done）→ 蓝（四象限蓝），越往后越「冷」（改期）。
    static let days = ParticlePalette(stops: [(0, 0xF5B800), (0.5, 0x5DB65A), (1, 0x4BA9E0)])
}

// MARK: - 轨道

/// 粒子轨道：米色底，已选部分是渐变色，里面飘着往上升的光点；滑块是白色圆形，写着短字（分钟数、几号）。
/// 遵循 Animatable：滑块弹簧移动时，Canvas 里光点的亮暗分界也跟着平滑移动。
/// 光点飘动、闪烁、滑块光晕呼吸只在「完整」档、页面正在显示时动（MotionTimeline）。
struct ParticleStopTrack: View, Animatable {
    var position: Double
    let stopCount: Int
    let height: CGFloat
    let pressed: Bool
    var palette: ParticlePalette = .warm
    let thumbText: String
    /// 亮着的光点占比（0…1）；nil 时按位置：0.5 + 0.5 × 位置，越往右越多。
    var litShare: Double? = nil

    var animatableData: Double {
        get { position }
        set { position = newValue }
    }

    var body: some View {
        GeometryReader { geo in
            let w = Double(geo.size.width)
            let h = Double(height)
            let inset = h / 2
            let p = min(max(position, 0), 1)
            let thumbX = inset + p * max(w - 2 * inset, 0)
            let tint = palette.color(at: p)
            MotionTimeline { date, running in
                let t: Double? = running ? date.timeIntervalSinceReferenceDate : nil
                ZStack {
                    // 1. 米色底 + 已选部分的渐变 + 光点
                    ZStack {
                        Capsule().fill(Theme.panel)
                        Capsule()
                            .fill(LinearGradient(gradient: palette.gradient, startPoint: .leading, endPoint: .trailing))
                            .opacity(0.32)
                            .mask(alignment: .leading) {
                                Rectangle().frame(width: CGFloat(thumbX + inset))
                            }
                        Canvas { context, size in
                            drawParticles(&context, size: size, thumbX: thumbX, progress: p, time: t)
                        }
                    }
                    .clipShape(Capsule())
                    .overlay(Capsule().stroke(Theme.line, lineWidth: 1))

                    // 2. 档位刻度点
                    if stopCount > 1 {
                        ForEach(0..<stopCount, id: \.self) { index in
                            let x = inset + Double(index) / Double(stopCount - 1) * max(w - 2 * inset, 0)
                            Circle()
                                .fill(x <= thumbX + 0.5 ? Theme.card.opacity(0.95) : Theme.fieldName.opacity(0.6))
                                .frame(width: 4, height: 4)
                                .position(x: x, y: h / 2)
                        }
                    }

                    // 3. 滑块
                    thumb(color: tint, time: t)
                        .position(x: thumbX, y: h / 2)
                }
            }
        }
        .frame(height: height)
    }

    // MARK: 光点

    private struct Mote {
        let x: Double, speed: Double, phase: Double, size: Double, sway: Double
    }

    /// 固定的伪随机分布：同样的序号永远得到同样的光点，不用存状态。
    private static let motes: [Mote] = (0..<42).map { i in
        func rnd(_ k: Double) -> Double { let v = sin(Double(i) * k) * 43758.5453; return v - floor(v) }
        return Mote(x: rnd(12.9898), speed: 0.10 + 0.22 * rnd(78.233), phase: rnd(39.3468),
                    size: 0.7 + 1.1 * pow(rnd(93.989), 2), sway: rnd(17.135) * .pi * 2)
    }

    /// time 为 nil 时静止（「精简」「关闭」档、低电量、页面在后台）。
    private func drawParticles(_ context: inout GraphicsContext, size: CGSize, thumbX: Double, progress: Double, time: Double?) {
        let w = Double(size.width), h = Double(size.height)
        let scale = h / 40
        let active = litShare ?? (0.5 + 0.5 * progress)
        for (index, mote) in Self.motes.enumerated() {
            let rise = time.map { PixelMath.frac($0 * mote.speed + mote.phase) } ?? mote.phase
            let x = mote.x * w + sin((time ?? 0) * 1.3 + mote.sway) * 3 * scale
            let y = h * (1.1 - rise * 1.2)
            let lit = x <= thumbX
            let near = max(0, 1 - abs(x - thumbX) / (h * 1.6))
            // 上升到顶时淡出，刚冒出来时淡入。
            let fade = sin(min(max(rise, 0), 1) * .pi)
            let r: Double
            let color: Color
            if lit && Double(index) / Double(Self.motes.count) < active {
                let twinkle = time.map { 0.65 + 0.35 * sin($0 * (2 + mote.speed * 6) + mote.sway) } ?? 0.85
                let alpha = min(1, (0.45 + 0.45 * progress) * twinkle * fade + near * 0.35)
                r = mote.size * scale * (1 + 0.7 * near)
                // 靠近滑块的光点偏白，像火星。
                color = near > 0.6 ? Theme.card.opacity(alpha) : palette.color(at: x / max(w, 1)).opacity(alpha)
            } else {
                r = mote.size * scale * 0.7
                color = Theme.fieldName.opacity(0.22 * fade)
            }
            context.fill(Path(ellipseIn: CGRect(x: x - r, y: y - r, width: r * 2, height: r * 2)), with: .color(color))
        }
    }

    // MARK: 滑块

    private func thumb(color: Color, time: Double?) -> some View {
        let d = Double(height) - 6
        let breathe = time.map { 0.55 + 0.2 * sin($0 * 2.4) } ?? 0.6
        return ZStack {
            Circle()
                .fill(color.opacity(0.45))
                .frame(width: d * 1.7, height: d * 1.7)
                .blur(radius: d * 0.3)
                .opacity(breathe)
            Circle()
                .fill(Theme.card)
                .frame(width: d, height: d)
                .overlay(Circle().stroke(color, lineWidth: 2.5))
            Text(verbatim: thumbText)
                .font(.system(size: d * (thumbText.count > 2 ? 0.3 : 0.4), weight: .heavy, design: .rounded))
                .monospacedDigit()
                .lineLimit(1)
                .minimumScaleFactor(0.6)
                .frame(width: d * 0.86)
                .foregroundStyle(color)
                .contentTransition(.numericText())
        }
        .scaleEffect(pressed && MotionSettings.shared.cardSpringActive ? 1.12 : 1)
        .motionAnimation(.snappy, value: pressed)
        .shadow(color: Color.black.opacity(0.15), radius: 3, y: 1.5)
        .allowsHitTesting(false)
    }
}

/// 粒子滑杆上的一档。
struct ParticleStop: Identifiable, Equatable {
    let id: String
    /// 轨道下面的文字（如「明天」）。
    let label: String
    /// 滑块上的短字（如「1」号）。
    let thumb: String
}

/// 在几个固定档位之间选的粒子滑杆：拖动跟手，松手弹簧吸附，跨档轻震；点档位文字直接跳过去。
/// 番茄钟时长用 PomodoroDurationSlider（还要处理不在档位上的时长）；iPhone 改期用这个。
struct ParticleStopSlider: View {
    @Binding var selection: Int
    let stops: [ParticleStop]
    var palette: ParticlePalette = .warm
    var trackHeight: CGFloat = 40
    /// 标记一档（如任务当前的日期）：文字下面多一个小点。
    var marked: Int? = nil
    var accessibilityTitle = "选择"

    /// 拖动中手指 / 鼠标所在的位置（0…1）；手势结束或被打断时自动复位，滑块弹回到当前档位。
    @GestureState private var dragPosition: Double?
    @FocusState private var focused: Bool

    private var current: Int { min(max(selection, 0), max(stops.count - 1, 0)) }

    private func position(of index: Int) -> Double {
        stops.count > 1 ? Double(index) / Double(stops.count - 1) : 0.5
    }

    var body: some View {
        let level = MotionSettings.shared.effectiveLevel
        let target = dragPosition ?? position(of: current)
        let follow: Animation? = level == .off ? nil : .interactiveSpring(response: 0.15, dampingFraction: 0.86)
        let snap = MotionStyle.snappy.resolved(at: level)?.animation
        VStack(spacing: 8) {
            GeometryReader { geo in
                ParticleStopTrack(position: target, stopCount: stops.count, height: trackHeight,
                                  pressed: dragPosition != nil, palette: palette,
                                  thumbText: stops.isEmpty ? "" : stops[current].thumb)
                    .animation(dragPosition == nil ? snap : follow, value: target)
                    .contentShape(Capsule())
                    .gesture(drag(width: geo.size.width))
            }
            .frame(height: trackHeight)
            labels
        }
        // Mac：点一下滑杆后可以用 ← → 换档。
        .modifier(ParticleSliderKeyboard(focused: $focused) { select(current + $0) })
        .accessibilityElement()
        .accessibilityLabel(accessibilityTitle)
        .accessibilityValue(stops.isEmpty ? "" : stops[current].label)
        .accessibilityAdjustableAction { direction in
            switch direction {
            case .increment: select(current + 1)
            case .decrement: select(current - 1)
            @unknown default: break
            }
        }
    }

    private var labels: some View {
        GeometryReader { geo in
            let inset = Double(trackHeight) / 2
            let usable = max(Double(geo.size.width) - 2 * inset, 0)
            ZStack {
                ForEach(stops.indices, id: \.self) { index in
                    let on = index == current
                    Button { select(index) } label: {
                        VStack(spacing: 2) {
                            Text(verbatim: stops[index].label)
                                .font(.system(size: 12, weight: on ? .bold : .regular))
                                .foregroundStyle(on ? palette.color(at: position(of: index)) : Theme.subtext)
                                .fixedSize()
                            Circle()
                                .fill(Theme.fieldName)
                                .frame(width: 4, height: 4)
                                .opacity(index == marked ? 1 : 0)
                        }
                        .padding(.horizontal, 4)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .scaleEffect(on ? 1.08 : 1)
                    .motionAnimation(.snappy, value: on)
                    .position(x: inset + position(of: index) * usable, y: 11)
                }
            }
        }
        .frame(height: 22)
    }

    private func drag(width: CGFloat) -> some Gesture {
        DragGesture(minimumDistance: 0, coordinateSpace: .local)
            .updating($dragPosition) { value, state, _ in
                state = trackPosition(at: Double(value.location.x), width: Double(width))
            }
            .onChanged { value in
                guard stops.count > 1 else { return }
                focused = true
                let p = trackPosition(at: Double(value.location.x), width: Double(width))
                let index = Int((p * Double(stops.count - 1)).rounded())
                if index != selection {
                    selection = index
                    PlatformActions.hapticTap()
                }
            }
    }

    private func trackPosition(at x: Double, width: Double) -> Double {
        let inset = Double(trackHeight) / 2
        let usable = max(width - 2 * inset, 1)
        return min(max((x - inset) / usable, 0), 1)
    }

    private func select(_ index: Int) {
        guard !stops.isEmpty else { return }
        let clamped = min(max(index, 0), stops.count - 1)
        guard clamped != selection else { return }
        withMotion(.snappy) { selection = clamped }
        PlatformActions.hapticTap()
    }
}

// MARK: - 键盘

/// Mac：点一下滑杆后可以用 ← → 换档。iOS 没有键盘焦点，什么也不做。粒子档位滑杆、番茄钟时长滑杆共用。
struct ParticleSliderKeyboard: ViewModifier {
    var focused: FocusState<Bool>.Binding
    let step: (Int) -> Void

    func body(content: Content) -> some View {
        #if os(macOS)
        content
            .focusable()
            .focused(focused)
            .focusEffectDisabled()
            .onKeyPress(.leftArrow) { step(-1); return .handled }
            .onKeyPress(.rightArrow) { step(1); return .handled }
        #else
        content
        #endif
    }
}
