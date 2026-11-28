import Foundation

/// 日历月/年视图用的纯逻辑：按天聚合待办、标题条截断、热度等级。
enum IOSCalendarAggregate {
    /// 日期 → 覆盖该日的待办。每条待办的区间先裁剪到 [from, to]，多日待办出现在每个覆盖日。
    static func index(_ items: [OccurrenceItem], from: LocalDate, to: LocalDate) -> [LocalDate: [OccurrenceItem]] {
        guard from <= to else { return [:] }
        var result: [LocalDate: [OccurrenceItem]] = [:]
        for item in items {
            guard let s = item.occurrence.startDate else { continue }
            let e = item.occurrence.endDate ?? s
            var day = max(s, from)
            let last = min(e, to)
            while day <= last {
                result[day, default: []].append(item)
                day = day.adding(days: 1)
            }
        }
        for key in result.keys { result[key] = ordered(result[key] ?? []) }
        return result
    }

    /// 待完成在前，其后按开始时间、标题。
    static func ordered(_ items: [OccurrenceItem]) -> [OccurrenceItem] {
        items.sorted { (a: OccurrenceItem, b: OccurrenceItem) -> Bool in
            let pa = a.status == .pending, pb = b.status == .pending
            if pa != pb { return pa }
            if a.occurrence.validStartTime != b.occurrence.validStartTime { return a.occurrence.validStartTime < b.occurrence.validStartTime }
            return a.task.taskTitle < b.task.taskTitle
        }
    }

    /// 取前 limit 条显示，其余计入 more。
    static func split(_ items: [OccurrenceItem], limit: Int) -> (shown: [OccurrenceItem], more: Int) {
        let list = ordered(items)
        let n = max(0, min(limit, list.count))
        return (Array(list.prefix(n)), list.count - n)
    }

    /// 0 / 1 / 2–3 / 4+ → 0...3。
    static func heat(_ count: Int) -> Int {
        switch count {
        case ..<1: return 0
        case 1: return 1
        case 2...3: return 2
        default: return 3
        }
    }

    /// 月视图每格可放的标题条数，由格高和是否宽屏决定。
    static func titleLimit(cellHeight: CGFloat, regular: Bool) -> Int {
        let usable = cellHeight - 26 // 日期数字行
        let n = Int(usable / 15)
        return max(0, min(n, regular ? 6 : 3))
    }
}
