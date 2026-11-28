import Foundation

/// 硬件键盘快捷键：键 → 动作的纯映射。根视图用隐藏按钮绑定。
enum IOSShortcutAction: Equatable {
    case newTask, smartAdd, search, settings, sync
    case goto(SidebarItem)
}

struct IOSShortcut: Equatable {
    var key: Character
    var command = true
    var shift = false
    var action: IOSShortcutAction
    var title: String

    /// ⌘1–5 对应侧栏里的清单 / 日历 / 四象限 / 打卡 / 番茄钟。
    static let pages: [SidebarItem] = [.all, .calendar, .quadrant, .habits, .focus]
    private static let pageTitles = ["清单", "日历", "四象限", "打卡", "番茄钟"]

    static let all: [IOSShortcut] = [
        IOSShortcut(key: "n", action: .newTask, title: "新建待办"),
        IOSShortcut(key: "n", shift: true, action: .smartAdd, title: "智能添加"),
        IOSShortcut(key: "f", action: .search, title: "搜索"),
        IOSShortcut(key: ",", action: .settings, title: "设置"),
        IOSShortcut(key: "r", action: .sync, title: "同步"),
    ] + pages.enumerated().map { index, item in
        IOSShortcut(key: Character("\(index + 1)"), action: .goto(item), title: pageTitles[index])
    }

    static func action(key: Character, command: Bool, shift: Bool) -> IOSShortcutAction? {
        all.first { $0.key == key && $0.command == command && $0.shift == shift }?.action
    }
}
