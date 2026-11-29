import SwiftUI

/// 今日专注汇总：完成的颗数与总分钟数（纯计算，不含计时逻辑）。
struct IOSPomodoroTodayStats: Equatable {
    let goodCount: Int
    let minutes: Int
    init(records: [FocusRecord]) {
        goodCount = records.reduce(0) { $0 + $1.goodCount }
        minutes = Int(records.reduce(0) { $0 + $1.minutes }.rounded())
    }
    var isEmpty: Bool { goodCount == 0 && minutes == 0 }
    /// 「今日 3 颗 · 75 分钟」
    var summary: String { "今日 \(goodCount) 颗 · \(minutes) 分钟" }
}

/// 大圆环：PomodoroDial + mm:ss + 状态文字。
struct IOSPomodoroDialBlock: View {
    let session: PomodoroSession
    let now: Date
    var size: CGFloat = 150
    var clockSize: CGFloat = 34

    var body: some View {
        let state = IOSPomodoroState(session: session, now: now)
        ZStack {
            PomodoroDial(session: session, now: now, size: size, lineWidth: size * 0.075)
            VStack(spacing: 2) {
                Text(state.clock)
                    .font(.system(size: clockSize, weight: .bold, design: .rounded))
                    .monospacedDigit()
                    .foregroundStyle(Theme.text)
                    .minimumScaleFactor(0.6)
                    .lineLimit(1)
                Text(session.isPaused ? "已暂停" : "专注中")
                    .font(.system(size: 13))
                    .foregroundStyle(Theme.subtext)
            }
            .padding(size * 0.14)
        }
        .frame(width: size, height: size)
        .accessibilityElement(children: .combine)
        .accessibilityValue(state.accessibilityValue)
    }
}

/// 主按钮：橙色实心胶囊（暂停 / 继续 / 开始专注）。
struct IOSPomodoroPrimaryButton: View {
    let title: String
    var systemImage: String?
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            HStack(spacing: 6) {
                if let systemImage { Image(systemName: systemImage) }
                Text(title)
            }
            .font(.system(size: 17, weight: .semibold))
            .foregroundStyle(.white)
            .frame(maxWidth: .infinity, minHeight: 48)
            .background(Capsule().fill(IOSColors.selectedOrange))
        }
        .buttonStyle(.plain)
    }
}

/// 次按钮：描边胶囊，红色文字（结束）。
struct IOSPomodoroEndButton: View {
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            Text("结束")
                .font(.system(size: 17, weight: .semibold))
                .foregroundStyle(Color.red)
                .frame(maxWidth: .infinity, minHeight: 48)
                .overlay(Capsule().stroke(Color.red.opacity(0.55), lineWidth: 1.5))
                .contentShape(Capsule())
        }
        .buttonStyle(.plain)
    }
}

extension View {
    /// 结束确认：可提前结束并记录（满 1 分钟）、放弃不记录、取消。完成后调用 `onEnded`。
    func iosPomodoroEndConfirmation(isPresented: Binding<Bool>, model: AppModel, onEnded: @escaping () -> Void = {}) -> some View {
        confirmationDialog("结束这次专注？", isPresented: isPresented, titleVisibility: .visible) {
            if let session = model.pomodoro {
                let now = Date()
                if session.canFinishEarly(at: now) {
                    Button("提前结束并记录 \(max(Int(session.elapsed(at: now) / 60), 1)) 分钟") {
                        Task { await model.finishPomodoro(completed: false) }
                        onEnded()
                    }
                }
                Button("放弃，不记录", role: .destructive) {
                    model.cancelPomodoro()
                    onEnded()
                }
            }
            Button("取消", role: .cancel) {}
        }
    }
}
