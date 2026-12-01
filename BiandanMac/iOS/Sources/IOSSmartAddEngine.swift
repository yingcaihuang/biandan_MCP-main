import Foundation
/// 智能添加的输入。目前只有文字（粘贴 / 键入）。
/// 以后可以在这里增加：照片 / 截图 OCR（Vision）、分享扩展（Share Extension）、App Intents 传入的文字。
/// 它们现在没有任何界面入口，也不要在界面上放占位按钮。
enum IOSSmartAddInput: Equatable {
    case text(String)

    var lines: [String] {
        switch self {
        case .text(let text): return text.components(separatedBy: .newlines)
        }
    }
}
struct IOSSmartAddResult {
    var candidates: [ScheduleCandidate]
    /// 实际使用的识别方式：规则识别 / 端侧模型 / AI 识别。
    var sourceTitle: String
    var note: String?
    /// 用了 AI 时的用时和 token；没用时为 nil。
    var usageText: String?
}
/// 智能添加的识别与入库逻辑，不含界面，便于单元测试。
enum IOSSmartAddEngine {
    typealias Extract = ([CaptureLine], LocalDate, Int, [(id: String, name: String)], AIExtractionSettings,
                         DecisionSettings, CaptureInputSource) async -> ScheduleExtraction
    /// 默认走共享的 ScheduleExtractor（规则 / iOS 26 端侧模型 / 用户配置的 AI，可选决策模型）。
    static let defaultExtract: Extract = { lines, today, weekStart, lists, ai, decision, input in
        await ScheduleExtractor.extract(lines, today: today, weekStart: weekStart, lists: lists, ai: ai,
                                        decision: decision, input: input)
    }
    static func run(input: IOSSmartAddInput, today: LocalDate, weekStart: Int,
                    lists: [(id: String, name: String)], ai: AIExtractionSettings, decision: DecisionSettings,
                    allowNewCategory: Bool, extract: Extract = IOSSmartAddEngine.defaultExtract) async -> IOSSmartAddResult {
        let lines = ChatTimestamp.annotate(input.lines, today: today)
        let found = await extract(lines, today, weekStart, lists, ai, decision, .clipboard)
        let categorized = ScheduleCategorizer.apply(found.candidates, lists: lists, fallback: TodoList.defaultTaskListID(in: lists),
                                                    allowNew: allowNewCategory)
        var usageText: String?
        if let usage = found.usage {
            usageText = String(format: "%@ · %.1f 秒 · %d tokens", usage.model, usage.seconds, usage.totalTokens)
        }
        return IOSSmartAddResult(candidates: categorized, sourceTitle: found.source.title, note: found.note,
                                 usageText: usageText)
    }
    struct PlannedTask {
        var candidate: ScheduleCandidate
        /// 分类是「新建」时的新分类名；已有分类为 nil。
        var newListName: String?
    }
    struct CommitPlan {
        /// 需要先新建的分类（按名字去重）。
        var newLists: [(name: String, colorIndex: Int)]
        var tasks: [PlannedTask]
    }
    /// 只保留勾选且标题不为空的；只有 `.new` 分类才会产生新建分类。
    static func commitPlan(_ candidates: [ScheduleCandidate]) -> CommitPlan {
        var newLists: [(name: String, colorIndex: Int)] = []
        var tasks: [PlannedTask] = []
        for candidate in candidates where candidate.include {
            guard !candidate.title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { continue }
            var newName: String?
            if case .new(let name, let colorIndex) = candidate.category {
                let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
                if !trimmed.isEmpty {
                    newName = trimmed
                    if !newLists.contains(where: { $0.name == trimmed }) { newLists.append((trimmed, colorIndex)) }
                }
            }
            tasks.append(PlannedTask(candidate: candidate, newListName: newName))
        }
        return CommitPlan(newLists: newLists, tasks: tasks)
    }
    /// 已有同名分类就直接用，不重复新建。
    static func reusableListID(named name: String, lists: [(id: String, name: String)]) -> String? {
        lists.first { $0.name == name && $0.id != TodoList.defaultID }?.id
    }
    /// 真正入库：先建缺的分类（不切换侧栏选择），再逐条 createTask。返回成功添加的条数。
    @MainActor
    static func commit(_ candidates: [ScheduleCandidate], model: AppModel) async -> Int {
        let plan = commitPlan(candidates)
        var created: [String: String] = [:]
        var madeHere: Set<String> = []   // 本次新建的清单（复用已有的不算）
        for entry in plan.newLists {
            let existing = reusableListID(named: entry.name,
                                          lists: model.snapshot.lists.map { (id: $0.id3, name: $0.displayName) })
            if let existing {
                created[entry.name] = existing
            } else if let id = await model.createList(name: entry.name, colorIndex: entry.colorIndex, select: false) {
                created[entry.name] = id
                madeHere.insert(id)
            }
        }
        var added = 0
        var usedLists: Set<String> = []
        for task in plan.tasks {
            var listID = TodoList.defaultID
            switch task.candidate.category {
            case .existing(let id): listID = id
            case .new: if let name = task.newListName, let id = created[name] { listID = id }
            }
            guard let input = task.candidate.input(listID: listID) else { continue }
            if await model.createTask(input) { added += 1; usedLists.insert(listID) }
        }
        // 清理：本次新建、但一条待办都没建成的空清单，不留下垃圾。
        for id in madeHere.subtracting(usedLists) {
            _ = await model.deleteList(id, deleteTasks: false)
        }
        return added
    }
}
