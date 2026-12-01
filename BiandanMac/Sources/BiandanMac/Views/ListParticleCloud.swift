import SwiftUI

// MARK: - 分类粒子胶囊（色点星云）
//
// 「移到分类」用：每个分类是一个胶囊（色点 + 名称 + 待办数），横向排、放不下就换行，比一行一个的竖排列表省大约三分之二的高度。
// 选中的胶囊底色换成这个分类的颜色，里面飘着同色光点，外面一圈光晕、微微放大；任务当前所在的分类后面打 ✓。
// 分类多（超过 collapsedLimit）时先收起，最后放一个「全部 N 个」；最后是虚线的「＋ 新建」。
// 交互和其他粒子选择器一致：先选，再点确认按钮（确认按钮由外面的面板放）。Mac 点一下后可以用 ← → 换。
// 只有选中的那一个胶囊有动画时钟（MotionTimeline），只在「完整」档、页面正在显示时动；其余胶囊静止。
// 用到的地方：Mac CardListPanel（CardQuickActions.swift）、iPhone IOSListChooser（IOSRowPickers.swift）。规则见 DESIGN.md「动效」。

// MARK: - 流式布局

/// 一行放不下就换行的布局，胶囊按内容宽度排。太长的胶囊最多占满一行（文字会截断）。
struct ChipFlowLayout: Layout {
    var spacing: CGFloat = 6
    var lineSpacing: CGFloat = 6

    /// 按宽度分行（纯函数，便于测试）：返回每一行放哪些下标。
    static func rows(widths: [CGFloat], available: CGFloat, spacing: CGFloat) -> [[Int]] {
        var rows: [[Int]] = []
        var row: [Int] = []
        var used: CGFloat = 0
        for (index, raw) in widths.enumerated() {
            let width = min(raw, available)
            let needed = row.isEmpty ? width : used + spacing + width
            if !row.isEmpty && needed > available {
                rows.append(row)
                row = [index]
                used = width
            } else {
                row.append(index)
                used = needed
            }
        }
        if !row.isEmpty { rows.append(row) }
        return rows
    }

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let available = proposal.width ?? .infinity
        let sizes = subviews.map { $0.sizeThatFits(.unspecified) }
        let rows = Self.rows(widths: sizes.map(\.width), available: available, spacing: spacing)
        var width: CGFloat = 0
        var height: CGFloat = 0
        for (number, row) in rows.enumerated() {
            let rowWidth = row.map { min(sizes[$0].width, available) }.reduce(0, +) + spacing * CGFloat(max(row.count - 1, 0))
            width = max(width, rowWidth)
            height += (row.map { sizes[$0].height }.max() ?? 0) + (number > 0 ? lineSpacing : 0)
        }
        return CGSize(width: available.isFinite ? available : width, height: height)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let sizes = subviews.map { $0.sizeThatFits(.unspecified) }
        let rows = Self.rows(widths: sizes.map(\.width), available: bounds.width, spacing: spacing)
        var y = bounds.minY
        for row in rows {
            let rowHeight = row.map { sizes[$0].height }.max() ?? 0
            var x = bounds.minX
            for index in row {
                let width = min(sizes[index].width, bounds.width)
                subviews[index].place(at: CGPoint(x: x, y: y + (rowHeight - sizes[index].height) / 2),
                                      anchor: .topLeading,
                                      proposal: ProposedViewSize(width: width, height: sizes[index].height))
                x += width + spacing
            }
            y += rowHeight + lineSpacing
        }
    }
}

// MARK: - 收起规则

/// 分类多时先显示哪些（纯函数，便于测试）：按原来的顺序取前 limit 个，任务当前的分类和正在选的分类一定显示；
/// 其余收进「全部 N 个」。展开后全部显示。
enum ListCloudVisibility {
    static func visible(ids: [String], current: String?, selection: String, limit: Int,
                        expanded: Bool) -> (shown: [String], hidden: Int) {
        guard !expanded, ids.count > limit else { return (ids, 0) }
        var keep = Set(ids.prefix(max(limit, 0)))
        if let current { keep.insert(current) }
        keep.insert(selection)
        let shown = ids.filter { keep.contains($0) }
        return (shown, ids.count - shown.count)
    }
}

