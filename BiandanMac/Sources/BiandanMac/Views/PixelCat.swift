import SwiftUI

// MARK: - 番茄钟像素小猫（P3）
//
// 放在番茄钟面板顶部，跟着计时状态变化：
// 没在计时 → 睡觉；专注中 → 醒着陪你（眨眼、摇尾巴）；暂停 → 伸懒腰、打哈欠；
// 计满一个番茄 → 开心地跳、冒爱心（结束后 1 分钟内打开面板也会看到）。
// 「完整」档可以拖起来：被拎着会晃，松手掉下去压扁再弹回；单击开心一下。
// 「精简」档只显示每种状态的静态图，不能拖；「关闭」档或开关关掉时不显示。
// 规划见 docs/macos/motion-plan.md。

enum PixelCatMood: Equatable {
    case sleeping, focusing, stretching, cheering

    static func make(session: PomodoroSession?, cheering: Bool) -> PixelCatMood {
        if cheering { return .cheering }
        guard let session else { return .sleeping }
        return session.isPaused ? .stretching : .focusing
    }

    var caption: String {
        switch self {
        case .sleeping: return "小猫在睡觉，开始专注就会醒"
        case .focusing: return "小猫陪你专注中"
        case .stretching: return "暂停了，小猫伸个懒腰"
        case .cheering: return "完成一个番茄！"
        }
    }
}

/// 小猫某一时刻的样子。单独拿出来便于测试。
struct PixelCatPose: Equatable {
    var eyes: CatEyes
    var tailUp: Bool
    var mouthOpen: Bool
    /// 跳起的高度（像素格）。
    var hop: Double
    /// 伸懒腰的程度（0…1）：身体变长、变矮。
    var stretch: Double
    /// 呼吸缩放（1 为原大小）。
    var breath: Double

    /// - animated: false 时返回这种状态的静态图（「精简」档、低电量、窗口被遮住时）。
    static func make(mood: PixelCatMood, time t: Double, animated: Bool) -> PixelCatPose {
        guard animated else {
            switch mood {
            case .sleeping:
                return PixelCatPose(eyes: .closed, tailUp: false, mouthOpen: false, hop: 0, stretch: 0, breath: 1)
            case .focusing:
                return PixelCatPose(eyes: .open, tailUp: true, mouthOpen: false, hop: 0, stretch: 0, breath: 1)
            case .stretching:
                return PixelCatPose(eyes: .closed, tailUp: false, mouthOpen: true, hop: 0, stretch: 1, breath: 1)
            case .cheering:
                return PixelCatPose(eyes: .happy, tailUp: true, mouthOpen: true, hop: 0, stretch: 0, breath: 1)
            }
        }
        switch mood {
        case .sleeping:
            return PixelCatPose(eyes: .closed, tailUp: false, mouthOpen: false, hop: 0, stretch: 0,
                                breath: 1 + 0.04 * sin(t * 1.4))
        case .focusing:
            let blink = PixelMath.frac(t / 3.7) < 0.05
            let tail = Int(floor(t * 1.6)).isMultiple(of: 2)
            return PixelCatPose(eyes: blink ? .closed : .open, tailUp: tail, mouthOpen: false, hop: 0, stretch: 0,
                                breath: 1 + 0.02 * sin(t * 3))
        case .stretching:
            // 3 秒一个循环：慢慢伸长 → 停一下打哈欠 → 缩回来 → 歇一会儿。
            let p = PixelMath.frac(t / 3)
            let s: Double
            if p < 0.4 { s = p / 0.4 } else if p < 0.6 { s = 1 } else { s = max(0, 1 - (p - 0.6) / 0.3) }
            return PixelCatPose(eyes: .closed, tailUp: s > 0.5, mouthOpen: s > 0.85, hop: 0, stretch: s, breath: 1)
        case .cheering:
            // 0.7 秒跳一下，落地后停一小会儿。
            let p = PixelMath.frac(t / 0.7)
            let hop = p < 0.5 ? sin(p / 0.5 * .pi) * 5 : 0
            return PixelCatPose(eyes: .happy, tailUp: Int(floor(t * 6)).isMultiple(of: 2), mouthOpen: hop > 2,
                                hop: hop, stretch: 0, breath: 1)
        }
    }

    /// 被拎起来时：眼睛睁大、嘴张开。
    static let lifted = PixelCatPose(eyes: .open, tailUp: false, mouthOpen: true, hop: 0, stretch: 0, breath: 1)
}

/// 拖动的临时状态。用 @GestureState 保存：手势结束或被打断时自动复位，小猫不会悬在半空。
struct CatDrag: Equatable {
    var active = false
    var translation: CGSize = .zero
    var velocity: CGFloat = 0
}

