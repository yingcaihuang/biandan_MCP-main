import SwiftUI

/// iPhone「清单」页：标题栏 + 搜索 + 待办卡片列表。
struct IOSListPage: View {
    @Environment(AppModel.self) private var model
    var onMenu: () -> Void
    var onCalendar: () -> Void
    var onAI: () -> Void
    var onAvatar: () -> Void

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
                .contentMargins(.bottom, 72, for: .scrollContent)
                .refreshable {
                    #if DEBUG
                    if IOSDemo.isEnabled { return }
                    #endif
                    _ = await model.syncNow()
                }
                }
            }
            .iosBackground()
            .overlay(alignment: .bottomTrailing) {
                VStack(spacing: 12) {
                    Button(action: onCalendar) {
                        Image(systemName: "calendar")
                            .font(.system(size: 18, weight: .semibold))
                            .foregroundStyle(Theme.text)
                            .frame(width: 44, height: 44)
                            .iosGlassCapsule()
                    }
                    .accessibilityLabel("日历")
                    IOSFab { model.newTaskPreset = model.makeNewTaskPreset() }
                }
                .padding(.trailing, 20)
                .padding(.bottom, 16)
            }
            .toolbar(.hidden, for: .navigationBar)
        }
    }
}