// MARK: - 胶囊云

struct ListParticleCloud: View {
    @Binding var selection: String
    let lists: [TodoList]
    /// 任务当前所在的分类：后面打 ✓。批量操作时选中的任务各不相同，传 nil。
    let current: String?
    /// 每个分类的待办数（SidebarCounts.perList），0 不显示。
    var counts: [String: Int] = [:]
    /// 超过这么多个先收起。
    var collapsedLimit = 11
    var chipHeight: CGFloat = 30
    /// 传入时最后多一个「＋ 新建」。
    var onNew: (() -> Void)? = nil

    @State private var expanded = false
    @FocusState private var focused: Bool

    var body: some View {
        let ids = lists.map(\.id3)
        let byID = Dictionary(lists.map { ($0.id3, $0) }, uniquingKeysWith: { first, _ in first })
        let visible = ListCloudVisibility.visible(ids: ids, current: current, selection: selection,
                                                  limit: collapsedLimit, expanded: expanded)
        ChipFlowLayout(spacing: 6, lineSpacing: 6) {
            ForEach(visible.shown, id: \.self) { id in
                if let list = byID[id] { chip(list) }
            }
            if visible.hidden > 0 {
                plainChip(title: "全部 \(ids.count) 个", icon: "chevron.down", dashed: false) {
                    withMotion(.gentle) { expanded = true }
                }
                .accessibilityLabel("显示全部 \(ids.count) 个分类")
            } else if expanded && ids.count > collapsedLimit {
                plainChip(title: "收起", icon: "chevron.up", dashed: false) {
                    withMotion(.gentle) { expanded = false }
                }
            }
            if let onNew {
                plainChip(title: "新建", icon: "plus", dashed: true, action: onNew)
                    .accessibilityLabel("新建分类")
            }
        }
        // Mac：点一下后可以用 ← → 在显示出来的分类之间换。
        .modifier(ParticleSliderKeyboard(focused: $focused) { step($0, in: visible.shown) })
    }

    // MARK: 分类胶囊

    private func chip(_ list: TodoList) -> some View {
        let on = list.id3 == selection
        let isCurrent = list.id3 == current
        let tint = list.swatch
        let count = counts[list.id3] ?? 0
        return Button { select(list.id3) } label: {
            HStack(spacing: 5) {
                Circle()
                    .fill(tint)
                    .frame(width: 8, height: 8)
                    .overlay(Circle().stroke(Theme.card, lineWidth: on ? 1.5 : 0))
                Text(verbatim: list.displayName)
                    .font(.system(size: 12.5, weight: on ? .bold : .medium))
                    .foregroundStyle(Theme.text)
                    .lineLimit(1)
                if count > 0 {
                    Text(verbatim: "\(count)")
                        .font(.system(size: 10.5, weight: .semibold))
                        .monospacedDigit()
                        .foregroundStyle(Theme.subtext)
                }
                if isCurrent {
                    Image(systemName: "checkmark")
                        .font(.system(size: 9.5, weight: .bold))
                        .foregroundStyle(tint)
                }
            }
            .padding(.horizontal, 10)
            .frame(height: chipHeight)
            .background { ListChipBackground(tint: tint, selected: on) }
            .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        // 放大只改画面，布局位置不变（流式布局按原大小排），不会把别的胶囊挤到下一行。
        .scaleEffect(on && MotionSettings.shared.cardSpringActive ? 1.05 : 1)
        .motionAnimation(.snappy, value: on)
        .accessibilityLabel(list.displayName + (isCurrent ? "，当前分类" : "") + (count > 0 ? "，\(count) 条待办" : ""))
        .accessibilityAddTraits(on ? .isSelected : [])
    }

    /// 「全部 N 个」「收起」「＋ 新建」。
    private func plainChip(title: String, icon: String, dashed: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 4) {
                Image(systemName: icon).font(.system(size: 9.5, weight: .bold))
                Text(verbatim: title).font(.system(size: 12, weight: .semibold))
            }
            .foregroundStyle(dashed ? Theme.accent : Theme.subtext)
            .padding(.horizontal, 10)
            .frame(height: chipHeight)
            .background(Capsule().fill(dashed ? Color.clear : Theme.panel))
            .overlay(Capsule().stroke(dashed ? Theme.accent.opacity(0.7) : Theme.line,
                                      style: StrokeStyle(lineWidth: 1, dash: dashed ? [3, 2.5] : [])))
            .contentShape(Capsule())
        }
        .buttonStyle(.plain)
    }

    // MARK: 选择

    private func step(_ delta: Int, in shown: [String]) {
        guard !shown.isEmpty else { return }
        let index = shown.firstIndex(of: selection) ?? 0
        select(shown[min(max(index + delta, 0), shown.count - 1)])
    }

    private func select(_ id: String) {
        guard id != selection else { return }
        withMotion(.snappy) { selection = id }
        PlatformActions.hapticTap()
    }
}

