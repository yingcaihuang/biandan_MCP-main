import SwiftUI
import XCTest
@testable import BiandanMac

@MainActor
final class MotionTests: XCTestCase {
    /// 每个用例一份独立的 UserDefaults，用完删掉，不影响本机真实设置。
    private func makeDefaults() -> UserDefaults {
        let name = "MotionTests.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: name)!
        addTeardownBlock { defaults.removePersistentDomain(forName: name) }
        return defaults
    }

    private func makeSettings(_ defaults: UserDefaults? = nil,
                              reduceMotion: Bool = false, lowPower: Bool = false) -> MotionSettings {
        MotionSettings(defaults: defaults ?? makeDefaults(), systemReduceMotion: reduceMotion, lowPower: lowPower)
    }

    // MARK: 档位换算

    func testEffectiveLevel() {
        XCTAssertEqual(MotionLevel.effective(preferred: .full, systemReduceMotion: false), .full)
        XCTAssertEqual(MotionLevel.effective(preferred: .full, systemReduceMotion: true), .reduced)
        XCTAssertEqual(MotionLevel.effective(preferred: .reduced, systemReduceMotion: true), .reduced)
        XCTAssertEqual(MotionLevel.effective(preferred: .reduced, systemReduceMotion: false), .reduced)
        XCTAssertEqual(MotionLevel.effective(preferred: .off, systemReduceMotion: true), .off)
        XCTAssertEqual(MotionLevel.effective(preferred: .off, systemReduceMotion: false), .off)
    }

    func testLoopsAllowed() {
        XCTAssertTrue(MotionLevel.loopsAllowed(effective: .full, lowPower: false))
        XCTAssertFalse(MotionLevel.loopsAllowed(effective: .full, lowPower: true))
        XCTAssertFalse(MotionLevel.loopsAllowed(effective: .reduced, lowPower: false))
        XCTAssertFalse(MotionLevel.loopsAllowed(effective: .off, lowPower: false))
    }

    func testLevelOrdering() {
        XCTAssertLessThan(MotionLevel.off, .reduced)
        XCTAssertLessThan(MotionLevel.reduced, .full)
        XCTAssertEqual(MotionLevel.allCases, [.full, .reduced, .off])
    }

    // MARK: 曲线换算

    func testPlainStyles() {
        XCTAssertEqual(MotionStyle.easeInOut(0.35).resolved(at: .full), .easeInOut(0.35))
        XCTAssertEqual(MotionStyle.easeInOut(0.35).resolved(at: .reduced), .easeInOut(0.2))
        XCTAssertEqual(MotionStyle.easeOut(0.12).resolved(at: .reduced), .easeOut(0.12))
        XCTAssertEqual(MotionStyle.linear(0.9).resolved(at: .reduced), .linear(0.2))
        XCTAssertNil(MotionStyle.easeInOut(0.35).resolved(at: .off))
    }

    func testSpringBecomesShortEaseWhenReduced() {
        XCTAssertEqual(MotionStyle.snappy.resolved(at: .full), .snappy)
        XCTAssertEqual(MotionStyle.snappy.resolved(at: .reduced), .easeOut(0.175))
        XCTAssertEqual(MotionStyle.gentle.resolved(at: .reduced), .easeOut(0.2))
        XCTAssertNil(MotionStyle.bouncy.resolved(at: .off))
    }

    func testScrollOnlyInFull() {
        XCTAssertEqual(MotionStyle.scroll(0.3).resolved(at: .full), .easeInOut(0.3))
        XCTAssertNil(MotionStyle.scroll(0.3).resolved(at: .reduced))
        XCTAssertNil(MotionStyle.scroll(0.3).resolved(at: .off))
    }

    func testSteadyKeepsDurationWhenReduced() {
        XCTAssertEqual(MotionStyle.steady(.linear(0.9)).resolved(at: .full), .linear(0.9))
        XCTAssertEqual(MotionStyle.steady(.linear(0.9)).resolved(at: .reduced), .linear(0.9))
        XCTAssertNil(MotionStyle.steady(.linear(0.9)).resolved(at: .off))
    }

    // MARK: 设置保存

    func testDefaults() {
        let settings = makeSettings()
        XCTAssertEqual(settings.level, .full)
        XCTAssertTrue(settings.cardSpring)
        XCTAssertTrue(settings.celebrate)
        XCTAssertTrue(settings.liquidRing)
        XCTAssertFalse(settings.pixelCat)
    }

    func testPersistence() {
        let defaults = makeDefaults()
        let first = makeSettings(defaults)
        first.level = .reduced
        first.cardSpring = false
        first.celebrate = false
        first.pixelCat = true

        let second = makeSettings(defaults)
        XCTAssertEqual(second.level, .reduced)
        XCTAssertFalse(second.cardSpring)
        XCTAssertFalse(second.celebrate)
        XCTAssertTrue(second.liquidRing)
        XCTAssertTrue(second.pixelCat)
        XCTAssertEqual(defaults.string(forKey: MotionDefaultsKey.level), "reduced")
    }

