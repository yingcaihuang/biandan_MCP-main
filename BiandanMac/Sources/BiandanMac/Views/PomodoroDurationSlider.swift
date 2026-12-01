import SwiftUI

// MARK: - 番茄钟时长滑杆（暖色粒子）
//
// 参考 GlassSpringDemo 的星空档位滑杆，改成符合便单米色主题的样子：米色轨道，已选部分从黄（Theme.accent）
// 走到番茄红（四象限红），里面飘着往上升的暖色光点，时长越长越亮、越红；滑块上直接写着分钟数。
// 四档：15 / 25 / 45 / 60（PomodoroSession.presets），拖动跟手，松手弹簧吸附到最近一档，每跨一档轻震一下。
// 光点的飘动和闪烁是动画：只在「完整」档、页面正在显示时动（MotionTimeline），其余档位静止显示。
// Mac 番茄钟面板和 iPhone「番茄钟」页点「时长」时弹出（PomodoroDurationPicker）。
// 轨道和光点是通用的 ParticleStopTrack（ParticleSlider.swift）。

/// 分钟数和滑杆位置之间的换算（纯函数，便于测试）。
enum PomodoroDurationScale {
    static let stops = PomodoroSession.presets

    /// 分钟数 → 位置（0…1）。四档等距排列；不在档位上的时长（「其他时长」里调的）按相邻两档线性插值，超出范围贴边。
    static func position(of minutes: Int) -> Double {
        guard let first = stops.first, let last = stops.last, stops.count > 1 else { return 0 }
        if minutes <= first { return 0 }
        if minutes >= last { return 1 }
        let segments = Double(stops.count - 1)
        for index in 0..<(stops.count - 1) where minutes < stops[index + 1] {
            let span = Double(stops[index + 1] - stops[index])
            return (Double(index) + Double(minutes - stops[index]) / span) / segments
        }
        return 1
    }

    /// 位置 → 最近一档的序号。
    static func nearestIndex(position: Double) -> Int {
        let p = min(max(position, 0), 1)
        return Int((p * Double(stops.count - 1)).rounded())
    }

    /// 正好在哪一档上；不在档位上返回 nil。
    static func index(of minutes: Int) -> Int? { stops.firstIndex(of: minutes) }

    static func caption(for minutes: Int) -> String {
        switch minutes {
        case ..<20: return "短冲刺，适合处理小事"
        case ..<35: return "经典番茄"
        case ..<50: return "深度专注"
        default: return "长时间沉浸"
        }
    }
}

/// 番茄钟的暖色渐变，就是 `ParticlePalette.warm`（黄 → 橙 → 番茄红）。保留这个名字给番茄钟面板、番茄钟页用。
enum PomodoroWarmth {
    static var stops: [(location: Double, hex: UInt32)] { ParticlePalette.warm.stops }
    static func components(at t: Double) -> (r: Double, g: Double, b: Double) { ParticlePalette.warm.components(at: t) }
    static func color(at t: Double) -> Color { ParticlePalette.warm.color(at: t) }
    static var gradient: Gradient { ParticlePalette.warm.gradient }
}

// MARK: - 滑杆

struct PomodoroDurationSlider: View {
    @Binding var minutes: Int
    var trackHeight: CGFloat = 40

    /// 拖动中手指 / 鼠标所在的位置（0…1）；手势结束或被打断时自动复位，滑块弹回到当前档位。
    @GestureState private var dragPosition: Double?
    @State private var pressed = false
    @FocusState private var focused: Bool

    private var stops: [Int] { PomodoroDurationScale.stops }

    var body: some View {
        let level = MotionSettings.shared.effectiveLevel
        let target = dragPosition ?? PomodoroDurationScale.position(of: minutes)
        // 拖动时跟手；松手后用「灵动」弹簧吸附到档位（「精简」档改成很短的 easeOut，「关闭」档直接到位）。
        let follow: Animation? = level == .off ? nil : .interactiveSpring(response: 0.15, dampingFraction: 0.86)
        let snap = MotionStyle.snappy.resolved(at: level)?.animation
        VStack(spacing: 8) {
            GeometryReader { geo in
                ParticleStopTrack(position: target, stopCount: stops.count, height: trackHeight,
                                  pressed: dragPosition != nil, palette: .warm, thumbText: "\(minutes)")
                    .animation(dragPosition == nil ? snap : follow, value: target)
                    .contentShape(Capsule())
                    .gesture(drag(width: geo.size.width))
            }
            .frame(height: trackHeight)
            labels
        }
        .modifier(ParticleSliderKeyboard(focused: $focused, step: step))
        .accessibilityElement()
        .accessibilityLabel("专注时长")
        .accessibilityValue("\(minutes) 分钟")
        .accessibilityAdjustableAction { direction in
            switch direction {
            case .increment: step(1)
            case .decrement: step(-1)
            @unknown default: break
            }
        }
    }

