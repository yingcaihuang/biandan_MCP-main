import SwiftUI

/// 设置 → 高级 → 动画。
///
struct MotionSettingsSection: View {
    var body: some View {
        @Bindable var motion = MotionSettings.shared
        let level = motion.effectiveLevel
        InspectorSection("动画") {
            SettingRow("界面动画", caption: levelCaption(motion)) {
                ThemedSegmented(selection: $motion.level,
                                options: MotionLevel.allCases.map { ThemeOption(value: $0, title: $0.title) })
            }
            SettingRow("完成时的庆祝效果",
                       caption: level == .off
                           ? "「关闭」档不播放"
                           : (level == .full
                               ? "点完成圆圈时画出对勾、冒一圈小光点，卡片停一下再滑走"
                               : "点完成圆圈时先显示对勾，卡片停一下再淡出")) {
                ThemedSwitch(isOn: $motion.celebrate)
            }
            .disabled(level == .off)
            SettingRow("完成率液面",
                       caption: level == .off
                           ? "「关闭」档不显示"
                           : (level == .full
                               ? "完成率圆环里显示液面，完成一项就上涨、晃一下，全部完成时冒一圈"
                               : "完成率圆环里显示液面，只跟着完成率升降，不晃动")) {
                ThemedSwitch(isOn: $motion.liquidRing)
            }
            .disabled(level == .off)
            SettingRow("番茄钟像素小猫",
                       caption: level == .off
                           ? "「关闭」档不显示"
                           : (level == .full
                               ? "番茄钟面板里住一只小猫：没计时睡觉，专注时陪着你，暂停时伸懒腰，计满一个番茄会开心地跳；可以拖起来"
                               : "番茄钟面板里显示小猫，每种状态一张静态图")) {
                ThemedSwitch(isOn: $motion.pixelCat)
            }
            .disabled(level == .off)
            SettingRow("番茄钟倒计时样式", caption: pomodoroCaption(motion.pomodoroDialStyle, level: level)) {
                ThemedSegmented(selection: $motion.pomodoroDialStyle,
                                options: PomodoroDialStyle.allCases.map { ThemeOption(value: $0, title: $0.title) })
            }
            SettingFootnotes(items: [
                SettingFootnote(icon: "sparkles",
                                text: "「精简」只保留很短的淡入淡出，不回弹、不循环，列表定位时直接跳过去；「关闭」后展开、切换、提示条都立即完成。"),
                SettingFootnote(icon: "checkmark.circle",
                                text: "庆祝效果只在点完成圆圈时播放；批量完成、右键菜单、⌘Z 撤销、同步带来的变化不播放。"),
                SettingFootnote(icon: "drop",
                                text: "液面平时是静止的，完成率刚变化、或者鼠标停在圆环上时才会动几秒，不会一直占用电量；切换「今天 / 近 7 天 / 本月」时液面直接升降，不晃。"),
                SettingFootnote(icon: "clock",
                                text: "倒计时、时钟、同步进度不算动画，选「关闭」后照常刷新。"),
                SettingFootnote(icon: "figure.walk.motion",
                                text: "系统设置 → 辅助功能 → 显示 →「减弱动态效果」打开时，最多按「精简」；低电量模式或窗口被完全遮住时，转圈、光圈这类循环动画会暂停。")
            ])
        }
    }

    private func pomodoroCaption(_ style: PomodoroDialStyle, level: MotionLevel) -> String {
        let still = level == .full ? "" : "；「\(level.title)」档静止显示"
        switch style {
        case .classic: return "圆环随剩余时间变短"
        case .liquid: return "圆圈里的水随剩余时间慢慢流走，每过 1/4 晃一下" + still
        case .stars: return "圆环由一圈星点组成，剩余越少亮着的越少，最前面那颗会闪" + still
        }
    }

    private func levelCaption(_ motion: MotionSettings) -> String {
        if motion.isLimitedBySystem {
            return "系统开启了「减弱动态效果」，现在按「\(motion.effectiveLevel.title)」显示"
        }
        switch motion.level {
        case .full: return "弹簧回弹、循环动画都打开"
        case .reduced: return "只保留 0.2 秒以内的淡入淡出"
        case .off: return "所有变化立即生效"
        }
    }
}

// MARK: - 毛玻璃与弹簧