    func testUnknownLevelFallsBackToFull() {
        let defaults = makeDefaults()
        defaults.set("weird", forKey: MotionDefaultsKey.level)
        XCTAssertEqual(makeSettings(defaults).level, .full)
    }

    // MARK: 开关跟随档位

    func testSwitchesFollowLevel() {
        let settings = makeSettings()
        XCTAssertTrue(settings.cardSpringActive)
        XCTAssertTrue(settings.allowsLoops)
        XCTAssertTrue(settings.allowsDecorative)

        settings.level = .reduced
        XCTAssertFalse(settings.cardSpringActive)
        XCTAssertTrue(settings.celebrateActive)
        XCTAssertFalse(settings.allowsLoops)
        XCTAssertFalse(settings.allowsDecorative)

        settings.level = .off
        XCTAssertFalse(settings.celebrateActive)
        XCTAssertFalse(settings.liquidRingActive)
        XCTAssertFalse(settings.pixelCatActive)
    }

    func testSystemReduceMotionLimitsLevel() {
        let settings = makeSettings(reduceMotion: true)
        XCTAssertEqual(settings.level, .full)
        XCTAssertEqual(settings.effectiveLevel, .reduced)
        XCTAssertTrue(settings.isLimitedBySystem)
        XCTAssertFalse(settings.cardSpringActive)

        settings.level = .off
        XCTAssertFalse(settings.isLimitedBySystem)
    }

    func testLowPowerPausesLoopsOnly() {
        let settings = makeSettings(lowPower: true)
        XCTAssertEqual(settings.effectiveLevel, .full)
        XCTAssertFalse(settings.allowsLoops)
        XCTAssertTrue(settings.cardSpringActive)
    }

    // MARK: P1 完成反馈

    func testCompletionFeedbackModes() {
        XCTAssertEqual(CompletionFeedback.mode(level: .full, celebrate: true, status: .pending), .full)
        XCTAssertEqual(CompletionFeedback.mode(level: .reduced, celebrate: true, status: .pending), .quick)
        XCTAssertEqual(CompletionFeedback.mode(level: .off, celebrate: true, status: .pending), .none)
        XCTAssertEqual(CompletionFeedback.mode(level: .full, celebrate: false, status: .pending), .none)
    }

    func testNoCelebrationWhenUndoingOrRestoring() {
        XCTAssertEqual(CompletionFeedback.mode(level: .full, celebrate: true, status: .completed), .none)
        XCTAssertEqual(CompletionFeedback.mode(level: .full, celebrate: true, status: .abandoned), .none)
    }

    func testCompletionDelays() {
        XCTAssertEqual(CompletionFeedback.none.delay, .zero)
        XCTAssertEqual(CompletionFeedback.quick.delay, .milliseconds(150))
        XCTAssertEqual(CompletionFeedback.full.delay, .milliseconds(380))
    }

    // MARK: P1 列表行动画上限

    func testRowAnimationLimit() {
        XCTAssertTrue(MotionRows.animates(previous: 0, current: 12))
        XCTAssertTrue(MotionRows.animates(previous: 200, current: 199))
        XCTAssertFalse(MotionRows.animates(previous: 150, current: 201))
        // 收起一大段「已完成」：变化前超过上限，也不做动画。
        XCTAssertFalse(MotionRows.animates(previous: 480, current: 30))
    }

    // MARK: P2 完成率液面

    private func sample(_ done: Int, _ total: Int, _ label: String = "今天") -> RingSample {
        RingSample(done: done, total: total, label: label)
    }

    func testLiquidSloshesWhenCompleting() {
        let result = LiquidRingReaction.make(from: sample(1, 4), to: sample(2, 4), level: .full, enabled: true)
        XCTAssertNotNil(result)
        XCTAssertGreaterThan(result?.slosh ?? 0, 0)
        XCTAssertEqual(result?.ripple, false)
    }

    func testLiquidSloshesDownWhenUndoing() {
        let result = LiquidRingReaction.make(from: sample(2, 4), to: sample(1, 4), level: .full, enabled: true)
        XCTAssertLessThan(result?.slosh ?? 0, 0)
        XCTAssertEqual(result?.ripple, false)
    }

    func testRippleOnlyWhenJustFinished() {
        XCTAssertEqual(LiquidRingReaction.make(from: sample(3, 4), to: sample(4, 4), level: .full, enabled: true)?.ripple, true)
        // 删掉一项未完成的任务也会变成 100%，但不算「完成了一项」。
        XCTAssertEqual(LiquidRingReaction.make(from: sample(3, 4), to: sample(3, 3), level: .full, enabled: true)?.ripple, false)
    }

    func testNoSloshWhenSwitchingRange() {
        XCTAssertNil(LiquidRingReaction.make(from: sample(1, 4, "今天"), to: sample(5, 9, "近 7 天"),
                                             level: .full, enabled: true))
    }