    // MARK: 档位文字

    private var labels: some View {
        GeometryReader { geo in
            let inset = Double(trackHeight) / 2
            let usable = max(Double(geo.size.width) - 2 * inset, 0)
            let current = PomodoroDurationScale.index(of: minutes)
            ZStack {
                ForEach(stops.indices, id: \.self) { index in
                    let on = index == current
                    Button { select(index) } label: {
                        Text(verbatim: "\(stops[index]) 分")
                            .font(.system(size: 11.5, weight: on ? .bold : .regular))
                            .foregroundStyle(on ? PomodoroWarmth.color(at: Double(index) / Double(stops.count - 1)) : Theme.subtext)
                            .fixedSize()
                            .padding(.horizontal, 4).padding(.vertical, 2)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .scaleEffect(on ? 1.08 : 1)
                    .motionAnimation(.snappy, value: on)
                    .position(x: inset + Double(index) / Double(stops.count - 1) * usable, y: 9)
                }
            }
        }
        .frame(height: 18)
    }

    // MARK: 交互

    private func drag(width: CGFloat) -> some Gesture {
        // 手势加在不缩放的轨道上，滑块按下放大只改画面，不影响这里的坐标。
        DragGesture(minimumDistance: 0, coordinateSpace: .local)
            .updating($dragPosition) { value, state, _ in
                state = position(at: Double(value.location.x), width: Double(width))
            }
            .onChanged { value in
                focused = true
                let index = PomodoroDurationScale.nearestIndex(position: position(at: Double(value.location.x), width: Double(width)))
                if stops[index] != minutes {
                    minutes = stops[index]
                    PlatformActions.hapticTap()
                }
            }
    }

    private func position(at x: Double, width: Double) -> Double {
        let inset = Double(trackHeight) / 2
        let usable = max(width - 2 * inset, 1)
        return min(max((x - inset) / usable, 0), 1)
    }

    private func step(_ delta: Int) {
        // 不在档位上时，先吸到最近的一档再走。
        let current = PomodoroDurationScale.index(of: minutes)
            ?? PomodoroDurationScale.nearestIndex(position: PomodoroDurationScale.position(of: minutes))
        select(current + delta)
    }

    private func select(_ index: Int) {
        let clamped = min(max(index, 0), stops.count - 1)
        guard stops[clamped] != minutes else { return }
        withMotion(.snappy) { minutes = stops[clamped] }
        PlatformActions.hapticTap()
    }
}

// MARK: - 弹出层的内容

/// 弹出的时长选择：大号分钟数 + 一句说明 + 暖色粒子滑杆 + 「其他时长」微调（5 分钟一档）。
struct PomodoroDurationPicker: View {
    @Binding var minutes: Int
    var range: ClosedRange<Int> = 5...180
    var trackHeight: CGFloat = 40

    var body: some View {
        let tint = PomodoroWarmth.color(at: PomodoroDurationScale.position(of: minutes))
        VStack(alignment: .leading, spacing: 14) {
            HStack(alignment: .firstTextBaseline, spacing: 4) {
                Text(verbatim: "\(minutes)")
                    .font(.system(size: 34, weight: .heavy, design: .rounded))
                    .monospacedDigit()
                    .foregroundStyle(Theme.text)
                    .contentTransition(.numericText())
                Text("分钟")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(Theme.subtext)
                Spacer(minLength: 8)
                Text(verbatim: PomodoroDurationScale.caption(for: minutes))
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(tint)
            }
            .motionAnimation(.snappy, value: minutes)
            PomodoroDurationSlider(minutes: $minutes, trackHeight: trackHeight)
            Stepper(value: $minutes, in: range, step: 5) {
                Text("其他时长（5 分钟一档）")
                    .font(.system(size: 12))
                    .foregroundStyle(Theme.subtext)
            }
        }
    }
}
