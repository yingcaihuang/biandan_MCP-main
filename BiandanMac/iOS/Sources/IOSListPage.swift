import SwiftUI

/// iPhone「清单」页：标题栏 + 搜索 + 待办卡片列表。
struct IOSListPage: View {
    @Environment(AppModel.self) private var model
    var onMenu: () -> Void
    var onAI: () -> Void
    var onAvatar: () -> Void
    @AppStorage(IOSFabPlacement.storageKey) private var fabStored = ""

    var body: some View {
        @Bindable var model = model
        let selection = model.sidebarSelection ?? .all
        let items = model.items(for: selection)
        let listID: String? = { if case .list(let id) = selection { return id }; return nil }()
        NavigationStack {
            VStack(spacing: 8) {
                IOSHeaderBar(title: model.title(for: selection), onMenu: onMenu, onAI: onAI, onAvatar: onAvatar)
                IOSSearchField(text: $model.searchText)
                IOSTimelineSlot(page: .list, item: selection)
                if selection == .conflicts {
                    IOSConflictList()
                } else {
                List {
                    if items.isEmpty {
                        ContentUnavailableView("没有待办", systemImage: "checkmark.circle",
                                               description: Text(model.syncStatus.isSyncing ? "正在同步…" : "下拉刷新，或点右下角新建。"))
                            .padding(.top, 60)
                            .listRowBackground(Color.clear)
                            .listRowSeparator(.hidden)
                    }
                    ForEach(items) { item in
                        IOSOccurrenceRow(item: item, hideListID: listID)
                            .iosOpensDetail(item)
                            .listRowInsets(EdgeInsets(top: 5, leading: 16, bottom: 5, trailing: 16))
                    }
                }
                .listStyle(.plain)
                .scrollContentBackground(.hidden)
                // 完成后离开、新建、改期时，其余卡片用弹簧补位（超过 200 条不做动画）。
                .motionRows(items.map(\.id))
                .contentMargins(.bottom, IOSFabMetrics.contentInset(.parse(fabStored), pad: false, hasAccessory: false), for: .scrollContent)
                .refreshable {
                    #if DEBUG
                    if IOSDemo.isEnabled { return }
                    #endif
                    _ = await model.syncNow()
                }
                }
            }
            .iosBackground()
            // 只保留「+」：原先上方的日历小按钮会跳到日历标签，和底部标签栏重复，用户认为是误导，已移除。
            .iosFloatingAdd(action: { model.newTaskPreset = model.makeNewTaskPreset() })
            .toolbar(.hidden, for: .navigationBar)
        }
    }
}
