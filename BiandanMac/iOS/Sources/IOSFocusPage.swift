import SwiftUI
import UIKit
/// 「番茄钟」页：进度环、开始/暂停/结束、关联事项、今日 × N 颗。
/// 休息/暂停时长目前只是显示用的本机设置，核心没有对应计时。
struct IOSFocusPage: View {
    @Environment(AppModel.self) private var model
    @Environment(\.iosStartPomodoro) private var startPomodoro
    var onMenu: () -> Void = {}
    var onAI: () -> Void = {}
    var onAvatar: () -> Void = {}
    var showsHeader = true
    @State private var linked: OccurrenceItem?
    @State private var showPicker = false
    @State private var showRecords = false
    @State private var keepAwake = false
    @AppStorage("biandan.ios.breakMinutes") private var breakMinutes = 10
    @AppStorage("biandan.ios.pauseMinutes") private var pauseMinutes = 3
    private var todayRecords: [FocusRecord] { model.snapshot.focus(from: model.today, to: model.today) }
    private var goodToday: Int { todayRecords.reduce(0) { $0 + $1.goodCount } }
    var body: some View {
        VStack(spacing: 14) {
            if showsHeader { IOSHeaderBar(title: "番茄钟", onMenu: onMenu, onAI: onAI, onAvatar: onAvatar) }
            HStack {
                Spacer()
                Button { showRecords = true } label: {
                    Label("× \(goodToday) 颗", systemImage: "circle.fill")
                        .font(.system(size: 14, weight: .semibold)).foregroundStyle(Color(hex: 0xE5484D))
                        .padding(.horizontal, 12).frame(height: 34).iosGlassCapsule()
                }
                .accessibilityLabel("今日专注 \(goodToday) 颗，查看记录")
            }
            .padding(.horizontal, 20)
            ScrollView {
                VStack(spacing: 22) {
                    ring.padding(.top, 8)
                    linkButton
                    controls
                    settingsBar
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 16)
            }
        }
        .iosPadReadingWidth()
        .sheet(isPresented: $showPicker) { picker }
        .sheet(isPresented: $showRecords) { records }
        .onChange(of: keepAwake) { _, on in UIApplication.shared.isIdleTimerDisabled = on }
        .onDisappear { UIApplication.shared.isIdleTimerDisabled = false; keepAwake = false }
    }
    private var ring: some View {
        TimelineView(.periodic(from: .now, by: 0.5)) { context in
            let session = model.pomodoro
            let progress = session?.progress(at: context.date) ?? 0
            let remaining = session?.remaining(at: context.date) ?? Double(model.pomodoroMinutes * 60)
            ZStack {
                Circle().stroke(IOSColors.selectedOrange.opacity(0.15), lineWidth: 16)
                Circle().trim(from: 0, to: progress)
                    .stroke(AngularGradient(colors: IOSColors.ring, center: .center),
                            style: StrokeStyle(lineWidth: 16, lineCap: .round))
                    .rotationEffect(.degrees(-90))
                VStack(spacing: 6) {
                    Text(PomodoroSession.clock(remaining))
                        .font(.system(size: 52, weight: .bold, design: .rounded)).monospacedDigit()
                        .foregroundStyle(Theme.text)
                    Text(session == nil ? "准备专注" : (session!.isPaused ? "已暂停" : "专注中"))
                        .font(.system(size: 14)).foregroundStyle(Theme.subtext)
                }
            }
            .frame(width: 250, height: 250)
        }
        .accessibilityElement(children: .combine)
    }
    private var linkButton: some View {
        Button { showPicker = true } label: {
            HStack(spacing: 4) {
                Text(model.pomodoro?.link != nil ? model.pomodoro!.title : (linked?.task.taskTitle ?? "点击关联事项"))
                    .lineLimit(1)
                Image(systemName: "chevron.right").font(.system(size: 11, weight: .bold))
            }
            .font(.system(size: 15)).foregroundStyle(Theme.text)
            .padding(.horizontal, 16).frame(height: 38).iosGlassCapsule()
        }
        .disabled(model.pomodoro != nil)
    }
    @ViewBuilder private var controls: some View {
        HStack(spacing: 18) {
            circleButton(keepAwake ? "lock.fill" : "lock.open", label: "屏幕常亮") { keepAwake.toggle() }
            if let session = model.pomodoro {
                Button {
                    session.isPaused ? model.resumePomodoro() : model.pausePomodoro()
                } label: { bigLabel(session.isPaused ? "继续" : "暂停") }
                Button {
                    Task { await model.finishPomodoro(completed: false) }
                } label: { bigLabel("结束", filled: false) }
            } else {
                Button {
                    startPomodoro(model.pomodoroMinutes, linked, nil)
                } label: { bigLabel("开始专注") }
            }
            circleButton("bell", label: "今日专注记录") { showRecords = true }
        }
    }
    private func bigLabel(_ text: String, filled: Bool = true) -> some View {
        Text(text).font(.system(size: 17, weight: .semibold))
            .foregroundStyle(filled ? .white : Theme.text)
            .padding(.horizontal, 24).frame(height: 48)
            .background { if filled { Capsule().fill(IOSColors.selectedOrange) } else { Capsule().fill(.clear).iosGlassCapsule() } }
    }
    private func circleButton(_ image: String, label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: image).font(.system(size: 18)).foregroundStyle(Theme.text)
                .frame(width: 44, height: 44).iosGlassCapsule()
        }
        .accessibilityLabel(label)
    }
    private var settingsBar: some View {
        HStack(spacing: 0) {
            stepper("专注", value: Binding(get: { model.pomodoroMinutes }, set: { model.pomodoroMinutes = $0 }),
                    range: 5...120, step: 5, enabled: model.pomodoro == nil)
            stepper("休息", value: $breakMinutes, range: 1...60, step: 1, enabled: true)
            stepper("暂停", value: $pauseMinutes, range: 1...30, step: 1, enabled: true)
        }
        .padding(.vertical, 10).iosGlassCard()
    }
    private func stepper(_ title: String, value: Binding<Int>, range: ClosedRange<Int>, step: Int, enabled: Bool) -> some View {
        VStack(spacing: 6) {
            Text(title).font(.system(size: 13)).foregroundStyle(Theme.subtext)
            Text("\(value.wrappedValue)").font(.system(size: 22, weight: .bold, design: .rounded)).foregroundStyle(Theme.text)
            Stepper(title, value: value, in: range, step: step).labelsHidden().disabled(!enabled)
        }
        .frame(maxWidth: .infinity)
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
    private var records: some View {
        NavigationStack {
            List {
                if todayRecords.isEmpty { Text("今天还没有专注记录").foregroundStyle(Theme.subtext) }
                ForEach(todayRecords) { record in
                    HStack {
                        let title = record.parsedLog.eventTitle
                        Text(title.isEmpty ? "专注" : title)
                        Spacer()
                        Text("\(Int(record.minutes)) 分钟 · \(record.goodCount > 0 ? "完成" : "中断")")
                            .font(.system(size: 13)).foregroundStyle(Theme.subtext)
                    }
                }
            }
            .navigationTitle("今日专注记录").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("完成") { showRecords = false } } }
        }
        .presentationDetents([.medium, .large])
    }
}
