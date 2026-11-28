import SwiftUI

/// 宽屏卡片网格容器：按窗口宽度算列数（`IOSGridLayout`），可下拉刷新，内容自己放 `LazyVGrid(columns:)`。
struct IOSCardGrid<Content: View>: View {
    var bottomInset: CGFloat = 16
    @ViewBuilder var content: ([GridItem]) -> Content

    var body: some View {
        GeometryReader { geo in
            let n = IOSGridLayout.columnCount(width: geo.size.width)
            let columns = Array(repeating: GridItem(.flexible(), spacing: IOSGridLayout.spacing, alignment: .top), count: n)
            ScrollView {
                content(columns)
                    .padding(.horizontal, IOSGridLayout.margin)
                    .padding(.bottom, bottomInset)
            }
        }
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
