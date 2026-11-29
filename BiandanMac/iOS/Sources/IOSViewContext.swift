import Foundation
import Observation

/// 跨页记住用户的选择：日历选中的日期，以及最近一次停留的清单类筛选。
/// 番茄钟页、日历页、新建默认日期都读这里；不持久化。
@MainActor @Observable
final class IOSViewContext {
    /// 日历页选中的日期。切标签 / 切侧栏后页面重建，仍保持用户选的这天。
    var calendarDay: LocalDate
    /// 最近一次选中的清单类视图（今天 / 近 7 天 / 分类…），番茄钟页覆盖侧栏选中后仍可找回。
    var lastFilter: SidebarItem?
    /// 日历页当前是否在屏幕上（新建默认日期据此取日历选中日）。
    var calendarVisible = false

    init(calendarDay: LocalDate = .today(), lastFilter: SidebarItem? = nil) {
        self.calendarDay = calendarDay
        self.lastFilter = lastFilter
    }

    /// 清单类筛选：侧栏选中它们时页面是一个待办列表。
    static func isListFilter(_ item: SidebarItem?) -> Bool {
        guard let item else { return false }
        switch item {
        case .all, .today, .next7, .overdue, .important, .undated, .collected, .list: return true
        default: return false
        }
    }

    /// 侧栏选中变化时调用：只记清单类筛选，页面类（日历、番茄钟…）不覆盖。
    func noteSelection(_ item: SidebarItem?) {
        if Self.isListFilter(item) { lastFilter = item }
    }
}

/// 新建待办的默认日期：清单页等沿用 macOS 的规则（多数为今天），在日历页则取日历选中日。
enum IOSNewTaskDefaults {
    static func preset(base: NewTaskPreset, calendarVisible: Bool, calendarDay: LocalDate) -> NewTaskPreset {
        guard calendarVisible else { return base }
        var preset = base
        preset.date = calendarDay
        return preset
    }

    @MainActor static func preset(model: AppModel, context: IOSViewContext) -> NewTaskPreset {
        preset(base: model.makeNewTaskPreset(), calendarVisible: context.calendarVisible, calendarDay: context.calendarDay)
    }
}
