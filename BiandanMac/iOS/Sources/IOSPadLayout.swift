import SwiftUI

/// iPad 清单与日列表：一行一张卡片，内容区居中并限制最大宽度。
enum IOSPadListLayout {
    static let maxContentWidth: CGFloat = 800
    static let margin: CGFloat = 16
}
extension View {
    /// 宽屏下把列表限制在 `IOSPadListLayout.maxContentWidth` 并水平居中；紧凑模式下无影响。
    func iosPadListWidth() -> some View {
        frame(maxWidth: IOSPadListLayout.maxContentWidth).frame(maxWidth: .infinity)
    }
}
/// 宽屏下把内容限制在阅读宽度并居中（打卡、番茄钟）；紧凑模式原样返回。
private struct IOSPadReadingWidth: ViewModifier {
    @Environment(\.iosLayoutMode) private var mode
    let maxWidth: CGFloat
    @ViewBuilder func body(content: Content) -> some View {
        if mode.isPad {
            content.frame(maxWidth: maxWidth).frame(maxWidth: .infinity)
        } else {
            content
        }
    }
}

extension View {
    func iosPadReadingWidth(_ maxWidth: CGFloat = 720) -> some View { modifier(IOSPadReadingWidth(maxWidth: maxWidth)) }
}
