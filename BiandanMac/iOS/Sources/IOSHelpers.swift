import Foundation

/// 二十四节气，按寿星公式近似计算（21 世纪，已对 2024–2027 的已知日期核对）。
enum SolarTerm {
    /// (名称, 月份, 世纪常数 C)，按公历月份顺序排列。
    private static let terms: [(name: String, month: Int, c: Double)] = [
        ("小寒", 1, 5.4055), ("大寒", 1, 20.12), ("立春", 2, 3.87), ("雨水", 2, 18.73),
        ("惊蛰", 3, 5.63), ("春分", 3, 20.646), ("清明", 4, 4.81), ("谷雨", 4, 20.1),
        ("立夏", 5, 5.52), ("小满", 5, 21.04), ("芒种", 6, 5.678), ("夏至", 6, 21.37),
        ("小暑", 7, 7.108), ("大暑", 7, 22.83), ("立秋", 8, 7.5), ("处暑", 8, 23.13),
        ("白露", 9, 7.646), ("秋分", 9, 23.042), ("寒露", 10, 8.318), ("霜降", 10, 23.438),
        ("立冬", 11, 7.438), ("小雪", 11, 22.36), ("大雪", 12, 7.18), ("冬至", 12, 21.94),
    ]

    /// 某年某月的两个节气日（日号）。
    static func days(year: Int, month: Int) -> [(name: String, day: Int)] {
        let y = year % 100
        return terms.filter { $0.month == month }.map { term in
            // 小寒、大寒、立春、雨水按上一年的闰日数计。
            let leaps = month <= 2 ? (y - 1) / 4 : y / 4
            var day = Int(Double(y) * 0.2422 + term.c) - leaps
            // 公式的已知例外：2026 年雨水为 2 月 18 日。
            if year == 2026, term.name == "雨水" { day -= 1 }
            return (term.name, day)
        }
    }

    /// 当天正好是某个节气时返回名称。仅在 2001–2100 年内有意义。
    static func name(on date: LocalDate) -> String? {
        guard (2001...2100).contains(date.year) else { return nil }
        return days(year: date.year, month: date.month).first { $0.day == date.day }?.name
    }
}

/// 待办卡片上的日期文案，纯函数便于测试。
enum IOSDateText {
    private static func dayText(_ date: LocalDate, today: LocalDate) -> String {
        if date == today { return "今天" }
        if date.year != today.year { return "\(date.year)年\(date.month)月\(date.day)日" }
        return "\(date.month)月\(date.day)日"
    }

    private static func isAllDay(_ item: OccurrenceItem) -> Bool {
        let start = item.occurrence.startClock
        let end = item.occurrence.endClock
        let startsAtZero = start.map { $0.hour == 0 && $0.minute == 0 } ?? true
        let endsAtEnd = end.map { $0.hour == 23 && $0.minute >= 59 } ?? true
        return startsAtZero && endsAtEnd
    }

    /// 「（每天）」「（每2周）」这类重复说明；非重复返回 nil。
    static func repeatText(_ task: TaskDef) -> String? {
        guard task.isRepeating, let unit = task.unit.unit else { return nil }
        let n = max(task.loopBaseNumber, 1)
        let word: String
        switch unit {
        case .day: word = n == 1 ? "每天" : "每\(n)天"
        case .week: word = n == 1 ? "每周" : "每\(n)周"
        case .month: word = n == 1 ? "每月" : "每\(n)个月"
        case .year: word = n == 1 ? "每年" : "每\(n)年"
        case .lunarMonth: word = "每农历月"
        case .lunarYear: word = "每农历年"
        }
        return "（\(word)）"
    }

    /// 日期行，例如「11月30日全天」「今天全天（每天）」「11月24日 > 11月27日全天」「今天 15:00-15:30」。
    static func dateLine(_ item: OccurrenceItem, today: LocalDate) -> String {
        guard !item.task.undated, let start = item.occurrence.startDate else { return "无日期" }
        let end = item.occurrence.endDate ?? start
        let allDay = isAllDay(item)
        let startClock = item.occurrence.startClock?.shortText ?? ""
        let endClock = item.occurrence.endClock?.shortText ?? ""
        var text: String
        if start == end {
            text = dayText(start, today: today) + (allDay ? "全天" : " \(startClock)-\(endClock)")
        } else if allDay {
            text = "\(dayText(start, today: today)) > \(dayText(end, today: today))全天"
        } else {
            text = "\(dayText(start, today: today)) \(startClock) > \(dayText(end, today: today)) \(endClock)"
        }
        if let repeating = repeatText(item.task) { text += repeating }
        return text
    }

    /// 「还有N天」文案：仅待完成且有日期的实例。开始日在未来按开始日算，否则按结束日算。
    static func remaining(_ item: OccurrenceItem, today: LocalDate) -> String? {
        guard item.status == .pending, !item.task.undated, let start = item.occurrence.startDate else { return nil }
        let end = item.occurrence.endDate ?? start
        let target = start > today ? start : end
        let days = today.days(to: target)
        if days > 0 { return "还有\(days)天" }
        if days == 0 { return "今天" }
        return "已逾期\(-days)天"
    }
}
