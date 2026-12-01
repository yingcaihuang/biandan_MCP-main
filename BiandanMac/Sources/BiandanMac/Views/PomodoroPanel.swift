import SwiftUI

/// 工具栏的番茄钟按钮：计时中显示剩余时间，点开是番茄钟面板。
struct PomodoroToolbarButton: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        @Bindable var model = model
        Button {
            model.showPomodoro.toggle()
        } label: {
            label
        }
        .help(model.pomodoro == nil ? "番茄钟（结束后自动补记专注）" : "查看番茄钟")
        .popover(isPresented: $model.showPomodoro, arrowEdge: .bottom) {
            PomodoroPanel().environment(model)
        }
    }

    @ViewBuilder private var label: some View {
        if let session = model.pomodoro {
            TimelineView(.periodic(from: .now, by: 1)) { context in
                PomodoroToolbarLabel(session: session, now: context.date)
            }
        } else {
            Image(systemName: "timer")
        }
    }
}

struct PomodoroPanel: View {
    @Environment(AppModel.self) private var model
    @State private var linkSelected = true
    /// 点「时长」弹出暖色粒子滑杆。
    @State private var showDuration = false

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("番茄钟")
                .font(.system(size: 15, weight: .bold))
            if MotionSettings.shared.pixelCatActive {
                PomodoroCatStrip(session: model.pomodoro)
            }
            if let session = model.pomodoro {
                PomodoroRunning(session: session)
            } else {
                setup
            }
        }
        .padding(16)
        .frame(width: 300)
        .background(Theme.background)
    }

    private var setup: some View {
        @Bindable var model = model
        let item = model.selectedPendingItem
        let name: String = item.map { $0.task.taskTitle.isEmpty ? "（无标题）" : $0.task.taskTitle } ?? ""
        return VStack(alignment: .leading, spacing: 12) {
            Button { showDuration = true } label: {
                HStack(spacing: 8) {
                    Image(systemName: "timer")
                        .foregroundStyle(PomodoroWarmth.color(at: PomodoroDurationScale.position(of: model.pomodoroMinutes)))
                    Text("时长")
                        .foregroundStyle(Theme.subtext)
                    Spacer(minLength: 6)
                    Text(verbatim: "\(model.pomodoroMinutes) 分钟")
                        .font(.system(size: 13, weight: .bold))
                        .monospacedDigit()
                        .foregroundStyle(Theme.text)
                    Image(systemName: "chevron.down")
                        .font(.system(size: 10, weight: .bold))
                        .foregroundStyle(Theme.subtext)
                }
                .font(.system(size: 12.5))
                .padding(.horizontal, 10)
                .frame(height: 32)
                .background(RoundedRectangle(cornerRadius: 8, style: .continuous).fill(Theme.card))
                .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).stroke(Theme.line, lineWidth: 1))
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .help("选择专注时长")
            .popover(isPresented: $showDuration, arrowEdge: .bottom) {
                VStack(alignment: .leading, spacing: 14) {
                    Text("专注时长")
                        .font(.system(size: 13, weight: .bold))
                        .foregroundStyle(Theme.text)
                    PomodoroDurationPicker(minutes: $model.pomodoroMinutes, range: 5...180, trackHeight: 40)
                    HStack {
                        Spacer()
                        Button("好") { showDuration = false }
                            .buttonStyle(.themedPrimary)
                    }
                }
                .padding(16)
                .frame(width: 340)
                .background(Theme.background)
            }
            if item != nil {
                HStack(spacing: 8) {
                    Text(verbatim: "关联「\(name)」")
                        .font(.system(size: 12))
                        .foregroundStyle(Theme.text)
                        .lineLimit(1)
                    Spacer(minLength: 4)
                    ThemedSwitch(isOn: $linkSelected)
                }
            } else {
                Text("在列表里选中一个任务，可以把这次专注关联到它")
                    .font(.system(size: 11))
                    .foregroundStyle(Theme.subtext)
            }
            Button {
                model.startPomodoro(minutes: model.pomodoroMinutes, item: linkSelected ? item : nil)
            } label: {
                Text("开始专注").frame(maxWidth: .infinity)
            }
            .buttonStyle(.themedPrimary)
            .disabled(model.authState != .signedIn)
            Text("计时结束后会自动补记一条专注记录")
                .font(.system(size: 11))
                .foregroundStyle(Theme.fieldName)
        }
    }
}

private struct PomodoroRunning: View {
    @Environment(AppModel.self) private var model
    let session: PomodoroSession

    var body: some View {
        TimelineView(.periodic(from: .now, by: 1)) { context in
            content(now: context.date)
        }
    }

    private func content(now: Date) -> some View {
        // 和工具栏、卡片一致：圆环表示剩余比例，按 4 段配色。
        let progress = CGFloat(session.remainingFraction(at: now))
        let tint = PomodoroPalette.color(session, at: now)
        let canFinish = session.canFinishEarly(at: now)
        return VStack(spacing: 12) {
            ZStack {
                if MotionSettings.shared.pomodoroDialStyle == .classic {
                    Circle().stroke(Theme.line, lineWidth: 8)
                    Circle()
                        .trim(from: 0, to: progress)
                        .stroke(tint, style: StrokeStyle(lineWidth: 8, lineCap: .round))
                        .rotationEffect(.degrees(-90))
                } else {
                    // 液体 / 星点样式：和工具栏、卡片上的番茄钟标记是同一个组件。
                    PomodoroDial(session: session, now: now, size: 150, lineWidth: 8)
                }
                VStack(spacing: 2) {
                    Text(PomodoroSession.clock(session.remaining(at: now)))
                        .font(.system(size: 30, weight: .heavy))
                        .monospacedDigit()
                        .foregroundStyle(Theme.text)
                    Text(session.isPaused ? "已暂停" : "专注中")
                        .font(.system(size: 11))
                        .foregroundStyle(Theme.subtext)
                }
            }
            .frame(width: 150, height: 150)
            Text(session.title)
                .font(.system(size: 13, weight: .semibold))
                .lineLimit(1)
            HStack(spacing: 8) {
                Button(session.isPaused ? "继续" : "暂停") {
                    if session.isPaused { model.resumePomodoro() } else { model.pausePomodoro() }
                }
                Button("提前结束") {
                    Task { await model.finishPomodoro(completed: false) }
                }
                .disabled(!canFinish)
                .help("按已专注的分钟数补记，记为 1 个中断番茄")
                Button("放弃") { model.cancelPomodoro() }
                    .help("放弃本次计时，不记录")
            }
            .buttonStyle(.themed)
            Text(verbatim: "计划 \(session.plannedMinutes) 分钟 · 到时自动补记")
                .font(.system(size: 11))
                .foregroundStyle(Theme.fieldName)
        }
        .frame(maxWidth: .infinity)
    }
}
