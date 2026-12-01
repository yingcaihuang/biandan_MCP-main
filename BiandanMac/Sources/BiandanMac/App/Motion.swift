import SwiftUI
#if os(macOS)
import AppKit
#else
import UIKit
#endif

// MARK: - 动效统一入口
//
// 全项目的动画都从这里走。档位（完整 / 精简 / 关闭）、系统「减弱动态效果」、低电量模式、窗口是否可见，
// 都在这里统一换算成「要不要动、动多久」。
// 新写的动画不要直接用 withAnimation / .animation / .transition / repeatForever，
// 改用 withMotion / .motionAnimation / .motionTransition / .motionLoop / MotionTimeline。
// 规则见 DESIGN.md「动效」一节，规划见 docs/macos/motion-plan.md。
//
// 设置放在单独的 MotionSettings.shared 里，而不是 AppModel：浮窗球、快速添加面板、新手引导等
// 单独创建的 NSPanel 不一定带着 AppModel 的 Environment，读同一个 @Observable 单例就能跟着设置实时变化。

/// 设置 → 高级 → 动画 里的三个档位。
enum MotionLevel: String, CaseIterable, Identifiable, Comparable {
    case full, reduced, off

    var id: String { rawValue }

    var title: String {
        switch self {
        case .full: return "完整"
        case .reduced: return "精简"
        case .off: return "关闭"
        }
    }

    private var rank: Int {
        switch self {
        case .off: return 0
        case .reduced: return 1
        case .full: return 2
        }
    }

    static func < (lhs: MotionLevel, rhs: MotionLevel) -> Bool { lhs.rank < rhs.rank }

    /// 最终生效的档位：系统开了「减弱动态效果」时最多按「精简」。
    static func effective(preferred: MotionLevel, systemReduceMotion: Bool) -> MotionLevel {
        systemReduceMotion ? min(preferred, .reduced) : preferred
    }

    /// 循环动画（转圈、呼吸光圈、浮窗球等）只在「完整」档、且不是低电量模式时运行。
    static func loopsAllowed(effective: MotionLevel, lowPower: Bool) -> Bool {
        effective == .full && !lowPower
    }
}

enum MotionDefaultsKey {
    static let level = "biandan.motionLevel"
    static let cardSpring = "biandan.motionCardSpring"
    static let celebrate = "biandan.motionCelebrate"
    static let liquidRing = "biandan.motionLiquidRing"
    static let pixelCat = "biandan.motionPixelCat"
    static let pomodoroDialStyle = "biandan.pomodoroDialStyle"
    /// 选中卡片毛玻璃（沿用原来「选中时的毛玻璃效果」的键）。
    static let frostedSelection = "biandan.motionFrostedSelection"
    static let frostedQuadrants = "biandan.motionFrostedQuadrants"
    static let cardTilt = "biandan.motionCardTilt"
    static let springResponse = "biandan.motionSpringResponse"
    static let springDamping = "biandan.motionSpringDamping"
    static let popAmount = "biandan.motionPopAmount"
    static let glassStrength = "biandan.motionGlassStrength"
}

// MARK: - 毛玻璃与弹簧的参数（设置 → 高级 → 毛玻璃与弹簧）

/// 弹簧预设：点一下同时设好弹簧速度（response）和弹性（dampingFraction）。
enum GlassSpringPreset: String, CaseIterable, Identifiable {
    case lively, gentle, bouncy

    var id: String { rawValue }

    var title: String {
        switch self {
        case .lively: return "灵动"
        case .gentle: return "柔和"
        case .bouncy: return "Q弹"
        }
    }

    var response: Double {
        switch self {
        case .lively: return 0.35
        case .gentle: return 0.60
        case .bouncy: return 0.50
        }
    }

    var damping: Double {
        switch self {
        case .lively: return 0.55
        case .gentle: return 0.88
        case .bouncy: return 0.42
        }
    }

    /// 两个滑杆正好是某个预设时返回它（设置页高亮那个预设），否则 nil（自定义）。
    static func matching(response: Double, damping: Double) -> GlassSpringPreset? {
        allCases.first { abs($0.response - response) < 0.005 && abs($0.damping - damping) < 0.005 }
    }
}

/// 两个滑杆的范围。
enum GlassSpringRange {
    static let response: ClosedRange<Double> = 0.15...1.0
    static let damping: ClosedRange<Double> = 0.25...1.0

    static func clamp(_ value: Double, to range: ClosedRange<Double>) -> Double {
        min(max(value, range.lowerBound), range.upperBound)
    }
}