    func testNoSloshOutsideFullOrWhenDisabled() {
        XCTAssertNil(LiquidRingReaction.make(from: sample(1, 4), to: sample(2, 4), level: .reduced, enabled: true))
        XCTAssertNil(LiquidRingReaction.make(from: sample(1, 4), to: sample(2, 4), level: .off, enabled: true))
        XCTAssertNil(LiquidRingReaction.make(from: sample(1, 4), to: sample(2, 4), level: .full, enabled: false))
    }

    func testSloshStrengthCapped() {
        let big = LiquidRingReaction.make(from: sample(0, 2), to: sample(2, 2), level: .full, enabled: true)
        XCTAssertEqual(big?.slosh, 1)
        XCTAssertNil(LiquidRingReaction.make(from: sample(0, 0), to: sample(0, 0), level: .full, enabled: true))
    }

    // MARK: P3 番茄钟小猫

    func testCatMoodFollowsSession() {
        let session = PomodoroSession(startedAt: Date(), plannedMinutes: 25, title: "专注", link: nil)
        var paused = session
        paused.pause(at: Date())
        XCTAssertEqual(PixelCatMood.make(session: nil, cheering: false), .sleeping)
        XCTAssertEqual(PixelCatMood.make(session: session, cheering: false), .focusing)
        XCTAssertEqual(PixelCatMood.make(session: paused, cheering: false), .stretching)
        XCTAssertEqual(PixelCatMood.make(session: nil, cheering: true), .cheering)
        XCTAssertEqual(PixelCatMood.make(session: session, cheering: true), .cheering)
    }

    func testStaticCatPoses() {
        XCTAssertEqual(PixelCatPose.make(mood: .sleeping, time: 12.3, animated: false).eyes, .closed)
        XCTAssertEqual(PixelCatPose.make(mood: .focusing, time: 12.3, animated: false).eyes, .open)
        XCTAssertEqual(PixelCatPose.make(mood: .stretching, time: 12.3, animated: false).stretch, 1)
        XCTAssertEqual(PixelCatPose.make(mood: .cheering, time: 12.3, animated: false).eyes, .happy)
        // 静态图不跳、不呼吸，和时间无关。
        for mood in [PixelCatMood.sleeping, .focusing, .stretching, .cheering] {
            let a = PixelCatPose.make(mood: mood, time: 1, animated: false)
            let b = PixelCatPose.make(mood: mood, time: 99, animated: false)
            XCTAssertEqual(a, b)
            XCTAssertEqual(a.hop, 0)
            XCTAssertEqual(a.breath, 1)
        }
    }

    func testAnimatedCatPoses() {
        // 开心时 0.7 秒跳一下：前半段在空中，后半段落地。
        XCTAssertGreaterThan(PixelCatPose.make(mood: .cheering, time: 0.175, animated: true).hop, 4)
        XCTAssertEqual(PixelCatPose.make(mood: .cheering, time: 0.5, animated: true).hop, 0)
        // 伸懒腰 3 秒一个循环，1.5 秒时伸到最长、打哈欠。
        let stretched = PixelCatPose.make(mood: .stretching, time: 1.5, animated: true)
        XCTAssertEqual(stretched.stretch, 1)
        XCTAssertTrue(stretched.mouthOpen)
        XCTAssertEqual(PixelCatPose.make(mood: .stretching, time: 0, animated: true).stretch, 0)
        // 专注时会眨眼。
        XCTAssertEqual(PixelCatPose.make(mood: .focusing, time: 0.05, animated: true).eyes, .closed)
        XCTAssertEqual(PixelCatPose.make(mood: .focusing, time: 1.0, animated: true).eyes, .open)
    }

    func testCatFramesCovered() {
        for eyes in [CatEyes.open, .closed, .happy] {
            for tail in [true, false] {
                for mouth in [true, false] {
                    let sprite = CatSprites.frame(eyes: eyes, tailUp: tail, mouthOpen: mouth)
                    XCTAssertEqual(sprite.width, CatSprites.width)
                    XCTAssertEqual(sprite.height, CatSprites.height)
                }
            }
        }
        XCTAssertNotEqual(CatSprites.frame(eyes: .open, tailUp: true, mouthOpen: false),
                          CatSprites.frame(eyes: .closed, tailUp: true, mouthOpen: false))
    }

    // MARK: 番茄钟倒计时样式

    func testPomodoroDialStyleDefaultsAndPersistence() {
        let defaults = makeDefaults()
        let first = makeSettings(defaults)
        XCTAssertEqual(first.pomodoroDialStyle, .liquid)
        first.pomodoroDialStyle = .stars
        XCTAssertEqual(makeSettings(defaults).pomodoroDialStyle, .stars)
        defaults.set("weird", forKey: MotionDefaultsKey.pomodoroDialStyle)
        XCTAssertEqual(makeSettings(defaults).pomodoroDialStyle, .liquid)
        XCTAssertEqual(PomodoroDialStyle.allCases.map(\.title), ["经典", "液体", "星点"])
    }

    func testStarCountBySize() {
        XCTAssertEqual(PomodoroStars.count(size: 16), 12)
        XCTAssertEqual(PomodoroStars.count(size: 150), 48)
    }

