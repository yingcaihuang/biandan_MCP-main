import SwiftUI

/// 顶栏番茄钟倒计时：彩色圆环 + 剩余时间；暂停时变灰并显示暂停符号。点按打开控制面板。
struct IOSPomodoroChip: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dynamicTypeSize) private var typeSize
    /// 顶栏可用宽度（未知时按完整样式）。
    var availableWidth: CGFloat = .infinity
    @State private var showPanel = false

    var body: some View {
        if let session = model.pomodoro {
            let style = IOSPomodoroChipStyle.style(availableWidth: availableWidth, dynamicTypeSize: typeSize)
            Button { showPanel = true } label: {
                TimelineView(.periodic(from: .now, by: 1)) { context in
                    content(session, now: context.date, style: style)
                }
            }
            .buttonStyle(.plain)
            .accessibilityLabel("番茄钟")
            .accessibilityValue(IOSPomodoroState(session: session, now: Date()).accessibilityValue)
            .accessibilityHint("点按管理")
            .iosPomodoroPopover(isPresented: $showPanel)
            #if DEBUG
            .onAppear { if IOSLaunchSheet.current == "pomodoro-panel" { showPanel = true } }
            #endif
        }
    }

    @ViewBuilder
    private func content(_ session: PomodoroSession, now: Date, style: IOSPomodoroChipStyle) -> some View {
        let state = IOSPomodoroState(session: session, now: now)
        let color = PomodoroPalette.color(session, at: now)
        switch style {
        case .iconOnly:
            PomodoroDial(session: session, now: now, size: 26, lineWidth: 3.5)
                .frame(width: 40, height: 40)
        case .compact, .full:
            HStack(spacing: 5) {
                PomodoroDial(session: session, now: now, size: 20, lineWidth: 3)
                Text(style == .full ? state.clock : state.minutesText)
                    .font(.system(size: 15, weight: .bold))
                    .monospacedDigit()
                    .foregroundStyle(color)
                    .lineLimit(1)
                    .fixedSize()
            }
            .padding(.horizontal, 10)
            .frame(height: 40)
            .background(Capsule().fill(color.opacity(0.12)))
            .overlay(Capsule().stroke(color.opacity(0.4), lineWidth: 1))
            .contentShape(Capsule())
        }
    }
}

/// 待办行上的专注标记：宽版显示圆环 + mm:ss，窄版只显示圆环。点按打开控制面板。
struct IOSPomodoroRowBadge: View {
    let session: PomodoroSession
    var wide = true
    var size: CGFloat = 16
    /// 刚被启动时弹一下（减少动态效果时只淡入）。
    var popIn = false
    @State private var showPanel = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        Button { showPanel = true } label: {
            TimelineView(.periodic(from: .now, by: 1)) { context in
                let color = PomodoroPalette.color(session, at: context.date)
                HStack(spacing: 4) {
                    PomodoroDial(session: session, now: context.date, size: size, lineWidth: 2.5)
                    if wide {
                        Text(PomodoroSession.clock(session.remaining(at: context.date)))
                            .font(.system(size: 12, weight: .bold))
                            .monospacedDigit()
                            .foregroundStyle(color)
                            .fixedSize()
                    }
                }
                .padding(.horizontal, wide ? 7 : 0)
                .frame(minHeight: 22)
                .background(wide ? Capsule().fill(color.opacity(0.12)) : nil)
            }
        }
        .buttonStyle(.plain)
        .scaleEffect(popIn && !reduceMotion ? 1.15 : 1)
        .animation(reduceMotion ? nil : .spring(response: 0.35, dampingFraction: 0.5), value: popIn)
        .accessibilityLabel("番茄钟专注中")
        .accessibilityValue(IOSPomodoroState(session: session, now: Date()).accessibilityValue)
        .accessibilityHint("点按管理")
        .iosPomodoroPopover(isPresented: $showPanel)
    }
}

extension View {
    /// iPhone 上以半高 sheet 呈现，iPad 为气泡。
    func iosPomodoroPopover(isPresented: Binding<Bool>) -> some View {
        popover(isPresented: isPresented) {
            IOSPomodoroControlPanel(isPresented: isPresented)
                .presentationCompactAdaptation(.sheet)
                .presentationDetents([.height(300)])
        }
    }
}

/// 暂停 / 继续、结束（需确认）、打开番茄钟页。
struct IOSPomodoroControlPanel: View {
    @Environment(AppModel.self) private var model
    @Environment(\.iosToast) private var toast
    @Environment(\.iosOpenFocusPage) private var openFocusPage
    @Binding var isPresented: Bool
    @State private var confirmEnd = false

    var body: some View {
        TimelineView(.periodic(from: .now, by: 1)) { context in
            let state = IOSPomodoroState(session: model.pomodoro, now: context.date)
            if let session = state.session, let actions = IOSPomodoroPanelActions.actions(for: state) {
                VStack(spacing: 16) {
                    HStack(spacing: 14) {
                        PomodoroDial(session: session, now: context.date, size: 52, lineWidth: 6)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(state.title.isEmpty ? "专注" : state.title)
                                .font(.system(size: 17, weight: .semibold))
                                .foregroundStyle(Theme.text)
                                .lineLimit(2)
                            Text(state.clock + (session.isPaused ? "（已暂停）" : ""))
                                .font(.system(size: 28, weight: .bold))
                                .monospacedDigit()
                                .foregroundStyle(PomodoroPalette.color(session, at: context.date))
                        }
                        Spacer(minLength: 0)
                    }
                    .accessibilityElement(children: .combine)
                    .accessibilityValue(state.accessibilityValue)
                    HStack(spacing: 12) {
                        Button {
                            if actions.toggle == .pause { model.pausePomodoro(); toast?.show("番茄钟已暂停", anchor: session.link?.occurrenceID, duration: IOSToastCenter.shortDuration) }
                            else { model.resumePomodoro(); toast?.show("番茄钟继续计时", anchor: session.link?.occurrenceID, duration: IOSToastCenter.shortDuration) }
                            IOSHaptics.impact(.light)
                        } label: {
                            Label(actions.toggleTitle, systemImage: actions.toggle == .pause ? "pause.fill" : "play.fill")
                                .frame(maxWidth: .infinity, minHeight: 44)
                        }
                        .buttonStyle(.borderedProminent)
                        .tint(IOSColors.selectedOrange)
                        Button(role: .destructive) { confirmEnd = true } label: {
                            Label("结束", systemImage: "stop.fill")
                                .frame(maxWidth: .infinity, minHeight: 44)
                        }
                        .buttonStyle(.bordered)
                    }
                    if actions.canJump {
                        Button {
                            isPresented = false
                            openFocusPage()
                        } label: {
                            Label("打开番茄钟页", systemImage: "timer").frame(minHeight: 36)
                        }
                    }
                }
                .padding(20)
                .confirmationDialog("结束这次专注？", isPresented: $confirmEnd, titleVisibility: .visible) {
                    if actions.canFinishEarly {
                        Button("提前结束并记录 \(max(Int(session.elapsed(at: context.date) / 60), 1)) 分钟") {
                            Task { await model.finishPomodoro(completed: false) }
                            isPresented = false
                        }
                    }
                    if actions.canDiscard {
                        Button("放弃，不记录", role: .destructive) {
                            model.cancelPomodoro()
                            isPresented = false
                        }
                    }
                    Button("取消", role: .cancel) {}
                }
            } else {
                Color.clear.frame(height: 1).onAppear { isPresented = false }
            }
        }
        .frame(minWidth: 300, idealWidth: 340)
    }
}
