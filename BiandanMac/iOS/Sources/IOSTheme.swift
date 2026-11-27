import SwiftUI

/// iOS 重设计的视觉基础：暖色渐变背景、玻璃卡片、强调色。
enum IOSColors {
    /// 选中 / 主按钮的橙色（沿用共享 Theme 的强调色）。
    static let accent = Theme.accent
    static let selectedOrange = Color(hex: 0xFF8A1F)
    /// AI 彩色圆环渐变。
    static let ring: [Color] = [
        Color(hex: 0xFF5E7E), Color(hex: 0xFFB020), Color(hex: 0x4BD08B), Color(hex: 0x3AA0FF), Color(hex: 0xA56BFF), Color(hex: 0xFF5E7E),
    ]
    static let backgroundTop = Color(hex: 0xFFF6E3)
    static let backgroundBottom = Color(hex: 0xF7EEDD)
}

/// 整页暖色渐变背景。
struct IOSBackground: View {
    var body: some View {
        LinearGradient(colors: [IOSColors.backgroundTop, IOSColors.backgroundBottom], startPoint: .top, endPoint: .bottom)
            .ignoresSafeArea()
    }
}

/// 玻璃质感：iOS 26 用 glassEffect，更低版本用 ultraThinMaterial。
struct IOSGlass: ViewModifier {
    enum Shape { case card, capsule }
    var shape: Shape = .card
    var cornerRadius: CGFloat = 18

    func body(content: Content) -> some View {
        switch shape {
        case .card: apply(content, RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
        case .capsule: apply(content, Capsule())
        }
    }

    @ViewBuilder
    private func apply<S: InsettableShape>(_ content: Content, _ shape: S) -> some View {
        if #available(iOS 26, *) {
            content.glassEffect(.regular, in: shape)
        } else {
            content
                .background(.ultraThinMaterial, in: shape)
                .overlay(shape.strokeBorder(Color.white.opacity(0.5), lineWidth: 0.5))
                .shadow(color: .black.opacity(0.06), radius: 8, y: 2)
        }
    }
}

extension View {
    func iosGlassCard(cornerRadius: CGFloat = 18) -> some View {
        modifier(IOSGlass(shape: .card, cornerRadius: cornerRadius))
    }

    func iosGlassCapsule() -> some View {
        modifier(IOSGlass(shape: .capsule))
    }

    func iosBackground() -> some View {
        background(IOSBackground())
    }
}
