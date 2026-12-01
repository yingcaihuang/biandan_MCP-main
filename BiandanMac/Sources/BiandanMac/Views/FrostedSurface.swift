import SwiftUI

// MARK: - 选中 / 悬停时的毛玻璃底（G0）
//
// 用在选中的任务卡片（G1）、悬停和选中的四象限（G2）上，平时仍是米色主题，不用玻璃。
// 便单背景是纯米色：直接盖系统材质只会模糊一片米色，像一层发灰的薄膜。所以玻璃下面先垫几团柔光色块
// （卡片用分类色，象限用象限色，都是已有颜色），再盖毛玻璃 + 上亮下暗的高光描边，效果接近 GlassSpringDemo。
//
// - macOS 26 / iOS 26 起用系统液态玻璃，更早的系统用 .ultraThinMaterial 自己拼。
// - 系统开了「降低透明度」：实心浅色底 + 描边，不画玻璃。
// - 要不要画由调用方按设置判断（卡片看 frostedCards、象限看 frostedQuadrants）；浓度跟「玻璃浓度」（glassStrength）。
// - 玻璃是外观、不算动画，「关闭」档也保留；柔光漂动是动画，只在「完整」档、页面正在显示、窗口没被遮住时动。
// 规划见 docs/macos/motion-plan.md 第 21 节，用法见 DESIGN.md「动效」。

/// 玻璃有多「亮」：悬停淡一些，选中浓一些。
enum FrostedIntensity: Equatable {
    case hover, selected

    /// 垫底柔光色块的不透明度。
    var blobOpacity: Double { self == .selected ? 0.42 : 0.26 }
    /// 玻璃上从左上往右下的一层淡色。
    var washOpacity: Double { self == .selected ? 0.22 : 0.12 }
    /// 高光描边上沿的亮度。
    var rimOpacity: Double { self == .selected ? 0.85 : 0.6 }
    /// 「降低透明度」时实心底的着色。
    var solidOpacity: Double { self == .selected ? 0.16 : 0.09 }
}

/// 最终怎么画。
enum FrostedRendering: Equatable {
    /// 设置里关掉了：什么也不画。
    case off
    /// 系统开了「降低透明度」：实心浅色底 + 描边。
    case solid
    /// 毛玻璃。
    case glass
}

/// 毛玻璃的规则（纯函数，便于测试）。
enum FrostedSurfaceRules {
    static func rendering(enabled: Bool, reduceTransparency: Bool) -> FrostedRendering {
        guard enabled else { return .off }
        return reduceTransparency ? .solid : .glass
    }

    /// 柔光色块的基准位置（单位坐标 0…1）：左上、右上、下方各一团，错开排，盖住大部分面积。
    static let blobAnchors: [CGPoint] = [CGPoint(x: 0.22, y: 0.3), CGPoint(x: 0.78, y: 0.28), CGPoint(x: 0.5, y: 0.82)]

    /// 第 index 团柔光在 time 时刻的位置（单位坐标）。time 为 nil 时停在基准位置（不漂动时）。
    /// 漂动幅度 ±0.1，周期十几秒，很慢；结果夹在 0…1 里，不会漂出去。
    static func blobCenter(index: Int, time: Double?) -> CGPoint {
        let anchor = blobAnchors[((index % blobAnchors.count) + blobAnchors.count) % blobAnchors.count]
        guard let t = time else { return anchor }
        let phase = Double(index) * 1.7
        let x = anchor.x + 0.1 * CGFloat(sin(t * 0.42 + phase))
        let y = anchor.y + 0.1 * CGFloat(cos(t * 0.33 + phase))
        return CGPoint(x: min(max(x, 0), 1), y: min(max(y, 0), 1))
    }

    /// 跟着鼠标走的高光：把鼠标位置换算成单位坐标，夹在 0…1 里（鼠标贴着边缘移出时不会跑到外面）。
    static func highlightPoint(location: CGPoint, size: CGSize) -> UnitPoint {
        let x = size.width > 0 ? location.x / size.width : 0.5
        let y = size.height > 0 ? location.y / size.height : 0.5
        return UnitPoint(x: min(max(x, 0), 1), y: min(max(y, 0), 1))
    }
}

