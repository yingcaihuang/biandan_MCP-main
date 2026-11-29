import SwiftUI

/// iOS/iPadOS 统一的中文日期格式化：全部委托共享核心的 `DateText`，不依赖系统语言。
enum IOSDateFormat {
    static let locale = Locale(identifier: "zh_CN")

    /// 公历 + zh_CN。`weekStart` 与设置一致：0 = 周日，1 = 周一。
    static func calendar(weekStart: Int) -> Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.locale = locale
        calendar.timeZone = .current
        calendar.firstWeekday = weekStart == 1 ? 2 : 1
        return calendar
    }

    /// 「11月24日 周二」；跨年「2027年1月3日 周日」。
    static func day(_ date: LocalDate, today: LocalDate) -> String {
        DateText.title(date, today: today)
    }

    /// 今天 / 明天 / 后天 / 昨天 / N天后 / N天前。
    static func relative(_ date: LocalDate, today: LocalDate) -> String {
        DateText.relative(date, today: today)
    }

    /// 「11月24日 周二 · 明天」。
    static func dayWithRelative(_ date: LocalDate, today: LocalDate) -> String {
        day(date, today: today) + " · " + relative(date, today: today)
    }

    /// 只有月日，跨年带年：「11月24日」「2027年1月3日」。
    static func shortDay(_ date: LocalDate, today: LocalDate) -> String {
        date.year == today.year ? "\(date.month)月\(date.day)日" : "\(date.year)年\(date.month)月\(date.day)日"
    }

    /// 菜单胶囊：今天 / 明天 / 后天，其余为短日期。
    static func menuTitle(_ date: LocalDate?, today: LocalDate) -> String {
        guard let date else { return "无日期" }
        switch today.days(to: date) {
        case 0: return "今天"
        case 1: return "明天"
        case 2: return "后天"
        default: return shortDay(date, today: today)
        }
    }

    /// 24 小时制「09:00」。
    static func time(_ time: LocalTime) -> String { time.shortText }

    /// 「11月24日 周二 09:00」。
    static func dateTime(_ date: LocalDate, _ time: LocalTime, today: LocalDate) -> String {
        day(date, today: today) + " " + self.time(time)
    }

    /// 「2026年11月」。
    static func monthTitle(_ date: LocalDate) -> String { "\(date.year)年\(date.month)月" }

    /// 日历头：「2026年11月24日 周二」（含年，不用 M/D）。
    static func fullHeader(_ date: LocalDate) -> String {
        "\(date.year)年\(date.month)月\(date.day)日 \(LocalDate.weekdayNames[date.weekday])"
    }

    /// 无障碍 / 简短日期：「11月24日」。
    static func monthDay(_ date: LocalDate) -> String { "\(date.month)月\(date.day)日" }

    /// 时间戳：「11月24日 09:30」，不在今年的带年份。
    static func timestamp(_ date: Date, now: Date = Date()) -> String {
        let cal = calendar(weekStart: 0)
        let c = cal.dateComponents([.year, .month, .day, .hour, .minute], from: date)
        let year = cal.component(.year, from: now)
        let prefix = c.year == year ? "" : "\(c.year ?? 0)年"
        return String(format: "%@%d月%d日 %02d:%02d", prefix, c.month ?? 1, c.day ?? 1, c.hour ?? 0, c.minute ?? 0)
    }

    /// 只有时刻的时间戳「09:30」。
    static func clock(_ date: Date) -> String {
        let c = calendar(weekStart: 0).dateComponents([.hour, .minute], from: date)
        return String(format: "%02d:%02d", c.hour ?? 0, c.minute ?? 0)
    }
}

/// 让 DatePicker 用 zh_CN + 公历，一周起始日跟随「设置」。
private struct IOSChineseDatePicker: ViewModifier {
    @Environment(AppModel.self) private var model
    func body(content: Content) -> some View {
        content
            .environment(\.locale, IOSDateFormat.locale)
            .environment(\.calendar, IOSDateFormat.calendar(weekStart: model.weekStart))
    }
}

extension View {
    func iosChineseDatePicker() -> some View { modifier(IOSChineseDatePicker()) }
}
