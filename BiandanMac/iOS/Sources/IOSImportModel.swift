import Foundation
/// 设置里「导入日程」的纯逻辑：来源类型、向导步骤、来源行的文字和状态。视图只负责渲染，方便测试。
enum IOSImportKind: String, CaseIterable, Identifiable {
    case url, caldav, system, file
    var id: String { rawValue }
    var title: String {
        switch self {
        case .url: return "URL 订阅"
        case .caldav: return "CalDAV"
        case .system: return "系统日历"
        case .file: return "ICS 文件"
        }
    }
    var subtitle: String {
        switch self {
        case .url: return "webcal:// 或 https:// 的 .ics 地址，按周期自动更新"
        case .caldav: return "钉钉、飞书、iCloud 等 CalDAV 服务，密码存在钥匙串"
        case .system: return "读取这台设备「设置 → 日历」里账户的日历"
        case .file: return "从「文件」里选一个 .ics，只导入一次"
        }
    }
    var icon: String {
        switch self {
        case .url: return "link"
        case .caldav: return "server.rack"
        case .system: return "calendar.badge.plus"
        case .file: return "doc.badge.plus"
        }
    }
    /// 需要同步周期的类型（文件只导入一次）。
    var hasPeriod: Bool { self != .file }
    /// 共享的 ImportSource.Kind.title 把 .system 叫「邮箱账户」（macOS 文案）；iOS 显示「系统日历」。
    static func label(_ kind: ImportSource.Kind) -> String {
        switch kind {
        case .system: return "系统日历"
        default: return kind.title
        }
    }
}
/// 添加向导的步骤。
enum IOSImportStep: Equatable {
    case urlAddress, urlPeriod, caldavAccount, caldavCalendars, systemCalendars
    /// 每种来源的步骤序列；文件走 fileImporter，不进向导。
    static func steps(for kind: IOSImportKind) -> [IOSImportStep] {
        switch kind {
        case .url: return [.urlAddress, .urlPeriod]
        case .caldav: return [.caldavAccount, .caldavCalendars]
        case .system: return [.systemCalendars]
        case .file: return []
        }
    }
    var title: String {
        switch self {
        case .urlAddress: return "订阅地址"
        case .urlPeriod: return "同步周期"
        case .caldavAccount: return "CalDAV 账户"
        case .caldavCalendars: return "选择日历"
        case .systemCalendars: return "系统日历"
        }
    }
    func next(in kind: IOSImportKind) -> IOSImportStep? {
        let all = Self.steps(for: kind)
        guard let index = all.firstIndex(of: self), index + 1 < all.count else { return nil }
        return all[index + 1]
    }
    func previous(in kind: IOSImportKind) -> IOSImportStep? {
        let all = Self.steps(for: kind)
        guard let index = all.firstIndex(of: self), index > 0 else { return nil }
        return all[index - 1]
    }
    /// 最后一步的按钮写「添加」，其余写「下一步」或「连接」。
    func isLast(in kind: IOSImportKind) -> Bool { next(in: kind) == nil }
}
enum IOSImportRules {
    /// 订阅地址可用：webcal / https / 只填域名都能解析。
    static func urlValid(_ text: String) -> Bool { ICSSubscription.url(text) != nil }
    /// 名称留空时用地址的域名。
    static func defaultName(forAddress text: String) -> String {
        ICSSubscription.url(text)?.host ?? "订阅日历"
    }
    static func canConnectCalDAV(server: String, username: String, password: String) -> Bool {
        CalDAVClient.serverURL(server) != nil
            && !username.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && !password.isEmpty
    }
    static func canAdvance(_ step: IOSImportStep, address: String, server: String, username: String, password: String,
                           pickedCalendars: Int) -> Bool {
        switch step {
        case .urlAddress: return urlValid(address)
        case .urlPeriod: return urlValid(address)
        case .caldavAccount: return canConnectCalDAV(server: server, username: username, password: password)
        case .caldavCalendars, .systemCalendars: return pickedCalendars > 0
        }
    }
    static func primaryTitle(_ step: IOSImportStep, kind: IOSImportKind, picked: Int) -> String {
        switch step {
        case .caldavAccount: return "连接"
        case .urlAddress: return "下一步"
        case .urlPeriod: return "添加订阅"
        case .caldavCalendars, .systemCalendars: return picked == 0 ? "请选择日历" : "添加（\(picked) 个日历）"
        }
    }
    /// 来源总数文字，设置行右侧用。
    static func hubDetail(_ count: Int) -> String { count == 0 ? "未添加" : "\(count) 个来源" }
    static let autoSyncFootnote = "iOS 在 App 打开时按各来源周期补同步；App 不在前台时不会自动同步。"
    static let onceFootnote = "「一次性」导入一次后不再自动同步，之后仍可手动同步。"
    /// 来源列表：未暂停的在前，同组按名称。
    static func sorted(_ sources: [ImportSource]) -> [ImportSource] {
        sources.sorted {
            if $0.enabled != $1.enabled { return $0.enabled }
            return $0.name.localizedStandardCompare($1.name) == .orderedAscending
        }
    }
}
/// 一行来源要显示的文字，由来源数据算出。
struct IOSImportRowInfo: Equatable {
    enum Tag: Equatable { case completed, paused, autoPaused }
    var name: String
    var kindLabel: String
    var icon: String
    var categoryName: String
    var periodText: String
    var syncText: String
    var tag: Tag?
    var problem: String?
    var canSync: Bool
    static func make(_ source: ImportSource, categoryName: String?, defaultMinutes: Int, error: String?,
                     now: Date = Date(), format: (Date) -> String) -> IOSImportRowInfo {
        var tag: Tag?
        if source.kind.syncs, source.period == .once, source.completedAt != nil { tag = .completed }
        if source.kind.syncs, !source.enabled { tag = source.autoPaused ? .autoPaused : .paused }
        var problem: String?
        if let error = error ?? source.lastError {
            problem = source.failures > 1 ? "已连续失败 \(source.failures) 次：\(error)" : "上次同步失败：\(error)"
            if source.enabled, source.failures >= ImportBackoff.slowDownAfter, let retry = source.retryAt, retry > now {
                problem! += "（自动同步已放慢，\(format(retry)) 后再试）"
            }
        }
        return IOSImportRowInfo(
            name: source.name, kindLabel: IOSImportKind.label(source.kind), icon: source.kind.icon,
            categoryName: categoryName ?? "已删除",
            periodText: ImportSchedule.periodText(source, defaultMinutes: defaultMinutes),
            syncText: source.lastSyncAt.map(format).map { "\($0) · \(source.lastCount) 条" } ?? "还没同步",
            tag: tag, problem: problem, canSync: source.kind.syncs)
    }
}
extension IOSImportRowInfo.Tag {
    var text: String {
        switch self {
        case .completed: return "已完成"
        case .paused: return "已暂停"
        case .autoPaused: return "失败过多 · 已暂停"
        }
    }
}
