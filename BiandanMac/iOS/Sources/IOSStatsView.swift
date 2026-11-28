import Charts
import SwiftUI

/// 设置 →「统计」：任务 / AI 识别 / AI 决策 / 导入同步。卡片式，手机一列、iPad 两列；图表用 Swift Charts，点柱子看数值。
struct IOSStatsView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @State private var subject: IOSStatsSubject = .tasks
    @State private var range: StatsRange = .month
    @State private var width: CGFloat = 390

    init(initialSubject: IOSStatsSubject = .tasks) {
        _subject = State(initialValue: initialSubject)
    }

    private var input: IOSStatsInput {
        #if DEBUG
        if IOSDemo.isEnabled { return IOSDemo.statsInput(today: model.today) }
        #endif
        return IOSStatsInput(aiRecords: AIUsageLog.shared.records, decisionRecords: DecisionLog.shared.records,
                             importLogs: model.importLogs(sourceID: nil, limit: LocalStore.importLogLimit))
    }

    var body: some View {
        let input = input
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    controls
                    if IOSStatsRules.hasData(subject, snapshot: model.snapshot, input: input) {
                        cards(input)
                    } else {
                        ContentUnavailableView(subject.emptyTitle, systemImage: "chart.bar.xaxis", description: Text(subject.emptyHint))
                            .padding(.top, 30)
                    }
                }
                .frame(maxWidth: 900)
                .padding(.horizontal, IOSPadListLayout.margin).padding(.bottom, 28)
                .frame(maxWidth: .infinity)
            }
            .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = $0 }
            .iosBackground()
            .navigationTitle("统计")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("完成") { dismiss() } } }
        }
        .tint(Theme.accent)
    }

    private var controls: some View {
        VStack(spacing: 10) {
            Picker("主题", selection: $subject) {
                ForEach(IOSStatsSubject.allCases) { Text($0.title).tag($0) }
            }.pickerStyle(.segmented)
            Picker("范围", selection: $range) {
                ForEach(StatsRange.allCases) { Text($0.title).tag($0) }
            }.pickerStyle(.segmented)
        }
        .padding(12).iosStatsCard()
    }

    private var columns: [GridItem] {
        Array(repeating: GridItem(.flexible(), spacing: 12, alignment: .top), count: IOSStatsRules.columnCount(width: width))
    }

    @ViewBuilder private func cards(_ input: IOSStatsInput) -> some View {
        switch subject {
        case .tasks: taskCards
        case .ai: aiCards(input.aiRecords)
        case .decision: decisionCards(input.decisionRecords)
        case .imports: importCards(input.importLogs)
        }
    }

    private var weekly: Bool { range.bucketDays == 7 }
    private var per: String { weekly ? "按周" : "按天" }

    // MARK: 任务
    private var taskCards: some View {
        let s = StatsCalculator.summary(model.snapshot, range: range, today: model.today, weekStart: model.weekStart)
        return VStack(spacing: 12) {
            IOSStatTiles(tiles: IOSStatsRules.taskTiles(s))
            Text("按期完成率 = 这段时间内到期的项里已完成的比例，已放弃和逾期未完成的都算在分母里。当前逾期不随时间范围变化。")
                .font(.footnote).foregroundStyle(Theme.subtext).frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, 4)
            LazyVGrid(columns: columns, spacing: 12) {
                IOSStatsCard(title: "完成趋势", subtitle: per + "统计完成的实例") {
                    IOSStatsBarChart(points: IOSStatsRules.completedPoints(s), weekly: weekly, unit: "个", colors: ["完成": Theme.accent])
                }
                IOSStatsCard(title: "专注时长", subtitle: per + " · 合计 " + StatsCalculator.durationText(s.focusMinutes)) {
                    IOSStatsBarChart(points: IOSStatsRules.focusPoints(s), weekly: weekly, unit: "分钟", colors: ["专注": Quadrant.importantUrgent.tint])
                }
                IOSStatsCard(title: "象限分布", subtitle: "待完成的任务（含逾期）") {
                    IOSStatsShareBars(rows: IOSStatsRules.quadrantShares(s), emptyText: "没有待完成的任务") { id in
                        Quadrant(rawValue: Int(id.dropFirst())  ?? -1)?.tint ?? Theme.accent
                    }
                }
                IOSStatsCard(title: "分类分布", subtitle: "待完成的任务（含逾期）") {
                    IOSStatsShareBars(rows: IOSStatsRules.listShares(s), emptyText: "没有待完成的任务") { id in
                        model.snapshot.list(String(id.dropFirst()))?.swatch ?? Theme.subtext
                    }
                }
            }
        }
    }

    // MARK: AI 识别
    private func aiCards(_ records: [AIUsageRecord]) -> some View {
        let s = AIUsageStats.summary(records, range: range, today: model.today, weekStart: model.weekStart)
        return VStack(spacing: 12) {
            IOSStatTiles(tiles: IOSStatsRules.aiTiles(s))
            Text("只统计这台设备上的识别记录，不含 Mac 上的用量。费用按 DeepSeek 价目估算。")
                .font(.footnote).foregroundStyle(Theme.subtext).frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, 4)
            if s.calls == 0 {
                Text("这段时间没有 AI 识别记录，换个时间范围看看。").font(.footnote).foregroundStyle(Theme.subtext)
            } else {
                LazyVGrid(columns: columns, spacing: 12) {
                    IOSStatsCard(title: "调用趋势", subtitle: per) {
                        IOSStatsBarChart(points: IOSStatsRules.aiCallPoints(s), weekly: weekly, unit: "次",
                                         colors: ["成功": Theme.accent, "失败": Theme.overdue])
                    }
                    IOSStatsCard(title: "模型", subtitle: "按调用次数") {
                        IOSStatsShareBars(rows: IOSStatsRules.aiModelShares(s), emptyText: "没有记录") { _ in Theme.accent }
                    }
                    IOSStatsCard(title: "触发方式", subtitle: "按调用次数") {
                        IOSStatsShareBars(rows: IOSStatsRules.aiTriggerShares(s), emptyText: "没有记录") { _ in Quadrant.importantUrgent.tint }
                    }
                }
            }
            ShareLink(item: AIUsageLogCSV(records: records).text, subject: Text("AI 识别用量")) {
                Label("导出 CSV", systemImage: "square.and.arrow.up").font(.subheadline.weight(.semibold))
                    .frame(maxWidth: .infinity).padding(.vertical, 12).iosStatsCard()
            }
        }
    }

    // MARK: AI 决策
    private func decisionCards(_ records: [DecisionRecord]) -> some View {
        let s = DecisionStats.summary(records, range: range, today: model.today, weekStart: model.weekStart)
        return VStack(spacing: 12) {
            IOSStatTiles(tiles: IOSStatsRules.decisionTiles(s))
            Text("这里只显示概览、趋势和结果占比；各项分布明细（概率、清晰度、时段等）在 Mac 版查看。")
                .font(.footnote).foregroundStyle(Theme.subtext).frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, 4)
            if s.calls > 0 {
                LazyVGrid(columns: columns, spacing: 12) {
                    IOSStatsCard(title: "判断趋势", subtitle: per) {
                        IOSStatsBarChart(points: IOSStatsRules.decisionPoints(s), weekly: weekly, unit: "次",
                                         colors: ["放行": Theme.accent, "拦下": Quadrant.importantUrgent.tint, "失败": Theme.overdue])
                    }
                    IOSStatsCard(title: "结果占比", subtitle: nil) {
                        IOSStatsShareBars(rows: IOSStatsRules.decisionOutcomeShares(s), emptyText: "没有记录") { id in
                            id == "block" ? Quadrant.importantUrgent.tint : (id == "failed" ? Theme.overdue : Theme.accent)
                        }
                    }
                }
            } else {
                Text("这段时间没有 AI 决策记录，换个时间范围看看。").font(.footnote).foregroundStyle(Theme.subtext)
            }
        }
    }

    // MARK: 导入同步
    private func importCards(_ logs: [ImportSyncLog]) -> some View {
        let s = ImportSyncStats.summary(logs, range: range, today: model.today, weekStart: model.weekStart)
        return VStack(spacing: 12) {
            IOSStatTiles(tiles: IOSStatsRules.importTiles(s))
            if s.syncs == 0 {
                Text("这段时间没有同步记录，换个时间范围看看。").font(.footnote).foregroundStyle(Theme.subtext)
            } else {
                LazyVGrid(columns: columns, spacing: 12) {
                    IOSStatsCard(title: "同步趋势", subtitle: per) {
                        IOSStatsBarChart(points: IOSStatsRules.importPoints(s), weekly: weekly, unit: "次",
                                         colors: ["成功": Theme.accent, "失败": Theme.overdue])
                    }
                    IOSStatsCard(title: "来源", subtitle: "按同步次数") {
                        IOSStatsShareBars(rows: IOSStatsRules.importSourceShares(s), emptyText: "没有记录") { _ in Theme.accent }
                    }
                    if !s.errors.isEmpty {
                        IOSStatsCard(title: "失败原因", subtitle: nil) {
                            IOSStatsShareBars(rows: IOSStatsRules.importErrorShares(s), emptyText: "没有失败") { _ in Theme.overdue }
                        }
                    }
                }
            }
        }
    }
}

/// 把记录导出成 CSV 文本（用内存里的记录，示例模式也能导出示例数据）。
struct AIUsageLogCSV {
    let records: [AIUsageRecord]
    @MainActor var text: String {
        let log = AIUsageLog(url: nil)
        for record in records { log.append(record) }
        return log.csv()
    }
}