/// 选中卡片「弹一下」、象限按下去的幅度。
enum GlassPopAmount: String, CaseIterable, Identifiable {
    case small, medium, large

    var id: String { rawValue }

    var title: String {
        switch self {
        case .small: return "小"
        case .medium: return "中"
        case .large: return "大"
        }
    }

    /// 选中卡片时在当前大小上再放大多少（悬停时也一样明显）。
    var cardExtra: CGFloat {
        switch self {
        case .small: return 0.03
        case .medium: return 0.06
        case .large: return 0.09
        }
    }

    /// 象限按下去缩多少。
    var quadrantDepth: CGFloat {
        switch self {
        case .small: return 0.015
        case .medium: return 0.03
        case .large: return 0.045
        }
    }
}

/// 毛玻璃的浓度：垫底柔光、淡色层、描边一起乘这个系数。
enum GlassStrength: String, CaseIterable, Identifiable {
    case light, standard, strong

    var id: String { rawValue }

    var title: String {
        switch self {
        case .light: return "淡"
        case .standard: return "标准"
        case .strong: return "浓"
        }
    }

    var multiplier: Double {
        switch self {
        case .light: return 0.7
        case .standard: return 1
        case .strong: return 1.35
        }
    }
}

// MARK: - 设置

@MainActor
@Observable
final class MotionSettings {
    static let shared = MotionSettings()

    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private var observers: [NSObjectProtocol] = []

    /// 用户选的档位（不含系统状态）。
    var level: MotionLevel {
        didSet { defaults.set(level.rawValue, forKey: MotionDefaultsKey.level) }
    }
    /// 任务卡片悬停抬起、完成圆圈回弹（P1）。
    var cardSpring: Bool {
        didSet { defaults.set(cardSpring, forKey: MotionDefaultsKey.cardSpring) }
    }
    /// 完成任务时的庆祝效果（P1）。
    var celebrate: Bool {
        didSet { defaults.set(celebrate, forKey: MotionDefaultsKey.celebrate) }
    }
    /// 完成率圆环里的液面（P2）。
    var liquidRing: Bool {
        didSet { defaults.set(liquidRing, forKey: MotionDefaultsKey.liquidRing) }
    }
    /// 番茄钟像素小猫（P3），默认关。
    var pixelCat: Bool {
        didSet { defaults.set(pixelCat, forKey: MotionDefaultsKey.pixelCat) }
    }
    /// 番茄钟倒计时的样式（经典 / 液体 / 星点），默认液体。不受档位限制：「精简」「关闭」档静止显示。
    var pomodoroDialStyle: PomodoroDialStyle {
        didSet { defaults.set(pomodoroDialStyle.rawValue, forKey: MotionDefaultsKey.pomodoroDialStyle) }
    }
    /// 清单、四象限里选中的任务卡片用分类色毛玻璃底（FrostedSurface），默认开。
    /// 不受档位限制：玻璃是外观，「关闭」档也保留。
    var frostedCards: Bool {
        didSet { defaults.set(frostedCards, forKey: MotionDefaultsKey.frostedSelection) }
    }
    /// 鼠标移进、选中的四象限用毛玻璃，单击空白处有涟漪，默认开。
    var frostedQuadrants: Bool {
        didSet { defaults.set(frostedQuadrants, forKey: MotionDefaultsKey.frostedQuadrants) }
    }
    /// 任务卡片跟着鼠标倾斜（最多 4°），默认关；只在「完整」档生效。
    var cardTilt: Bool {
        didSet { defaults.set(cardTilt, forKey: MotionDefaultsKey.cardTilt) }
    }
    /// 卡片、四象限用的弹簧速度（response，秒），越小越快。
    var springResponse: Double {
        didSet { defaults.set(springResponse, forKey: MotionDefaultsKey.springResponse) }
    }
    /// 卡片、四象限用的弹性（dampingFraction），越小越弹，1.0 不回弹。
    var springDamping: Double {
        didSet { defaults.set(springDamping, forKey: MotionDefaultsKey.springDamping) }
    }
    /// 选中卡片弹一下、象限按下去的幅度。
    var popAmount: GlassPopAmount {
        didSet { defaults.set(popAmount.rawValue, forKey: MotionDefaultsKey.popAmount) }
    }
    /// 毛玻璃浓度。
    var glassStrength: GlassStrength {
        didSet { defaults.set(glassStrength.rawValue, forKey: MotionDefaultsKey.glassStrength) }
    }

