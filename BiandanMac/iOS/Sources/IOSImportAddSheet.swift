import SwiftUI
import UIKit
/// 同步周期选择：一张卡片列出全部周期，当前项打勾，下面是这一项的说明。添加向导用。
struct IOSImportPeriodList: View {
    @Binding var period: ImportSyncPeriod
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            IOSSettingsCard(title: "同步周期") {
                ForEach(Array(ImportSyncPeriod.choices.enumerated()), id: \.element) { index, choice in
                    if index > 0 { IOSSettingsDivider() }
                    Button { period = choice } label: {
                        HStack {
                            Text(choice.title).font(.body).foregroundStyle(Theme.text)
                            Spacer(minLength: 8)
                            if choice == period { Image(systemName: "checkmark").font(.body.weight(.semibold)).foregroundStyle(Theme.accent) }
                        }
                        .padding(.horizontal, 14).padding(.vertical, 8).frame(minHeight: 44).contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(choice == period ? .isSelected : [])
                }
            }
            Text(period.caption).font(.footnote).foregroundStyle(Theme.subtext).padding(.horizontal, 6)
        }
    }
}
/// 添加来源向导（URL 订阅 / CalDAV / 系统日历）。每个来源在最后一步选自己的同步周期。
struct IOSImportAddSheet: View {
    let kind: IOSImportKind
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @State private var step: IOSImportStep
    @State private var address = ""
    @State private var name = ""
    @State private var period: ImportSyncPeriod = .manual
    @State private var periodReady = false
    @State private var presetID = CalDAVPreset.all[0].id
    @State private var server = CalDAVPreset.all[0].server
    @State private var username = ""
    @State private var password = ""
    @State private var calendars: [CalDAVCalendar] = []
    @State private var connectedServer: URL?
    @State private var selected: Set<String> = []
    @State private var access: SystemCalendarAccess = .notDetermined
    @State private var systemCalendars: [SystemCalendarInfo] = []
    @State private var systemSelected: Set<String> = []
    @State private var detent: PresentationDetent = .medium
    @State private var busy = false
    @State private var errorText: String?
    init(kind: IOSImportKind) {
        self.kind = kind
        _step = State(initialValue: IOSImportStep.steps(for: kind).first ?? .urlAddress)
    }
    private var preset: CalDAVPreset { CalDAVPreset.all.first { $0.id == presetID } ?? CalDAVPreset.all[0] }
    private var accountLabel: String { preset.id == "custom" ? (connectedServer?.host ?? "") : preset.name }
    private var pickedCount: Int { kind == .system ? pendingSystem.count : selected.count }
    private var addedSystemIDs: Set<String> { Set(model.importSources.filter { $0.kind == .system }.map(\.address)) }
    private var pendingSystem: [SystemCalendarInfo] {
        let added = addedSystemIDs
        return systemCalendars.filter { systemSelected.contains($0.id) && !added.contains($0.id) }
    }
    private var canAdvance: Bool {
        IOSImportRules.canAdvance(step, address: address, server: server, username: username, password: password,
                                  pickedCalendars: pickedCount) && !busy
            && (kind != .system || access == .granted)
    }
    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 18) {
                    switch step {
                    case .urlAddress: urlAddressStep
                    case .urlPeriod: urlPeriodStep
                    case .caldavAccount: caldavAccountStep
                    case .caldavCalendars: caldavCalendarsStep
                    case .systemCalendars: systemStep
                    }
                    if let errorText {
                        Label(errorText, systemImage: "exclamationmark.triangle.fill")
                            .font(.footnote).foregroundStyle(Theme.overdue)
                            .frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, 6)
                    }
                }
                .frame(maxWidth: 560).padding(.horizontal, 16).padding(.bottom, 24)
                .frame(maxWidth: .infinity)
            }
            .scrollDismissesKeyboard(.interactively)
            .iosBackground()
            .navigationTitle("\(kind.title) · \(step.title)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    if let previous = step.previous(in: kind) {
                        Button("上一步") { errorText = nil; step = previous }.disabled(busy)
                    } else {
                        Button("取消") { dismiss() }
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    if busy { ProgressView() } else {
                        Button(IOSImportRules.primaryTitle(step, kind: kind, picked: pickedCount)) { advance() }.disabled(!canAdvance)
                    }
                }
            }
        }
        .tint(Theme.accent)
        .presentationDetents([.medium, .large], selection: $detent)
        .presentationDragIndicator(.visible)
        .onAppear {
            if !periodReady { period = model.newSourcePeriod; periodReady = true }
            if kind == .system { reloadSystem(refresh: false) }
            #if DEBUG
            if kind == .url, IOSLaunchSheet.current == "settings-import-add", address.isEmpty {
                address = "https://calendar.example.com/team.ics"
                name = "团队日历"
                step = .urlPeriod
                detent = .large
            }
            #endif
        }
        .onDisappear { password = "" }
        .onChange(of: step) { _, new in detent = (new == .urlAddress || new == .caldavAccount) ? .medium : .large }
        .onChange(of: presetID) { _, _ in server = preset.server }
    }
    // MARK: 步骤
    private var urlAddressStep: some View {
        VStack(alignment: .leading, spacing: 8) {
            IOSSettingsCard(title: "订阅地址") {
                TextField("webcal:// 或 https://…", text: $address)
                    .textInputAutocapitalization(.never).autocorrectionDisabled().keyboardType(.URL)
                    .padding(14).onSubmit { if canAdvance { advance() } }
                IOSSettingsDivider()
                TextField("名称（留空用域名）", text: $name).padding(14)
            }
            Text("只读取，不会修改原日历。订阅地址常带访问凭证，不会写进日志。")
                .font(.footnote).foregroundStyle(Theme.subtext).padding(.horizontal, 6)
        }
    }
    private var urlPeriodStep: some View {
        VStack(spacing: 18) {
            IOSSettingsCard(title: "订阅") {
                HStack { Text("名称").foregroundStyle(Theme.subtext); Spacer(); Text(displayName).foregroundStyle(Theme.text).lineLimit(1) }
                    .padding(14)
            }
            IOSImportPeriodList(period: $period)
        }
    }
    private var displayName: String {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? IOSImportRules.defaultName(forAddress: address) : trimmed
    }
    private var caldavAccountStep: some View {
        VStack(alignment: .leading, spacing: 8) {
            IOSSettingsCard(title: "账户") {
                HStack {
                    Text("服务").foregroundStyle(Theme.text)
                    Spacer()
                    Picker("", selection: $presetID) {
                        ForEach(CalDAVPreset.all) { Text($0.name).tag($0.id) }
                    }.labelsHidden().pickerStyle(.menu)
                }
                .padding(.horizontal, 14).padding(.vertical, 6)
                IOSSettingsDivider()
                TextField("服务器地址", text: $server)
                    .textInputAutocapitalization(.never).autocorrectionDisabled().keyboardType(.URL).padding(14)
                IOSSettingsDivider()
                TextField("用户名", text: $username)
                    .textInputAutocapitalization(.never).autocorrectionDisabled().textContentType(.username).padding(14)
                IOSSettingsDivider()
                SecureField("专用密码", text: $password).textContentType(.password).padding(14)
            }
            Text("\(preset.hint)。密码只保存在这台设备的钥匙串里。")
                .font(.footnote).foregroundStyle(Theme.subtext).padding(.horizontal, 6)
        }
    }
    private var caldavCalendarsStep: some View {
        VStack(spacing: 18) {
            IOSSettingsCard(title: "找到 \(calendars.count) 个日历") {
                ForEach(Array(calendars.enumerated()), id: \.element.id) { index, calendar in
                    if index > 0 { IOSSettingsDivider() }
                    selectRow(title: calendar.name,
                              subtitle: "导入到分类「\(AppModel.caldavSourceName(account: accountLabel, calendar: calendar.name))」",
                              color: CalDAVConnectSheet.color(calendar.color), on: selected.contains(calendar.id)) {
                        if selected.contains(calendar.id) { selected.remove(calendar.id) } else { selected.insert(calendar.id) }
                    }
                }
            }
            IOSImportPeriodList(period: $period)
        }
    }
    private var systemStep: some View {
        VStack(spacing: 18) {
            switch access {
            case .granted:
                if systemCalendars.isEmpty {
                    infoCard("设备上没有可读取的日历。可以在 iOS「设置 → 日历 → 账户」里添加账户后回来。")
                } else {
                    IOSSettingsCard(title: "选择日历") {
                        ForEach(Array(systemCalendars.enumerated()), id: \.element.id) { index, info in
                            if index > 0 { IOSSettingsDivider() }
                            let added = addedSystemIDs.contains(info.id)
                            selectRow(title: info.title, subtitle: added ? "已添加" : "\(info.account) · \(info.kindTitle)",
                                      color: CalDAVConnectSheet.color(info.colorHex), on: systemSelected.contains(info.id) || added) {
                                if added { return }
                                if systemSelected.contains(info.id) { systemSelected.remove(info.id) } else { systemSelected.insert(info.id) }
                            }
                            .opacity(added ? 0.5 : 1)
                        }
                    }
                    IOSImportPeriodList(period: $period)
                    Text("已经用 CalDAV 导入过的账户，不要在这里再选它的日历，否则会重复。")
                        .font(.footnote).foregroundStyle(Theme.subtext).padding(.horizontal, 6)
                }
            case .notDetermined:
                permissionCard("需要读取日历的权限，才能列出设备上的日历。只读，不会修改。", button: "允许访问日历") { requestSystem() }
            case .denied, .writeOnly:
                permissionCard("没有日历的完全访问权限。请在系统设置里允许「便单」完全访问日历。", button: "打开系统设置") {
                    if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
                }
            }
        }
    }
    // MARK: 小组件
    private func selectRow(title: String, subtitle: String, color: Color, on: Bool, toggle: @escaping () -> Void) -> some View {
        Button(action: toggle) {
            HStack(spacing: 10) {
                Image(systemName: on ? "checkmark.circle.fill" : "circle").font(.title3).foregroundStyle(on ? Theme.accent : Theme.subtext.opacity(0.5))
                Circle().fill(color).frame(width: 10, height: 10)
                VStack(alignment: .leading, spacing: 1) {
                    Text(title).font(.body).foregroundStyle(Theme.text).lineLimit(1)
                    Text(subtitle).font(.caption).foregroundStyle(Theme.subtext).lineLimit(2)
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 14).padding(.vertical, 8).frame(minHeight: 48).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
    private func infoCard(_ text: String) -> some View {
        Text(text).font(.footnote).foregroundStyle(Theme.subtext).padding(14).frame(maxWidth: .infinity, alignment: .leading)
            .background(Color.white.opacity(0.78), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
    }
    private func permissionCard(_ text: String, button: String, action: @escaping () -> Void) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(text).font(.footnote).foregroundStyle(Theme.text)
            Button(button, action: action).buttonStyle(.borderedProminent)
        }
        .padding(14).frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.white.opacity(0.78), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
    }
    // MARK: 动作
    private func advance() {
        errorText = nil
        switch step {
        case .urlAddress: step = .urlPeriod
        case .urlPeriod: addURL()
        case .caldavAccount: connect()
        case .caldavCalendars: addCalDAV()
        case .systemCalendars: addSystem()
        }
    }
    private func connect() {
        guard let url = CalDAVClient.serverURL(server) else {
            errorText = CalDAVError.invalidAddress.localizedDescription
            return
        }
        let client = CalDAVClient(credentials: CalDAVCredentials(username: username.trimmingCharacters(in: .whitespacesAndNewlines), password: password))
        busy = true
        Task {
            defer { busy = false }
            do {
                let found = try await client.discover(server: url)
                connectedServer = url
                calendars = found
                selected = Set(found.map(\.id))
                step = .caldavCalendars
            } catch {
                errorText = error.localizedDescription
            }
        }
    }
    private func addURL() {
        let address = address, name = name, period = period
        busy = true
        Task {
            await model.addURLSource(address: ICSSubscription.url(address)?.absoluteString ?? address, name: name, period: period)
            busy = false
            dismiss()
        }
    }
    private func addCalDAV() {
        let chosen = calendars.filter { selected.contains($0.id) }
        let login = CalDAVCredentials(username: username.trimmingCharacters(in: .whitespacesAndNewlines), password: password)
        let account = accountLabel, period = period
        busy = true
        Task {
            await model.addCalDAVSources(account: account, credentials: login, calendars: chosen, period: period)
            password = ""
            busy = false
            dismiss()
        }
    }
    private func addSystem() {
        let chosen = pendingSystem, period = period
        busy = true
        Task {
            await model.addSystemSources(chosen, period: period)
            busy = false
            dismiss()
        }
    }
    private func reloadSystem(refresh: Bool) {
        if refresh { SystemCalendarImport.refreshSources() }
        access = SystemCalendarImport.access
        systemCalendars = access == .granted ? SystemCalendarImport.calendars() : []
    }
    private func requestSystem() {
        busy = true
        Task {
            access = await SystemCalendarImport.requestAccess()
            busy = false
            reloadSystem(refresh: true)
        }
    }
}