    func testStarBrightness() {
        // 12 颗、剩一半：前 6 颗全亮，第 7 颗灭。
        XCTAssertEqual(PomodoroStars.brightness(index: 5, count: 12, fraction: 0.5), 1)
        XCTAssertEqual(PomodoroStars.brightness(index: 6, count: 12, fraction: 0.5), 0)
        // 多剩半颗：第 7 颗半亮，熄灭是渐变的。
        XCTAssertEqual(PomodoroStars.brightness(index: 6, count: 12, fraction: 0.5 + 1.0 / 24), 0.5, accuracy: 0.0001)
        XCTAssertEqual(PomodoroStars.brightness(index: 0, count: 12, fraction: 0), 0)
        XCTAssertEqual(PomodoroStars.brightness(index: 11, count: 12, fraction: 1.5), 1)
    }

    func testStarTip() {
        XCTAssertEqual(PomodoroStars.tipIndex(count: 12, fraction: 1), 11)
        XCTAssertEqual(PomodoroStars.tipIndex(count: 12, fraction: 0.5), 5)
        XCTAssertEqual(PomodoroStars.tipIndex(count: 12, fraction: 0.5 + 1.0 / 24), 6)
        XCTAssertNil(PomodoroStars.tipIndex(count: 12, fraction: 0))
    }

    func testLiquidDialLeavesHeadroom() {
        XCTAssertEqual(PomodoroLiquidDial.visualLevel(0), 0)
        XCTAssertEqual(PomodoroLiquidDial.visualLevel(1), 0.88, accuracy: 0.0001)
        XCTAssertEqual(PomodoroLiquidDial.visualLevel(0.5), 0.47, accuracy: 0.0001)
        XCTAssertEqual(PomodoroLiquidDial.visualLevel(2), 0.88, accuracy: 0.0001)
        XCTAssertLessThan(PomodoroLiquidDial.visualLevel(0.3), PomodoroLiquidDial.visualLevel(0.6))
    }

    // MARK: 番茄钟时长滑杆

    func testDurationStops() {
        XCTAssertEqual(PomodoroDurationScale.stops, [15, 25, 45, 60])
        XCTAssertEqual(PomodoroDurationScale.position(of: 15), 0)
        XCTAssertEqual(PomodoroDurationScale.position(of: 25), 1.0 / 3, accuracy: 0.0001)
        XCTAssertEqual(PomodoroDurationScale.position(of: 45), 2.0 / 3, accuracy: 0.0001)
        XCTAssertEqual(PomodoroDurationScale.position(of: 60), 1)
    }

    func testDurationBetweenAndOutsideStops() {
        // 35 分钟在 25 和 45 正中间。
        XCTAssertEqual(PomodoroDurationScale.position(of: 35), 0.5, accuracy: 0.0001)
        XCTAssertEqual(PomodoroDurationScale.position(of: 5), 0)
        XCTAssertEqual(PomodoroDurationScale.position(of: 120), 1)
        XCTAssertNil(PomodoroDurationScale.index(of: 35))
        XCTAssertEqual(PomodoroDurationScale.index(of: 45), 2)
    }

    func testDurationSnapping() {
        XCTAssertEqual(PomodoroDurationScale.nearestIndex(position: 0), 0)
        XCTAssertEqual(PomodoroDurationScale.nearestIndex(position: 0.16), 0)
        XCTAssertEqual(PomodoroDurationScale.nearestIndex(position: 0.2), 1)
        XCTAssertEqual(PomodoroDurationScale.nearestIndex(position: 0.9), 3)
        XCTAssertEqual(PomodoroDurationScale.nearestIndex(position: 1.5), 3)
        XCTAssertEqual(PomodoroDurationScale.nearestIndex(position: -1), 0)
    }

    func testWarmthEnds() {
        let start = PomodoroWarmth.components(at: 0), end = PomodoroWarmth.components(at: 1)
        XCTAssertEqual(start.r, 245.0 / 255, accuracy: 0.001)   // Theme.accent #F5B800
        XCTAssertEqual(end.g, 72.0 / 255, accuracy: 0.001)      // 四象限红 #E5483A
    }

    func testParticlePalettes() {
        let warm = ParticlePalette.warm.components(at: 1), w = PomodoroWarmth.components(at: 1)
        XCTAssertEqual(warm.r, w.r, accuracy: 0.0001)
        let today = ParticlePalette.days.components(at: 0), later = ParticlePalette.days.components(at: 1)
        XCTAssertEqual(today.r, 245.0 / 255, accuracy: 0.001)   // Theme.accent #F5B800
        XCTAssertEqual(later.b, 224.0 / 255, accuracy: 0.001)   // 四象限蓝 #4BA9E0
        XCTAssertEqual(ParticlePalette.days.components(at: -1).r, today.r, accuracy: 0.0001)
    }

    // MARK: 改期 / 象限粒子面板（Mac 卡片快捷操作和 iPhone 共用）

