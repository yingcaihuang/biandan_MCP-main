import XCTest
@testable import BiandanMac

final class IOSImportTests: XCTestCase {
    private func source(_ kind: ImportSource.Kind = .url, period: ImportSyncPeriod? = nil, enabled: Bool = true,
                        last: Date? = nil, completed: Date? = nil) -> ImportSource {
        ImportSource(id: "s", kind: kind, name: "团队", listID: "2", address: "https://x.test/a.ics", createdAt: Date(),
                     lastSyncAt: last, lastCount: 5, enabled: enabled, period: period, completedAt: completed)
    }

    func testStepSequencePerKind() {
        XCTAssertEqual(IOSImportStep.steps(for: .url), [.urlAddress, .urlPeriod])
        XCTAssertEqual(IOSImportStep.steps(for: .caldav), [.caldavAccount, .caldavCalendars])
        XCTAssertEqual(IOSImportStep.steps(for: .system), [.systemCalendars])
        XCTAssertTrue(IOSImportStep.steps(for: .file).isEmpty)
        XCTAssertEqual(IOSImportStep.urlAddress.next(in: .url), .urlPeriod)
        XCTAssertNil(IOSImportStep.urlPeriod.next(in: .url))
        XCTAssertEqual(IOSImportStep.caldavCalendars.previous(in: .caldav), .caldavAccount)
        XCTAssertNil(IOSImportStep.caldavAccount.previous(in: .caldav))
        XCTAssertTrue(IOSImportStep.urlPeriod.isLast(in: .url))
        XCTAssertFalse(IOSImportStep.urlAddress.isLast(in: .url))
    }

    func testFileHasNoPeriodOthersDo() {
        XCTAssertFalse(IOSImportKind.file.hasPeriod)
        for kind in [IOSImportKind.url, .caldav, .system] { XCTAssertTrue(kind.hasPeriod) }
    }

    func testURLValidity() {
        XCTAssertTrue(IOSImportRules.urlValid("webcal://example.com/a.ics"))
        XCTAssertTrue(IOSImportRules.urlValid("example.com/a.ics"))
        XCTAssertFalse(IOSImportRules.urlValid("   "))
        XCTAssertEqual(IOSImportRules.defaultName(forAddress: "webcal://cal.example.com/a.ics"), "cal.example.com")
        XCTAssertEqual(IOSImportRules.defaultName(forAddress: ""), "订阅日历")
    }

    func testCalDAVConnectNeedsAllFields() {
        XCTAssertTrue(IOSImportRules.canConnectCalDAV(server: "caldav.example.com", username: "me", password: "x"))
        XCTAssertFalse(IOSImportRules.canConnectCalDAV(server: "caldav.example.com", username: " ", password: "x"))
        XCTAssertFalse(IOSImportRules.canConnectCalDAV(server: "caldav.example.com", username: "me", password: ""))
        XCTAssertFalse(IOSImportRules.canConnectCalDAV(server: "", username: "me", password: "x"))
    }

    func testCanAdvance() {
        func can(_ step: IOSImportStep, address: String = "", picked: Int = 0) -> Bool {
            IOSImportRules.canAdvance(step, address: address, server: "", username: "", password: "", pickedCalendars: picked)
        }
        XCTAssertFalse(can(.urlAddress))
        XCTAssertTrue(can(.urlAddress, address: "https://a.test/x.ics"))
        XCTAssertFalse(can(.caldavCalendars))
        XCTAssertTrue(can(.caldavCalendars, picked: 2))
        XCTAssertFalse(can(.systemCalendars))
        XCTAssertTrue(can(.systemCalendars, picked: 1))
        XCTAssertFalse(can(.caldavAccount))
    }

    func testPrimaryTitles() {
        XCTAssertEqual(IOSImportRules.primaryTitle(.caldavAccount, kind: .caldav, picked: 0), "连接")
        XCTAssertEqual(IOSImportRules.primaryTitle(.urlPeriod, kind: .url, picked: 0), "添加订阅")
        XCTAssertEqual(IOSImportRules.primaryTitle(.caldavCalendars, kind: .caldav, picked: 0), "请选择日历")
        XCTAssertEqual(IOSImportRules.primaryTitle(.systemCalendars, kind: .system, picked: 3), "添加（3 个日历）")
    }