// MARK: - 胶囊底

/// 胶囊的底：没选中是白底细描边；选中是分类色的浅底 + 同色光点 + 光晕。只有选中时才建动画时钟。
private struct ListChipBackground: View {
    let tint: Color
    let selected: Bool

    var body: some View {
        ZStack {
            Capsule().fill(selected ? tint.opacity(0.22) : Theme.card)
            if selected {
                MotionTimeline { date, running in
                    Canvas { context, size in
                        Self.drawMotes(&context, size: size, tint: tint,
                                       time: running ? date.timeIntervalSinceReferenceDate : nil)
                    }
                }
                .clipShape(Capsule())
                .allowsHitTesting(false)
            }
        }
        .overlay(Capsule().stroke(selected ? tint : Theme.line, lineWidth: selected ? 1.5 : 1))
        .background {
            if selected {
                Capsule().fill(tint.opacity(0.35)).blur(radius: 6)
            }
        }
    }

    private struct Mote {
        let x: Double, speed: Double, phase: Double, size: Double, sway: Double
    }

    /// 固定的伪随机分布：同样的序号永远得到同样的光点，不用存状态。
    private static let motes: [Mote] = (0..<10).map { i in
        func rnd(_ k: Double) -> Double { let v = sin(Double(i) * k) * 43758.5453; return v - floor(v) }
        return Mote(x: rnd(12.9898), speed: 0.12 + 0.2 * rnd(78.233), phase: rnd(39.3468),
                    size: 0.6 + 0.8 * pow(rnd(93.989), 2), sway: rnd(17.135) * .pi * 2)
    }

    /// time 为 nil 时静止（「精简」「关闭」档、低电量、页面在后台）。
    private static func drawMotes(_ context: inout GraphicsContext, size: CGSize, tint: Color, time: Double?) {
        let w = Double(size.width), h = Double(size.height)
        for (index, mote) in motes.enumerated() {
            let rise = time.map { PixelMath.frac($0 * mote.speed + mote.phase) } ?? mote.phase
            let x = mote.x * w + sin((time ?? 0) * 1.2 + mote.sway) * 3
            let y = h * (1.1 - rise * 1.2)
            let fade = sin(min(max(rise, 0), 1) * .pi)
            let twinkle = time.map { 0.65 + 0.35 * sin($0 * (2 + mote.speed * 8) + mote.sway + Double(index)) } ?? 0.85
            let r = mote.size * 1.6
            // 偶数颗用分类色，奇数颗偏白，像火星。
            let color = index.isMultiple(of: 2) ? tint : Theme.card
            context.fill(Path(ellipseIn: CGRect(x: x - r, y: y - r, width: r * 2, height: r * 2)),
                         with: .color(color.opacity(0.8 * fade * twinkle)))
        }
    }
}
