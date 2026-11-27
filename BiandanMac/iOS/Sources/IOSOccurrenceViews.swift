import SwiftUI

/// 待办列表：iPad 作为中间栏（selection 绑定到 AppModel），iPhone 用 NavigationLink 进详情。
struct IOSOccurrenceList: View {
    @Environment(AppModel.self) private var model
    let item: SidebarItem
    var selection: Binding<String?>?
    var pushDetail = false

    init(item: SidebarItem, selection: Binding<String?>?, pushDetail: Bool = false) {
        self.item = item
        self.selection = selection
        self.pushDetail = pushDetail
    }

    var body: some View {
        @Bindable var model = model
        let items = model.items(for: item)
        Group {
            if items.isEmpty {
                ContentUnavailableView("没有待办", systemImage: "checkmark.circle",
                                       description: Text(model.syncStatus.isSyncing ? "正在同步…" : "下拉刷新，或点右上角新建。"))
            } else if let selection {
                List(items, selection: selection) { row in
                    IOSOccurrenceRow(item: row).tag(row.id)
                }
            } else {
                List(items) { row in
                    NavigationLink { IOSOccurrenceDetail(item: row) } label: { IOSOccurrenceRow(item: row) }
                }
            }
        }
        .refreshable { _ = await model.syncNow() }
        .navigationTitle(model.title(for: item))
        .searchable(text: $model.searchText, prompt: "搜索标题、备注")
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Button { model.newTaskPreset = model.makeNewTaskPreset() } label: { Label("新建任务", systemImage: "plus") }
            }
        }
    }
}

struct IOSOccurrenceRow: View {
    @Environment(AppModel.self) private var model
    let item: OccurrenceItem

    var body: some View {
        HStack(spacing: 12) {
            Button {
                Task { await model.toggleCompletion(item) }
            } label: {
                Image(systemName: item.status == .completed ? "checkmark.circle.fill" : "circle")
                    .font(.title2)
                    .foregroundStyle(item.status == .completed ? Theme.accent : Theme.subtext)
            }
            .buttonStyle(.plain)
            VStack(alignment: .leading, spacing: 3) {
                Text(item.task.taskTitle)
                    .strikethrough(item.status != .pending)
                    .foregroundStyle(item.isOverdue(today: model.today) ? Theme.overdue : Theme.text)
                if let date = IOSFormat.dateText(item) {
                    Text(date).font(.caption).foregroundStyle(Theme.subtext)
                }
            }
            Spacer(minLength: 0)
            if item.task.isImportant == 1 {
                Image(systemName: "exclamationmark.circle.fill").foregroundStyle(Theme.huawei)
            }
        }
    }
}

enum IOSFormat {
    static func dateText(_ item: OccurrenceItem) -> String? {
        guard !item.task.undated, let start = item.occurrence.startDate else { return nil }
        if let end = item.occurrence.endDate, end != start { return "\(start) – \(end)" }
        return "\(start)"
    }
}

/// 待办详情：标题、备注、状态、操作。
struct IOSOccurrenceDetail: View {
    @Environment(AppModel.self) private var model
    let item: OccurrenceItem

    var body: some View {
        List {
            Section {
                Text(item.task.taskTitle).font(.title3.weight(.semibold))
                if !item.task.taskContent.isEmpty { Text(item.task.taskContent).foregroundStyle(Theme.subtext) }
            }
            Section {
                LabeledContent("状态", value: statusText)
                if let date = IOSFormat.dateText(item) { LabeledContent("日期", value: date) }
                LabeledContent("四象限", value: Quadrant(important: item.task.isImportant == 1, urgent: item.task.isUrgency == 1).title)
                if let list = model.snapshot.list(item.task.id3) { LabeledContent("分类", value: list.displayName) }
            }
            Section {
                Button(item.status == .pending ? "标记完成" : "恢复为待办") {
                    Task { await model.toggleCompletion(item) }
                }
                Button("删除", role: .destructive) { model.deleteRequest = item }
            }
        }
        .navigationTitle("详情")
        .navigationBarTitleDisplayMode(.inline)
    }

    private var statusText: String {
        switch item.status {
        case .pending: return "待完成"
        case .completed: return "已完成"
        case .abandoned: return "已放弃"
        }
    }
}

/// 日历：月份切换 + 当天的待办。
struct IOSCalendarView: View {
    @Environment(AppModel.self) private var model
    @State private var day = Date()

    var body: some View {
        let local = Self.localDate(day)
        let all = model.items(for: .calendar)
        let dayItems = all.filter { item in
            guard let s = item.occurrence.startDate else { return false }
            let e = item.occurrence.endDate ?? s
            return s <= local && local <= e
        }
        List {
            Section {
                DatePicker("日期", selection: $day, displayedComponents: .date)
                    .datePickerStyle(.graphical)
                    .listRowInsets(EdgeInsets())
            }
            Section("\(local) 的待办（\(dayItems.count)）") {
                ForEach(dayItems) { row in
                    NavigationLink { IOSOccurrenceDetail(item: row) } label: { IOSOccurrenceRow(item: row) }
                }
            }
        }
        .navigationTitle("日历")
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Button { model.newTaskPreset = model.makeNewTaskPreset() } label: { Label("新建任务", systemImage: "plus") }
            }
        }
    }

    static func localDate(_ date: Date) -> LocalDate {
        let c = Calendar.current.dateComponents([.year, .month, .day], from: date)
        return LocalDate(year: c.year ?? 1970, month: c.month ?? 1, day: c.day ?? 1) ?? .today()
    }
}

/// 新建任务（iOS 表单）。
struct IOSNewTaskForm: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    let preset: NewTaskPreset
    @State private var title = ""
    @State private var remark = ""
    @State private var listID: String
    @State private var important: Bool
    @State private var urgent: Bool
    @State private var hasDate = true
    @State private var day = Date()
    @State private var saving = false

    init(preset: NewTaskPreset) {
        self.preset = preset
        _listID = State(initialValue: preset.listID)
        _important = State(initialValue: preset.important)
        _urgent = State(initialValue: preset.urgent)
        _hasDate = State(initialValue: preset.date != nil || true)
    }

    var body: some View {
        NavigationStack {
            Form {
                TextField("标题", text: $title)
                TextField("备注", text: $remark, axis: .vertical)
                Picker("分类", selection: $listID) {
                    ForEach(model.snapshot.lists) { Text($0.displayName).tag($0.id) }
                }
                Toggle("重要", isOn: $important)
                Toggle("紧急", isOn: $urgent)
                Toggle("设置日期", isOn: $hasDate)
                if hasDate { DatePicker("日期", selection: $day, displayedComponents: .date) }
            }
            .navigationTitle("新建任务")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { save() }
                        .disabled(title.trimmingCharacters(in: .whitespaces).isEmpty || saving)
                }
            }
        }
    }

    private func save() {
        var input = CreateTaskInput(title: title.trimmingCharacters(in: .whitespaces))
        input.remark = remark
        input.listID = listID
        input.important = important
        input.urgent = urgent
        if hasDate {
            let d = IOSCalendarView.localDate(day)
            input.startDate = d
            input.endDate = d
        }
        saving = true
        Task {
            let ok = await model.createTask(input)
            saving = false
            if ok { dismiss() }
        }
    }
}