    func testSystemKindIsLabelledSystemCalendarOnIOS() {
        XCTAssertEqual(IOSImportKind.label(.system), "系统日历")
        XCTAssertEqual(ImportSource.Kind.system.title, "邮箱账户") // macOS 文案不变
        XCTAssertEqual(IOSImportKind.label(.url), "URL 订阅")
    }

    func testHubDetail() {
        XCTAssertEqual(IOSImportRules.hubDetail(0), "未添加")
        XCTAssertEqual(IOSImportRules.hubDetail(3), "3 个来源")
    }

    func testRowShowsEachSourcesOwnPeriod() {
        let now = Date()
        func info(_ s: ImportSource) -> IOSImportRowInfo {
            .make(s, categoryName: "工作", defaultMinutes: 30, error: nil, now: now) { _ in "时间" }
        }
        XCTAssertEqual(info(source(period: .every(30))).periodText, "每 30 分钟")
        XCTAssertEqual(info(source(period: .every(60))).periodText, "每 1 小时")
        XCTAssertEqual(info(source(period: .manual)).periodText, "仅手动")
        XCTAssertEqual(info(source(period: nil)).periodText, "跟随默认（每 30 分钟）")
        XCTAssertEqual(info(source(period: .once, last: now, completed: now)).periodText, "一次性 · 已完成，不再自动同步")
        XCTAssertEqual(info(source(.file)).periodText, "文件导入 · 不自动同步")
        XCTAssertFalse(info(source(.file)).canSync)
    }

    func testRowTagsAndProblem() {
        let now = Date()
        func info(_ s: ImportSource, error: String? = nil) -> IOSImportRowInfo {
            .make(s, categoryName: nil, defaultMinutes: 30, error: error, now: now) { _ in "稍后" }
        }
        XCTAssertEqual(info(source(period: .once, last: now, completed: now)).tag, .completed)
        XCTAssertEqual(info(source(enabled: false)).tag, .paused)
        var paused = source(enabled: false)
        paused.autoPaused = true
        XCTAssertEqual(info(paused).tag, .autoPaused)
        XCTAssertNil(info(source()).tag)
        XCTAssertEqual(info(source()).categoryName, "已删除")
        XCTAssertEqual(info(source()).syncText, "还没同步")
        XCTAssertEqual(info(source(last: now)).syncText, "稍后 · 5 条")
        XCTAssertEqual(info(source(), error: "超时").problem, "上次同步失败：超时")
        var failing = source()
        failing.failures = 3
        XCTAssertEqual(info(failing, error: "超时").problem, "已连续失败 3 次：超时")
    }

    func testSortedPutsPausedLastThenByName() {
        var a = source(); a.id = "a"; a.name = "乙"
        var b = source(enabled: false); b.id = "b"; b.name = "甲"
        var c = source(); c.id = "c"; c.name = "丙"
        let order = IOSImportRules.sorted([b, a, c]).map(\.id)
        XCTAssertEqual(order.last, "b")
        XCTAssertEqual(Set(order.prefix(2)), ["a", "c"])
    }

    func testForegroundCatchUpUsesEachSourcesPeriod() {
        let now = Date()
        func src(_ id: String, _ period: ImportSyncPeriod?, last: Date?, completed: Date? = nil) -> ImportSource {
            var s = source(period: period, last: last, completed: completed)
            s.id = id
            return s
        }
        let sources = [
            src("slow", .every(60), last: now.addingTimeInterval(-3 * 3600)),   // 离开 3 小时：到期
            src("fresh", .every(60), last: now.addingTimeInterval(-10 * 60)),   // 刚同步过：不到期
            src("manual", .manual, last: now.addingTimeInterval(-9999 * 60)),
            src("once", .once, last: now.addingTimeInterval(-9999 * 60), completed: now.addingTimeInterval(-9999 * 60)),
            src("legacy", nil, last: now.addingTimeInterval(-45 * 60)),          // 旧来源跟随默认 30 分钟
        ]
        let due = ImportSchedule.dueSources(sources, now: now, defaultMinutes: 30, queued: { _ in false }).map(\.id)
        XCTAssertEqual(Set(due), ["slow", "legacy"])
    }

    func testPeriodCaptionsExistForAllChoices() {
        for choice in ImportSyncPeriod.choices { XCTAssertFalse(choice.caption.isEmpty) }
        XCTAssertTrue(ImportSyncPeriod.once.caption.contains("不再自动同步"))
    }
}