/// 设置 → 高级 → 毛玻璃与弹簧：选中卡片、四象限的毛玻璃和弹簧，开关和参数都在这里。
/// 弹簧参数只影响任务卡片和四象限；完成圆圈、液面、粒子滑杆等用固定的弹簧，不受影响。
struct GlassSpringSettingsSection: View {
    var body: some View {
        @Bindable var motion = MotionSettings.shared
        let level = motion.effectiveLevel
        let full = level == .full
        let springOn = full && motion.cardSpring
        InspectorSection("毛玻璃与弹簧") {
            SettingRow("选中卡片毛玻璃", caption: "清单和四象限里选中的任务卡片换成分类色的毛玻璃，鼠标移上去有跟手的高光") {
                ThemedSwitch(isOn: $motion.frostedCards)
            }
            SettingRow("四象限毛玻璃", caption: "鼠标移进象限、选中象限时变成毛玻璃，柔光慢慢漂动；单击空白处有涟漪") {
                ThemedSwitch(isOn: $motion.frostedQuadrants)
            }
            SettingRow("弹簧效果",
                       caption: full ? "卡片悬停抬起、选中时弹一下，完成圆圈和象限按下后回弹" : "只在「完整」档生效") {
                ThemedSwitch(isOn: $motion.cardSpring)
            }
            .disabled(!full)
            SettingRow("卡片跟随鼠标倾斜",
                       caption: full ? "鼠标在任务卡片上移动时，卡片最多倾斜 4°，点击区域不变" : "只在「完整」档生效") {
                ThemedSwitch(isOn: $motion.cardTilt)
            }
            .disabled(!full)

            SettingRow("预设", caption: "点一下同时设好下面的弹簧速度和弹性") {
                HStack(spacing: 6) {
                    let current = GlassSpringPreset.matching(response: motion.springResponse, damping: motion.springDamping)
                    ForEach(GlassSpringPreset.allCases) { preset in
                        PresetChip(title: preset.title, selected: preset == current) {
                            withMotion(.easeOut(0.2)) { motion.applyPreset(preset) }
                        }
                    }
                    if current == nil {
                        Text("自定义")
                            .font(.system(size: 11.5, weight: .semibold))
                            .foregroundStyle(Theme.subtext)
                    }
                }
            }
            .disabled(!springOn)
            SettingRow("弹簧速度", caption: "response：越小越快") {
                valueSlider($motion.springResponse, range: GlassSpringRange.response, format: "%.2f 秒")
            }
            .disabled(!springOn)
            SettingRow("弹性", caption: "dampingFraction：越小越弹，1.0 不回弹") {
                valueSlider($motion.springDamping, range: GlassSpringRange.damping, format: "%.2f")
            }
            .disabled(!springOn)
            SettingRow("弹起幅度", caption: popCaption(motion.popAmount)) {
                ThemedSegmented(selection: $motion.popAmount,
                                options: GlassPopAmount.allCases.map { ThemeOption(value: $0, title: $0.title) })
            }
            .disabled(!springOn)
            SettingRow("玻璃浓度", caption: "浅色分类、黄色象限的玻璃看不清时调浓一些") {
                ThemedSegmented(selection: $motion.glassStrength,
                                options: GlassStrength.allCases.map { ThemeOption(value: $0, title: $0.title) })
            }
            .disabled(!motion.frostedCards && !motion.frostedQuadrants)
            SettingRow("试一下",
                       caption: springOn
                           ? "点右边的卡片，按现在的参数弹一下；鼠标移上去看毛玻璃和倾斜"
                           : "打开「弹簧效果」并选「完整」档后，点卡片才会弹") {
                GlassSpringPreview()
            }
            HStack {
                Spacer()
                Button("恢复默认") {
                    withMotion(.easeOut(0.2)) { motion.resetGlassSpring() }
                }
                .buttonStyle(.themed)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            SettingFootnotes(items: [
                SettingFootnote(icon: "slider.horizontal.3",
                                text: "弹簧速度、弹性、弹起幅度只影响任务卡片和四象限；完成圆圈、完成率液面、粒子滑杆用固定的弹簧，不受影响。"),
                SettingFootnote(icon: "figure.walk.motion",
                                text: "系统开了「减弱动态效果」时最多按「精简」档，弹簧和倾斜都会关掉；开了「降低透明度」时毛玻璃换成实心浅色底。")
            ])
        }
    }

    private func valueSlider(_ value: Binding<Double>, range: ClosedRange<Double>, format: String) -> some View {
        HStack(spacing: 8) {
            Slider(value: value, in: range, step: 0.01)
                .controlSize(.small)
                .tint(Theme.accent)
                .frame(width: 150)
            Text(verbatim: String(format: format, value.wrappedValue))
                .font(.system(size: 11.5, weight: .semibold))
                .monospacedDigit()
                .foregroundStyle(Theme.text)
                .frame(width: 52, alignment: .trailing)
        }
    }

    private func popCaption(_ amount: GlassPopAmount) -> String {
        let card = Int((amount.cardExtra * 100).rounded())
        let quadrant = Double(amount.quadrantDepth * 100)
        return "选中卡片时再放大 \(card)%，按住象限时缩 " + String(format: "%g", quadrant) + "%"
    }
}

/// 预设按钮：选中的那个是浅黄底 + 黄色描边。
private struct PresetChip: View {
    let title: String
    let selected: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(verbatim: title)
                .font(.system(size: 12, weight: selected ? .bold : .semibold))
                .foregroundStyle(Theme.text)
                .padding(.horizontal, 10)
                .frame(height: 24)
                .background(Capsule().fill(selected ? Theme.selectionFill : Theme.card))
                .overlay(Capsule().stroke(selected ? Theme.accent : Theme.line, lineWidth: selected ? 1.5 : 1))
                .contentShape(Capsule())
        }
        .buttonStyle(.plain)
    }
}

