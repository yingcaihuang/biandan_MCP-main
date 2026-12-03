import Foundation

/// 登录进度。浏览器回调页轮询它，实时显示第 3、4 步和「详细过程」。
/// 只含状态、说明、条数和诊断日志，不含任何凭据（令牌一类的长串在写进日志前已隐藏）。
final class LoginProgress: @unchecked Sendable {
    enum Phase: String, CaseIterable, Sendable {
        case exchanging, syncing, done, failed

        var title: String {
            switch self {
            case .exchanging: return "换取令牌"
            case .syncing: return "首次同步"
            case .done: return "完成"
            case .failed: return "失败"
            }
        }
    }

    struct Counts: Sendable, Equatable {
        var lists = 0
        var tasks = 0
        var occurrences = 0
        var focus = 0
    }

    struct Snapshot: Sendable, Equatable {
        var phase: Phase
        var detail: String
        var counts: Counts?
        var error: String?
        /// 失败发生在第几步（3 换取令牌，4 首次同步）。
        var failedStep: Int?
        /// 详细过程：每行带时间和距登录开始的秒数，回调页里可以复制出来发给开发者排查。
        var log: [String] = []

        static let initial = Snapshot(phase: .exchanging, detail: "正在用授权码换取华为令牌…",
                                      counts: nil, error: nil, failedStep: nil)

        var isFinal: Bool { phase == .done || phase == .failed }
    }

    /// 详细过程最多保留的行数：超出时保留开头的环境信息和最近的记录，中间省略。
    static let maxLogLines = 1500
    private static let keptHead = 120

    private static let stampFormatter: DateFormatter = {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.dateFormat = "HH:mm:ss.SSS"
        return formatter
    }()

    private let lock = NSLock()
    private var state = Snapshot.initial
    private var lines: [String] = []
    private var dropped = 0
    private let started = Date()

    var snapshot: Snapshot {
        lock.lock()
        defer { lock.unlock() }
        var s = state
        s.log = currentLog()
        return s
    }

    /// 更新进度；进入完成或失败后不再被覆盖（迟到的同步进度消息会被忽略）。
    /// 阶段变化记进详细过程；同步中逐页的条数变化不记（每个请求另有一行）。
    func update(_ phase: Phase, detail: String, counts: Counts? = nil, error: String? = nil) {
        lock.lock()
        defer { lock.unlock() }
        guard !state.isFinal else { return }
        let failedStep: Int? = phase == .failed ? (state.phase == .syncing ? 4 : 3) : nil
        let changed = phase != state.phase || (phase != .syncing && detail != state.detail)
        state = Snapshot(phase: phase, detail: detail, counts: counts, error: error, failedStep: failedStep)
        if changed {
            var line = "【\(phase.title)】\(detail)"
            if let error { line += "；错误：\(error)" }
            if failedStep != nil { line += "（第 \(failedStep ?? 0) 步）" }
            append(line)
        }
    }

    /// 追加一段详细过程，可以有多行。进入完成或失败后仍然记录，回调页结束后会再取一次。
    func log(_ text: String) {
        lock.lock()
        defer { lock.unlock() }
        append(text)
    }

    /// 只在持锁时调用。
    private func append(_ text: String) {
        let now = Date()
        let stamp = Self.stampFormatter.string(from: now)
        let elapsed = String(format: "+%.1fs", now.timeIntervalSince(started))
        for (index, part) in text.split(separator: "\n", omittingEmptySubsequences: false).enumerated() {
            lines.append(index == 0 ? "\(stamp) \(elapsed)  \(part)" : "    \(part)")
        }
        while lines.count > Self.maxLogLines {
            lines.remove(at: Self.keptHead)
            dropped += 1
        }
    }

    /// 只在持锁时调用。
    private func currentLog() -> [String] {
        guard dropped > 0 else { return lines }
        var out = lines
        out.insert("……中间省略了 \(dropped) 行……", at: min(Self.keptHead, out.count))
        return out
    }

    func json() -> Data {
        let s = snapshot
        var object: [String: Any] = ["phase": s.phase.rawValue, "detail": s.detail, "log": s.log]
        object["error"] = s.error ?? NSNull()
        object["failedStep"] = s.failedStep ?? NSNull()
        if let c = s.counts {
            object["counts"] = ["lists": c.lists, "tasks": c.tasks, "occurrences": c.occurrences, "focus": c.focus]
        } else {
            object["counts"] = NSNull()
        }
        return (try? JSONSerialization.data(withJSONObject: object, options: [.withoutEscapingSlashes]))
            ?? Data("{}".utf8)
    }

    /// 详细过程的第一段：版本、系统、架构、时间、时区和语言，方便对照用户的环境。
    static func environment() -> String {
        let info = Bundle.main.infoDictionary ?? [:]
        let version = info["CFBundleShortVersionString"] as? String ?? "开发版"
        let build = info["CFBundleVersion"] as? String ?? "-"
        #if arch(arm64)
        let arch = "arm64"
        #elseif arch(x86_64)
        let arch = "x86_64"
        #else
        let arch = "未知架构"
        #endif
        #if os(macOS)
        let platform = "macOS"
        #else
        let platform = "iOS"
        #endif
        let now = ISO8601DateFormatter.string(from: Date(), timeZone: .current, formatOptions: [.withInternetDateTime])
        let language = Locale.preferredLanguages.first ?? Locale.current.identifier
        return "便单 \(version)（\(build)）· \(platform) \(ProcessInfo.processInfo.operatingSystemVersionString) · \(arch)\n"
            + "时间 \(now) · 时区 \(TimeZone.current.identifier) · 语言 \(language)"
    }
}
