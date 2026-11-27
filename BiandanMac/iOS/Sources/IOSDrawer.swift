import SwiftUI

/// 左侧抽屉：分段（全部 / 单日 / 浏览）+ 两组卡片 + 添加待办单。
struct IOSDrawer: View {
    @Environment(AppModel.self) private var model
    var onSelect: (SidebarItem) -> Void
    @State private var segment = 0
    @State private var showAddList = false

    private static let singleDay: [SidebarItem] = [.today, .overdue, .next7, .undated]
    private static let browse: [SidebarItem] = [.completed, .abandoned, .conflicts]

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text("便单").font(.system(size: 28, weight: .bold)).foregroundStyle(Theme.text)
                Picker("范围", selection: $segment) {
                    Text("全部").tag(0)
                    Text("单日").tag(1)
                    Text("浏览").tag(2)
                }
                .pickerStyle(.segmented)
                switch segment {
                case 0: allSegment
                case 1: group(Self.singleDay.map { Row(item: $0, color: nil) })
                default: group(Self.browse.map { Row(item: $0, color: nil) })
                }
            }
            .padding(16)
            .padding(.top, 40)
        }
        .sheet(isPresented: $showAddList) { IOSAddListSheet().environment(model) }
    }

    private struct Row: Identifiable {
        let item: SidebarItem
        let color: Color?
        var id: SidebarItem { item }
    }

    private var topRows: [Row] {
        var rows = [Row(item: .all, color: nil)]
        if let d = model.snapshot.lists.first(where: \.isDefault) { rows.append(Row(item: .list(d.id), color: d.swatch)) }
        rows.append(Row(item: .collected, color: nil))
        rows.append(Row(item: .important, color: nil))
        return rows
    }

    @ViewBuilder private var allSegment: some View {
        group(topRows)
        group(model.snapshot.lists.filter { !$0.isDefault }.map { Row(item: .list($0.id), color: $0.swatch) }) {
            Button { showAddList = true } label: {
                HStack {
                    Text("添加待办单").foregroundStyle(Theme.text)
                    Spacer()
                    Image(systemName: "chevron.right").font(.footnote).foregroundStyle(Theme.subtext)
                }
                .padding(.vertical, 12)
            }
        }
    }

    private func group(_ rows: [Row]) -> some View { group(rows) { EmptyView() } }

    private func group<Footer: View>(_ rows: [Row], @ViewBuilder footer: () -> Footer) -> some View {
        VStack(spacing: 0) {
            ForEach(rows) { row in
                Button { onSelect(row.item) } label: {
                    HStack(spacing: 12) {
                        if let color = row.color {
                            Image(systemName: "folder.fill").foregroundStyle(color)
                        } else {
                            Image(systemName: row.item.systemImage).foregroundStyle(IOSColors.selectedOrange)
                        }
                        Text(model.title(for: row.item)).foregroundStyle(Theme.text)
                        Spacer()
                        let n = IOSBadge.count(model, row.item)
                        if n > 0 { Text("\(n)").font(.footnote).foregroundStyle(Theme.subtext) }
                    }
                    .padding(.vertical, 12)
                }
                Divider()
            }
            footer()
        }
        .padding(.horizontal, 14)
        .iosGlassCard()
    }
}

/// 添加待办单：名称 + 颜色，调用 AppModel.createList（与 macOS 相同的命令）。
struct IOSAddListSheet: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @State private var name = ""
    @State private var colorIndex = 1
    @State private var saving = false

    var body: some View {
        NavigationStack {
            Form {
                Section("名称") { TextField("例如：工作", text: $name) }
                Section("颜色") {
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 8), spacing: 12) {
                        ForEach(1...8, id: \.self) { index in
                            Button { colorIndex = index } label: {
                                Circle().fill(ListColor(sortIndex: 0, colorIndex: index).color)
                                    .frame(width: 28, height: 28)
                                    .overlay(Circle().stroke(Theme.text, lineWidth: colorIndex == index ? 2 : 0).padding(-3))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                if let error = model.operationError { Text(error).foregroundStyle(Theme.overdue) }
            }
            .navigationTitle("添加待办单")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("创建") {
                        saving = true
                        Task {
                            let ok = await model.createList(name: name.trimmingCharacters(in: .whitespacesAndNewlines),
                                                            colorIndex: colorIndex, select: false) != nil
                            saving = false
                            if ok { dismiss() }
                        }
                    }
                    .disabled(saving || name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
        }
        .presentationDetents([.medium])
    }
}
