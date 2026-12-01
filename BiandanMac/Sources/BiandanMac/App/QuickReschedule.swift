import Foundation

// MARK: - 快捷改期的选项

/// 快捷改期的几档：今天 / 明天 / 下周一（日期相同只留第一个），任务当前的日期标出来而不是去掉。
/// Mac 卡片快捷操作直接用；iPhone 的 IOSQuickActionRules.rescheduleOptions 在它基础上加日期小字。
struct QuickRescheduleChoice: Equatable {
    let title: String
    let day: LocalDate
    let isCurrent: Bool

    static func make(today: LocalDate, nextMonday: LocalDate, current: LocalDate?) -> [QuickRescheduleChoice] {
        var seen = Set<LocalDate>()
        let all: [(String, LocalDate)] = [("今天", today), ("明天", today.adding(days: 1)), ("下周一", nextMonday)]
        return all.compactMap { title, day in
            guard seen.insert(day).inserted else { return nil }
            return QuickRescheduleChoice(title: title, day: day, isCurrent: day == current)
        }
    }

    /// 滑块默认停在第一个不是当前日期的档（改到当前日期没有意义）。
    static func defaultIndex(_ choices: [QuickRescheduleChoice]) -> Int {
        choices.firstIndex { !$0.isCurrent } ?? 0
    }
}
