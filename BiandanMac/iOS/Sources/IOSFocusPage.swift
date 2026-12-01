import SwiftUI
import UIKit
/// 「番茄钟」页：空闲 / 进行 / 暂停三种版式，下方是今日记录。
/// 核心没有休息 / 暂停计时，所以页面只提供专注时长设置。
struct IOSFocusPage: View {
    @Environment(AppModel.self) private var model
    @Environment(\.iosStartPomodoro) private var startPomodoro
    var onMenu: () -> Void = {}
    var onAI: () -> Void = {}
    var onAvatar: () -> Void = {}
    var showsHeader = true
    @State private var linked: OccurrenceItem?
    @State private var showPicker = false
    @State private var confirmEnd = false
    @State private var keepAwake = false
    /// 点「专注时长」或空闲时的大圆环，弹出暖色粒子滑杆。
    @State private var showDuration = false
    /// 切到别的标签后，这一页保留在后台，大圆环不用再每 0.5 秒刷新。
    @Environment(\.pageVisible) private var pageVisible

    private var todayRecords: [FocusRecord] { model.snapshot.focus(from: model.today, to: model.today) }

    var body: some View {
        VStack(spacing: 14) {
            if showsHeader { IOSHeaderBar(title: "番茄钟", onMenu: onMenu, onAI: onAI, onAvatar: onAvatar) }
            ScrollView {
                VStack(spacing: 18) {
                    TimelineView(.animation(minimumInterval: 0.5, paused: !pageVisible)) { context in
                        VStack(spacing: 18) {
                            if let session = model.pomodoro {
                                IOSPomodoroDialBlock(session: session, now: context.date, size: 240, clockSize: 48)
                                    .padding(.top, 8)
                            } else {
                                idleRing.padding(.top, 8)
                                    .contentShape(Circle())
                                    .onTapGesture { showDuration = true }
                                    .accessibilityAddTraits(.isButton)
                                    .accessibilityHint("选择专注时长")
                            }
                            linkRow
                        }
                    }
                    if MotionSettings.shared.pixelCatActive {
                        PomodoroCatStrip(session: model.pomodoro)
                    }
                    if model.pomodoro == nil { durationCard }
                    controls
                    keepAwakeRow
                    recordsCard
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 16)
            }
        }
        .iosPadReadingWidth()
        .sheet(isPresented: $showPicker) {
            IOSLinkPickerSheet(selected: linked) { linked = $0 }
        }
        .onAppear {
            // 仅 Debug：BIANDAN_IOS_SHEET=focus-picker 直接打开关联事项选择器。
            if IOSLaunchSheet.current == "focus-picker" { showPicker = true }
        }
        .iosPomodoroEndConfirmation(isPresented: $confirmEnd, model: model)
        .sheet(isPresented: $showDuration) { durationSheet }
        .onChange(of: keepAwake) { _, on in UIApplication.shared.isIdleTimerDisabled = on }
        .onDisappear { UIApplication.shared.isIdleTimerDisabled = false; keepAwake = false }
    }

    private var idleRing: some View {
        ZStack {
            Circle().stroke(IOSColors.selectedOrange.opacity(0.18), lineWidth: 18)
            VStack(spacing: 4) {
                Text(PomodoroSession.clock(Double(model.pomodoroMinutes * 60)))
                    .font(.system(size: 52, weight: .bold, design: .rounded)).monospacedDigit()
                    .foregroundStyle(Theme.text)
                    .minimumScaleFactor(0.6).lineLimit(1)
                Text("准备专注").font(.system(size: 14)).foregroundStyle(Theme.subtext)
            }
            .padding(30)
        }
        .frame(width: 240, height: 240)
        .accessibilityElement(children: .combine)
        .accessibilityLabel("准备专注 \(model.pomodoroMinutes) 分钟")
    }

    /// 关联事项行：空闲时可选择，进行中只显示。
    @ViewBuilder private var linkRow: some View {
        let session = model.pomodoro
        let idle = session == nil
        let title: String = session?.title ?? linked?.task.taskTitle ?? (idle ? "关联事项（可选）" : "自由专注")
        let hasLink = idle ? linked != nil : session?.link != nil
        let id3 = idle ? linked?.task.id3 : session?.link.map { String($0.listID) }
        let color = id3.flatMap { model.snapshot.list($0)?.swatch } ?? IOSColors.selectedOrange
        Button { showPicker = true } label: {
            HStack(spacing: 10) {
                if hasLink { Circle().fill(color).frame(width: 10, height: 10) }
                else { Image(systemName: "link").font(.system(size: 13)).foregroundStyle(Theme.subtext) }
                Text(title).font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(hasLink || !idle ? Theme.text : Theme.subtext).lineLimit(2)
                Spacer(minLength: 0)
                if idle { Image(systemName: "chevron.right").font(.system(size: 12, weight: .bold)).foregroundStyle(Theme.subtext) }
            }
            .padding(.horizontal, 14).padding(.vertical, 12)
            .frame(maxWidth: .infinity)
            .iosGlassCard(cornerRadius: 14)
        }
        .buttonStyle(.plain)
        .allowsHitTesting(idle)
        .accessibilityHint(idle ? "选择要关联的事项" : "")
    }