    func testQuadrantPadLayoutMatchesQuadrantPage() {
        let size = CGSize(width: 206, height: 166)
        // 上排重要、下排不重要；左列紧急、右列不紧急。
        XCTAssertEqual(QuadrantPadLayout.quadrant(at: CGPoint(x: 10, y: 10), in: size), .importantUrgent)
        XCTAssertEqual(QuadrantPadLayout.quadrant(at: CGPoint(x: 200, y: 10), in: size), .importantNotUrgent)
        XCTAssertEqual(QuadrantPadLayout.quadrant(at: CGPoint(x: 10, y: 160), in: size), .notImportantUrgent)
        XCTAssertEqual(QuadrantPadLayout.quadrant(at: CGPoint(x: 200, y: 160), in: size), .neither)
        for quadrant in Quadrant.allCases {
            let rect = QuadrantPadLayout.rect(of: quadrant, in: size)
            XCTAssertEqual(rect.width, 100, accuracy: 0.001)
            XCTAssertEqual(rect.height, 80, accuracy: 0.001)
            // 色块中心点回到同一个象限。
            XCTAssertEqual(QuadrantPadLayout.quadrant(at: CGPoint(x: rect.midX, y: rect.midY), in: size), quadrant)
        }
        XCTAssertEqual(QuadrantPadLayout.rect(of: .neither, in: size).minX, 106, accuracy: 0.001)
        XCTAssertEqual(Set(QuadrantPadLayout.order), Set(Quadrant.allCases))
    }

    func testQuickRescheduleChoices() {
        let friday = LocalDate(year: 2026, month: 11, day: 27)!
        let monday = LocalDate(year: 2026, month: 11, day: 30)!
        let choices = QuickRescheduleChoice.make(today: friday, nextMonday: monday, current: friday)
        XCTAssertEqual(choices.map(\.title), ["今天", "明天", "下周一"])
        XCTAssertEqual(choices.map(\.isCurrent), [true, false, false])
        XCTAssertEqual(QuickRescheduleChoice.defaultIndex(choices), 1)
        XCTAssertEqual(choices[2].day.shortTitle, "11月30日 周一")
        // 周日：明天就是下周一，只留一个。
        let sunday = LocalDate(year: 2026, month: 11, day: 29)!
        XCTAssertEqual(QuickRescheduleChoice.make(today: sunday, nextMonday: monday, current: nil).map(\.title), ["今天", "明天"])
        XCTAssertEqual(QuickRescheduleChoice.defaultIndex([]), 0)
    }

    // MARK: 分类粒子胶囊

    func testChipFlowRows() {
        // 可用 100：40 + 6 + 40 = 86 放得下，再加 30 就超了，换行。
        XCTAssertEqual(ChipFlowLayout.rows(widths: [40, 40, 30, 20], available: 100, spacing: 6), [[0, 1], [2, 3]])
        // 太长的胶囊独占一行。
        XCTAssertEqual(ChipFlowLayout.rows(widths: [30, 150, 30], available: 100, spacing: 6), [[0], [1], [2]])
        XCTAssertEqual(ChipFlowLayout.rows(widths: [], available: 100, spacing: 6), [])
        // 不限宽度时一行放完。
        XCTAssertEqual(ChipFlowLayout.rows(widths: [40, 40, 40], available: .infinity, spacing: 6), [[0, 1, 2]])
    }

    func testListCloudVisibility() {
        let ids = (1...15).map(String.init)
        // 不多时全部显示。
        XCTAssertEqual(ListCloudVisibility.visible(ids: Array(ids.prefix(5)), current: "1", selection: "1",
                                                   limit: 11, expanded: false).hidden, 0)
        // 超过上限：先显示前 11 个，当前分类、正在选的分类一定在里面，顺序不变。
        let folded = ListCloudVisibility.visible(ids: ids, current: "14", selection: "15", limit: 11, expanded: false)
        XCTAssertEqual(folded.shown, Array(ids.prefix(11)) + ["14", "15"])
        XCTAssertEqual(folded.hidden, 2)
        // 展开后全部显示。
        let open = ListCloudVisibility.visible(ids: ids, current: "14", selection: "15", limit: 11, expanded: true)
        XCTAssertEqual(open.shown, ids)
        XCTAssertEqual(open.hidden, 0)
    }

    // MARK: 任务右键面板分段

    func testContextMenuTabs() {
        XCTAssertEqual(ContextMenuTab.available(pending: true).map(\.title), ["改期", "象限", "分类"])
        XCTAssertEqual(ContextMenuTab.available(pending: false), [.quadrant, .list])
        XCTAssertEqual(ContextMenuTab.resolve("list", available: ContextMenuTab.available(pending: true)), .list)
        // 上次停在改期，这次是已完成的任务：回到第一个可用的区。
        XCTAssertEqual(ContextMenuTab.resolve("reschedule", available: ContextMenuTab.available(pending: false)), .quadrant)
        XCTAssertEqual(ContextMenuTab.resolve("weird", available: ContextMenuTab.available(pending: true)), .reschedule)
    }

    // MARK: 批量面板

