import SwiftUI
/// 编辑来源：名称、分类、启用、地址、CalDAV 账户（密码留空表示不改）和同步周期。
struct IOSImportEditSheet: View {
    let source: ImportSource
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @State private var name: String
    @State private var listID: String
    @State private var moveTasks = false
    @State private var enabled: Bool
    @State private var address: String
    @State private var username: String
    @State private var password = ""
    @State private var editedPeriod: ImportSyncPeriod?
    @State private var saving = false
    @State private var errorText: String?
    init(source: ImportSource) {
        self.source = source
        _name = State(initialValue: source.name)
        _listID = State(initialValue: source.listID)
        _enabled = State(initialValue: source.enabled)
        _address = State(initialValue: source.address)
        _username = State(initialValue: source.kind == .caldav ? (CalDAVKeychain.load(source.id)?.username ?? "") : "")
    }
    private var period: ImportSyncPeriod { editedPeriod ?? source.period ?? model.newSourcePeriod }
    var body: some View {
        NavigationStack {
            Form {
                Section("来源") {
                    TextField("名称", text: $name)
                    Picker("分类", selection: $listID) {
                        ForEach(model.snapshot.lists, id: \.id3) { Text($0.displayName).tag($0.id3) }
                    }
                    if listID != source.listID { Toggle("把已导入的任务一起移过去", isOn: $moveTasks) }
                    LabeledContent("类型", value: IOSImportKind.label(source.kind))
                }
                if source.kind.syncs {
                    Section {
                        Picker("同步周期", selection: Binding(get: { period }, set: { editedPeriod = $0 })) {
                            ForEach(periodChoices, id: \.self) { Text($0.title).tag($0) }
                        }
                        Toggle("自动同步", isOn: $enabled)
                    } header: { Text("同步") } footer: {
                        Text(period.caption)
                    }
                }
                if source.kind == .url || source.kind == .caldav {
                    Section {
                        TextField(source.kind == .url ? "订阅地址" : "日历地址", text: $address, axis: .vertical)
                            .textInputAutocapitalization(.never).autocorrectionDisabled().keyboardType(.URL)
                        if source.kind == .caldav {
                            TextField("用户名", text: $username).textInputAutocapitalization(.never).autocorrectionDisabled()
                            SecureField("密码（留空不修改）", text: $password)
                        }
                    } header: { Text("连接") } footer: {
                        Text("改了连接设置会立即同步一次。密码只保存在钥匙串。")
                    }
                }
                if let errorText { Section { Text(errorText).foregroundStyle(Theme.overdue) } }
            }
            .scrollContentBackground(.hidden).iosBackground()
            .navigationTitle("编辑来源").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    if saving { ProgressView() } else { Button("保存") { save() } }
                }
            }
        }
        .tint(Theme.accent)
        .onDisappear { password = "" }
    }
    /// 旧来源没有周期时，选项里仍要包含当前值以便显示。
    private var periodChoices: [ImportSyncPeriod] {
        ImportSyncPeriod.choices.contains(period) ? ImportSyncPeriod.choices : ImportSyncPeriod.choices + [period]
    }
    private func save() {
        let edit = ImportSourceEdit(name: name, listID: listID, moveTasks: moveTasks, renameList: false, enabled: enabled,
                                    address: address, username: username, password: password, period: editedPeriod)
        saving = true
        errorText = nil
        Task {
            let error = await model.updateImportSource(source, edit)
            saving = false
            if let error { errorText = error } else { password = ""; dismiss() }
        }
    }
}
/// 同步日志：某个来源或全部来源。可以清空，也可以把文本分享出去（日志里没有密码和订阅地址）。
struct IOSImportLogView: View {
    var source: ImportSource?
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @State private var logs: [ImportSyncLog] = []
    @State private var confirmClear = false
    private var shareText: String { logs.map(\.copyLine).joined(separator: "\n") }
    var body: some View {
        NavigationStack {
            List {
                if logs.isEmpty {
                    Text("还没有同步记录").foregroundStyle(Theme.subtext)
                }
                ForEach(logs) { log in
                    VStack(alignment: .leading, spacing: 3) {
                        HStack {
                            Image(systemName: log.ok ? "checkmark.circle.fill" : "xmark.octagon.fill")
                                .foregroundStyle(log.ok ? Theme.done : Theme.overdue)
                            Text(log.sourceName).font(.subheadline.weight(.semibold)).lineLimit(1)
                            Spacer(minLength: 4)
                            Text("\(log.trigger.title) · \(log.timeText)").font(.caption).foregroundStyle(Theme.subtext)
                        }
                        Text(log.summaryText).font(.footnote).foregroundStyle(Theme.subtext)
                        if !log.message.isEmpty { Text(log.message).font(.caption).foregroundStyle(log.ok ? Theme.subtext : Theme.overdue) }
                    }
                    .padding(.vertical, 2)
                }
            }
            .scrollContentBackground(.hidden).iosBackground()
            .navigationTitle(source.map { "「\($0.name)」日志" } ?? "同步日志").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("完成") { dismiss() } }
                ToolbarItemGroup(placement: .confirmationAction) {
                    if !logs.isEmpty {
                        ShareLink(item: shareText) { Image(systemName: "square.and.arrow.up") }
                        Button(role: .destructive) { confirmClear = true } label: { Image(systemName: "trash") }
                    }
                }
            }
            .confirmationDialog("清空日志？", isPresented: $confirmClear, titleVisibility: .visible) {
                Button("清空", role: .destructive) { model.clearImportLogs(sourceID: source?.id); load() }
            }
        }
        .tint(Theme.accent)
        .onAppear { load() }
    }
    private func load() {
        #if DEBUG
        if IOSDemo.isEnabled { logs = IOSDemo.importLogs(sourceID: source?.id); return }
        #endif
        logs = model.importLogs(sourceID: source?.id)
    }
}
/// 选了 .ics 文件后的预览：改名称、勾选日程，确认后写入。
struct IOSImportPreviewSheet: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @State private var writing = false
    var body: some View {
        NavigationStack {
            if let preview = model.importPreview {
                Form {
                    Section {
                        TextField("名称", text: Binding(get: { model.importPreview?.sourceName ?? "" },
                                                        set: { model.importPreview?.sourceName = $0 }))
                    } footer: {
                        Text("文件只导入一次；之后可以选同名的新文件重新导入，只更新有变化的日程。")
                    }
                    Section("\(preview.events.count) 条日程" + (preview.skipped > 0 ? "（跳过 \(preview.skipped) 条）" : "")) {
                        ForEach(preview.events.indices, id: \.self) { index in
                            let event = preview.events[index]
                            Toggle(isOn: Binding(get: { model.importPreview?.events[index].include ?? false },
                                                 set: { model.importPreview?.events[index].include = $0 })) {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(event.title).lineLimit(2)
                                    Text(event.scheduleText + (event.repeatText.map { " · \($0)" } ?? ""))
                                        .font(.caption).foregroundStyle(Theme.subtext)
                                }
                            }
                        }
                    }
                }
                .scrollContentBackground(.hidden).iosBackground()
                .navigationTitle("导入预览").navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button("取消") { model.importPreview = nil; dismiss() } }
                    ToolbarItem(placement: .confirmationAction) {
                        if writing { ProgressView() } else {
                            Button("导入") {
                                writing = true
                                Task { await model.runImport(preview); writing = false }
                            }
                            .disabled(preview.events.allSatisfy { !$0.include })
                        }
                    }
                }
            }
        }
        .tint(Theme.accent)
    }
}