    private var durationCard: some View {
        let minutes = model.pomodoroMinutes
        return Button { showDuration = true } label: {
            HStack(spacing: 10) {
                Image(systemName: "timer")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(PomodoroWarmth.color(at: PomodoroDurationScale.position(of: minutes)))
                Text("专注时长").foregroundStyle(Theme.text)
                Spacer(minLength: 8)
                Text("\(minutes) 分钟").font(.system(size: 16, weight: .semibold)).monospacedDigit().foregroundStyle(Theme.text)
                Image(systemName: "chevron.up").font(.system(size: 12, weight: .bold)).foregroundStyle(Theme.subtext)
            }
            .font(.system(size: 16))
            .padding(.horizontal, 14).padding(.vertical, 14)
            .frame(maxWidth: .infinity)
            .iosGlassCard(cornerRadius: 14)
        }
        .buttonStyle(.plain)
        .accessibilityLabel("专注时长 \(minutes) 分钟")
        .accessibilityHint("选择专注时长")
    }

    /// 弹出的时长选择：暖色粒子滑杆 + 「开始专注」。
    private var durationSheet: some View {
        let binding = Binding(get: { model.pomodoroMinutes }, set: { model.pomodoroMinutes = $0 })
        return VStack(spacing: 18) {
            HStack {
                Text("专注时长").font(.system(size: 17, weight: .semibold)).foregroundStyle(Theme.text)
                Spacer()
                Button("完成") { showDuration = false }
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(IOSColors.selectedOrange)
            }
            PomodoroDurationPicker(minutes: binding, range: 5...120, trackHeight: 46)
            IOSPomodoroPrimaryButton(title: "开始 \(model.pomodoroMinutes) 分钟专注", systemImage: "play.fill") {
                showDuration = false
                startPomodoro(model.pomodoroMinutes, linked, nil)
            }
        }
        .padding(.horizontal, 20)
        .padding(.top, 22)
        .padding(.bottom, 12)
        .presentationDetents([.height(340)])
        .presentationDragIndicator(.visible)
        .presentationBackground(IOSColors.backgroundBottom)
    }

    @ViewBuilder private var controls: some View {
        if let session = model.pomodoro {
            VStack(spacing: 10) {
                IOSPomodoroPrimaryButton(title: session.isPaused ? "继续" : "暂停",
                                         systemImage: session.isPaused ? "play.fill" : "pause.fill") {
                    session.isPaused ? model.resumePomodoro() : model.pausePomodoro()
                    IOSHaptics.impact(.light)
                }
                IOSPomodoroEndButton { confirmEnd = true }
            }
        } else {
            IOSPomodoroPrimaryButton(title: "开始专注", systemImage: "play.fill") {
                startPomodoro(model.pomodoroMinutes, linked, nil)
            }
        }
    }

    private var keepAwakeRow: some View {
        Toggle(isOn: $keepAwake) {
            Label("屏幕常亮", systemImage: keepAwake ? "lock.fill" : "lock.open")
                .font(.system(size: 16)).foregroundStyle(Theme.text)
        }
        .tint(IOSColors.selectedOrange)
        .padding(.horizontal, 14).padding(.vertical, 8)
        .iosGlassCard(cornerRadius: 14)
    }

    private var recordsCard: some View {
        let stats = IOSPomodoroTodayStats(records: todayRecords)
        return VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("今日记录").font(.system(size: 16, weight: .semibold)).foregroundStyle(Theme.text)
                Spacer()
                Text("今日 × \(stats.goodCount) 颗").font(.system(size: 13, weight: .semibold)).foregroundStyle(Color(hex: 0xE5484D))
            }
            if todayRecords.isEmpty {
                Text("今天还没有专注记录").font(.system(size: 14)).foregroundStyle(Theme.subtext)
            }
            ForEach(todayRecords) { record in
                HStack {
                    let title = record.parsedLog.eventTitle
                    Text(title.isEmpty ? "专注" : title).font(.system(size: 15)).foregroundStyle(Theme.text).lineLimit(1)
                    Spacer(minLength: 8)
                    Text("\(Int(record.minutes)) 分钟 · \(record.goodCount > 0 ? "完成" : "中断")")
                        .font(.system(size: 13)).foregroundStyle(Theme.subtext)
                }
            }
            if !stats.isEmpty {
                Text(stats.summary).font(.system(size: 12)).foregroundStyle(Theme.subtext)
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .iosGlassCard(cornerRadius: 14)
    }
}
