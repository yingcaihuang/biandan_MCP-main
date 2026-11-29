import XCTest
@testable import BiandanMac

#if DEBUG
@MainActor
final class IOSDeleteConfirmTests: XCTestCase {
    private func model() -> AppModel {
        let model = AppModel()
        model.installDemoData()
        return model
    }

    func testSingleTaskHasNoScopeOptions() {
        XCTAssertTrue(IOSDeleteRules.options(repeating: false, from: nil).isEmpty)
        XCTAssertEqual(IOSDeleteRules.confirmTitle(repeating: false, scope: .series), "删除")
        XCTAssertEqual(IOSDeleteRules.headline(repeating: false), "删除这条日程？")
    }

    func testRepeatingTaskOffersEveryCoreScopeWithDetail() {
        let start = LocalDate(year: 2026, month: 5, day: 20)!
        let options = IOSDeleteRules.options(repeating: true, from: start)
        XCTAssertEqual(options.map(\.scope), DeleteScope.allCases)
        XCTAssertEqual(options.map(\.title), DeleteScope.allCases.map(\.title))
        XCTAssertTrue(options.allSatisfy { !$0.detail.isEmpty })
        XCTAssertTrue(options[1].detail.contains("2026-05-20"))
    }

    func testConfirmTitleFollowsScope() {
        XCTAssertEqual(IOSDeleteRules.confirmTitle(repeating: true, scope: .occurrence), "删除本次")
        XCTAssertEqual(IOSDeleteRules.confirmTitle(repeating: true, scope: .futurePending), "删除本次及之后")
        XCTAssertEqual(IOSDeleteRules.confirmTitle(repeating: true, scope: .series), "删除整个系列")
    }

    func testImpactText() {
        let one = DeletePlan(taskID: "t", title: nil, scope: .occurrence, occurrenceIDs: ["a"], deletesTaskDefinition: false)
        XCTAssertEqual(IOSDeleteRules.impactText(one), "将删除 1 个执行实例，保留任务定义。")
        let all = DeletePlan(taskID: "t", title: nil, scope: .series, occurrenceIDs: ["a", "b"], deletesTaskDefinition: true)
        XCTAssertEqual(IOSDeleteRules.impactText(all), "将删除 2 个执行实例，并删除任务定义。")
    }

    func testDemoItemsAreSingleAndRepeating() {
        let m = model()
        XCTAssertEqual(m.snapshot.item(occurrenceID: "od2")?.task.isRepeating, false)
        XCTAssertEqual(m.snapshot.item(occurrenceID: "od3")?.task.isRepeating, true)
    }

    func testDetentHeightAddsHandleRoom() {
        XCTAssertEqual(IOSDeleteRules.detentHeight(content: 400.2), 429)
    }

    func testPendingDeleteWaitsForDetailToClose() {
        let item = model().items(for: .all)[0]
        var state = IOSPresentationState()
        state.openDetail(item)
        state.requestDelete(item)
        XCTAssertNil(state.detail)
        XCTAssertEqual(state.takePendingDelete()?.id, item.id)
        XCTAssertNil(state.takePendingDelete())
    }
}

final class IOSPadSettingsNavTests: XCTestCase {
    func testGroupsCoverEverySectionOnce() {
        let all = IOSPadSettingsNav.groups.flatMap(\.sections)
        XCTAssertEqual(Set(all), Set(IOSSettingsSection.allCases))
        XCTAssertEqual(all.count, IOSSettingsSection.allCases.count)
    }

    func testDefaultSectionIsFirstRow() {
        XCTAssertEqual(IOSPadSettingsNav.defaultSection, IOSPadSettingsNav.groups[0].sections[0])
        XCTAssertEqual(IOSPadSettingsNav.section(forLaunch: nil), .account)
        XCTAssertEqual(IOSPadSettingsNav.section(forLaunch: "settings"), .account)
    }

    func testLaunchPresetsPickSection() {
        XCTAssertEqual(IOSPadSettingsNav.section(forLaunch: "settings-import"), .importSources)
        XCTAssertEqual(IOSPadSettingsNav.section(forLaunch: "settings-stats-ai"), .stats)
        XCTAssertEqual(IOSPadSettingsNav.section(forLaunch: "settings-ai-decision"), .ai)
        XCTAssertEqual(IOSPadSettingsNav.section(forLaunch: "settings-notifications"), .notifications)
    }

    func testFullScreenOnlyForPadLayouts() {
        XCTAssertFalse(IOSPadSettingsNav.usesFullScreen(.compact))
        XCTAssertTrue(IOSPadSettingsNav.usesFullScreen(.padCollapsed))
        XCTAssertTrue(IOSPadSettingsNav.usesFullScreen(.padPinned))
    }

    func testSectionsHaveTitleAndIcon() {
        for section in IOSSettingsSection.allCases {
            XCTAssertFalse(section.title.isEmpty)
            XCTAssertFalse(section.icon.isEmpty)
        }
    }
}
#endif
