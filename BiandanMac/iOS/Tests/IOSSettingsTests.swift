import XCTest
@testable import BiandanMac

final class IOSSettingsTests: XCTestCase {
    func testCatalogHasOnlyRealRows() {
        let titles = IOSSettingsCatalog.allRows.map(\.title).joined(separator: "|")
        for banned in ["VIP", "会员", "头像框", "小艺", "助手", "MCP", "语言"] {
            XCTAssertFalse(titles.contains(banned), "不应出现「\(banned)」")
        }
        XCTAssertTrue(IOSSettingsCatalog.mcpFootnote.contains("仅 Mac 版"))
    }

    func testEveryRowMapsToACapabilityOnce() {
        let rows = IOSSettingsCatalog.allRows
        XCTAssertEqual(Set(rows.map(\.capability)).count, rows.count)
        XCTAssertEqual(Set(rows.map(\.capability)), Set(IOSSettingsCapability.allCases))
        XCTAssertEqual(IOSSettingsCatalog.groups.map(\.title), ["智能体", "数据与同步", "外观与显示", "动画", "关于"])
    }

    func testDestructiveRows() {
        let destructive = IOSSettingsCatalog.allRows.filter(\.destructive).map(\.capability)
        XCTAssertEqual(Set(destructive), [.clearLocalData, .signOut])
    }
}

extension IOSSettingsTests {
    func testImportRowSitsInDataGroupAfterCloudSync() {
        let data = IOSSettingsCatalog.groups.first { $0.id == "data" }!.rows.map(\.capability)
        XCTAssertEqual(data.first, .cloudSync)
        XCTAssertEqual(data[1], .importSources)
        XCTAssertEqual(IOSSettingsCatalog.allRows.first { $0.capability == .importSources }?.title, "导入日程")
    }
}

extension IOSSettingsTests {
    /// 「动画」分组和 Mac 设置 → 高级 → 动画 是同一份设置，六行按固定顺序排列。
    func testMotionGroup() {
        let motion = IOSSettingsCatalog.groups.first { $0.id == "motion" }!.rows.map(\.capability)
        XCTAssertEqual(motion, [.motionLevel, .motionCardSpring, .motionCelebrate, .motionLiquidRing, .motionPixelCat, .pomodoroStyle])
        XCTAssertTrue(IOSSettingsCatalog.allRows.filter { motion.contains($0.capability) }.allSatisfy { !$0.destructive })
    }
}