    /// 系统「减弱动态效果」。
    private(set) var systemReduceMotion: Bool
    /// 低电量模式。
    private(set) var lowPower: Bool

    /// - Parameters:
    ///   - systemReduceMotion / lowPower：测试用，传入后使用固定值并且不监听系统变化。
    init(defaults: UserDefaults = .standard, systemReduceMotion: Bool? = nil, lowPower: Bool? = nil) {
        self.defaults = defaults
        level = MotionLevel(rawValue: defaults.string(forKey: MotionDefaultsKey.level) ?? "") ?? .full
        cardSpring = defaults.object(forKey: MotionDefaultsKey.cardSpring) as? Bool ?? true
        celebrate = defaults.object(forKey: MotionDefaultsKey.celebrate) as? Bool ?? true
        liquidRing = defaults.object(forKey: MotionDefaultsKey.liquidRing) as? Bool ?? true
        pixelCat = defaults.object(forKey: MotionDefaultsKey.pixelCat) as? Bool ?? false
        pomodoroDialStyle = PomodoroDialStyle(rawValue: defaults.string(forKey: MotionDefaultsKey.pomodoroDialStyle) ?? "") ?? .liquid
        let frosted = defaults.object(forKey: MotionDefaultsKey.frostedSelection) as? Bool ?? true
        frostedCards = frosted
        // 以前卡片和四象限共用一个开关：没单独设过四象限时，沿用原来那个开关的值。
        frostedQuadrants = defaults.object(forKey: MotionDefaultsKey.frostedQuadrants) as? Bool ?? frosted
        cardTilt = defaults.object(forKey: MotionDefaultsKey.cardTilt) as? Bool ?? false
        springResponse = GlassSpringRange.clamp(defaults.object(forKey: MotionDefaultsKey.springResponse) as? Double
                                                ?? GlassSpringPreset.lively.response, to: GlassSpringRange.response)
        springDamping = GlassSpringRange.clamp(defaults.object(forKey: MotionDefaultsKey.springDamping) as? Double
                                               ?? GlassSpringPreset.lively.damping, to: GlassSpringRange.damping)
        popAmount = GlassPopAmount(rawValue: defaults.string(forKey: MotionDefaultsKey.popAmount) ?? "") ?? .medium
        glassStrength = GlassStrength(rawValue: defaults.string(forKey: MotionDefaultsKey.glassStrength) ?? "") ?? .standard
        self.systemReduceMotion = systemReduceMotion ?? Self.readSystemReduceMotion()
        self.lowPower = lowPower ?? ProcessInfo.processInfo.isLowPowerModeEnabled
        if systemReduceMotion == nil && lowPower == nil {
            observeSystem()
        }
    }

    // MARK: 换算结果

    /// 最终生效的档位。
    var effectiveLevel: MotionLevel {
        MotionLevel.effective(preferred: level, systemReduceMotion: systemReduceMotion)
    }

    /// 系统设置把档位压低了（用于设置页说明）。
    var isLimitedBySystem: Bool { effectiveLevel < level }

    /// 循环动画是否运行（另外还要窗口可见，见 motionLoop / MotionTimeline）。
    var allowsLoops: Bool { MotionLevel.loopsAllowed(effective: effectiveLevel, lowPower: lowPower) }

    /// 装饰性的一次性效果（图标弹跳等）只在「完整」档播放。
    var allowsDecorative: Bool { effectiveLevel == .full }

    /// 卡片弹簧手感只在「完整」档生效。
    var cardSpringActive: Bool { effectiveLevel == .full && cardSpring }
    /// 卡片跟着鼠标倾斜只在「完整」档生效。
    var cardTiltActive: Bool { effectiveLevel == .full && cardTilt }
    /// 卡片、四象限用的弹簧（设置里可调）。完成圆圈、液面、粒子滑杆等仍用固定的 .snappy / .gentle / .bouncy。
    var glassSpring: MotionStyle { .spring(response: springResponse, damping: springDamping) }

    func applyPreset(_ preset: GlassSpringPreset) {
        springResponse = preset.response
        springDamping = preset.damping
    }

