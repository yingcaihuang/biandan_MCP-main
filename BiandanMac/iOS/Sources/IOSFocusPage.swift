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

    private var todayRecords: [FocusRecord] { model.snapshot.focus(from: model.today, to: model.today) }

    var body: some View {
        VStack(spacing: 14) {
            if showsHeader { IOSHeaderBar(title: "番茄钟", onMenu: onMenu, onAI: onAI, onAvatar: onAvatar) }
            ScrollView {
                VStack(spacing: 18) {
                    TimelineView(.periodic(from: .now, by: 0.5)) { context in
                        VStack(spacing: 18) {
                            if let session = model.pomodoro {
                                IOSPomodoroDialBlock(session: session, now: context.date, size: 240, clockSize: 48)
                                    .padding(.top, 8)
                            } else {
                                idleRing.padding(.top, 8)
                            }
                            linkRow
                        }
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
        .sheet(isPresented: $showPicker) { picker }
        .iosPomodoroEndConfirmation(isPresented: $confirmEnd, model: model)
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
        VStack(spacing: 12) {
            HStack(spacing: 8) {
                ForEach(PomodoroSession.presets, id: \.self) { minutes in
                    let selected = model.pomodoroMinutes == minutes
                    Button { model.pomodoroMinutes = minutes } label: {
                        Text("\(minutes)")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(selected ? Color.white : Theme.text)
                            .frame(maxWidth: .infinity, minHeight: 40)
                            .background(Capsule().fill(selected ? IOSColors.selectedOrange : Color.clear))
                            .overlay(Capsule().stroke(selected ? Color.clear : Theme.subtext.opacity(0.35), lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("\(minutes) 分钟")
                    .accessibilityAddTraits(selected ? .isSelected : [])
                }
            }
            Stepper(value: Binding(get: { model.pomodoroMinutes }, set: { model.pomodoroMinutes = $0 }), in: 5...120, step: 5) {
                HStack {
                    Text("专注").foregroundStyle(Theme.text)
                    Spacer()
                    Text("\(model.pomodoroMinutes) 分钟").foregroundStyle(Theme.subtext).monospacedDigit()
                }
                .font(.system(size: 16))
            }
        }
        .padding(14)
        .iosGlassCard(cornerRadius: 14)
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

    private var picker: some View {
        NavigationStack {
            List {
                Button("不关联") { linked = nil; showPicker = false }
                ForEach(model.items(for: .today).filter { $0.status == .pending }) { item in
                    Button(item.task.taskTitle) { linked = item; showPicker = false }
                }
            }
            .navigationTitle("关联事项").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("取消") { showPicker = false } } }
        }
        .presentationDetents([.medium, .large])
    }
}