// MARK: - 面板里的小猫条

struct PomodoroCatStrip: View {
    @Environment(AppModel.self) private var model
    let session: PomodoroSession?

    /// 小猫在小窝里的横向位置（0…1），面板宽度变了也不会跑出去。
    @State private var xFraction: Double = 0.72
    /// 松手时 translation 归零：用 0.18 秒 easeIn 落回地面（拖动只在「完整」档开启）。
    @GestureState(resetTransaction: Transaction(animation: .easeIn(duration: 0.18)))
    private var drag = CatDrag()
    @State private var cheering = false
    @State private var cheerGeneration = 0
    /// 落地压扁（1 为正常）。
    @State private var squash: Double = 1

    private let pixel: CGFloat = 3
    private let laneHeight: CGFloat = 60

    var body: some View {
        let full = MotionSettings.shared.effectiveLevel == .full
        let mood = PixelCatMood.make(session: session, cheering: cheering)
        GeometryReader { geo in
            lane(width: geo.size.width, mood: mood, full: full)
        }
        .frame(height: laneHeight)
        .background(RoundedRectangle(cornerRadius: 10, style: .continuous).fill(Theme.card))
        .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).stroke(Theme.line, lineWidth: 1))
        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
        .overlay(alignment: .topLeading) {
            Text(verbatim: drag.active ? "被拎起来了！" : mood.caption)
                .font(.system(size: 11))
                .foregroundStyle(Theme.subtext)
                .padding(.horizontal, 10)
                .padding(.top, 7)
                .allowsHitTesting(false)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(mood.caption)
        .onAppear {
            // 刚计满一个番茄、1 分钟内打开面板，也开心一下。
            if let at = model.lastPomodoroCompletedAt, Date().timeIntervalSince(at) < 60 {
                cheer(seconds: 4, haptic: false)
            }
        }
        .onChange(of: model.lastPomodoroCompletedAt) { _, at in
            if at != nil { cheer(seconds: 4, haptic: false) }
        }
    }

    private func lane(width w: CGFloat, mood: PixelCatMood, full: Bool) -> some View {
        let spriteW = CGFloat(CatSprites.width) * pixel
        let spriteH = CGFloat(CatSprites.height) * pixel
        // 精灵图左边缘到猫身中心的距离（右边多出一截是尾巴）。
        let bodyOffset = CGFloat(CatSprites.bodyCenterColumn) * pixel
        let minX = bodyOffset + 8
        let maxX = max(minX, w - (spriteW - bodyOffset) - 6)
        let usable = max(maxX - minX, 1)
        let restX = minX + CGFloat(xFraction) * usable
        let bodyX = min(max(restX + drag.translation.width, minX), maxX)
        let groundY = laneHeight - 9
        let maxLift = max(groundY - spriteH - 2, 0)
        let lift: CGFloat = drag.active ? -min(maxLift, max(0, -drag.translation.height) + 6) : 0
        let swing: Double = drag.active ? max(-25, min(25, -Double(drag.velocity) / 35)) : 0
        let shadowScale = max(0.4, 1 - (-lift) / 40)

        return MotionTimeline(minimumInterval: 1.0 / 12.0) { date, running in
            let t = running ? date.timeIntervalSinceReferenceDate : 0
            let pose = drag.active ? PixelCatPose.lifted : PixelCatPose.make(mood: mood, time: t, animated: running)
            let hop = CGFloat(pose.hop) * pixel
            let footY = groundY + lift - hop
            ZStack(alignment: .topLeading) {
                ground(width: w, groundY: groundY)

                Ellipse()
                    .fill(Theme.Pixel.outline.opacity(0.16 * Double(shadowScale)))
                    .frame(width: 13 * pixel * shadowScale, height: 2 * pixel * shadowScale)
                    .position(x: bodyX, y: groundY)

                // 缩放、倾斜只加在里面的画面上，拖动区域保持精灵图原来的大小。
                ZStack {
                    PixelArtView(sprite: CatSprites.frame(eyes: pose.eyes, tailUp: pose.tailUp, mouthOpen: pose.mouthOpen),
                                 palette: CatSprites.palette, pixel: pixel)
                        .equatable()
                        .scaleEffect(x: (1 + 0.14 * pose.stretch) * (2 - squash),
                                     y: (1 - 0.12 * pose.stretch) * squash * pose.breath,
                                     anchor: CatSprites.footAnchor)
                        .rotationEffect(.degrees(swing), anchor: CatSprites.scruffAnchor)
                        .motionAnimation(.snappy, value: swing)
                }
                .frame(width: spriteW, height: spriteH)
                .contentShape(Rectangle())
                .gesture(dragGesture(restX: restX, minX: minX, maxX: maxX, usable: usable), including: full ? .all : .none)
                .onTapGesture { cheer(seconds: 1.4, haptic: true) }
                .position(x: bodyX - bodyOffset + spriteW / 2, y: footY - spriteH / 2)

                if mood == .sleeping && !drag.active {
                    snore(time: t, running: running, x: bodyX + 4 * pixel, topY: footY - spriteH)
                }
                if mood == .cheering && !drag.active {
                    heart(time: t, running: running, x: bodyX, topY: footY - spriteH)
                }
            }
        }
    }

    // MARK: 小窝

    private func ground(width w: CGFloat, groundY: CGFloat) -> some View {
        ZStack(alignment: .topLeading) {
            Rectangle()
                .fill(Theme.line)
                .frame(width: w, height: 1)
                .position(x: w / 2, y: groundY + 0.5)
            // 几簇小草。
            ForEach([0.08, 0.15, 0.44, 0.9], id: \.self) { f in
                let x = w * CGFloat(f)
                Rectangle().fill(Theme.done.opacity(0.55))
                    .frame(width: pixel, height: pixel * 2)
                    .position(x: x, y: groundY - pixel)
                Rectangle().fill(Theme.done.opacity(0.55))
                    .frame(width: pixel, height: pixel)
                    .position(x: x + pixel, y: groundY - pixel * 0.5)
            }
        }
        .allowsHitTesting(false)
    }

    // MARK: z z z

    @ViewBuilder
    private func snore(time t: Double, running: Bool, x: CGFloat, topY: CGFloat) -> some View {
        if running {
            ForEach(0..<3, id: \.self) { index in
                let p = PixelMath.frac(t * 0.3 + Double(index) / 3)
                Text(verbatim: "z")
                    .font(.system(size: 8 + 5 * p, weight: .heavy, design: .monospaced))
                    .foregroundStyle(Theme.subtext)
                    .opacity(sin(p * .pi))
                    .position(x: x + CGFloat(p) * 5 * pixel, y: topY + 2 * pixel - CGFloat(p) * 6 * pixel)
                    .allowsHitTesting(false)
            }
        } else {
            Text(verbatim: "z z")
                .font(.system(size: 10, weight: .heavy, design: .monospaced))
                .foregroundStyle(Theme.subtext)
                .position(x: x + 3 * pixel, y: topY - pixel)
                .allowsHitTesting(false)
        }
    }

    // MARK: 爱心

    private func heart(time t: Double, running: Bool, x: CGFloat, topY: CGFloat) -> some View {
        let p = running ? PixelMath.frac(t / 1.2) : 0.3
        return PixelArtView(sprite: PixelHeart.sprite, palette: PixelHeart.palette, pixel: pixel * 0.8)
            .equatable()
            .opacity(running ? 1 - p * p : 1)
            .position(x: x, y: topY - 2 * pixel - CGFloat(p) * 6 * pixel)
            .allowsHitTesting(false)
    }

    // MARK: 交互

    private func dragGesture(restX: CGFloat, minX: CGFloat, maxX: CGFloat, usable: CGFloat) -> some Gesture {
        // 用全局坐标：小猫跟着鼠标移动，用自身坐标会抖。
        DragGesture(minimumDistance: 3, coordinateSpace: .global)
            .updating($drag) { value, state, _ in
                state.active = true
                state.translation = value.translation
                state.velocity = value.velocity.width
            }
            .onEnded { value in
                let final = min(max(restX + value.translation.width, minX), maxX)
                withoutMotion { xFraction = Double((final - minX) / usable) }
                land(fall: max(0, -value.translation.height) + 6)
            }
    }

    /// 落地：先快速压扁，再用 Q弹 弹簧弹回。
    private func land(fall: CGFloat) {
        let amount = min(0.28, Double(fall) / 120)
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(180))
            withoutMotion { squash = 1 - amount }
            try? await Task.sleep(for: .milliseconds(16))
            withMotion(.bouncy) { squash = 1 }
            if fall > 20 { PlatformActions.hapticTap() }
        }
    }

    private func cheer(seconds: Double, haptic: Bool) {
        cheerGeneration += 1
        let generation = cheerGeneration
        cheering = true
        if haptic { PlatformActions.hapticTap() }
        Task { @MainActor in
            try? await Task.sleep(for: .seconds(seconds))
            if generation == cheerGeneration { cheering = false }
        }
    }
}
