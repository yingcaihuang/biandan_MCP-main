import CFNetwork
import Foundation
import Security
#if os(macOS)
import SystemConfiguration
#endif

/// 网络诊断：本机网卡、默认路由、DNS 服务器、系统代理、域名解析、出口 IP，以及每个请求的分段耗时和连接信息。
/// IP 都附上离线归属地（IPRegion）。不含令牌和业务内容。
enum NetworkDiagnostics {
    // MARK: - 时间

    static func ms(_ seconds: TimeInterval) -> String {
        let value = max(seconds, 0) * 1000
        return value < 10 ? String(format: "%.1f ms", value) : String(format: "%.0f ms", value)
    }

    static func span(_ from: Date?, _ to: Date?) -> String? {
        guard let from, let to else { return nil }
        return ms(to.timeIntervalSince(from))
    }

    static func withRegion(_ ip: String) -> String {
        "\(ip)（\(IPRegion.describe(ip))）"
    }

    // MARK: - 本机网络环境

    /// 登录开始时写一次：网卡、路由、DNS 服务器、系统代理、访问这些地址实际走的代理、IP 库状态。
    static func environmentReport(probe urls: [URL]) -> String {
        var lines = ["网络环境："]
        lines += interfaces().map { "  " + $0 }
        lines += routesAndDNS().map { "  " + $0 }
        lines.append("  " + proxies())
        for url in urls {
            lines.append("  访问 \(url.host ?? url.absoluteString) 走：\(proxy(for: url))")
        }
        lines.append("  IP 归属地库：\(IPRegion.status)")
        return lines.joined(separator: "\n")
    }

