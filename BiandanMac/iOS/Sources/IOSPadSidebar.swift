import SwiftUI

/// iPad 侧栏：视图、打卡 / 番茄钟、分类，底栏设置按钮。选中写入 AppModel.sidebarSelection。
struct IOSPadSidebar: View {
    @Environment(AppModel.self) private var model
    @Environment(\.iosShowSettings) private var showSettings
    @State private var showAddList = false

    private static let extraPages: [(item: SidebarItem, title: String, icon: String)] = [
        (.habits, "打卡", "checkmark.seal"), (.focus, "番茄钟", "timer"),
    ]

    var body: some View {
        @Bindable var model = model
        List(selection: $model.sidebarSelection) {
            Section("视图") {
                ForEach(IOSDrawerModel.viewItems, id: \.self) { item in
                    let n = IOSBadge.count(model, item)
                    Label(item.title, systemImage: item.systemImage)
                        .foregroundStyle(IOSDrawerModel.isAlert(item, count: n) ? Theme.overdue : Theme.text)
                        .badge(n)
                        .tag(item)
                        .hoverEffect(.highlight)
                }
                ForEach(Self.extraPages, id: \.item) { page in
                    Label(page.title, systemImage: page.icon).tag(page.item).hoverEffect(.highlight)
                }
            }
            Section("分类") {
                ForEach(model.snapshot.lists) { list in
                    Label(list.displayName, systemImage: SidebarItem.list(list.id).systemImage)
                        .badge(IOSDrawerModel.listBadge(list.id3, counts: model.counts))
                        .tag(SidebarItem.list(list.id))
                        .hoverEffect(.highlight)
                }
                Button { showAddList = true } label: {
                    Label("添加待办单", systemImage: "plus.circle")
                }
            }
        }
        .navigationTitle("便单")
        .toolbar {
            ToolbarItem(placement: .bottomBar) {
                Button(action: showSettings) { Label("设置", systemImage: "gearshape") }
            }
        }
        .sheet(isPresented: $showAddList) {
            IOSAddListSheet()
                .environment(model)
        }
    }
}