/// 毛玻璃底。放在 `.background { }` 里用，铺满所在视图；不接收点击。
/// 调用方先按设置判断要不要画（选中 / 悬停 + 开关），要画时再放它。
struct FrostedSurface<S: InsettableShape>: View {
    let shape: S
    /// 垫底颜色：卡片用分类色，象限用象限色。
    let tint: Color
    var intensity: FrostedIntensity = .selected
    /// 柔光慢慢漂动（象限用）。卡片选中时不漂，省电。
    var drifting = false
    /// 跟着鼠标走的高光位置；nil 时不画。
    var highlight: UnitPoint? = nil

    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency

    var body: some View {
        let rendering = FrostedSurfaceRules.rendering(enabled: true, reduceTransparency: reduceTransparency)
        Group {
            switch rendering {
            case .off:
                Color.clear
            case .solid:
                solid
            case .glass:
                glass
            }
        }
        .allowsHitTesting(false)
    }

    /// 乘上「玻璃浓度」，最多到 1。
    private func scaled(_ opacity: Double) -> Double {
        min(1, opacity * MotionSettings.shared.glassStrength.multiplier)
    }

    // MARK: 实心（降低透明度）

    private var solid: some View {
        ZStack {
            shape.fill(Theme.card)
            shape.fill(tint.opacity(scaled(intensity.solidOpacity)))
        }
        .overlay(shape.strokeBorder(tint.opacity(0.55), lineWidth: 1))
    }

    // MARK: 玻璃

    private var glass: some View {
        GeometryReader { geo in
            let size = geo.size
            ZStack {
                // 1. 垫底柔光：漂动时每帧只改位置，模糊在每团上各做一次。
                if drifting {
                    MotionTimeline(active: true) { date, running in
                        blobs(size: size, time: running ? date.timeIntervalSinceReferenceDate : nil)
                    }
                } else {
                    blobs(size: size, time: nil)
                }
                // 2. 玻璃本体
                pane
                // 3. 一层淡淡的同色，从左上往右下变淡
                shape.fill(LinearGradient(colors: [tint.opacity(scaled(intensity.washOpacity)), .clear],
                                          startPoint: .topLeading, endPoint: .bottomTrailing))
                // 4. 跟手高光
                if let highlight {
                    shape.fill(RadialGradient(colors: [Theme.card.opacity(0.55), .clear], center: highlight,
                                              startRadius: 0, endRadius: max(size.width, size.height) * 0.7))
                        .blendMode(.plusLighter)
                }
            }
            .clipShape(shape)
            // 5. 上亮下暗的高光描边
            .overlay(shape.strokeBorder(LinearGradient(colors: [Theme.card.opacity(scaled(intensity.rimOpacity)),
                                                                tint.opacity(0.25),
                                                                tint.opacity(0.55)],
                                                       startPoint: .top, endPoint: .bottom),
                                        lineWidth: 1))
        }
    }

    private func blobs(size: CGSize, time: Double?) -> some View {
        let d = min(size.width, size.height) * 0.95
        return ZStack {
            ForEach(FrostedSurfaceRules.blobAnchors.indices, id: \.self) { index in
                let center = FrostedSurfaceRules.blobCenter(index: index, time: time)
                Circle()
                    .fill(tint.opacity(scaled(intensity.blobOpacity) * (index == 2 ? 0.75 : 1)))
                    .frame(width: d, height: d)
                    .blur(radius: d * 0.32)
                    .position(x: center.x * size.width, y: center.y * size.height)
            }
        }
    }

    /// macOS 26 / iOS 26 起用系统液态玻璃，旧系统用 .ultraThinMaterial。写法和 GlassSurface.swift 一致：
    /// 外层 #if compiler(>=6.2) 让旧版 Xcode（没有玻璃接口的 SDK）也能编译。
    @ViewBuilder
    private var pane: some View {
        #if compiler(>=6.2)
        if #available(macOS 26, iOS 26, *) {
            Color.clear.glassEffect(.clear.tint(tint.opacity(0.10)), in: shape)
        } else {
            shape.fill(.ultraThinMaterial)
        }
        #else
        shape.fill(.ultraThinMaterial)
        #endif
    }
}