    /// 已启用的网卡和它们的地址（不含回环和 fe80 链路本地地址）。
    static func interfaces() -> [String] {
        var head: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&head) == 0, let first = head else { return ["网卡：读取失败"] }
        defer { freeifaddrs(first) }
        var order: [String] = []
        var addresses: [String: [String]] = [:]
        var node: UnsafeMutablePointer<ifaddrs>? = first
        while let ifa = node {
            defer { node = ifa.pointee.ifa_next }
            let flags = Int32(bitPattern: ifa.pointee.ifa_flags)
            guard flags & IFF_UP != 0, flags & IFF_RUNNING != 0, flags & IFF_LOOPBACK == 0,
                  let address = ifa.pointee.ifa_addr else { continue }
            let family = Int32(address.pointee.sa_family)
            guard family == AF_INET || family == AF_INET6 else { continue }
            let name = String(cString: ifa.pointee.ifa_name)
            // AirDrop、低延迟 WLAN 这类系统内部网卡不看。
            if ["awdl", "llw", "anpi", "ap"].contains(where: { name.hasPrefix($0) }) { continue }
            guard let host = numericHost(address, length: socklen_t(address.pointee.sa_len)),
                  !host.lowercased().hasPrefix("fe80") else { continue }
            if addresses[name] == nil { order.append(name) }
            addresses[name, default: []].append(host)
        }
        if order.isEmpty { return ["网卡：没有已连接的网卡"] }
        return order.map { name in
            "网卡 \(name)\(interfaceKind(name))：" + (addresses[name] ?? []).map(withRegion).joined(separator: "，")
        }
    }

    static func interfaceKind(_ name: String) -> String {
        if ["utun", "ipsec", "ppp", "tun", "tap", "gif", "stf"].contains(where: { name.hasPrefix($0) }) { return "（VPN / 隧道）" }
        if name.hasPrefix("en") { return "（Wi‑Fi 或有线）" }
        if name.hasPrefix("bridge") { return "（网桥）" }
        if name.hasPrefix("pdp_ip") { return "（蜂窝）" }
        return ""
    }

    /// 默认路由和 DNS 服务器（只有 macOS 能读系统网络状态）。
    static func routesAndDNS() -> [String] {
        #if os(macOS)
        guard let store = SCDynamicStoreCreate(nil, "Biandan" as CFString, nil, nil) else { return ["系统网络状态：读取失败"] }
        func value(_ key: String) -> [String: Any]? {
            SCDynamicStoreCopyValue(store, key as CFString) as? [String: Any]
        }
        var lines: [String] = []
        for (key, label) in [("State:/Network/Global/IPv4", "IPv4"), ("State:/Network/Global/IPv6", "IPv6")] {
            if let route = value(key) {
                let interface = route["PrimaryInterface"] as? String ?? "-"
                let router = (route["Router"] as? String).map(withRegion) ?? "-"
                lines.append("默认路由 \(label)：网卡 \(interface)，网关 \(router)")
            } else {
                lines.append("默认路由 \(label)：没有")
            }
        }
        if let dns = value("State:/Network/Global/DNS") {
            let servers = (dns["ServerAddresses"] as? [String] ?? []).map(withRegion)
            lines.append("DNS 服务器：" + (servers.isEmpty ? "没有" : servers.joined(separator: "，")))
            if let domains = dns["SearchDomains"] as? [String], !domains.isEmpty {
                lines.append("DNS 搜索域：" + domains.joined(separator: "，"))
            }
        } else {
            lines.append("DNS 服务器：读取失败")
        }
        return lines
        #else
        return []
        #endif
    }

    /// 系统里设置的代理。
    static func proxies() -> String {
        guard let settings = CFNetworkCopySystemProxySettings()?.takeRetainedValue() as? [String: Any] else {
            return "系统代理：读取失败"
        }
        func enabled(_ key: String) -> Bool { (settings[key] as? NSNumber)?.boolValue == true }
        var items: [String] = []
        for (label, enable, host, port) in [("HTTP", "HTTPEnable", "HTTPProxy", "HTTPPort"),
                                            ("HTTPS", "HTTPSEnable", "HTTPSProxy", "HTTPSPort"),
                                            ("SOCKS", "SOCKSEnable", "SOCKSProxy", "SOCKSPort")]
            where enabled(enable) {
            let h = settings[host] as? String ?? "?"
            let p = (settings[port] as? NSNumber)?.intValue ?? 0
            items.append("\(label) \(h):\(p)")
        }
        if enabled("ProxyAutoConfigEnable") {
            let pac = settings["ProxyAutoConfigURLString"] as? String ?? ""
            items.append("PAC " + DiagnosticText.clip(DiagnosticText.redact(pac), 120))
        }
        if enabled("ProxyAutoDiscoveryEnable") { items.append("自动发现代理（WPAD）") }
        if let exceptions = settings["ExceptionsList"] as? [String], !exceptions.isEmpty, !items.isEmpty {
            items.append("例外 \(exceptions.count) 条")
        }
        return "系统代理：" + (items.isEmpty ? "没有" : items.joined(separator: "；"))
    }

    /// 按系统代理设置，访问这个地址实际会走哪里。
    static func proxy(for url: URL) -> String {
        guard let settings = CFNetworkCopySystemProxySettings()?.takeRetainedValue() else { return "读取失败" }
        let list = CFNetworkCopyProxiesForURL(url as CFURL, settings).takeRetainedValue() as? [[String: Any]] ?? []
        let items = list.map { entry -> String in
            let type = entry[kCFProxyTypeKey as String] as? String ?? ""
            if type == kCFProxyTypeNone as String { return "直连" }
            if type == kCFProxyTypeAutoConfigurationURL as String || type == kCFProxyTypeAutoConfigurationJavaScript as String {
                return "PAC 脚本决定"
            }
            let host = entry[kCFProxyHostNameKey as String] as? String ?? "?"
            let port = (entry[kCFProxyPortNumberKey as String] as? NSNumber)?.intValue ?? 0
            let name = type.replacingOccurrences(of: "kCFProxyType", with: "")
            return "\(name) 代理 \(host):\(port)"
        }
        return items.isEmpty ? "直连" : items.joined(separator: " → ")
    }

    // MARK: - 域名解析

    static func resolve(_ host: String) async -> String {
        await Task.detached { resolveSync(host) }.value
    }

    /// 系统解析（getaddrinfo）的耗时和全部地址；可能来自系统缓存，请求里的「DNS」一段才是那次连接的真实解析。
    static func resolveSync(_ host: String) -> String {
        var hints = addrinfo()
        hints.ai_family = AF_UNSPEC
        hints.ai_socktype = SOCK_STREAM
        var result: UnsafeMutablePointer<addrinfo>?
        let started = Date()
        let code = getaddrinfo(host, "443", &hints, &result)
        let took = ms(Date().timeIntervalSince(started))
        guard code == 0, let first = result else {
            let reason = String(cString: gai_strerror(code))
            return "DNS 解析 \(host)：失败（\(code) \(reason)，\(took)）"
        }
        defer { freeaddrinfo(first) }
        var addresses: [String] = []
        var node: UnsafeMutablePointer<addrinfo>? = first
        while let info = node {
            if let address = info.pointee.ai_addr,
               let text = numericHost(address, length: info.pointee.ai_addrlen),
               !addresses.contains(text) {
                addresses.append(text)
            }
            node = info.pointee.ai_next
        }
        var lines = ["DNS 解析 \(host)：\(took)，\(addresses.count) 个地址"]
        lines += addresses.map { "  " + withRegion($0) }
        return lines.joined(separator: "\n")
    }

    static func numericHost(_ address: UnsafePointer<sockaddr>, length: socklen_t) -> String? {
        var buffer = [CChar](repeating: 0, count: Int(NI_MAXHOST))
        guard getnameinfo(address, length, &buffer, socklen_t(buffer.count), nil, 0, NI_NUMERICHOST) == 0 else {
            return nil
        }
        return buffer.withUnsafeBufferPointer { String(cString: $0.baseAddress!) }
    }

    // MARK: - 出口 IP

    private static let probeSession: URLSession = {
        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 5
        config.timeoutIntervalForResource = 8
        config.urlCache = nil
        config.httpCookieStorage = nil
        config.httpShouldSetCookies = false
        return URLSession(configuration: config)
    }()

    /// 公网出口 IPv4 / IPv6 和归属地：请求公网回显服务（只发一个 GET，不带任何账号信息）。
    static func egressReport() async -> String {
        await egressDetails().report
    }

    /// 同 egressReport，另外给出拿到的 IPv4 / IPv6（登录记录用）。
    static func egressDetails() async -> (v4: String?, v6: String?, report: String) {
        async let v4 = egressLookup(label: "IPv4", urls: ["https://4.ipw.cn", "https://api.ipify.org"])
        async let v6 = egressLookup(label: "IPv6", urls: ["https://6.ipw.cn", "https://api6.ipify.org"])
        let (four, six) = await (v4, v6)
        return (four.ip, six.ip, "出口 IP：\n  " + [four.line, six.line].joined(separator: "\n  "))
    }

    static func egress(label: String, urls: [String]) async -> String {
        await egressLookup(label: label, urls: urls).line
    }

    /// 拿到的 IP（没拿到为 nil）和给日志看的一行。
    static func egressLookup(label: String, urls: [String]) async -> (ip: String?, line: String) {
        var failures: [String] = []
        for string in urls {
            guard let url = URL(string: string) else { continue }
            let host = url.host ?? string
            let started = Date()
            do {
                var request = URLRequest(url: url)
                request.setValue("text/plain", forHTTPHeaderField: "Accept")
                let (data, response) = try await probeSession.data(for: request)
                let took = ms(Date().timeIntervalSince(started))
                let text = String(decoding: data.prefix(80), as: UTF8.self).trimmingCharacters(in: .whitespacesAndNewlines)
                guard (response as? HTTPURLResponse)?.statusCode == 200, IPRegion.bytes(text) != nil else {
                    failures.append("\(host) 返回的不是 IP（\(took)）")
                    continue
                }
                return (text, "\(label) \(withRegion(text)) · 来自 \(host) · \(took)")
            } catch {
                let ns = error as NSError
                failures.append("\(host) \(ns.code)（\(ms(Date().timeIntervalSince(started)))）")
            }
        }
        return (nil, "\(label) 没有拿到（" + failures.joined(separator: "；") + "）"
            + (label == "IPv6" ? "，可能本网络没有 IPv6" : ""))
    }

    // MARK: - 单个请求

    /// 一次请求的分段耗时、连接两端和归属地、协议、TLS、流量，以及服务器证书链。每行以两个空格开头。
    static func describe(_ metrics: URLSessionTaskMetrics?, certificates: String?) -> String {
        guard let metrics else { return "  （系统没有给出这次请求的网络细节）" }
        let transactions = metrics.transactionMetrics.filter { $0.resourceFetchType != .localCache }
        var lines: [String] = []
        if transactions.isEmpty { lines.append("  没有建立网络连接") }
        for (index, t) in transactions.enumerated() {
            let prefix = transactions.count > 1 ? "  第 \(index + 1) 次连接 " : "  "
            var phases: [String] = []
            if t.isReusedConnection {
                phases.append("复用已有连接（没有 DNS / TCP / TLS）")
            } else {
                if let d = span(t.domainLookupStartDate, t.domainLookupEndDate) {
                    phases.append("DNS \(d)" + resolverName(t.domainResolutionProtocol))
                }
                if let d = span(t.connectStartDate, t.secureConnectionStartDate ?? t.connectEndDate) {
                    phases.append("TCP 连接 \(d)")
                }
                if let d = span(t.secureConnectionStartDate, t.secureConnectionEndDate) {
                    phases.append("TLS 握手 \(d)")
                }
            }
            if let d = span(t.requestStartDate, t.requestEndDate) { phases.append("发请求 \(d)") }
            if let d = span(t.requestEndDate, t.responseStartDate) { phases.append("等首字节 \(d)") }
            if let d = span(t.responseStartDate, t.responseEndDate) { phases.append("收响应 \(d)") }
            if index == transactions.count - 1 {
                phases.append("合计 \(ms(metrics.taskInterval.duration))")
            }
            lines.append(prefix + "耗时：" + phases.joined(separator: " · "))

            var connection: [String] = []
            if let remote = t.remoteAddress {
                var endpoints = withRegion(remote) + (t.remotePort.map { " 端口 \($0)" } ?? "")
                if let local = t.localAddress {
                    endpoints = "本机 \(local)" + (t.localPort.map { ":\($0)" } ?? "") + " → " + endpoints
                }
                connection.append(endpoints)
            }
            if let name = t.networkProtocolName { connection.append(protocolName(name)) }
            if let version = t.negotiatedTLSProtocolVersion {
                var tls = tlsName(version.rawValue)
                if let suite = t.negotiatedTLSCipherSuite { tls += " " + cipherName(suite.rawValue) }
                connection.append(tls)
            }
            if t.isProxyConnection { connection.append("经代理") }
            if t.isCellular { connection.append("蜂窝网络") }
            if t.isExpensive { connection.append("按流量计费的网络") }
            if t.isConstrained { connection.append("低数据模式") }
            if t.isMultipath { connection.append("多路径 TCP") }
            if !connection.isEmpty { lines.append(prefix + "连接：" + connection.joined(separator: " · ")) }
            lines.append(prefix + "流量：发出 头 \(t.countOfRequestHeaderBytesSent) + 体 \(t.countOfRequestBodyBytesSent) 字节，"
                         + "收到 头 \(t.countOfResponseHeaderBytesReceived) + 体 \(t.countOfResponseBodyBytesReceived) 字节")
        }
        if let certificates { lines.append("  证书：" + certificates) }
        if metrics.redirectCount > 0 { lines.append("  重定向 \(metrics.redirectCount) 次") }
        return lines.joined(separator: "\n")
    }

    static func resolverName(_ value: URLSessionTaskMetrics.DomainResolutionProtocol) -> String {
        switch value {
        case .udp: return "（UDP）"
        case .tcp: return "（TCP）"
        case .tls: return "（DNS over TLS）"
        case .https: return "（DNS over HTTPS）"
        case .unknown: return ""
        @unknown default: return ""
        }
    }

    static func protocolName(_ name: String) -> String {
        switch name.lowercased() {
        case "h2": return "HTTP/2"
        case "h3": return "HTTP/3"
        case "http/1.1": return "HTTP/1.1"
        case "http/1.0": return "HTTP/1.0"
        default: return name
        }
    }

    static func tlsName(_ raw: UInt16) -> String {
        switch raw {
        case 0x0301: return "TLS 1.0"
        case 0x0302: return "TLS 1.1"
        case 0x0303: return "TLS 1.2"
        case 0x0304: return "TLS 1.3"
        default: return String(format: "TLS 0x%04X", raw)
        }
    }

    static func cipherName(_ raw: UInt16) -> String {
        switch raw {
        case 0x1301: return "AES_128_GCM_SHA256"
        case 0x1302: return "AES_256_GCM_SHA384"
        case 0x1303: return "CHACHA20_POLY1305_SHA256"
        case 0xC02B: return "ECDHE_ECDSA_AES_128_GCM_SHA256"
        case 0xC02C: return "ECDHE_ECDSA_AES_256_GCM_SHA384"
        case 0xC02F: return "ECDHE_RSA_AES_128_GCM_SHA256"
        case 0xC030: return "ECDHE_RSA_AES_256_GCM_SHA384"
        case 0xCCA8: return "ECDHE_RSA_CHACHA20_POLY1305"
        case 0xCCA9: return "ECDHE_ECDSA_CHACHA20_POLY1305"
        default: return String(format: "套件 0x%04X", raw)
        }
    }

    /// 服务器证书链：从叶子到根，每张的主题摘要。
    static func describeTrust(_ trust: SecTrust) -> String {
        let chain = (SecTrustCopyCertificateChain(trust) as? [SecCertificate]) ?? []
        guard !chain.isEmpty else { return "（没有证书）" }
        let names = chain.map { (SecCertificateCopySubjectSummary($0) as String?) ?? "?" }
        return names.joined(separator: " ← ") + "（共 \(chain.count) 张）"
    }
}