/// 「试一下」的示例卡片：和清单里的任务卡片用同一个底板（CardPlate），点一下切换选中并按当前参数弹一下。
/// 和真卡片不同：每次点都弹（不做「连续切换不弹」），方便边调边看。
private struct GlassSpringPreview: View {
    @State private var selected = false
    @State private var popping = false
    @State private var hovering = false
    @State private var point: UnitPoint?

    private let size = CGSize(width: 180, height: 46)

    var body: some View {
        let motion = MotionSettings.shared
        let springOn = motion.cardSpringActive
        let frosted = selected && motion.frostedCards
        let tilt = hovering && motion.cardTiltActive ? CardTilt.angles(point) : .zero
        HStack(spacing: 8) {
            Circle()
                .stroke(Theme.accent, lineWidth: 1.6)
                .frame(width: 14, height: 14)
            VStack(alignment: .leading, spacing: 1) {
                Text(selected ? "已选中，再点取消" : "点我试试")
                    .font(.system(size: 12.5, weight: .semibold))
                    .foregroundStyle(Theme.text)
                Text("示例卡片")
                    .font(.system(size: 10.5))
                    .foregroundStyle(Theme.subtext)
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 10)
        .frame(width: size.width, height: size.height)
        .background(CardPlate(fill: Theme.card,
                              border: selected ? Theme.accent : Theme.line,
                              borderWidth: selected ? 1.5 : 1,
                              lifted: hovering && springOn,
                              frostedTint: frosted ? Theme.accent : nil,
                              raised: selected && springOn,
                              popping: popping,
                              popExtra: motion.popAmount.cardExtra,
                              highlight: hovering && motion.frostedCards ? point : nil,
                              highlightTint: Theme.accent))
        .rotation3DEffect(.degrees(tilt.x), axis: (x: 1, y: 0, z: 0), perspective: 0.4)
        .rotation3DEffect(.degrees(tilt.y), axis: (x: 0, y: 1, z: 0), perspective: 0.4)
        .motionAnimation(.spring(response: 0.25, damping: 0.8), value: tilt)
        .motionAnimation(motion.glassSpring, value: hovering && springOn)
        .motionAnimation(motion.glassSpring, value: selected && springOn)
        .motionAnimation(.easeOut(0.15), value: frosted)
        .contentShape(Rectangle())
        .onContinuousHover { phase in
            switch phase {
            case .active(let location):
                if !hovering { hovering = true }
                let p = FrostedSurfaceRules.highlightPoint(location: location, size: size)
                if let old = point, abs(old.x - p.x) + abs(old.y - p.y) < 0.02 { return }
                point = p
            case .ended:
                hovering = false
                point = nil
            }
        }
        .onTapGesture {
            selected.toggle()
            guard springOn else { return }
            withMotion(.easeOut(0.09)) { popping = true }
            Task { @MainActor in
                try? await Task.sleep(for: .milliseconds(110))
                withMotion(MotionSettings.shared.glassSpring) { popping = false }
            }
        }
        .padding(.vertical, 4)
    }
}
