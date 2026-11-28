import Foundation
// MARK: - 导入来源的同步周期（每个来源单独设置）
enum ImportSyncPeriod: Hashable, Sendable {
    /// 只在点「立即同步」时同步。
    case manual
    /// 导入一次后不再自动同步。
    case once
    /// 每隔 n 分钟自动同步。
    case every(Int)
    /// 存进数据库的编码：manual = 0，once = -1，every(n) = n 分钟。
    var code: Int {
        switch self {
        case .manual: return 0
        case .once: return -1
        case .every(let minutes): return minutes
        }
    }
    init?(code: Int) {
        switch code {
        case 0: self = .manual
        case -1: self = .once
        case let minutes where minutes > 0: self = .every(minutes)
        default: return nil
        }
    }
    var title: String {
        switch self {
        case .manual: return "仅手动"
        case .once: return "一次性"
        case .every(let minutes): return Self.minutesTitle(minutes)
        }
    }
    /// 「15 分钟」「3 小时」「每天」
    static func minutesTitle(_ minutes: Int) -> String {
        if minutes == 1440 { return "每天" }
        if minutes % 60 == 0 { return "\(minutes / 60) 小时" }
        return "\(minutes) 分钟"
    }
    static let choices: [ImportSyncPeriod] = [.manual, .once, .every(15), .every(30), .every(60), .every(180),
                                              .every(360), .every(1440)]
    /// 给 ImportPeriodPicker 用的说明。
    var caption: String {
        switch self {
        case .manual: return "不会自动同步，需要时点「立即同步」"
        case .once: return "导入一次后不再自动同步；之后仍可手动同步"
        case .every(let minutes):
            return minutes == 1440 ? "每天自动同步一次" : "每 \(Self.minutesTitle(minutes))自动同步一次"
        }
    }
}
/// 按来源的调度判断（纯函数，便于测试）。
enum ImportSchedule {
    /// 自动同步间隔（分钟）；nil 表示不自动同步。period 为空的旧来源沿用 defaultMinutes。
    static func effectiveMinutes(_ source: ImportSource, defaultMinutes: Int) -> Int? {
        switch source.period {
        case .manual, .once: return nil
        case .every(let minutes): return minutes
        case nil: return defaultMinutes > 0 ? defaultMinutes : nil
        }
    }
    /// 现在是否该自动同步这个来源。
    static func isDue(_ source: ImportSource, now: Date, defaultMinutes: Int) -> Bool {
        guard source.kind.syncs, source.enabled else { return false }
        if let retry = source.retryAt, retry > now { return false }
        if source.period == .once {
            // 首次导入由添加队列驱动；这里只负责首次导入失败后的重试。
            return source.completedAt == nil && source.lastSyncAt == nil && source.retryAt != nil
        }
        guard let minutes = effectiveMinutes(source, defaultMinutes: defaultMinutes) else { return false }
        guard let last = source.lastSyncAt else { return true }
        return now.timeIntervalSince(last) >= Double(minutes) * 60
    }
    /// 本轮该自动同步的来源；还在导入队列里排队的来源交给队列，不在这里重复同步。
    static func dueSources(_ sources: [ImportSource], now: Date, defaultMinutes: Int,
                           queued: (String) -> Bool) -> [ImportSource] {
        sources.filter { !queued($0.id) && isDue($0, now: now, defaultMinutes: defaultMinutes) }
    }
    /// 失败退避的基础间隔（分钟）：周期来源用自己的周期；一次性来源首次导入失败按 30 分钟；
    /// 仅手动和旧来源默认为「仅手动」时返回 0（由 ImportBackoff 取最小 5 分钟）。
    static func retryInterval(_ source: ImportSource, defaultMinutes: Int) -> Int {
        switch source.period {
        case .once: return 30
        default: return effectiveMinutes(source, defaultMinutes: defaultMinutes) ?? 0
        }
    }
    /// 来源行里显示的同步周期。
    static func periodText(_ source: ImportSource, defaultMinutes: Int) -> String {
        guard source.kind.syncs else { return "文件导入 · 不自动同步" }
        switch source.period {
        case .manual: return "仅手动"
        case .once: return source.completedAt != nil ? "一次性 · 已完成，不再自动同步" : "一次性 · 等待首次导入"
        case .every(let minutes): return minutes == 1440 ? "每天" : "每 \(ImportSyncPeriod.minutesTitle(minutes))"
        case nil:
            let base = defaultMinutes > 0 ? "每 \(ImportSyncPeriod.minutesTitle(defaultMinutes))" : "仅手动"
            return defaultMinutes == 1440 ? "跟随默认（每天）" : "跟随默认（\(base)）"
        }
    }
    /// 改周期：一次性 → 其他清除完成标记；改成一次性且已同步过则记为已完成。
    static func apply(_ period: ImportSyncPeriod, to source: inout ImportSource) {
        let wasOnce = source.period == .once
        source.period = period
        if period == .once {
            if source.completedAt == nil { source.completedAt = source.lastSyncAt }
        } else if wasOnce || source.completedAt != nil {
            source.completedAt = nil
        }
    }
}