    func testBatchShared() {
        XCTAssertEqual(BatchCount.shared([Quadrant.neither, .neither]), .neither)
        XCTAssertNil(BatchCount.shared([Quadrant.neither, .importantUrgent]))
        XCTAssertNil(BatchCount.shared([String]()))
        XCTAssertEqual(BatchCount.shared(["3"]), "3")
        // 日期：有的没日期、有的有日期，算「不一样」。
        let day = LocalDate(iso: "2026-11-30")!
        XCTAssertNil(BatchCount.shared([day, nil]) ?? nil)
        XCTAssertEqual(BatchCount.shared([day, day]) ?? nil, day)
    }

    func testBatchPrefix() {
        XCTAssertEqual(BatchCount.prefix(3), "3 项")
        XCTAssertEqual(BatchCount.prefix(nil), "")
    }

    func testListVisibilityWithoutCurrent() {
        let ids = (1...15).map(String.init)
        let folded = ListCloudVisibility.visible(ids: ids, current: nil, selection: "15", limit: 11, expanded: false)
        XCTAssertEqual(folded.shown, Array(ids.prefix(11)) + ["15"])
        XCTAssertEqual(folded.hidden, 3)
    }

    // MARK: 毛玻璃（G0）

    func testFrostedSwitchesDefaultsAndPersistence() {
        let defaults = makeDefaults()
        let first = makeSettings(defaults)
        XCTAssertTrue(first.frostedCards)
        XCTAssertTrue(first.frostedQuadrants)
        first.frostedCards = false
        let second = makeSettings(defaults)
        XCTAssertFalse(second.frostedCards)
        // 以前卡片和四象限共用一个开关：没单独设过四象限时沿用它。
        XCTAssertFalse(second.frostedQuadrants)
        second.frostedQuadrants = true
        XCTAssertTrue(makeSettings(defaults).frostedQuadrants)
        XCTAssertFalse(makeSettings(defaults).frostedCards)
    }

    func testFrostedRendering() {
        XCTAssertEqual(FrostedSurfaceRules.rendering(enabled: true, reduceTransparency: false), .glass)
        XCTAssertEqual(FrostedSurfaceRules.rendering(enabled: true, reduceTransparency: true), .solid)
        XCTAssertEqual(FrostedSurfaceRules.rendering(enabled: false, reduceTransparency: false), .off)
        XCTAssertEqual(FrostedSurfaceRules.rendering(enabled: false, reduceTransparency: true), .off)
        // 选中比悬停浓。
        XCTAssertGreaterThan(FrostedIntensity.selected.blobOpacity, FrostedIntensity.hover.blobOpacity)
        XCTAssertGreaterThan(FrostedIntensity.selected.solidOpacity, FrostedIntensity.hover.solidOpacity)
    }

    func testFrostedBlobs() {
        // 不漂动时停在基准位置。
        for index in FrostedSurfaceRules.blobAnchors.indices {
            XCTAssertEqual(FrostedSurfaceRules.blobCenter(index: index, time: nil), FrostedSurfaceRules.blobAnchors[index])
        }
        // 漂动时不离开基准位置太远，也不漂出 0…1。
        for t in stride(from: 0.0, through: 60, by: 0.37) {
            for index in FrostedSurfaceRules.blobAnchors.indices {
                let p = FrostedSurfaceRules.blobCenter(index: index, time: t)
                let a = FrostedSurfaceRules.blobAnchors[index]
                XCTAssertLessThanOrEqual(abs(p.x - a.x), 0.1001)
                XCTAssertLessThanOrEqual(abs(p.y - a.y), 0.1001)
                XCTAssertTrue((0...1).contains(p.x) && (0...1).contains(p.y))
            }
        }
        // 序号超出范围时循环取，不崩。
        XCTAssertEqual(FrostedSurfaceRules.blobCenter(index: 4, time: nil), FrostedSurfaceRules.blobAnchors[1])
        XCTAssertEqual(FrostedSurfaceRules.blobCenter(index: -1, time: nil), FrostedSurfaceRules.blobAnchors[2])
    }

    func testFrostedHighlightPoint() {
        let size = CGSize(width: 200, height: 100)
        XCTAssertEqual(FrostedSurfaceRules.highlightPoint(location: CGPoint(x: 50, y: 25), size: size), UnitPoint(x: 0.25, y: 0.25))
        // 贴着边缘移出时夹在 0…1。
        XCTAssertEqual(FrostedSurfaceRules.highlightPoint(location: CGPoint(x: -20, y: 130), size: size), UnitPoint(x: 0, y: 1))
        XCTAssertEqual(FrostedSurfaceRules.highlightPoint(location: .zero, size: .zero), UnitPoint(x: 0.5, y: 0.5))
    }

    // MARK: 单选卡片弹一下（G1）

