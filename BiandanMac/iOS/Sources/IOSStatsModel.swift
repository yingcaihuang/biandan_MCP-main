import Foundation

/// 统计页的主题。习惯统计和今日进度在 iOS 上已有（习惯页、时光轴卡片），这里不重复。
enum IOSStatsSubject: String, CaseIterable, Identifiable {
    case tasks, ai, decision, imports
    var id: String { rawValue }
    var title: String {
        switch self {
        case .tasks: return "任务"
        case .ai: return "AI 识别"
        case .decision: return "AI 决策"
        case .imports: return "导入同步"
        }
    }
    var emptyTitle: String {
        switch self {
        case .tasks: return "还没有可统计的数据"
        case .ai: return "还没有 AI 识别记录"
        case .decision: return "还没有 AI 决策记录"
        case .imports: return "还没有导入同步记录"
        }
    }
    var emptyHint: String {
        switch self {
        case .tasks: return "同步完成后，这里会显示完成趋势和分布"
        case .ai: return "在「设置 → AI 智能识别」接入后，每次识别的用时、token 和预估费用会记在本机"
        case .decision: return "AI 决策在调用大模型前判断有没有日程，每次判断会记在本机"
        case .imports: return "添加导入来源并同步后，这里会显示同步次数、写入条数和失败原因"
        }
    }
}

/// 一格数字：标题、数值、说明。
struct IOSStatTile: Identifiable, Equatable {
    let id: String
    let title: String
    let value: String
    var caption: String?
    var warning = false
}

/// 趋势图上的一个点；series 用来堆积或分色。
struct IOSStatsPoint: Identifiable, Equatable {
    let date: Date
    let series: String
    let value: Double
    var id: String { series + "|" + String(date.timeIntervalSince1970) }
}

/// 横向比例条的一行。
struct IOSStatsShare: Identifiable, Equatable {
    let id: String
    let title: String
    let count: Int
}

/// 统计数据的输入。Debug 示例模式用内存数据，不碰本机的 ai-usage.json 和同步日志。
struct IOSStatsInput {
    var aiRecords: [AIUsageRecord]
    var decisionRecords: [DecisionRecord]
    var importLogs: [ImportSyncLog]
}

/// 纯逻辑：把共享的统计汇总映射成卡片数据。
enum IOSStatsRules {
    /// 内容宽度够宽（iPad、大窗口）用两列，手机一列。
    static func columnCount(width: CGFloat) -> Int { width >= 640 ? 2 : 1 }

    static func hasData(_ subject: IOSStatsSubject, snapshot: DataSnapshot, input: IOSStatsInput) -> Bool {
        switch subject {
        case .tasks: return !snapshot.tasks.isEmpty || !snapshot.focus.isEmpty
        case .ai: return !input.aiRecords.isEmpty
        case .decision: return !input.decisionRecords.isEmpty
        case .imports: return !input.importLogs.isEmpty
        }
    }

    static func percentText(_ value: Double?) -> String { AIUsageFormat.percent(value) }

    // MARK: 任务
    static func taskTiles(_ s: StatsSummary) -> [IOSStatTile] {
        [
            IOSStatTile(id: "done", title: "完成", value: "\(s.completed)"),
            IOSStatTile(id: "rate", title: "按期完成率", value: percentText(s.onTimeRate), caption: "\(s.dueCompleted)/\(s.dueTotal) 项"),
            IOSStatTile(id: "overdue", title: "当前逾期", value: "\(s.overdue)", warning: s.overdue > 0),
            IOSStatTile(id: "avg", title: "日均完成", value: String(format: "%.1f", s.dailyAverage)),
            IOSStatTile(id: "focus", title: "专注", value: StatsCalculator.durationText(s.focusMinutes), caption: "\(s.focusCount) 次"),
        ]
    }

    static func completedPoints(_ s: StatsSummary) -> [IOSStatsPoint] {
        s.buckets.map { IOSStatsPoint(date: $0.start.date(), series: "完成", value: Double($0.completed)) }
    }

    static func focusPoints(_ s: StatsSummary) -> [IOSStatsPoint] {
        s.buckets.map { IOSStatsPoint(date: $0.start.date(), series: "专注", value: $0.focusMinutes.rounded()) }
    }

    /// 数量从多到少；同数量按名称。
    static func sortedShares(_ rows: [IOSStatsShare]) -> [IOSStatsShare] {
        rows.sorted { ($0.count, $1.title) > ($1.count, $0.title) }
    }

    static func quadrantShares(_ s: StatsSummary) -> [IOSStatsShare] {
        s.quadrants.map { IOSStatsShare(id: "q\($0.quadrant.rawValue)", title: $0.quadrant.title, count: $0.count) }
    }

    static func listShares(_ s: StatsSummary) -> [IOSStatsShare] {
        sortedShares(s.lists.map { IOSStatsShare(id: "l" + $0.id, title: $0.name, count: $0.count) })
    }

