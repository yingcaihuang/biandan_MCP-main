import XCTest
@testable import BiandanMac

final class CallbackPageTests: XCTestCase {
    /// 静态回调页：完整 HTML、无脚本。
    func testStaticPages() throws {
        for kind in AuthCallbackPage.Kind.allCases {
            let html = AuthCallbackPage.html(kind)
            XCTAssertTrue(html.hasPrefix("<!doctype html>"), "\(kind)")
            XCTAssertTrue(html.contains("class=\"logo\""), "\(kind)")
            XCTAssertFalse(html.lowercased().contains("<script"), "\(kind)")
            XCTAssertFalse(html.contains("\\("), "\(kind) 有未展开的插值")
            try html.write(toFile: "/tmp/biandan-callback-\(kind).html", atomically: true, encoding: .utf8)
        }
    }

    /// 进度页：各阶段渲染、带 nonce 脚本；结束状态不会被迟到的进度覆盖。
    func testProgressPages() throws {
        let progress = LoginProgress()
        var pages: [(String, LoginProgress.Snapshot)] = [("exchanging", progress.snapshot)]
        progress.update(.syncing, detail: "正在同步执行实例… 120")
        pages.append(("syncing", progress.snapshot))
        progress.update(.done, detail: "同步完成",
                        counts: LoginProgress.Counts(lists: 2, tasks: 4, occurrences: 4, focus: 0))
        pages.append(("done", progress.snapshot))
        progress.update(.syncing, detail: "迟到的进度")
        XCTAssertEqual(progress.snapshot.phase, .done)

        let failing = LoginProgress()
        failing.update(.syncing, detail: "正在同步任务…")
        failing.update(.failed, detail: "首次同步没有完成", error: "GET 失败，HTTP 503")
        XCTAssertEqual(failing.snapshot.failedStep, 4)
        pages.append(("failed", failing.snapshot))

        for (name, snapshot) in pages {
            let html = AuthCallbackPage.progressHTML(snapshot, session: "SESSION", nonce: "NONCE")
            XCTAssertTrue(html.contains("<script nonce=\"NONCE\">"), name)
            XCTAssertTrue(html.contains("/biandan/status?s="), name)
            XCTAssertFalse(html.contains("\\("), "\(name) 有未展开的插值")
            try html.write(toFile: "/tmp/biandan-callback-\(name).html", atomically: true, encoding: .utf8)
        }
        XCTAssertTrue(AuthCallbackPage.progressHTML(pages[2].1, session: nil, nonce: nil).contains("共 2 个分类"))
        XCTAssertTrue(AuthCallbackPage.progressHTML(pages[3].1, session: nil, nonce: nil).contains("HTTP 503"))

        let json = try JSONSerialization.jsonObject(with: failing.json()) as? [String: Any]
        XCTAssertEqual(json?["phase"] as? String, "failed")
        XCTAssertEqual(json?["failedStep"] as? Int, 4)

        let early = LoginProgress()
        early.update(.failed, detail: "登录没有完成", error: "x")
        XCTAssertEqual(early.snapshot.failedStep, 3)
    }

    func testErrorTextIsEscaped() {
        let progress = LoginProgress()
        progress.log("<script>alert(1)</script>")
        progress.update(.failed, detail: "x", error: "<b>&</b>")
        let html = AuthCallbackPage.progressHTML(progress.snapshot, session: nil, nonce: nil)
        XCTAssertFalse(html.contains("<b>&</b>"))
        XCTAssertTrue(html.contains("&lt;b&gt;&amp;&lt;/b&gt;"))
        XCTAssertFalse(html.contains("<script>alert"))
        XCTAssertTrue(html.contains("&lt;script&gt;alert(1)"))
    }

    /// 详细过程：阶段变化和请求日志都在，失败时默认展开，带复制按钮；结束后追加的诊断也保留。
    func testDetailLog() throws {
        let progress = LoginProgress()
        progress.log("便单 1.5.0（100）· macOS")
        progress.update(.syncing, detail: "正在同步…")
        progress.update(.syncing, detail: "正在同步分类… 100")
        progress.log("GET /kinds/favorites/record trace=t → 失败（12 ms）：GET 失败，HTTP 500\n响应 HTTP 500\n  响应体（2 字节）：{}")
        progress.update(.failed, detail: "首次同步没有完成", error: "GET 失败，HTTP 500")
        progress.log("迟到的诊断")
        let s = progress.snapshot
        XCTAssertTrue(s.log.contains { $0.contains("【首次同步】正在同步…") })
        XCTAssertFalse(s.log.contains { $0.contains("正在同步分类… 100") }, "同步中的条数变化不记")
        XCTAssertTrue(s.log.contains { $0.contains("响应体（2 字节）") })
        XCTAssertTrue(s.log.contains { $0.contains("【失败】") && $0.contains("第 4 步") })
        XCTAssertTrue(s.log.contains { $0.contains("迟到的诊断") })

        let html = AuthCallbackPage.progressHTML(s, session: "S", nonce: "N")
        XCTAssertTrue(html.contains("id=\"log\" open"))
        XCTAssertTrue(html.contains("id=\"copy\""))
        XCTAssertTrue(html.contains("HTTP 500"))
        XCTAssertFalse(html.contains("\\("), "有未展开的插值")
        try html.write(toFile: "/tmp/biandan-callback-failed-log.html", atomically: true, encoding: .utf8)
        let snapshotPage = AuthCallbackPage.progressHTML(s, session: nil, nonce: nil)
        XCTAssertFalse(snapshotPage.contains("id=\"copy\""))
        XCTAssertTrue(snapshotPage.contains("id=\"logtext\""))

        let json = try JSONSerialization.jsonObject(with: progress.json()) as? [String: Any]
        XCTAssertEqual((json?["log"] as? [String])?.count, s.log.count)

        let done = LoginProgress()
        done.log("x")
        done.update(.done, detail: "同步完成", counts: LoginProgress.Counts())
        XCTAssertFalse(AuthCallbackPage.progressHTML(done.snapshot, session: "S", nonce: "N").contains("id=\"log\" open"))
    }

    func testDetailLogIsCapped() {
        let progress = LoginProgress()
        let total = LoginProgress.maxLogLines + 50
        for i in 0..<total { progress.log("line \(i)") }
        let log = progress.snapshot.log
        XCTAssertEqual(log.count, LoginProgress.maxLogLines + 1)
        XCTAssertTrue(log[0].hasSuffix("line 0"))
        XCTAssertTrue(log.contains { $0.contains("省略了 50 行") })
        XCTAssertTrue(log.last?.hasSuffix("line \(total - 1)") == true)
    }

    func testDiagnosticTextHidesSecrets() {
        let long = String(repeating: "Ab9", count: 20)
        let text = DiagnosticText.redact("{\"access_token\":\"abc\",\"error\":\"server_error\",\"t\":\"\(long)\"}")
        XCTAssertTrue(text.contains("\"access_token\":\"‹已隐藏›\""))
        XCTAssertTrue(text.contains("\"error\":\"server_error\""))
        XCTAssertFalse(text.contains(long))
        let body = DiagnosticText.body(Data(String(repeating: "ab ", count: 1000).utf8))
        XCTAssertTrue(body.hasSuffix("…（截断）"))
        XCTAssertLessThanOrEqual(body.count, DiagnosticText.bodyLimit + 10)
        XCTAssertEqual(DiagnosticText.body(Data()), "（空）")
    }
}
