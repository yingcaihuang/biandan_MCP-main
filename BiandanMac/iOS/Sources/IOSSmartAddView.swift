import SwiftUI
/// 智能添加：粘贴或输入一段文字 → 识别出多条日程 → 逐条修改 → 一次添加。
/// 识别走共享的 ScheduleExtractor：本机规则 / iOS 26 端侧模型 / 用户在「设置 → AI 智能识别」里配置的 AI（可选 AI 决策）。
struct IOSSmartAddView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @Environment(IOSViewContext.self) private var viewContext
    private enum Stage { case input, loading, result }
    @State private var stage: Stage = .input
    @State private var text = ""
    @State private var candidates: [ScheduleCandidate] = []
    @State private var result: IOSSmartAddResult?
    @State private var adding = false
    @State private var showAISettings = false
    @FocusState private var focused: Bool
    /// 仅 Debug 演示：smart-add-result 预填文字并用规则自动识别。
    private static let demoText = "明天下午3点开会，周五10点体检\n周六上午9点在奥森公园跑步"
    private var demoResult: Bool { IOSLaunchSheet.current == "smart-add-result" }
    private var ai: AIExtractionSettings { demoResult ? .disabled : model.aiExtractionSettings() }
    private var includedCount: Int {
        candidates.filter { $0.include && !$0.title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }.count
    }
    var body: some View {
        VStack(spacing: 0) {
            header
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    switch stage {
                    case .input, .loading: inputCard
                    case .result: resultList
                    }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 24)
            }
            .scrollDismissesKeyboard(.interactively)
            if stage == .result { addBar }
        }
        .padding(.top, 8)
        .background(IOSBackground())
        .iosOperationAlert()
        .sheet(isPresented: $showAISettings, onDismiss: { model.refreshAIKeyStatus() }) {
            IOSAISettingsSheet().environment(model)
        }
        .task {
            model.refreshAIKeyStatus()
            model.refreshDecisionKeyStatus()
            switch IOSLaunchSheet.current {
            case "smart-add-result":
                text = Self.demoText
                await recognize()
            case "smart-add": break
            default: focused = true
            }
        }
    }
    // MARK: 顶栏
    private var header: some View {
        HStack(spacing: 10) {
            Circle()
                .strokeBorder(AngularGradient(colors: IOSColors.ring, center: .center), lineWidth: 4)
                .frame(width: 22, height: 22)
            Text("智能添加").font(.system(size: 17, weight: .semibold)).foregroundStyle(Theme.text)
            Spacer()
            if stage == .result {
                Button("重新输入") {
                    withAnimation(.snappy) { stage = .input }
                }
                .font(.system(size: 15, weight: .medium))
                .foregroundStyle(IOSColors.selectedOrange)
            }
            Button { dismiss() } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 14, weight: .bold))
                    .foregroundStyle(Theme.subtext)
                    .frame(width: 32, height: 32)
                    .background(Color.primary.opacity(0.06), in: Circle())
            }
            .accessibilityLabel("关闭")
        }
        .padding(.horizontal, 20)
        .padding(.top, 14)
        .padding(.bottom, 10)
    }
    // MARK: 阶段一：输入
    private var engineTitle: String {
        #if canImport(FoundationModels)
        if #available(iOS 26, *), ai.mode != .always || !ai.isReady, ModelScheduleExtractor.unavailableReason() == nil {
            return ai.isReady ? "端侧模型 · 找不到时 AI · \(ai.model)" : "端侧模型"
        }
        #endif
        guard ai.isReady else { return "规则识别" }
        return ai.mode == .always ? "AI · \(ai.model)" : "规则识别 · 找不到时 AI · \(ai.model)"
    }
    private var disclosure: String {
        var parts: [String] = []
        if ai.isReady {
            parts.append("AI 识别会把这段文字发送到 \(AIScheduleExtractor.host(of: ai))（不含截图）；仅规则识别时不联网。")
        } else {
            parts.append("当前只用本机规则识别，不联网。")
        }
        // 决策门只在 AI 识别可用时才会被调用；规则识别时文字不会发出。
        if model.decisionEnabled, ai.isReady {
            parts.append("已开启 AI 决策：调用 AI 前会先把文字发送到阿里云 DashScope 判断有没有日程。")
        }
        return parts.joined()
    }
    private var inputCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            ZStack(alignment: .topLeading) {
                TextEditor(text: $text)
                    .focused($focused)
                    .font(.system(size: 17))
                    .scrollContentBackground(.hidden)
                    .frame(minHeight: 120, maxHeight: 220)
                    .disabled(stage == .loading)
                if text.isEmpty {
                    Text("粘贴或输入一段文字，例如聊天记录、通知、邮件内容。")
                        .font(.system(size: 17)).foregroundStyle(Theme.subtext.opacity(0.7))
                        .padding(.top, 8).padding(.leading, 5)
                        .allowsHitTesting(false)
                }
            }
            .padding(10)
            .iosGlassCard(cornerRadius: 16)
            HStack(spacing: 10) {
                PasteButton(payloadType: String.self) { strings in
                    guard let pasted = strings.first else { return }
                    Task { @MainActor in text = text.isEmpty ? pasted : text + "\n" + pasted }
                }
                .labelStyle(.titleAndIcon)
                .buttonBorderShape(.capsule)
                .tint(IOSColors.selectedOrange)
                Spacer()
                Button { Task { await recognize() } } label: {
                    HStack(spacing: 6) {
                        if stage == .loading { ProgressView().tint(.white) }
                        Text(stage == .loading ? "识别中…" : "识别")
                    }
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 22).frame(height: 40)
                    .background(canRecognize ? IOSColors.selectedOrange : Color.gray.opacity(0.4), in: Capsule())
                }
                .disabled(!canRecognize)
            }
            HStack(spacing: 6) {
                Image(systemName: "sparkles").font(.system(size: 13))
                Text(engineTitle).font(.system(size: 13, weight: .medium))
            }
            .foregroundStyle(IOSColors.selectedOrange)
            .padding(.horizontal, 10).padding(.vertical, 5)
            .background(IOSColors.selectedOrange.opacity(0.12), in: Capsule())
            if model.aiExtractionMode != .off && !model.aiKeyConfigured && !demoResult {
                Button { showAISettings = true } label: {
                    Label("已开启 AI 识别但还没填 API Key，去设置", systemImage: "key")
                        .font(.system(size: 13, weight: .medium))
                }
                .foregroundStyle(Theme.accent)
            }
            Text(disclosure).font(.footnote).foregroundStyle(Theme.subtext)
            if let failure {
                Text(failure).font(.footnote).foregroundStyle(Theme.overdue)
                if let single = Self.singleTodo(from: text, defaultDay: defaultDay, today: model.today) {
                    Button("按一条待办添加") {
                        candidates = [single]
                        result = IOSSmartAddResult(candidates: [single], sourceTitle: "单条待办", note: nil, usageText: nil)
                        self.failure = nil
                        withAnimation(.snappy) { stage = .result }
                    }
                    .font(.system(size: 15, weight: .medium)).foregroundStyle(Theme.accent)
                }
            }
        }
    }
    @State private var failure: String?
    /// 在日历页打开时，没识别出日期的单条待办默认放在日历选中的那天；其他页面保持无日期。
    private var defaultDay: LocalDate? { viewContext.calendarVisible ? viewContext.calendarDay : nil }
    private var canRecognize: Bool {
        stage != .loading && !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }
    private func recognize() async {
        guard canRecognize else { return }
        focused = false
        failure = nil
        withAnimation(.snappy) { stage = .loading }
        let outcome = await IOSSmartAddEngine.run(
            input: .text(text), today: model.today, weekStart: model.weekStart,
            lists: model.snapshot.lists.map { (id: $0.id3, name: $0.displayName) },
            ai: ai, decision: demoResult ? .disabled : model.decisionSettings(),
            allowNewCategory: model.autoCreateCaptureCategory)
        result = outcome
        candidates = outcome.candidates
        withAnimation(.snappy) { stage = outcome.candidates.isEmpty ? .input : .result }
        if outcome.candidates.isEmpty {
            failure = (outcome.note.map { $0 + "。" } ?? "") + "没有识别出日程。可以改写文字再试，或把这段文字作为一条待办添加。"
        }
    }
    // MARK: 阶段二：候选日程
    private var resultList: some View {
        VStack(alignment: .leading, spacing: 12) {
            if let result {
                VStack(alignment: .leading, spacing: 4) {
                    Text("\(result.sourceTitle) · 识别出 \(candidates.count) 条")
                        .font(.system(size: 14, weight: .semibold)).foregroundStyle(Theme.text)
                    if let usage = result.usageText { Text(usage).font(.footnote).foregroundStyle(Theme.subtext) }
                    if let note = result.note { Text(note).font(.footnote).foregroundStyle(Theme.subtext) }
                }
            }
            ForEach($candidates) { $candidate in
                IOSCandidateCard(candidate: $candidate, lists: model.snapshot.lists,
                                 today: model.today, allowNew: model.autoCreateCaptureCategory)
            }
        }
    }
    private var addBar: some View {
        Button { Task { await add() } } label: {
            Text(adding ? "添加中…" : "添加 \(includedCount) 条")
                .font(.system(size: 17, weight: .semibold))
                .foregroundStyle(.white)
                .frame(maxWidth: .infinity).frame(height: 48)
                .background(includedCount > 0 && !adding ? IOSColors.selectedOrange : Color.gray.opacity(0.4), in: Capsule())
        }
        .disabled(includedCount == 0 || adding)
        .padding(.horizontal, 20).padding(.vertical, 10)
    }
    private func add() async {
        adding = true
        let count = await IOSSmartAddEngine.commit(candidates, model: model)
        adding = false
        if count > 0 { dismiss() }
    }
}
/// 在没识别出日程时的兜底：把整段文字当作一条待办放进预览，仍可编辑。
extension IOSSmartAddView {
    static func singleTodo(from text: String, defaultDay: LocalDate? = nil, today: LocalDate? = nil) -> ScheduleCandidate? {
        let first = text.components(separatedBy: .newlines)
            .map { $0.trimmingCharacters(in: .whitespaces) }.first { !$0.isEmpty }
        guard let first else { return nil }
        var candidate = ScheduleCandidate(title: String(first.prefix(60)))
        candidate.source = text.trimmingCharacters(in: .whitespacesAndNewlines) == first ? "" : String(text.prefix(300))
        if let defaultDay {
            candidate.date = defaultDay
            candidate.note = "没识别出日期，已放在日历选中的 \(IOSDateFormat.day(defaultDay, today: today ?? defaultDay))"
            if let today { candidate.review(today: today) }
        } else {
            candidate.note = "没识别出日期，添加后是无日期任务"
        }
        return candidate
    }
}
// MARK: - 候选日程卡片
private struct IOSCandidateCard: View {
    @Binding var candidate: ScheduleCandidate
    let lists: [TodoList]
    let today: LocalDate
    let allowNew: Bool
    private var categoryTag: String {
        switch candidate.category {
        case .existing(let id): return "e:" + id
        case .new(let name, _): return "n:" + name
        }
    }
    private var categoryBinding: Binding<String> {
        Binding(get: { categoryTag }, set: { tag in
            candidate.categoryReason = nil
            if tag.hasPrefix("e:") {
                candidate.category = .existing(String(tag.dropFirst(2)))
            } else {
                let name = String(tag.dropFirst(2))
                candidate.category = .new(name: name, colorIndex: ScheduleCategorizer.colorIndex(for: name))
            }
        })
    }
    private var newOptions: [(name: String, colorIndex: Int)] {
        var options: [(name: String, colorIndex: Int)] = []
        if case .new(let name, let color) = candidate.category { options.append((name, color)) }
        if allowNew {
            let existing = lists.map(\.displayName)
            for scene in ScheduleCategorizer.missingScenes(existing: existing) where !options.contains(where: { $0.name == scene.name }) {
                options.append((scene.name, scene.colorIndex))
            }
        }
        return options
    }
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 10) {
                Button { candidate.include.toggle() } label: {
                    Image(systemName: candidate.include ? "checkmark.circle.fill" : "circle")
                        .font(.system(size: 24))
                        .foregroundStyle(candidate.include ? IOSColors.selectedOrange : Theme.subtext)
                }
                .accessibilityLabel(candidate.include ? "取消选择" : "选择")
                TextField("标题", text: $candidate.title)
                    .font(.system(size: 17, weight: .medium))
            }
            HStack(spacing: 8) {
                dateControl
                if candidate.date != nil { timeControl }
                Spacer(minLength: 0)
            }
            HStack(spacing: 8) {
                Menu {
                    Picker("四象限", selection: Binding(get: { candidate.quadrant },
                                                      set: { candidate.quadrant = $0; candidate.quadrantReason = nil })) {
                        ForEach(Quadrant.allCases, id: \.self) { Text($0.title).tag($0) }
                    }
                } label: {
                    IOSChip(icon: "square.grid.2x2", title: candidate.quadrant.title, tint: candidate.quadrant.tint)
                }
                Menu {
                    Picker("分类", selection: categoryBinding) {
                        ForEach(lists) { Text($0.displayName).tag("e:" + $0.id3) }
                        ForEach(newOptions, id: \.name) { Text("新建「\($0.name)」").tag("n:" + $0.name) }
                    }
                } label: {
                    IOSChip(icon: "folder.fill", title: categoryTitle, tint: categoryTint)
                }
                Spacer(minLength: 0)
            }
            HStack(spacing: 6) {
                Image(systemName: "mappin.and.ellipse").font(.system(size: 13)).foregroundStyle(Theme.subtext)
                TextField("地点（可选）", text: $candidate.location).font(.system(size: 15))
            }
            if let reason = candidate.categoryReason {
                Text(reason).font(.footnote).foregroundStyle(Theme.subtext)
            }
            if let vague = candidate.vagueTime {
                Text("原文只说了「\(vague)」，可以补上具体时刻").font(.footnote).foregroundStyle(Theme.subtext)
            }
            if let note = candidate.note {
                Label(note, systemImage: "exclamationmark.triangle")
                    .font(.footnote).foregroundStyle(IOSColors.selectedOrange)
            }
        }
        .padding(14)
        .iosChineseDatePicker()
        .iosGlassCard(cornerRadius: 18)
        .opacity(candidate.include ? 1 : 0.55)
    }
    private var categoryTitle: String {
        switch candidate.category {
        case .existing(let id): return lists.first { $0.id3 == id }?.displayName ?? "未分类"
        case .new(let name, _): return "新建「\(name)」"
        }
    }
    private var categoryTint: Color {
        if case .existing(let id) = candidate.category { return lists.first { $0.id3 == id }?.swatch ?? .secondary }
        return IOSColors.selectedOrange
    }
    @ViewBuilder private var dateControl: some View {
        if candidate.date != nil {
            DatePicker("日期", selection: IOSFormTime.binding(dateBinding, fallback: today), displayedComponents: .date)
                .labelsHidden()
            Button { clearDate() } label: {
                Image(systemName: "xmark.circle.fill").foregroundStyle(Theme.subtext)
            }
            .accessibilityLabel("清除日期")
        } else {
            Button { candidate.date = today; candidate.review(today: today) } label: {
                IOSChip(icon: "calendar", title: "设置日期")
            }
        }
    }
    @ViewBuilder private var timeControl: some View {
        if let start = candidate.start {
            DatePicker("时间", selection: Binding(get: { IOSFormTime.date(start) },
                                                set: { candidate.start = IOSFormTime.time($0); candidate.vagueTime = nil }),
                       displayedComponents: .hourAndMinute)
                .labelsHidden()
            Button { candidate.start = nil; candidate.end = nil } label: {
                Image(systemName: "xmark.circle.fill").foregroundStyle(Theme.subtext)
            }
            .accessibilityLabel("清除时间")
        } else {
            Button { candidate.start = LocalTime(hour: 9, minute: 0) ?? .startOfDay; candidate.vagueTime = nil } label: {
                IOSChip(icon: "clock", title: "加时间")
            }
        }
    }
    private var dateBinding: Binding<LocalDate?> {
        Binding(get: { candidate.date }, set: { newValue in
            candidate.date = newValue
            if let end = candidate.endDate, let newValue, end <= newValue { candidate.endDate = nil }
            candidate.review(today: today)
        })
    }
    private func clearDate() {
        candidate.date = nil
        candidate.endDate = nil
        candidate.start = nil
        candidate.end = nil
        candidate.review(today: today)
    }
}
