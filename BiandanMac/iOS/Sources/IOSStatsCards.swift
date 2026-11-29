import Charts
import SwiftUI

extension View {
    func iosStatsCard() -> some View {
        self.background(Color.white.opacity(0.78), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            .iosGlassCard(cornerRadius: 18)
    }
}

struct IOSStatsCard<Content: View>: View {
    let title: String
    let subtitle: String?
    @ViewBuilder var content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text(title).font(.subheadline.weight(.bold)).foregroundStyle(Theme.text)
                if let subtitle { Text(subtitle).font(.caption).foregroundStyle(Theme.subtext).lineLimit(1) }
                Spacer(minLength: 0)
            }
            content
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .iosStatsCard()
    }
}

/// 概览数字：每行两格，窄屏也不挤。
struct IOSStatTiles: View {
    let tiles: [IOSStatTile]
    var body: some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 150), spacing: 10)], spacing: 10) {
            ForEach(tiles) { tile in
                VStack(alignment: .leading, spacing: 3) {
                    Text(tile.title).font(.caption).foregroundStyle(Theme.subtext)
                    Text(tile.value).font(.title3.weight(.heavy)).monospacedDigit().lineLimit(1).minimumScaleFactor(0.7)
                        .foregroundStyle(tile.warning ? Theme.overdue : Theme.text)
                    Text(tile.caption ?? " ").font(.caption2).foregroundStyle(Theme.subtext).lineLimit(1).minimumScaleFactor(0.8)
                }
                .padding(12).frame(maxWidth: .infinity, alignment: .leading).iosStatsCard()
            }
        }
    }
}

/// 柱状图（多系列时堆积）。点柱子在上方显示这一天的数值。
struct IOSStatsBarChart: View {
    let points: [IOSStatsPoint]
    let weekly: Bool
    let unit: String
    let colors: [String: Color]
    @State private var selected: Date?

    private var series: [String] {
        var seen: [String] = []
        for point in points where !seen.contains(point.series) { seen.append(point.series) }
        return seen
    }
    private var calendarUnit: Calendar.Component { weekly ? .weekOfYear : .day }
    private var picked: [IOSStatsPoint] {
        guard let selected, let first = points.first(where: { Calendar.current.isDate($0.date, equalTo: selected, toGranularity: calendarUnit) }) else { return [] }
        return points.filter { $0.date == first.date }
    }
    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(caption).font(.caption).foregroundStyle(Theme.subtext).lineLimit(1)
            Chart(points) { point in
                BarMark(x: .value("日期", point.date, unit: calendarUnit), y: .value(unit, point.value))
                    .foregroundStyle(by: .value("系列", point.series))
                    .cornerRadius(3)
            }
            .chartForegroundStyleScale(domain: series, range: series.map { colors[$0] ?? Theme.accent })
            .chartLegend(series.count > 1 ? .visible : .hidden)
            .chartXSelection(value: $selected)
            .chartYAxis { AxisMarks(position: .leading) }
            .frame(height: 170)
        }
    }
    private var caption: String {
        guard let first = picked.first else { return "点柱子查看数值" }
        let date = IOSDateFormat.monthDay(IOSCalendarView.localDate(first.date))
        let values = picked.map { "\($0.series) \(Int($0.value.rounded())) \(unit)" }.joined(separator: " · ")
        return (weekly ? "\(date) 起一周 · " : "\(date) · ") + values
    }
}

/// 横向比例条：名称 · 条 · 数量。
struct IOSStatsShareBars: View {
    let rows: [IOSStatsShare]
    let emptyText: String
    let color: (String) -> Color
    var body: some View {
        let top = max(rows.map(\.count).max() ?? 0, 1)
        if rows.isEmpty {
            Text(emptyText).font(.footnote).foregroundStyle(Theme.subtext)
        } else {
            VStack(spacing: 8) {
                ForEach(rows) { row in
                    HStack(spacing: 8) {
                        Text(row.title).font(.footnote).foregroundStyle(Theme.text).lineLimit(1)
                            .frame(width: 96, alignment: .leading)
                        GeometryReader { geo in
                            RoundedRectangle(cornerRadius: 4).fill(color(row.id).opacity(0.85))
                                .frame(width: row.count > 0 ? max(geo.size.width * Double(row.count) / Double(top), 4) : 0, height: 12)
                                .frame(maxHeight: .infinity, alignment: .center)
                        }.frame(height: 14)
                        Text("\(row.count)").font(.footnote.weight(.semibold)).monospacedDigit().foregroundStyle(Theme.text)
                            .frame(width: 32, alignment: .trailing)
                    }
                }
            }
        }
    }
}
