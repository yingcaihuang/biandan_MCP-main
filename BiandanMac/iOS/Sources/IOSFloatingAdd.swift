import SwiftUI
/// 可拖动的悬浮「+」：iPhone 与 iPad 共用。点击新建；拖动后松手吸附到左右边缘，位置按相对坐标持久化。
/// 活动区域 = 页面内容区（已在导航栏、标签栏、侧栏之外），再减去页眉和页面自己的底部面板。
private struct IOSFloatingAdd<Accessory: View>: ViewModifier {
    var bottomReserve: CGFloat
    var dimmed: Bool
    var hasAccessory: Bool
    let action: () -> Void
    @ViewBuilder var accessory: (IOSFabEdge) -> Accessory
    @Environment(\.iosLayoutMode) private var mode
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @AppStorage(IOSFabPlacement.storageKey) private var stored = ""
    @State private var dragStart: CGPoint?
    @State private var dragCenter: CGPoint?
    private var placement: IOSFabPlacement { .parse(stored) }
    func body(content: Content) -> some View {
        let pad = mode.isPad
        let group = IOSFabMetrics.groupSize(pad: pad, hasAccessory: hasAccessory)
        content.overlay {
            GeometryReader { geo in
                let area = IOSFabArea(container: geo.size,
                                      top: IOSFabMetrics.topReserve(pad: pad),
                                      bottom: bottomReserve + IOSFabMetrics.bottomMargin(pad: pad),
                                      side: IOSFabMetrics.sideMargin(pad: pad),
                                      group: group)
                let lifted = dragCenter != nil
                VStack(spacing: IOSFabMetrics.accessoryGap) {
                    if hasAccessory { accessory(placement.edge) }
                    IOSFab(size: IOSFabMetrics.size(pad: pad), lifted: lifted, action: action)
                        .gesture(drag(area))
                        .accessibilityAction(named: "移到左侧") { move(to: .leading) }
                        .accessibilityAction(named: "移到右侧") { move(to: .trailing) }
                }
                .frame(width: group.width, height: group.height)
                .scaleEffect(lifted ? 1.1 : 1)
                .opacity(dimmed ? 0.35 : 1)
                .allowsHitTesting(!dimmed)
                .position(dragCenter ?? area.center(for: placement))
            }
        }
    }
    private func drag(_ area: IOSFabArea) -> some Gesture {
        DragGesture(minimumDistance: 6, coordinateSpace: .global)
            .onChanged { value in
                let start = dragStart ?? area.center(for: placement)
                if dragStart == nil {
                    dragStart = start
                    IOSHaptics.impact(.light)
                }
                dragCenter = area.clamp(CGPoint(x: start.x + value.translation.width, y: start.y + value.translation.height))
            }
            .onEnded { _ in
                let end = dragCenter ?? area.center(for: placement)
                let target = area.snap(end)
                IOSHaptics.impact(.soft)
                withAnimation(reduceMotion ? .easeOut(duration: 0.15) : .spring(response: 0.35, dampingFraction: 0.72)) {
                    stored = target.storageValue
                    dragCenter = nil
                }
                dragStart = nil
            }
    }
    private func move(to edge: IOSFabEdge) {
        withAnimation(.spring(response: 0.35, dampingFraction: 0.8)) {
            stored = IOSFabPlacement(edge: edge, ratio: placement.ratio).storageValue
        }
    }
}
extension View {
    /// 悬浮「+」。`accessory` 是显示在按钮上方的小按钮（清单页的日历），随按钮一起移动。
    func iosFloatingAdd<Accessory: View>(bottomReserve: CGFloat = 0, dimmed: Bool = false,
                                         @ViewBuilder accessory: @escaping (IOSFabEdge) -> Accessory,
                                         action: @escaping () -> Void) -> some View {
        modifier(IOSFloatingAdd(bottomReserve: bottomReserve, dimmed: dimmed, hasAccessory: true,
                                action: action, accessory: accessory))
    }
    func iosFloatingAdd(bottomReserve: CGFloat = 0, dimmed: Bool = false, action: @escaping () -> Void) -> some View {
        modifier(IOSFloatingAdd(bottomReserve: bottomReserve, dimmed: dimmed, hasAccessory: false,
                                action: action) { _ in EmptyView() })
    }
}
