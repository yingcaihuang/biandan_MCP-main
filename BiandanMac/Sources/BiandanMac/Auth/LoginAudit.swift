import Foundation

// MARK: - 登录审计
//
// 最近 20 次登录（设置 → 账户 → 最近登录）：时间、结果、出口 IP、实际连到的华为授权服务器和同步服务器，
// 每个 IP 附离线归属地（IPRegion）。只存在本机 Application Support/BiandanMac/login-audit.json，
// 不含令牌、授权码和日程内容；退出登录也不清，方便事后查看和审计。

/// 一个 IP 和它的归属地（记录时查好，之后换了 IP 库也不变）。
struct AuditAddress: Codable, Equatable, Sendable {
    var ip: String
    var region: String

    static func lookup(_ ip: String) -> AuditAddress {
        AuditAddress(ip: ip, region: IPRegion.describe(ip))
    }

    var text: String { "\(ip)（\(region)）" }
}

enum LoginOutcome: String, Codable, Sendable {
    case pending, success, syncFailed, failed, cancelled, abandoned

    var title: String {
        switch self {
        case .pending: return "进行中"
        case .success: return "成功"
        case .syncFailed: return "已登录，首次同步失败"
        case .failed: return "失败"
        case .cancelled: return "已取消"
        case .abandoned: return "没有完成"
        }
    }
}

struct LoginAuditEntry: Codable, Identifiable, Equatable, Sendable {
    var id = UUID()
    var startedAt: Date
    var finishedAt: Date?
    var outcome: LoginOutcome = .pending
    /// 失败在第几步（3 换取令牌，4 首次同步）。
    var failedStep: Int?
    var error: String?
    /// 华为账号昵称（登录成功后才有）。
    var account: String?
    var appVersion: String?
    var system: String?
    /// 第一块已连接的网卡，例如「en0（Wi‑Fi 或有线）：192.168.5.14（局域网）」。
    var network: String?
    /// 访问华为授权服务器实际走的代理，「直连」或代理地址。
    var proxy: String?
    var egressV4: AuditAddress?
    var egressV6: AuditAddress?
    var oauthServer: AuditAddress?
    var syncServer: AuditAddress?

    /// 优先 IPv4。
    var egress: AuditAddress? { egressV4 ?? egressV6 }
    var duration: TimeInterval? { finishedAt.map { max($0.timeIntervalSince(startedAt), 0) } }

    static func begin(at date: Date = Date()) -> LoginAuditEntry {
        let info = Bundle.main.infoDictionary ?? [:]
        let version = info["CFBundleShortVersionString"] as? String ?? "开发版"
        let build = info["CFBundleVersion"] as? String ?? "-"
        #if os(macOS)
        let platform = "macOS"
        #else
        let platform = "iOS"
        #endif
        let os = ProcessInfo.processInfo.operatingSystemVersion
        return LoginAuditEntry(startedAt: date, appVersion: "\(version)（\(build)）",
                               system: "\(platform) \(os.majorVersion).\(os.minorVersion).\(os.patchVersion)")
    }

    mutating func finish(_ outcome: LoginOutcome, error: String? = nil, step: Int? = nil, at date: Date = Date()) {
        self.outcome = outcome
        self.error = error.map { String($0.prefix(300)) }
        failedStep = step
        finishedAt = date
    }

    /// 第一块已连接的网卡（去掉开头的「网卡 」）。
    static func currentNetwork() -> String? {
        guard let first = NetworkDiagnostics.interfaces().first, first.hasPrefix("网卡 ") else { return nil }
        return String(first.dropFirst(3))
    }
}

// MARK: - 实际连到的服务器

/// 每个请求结束时按域名记下这次实际连到的服务器 IP（TransferTrace.report），登录记录从这里取。
final class ServerAddressBook: @unchecked Sendable {
    static let shared = ServerAddressBook()
    private let lock = NSLock()
    private var addresses: [String: String] = [:]

    func note(host: String, ip: String) {
        lock.lock()
        addresses[host.lowercased()] = ip
        lock.unlock()
    }

    func ip(for host: String?) -> String? {
        guard let host else { return nil }
        lock.lock()
        defer { lock.unlock() }
        return addresses[host.lowercased()]
    }

