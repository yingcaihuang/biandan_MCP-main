import SwiftUI

/// 设置里三个二级页面：AI 智能识别、账号与云同步、本地备份与导出。字段和逻辑沿用 macOS SettingsView 的同名分区。
private struct IOSSubSheet<Content: View>: View {
    let title: String
    @Environment(\.dismiss) private var dismiss
    @ViewBuilder var content: Content
    var body: some View {
        NavigationStack {
            Form { content }
                .scrollContentBackground(.hidden)
                .iosBackground()
                .navigationTitle(title)
                .navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .confirmationAction) { Button("完成") { dismiss() } } }
        }
        .tint(Theme.accent)
    }
}

struct IOSAISettingsSheet: View {
    @Environment(AppModel.self) private var model
    @State private var keyDraft = ""
    @State private var keyError: String?
    @State private var testing = false
    @State private var testResult: (ok: Bool, text: String)?

    @State private var decisionKeyDraft = ""
    @State private var decisionKeyError: String?
    @State private var decisionTesting = false
    @State private var decisionTestResult: (ok: Bool, text: String)?
    private var trimmedDecisionKey: String { DecisionKeyStore.normalize(decisionKeyDraft) }
    private var trimmedKey: String { keyDraft.trimmingCharacters(in: .whitespacesAndNewlines) }

    /// 仅 Debug 截图用：BIANDAN_IOS_SHEET=settings-ai-decision 把 AI 决策分区放到最前（simctl 不能滚动）。
    private static var decisionFirst: Bool {
        #if DEBUG
        IOSLaunchSheet.current == "settings-ai-decision"
        #else
        false
        #endif
    }
    var body: some View {
        @Bindable var settings = model
        IOSSubSheet(title: "AI 智能识别") {
            if Self.decisionFirst { decisionSections(settings: $settings) }
            Section {
                Picker("使用 AI", selection: $settings.aiExtractionMode) {
                    ForEach(AIExtractionMode.allCases, id: \.self) { Text($0.title).tag($0) }
                }
                Picker("模型", selection: $settings.aiModelName) {
                    ForEach(AIModelOption.allCases, id: \.rawValue) { Text($0.title).tag($0.rawValue) }
                }
                Toggle("快速添加用 AI", isOn: $settings.quickAddUsesAI)
            } footer: {
                Text(model.aiExtractionMode == .off ? "AI 已关闭，快速添加只用本机规则。" : "快速添加会先让 AI 整理标题、日期、时刻和地点，失败时按本机规则添加。")
            }
            Section("API Key") {
                LabeledContent("状态", value: model.aiKeyConfigured ? "已保存" : "未填写")
                SecureField(model.aiKeyConfigured ? "输入新的可替换" : "sk-…", text: $keyDraft)
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
                Button("保存") { saveKey() }.disabled(trimmedKey.isEmpty)
                if model.aiKeyConfigured {
                    Button("清除", role: .destructive) {
                        AIKeyStore.clear()
                        model.refreshAIKeyStatus()
                        testResult = nil
                    }
                }
                if let keyError { Text(keyError).font(.footnote).foregroundStyle(Theme.overdue) }
                TextField(AIExtractionSettings.defaultBaseURL, text: $settings.aiBaseURL)
                    .textInputAutocapitalization(.never).autocorrectionDisabled().keyboardType(.URL)
            }
            Section {
                Button(testing ? "测试中…" : "测试连接") { test() }.disabled(!model.aiKeyConfigured || testing)
                if let testResult {
                    Text(testResult.text).font(.footnote).foregroundStyle(testResult.ok ? Theme.done : Theme.overdue)
                }
            } footer: {
                Text("API Key 存在本机钥匙串，只发送识别出的文字。")
            }
            if !Self.decisionFirst { decisionSections(settings: $settings) }
        }
        .task {
            model.refreshAIKeyStatus()
            model.refreshDecisionKeyStatus()
        }
    }
    @ViewBuilder private func decisionSections(settings: Bindable<AppModel>) -> some View {
        Section {
            Toggle("先用决策模型判断", isOn: settings.decisionEnabled)
                .disabled(!model.decisionKeyConfigured && !model.decisionEnabled)
            Picker("地域", selection: settings.decisionRegion) {
                ForEach(DecisionRegion.allCases, id: \.self) { Text($0.title).tag($0) }
            }
            TextField("业务空间 ID（llm-…）", text: settings.decisionWorkspace)
                .textInputAutocapitalization(.never).autocorrectionDisabled()
            Picker("灵敏度", selection: settings.decisionSensitivity) {
                ForEach(DecisionSensitivity.allCases, id: \.self) { Text($0.title).tag($0) }
            }
        } header: { Text("AI 决策（可选）") } footer: {
            Text("调用 AI 之前，先把文字发送到阿里云百炼（DashScope）的决策模型，判断有没有日程；判断没有时跳过 AI，省下调用。\(model.decisionSensitivity.caption)")
        }
        Section("DashScope API Key") {
            LabeledContent("状态", value: model.decisionKeyConfigured ? "已保存" : "未填写")
            SecureField(model.decisionKeyConfigured ? "输入新的可替换" : "sk-…", text: $decisionKeyDraft)
                .textInputAutocapitalization(.never).autocorrectionDisabled()
            Button("保存") { saveDecisionKey() }.disabled(trimmedDecisionKey.isEmpty)
            if model.decisionKeyConfigured {
                Button("清除", role: .destructive) {
                    DecisionKeyStore.clear()
                    model.refreshDecisionKeyStatus()
                    model.decisionEnabled = false
                    decisionTestResult = nil
                }
            }
            if let decisionKeyError { Text(decisionKeyError).font(.footnote).foregroundStyle(Theme.overdue) }
        }
        Section {
            Button(decisionTesting ? "测试中…" : "测试决策模型") { testDecision() }
                .disabled(!model.decisionKeyConfigured || decisionTesting
                          || DecisionSettings.endpoint(workspace: model.decisionWorkspace, region: model.decisionRegion) == nil)
            if let decisionTestResult {
                Text(decisionTestResult.text).font(.footnote)
                    .foregroundStyle(decisionTestResult.ok ? Theme.done : Theme.overdue)
            }
        } footer: {
            Text("开启后，识别的文字会发送到 Alibaba DashScope（阿里云百炼），Key 存在本机钥匙串。")
        }
    }
    private func saveDecisionKey() {
        let key = trimmedDecisionKey
        guard !key.isEmpty else { return }
        do {
            try DecisionKeyStore.save(key)
            decisionKeyDraft = ""
            decisionKeyError = nil
            decisionTestResult = nil
            model.refreshDecisionKeyStatus()
        } catch {
            decisionKeyError = error.localizedDescription
        }
    }
    private func testDecision() {
        decisionTesting = true
        decisionTestResult = nil
        let settings = model.decisionSettings()
        let today = model.today
        Task { @MainActor in
            do {
                decisionTestResult = (true, try await DecisionGate.test(settings: settings, today: today))
            } catch {
                decisionTestResult = (false, error.localizedDescription)
            }
            decisionTesting = false
        }
    }

