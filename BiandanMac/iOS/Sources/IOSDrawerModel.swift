import Foundation

/// 抽屉 / iPad 侧栏的纯逻辑：选中去向、数量角标（与 macOS SidebarView.badge(for:) 同口径）。
enum IOSDrawerDestination: Equatable {
    case filter(SidebarItem)
    case tab(Int)
}

enum IOSDrawerModel {
    /// 与 macOS 侧栏「视图」同顺序。
    static let viewItems: [SidebarItem] = SidebarItem.views

    /// 四象限 / 日历切换 iPhone 标签页（1 = 日历，2 = 四象限），其余筛选清单页。
    static func destination(for item: SidebarItem) -> IOSDrawerDestination {
        switch item {
        case .calendar: return .tab(1)
        case .quadrant: return .tab(2)
        default: return .filter(item)
        }
    }

    static func badge(item: SidebarItem, counts: SidebarCounts, conflictCount: Int) -> Int {
        switch item {
        case .today: return counts.today
        case .next7: return counts.next7Days
        case .all: return counts.activePending
        case .undated: return counts.undated
        case .collected: return counts.activeCollected
        case .important: return counts.activeImportant
        case .completed: return counts.completed
        case .abandoned: return counts.abandoned
        case .overdue: return counts.overdue
        case .conflicts: return conflictCount
        default: return 0
        }
    }

    static func listBadge(_ id3: String, counts: SidebarCounts) -> Int { counts.activeList(id3) }

    /// 逾期 / 日程冲突有数量时图标和数字变红。
    static func isAlert(_ item: SidebarItem, count: Int) -> Bool {
        (item == .overdue || item == .conflicts) && count > 0
    }
}