    func address(for host: String?) -> AuditAddress? {
        ip(for: host).map(AuditAddress.lookup)
    }

    func reset() {
        lock.lock()
        addresses.removeAll()
        lock.unlock()
    }
}

// MARK: - 本机存储

final class LoginAuditStore: @unchecked Sendable {
    static let limit = 20
    static let shared = LoginAuditStore(url: AppPaths.supportDirectory()?.appendingPathComponent("login-audit.json"))

    private let url: URL?
    private let lock = NSLock()
    /// url 为 nil 时（取不到数据目录、单元测试）只放在内存里。
    private var memory: [LoginAuditEntry] = []

    init(url: URL?) {
        self.url = url
    }

    /// 新的在前，最多 limit 条。
    func load() -> [LoginAuditEntry] {
        lock.lock()
        defer { lock.unlock() }
        return readLocked()
    }

    /// 按 ID 更新，没有就新增；超过 limit 时去掉最旧的。
    func upsert(_ entry: LoginAuditEntry) {
        lock.lock()
        defer { lock.unlock() }
        var all = readLocked()
        if let index = all.firstIndex(where: { $0.id == entry.id }) {
            all[index] = entry
        } else {
            all.append(entry)
        }
        writeLocked(all)
    }

    /// 新一次登录开始时：之前停在「进行中」的（换了一次登录、App 中途退出）改成「没有完成」。
    func markAbandoned(except id: UUID) {
        lock.lock()
        defer { lock.unlock() }
        var all = readLocked()
        var changed = false
        for index in all.indices where all[index].id != id && all[index].outcome == .pending {
            all[index].outcome = .abandoned
            changed = true
        }
        if changed { writeLocked(all) }
    }

    private static let encoder: JSONEncoder = {
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .iso8601
        encoder.outputFormatting = [.prettyPrinted, .sortedKeys]
        return encoder
    }()

    private static let decoder: JSONDecoder = {
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        return decoder
    }()

    /// 只在持锁时调用。
    private func readLocked() -> [LoginAuditEntry] {
        guard let url else { return memory }
        guard let data = try? Data(contentsOf: url),
              let entries = try? Self.decoder.decode([LoginAuditEntry].self, from: data) else { return [] }
        return Self.normalized(entries)
    }

    /// 只在持锁时调用。
    private func writeLocked(_ entries: [LoginAuditEntry]) {
        let kept = Self.normalized(entries)
        guard let url else {
            memory = kept
            return
        }
        guard let data = try? Self.encoder.encode(kept) else { return }
        try? data.write(to: url, options: [.atomic])
        // 只有本机用户能读。
        try? FileManager.default.setAttributes([.posixPermissions: 0o600], ofItemAtPath: url.path)
    }

    static func normalized(_ entries: [LoginAuditEntry]) -> [LoginAuditEntry] {
        Array(entries.sorted { $0.startedAt > $1.startedAt }.prefix(limit))
    }
}

// MARK: - 一次登录的记录器

/// 登录过程中逐步补全一条记录（出口 IP 在后台查，可能比登录结果晚到），每次改动立刻写盘。
final class LoginAuditRecorder: @unchecked Sendable {
    private let lock = NSLock()
    private var entry: LoginAuditEntry
    private let store: LoginAuditStore
    private let onChange: @Sendable () -> Void

    init(store: LoginAuditStore = .shared, at date: Date = Date(), onChange: @escaping @Sendable () -> Void = {}) {
        self.store = store
        self.onChange = onChange
        entry = LoginAuditEntry.begin(at: date)
        store.upsert(entry)
        store.markAbandoned(except: entry.id)
        onChange()
    }

    var current: LoginAuditEntry {
        lock.lock()
        defer { lock.unlock() }
        return entry
    }

    func update(_ change: (inout LoginAuditEntry) -> Void) {
        lock.lock()
        change(&entry)
        let copy = entry
        lock.unlock()
        store.upsert(copy)
        onChange()
    }
}

// MARK: - 显示和导出