    func testCardPlateScale() {
        XCTAssertEqual(CardPlateScale.value(lifted: false, raised: false, popping: false), 1)
        XCTAssertEqual(CardPlateScale.value(lifted: true, raised: false, popping: false), 1.02)
        XCTAssertEqual(CardPlateScale.value(lifted: false, raised: true, popping: false), 1.01)
        // 选中又悬停：取大的。
        XCTAssertEqual(CardPlateScale.value(lifted: true, raised: true, popping: false), 1.02)
        // 弹一下在当前大小上再放大：点击时鼠标就在卡片上（已经抬到 1.02），照样弹出 6%。
        XCTAssertEqual(CardPlateScale.value(lifted: true, raised: true, popping: true, popExtra: 0.06), 1.08, accuracy: 0.0001)
        XCTAssertEqual(CardPlateScale.value(lifted: false, raised: true, popping: true, popExtra: 0.03), 1.04, accuracy: 0.0001)
    }

    func testCardSelectionPulse() {
        XCTAssertTrue(CardSelectionPulse.shouldPop(becameSelected: true, sinceLast: nil, springActive: true))
        XCTAssertTrue(CardSelectionPulse.shouldPop(becameSelected: true, sinceLast: 0.8, springActive: true))
        // 方向键快速往下翻：不弹。
        XCTAssertFalse(CardSelectionPulse.shouldPop(becameSelected: true, sinceLast: 0.05, springActive: true))
        XCTAssertTrue(CardSelectionPulse.shouldPop(becameSelected: true, sinceLast: 0.15, springActive: true))
        // 「卡片弹簧手感」关掉或不是「完整」档：不弹。
        XCTAssertFalse(CardSelectionPulse.shouldPop(becameSelected: true, sinceLast: nil, springActive: false))
        XCTAssertFalse(CardSelectionPulse.shouldPop(becameSelected: false, sinceLast: nil, springActive: true))
    }

    // MARK: 四象限毛玻璃和单击（G2）

    func testQuadrantGlassIntensity() {
        XCTAssertNil(QuadrantCellEffects.glassIntensity(hovering: false, highlighted: false, targeted: false))
        XCTAssertEqual(QuadrantCellEffects.glassIntensity(hovering: true, highlighted: false, targeted: false), .hover)
        XCTAssertEqual(QuadrantCellEffects.glassIntensity(hovering: true, highlighted: true, targeted: false), .selected)
        XCTAssertEqual(QuadrantCellEffects.glassIntensity(hovering: false, highlighted: false, targeted: true), .selected)
    }

    func testQuadrantBackdropScale() {
        XCTAssertEqual(QuadrantCellEffects.backdropScale(dropBump: false, pressed: false), 1)
        XCTAssertEqual(QuadrantCellEffects.backdropScale(dropBump: false, pressed: true), 0.97, accuracy: 0.0001)
        XCTAssertEqual(QuadrantCellEffects.backdropScale(dropBump: false, pressed: true, depth: 0.045), 0.955, accuracy: 0.0001)
        XCTAssertEqual(QuadrantCellEffects.backdropScale(dropBump: true, pressed: false), 1.015)
        XCTAssertEqual(QuadrantCellEffects.backdropScale(dropBump: true, pressed: true), 1.015)
    }

    func testQuadrantRippleRadius() {
        let size = CGSize(width: 300, height: 200)
        // 从角上点：扩散到对角。
        XCTAssertEqual(QuadrantCellEffects.rippleRadius(origin: .zero, size: size), (300.0 * 300 + 200 * 200).squareRoot(), accuracy: 0.001)
        // 从正中点：到任一角。
        XCTAssertEqual(QuadrantCellEffects.rippleRadius(origin: CGPoint(x: 150, y: 100), size: size), (150.0 * 150 + 100 * 100).squareRoot(), accuracy: 0.001)
    }

    func testQuadrantTapFeedback() {
        XCTAssertEqual(QuadrantTapFeedback.mode(level: .full, springActive: true, enabled: true), .ripple)
        XCTAssertEqual(QuadrantTapFeedback.mode(level: .full, springActive: false, enabled: true), .flash)
        XCTAssertEqual(QuadrantTapFeedback.mode(level: .reduced, springActive: false, enabled: true), .flash)
        XCTAssertEqual(QuadrantTapFeedback.mode(level: .off, springActive: false, enabled: true), .none)
        // 「选中时的毛玻璃效果」关掉：完全恢复原样。
        XCTAssertEqual(QuadrantTapFeedback.mode(level: .full, springActive: true, enabled: false), .none)
    }

    func testQuadrantBlankPress() {
        let cards = [CGRect(x: 10, y: 40, width: 280, height: 50), CGRect(x: 10, y: 97, width: 280, height: 50)]
        let visible = CGRect(x: 0, y: 36, width: 300, height: 200)
        XCTAssertFalse(QuadrantCellEffects.isBlank(CGPoint(x: 100, y: 60), cards: cards, visible: visible))
        // 两张卡片中间的缝、卡片下面的空白、标题那一带：都算空白。
        XCTAssertTrue(QuadrantCellEffects.isBlank(CGPoint(x: 100, y: 93), cards: cards, visible: visible))
        XCTAssertTrue(QuadrantCellEffects.isBlank(CGPoint(x: 100, y: 200), cards: cards, visible: visible))
        // 滚到顶上被遮住一半的卡片：露在标题那一带的部分看不见，算空白。
        let clipped = [CGRect(x: 10, y: 10, width: 280, height: 50)]
        XCTAssertTrue(QuadrantCellEffects.isBlank(CGPoint(x: 100, y: 20), cards: clipped, visible: visible))
        XCTAssertFalse(QuadrantCellEffects.isBlank(CGPoint(x: 100, y: 50), cards: clipped, visible: visible))
        XCTAssertTrue(QuadrantCellEffects.isBlank(CGPoint(x: 100, y: 50), cards: [], visible: nil))
    }

