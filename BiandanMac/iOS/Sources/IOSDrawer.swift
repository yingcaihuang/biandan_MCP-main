import SwiftUI
/// 左侧抽屉：「视图」（与 macOS 侧栏同顺序，带数量角标）+「分类」（颜色点 + 数量 + 添加按钮）。
struct IOSDrawer: View {
    @Environment(AppModel.self) private var model
    var onSelect: (SidebarItem) -> Void
    @State private var showAddList = false
    var body: some View {
        let counts = model.counts
        let conflictCount = model.scheduleConflicts.count
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text("便单").font(.system(size: 28, weight: .bold)).foregroundStyle(Theme.text)
                viewsCard(counts: counts, conflictCount: conflictCount)
                categoriesCard(counts: counts)
            }
            .padding(16)
            .padding(.top, 40)
        }
        .sheet(isPresented: $showAddList) { IOSAddListSheet().environment(model) }
    }
    private func viewsCard(counts: SidebarCounts, conflictCount: Int) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            header("视图") { EmptyView() }
            ForEach(IOSDrawerModel.viewItems, id: \.self) { item in
                let n = IOSDrawerModel.badge(item: item, counts: counts, conflictCount: conflictCount)
                let alert = IOSDrawerModel.isAlert(item, count: n)
                row(icon: item.systemImage, tint: alert ? Theme.overdue : IOSColors.selectedOrange,
                    title: model.title(for: item), count: n, alert: alert) { onSelect(item) }
            }
        }
        .padding(.horizontal, 14)
        .iosGlassCard()
    }
    private func categoriesCard(counts: SidebarCounts) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            header("分类") {
                Button { showAddList = true } label: {
                    Image(systemName: "plus").font(.system(size: 15, weight: .semibold)).foregroundStyle(IOSColors.selectedOrange)
                }
                .accessibilityLabel("添加待办单")
            }
            ForEach(model.snapshot.lists) { list in
                row(icon: "circle.fill", tint: list.swatch, title: list.displayName,
                    count: IOSDrawerModel.listBadge(list.id3, counts: counts), alert: false) { onSelect(.list(list.id)) }
            }
        }
        .padding(.horizontal, 14)
        .iosGlassCard()
    }
    private func header<T: View>(_ title: String, @ViewBuilder trailing: () -> T) -> some View {
        HStack {
            Text(title).font(.footnote.weight(.semibold)).foregroundStyle(Theme.subtext)
            Spacer()
            trailing()
        }
        .padding(.top, 12).padding(.bottom, 4)
    }
    private func row(icon: String, tint: Color, title: String, count: Int, alert: Bool, action: @escaping () -> Void) -> some View {
        VStack(spacing: 0) {
            Button(action: action) {
                HStack(spacing: 12) {
                    Image(systemName: icon).foregroundStyle(tint).frame(width: 22)
                    Text(title).foregroundStyle(alert ? Theme.overdue : Theme.text)
                    Spacer()
                    if count > 0 {
                        Text("\(count)").font(.footnote.weight(alert ? .bold : .regular))
                            .foregroundStyle(alert ? Theme.overdue : Theme.subtext)
                    }
                }
                .padding(.vertical, 11)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            Divider()
        }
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
