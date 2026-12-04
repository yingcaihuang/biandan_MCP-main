#if canImport(AppKit)
import AppKit
#elseif canImport(UIKit)
import UIKit
#endif
import SwiftUI

// MARK: - 设置 → 账户 → 最近登录
//
// 最近 20 次登录，一行一次：结果图标 + 时间 + 结果标签（出口归属地和上次不同时多一个橙色标签）+ 出口 IP 和归属地。
// 点一行展开明细（IP 可以选中复制），底部「复制全部」。遵循 DESIGN.md：白卡片、细分隔线、主题按钮，动画走 Motion。

struct LoginAuditSection: View {
    @Environment(AppModel.self) private var model
    @State private var expanded: Set<UUID> = []
    @State private var copied = false

    var body: some View {
        let entries = model.loginAudit
        let changed = LoginAuditPresentation.locationChanged(entries)
        VStack(spacing: 0) {
            if entries.isEmpty {
                HStack(spacing: 10) {
                    Image(systemName: "clock.badge.questionmark")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(Theme.subtext)
                    Text("还没有登录记录。下次登录起，这里会记下时间、结果、出口 IP 和连到的华为服务器。")
                        .font(.system(size: 12))
                        .foregroundStyle(Theme.subtext)
                        .fixedSize(horizontal: false, vertical: true)
                    Spacer(minLength: 0)
                }
                .padding(14)
            } else {
                ForEach(Array(entries.enumerated()), id: \.element.id) { index, entry in
                    if index > 0 {
                        Rectangle().fill(auditDivider).frame(height: 1).padding(.leading, 50)
                    }
                    LoginAuditRow(entry: entry,
                                  outcome: LoginAuditPresentation.outcome(entry, active: entry.id == model.activeLoginAuditID),
                                  locationChanged: changed.contains(entry.id),
                                  expanded: expanded.contains(entry.id)) {
                        withMotion(.easeInOut(0.15)) {
                            if expanded.contains(entry.id) { expanded.remove(entry.id) } else { expanded.insert(entry.id) }
                        }
                    }
                }
            }
            Rectangle().fill(auditDivider).frame(height: 1)
            HStack(spacing: 10) {
                Image(systemName: "lock.fill")
                    .font(.system(size: 10, weight: .semibold))
                    .foregroundStyle(Theme.fieldName)
                Text(verbatim: "只保存在这台 Mac，最多 \(LoginAuditStore.limit) 次，不含令牌；归属地来自内置 IP 库")
                    .font(.system(size: 10.5))
                    .foregroundStyle(Theme.fieldName)
                    .lineLimit(1)
                    .minimumScaleFactor(0.85)
                Spacer(minLength: 6)
                Button(copied ? "已复制" : "复制全部") { copy(entries) }
                    .buttonStyle(.themed)
                    .disabled(entries.isEmpty)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
        }
        .themedCard()
        .onAppear { model.reloadLoginAudit() }
    }

    private func copy(_ entries: [LoginAuditEntry]) {
        let text = LoginAuditPresentation.report(entries, activeID: model.activeLoginAuditID)
        #if canImport(AppKit)
        NSPasteboard.general.clearContents()
        NSPasteboard.general.setString(text, forType: .string)
        #elseif canImport(UIKit)
        UIPasteboard.general.string = text
        #endif
        copied = true
        Task {
            try? await Task.sleep(for: .seconds(1.5))
            copied = false
        }
    }
}

private let auditDivider = Color(hex: 0xF0EADD)

private extension LoginOutcome {
    var icon: String {
        switch self {
        case .pending: return "ellipsis"
        case .success: return "checkmark"
        case .syncFailed: return "exclamationmark"
        case .failed: return "xmark"
        case .cancelled: return "minus"
        case .abandoned: return "questionmark"
        }
    }

    var tint: Color {
        switch self {
        case .pending: return Color(hex: 0xD9A800)
        case .success: return Theme.done
        case .syncFailed: return Color(hex: 0xE8890C)
        case .failed: return Theme.overdue
        case .cancelled: return Theme.subtext
        case .abandoned: return Theme.fieldName
        }
    }
}

private struct LoginAuditRow: View {
    let entry: LoginAuditEntry
    let outcome: LoginOutcome
    let locationChanged: Bool
    let expanded: Bool
    let toggle: () -> Void
    @State private var hovering = false

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Button(action: toggle) {
                HStack(alignment: .top, spacing: 10) {
                    Circle()
                        .fill(outcome.tint.opacity(0.15))
                        .frame(width: 26, height: 26)
                        .overlay(Image(systemName: outcome.icon)
                            .font(.system(size: 11, weight: .bold))
                            .foregroundStyle(outcome.tint))
                    VStack(alignment: .leading, spacing: 4) {
                        HStack(spacing: 6) {
                            Text(verbatim: LoginAuditPresentation.rowFormatter.string(from: entry.startedAt))
                                .font(.system(size: 13, weight: .bold))
                                .foregroundStyle(Theme.text)
                            pill(outcome.title, tint: outcome.tint)
                            if locationChanged {
                                pill("出口归属地变化", tint: Color(hex: 0xE8890C))
                            }
                            Spacer(minLength: 6)
                            if let took = entry.duration {
                                Text(verbatim: LoginAuditPresentation.duration(took))
                                    .font(.system(size: 11))
                                    .monospacedDigit()
                                    .foregroundStyle(Theme.subtext)
                            }
                            Image(systemName: "chevron.right")
                                .font(.system(size: 10, weight: .bold))
                                .foregroundStyle(Theme.fieldName)
                                .rotationEffect(.degrees(expanded ? 90 : 0))
                                .motionAnimation(.easeOut(0.12), value: expanded)
                        }
                        Text(verbatim: LoginAuditPresentation.summary(entry, outcome: outcome))
                            .font(.system(size: 11.5))
                            .foregroundStyle(outcome == .failed ? Theme.overdue : Theme.subtext)
                            .lineLimit(1)
                            .truncationMode(.middle)
                    }
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)

            if expanded {
                VStack(alignment: .leading, spacing: 5) {
                    ForEach(Array(LoginAuditPresentation.details(entry, outcome: outcome).enumerated()), id: \.offset) { _, row in
                        HStack(alignment: .firstTextBaseline, spacing: 10) {
                            Text(verbatim: row.label)
                                .font(.system(size: 11))
                                .foregroundStyle(Theme.fieldName)
                                .frame(width: 66, alignment: .leading)
                            Text(verbatim: row.value)
                                .font(.system(size: 11.5))
                                .foregroundStyle(row.label == "错误" ? Theme.overdue : Theme.text)
                                .textSelection(.enabled)
                                .fixedSize(horizontal: false, vertical: true)
                            Spacer(minLength: 0)
                        }
                    }
                }
                .padding(10)
                .background(RoundedRectangle(cornerRadius: 8, style: .continuous).fill(Theme.panel))
                .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).stroke(Theme.line))
                .padding(.leading, 36)
                .motionTransition(.opacity)
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .background(hovering && !expanded ? Theme.accent.opacity(0.06) : Color.clear)
        .onHover { hovering = $0 }
    }

    private func pill(_ text: String, tint: Color) -> some View {
        Text(verbatim: text)
            .font(.system(size: 10.5, weight: .semibold))
            .foregroundStyle(tint)
            .padding(.horizontal, 7)
            .padding(.vertical, 2)
            .background(Capsule().fill(tint.opacity(0.13)))
    }
}