enum LoginAuditPresentation {
    static let rowFormatter: DateFormatter = {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "zh_CN")
        formatter.dateFormat = "M月d日 EEE HH:mm"
        return formatter
    }()

    static let fullFormatter: DateFormatter = {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.dateFormat = "yyyy-MM-dd HH:mm:ss"
        return formatter
    }()

    /// 「进行中」只属于正在进行的那一次；其余停在进行中的都是没有完成。
    static func outcome(_ entry: LoginAuditEntry, active: Bool) -> LoginOutcome {
        entry.outcome == .pending && !active ? .abandoned : entry.outcome
    }

    static func duration(_ seconds: TimeInterval) -> String {
        let total = Int(seconds.rounded())
        if total < 60 { return "\(total) 秒" }
        return "\(total / 60) 分 \(total % 60) 秒"
    }

    /// 出口归属地和更早一次登录（有出口 IP 的那次）不一样的记录。entries 新的在前。
    static func locationChanged(_ entries: [LoginAuditEntry]) -> Set<UUID> {
        var result = Set<UUID>()
        for (index, entry) in entries.enumerated() {
            guard let region = entry.egress?.region else { continue }
            let older = entries[(index + 1)...].first { $0.egress != nil }
            if let previous = older?.egress?.region, previous != region { result.insert(entry.id) }
        }
        return result
    }

    /// 列表里一行的第二行文字。
    static func summary(_ entry: LoginAuditEntry, outcome: LoginOutcome) -> String {
        if outcome == .failed || outcome == .syncFailed, let error = entry.error {
            return (entry.failedStep.map { "第 \($0) 步：" } ?? "") + error
        }
        var parts: [String] = []
        if let egress = entry.egress {
            parts.append("出口 \(egress.ip) · \(egress.region)")
        } else {
            parts.append("出口 IP 没有拿到")
        }
        if let account = entry.account { parts.append("账号 \(account)") }
        return parts.joined(separator: " · ")
    }

    /// 展开后的明细（标签, 内容）。
    static func details(_ entry: LoginAuditEntry, outcome: LoginOutcome) -> [(label: String, value: String)] {
        var rows: [(String, String)] = []
        var result = outcome.title
        if let step = entry.failedStep, outcome == .failed || outcome == .syncFailed { result += "（第 \(step) 步）" }
        rows.append(("结果", result))
        if let error = entry.error { rows.append(("错误", error)) }
        if let account = entry.account { rows.append(("账号", account)) }
        var time = "开始 " + fullFormatter.string(from: entry.startedAt)
        if let end = entry.finishedAt, let took = entry.duration {
            time += " · 结束 " + fullFormatter.string(from: end) + " · 用时 " + duration(took)
        }
        rows.append(("时间", time))
        rows.append(("出口 IPv4", entry.egressV4?.text ?? "没有拿到"))
        rows.append(("出口 IPv6", entry.egressV6?.text ?? "没有拿到"))
        rows.append(("授权服务器", entry.oauthServer?.text ?? "没有连上"))
        if let sync = entry.syncServer { rows.append(("同步服务器", sync.text)) }
        if let network = entry.network { rows.append(("网卡", network)) }
        if let proxy = entry.proxy { rows.append(("代理", proxy)) }
        let version = [entry.appVersion.map { "便单 " + $0 }, entry.system].compactMap { $0 }.joined(separator: " · ")
        if !version.isEmpty { rows.append(("版本", version)) }
        return rows
    }

    /// 「复制全部」的文字。
    static func report(_ entries: [LoginAuditEntry], activeID: UUID?, now: Date = Date()) -> String {
        var lines = ["便单登录记录（最近 \(entries.count) 次，导出于 \(fullFormatter.string(from: now))）"]
        let changed = locationChanged(entries)
        for entry in entries {
            let outcome = outcome(entry, active: entry.id == activeID)
            lines.append("")
            lines.append(fullFormatter.string(from: entry.startedAt) + " · " + outcome.title
                         + (changed.contains(entry.id) ? " · 出口归属地变化" : ""))
            for row in details(entry, outcome: outcome) where row.label != "结果" {
                lines.append("  \(row.label)：\(row.value)")
            }
        }
        return lines.joined(separator: "\n")
    }
}

@MainActor
extension AppModel {
    func reloadLoginAudit() {
        loginAudit = LoginAuditStore.shared.load()
    }
}