    /// 「毛玻璃与弹簧」分区恢复默认。
    func resetGlassSpring() {
        frostedCards = true
        frostedQuadrants = true
        cardSpring = true
        cardTilt = false
        applyPreset(.lively)
        popAmount = .medium
        glassStrength = .standard
    }
    /// 庆祝效果：「精简」档只保留淡入淡出版本。
    var celebrateActive: Bool { effectiveLevel != .off && celebrate }
    /// 液面：「精简」档静止显示。
    var liquidRingActive: Bool { effectiveLevel != .off && liquidRing }
    /// 小猫：「精简」档显示静态图。
    var pixelCatActive: Bool { effectiveLevel != .off && pixelCat }

    // MARK: 系统状态

    private static func readSystemReduceMotion() -> Bool {
        #if os(macOS)
        return NSWorkspace.shared.accessibilityDisplayShouldReduceMotion
        #else
        return UIAccessibility.isReduceMotionEnabled
        #endif
    }

    func refreshSystemState() {
        let reduce = Self.readSystemReduceMotion()
        if reduce != systemReduceMotion { systemReduceMotion = reduce }
        let power = ProcessInfo.processInfo.isLowPowerModeEnabled
        if power != lowPower { lowPower = power }
    }

    private func observeSystem() {
        let center = NotificationCenter.default
        observers.append(center.addObserver(forName: .NSProcessInfoPowerStateDidChange,
                                            object: nil, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated { self?.refreshSystemState() }
        })
        #if os(macOS)
        observers.append(NSWorkspace.shared.notificationCenter.addObserver(
            forName: NSWorkspace.accessibilityDisplayOptionsDidChangeNotification,
            object: nil, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated { self?.refreshSystemState() }
        })
        #else
        observers.append(center.addObserver(forName: UIAccessibility.reduceMotionStatusDidChangeNotification,
                                            object: nil, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated { self?.refreshSystemState() }
        })
        #endif
    }
}

// MARK: - 动画曲线

/// 动画曲线。按档位换算：「关闭」一律不动；「精简」时长不超过 0.2 秒、弹簧改成 easeOut。
indirect enum MotionStyle: Equatable {
    case easeInOut(Double)
    case easeOut(Double)
    case easeIn(Double)
    case linear(Double)
    case spring(response: Double, damping: Double)
    /// 只在「完整」档播放：滚动定位、抖动提示这类位移明显的动画。
    case fullOnly(MotionStyle)
    /// 「精简」档也保持原样：进度条、倒计时圆环这类跟着数据走的平滑过渡；「关闭」时才去掉。
    case steady(MotionStyle)

    // 全项目统一的三档弹簧，新代码只用这三档。
    /// 灵动：悬停、按压、小元素。
    static let snappy = MotionStyle.spring(response: 0.35, damping: 0.60)
    /// 柔和：面板展开、卡片移位。
    static let gentle = MotionStyle.spring(response: 0.60, damping: 0.88)
    /// Q弹：庆祝、小猫。
    static let bouncy = MotionStyle.spring(response: 0.50, damping: 0.42)

    /// 滚动定位（ScrollViewProxy.scrollTo）：「精简」档直接跳过去。
    static func scroll(_ duration: Double) -> MotionStyle { .fullOnly(.easeInOut(duration)) }

    /// 「精简」档的最长时长。
    static let reducedMaxDuration: Double = 0.2

    /// 在指定档位下实际使用的曲线；nil 表示不做动画。
    func resolved(at level: MotionLevel) -> MotionStyle? {
        switch self {
        case .fullOnly(let inner):
            return level == .full ? inner.resolved(at: .full) : nil
        case .steady(let inner):
            return level == .off ? nil : inner.resolved(at: .full)
        default:
            break
        }
        switch level {
        case .off:
            return nil
        case .full:
            return self
        case .reduced:
            let cap = Self.reducedMaxDuration
            switch self {
            case .easeInOut(let d): return .easeInOut(min(d, cap))
            case .easeOut(let d): return .easeOut(min(d, cap))
            case .easeIn(let d): return .easeIn(min(d, cap))
            case .linear(let d): return .linear(min(d, cap))
            case .spring(let response, _): return .easeOut(min(response * 0.5, cap))
            case .fullOnly, .steady: return nil
            }
        }
    }

    var animation: Animation {
        switch self {
        case .easeInOut(let d): return .easeInOut(duration: d)
        case .easeOut(let d): return .easeOut(duration: d)
        case .easeIn(let d): return .easeIn(duration: d)
        case .linear(let d): return .linear(duration: d)
        case .spring(let response, let damping): return .spring(response: response, dampingFraction: damping)
        case .fullOnly(let inner), .steady(let inner): return inner.animation
        }
    }
}

// MARK: - 代替 withAnimation

