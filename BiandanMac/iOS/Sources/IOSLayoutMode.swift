import SwiftUI

/// 根视图按窗口宽度选的布局：iPhone 与窄窗口用手机壳，宽屏 iPad 用两栏壳。
enum IOSLayoutMode: Equatable {
    case compact
    /// iPad 竖屏、Split View 1/2、中小 Stage Manager 窗口：侧栏默认收起。
    case padCollapsed
    /// iPad 横屏全屏：侧栏常驻。
    case padPinned

    static let collapsedMinWidth: CGFloat = 640
    static let pinnedMinWidth: CGFloat = 1100

    /// 只看窗口宽度和尺寸类别，不判设备型号：Stage Manager / Split View 下宽度连续变化。
    static func resolve(sizeClass: UserInterfaceSizeClass?, width: CGFloat) -> IOSLayoutMode {
        if sizeClass == .compact || width < collapsedMinWidth { return .compact }
        return width >= pinnedMinWidth ? .padPinned : .padCollapsed
    }

    var isPad: Bool { self != .compact }
}

/// 两栏壳的侧栏显示策略。
enum IOSSidebarPolicy {
    static func initialVisibility(_ mode: IOSLayoutMode) -> NavigationSplitViewVisibility {
        mode == .padPinned ? .all : .detailOnly
    }

    /// 只有收起模式在选中后自动收起，常驻模式保持。
    static func collapsesAfterSelection(_ mode: IOSLayoutMode) -> Bool { mode == .padCollapsed }

    /// 模式切换后的可见性：进入常驻则展开；进入收起则收起；其余保持当前值。
    static func visibility(after mode: IOSLayoutMode, current: NavigationSplitViewVisibility) -> NavigationSplitViewVisibility {
        switch mode {
        case .padPinned: return .all
        case .padCollapsed, .compact: return current == .all ? .detailOnly : current
        }
    }
}
