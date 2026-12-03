import XCTest
@testable import BiandanMac

final class NetworkDiagnosticsTests: XCTestCase {
    func testParsesAddresses() {
        XCTAssertEqual(IPRegion.bytes("116.63.209.38"), [116, 63, 209, 38])
        XCTAssertEqual(IPRegion.bytes("::ffff:116.63.209.38"), [116, 63, 209, 38])
        XCTAssertEqual(IPRegion.bytes("[::1]")?.count, 16)
        XCTAssertEqual(IPRegion.bytes("fe80::1%en0")?.count, 16)
        XCTAssertNil(IPRegion.bytes("driveapis.cloud.huawei.com.cn"))
        XCTAssertNil(IPRegion.bytes(""))
    }

    func testSpecialAddresses() {
        XCTAssertEqual(IPRegion.describe("192.168.43.5"), "局域网")
        XCTAssertEqual(IPRegion.describe("172.20.1.1"), "局域网")
        XCTAssertEqual(IPRegion.describe("127.0.0.1"), "本机")
        XCTAssertTrue(IPRegion.describe("100.80.1.2").contains("CGNAT"))
        XCTAssertTrue(IPRegion.describe("198.18.0.7").contains("fake-ip"))
        XCTAssertEqual(IPRegion.describe("::1"), "本机")
        XCTAssertEqual(IPRegion.describe("fe80::1"), "链路本地")
        XCTAssertTrue(IPRegion.describe("fd00::1").contains("局域网"))
        XCTAssertEqual(IPRegion.describe("abc"), "不是 IP 地址")
    }

    func testFormatsRegion() {
        XCTAssertEqual(IPRegion.format("中国|北京市|北京市|联通|CN"), "中国 北京市 联通")
        XCTAssertEqual(IPRegion.format("中国|福建省|福州市|电信"), "中国 福建省 福州市 电信")
        XCTAssertEqual(IPRegion.format("澳大利亚|0|0|0"), "澳大利亚")
        XCTAssertEqual(IPRegion.format("0|0|0|0|0"), "未知")
    }

    /// 用真实的库查（swift test 时读 Vendor/ip2region，没下载就跳过）。
    func testLooksUpRealDatabase() throws {
        guard IPRegion.v4 != nil else { throw XCTSkip("没有 ip2region 库，先运行 Tools/fetch_ip2region.sh") }
        XCTAssertTrue(IPRegion.describe("116.63.209.38").contains("北京"), IPRegion.describe("116.63.209.38"))
        XCTAssertTrue(IPRegion.describe("159.138.91.24").contains("香港"), IPRegion.describe("159.138.91.24"))
        XCTAssertTrue(IPRegion.describe("1.0.1.1").contains("福建"), IPRegion.describe("1.0.1.1"))
        XCTAssertTrue(IPRegion.status.contains("IPv4 已加载"))
        guard IPRegion.v6 != nil else { throw XCTSkip("没有 IPv6 库") }
        let v6 = IPRegion.describe("240e:e9::1")
        XCTAssertTrue(v6.contains("中国"), v6)
    }

    func testResolvesLocalhost() {
        let text = NetworkDiagnostics.resolveSync("localhost")
        XCTAssertTrue(text.contains("127.0.0.1") || text.contains("::1"), text)
        XCTAssertTrue(text.contains("本机"), text)
        XCTAssertTrue(NetworkDiagnostics.resolveSync("no-such-host.invalid").contains("失败"))
    }

    func testEnvironmentReport() {
        let text = NetworkDiagnostics.environmentReport(probe: [URL(string: "https://example.com")!])
        XCTAssertTrue(text.hasPrefix("网络环境："))
        XCTAssertTrue(text.contains("系统代理："))
        XCTAssertTrue(text.contains("访问 example.com 走："))
        XCTAssertTrue(text.contains("IP 归属地库："))
    }

    func testDescribeWithoutMetrics() {
        XCTAssertTrue(NetworkDiagnostics.describe(nil, certificates: nil).contains("没有给出"))
        XCTAssertEqual(NetworkDiagnostics.tlsName(0x0304), "TLS 1.3")
        XCTAssertEqual(NetworkDiagnostics.protocolName("h2"), "HTTP/2")
        XCTAssertEqual(NetworkDiagnostics.cipherName(0x1301), "AES_128_GCM_SHA256")
        XCTAssertEqual(NetworkDiagnostics.ms(0.0123), "12 ms")
        XCTAssertEqual(NetworkDiagnostics.ms(0.0012), "1.2 ms")
    }
}
