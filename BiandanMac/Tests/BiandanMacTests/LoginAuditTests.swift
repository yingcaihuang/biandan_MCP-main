import XCTest
@testable import BiandanMac

final class LoginAuditTests: XCTestCase {
    private func entry(_ seconds: TimeInterval, outcome: LoginOutcome = .success,
                       egress: String? = nil, region: String = "中国 北京市 联通") -> LoginAuditEntry {
        var item = LoginAuditEntry(startedAt: Date(timeIntervalSince1970: seconds), outcome: outcome)
        if let egress { item.egressV4 = AuditAddress(ip: egress, region: region) }
        return item
    }

    // MARK: - 存储

    func testKeepsNewestTwenty() {
        let store = LoginAuditStore(url: nil)
        for index in 0..<25 { store.upsert(entry(TimeInterval(index * 60))) }
        let all = store.load()
        XCTAssertEqual(all.count, LoginAuditStore.limit)
        XCTAssertEqual(all.first?.startedAt, Date(timeIntervalSince1970: 24 * 60), "新的在前")
        XCTAssertEqual(all.last?.startedAt, Date(timeIntervalSince1970: 5 * 60), "最旧的 5 条去掉")
    }

    func testUpsertUpdatesInPlace() {
        let store = LoginAuditStore(url: nil)
        var item = entry(100, outcome: .pending)
        store.upsert(item)
        item.finish(.failed, error: "GET 失败，HTTP 500", step: 4, at: Date(timeIntervalSince1970: 130))
        store.upsert(item)
        let all = store.load()
        XCTAssertEqual(all.count, 1)
        XCTAssertEqual(all[0].outcome, .failed)
        XCTAssertEqual(all[0].failedStep, 4)
        XCTAssertEqual(all[0].duration, 30)
    }

    func testFileRoundTrip() throws {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("login-audit-\(UUID()).json")
        defer { try? FileManager.default.removeItem(at: url) }
        var item = entry(1_000, egress: "210.176.135.118", region: "中国 台湾省")
        item.oauthServer = AuditAddress(ip: "121.36.117.176", region: "中国 北京市 华为")
        LoginAuditStore(url: url).upsert(item)
        let loaded = LoginAuditStore(url: url).load()
        XCTAssertEqual(loaded, [item])
        let permissions = try FileManager.default.attributesOfItem(atPath: url.path)[.posixPermissions] as? NSNumber
        XCTAssertEqual(permissions?.intValue, 0o600, "只有本机用户能读")
    }

    func testRecorderMarksEarlierPendingAsAbandoned() {
        let store = LoginAuditStore(url: nil)
        let first = LoginAuditRecorder(store: store, at: Date(timeIntervalSince1970: 100))
        let second = LoginAuditRecorder(store: store, at: Date(timeIntervalSince1970: 200))
        second.update { $0.finish(.success) }
        let byID = Dictionary(uniqueKeysWithValues: store.load().map { ($0.id, $0) })
        XCTAssertEqual(byID[first.current.id]?.outcome, .abandoned)
        XCTAssertEqual(byID[second.current.id]?.outcome, .success)
    }

    func testServerAddressBook() {
        let book = ServerAddressBook()
        book.note(host: "OAuth-Login.cloud.huawei.com", ip: "121.36.117.176")
        XCTAssertEqual(book.ip(for: "oauth-login.cloud.huawei.com"), "121.36.117.176")
        XCTAssertNil(book.ip(for: nil))
        book.reset()
        XCTAssertNil(book.ip(for: "oauth-login.cloud.huawei.com"))
    }

    // MARK: - 显示

    func testOutcomeOnlyActiveIsPending() {
        let item = entry(100, outcome: .pending)
        XCTAssertEqual(LoginAuditPresentation.outcome(item, active: true), .pending)
        XCTAssertEqual(LoginAuditPresentation.outcome(item, active: false), .abandoned)
        XCTAssertEqual(LoginAuditPresentation.outcome(entry(100), active: false), .success)
    }

    func testLocationChanged() {
        // 新的在前：第 0 条台湾、第 1 条没拿到出口 IP、第 2 条北京、第 3 条北京。
        let entries = [entry(400, egress: "210.176.135.118", region: "中国 台湾省"), entry(300),
                       entry(200, egress: "116.63.209.38"), entry(100, egress: "116.63.209.39")]
        XCTAssertEqual(LoginAuditPresentation.locationChanged(entries), [entries[0].id],
                       "和更早一次有出口 IP 的比；同一地区换 IP 不算")
    }

    func testSummaryAndReport() {
        var failed = entry(100, outcome: .failed)
        failed.failedStep = 4
        failed.error = "GET 失败，HTTP 500"
        XCTAssertEqual(LoginAuditPresentation.summary(failed, outcome: .failed), "第 4 步：GET 失败，HTTP 500")

        var ok = entry(200, egress: "210.176.135.118", region: "中国 台湾省")
        ok.account = "blender"
        XCTAssertEqual(LoginAuditPresentation.summary(ok, outcome: .success),
                       "出口 210.176.135.118 · 中国 台湾省 · 账号 blender")

        let report = LoginAuditPresentation.report([ok, failed], activeID: nil)
        XCTAssertTrue(report.contains("出口 IPv4：210.176.135.118（中国 台湾省）"))
        XCTAssertTrue(report.contains("错误：GET 失败，HTTP 500"))
        XCTAssertFalse(report.contains("Bearer"))
    }

    func testDurationText() {
        XCTAssertEqual(LoginAuditPresentation.duration(21.4), "21 秒")
        XCTAssertEqual(LoginAuditPresentation.duration(125), "2 分 5 秒")
    }

    func testErrorIsTruncated() {
        var item = entry(100, outcome: .pending)
        item.finish(.failed, error: String(repeating: "错", count: 500))
        XCTAssertEqual(item.error?.count, 300)
    }
}
