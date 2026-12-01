import SwiftUI

// MARK: - iOS 完成圆圈（P4）
//
// 待办卡片、四象限、打卡页共用：按下时缩小再弹回（「卡片弹簧手感」）；
// 点完成时圆点或对勾从小弹到正常大小（「完整」档还会冒一圈小光点、轻震），停一下再真正完成。
// 撤销完成、恢复不播放；批量、撤销、同步带来的变化不走这里。规则和 Mac 的 OccurrenceCard.tapCircle 一致。

/// 圆圈的样子。
enum IOSCompletionCircleStyle {
    /// 空心圆环，完成后中间填一个实心圆点（待办卡片、四象限）。
    case ring(lineWidth: CGFloat, inset: CGFloat)
    /// SF Symbol：未完成「circle」，完成「checkmark.circle.fill」（打卡页）。
    case symbol
}

struct IOSCompletionCircle: View {
    let item: OccurrenceItem
    let tint: Color
    var size: CGFloat = 24
    var style: IOSCompletionCircleStyle = .ring(lineWidth: 2, inset: 4)
    /// 是否已完成。nil 时按 `item.status != .pending` 判断；打卡页传「今天是否已打卡」。
    var done: Bool? = nil
    var labels: (done: String, pending: String) = ("恢复为待办", "标记完成")
    /// 真正切换完成状态，例如 `{ Task { await model.toggleCompletion(item) } }`。
    let onToggle: () -> Void

    /// 点完成后、真正完成前，圆点 / 对勾弹开的进度（0…1）；nil 表示没有在播放。
    @State private var fillProgress: Double?
    /// 每次完成加一，重新播放一次小光点。
    @State private var burst = 0
    /// 正在播放完成反馈，期间再点不重复触发。
    @State private var completing = false

    private var isDone: Bool { done ?? (item.status != .pending) }

    var body: some View {
        Button(action: tap) {
            mark
                .overlay {
                    if burst > 0 {
                        CompletionBurst(colors: [tint, Theme.accent], size: size).id(burst)
                    }
                }
                .contentShape(Circle())
        }
        .buttonStyle(CirclePressStyle(active: MotionSettings.shared.cardSpringActive))
        .accessibilityLabel(isDone ? labels.done : labels.pending)
        // 状态真的变了（完成成功）再收起；写入失败、状态没变时由 tap 里的兜底收起。
        .onChange(of: item.status) { _, _ in finish() }
    }

    @ViewBuilder
    private var mark: some View {
        switch style {
        case .ring(let lineWidth, let inset):
            ZStack {
                Circle().strokeBorder(tint, lineWidth: lineWidth)
                if isDone {
                    Circle().fill(tint).padding(inset)
                } else if let fillProgress {
                    // 和完成后的样子一样，只是从小弹到正常大小，完成后不会跳一下。
                    Circle().fill(tint).padding(inset).scaleEffect(fillProgress)
                }
            }
            .frame(width: size, height: size)
        case .symbol:
            Group {
                if isDone {
                    Image(systemName: "checkmark.circle.fill")
                } else if let fillProgress {
                    Image(systemName: "checkmark.circle.fill").scaleEffect(0.6 + 0.4 * fillProgress)
                } else {
                    Image(systemName: "circle")
                }
            }
            .font(.system(size: size))
            .foregroundStyle(tint)
            .frame(width: size + 4, height: size + 4)
        }
    }

    private func tap() {
        guard !completing else { return }
        let motion = MotionSettings.shared
        // 打卡页「今天已打卡」时视为撤销，不播放。
        let status: OccurrenceStatus = isDone ? .completed : item.status
        let feedback = CompletionFeedback.mode(level: motion.effectiveLevel, celebrate: motion.celebrate, status: status)
        guard feedback != .none else {
            onToggle()
            return
        }
        completing = true
        withoutMotion { fillProgress = feedback == .full ? 0.2 : 1 }
        if feedback == .full { IOSHaptics.success() }
        Task { @MainActor in
            if feedback == .full {
                try? await Task.sleep(for: .milliseconds(16))
                withMotion(.bouncy) { fillProgress = 1 }
                burst += 1
            }
            try? await Task.sleep(for: feedback.delay)
            onToggle()
            // 兜底：1.5 秒后状态还没变（例如写入失败），直接收起，不再播放第二次。
            try? await Task.sleep(for: .seconds(1.5))
            finish()
        }
    }

    private func finish() {
        guard completing || fillProgress != nil else { return }
        withoutMotion {
            fillProgress = nil
            burst = 0
        }
        completing = false
    }
}
