import CoreGraphics

/// 宽屏卡片网格：卡宽不小于 340，列数取能放下的最大值，卡宽上限 560 由容器限制。
enum IOSGridLayout {
    static let minCardWidth: CGFloat = 340
    static let maxCardWidth: CGFloat = 560
    static let spacing: CGFloat = 12
    static let margin: CGFloat = 16

    static func columnCount(width: CGFloat) -> Int {
        let usable = width - margin * 2
        guard usable > minCardWidth else { return 1 }
        return max(1, Int(((usable + spacing) / (minCardWidth + spacing)).rounded(.down)))
    }

    /// 给定内容宽度下单张卡的宽度，不超过上限。
    static func cardWidth(width: CGFloat) -> CGFloat {
        let n = CGFloat(columnCount(width: width))
        let w = (width - margin * 2 - spacing * (n - 1)) / n
        return min(max(w, 0), maxCardWidth)
    }
}