/// 代替 `withAnimation`：按当前档位决定动画；不做动画时连 `.animation(_:value:)` 的隐式动画也一并关掉。
@MainActor
@discardableResult
func withMotion<Result>(_ style: MotionStyle, _ body: () throws -> Result) rethrows -> Result {
    if let animation = style.resolved(at: MotionSettings.shared.effectiveLevel)?.animation {
        return try withAnimation(animation, body)
    }
    var transaction = Transaction()
    transaction.disablesAnimations = true
    return try withTransaction(transaction, body)
}

/// 不做动画地改状态（连 `.animation(_:value:)` 的隐式动画也关掉），例如先把对勾归零再画出来。
@MainActor
@discardableResult
func withoutMotion<Result>(_ body: () throws -> Result) rethrows -> Result {
    var transaction = Transaction()
    transaction.disablesAnimations = true
    return try withTransaction(transaction, body)
}

// MARK: - 列表行的插入和移除

enum MotionRows {
    /// 列表超过这么多行时，插入和移除不做动画（本地可能有几千条任务）。
    static let limit = 200

    /// 变化前后都不超过上限才做动画：展开 / 收起一大段「已完成」时不会一次动几百行。
    static func animates(previous: Int, current: Int) -> Bool {
        max(previous, current) <= limit
    }
}

extension AnyTransition {
    /// 任务卡片离开列表：往右滑出并淡出；新出现的卡片淡入。配合 `.motionTransition` 使用。
    static var cardRemoval: AnyTransition {
        .asymmetric(insertion: .opacity, removal: .move(edge: .trailing).combined(with: .opacity))
    }
}

// MARK: - 代替 .animation / .transition / repeatForever

extension View {
    /// 代替 `.animation(_:value:)`。
    func motionAnimation<V: Equatable>(_ style: MotionStyle, value: V) -> some View {
        modifier(MotionAnimationModifier(style: style, value: value))
    }

    /// 加在装任务卡片的容器上：行的增减（完成后离开、新建、改期）用柔和弹簧过渡，其余卡片顺势补位。
    /// 行数超过 `MotionRows.limit` 时不做动画。
    func motionRows(_ ids: [String]) -> some View {
        modifier(MotionRowsModifier(ids: ids))
    }

    /// 代替 `.transition(_:)`：「精简」档换成淡入淡出，「关闭」档不做转场。
    func motionTransition(_ transition: AnyTransition) -> some View {
        modifier(MotionTransitionModifier(transition: transition))
    }

    /// 代替 `onAppear { withAnimation(x.repeatForever(...)) { phase = true } }`。
    /// 只在「完整」档、不是低电量模式、窗口可见时运行；停下时 phase 回到 false（静止状态）。
    func motionLoop(_ phase: Binding<Bool>, animation: Animation, autoreverses: Bool) -> some View {
        modifier(MotionLoopModifier(phase: phase, animation: animation, autoreverses: autoreverses))
    }
}

private struct MotionAnimationModifier<V: Equatable>: ViewModifier {
    let style: MotionStyle
    let value: V

    func body(content: Content) -> some View {
        content.animation(style.resolved(at: MotionSettings.shared.effectiveLevel)?.animation, value: value)
    }
}

private struct MotionRowsModifier: ViewModifier {
    let ids: [String]
    @State private var previousCount = 0

    func body(content: Content) -> some View {
        let animates = MotionRows.animates(previous: previousCount, current: ids.count)
        let animation = animates ? MotionStyle.gentle.resolved(at: MotionSettings.shared.effectiveLevel)?.animation : nil
        content
            .animation(animation, value: ids)
            .onAppear { previousCount = ids.count }
            .onChange(of: ids.count) { _, count in previousCount = count }
    }
}

private struct MotionTransitionModifier: ViewModifier {
    let transition: AnyTransition

    func body(content: Content) -> some View {
        let resolved: AnyTransition
        switch MotionSettings.shared.effectiveLevel {
        case .full: resolved = transition
        case .reduced: resolved = .opacity
        case .off: resolved = .identity
        }
        return content.transition(resolved)
    }
}

private struct MotionLoopModifier: ViewModifier {
    @Binding var phase: Bool
    let animation: Animation
    let autoreverses: Bool

    @State private var windowVisible = true
    @Environment(\.pageVisible) private var pageVisible
    /// 每次重新同步加一，丢掉还没执行的旧启动请求。
    @State private var generation = 0