/// 单个请求的委托：收集 URLSessionTaskMetrics 和服务器证书链；和会话委托一样不跟随重定向。
final class TransferTrace: NSObject, URLSessionTaskDelegate, @unchecked Sendable {
    private let lock = NSLock()
    private var collected: URLSessionTaskMetrics?
    private var chain: String?

    var metrics: URLSessionTaskMetrics? {
        lock.lock(); defer { lock.unlock() }
        return collected
    }

    var certificates: String? {
        lock.lock(); defer { lock.unlock() }
        return chain
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didFinishCollecting metrics: URLSessionTaskMetrics) {
        lock.lock(); collected = metrics; lock.unlock()
    }

    func urlSession(_ session: URLSession, task: URLSessionTask,
                    willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest,
                    completionHandler: @escaping (URLRequest?) -> Void) {
        completionHandler(nil)
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didReceive challenge: URLAuthenticationChallenge,
                    completionHandler: @escaping (URLSession.AuthChallengeDisposition, URLCredential?) -> Void) {
        if challenge.protectionSpace.authenticationMethod == NSURLAuthenticationMethodServerTrust,
           let trust = challenge.protectionSpace.serverTrust {
            let text = NetworkDiagnostics.describeTrust(trust)
            lock.lock(); chain = text; lock.unlock()
        }
        // 证书仍按系统默认规则校验。
        completionHandler(.performDefaultHandling, nil)
    }

    /// 请求结束后取网络细节；指标偶尔比响应晚到一点，最多等 200 ms。
    func report() async -> String {
        for _ in 0..<40 where metrics == nil {
            try? await Task.sleep(nanoseconds: 5_000_000)
        }
        let collected = metrics
        // 登录记录要用：这个域名这次实际连到的服务器 IP。
        if let t = collected?.transactionMetrics.last(where: { $0.remoteAddress != nil }),
           let host = t.request.url?.host, let ip = t.remoteAddress {
            ServerAddressBook.shared.note(host: host, ip: ip)
        }
        return NetworkDiagnostics.describe(collected, certificates: certificates)
    }
}
