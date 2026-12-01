import SwiftUI

/// 顶栏番茄钟倒计时：彩色圆环 + 剩余时间；暂停时变灰并显示暂停符号。点按打开控制面板。
struct IOSPomodoroChip: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dynamicTypeSize) private var typeSize
    /// 顶栏在每一页都有一个：页面保留在后台时不刷新，切回来马上刷到当前时间。
    @Environment(\.pageVisible) private var pageVisible
    /// 顶栏可用宽度（未知时按完整样式）。
    var availableWidth: CGFloat = .infinity
    @State private var showPanel = false

    var body: some View {
        if let session = model.pomodoro {
            let style = IOSPomodoroChipStyle.style(availableWidth: availableWidth, dynamicTypeSize: typeSize)
            Button { showPanel = true } label: {
                // 每 0.5 秒最多刷新一次（保证每一秒都刷到，不会跳秒）；页面在后台时暂停。
                TimelineView(.animation(minimumInterval: 0.5, paused: !pageVisible)) { context in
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
    @Environment(\.pageVisible) private var pageVisible

    var body: some View {
        Button { showPanel = true } label: {
            TimelineView(.animation(minimumInterval: 0.5, paused: !pageVisible)) { context in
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
        .scaleEffect(popIn && MotionSettings.shared.allowsDecorative ? 1.15 : 1)
        .motionAnimation(.spring(response: 0.35, damping: 0.5), value: popIn)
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
                // 显示小猫时面板高一点（小猫 60pt + 间距），暂停 / 结束按钮不会被挤到下面。
                .presentationDetents([.height(MotionSettings.shared.pixelCatActive ? 520 : 440), .large])
                .presentationDragIndicator(.visible)
        }
    }
}

/// 控制面板：关联事项、大圆环、暂停 / 继续、结束（需确认）、今日统计，右上角跳转番茄钟页。
struct IOSPomodoroControlPanel: View {
    @Environment(AppModel.self) private var model
    @Environment(\.iosToast) private var toast
    @Environment(\.iosOpenFocusPage) private var openFocusPage
    @Environment(\.iosOpenDetail) private var openDetail
    @Binding var isPresented: Bool
    @State private var confirmEnd = false

    var body: some View {
        TimelineView(.periodic(from: .now, by: 1)) { context in
            let state = IOSPomodoroState(session: model.pomodoro, now: context.date)
            if let session = state.session, let actions = IOSPomodoroPanelActions.actions(for: state) {
                ScrollView {
                    VStack(spacing: 18) {
                        HStack(alignment: .top) {
                            Spacer(minLength: 0)
                            if actions.canJump {
                                Button {
                                    isPresented = false
                                    openFocusPage()
                                } label: {
                                    Label("番茄钟页", systemImage: "arrow.up.forward.square")
                                        .font(.system(size: 13, weight: .medium))
                                        .foregroundStyle(Theme.subtext)
                                        .padding(.horizontal, 10).frame(minHeight: 32)
                                        .iosGlassCapsule()
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel("打开番茄钟页")
                            }
                        }
                        linkedRow(session)
                        // 和「番茄钟」页、Mac 番茄钟面板是同一只小猫（设置 → 动画 →「番茄钟像素小猫」）。
                        if MotionSettings.shared.pixelCatActive {
                            PomodoroCatStrip(session: session)
                        }
                        IOSPomodoroDialBlock(session: session, now: context.date)
                        VStack(spacing: 10) {
                            IOSPomodoroPrimaryButton(title: actions.toggleTitle,
                                                     systemImage: actions.toggle == .pause ? "pause.fill" : "play.fill") {
                                if actions.toggle == .pause { model.pausePomodoro(); toast?.show("番茄钟已暂停", anchor: session.link?.occurrenceID, duration: IOSToastCenter.shortDuration) }
                                else { model.resumePomodoro(); toast?.show("番茄钟继续计时", anchor: session.link?.occurrenceID, duration: IOSToastCenter.shortDuration) }
                                IOSHaptics.impact(.light)
                            }
                            IOSPomodoroEndButton { confirmEnd = true }
                        }
                        let stats = IOSPomodoroTodayStats(records: model.snapshot.focus(from: model.today, to: model.today))
                        Text(stats.summary)
                            .font(.system(size: 13))
                            .foregroundStyle(Theme.subtext)
                    }
                    .padding(20)
                }
                .iosPomodoroEndConfirmation(isPresented: $confirmEnd, model: model) { isPresented = false }
            } else {
                Color.clear.frame(height: 1).onAppear { isPresented = false }
            }
        }
        .frame(minWidth: 300, idealWidth: 360)
        .iosBackground()
    }

    @ViewBuilder
    private func linkedRow(_ session: PomodoroSession) -> some View {
        if let link = session.link {
            let item = model.snapshot.item(occurrenceID: link.occurrenceID)
            let color = model.snapshot.list(String(link.listID))?.swatch ?? IOSColors.selectedOrange
            Button {
                guard let item else { return }
                isPresented = false
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) { openDetail(item) }
            } label: {
                HStack(spacing: 10) {
                    Circle().fill(color).frame(width: 10, height: 10)
                    Text(session.title).font(.system(size: 16, weight: .semibold)).foregroundStyle(Theme.text).lineLimit(2)
                    Spacer(minLength: 0)
                    if item != nil { Image(systemName: "chevron.right").font(.system(size: 12, weight: .bold)).foregroundStyle(Theme.subtext) }
                }
                .padding(.horizontal, 14).padding(.vertical, 12)
                .frame(maxWidth: .infinity)
                .iosGlassCard(cornerRadius: 14)
            }
            .buttonStyle(.plain)
            .disabled(item == nil)
        } else {
            Text("自由专注")
                .font(.system(size: 16, weight: .semibold)).foregroundStyle(Theme.text)
                .padding(.horizontal, 14).padding(.vertical, 12)
                .frame(maxWidth: .infinity, alignment: .leading)
                .iosGlassCard(cornerRadius: 14)
        }
    }
}
