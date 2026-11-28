import Foundation
/// 时光轴卡片的显示开关（每个页面一个）和展开状态，存在 UserDefaults。开关默认开。
struct IOSTimelinePrefs {
    enum Page: String, CaseIterable {
        case list, calendar, quadrant
        var key: String { "biandan.ios.timeline." + rawValue }
    }
    static let expandedKey = "biandan.ios.timeline.expanded"
    var defaults: UserDefaults = .standard
    func isShown(_ page: Page) -> Bool {
        defaults.object(forKey: page.key) as? Bool ?? true
    }
    func setShown(_ page: Page, _ shown: Bool) {
        defaults.set(shown, forKey: page.key)
    }
    /// 没设置过时：小屏折叠，大屏展开。
    static func defaultExpanded(compact: Bool) -> Bool { !compact }
    func isExpanded(compact: Bool) -> Bool {
        defaults.object(forKey: Self.expandedKey) as? Bool ?? Self.defaultExpanded(compact: compact)
    }
    func setExpanded(_ expanded: Bool) {
        defaults.set(expanded, forKey: Self.expandedKey)
    }
}
