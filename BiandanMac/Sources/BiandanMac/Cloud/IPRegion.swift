import Foundation

/// 离线 IP 归属地，读 ip2region 的 xdb 文件（https://github.com/lionsoul2014/ip2region，Apache-2.0 / MIT 双许可）。
/// 数据文件 ip2region_v4.xdb、ip2region_v6.xdb 由 Tools/fetch_ip2region.sh 下载到 Vendor/ip2region/，
/// 打包时放进 Contents/Resources/ip2region/。找不到文件时查询结果是「归属地库未打包」，不影响其他功能。
///
/// xdb 结构（与官方 Go 实现 binding/golang/xdb 一致）：256 字节头部 → 256×256×8 字节向量索引
/// （按 IP 前两个字节定位段索引的起止位置）→ 段索引（起始 IP、结束 IP、数据长度 2 字节、数据位置 4 字节）→ 地区字符串。
/// IPv4 段索引里的 IP 是小端存放，IPv6 是大端。
final class IPRegionDB: @unchecked Sendable {
    enum Family: String { case v4 = "IPv4", v6 = "IPv6" }

    static let headerLength = 256
    static let vectorCols = 256
    static let vectorSize = 8
    static let minBytes = headerLength + 256 * vectorCols * vectorSize

    let family: Family
    let createdAt: Date
    private let data: Data
    private let width: Int
    private let segmentSize: Int

    init?(url: URL) {
        guard let data = try? Data(contentsOf: url, options: .alwaysMapped), data.count > Self.minBytes else { return nil }
        let structure = data.u16(0)
        let ipVersion = data.u16(16)
        switch (structure, ipVersion) {
        case (2, _), (3, 4):
            family = .v4; width = 4; segmentSize = 14
        case (3, 6):
            family = .v6; width = 16; segmentSize = 38
        default:
            return nil
        }
        createdAt = Date(timeIntervalSince1970: TimeInterval(data.u32(4)))
        self.data = data
    }

    /// ip 为网络字节序（大端）的 4 或 16 字节；返回原始地区字符串，例如「中国|北京市|北京市|联通|CN」。
    func search(_ ip: [UInt8]) -> String? {
        guard ip.count == width else { return nil }
        let index = Self.headerLength + (Int(ip[0]) * Self.vectorCols + Int(ip[1])) * Self.vectorSize
        guard index + 8 <= data.count else { return nil }
        let start = Int(data.u32(index))
        let end = Int(data.u32(index + 4))
        guard start > 0, end >= start, end + segmentSize <= data.count else { return nil }
        var low = 0
        var high = (end - start) / segmentSize
        while low <= high {
            let middle = (low + high) >> 1
            let p = start + middle * segmentSize
            if compare(ip, at: p) < 0 {
                high = middle - 1
            } else if compare(ip, at: p + width) > 0 {
                low = middle + 1
            } else {
                let length = Int(data.u16(p + 2 * width))
                let pointer = Int(data.u32(p + 2 * width + 2))
                guard length > 0, pointer >= Self.headerLength, pointer + length <= data.count else { return nil }
                let from = data.startIndex + pointer
                return String(decoding: data[from..<(from + length)], as: UTF8.self)
            }
        }
        return nil
    }

    private func compare(_ ip: [UInt8], at offset: Int) -> Int {
        for i in 0..<width {
            let stored = family == .v4 ? data.byte(offset + width - 1 - i) : data.byte(offset + i)
            if ip[i] < stored { return -1 }
            if ip[i] > stored { return 1 }
        }
        return 0
    }
}

private extension Data {
    func byte(_ i: Int) -> UInt8 { self[startIndex + i] }
    func u16(_ i: Int) -> UInt16 { UInt16(byte(i)) | UInt16(byte(i + 1)) << 8 }
    func u32(_ i: Int) -> UInt32 {
        UInt32(byte(i)) | UInt32(byte(i + 1)) << 8 | UInt32(byte(i + 2)) << 16 | UInt32(byte(i + 3)) << 24
    }
}

enum IPRegion {
    static let v4: IPRegionDB? = load("ip2region_v4.xdb")
    static let v6: IPRegionDB? = load("ip2region_v6.xdb")