    // MARK: 毛玻璃与弹簧的参数

    func testGlassSpringDefaults() {
        let settings = makeSettings()
        XCTAssertFalse(settings.cardTilt)
        XCTAssertEqual(settings.springResponse, 0.35)
        XCTAssertEqual(settings.springDamping, 0.55)
        XCTAssertEqual(settings.popAmount, .medium)
        XCTAssertEqual(settings.glassStrength, .standard)
        XCTAssertEqual(settings.glassSpring, .spring(response: 0.35, damping: 0.55))
        XCTAssertEqual(GlassSpringPreset.matching(response: 0.35, damping: 0.55), .lively)
    }

    func testGlassSpringPersistenceAndReset() {
        let defaults = makeDefaults()
        let first = makeSettings(defaults)
        first.cardTilt = true
        first.springResponse = 0.8
        first.springDamping = 0.3
        first.popAmount = .large
        first.glassStrength = .strong
        first.frostedQuadrants = false
        let second = makeSettings(defaults)
        XCTAssertTrue(second.cardTilt)
        XCTAssertEqual(second.springResponse, 0.8)
        XCTAssertEqual(second.springDamping, 0.3)
        XCTAssertEqual(second.popAmount, .large)
        XCTAssertEqual(second.glassStrength, .strong)
        XCTAssertNil(GlassSpringPreset.matching(response: 0.8, damping: 0.3))
        second.resetGlassSpring()
        let third = makeSettings(defaults)
        XCTAssertFalse(third.cardTilt)
        XCTAssertTrue(third.frostedQuadrants)
        XCTAssertEqual(third.springResponse, 0.35)
        XCTAssertEqual(third.popAmount, .medium)
        XCTAssertEqual(third.glassStrength, .standard)
    }

    func testGlassSpringClampsStoredValues() {
        let defaults = makeDefaults()
        defaults.set(5.0, forKey: MotionDefaultsKey.springResponse)
        defaults.set(0.01, forKey: MotionDefaultsKey.springDamping)
        let settings = makeSettings(defaults)
        XCTAssertEqual(settings.springResponse, GlassSpringRange.response.upperBound)
        XCTAssertEqual(settings.springDamping, GlassSpringRange.damping.lowerBound)
    }

    func testGlassSpringPresets() {
        let settings = makeSettings()
        for preset in GlassSpringPreset.allCases {
            settings.applyPreset(preset)
            XCTAssertEqual(GlassSpringPreset.matching(response: settings.springResponse, damping: settings.springDamping), preset)
            XCTAssertTrue(GlassSpringRange.response.contains(preset.response))
            XCTAssertTrue(GlassSpringRange.damping.contains(preset.damping))
        }
        XCTAssertEqual(GlassSpringPreset.allCases.map(\.title), ["灵动", "柔和", "Q弹"])
    }

    func testPopAmountsAndGlassStrength() {
        XCTAssertEqual(GlassPopAmount.allCases.map(\.cardExtra), [0.03, 0.06, 0.09])
        XCTAssertEqual(GlassPopAmount.medium.quadrantDepth, 0.03)
        XCTAssertLessThan(GlassStrength.light.multiplier, GlassStrength.standard.multiplier)
        XCTAssertLessThan(GlassStrength.standard.multiplier, GlassStrength.strong.multiplier)
    }

    func testCardTiltAngles() {
        XCTAssertEqual(CardTilt.angles(nil), .zero)
        XCTAssertEqual(CardTilt.angles(UnitPoint(x: 0.5, y: 0.5)), .zero)
        // 鼠标在左上角：上沿往后倒（绕横轴正），左边往前（绕竖轴负），各 4°。
        XCTAssertEqual(CardTilt.angles(UnitPoint(x: 0, y: 0)), CardTiltAngles(x: 4, y: -4))
        XCTAssertEqual(CardTilt.angles(UnitPoint(x: 1, y: 1)), CardTiltAngles(x: -4, y: 4))
        // 超出卡片时不超过 4°。
        XCTAssertEqual(CardTilt.angles(UnitPoint(x: 3, y: -2)), CardTiltAngles(x: 4, y: 4))
    }

    func testTiltOnlyInFull() {
        let settings = makeSettings()
        settings.cardTilt = true
        XCTAssertTrue(settings.cardTiltActive)
        settings.level = .reduced
        XCTAssertFalse(settings.cardTiltActive)
    }
}