    func body(content: Content) -> some View {
        let running = MotionSettings.shared.allowsLoops && windowVisible && pageVisible
        content
            .background(WindowVisibilityReader(visible: $windowVisible))
            .onAppear { sync(running: running) }
            .onChange(of: running) { _, now in sync(running: now) }
    }

    private func sync(running: Bool) {
        generation += 1
        let current = generation
        // 先无动画地回到静止状态，停掉正在播放的循环。
        var stop = Transaction()
        stop.disablesAnimations = true
        withTransaction(stop) { phase = false }
        guard running else { return }
        Task { @MainActor in
            guard current == generation else { return }
            withAnimation(animation.repeatForever(autoreverses: autoreverses)) { phase = true }
        }
    }
}

// MARK: - 代替 TimelineView(.animation)

/// 循环动画用的时钟：设置不允许循环、低电量、窗口被完全遮住时暂停。
/// `running` 为 false 时画面应停在静止状态（例如时间固定为 0）。
/// 常驻的装饰动画 minimumInterval 不低于 1/30；交互中（悬停、识别中）可以临时提高。
/// `active` 由调用方决定什么时候需要动（例如只在刚变化后的几秒、鼠标悬停时），其余时间不占 CPU。
struct MotionTimeline<Content: View>: View {
    let minimumInterval: Double
    let active: Bool
    let content: (_ date: Date, _ running: Bool) -> Content

    @State private var windowVisible = true
    @Environment(\.pageVisible) private var pageVisible

    init(minimumInterval: Double = 1.0 / 30.0, active: Bool = true,
         @ViewBuilder content: @escaping (_ date: Date, _ running: Bool) -> Content) {
        self.minimumInterval = minimumInterval
        self.active = active
        self.content = content
    }

    var body: some View {
        let running = MotionSettings.shared.allowsLoops && windowVisible && pageVisible && active
        TimelineView(.animation(minimumInterval: minimumInterval, paused: !running)) { context in
            content(context.date, running)
        }
        .background(WindowVisibilityReader(visible: $windowVisible))
    }
}

// MARK: - 所在页面是否正在显示

private struct PageVisibleKey: EnvironmentKey {
    static let defaultValue = true
}

extension EnvironmentValues {
    /// 所在页面是否正在显示。iPhone 的 TabView 会把切走的页面保留在后台，这时设为 false：
    /// 循环动画（MotionTimeline、motionLoop）暂停，倒计时等周期刷新也可以据此暂停。Mac 和弹窗里始终为 true。
    var pageVisible: Bool {
        get { self[PageVisibleKey.self] }
        set { self[PageVisibleKey.self] = newValue }
    }
}

// MARK: - 窗口是否可见

#if os(macOS)
/// 读取所在窗口是否可见（没有被其他窗口完全遮住、没有最小化）。
/// 用遮挡状态而不是「是否为前台窗口」：浮窗球、引导浮层这类面板平时就不是 key window，但仍然看得见。
struct WindowVisibilityReader: NSViewRepresentable {
    @Binding var visible: Bool

    func makeNSView(context: Context) -> WindowVisibilityProbe {
        let view = WindowVisibilityProbe()
        view.onChange = { visible = $0 }
        return view
    }

    func updateNSView(_ view: WindowVisibilityProbe, context: Context) {
        view.onChange = { visible = $0 }
    }
}

final class WindowVisibilityProbe: NSView {
    var onChange: ((Bool) -> Void)?
    private var token: NSObjectProtocol?
    private var lastReported: Bool?

    override func viewDidMoveToWindow() {
        super.viewDidMoveToWindow()
        if let token { NotificationCenter.default.removeObserver(token) }
        token = nil
        guard let window else { return }
        token = NotificationCenter.default.addObserver(forName: NSWindow.didChangeOcclusionStateNotification,
                                                       object: window, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated { self?.report() }
        }
        report()
    }

    private func report() {
        let visible = window?.occlusionState.contains(.visible) ?? true
        guard visible != lastReported else { return }
        lastReported = visible
        // 不在视图更新过程中改 SwiftUI 状态。
        Task { @MainActor [weak self] in self?.onChange?(visible) }
    }

    override func hitTest(_ point: NSPoint) -> NSView? { nil }
}
#else
/// iOS：应用回到后台时系统本来就会停掉渲染，这里始终视为可见。
struct WindowVisibilityReader: View {
    @Binding var visible: Bool

    var body: some View {
        Color.clear.allowsHitTesting(false)
    }
}
#endif
