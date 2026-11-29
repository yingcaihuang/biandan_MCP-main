import CoreGraphics
import Foundation
/// 悬浮「+」吸附的边。
enum IOSFabEdge: String, Equatable {
    case leading, trailing
}
/// 悬浮按钮的相对位置：吸附边 + 垂直比例（0 = 可用区域最上端，1 = 最下端）。
/// 只存相对值，旋转、窗口缩放、compact 与 iPad 布局切换后都能换算回合法坐标。
struct IOSFabPlacement: Equatable {
    var edge: IOSFabEdge
    var ratio: Double
    static let storageKey = "iosFabPlacement"
    static let `default` = IOSFabPlacement(edge: .trailing, ratio: 1)
    /// 比例不小于它就认为按钮停在下半部靠底，列表底部要留白。
    static let bottomZone = 0.7
    init(edge: IOSFabEdge, ratio: Double) {
        self.edge = edge
        self.ratio = ratio.isFinite ? min(1, max(0, ratio)) : Self.default.ratio
    }
    var storageValue: String { "\(edge.rawValue):\(String(format: "%.4f", ratio))" }
    /// 读取 UserDefaults 里的字符串；空值、格式不对一律回到默认位置。
    static func parse(_ raw: String?) -> IOSFabPlacement {
        guard let raw else { return .default }
        let parts = raw.split(separator: ":", maxSplits: 1).map(String.init)
        guard parts.count == 2, let edge = IOSFabEdge(rawValue: parts[0]), let ratio = Double(parts[1]) else { return .default }
        return IOSFabPlacement(edge: edge, ratio: ratio)
    }
    /// Debug 预置，如 "left-0.4" / "right-1"。
    static func parseShorthand(_ raw: String) -> IOSFabPlacement? {
        let parts = raw.split(separator: "-", maxSplits: 1).map(String.init)
        guard parts.count == 2, let ratio = Double(parts[1]) else { return nil }
        switch parts[0] {
        case "left", "leading": return IOSFabPlacement(edge: .leading, ratio: ratio)
        case "right", "trailing": return IOSFabPlacement(edge: .trailing, ratio: ratio)
        default: return nil
        }
    }
    var isNearBottom: Bool { ratio >= Self.bottomZone }
}
/// 按钮（含上方可选的日历小按钮）可活动的区域，全部是纯几何换算。
struct IOSFabArea: Equatable {
    /// 页面内容区大小（已去掉系统安全区；iPad 也不含侧栏）。
    var container: CGSize
    /// 顶部不可进入的高度（iPhone 自绘页眉）。
    var top: CGFloat
    /// 底部不可进入的高度（页面自己的底部面板 + 与边缘的间距）。
    var bottom: CGFloat
    /// 左右贴边间距。
    var side: CGFloat
    /// 整组大小。
    var group: CGSize
    /// 组中心点的垂直范围；空间不够时退化成一个点（居中）。
    var yRange: ClosedRange<CGFloat> {
        let lo = top + group.height / 2
        let hi = container.height - bottom - group.height / 2
        if hi < lo { let mid = (lo + hi) / 2; return mid...mid }
        return lo...hi
    }
    var xRange: ClosedRange<CGFloat> {
        let lo = side + group.width / 2
        let hi = container.width - side - group.width / 2
        if hi < lo { let mid = (lo + hi) / 2; return mid...mid }
        return lo...hi
    }
    func center(for placement: IOSFabPlacement) -> CGPoint {
        let x = placement.edge == .leading ? xRange.lowerBound : xRange.upperBound
        let y = yRange.lowerBound + CGFloat(placement.ratio) * (yRange.upperBound - yRange.lowerBound)
        return CGPoint(x: x, y: y)
    }
    /// 把任意点限制在合法范围内（拖动过程中使用）。
    func clamp(_ point: CGPoint) -> CGPoint {
        CGPoint(x: min(max(point.x, xRange.lowerBound), xRange.upperBound),
                y: min(max(point.y, yRange.lowerBound), yRange.upperBound))
    }
    /// 松手：吸附到更近的左右边，垂直位置保留并换算成比例。
    func snap(_ point: CGPoint) -> IOSFabPlacement {
        let p = clamp(point)
        let span = yRange.upperBound - yRange.lowerBound
        let ratio = span > 0 ? Double((p.y - yRange.lowerBound) / span) : 1
        let edge: IOSFabEdge = p.x < container.width / 2 ? .leading : .trailing
        return IOSFabPlacement(edge: edge, ratio: ratio)
    }
}
enum IOSFabMetrics {
    static func size(pad: Bool) -> CGFloat { pad ? 60 : 56 }
    static let accessorySize: CGFloat = 44
    static let accessoryGap: CGFloat = 10
    static func groupSize(pad: Bool, hasAccessory: Bool) -> CGSize {
        let fab = size(pad: pad)
        return CGSize(width: fab, height: fab + (hasAccessory ? accessorySize + accessoryGap : 0))
    }
    static func sideMargin(pad: Bool) -> CGFloat { pad ? 24 : 20 }
    static func bottomMargin(pad: Bool) -> CGFloat { pad ? 20 : 16 }
    /// 页眉下沿：iPhone 自绘页眉高约 52；iPad 用系统导航栏，已在安全区外。
    static func topReserve(pad: Bool) -> CGFloat { pad ? 8 : 64 }
    /// 列表 / 网格底部留白：按钮停在靠底区域时让出整组高度，否则只留常规边距。
    static func contentInset(_ placement: IOSFabPlacement, pad: Bool, hasAccessory: Bool, base: CGFloat = 16) -> CGFloat {
        guard placement.isNearBottom else { return base }
        return groupSize(pad: pad, hasAccessory: hasAccessory).height + bottomMargin(pad: pad) + 12
    }
    /// 底部横幅两侧要让出的宽度：按钮靠底时避免长文案横幅压到按钮。
    static func bannerSideInset(_ placement: IOSFabPlacement, pad: Bool) -> CGFloat {
        placement.isNearBottom ? size(pad: pad) + 12 : 0
    }
}
