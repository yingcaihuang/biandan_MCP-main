import SwiftUI
import UniformTypeIdentifiers
/// 设置 →「导入日程」：添加来源、已导入的日历（每个显示自己的同步周期）、同步选项和日志入口。
struct IOSImportHubView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @State private var adding: IOSImportKind?
    @State private var editing: ImportSource?
    @State private var logSource: ImportSource?
    @State private var showLog = false
    @State private var removing: ImportSource?
    @State private var pickingFile = false
    private var signedIn: Bool { model.authState == .signedIn }
    private var demo: Bool {
        #if DEBUG
        return IOSDemo.isEnabled
        #else
        return false
        #endif
    }
    var body: some View {
        @Bindable var model = model
        NavigationStack {
            ScrollView {
                VStack(spacing: 18) {
                    if let notice = model.importNotice { noticeCard(notice) }
                    addCard
                    sourcesCard
                    syncCard
                }
                .frame(maxWidth: 640)
                .padding(.horizontal, 16).padding(.bottom, 28)
                .frame(maxWidth: .infinity)
            }
            .iosBackground()
            .navigationTitle("导入日程")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("完成") { dismiss() } } }
        }
        .tint(Theme.accent)
        .sheet(item: $adding) { kind in
            IOSImportAddSheet(kind: kind).environment(model).iosFormSheetSizing()
        }
        .sheet(item: $editing) { source in
            IOSImportEditSheet(source: source).environment(model).iosFormSheetSizing()
        }
        .sheet(isPresented: $showLog) {
            IOSImportLogView(source: logSource).environment(model).iosFormSheetSizing()
        }
        .sheet(item: $model.importPreview) { _ in
            IOSImportPreviewSheet().environment(model).iosFormSheetSizing()
        }
        .fileImporter(isPresented: $pickingFile, allowedContentTypes: [UTType(filenameExtension: "ics"), .calendarEvent].compactMap { $0 }) { result in
            guard case .success(let url) = result else { return }
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            model.loadImportFile(url)
        }
        .confirmationDialog("移除「\(removing?.name ?? "")」？", isPresented: Binding(get: { removing != nil }, set: { if !$0 { removing = nil } }),
                            titleVisibility: .visible) {
            Button("移除来源", role: .destructive) {
                if let removing { model.removeImportSource(removing) }
                removing = nil
            }
        } message: {
            Text("会同时删除保存的密码和同步记录；已导入的任务保留在分类里。")
        }
        .onAppear {
            if !demo { model.reloadImportSources() }
            #if DEBUG
            // 演示预设：等弹层动画结束再叠第二层，否则 SwiftUI 会丢掉这次 present。
            let launch = IOSLaunchSheet.current
            if launch == "settings-import-add" || launch == "settings-import-log" {
                Task { @MainActor in
                    try? await Task.sleep(for: .seconds(1))
                    if launch == "settings-import-add" { adding = .url } else { logSource = nil; showLog = true }
                }
            }
            #endif
        }
    }
    // MARK: 卡片
    private var addCard: some View {
        IOSSettingsCard(title: "添加来源") {
            if !signedIn {
                Text("请先登录账号，再添加来源。").font(.footnote).foregroundStyle(Theme.subtext)
                    .frame(maxWidth: .infinity, alignment: .leading).padding(14)
            } else {
                ForEach(Array(IOSImportKind.allCases.enumerated()), id: \.element.id) { index, kind in
                    if index > 0 { IOSSettingsDivider() }
                    Button { kind == .file ? (pickingFile = true) : (adding = kind) } label: { kindRow(kind) }
                        .buttonStyle(.plain)
                }
            }
        }
    }
    private func kindRow(_ kind: IOSImportKind) -> some View {
        HStack(spacing: 12) {
            Image(systemName: kind.icon).font(.system(size: 14, weight: .semibold)).foregroundStyle(.white)
                .frame(width: 30, height: 30)
                .background(Theme.accent.gradient, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
            VStack(alignment: .leading, spacing: 2) {
                Text(kind.title).font(.body).foregroundStyle(Theme.text)
                Text(kind.subtitle).font(.caption).foregroundStyle(Theme.subtext).fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 8)
            Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(Theme.subtext.opacity(0.6))
        }
        .padding(.horizontal, 14).padding(.vertical, 10).frame(minHeight: 52).contentShape(Rectangle())
    }
    private var sourcesCard: some View {
        IOSSettingsCard(title: "已导入的日历") {
            let sources = IOSImportRules.sorted(model.importSources)
            if sources.isEmpty {
                Text("还没有来源。添加后，每个来源按自己的同步周期更新。").font(.footnote).foregroundStyle(Theme.subtext)
                    .frame(maxWidth: .infinity, alignment: .leading).padding(14)
            }
            ForEach(Array(sources.enumerated()), id: \.element.id) { index, source in
                if index > 0 { IOSSettingsDivider() }
                sourceRow(source)
            }
        }
    }
    private func sourceRow(_ source: ImportSource) -> some View {
        let list = model.snapshot.list(source.listID)
        let info = IOSImportRowInfo.make(source, categoryName: list?.displayName, defaultMinutes: model.importSyncIntervalMinutes,
                                         error: model.importSyncErrors[source.id], format: AppModel.importTimeText)
        let busy = model.importSyncing.contains(source.id) || model.importQueued(source.id)
        return HStack(alignment: .top, spacing: 12) {
            Image(systemName: info.icon).font(.system(size: 14, weight: .semibold)).foregroundStyle(.white)
                .frame(width: 30, height: 30)
                .background((list?.swatch ?? Theme.subtext).gradient, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 6) {
                    Text(info.name).font(.body.weight(.semibold)).foregroundStyle(Theme.text).lineLimit(1)
                    if let tag = info.tag { sourceTag(tag.text, color: tag == .completed ? Theme.done : Theme.overdue) }
                }
                Label(info.periodText, systemImage: "arrow.triangle.2.circlepath")
                    .font(.footnote.weight(.medium)).foregroundStyle(Theme.accent)
                Text("\(info.kindLabel) · 分类「\(info.categoryName)」").font(.caption).foregroundStyle(Theme.subtext).lineLimit(1)
                Text(info.syncText).font(.caption).foregroundStyle(Theme.subtext)
                if let progress = model.importProgress[source.id], progress.total > 0 {
                    ProgressView(value: Double(progress.done), total: Double(progress.total))
                    Text("正在写入便单 \(progress.done)/\(progress.total)").font(.caption).foregroundStyle(Theme.accent)
                } else if busy {
                    Text(model.importSyncing.contains(source.id) ? "正在读取日历…" : "排队中").font(.caption).foregroundStyle(Theme.accent)
                }
                if let problem = info.problem {
                    Text(problem).font(.caption).foregroundStyle(Theme.overdue).lineLimit(3)
                }
            }
            Spacer(minLength: 4)
            if busy { ProgressView().controlSize(.small).padding(.top, 6) }
            Menu {
                if info.canSync {
                    Button { Task { await model.syncImportSource(source, manual: true) } } label: { Label("立即同步", systemImage: "arrow.clockwise") }
                        .disabled(busy)
                }
                Button { editing = source } label: { Label("编辑", systemImage: "pencil") }
                Button { logSource = source; showLog = true } label: { Label("同步日志", systemImage: "list.bullet.rectangle") }
                Button(role: .destructive) { removing = source } label: { Label("移除", systemImage: "trash") }
            } label: {
                Image(systemName: "ellipsis.circle").font(.system(size: 22)).foregroundStyle(Theme.subtext)
                    .frame(width: 44, height: 44).contentShape(Rectangle())
            }
            .accessibilityLabel("「\(source.name)」的操作")
        }
        .padding(.horizontal, 14).padding(.vertical, 10)
        .contentShape(Rectangle())
        .contextMenu {
            if info.canSync {
                Button { Task { await model.syncImportSource(source, manual: true) } } label: { Label("立即同步", systemImage: "arrow.clockwise") }
            }
            Button { editing = source } label: { Label("编辑", systemImage: "pencil") }
            Button(role: .destructive) { removing = source } label: { Label("移除", systemImage: "trash") }
        }
    }
    private func sourceTag(_ text: String, color: Color) -> some View {
        Text(text).font(.caption2.weight(.semibold)).foregroundStyle(color)
            .padding(.horizontal, 6).padding(.vertical, 2).background(color.opacity(0.14), in: Capsule())
    }
    private var syncCard: some View {
        @Bindable var model = model
        return VStack(alignment: .leading, spacing: 8) {
            IOSSettingsCard(title: "同步") {
                HStack {
                    Text("新来源默认周期").font(.body).foregroundStyle(Theme.text)
                    Spacer(minLength: 8)
                    Picker("", selection: $model.importSyncIntervalMinutes) {
                        ForEach(AppModel.importSyncChoices, id: \.self) { Text(AppModel.importIntervalTitle($0)).tag($0) }
                    }.labelsHidden().pickerStyle(.menu)
                }
                .padding(.horizontal, 14).padding(.vertical, 6).frame(minHeight: 52)
                IOSSettingsDivider()
                HStack {
                    Text("同步异常时通知").font(.body).foregroundStyle(Theme.text)
                    Spacer(minLength: 8)
                    Toggle("", isOn: $model.importNotifyFailures).labelsHidden()
                }
                .padding(.horizontal, 14).padding(.vertical, 8).frame(minHeight: 52)
                IOSSettingsDivider()
                Button { logSource = nil; showLog = true } label: {
                    HStack {
                        Text("查看同步日志").font(.body).foregroundStyle(Theme.text)
                        Spacer(minLength: 8)
                        Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(Theme.subtext.opacity(0.6))
                    }
                    .padding(.horizontal, 14).padding(.vertical, 8).frame(minHeight: 52).contentShape(Rectangle())
                }.buttonStyle(.plain)
            }
            Text("\(IOSImportRules.autoSyncFootnote)\(IOSImportRules.onceFootnote)")
                .font(.footnote).foregroundStyle(Theme.subtext).padding(.horizontal, 6)
        }
    }
    private func noticeCard(_ text: String) -> some View {
        HStack(alignment: .top, spacing: 8) {
            Image(systemName: "info.circle.fill").foregroundStyle(Theme.accent)
            Text(text).font(.footnote).foregroundStyle(Theme.text).fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 4)
            Button { model.importNotice = nil } label: { Image(systemName: "xmark").font(.caption.weight(.bold)).foregroundStyle(Theme.subtext) }
                .accessibilityLabel("关闭提示")
        }
        .padding(12).frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.white.opacity(0.78), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
    }
}