    /// 依次找：App 包里的 Resources/ip2region，环境变量 BIANDAN_IP2REGION_DIR，调试构建时仓库里的 Vendor/ip2region。
    static var directories: [URL] {
        var dirs: [URL] = []
        if let resources = Bundle.main.resourceURL {
            dirs.append(resources.appendingPathComponent("ip2region"))
        }
        if let env = ProcessInfo.processInfo.environment["BIANDAN_IP2REGION_DIR"], !env.isEmpty {
            dirs.append(URL(fileURLWithPath: env))
        }
        #if DEBUG
        // swift run / swift test：本文件在 BiandanMac/Sources/BiandanMac/Cloud/ 下。
        dirs.append(URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent().deletingLastPathComponent()
            .deletingLastPathComponent().deletingLastPathComponent()
            .appendingPathComponent("Vendor/ip2region"))
        #endif
        return dirs
    }

    private static func load(_ name: String) -> IPRegionDB? {
        for dir in directories {
            let url = dir.appendingPathComponent(name)
            if FileManager.default.fileExists(atPath: url.path), let db = IPRegionDB(url: url) { return db }
        }
        return nil
    }

    /// 库的状态，写进诊断日志开头。
    static var status: String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.dateFormat = "yyyy-MM-dd"
        func text(_ db: IPRegionDB?, _ name: String) -> String {
            db.map { "\(name) 已加载（生成于 \(formatter.string(from: $0.createdAt))）" } ?? "\(name) 未找到"
        }
        return "ip2region " + text(v4, "IPv4") + "，" + text(v6, "IPv6")
    }

    /// 文本 IP → 网络字节序。接受 [::1]、fe80::1%en0 这类写法；IPv4 映射的 IPv6（::ffff:a.b.c.d）按 IPv4 处理。
    static func bytes(_ text: String) -> [UInt8]? {
        var s = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if s.hasPrefix("["), s.hasSuffix("]") { s = String(s.dropFirst().dropLast()) }
        if let percent = s.firstIndex(of: "%") { s = String(s[..<percent]) }
        guard !s.isEmpty else { return nil }
        var v4 = in_addr()
        if inet_pton(AF_INET, s, &v4) == 1 {
            return withUnsafeBytes(of: &v4) { Array($0) }
        }
        var v6 = in6_addr()
        if inet_pton(AF_INET6, s, &v6) == 1 {
            let b = withUnsafeBytes(of: &v6) { Array($0) }
            if b[0..<10].allSatisfy({ $0 == 0 }), b[10] == 0xFF, b[11] == 0xFF { return Array(b[12...]) }
            return b
        }
        return nil
    }

    /// 给人看的归属地，例如「中国 北京市 联通」「局域网」「代理软件的虚拟地址（fake-ip）」。
    static func describe(_ text: String) -> String {
        guard let b = bytes(text) else { return "不是 IP 地址" }
        if let special = special(b) { return special }
        guard let db = b.count == 4 ? v4 : v6 else { return "归属地库未打包" }
        guard let raw = db.search(b), !raw.isEmpty else { return "库里没有这个地址" }
        return format(raw)
    }

    /// 「中国|北京市|北京市|联通|CN」→「中国 北京市 联通」：去掉 0、相邻重复和末尾的两位国家代码。
    static func format(_ raw: String) -> String {
        var parts = raw.split(separator: "|", omittingEmptySubsequences: false).map(String.init)
        if parts.count >= 5, let last = parts.last, last.count == 2,
           last.unicodeScalars.allSatisfy({ $0.isASCII && CharacterSet.uppercaseLetters.contains($0) }) {
            parts.removeLast()
        }
        var out: [String] = []
        for part in parts {
            let p = part.trimmingCharacters(in: .whitespaces)
            if p.isEmpty || p == "0" || out.last == p { continue }
            out.append(p)
        }
        return out.isEmpty ? "未知" : out.joined(separator: " ")
    }

    /// 不在公网上的地址，库里没有意义，直接说明是什么。
    static func special(_ b: [UInt8]) -> String? {
        if b.count == 4 {
            switch (b[0], b[1]) {
            case (0, _): return "无效地址"
            case (10, _), (192, 168): return "局域网"
            case (172, 16...31): return "局域网"
            case (127, _): return "本机"
            case (169, 254): return "链路本地（没拿到 DHCP 地址）"
            case (100, 64...127): return "运营商级 NAT（CGNAT）"
            case (198, 18...19): return "代理软件的虚拟地址（常见于 Clash 等的 fake-ip 模式）"
            default: return nil
            }
        }
        guard b.count == 16 else { return nil }
        if b[0..<15].allSatisfy({ $0 == 0 }) { return b[15] == 1 ? "本机" : "无效地址" }
        if b[0] == 0xFE, b[1] & 0xC0 == 0x80 { return "链路本地" }
        if b[0] & 0xFE == 0xFC { return "局域网（ULA）" }
        return nil
    }
}