    // MARK: AI 识别
    static func aiTiles(_ s: AIUsageSummary) -> [IOSStatTile] {
        [
            IOSStatTile(id: "calls", title: "调用", value: "\(s.calls)", caption: "成功 \(s.successes) · 失败 \(s.failures)"),
            IOSStatTile(id: "rate", title: "成功率", value: percentText(s.successRate)),
            IOSStatTile(id: "time", title: "平均用时", value: AIUsageFormat.seconds(s.averageSeconds),
                        caption: "P95 " + AIUsageFormat.seconds(s.p95Seconds)),
            IOSStatTile(id: "tokens", title: "Token", value: AIUsageFormat.tokens(s.totalTokens)),
            IOSStatTile(id: "cost", title: "预估费用", value: s.costKnown ? AIUsageFormat.cost(s.cost) : "—"),
            IOSStatTile(id: "events", title: "识别日程", value: "\(s.events)"),
        ]
    }

    static func aiCallPoints(_ s: AIUsageSummary) -> [IOSStatsPoint] {
        s.buckets.flatMap { bucket -> [IOSStatsPoint] in
            let date = bucket.start.date()
            return [IOSStatsPoint(date: date, series: "成功", value: Double(bucket.calls - bucket.failures)),
                    IOSStatsPoint(date: date, series: "失败", value: Double(bucket.failures))]
        }
    }

    static func aiModelShares(_ s: AIUsageSummary) -> [IOSStatsShare] {
        sortedShares(s.models.map { IOSStatsShare(id: $0.id, title: $0.id, count: $0.calls) })
    }

    static func aiTriggerShares(_ s: AIUsageSummary) -> [IOSStatsShare] {
        sortedShares(s.triggers.map { IOSStatsShare(id: $0.id, title: $0.title, count: $0.count) })
    }

    // MARK: AI 决策（精简：概览、趋势、结果占比）
    static func decisionTiles(_ s: DecisionSummary) -> [IOSStatTile] {
        [
            IOSStatTile(id: "calls", title: "判断", value: "\(s.calls)", caption: "放行 \(s.passed) · 拦下 \(s.blocked) · 失败 \(s.failed)"),
            IOSStatTile(id: "block", title: "拦下率", value: percentText(s.blockRate)),
            IOSStatTile(id: "false", title: "误拦率", value: percentText(s.falseBlockRate),
                        caption: s.overrides > 0 ? "手动重跑 \(s.overrides) 次" : "没有手动重跑"),
            IOSStatTile(id: "saved", title: "省下费用", value: s.savedKnown ? AIUsageFormat.cost(s.saved) : "—"),
            IOSStatTile(id: "time", title: "平均判断用时", value: s.averageMs.map { String(format: "%.0f 毫秒", $0) } ?? "—"),
        ]
    }

    static func decisionPoints(_ s: DecisionSummary) -> [IOSStatsPoint] {
        s.buckets.flatMap { bucket -> [IOSStatsPoint] in
            let date = bucket.start.date()
            return [IOSStatsPoint(date: date, series: "放行", value: Double(bucket.passed)),
                    IOSStatsPoint(date: date, series: "拦下", value: Double(bucket.blocked)),
                    IOSStatsPoint(date: date, series: "失败", value: Double(bucket.failed))]
        }
    }

    static func decisionOutcomeShares(_ s: DecisionSummary) -> [IOSStatsShare] {
        [IOSStatsShare(id: "pass", title: "放行", count: s.passed),
         IOSStatsShare(id: "block", title: "拦下", count: s.blocked),
         IOSStatsShare(id: "failed", title: "失败", count: s.failed)]
    }

    // MARK: 导入同步
    static func importTiles(_ s: ImportSyncSummary) -> [IOSStatTile] {
        [
            IOSStatTile(id: "syncs", title: "同步", value: "\(s.syncs)", caption: "成功 \(s.successes) · 失败 \(s.failures)"),
            IOSStatTile(id: "rate", title: "成功率", value: percentText(s.successRate)),
            IOSStatTile(id: "added", title: "新增", value: "\(s.added)", caption: "更新 \(s.updated) · 移除 \(s.removed)"),
            IOSStatTile(id: "time", title: "平均用时", value: s.averageMs.map { String(format: "%.1f 秒", $0 / 1000) } ?? "—"),
        ]
    }

    static func importPoints(_ s: ImportSyncSummary) -> [IOSStatsPoint] {
        s.buckets.flatMap { bucket -> [IOSStatsPoint] in
            let date = bucket.start.date()
            return [IOSStatsPoint(date: date, series: "成功", value: Double(bucket.successes)),
                    IOSStatsPoint(date: date, series: "失败", value: Double(bucket.failures))]
        }
    }

    static func importSourceShares(_ s: ImportSyncSummary) -> [IOSStatsShare] {
        sortedShares(s.sources.map { IOSStatsShare(id: $0.id, title: $0.name, count: $0.syncs) })
    }

    static func importErrorShares(_ s: ImportSyncSummary) -> [IOSStatsShare] {
        sortedShares(s.errors.map { IOSStatsShare(id: $0.id, title: $0.title, count: $0.count) })
    }
}