    private func saveKey() {
        let key = trimmedKey
        guard !key.isEmpty else { return }
        do {
            try AIKeyStore.save(key)
            keyDraft = ""
            keyError = nil
            testResult = nil
            model.refreshAIKeyStatus()
        } catch {
            keyError = error.localizedDescription
        }
    }

    private func test() {
        testing = true
        testResult = nil
        let settings = model.aiExtractionSettings()
        let today = model.today
        Task { @MainActor in
            do {
                testResult = (true, try await AIScheduleExtractor.test(settings: settings, today: today))
            } catch {
                testResult = (false, error.localizedDescription)
            }
            testing = false
        }
    }
}

struct IOSSyncSettingsSheet: View {
    @Environment(AppModel.self) private var model
    var body: some View {
        @Bindable var model = model
        IOSSubSheet(title: "账号与云同步") {
            Section("账号") {
                LabeledContent("昵称", value: model.profile.displayName)
            }
            Section("同步") {
                LabeledContent("上次同步", value: model.lastSyncedAt.map { $0.formatted(date: .abbreviated, time: .shortened) } ?? "尚未同步")
                Picker("同步间隔", selection: $model.syncIntervalMinutes) {
                    ForEach([1, 5, 15, 30, 60], id: \.self) { Text($0 == 60 ? "1 小时" : "\($0) 分钟").tag($0) }
                }
                Button("立即同步") { Task { _ = await model.syncNow() } }
                    .disabled(model.authState != .signedIn || model.syncStatus.isSyncing)
                if let error = model.lastError { Text(error).font(.footnote).foregroundStyle(Theme.overdue) }
            }
            Section {
                LabeledContent("本地数据", value: "\(model.snapshot.lists.count) 个分类 · \(model.snapshot.tasks.count) 个任务")
                if model.outboxPending > 0 { LabeledContent("等待上传", value: "\(model.outboxPending) 条") }
            } footer: {
                Text("多台设备登录同一账号，通过云同步保持一致。")
            }
        }
    }
}

struct IOSBackupSettingsSheet: View {
    @Environment(AppModel.self) private var model
    @State private var backingUp = false
    var body: some View {
        IOSSubSheet(title: "本地备份与导出") {
            Section {
                ForEach(ExportFormat.allCases) { format in
                    Button { model.exportData(format) } label: {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(format.title).foregroundStyle(Theme.text)
                            Text(format.detail).font(.footnote).foregroundStyle(Theme.subtext)
                        }
                    }
                }
                if let notice = model.exportNotice { Text(notice).font(.footnote).foregroundStyle(Theme.subtext) }
            } header: { Text("导出") } footer: {
                Text("文件保存在「文件」App 的「在我的 iPhone/iPad 上 → 便单」。导出是只读的，不会改动云端数据。")
            }
            Section {
                LabeledContent("上次备份", value: model.lastBackupAt.map { $0.formatted(date: .abbreviated, time: .shortened) } ?? "还没有备份")
                Button(backingUp ? "备份中…" : "立即备份") {
                    Task {
                        backingUp = true
                        await model.backupNow()
                        backingUp = false
                    }
                }.disabled(backingUp)
            } header: { Text("本地自动备份") } footer: {
                Text("每天第一次同步成功后自动保存一份完整 JSON 备份，保留最近 7 份。")
            }
        }
    }
}

/// SystemCalendarSheet 是 macOS 样式的固定 560×560 版面；在 iOS 上按可用宽度等比缩放，不改共享视图。
struct IOSSystemCalendarWrapper: View {
    @Environment(AppModel.self) private var model
    var body: some View {
        GeometryReader { proxy in
            let scale = min(1, proxy.size.width / 560, proxy.size.height / 560)
            SystemCalendarSheet()
                .environment(model)
                .frame(width: 560, height: 560)
                .scaleEffect(scale, anchor: .topLeading)
                .frame(width: proxy.size.width, height: proxy.size.height, alignment: .topLeading)
        }
    }
}
