import Foundation

/// 云端或续期服务的错误，对应 Python `CloudError`。
struct CloudError: Error, LocalizedError, Sendable {
    var message: String
    var status: Int?
    var code: String?
    /// 429 / 503 时服务给出的重试秒数。
    var retryAfter: TimeInterval?
    /// 连接失败或超时（没有拿到 HTTP 响应），可稍后重试。
    var isNetwork: Bool
    /// 排查用的细节：响应头、响应体开头或底层网络错误（令牌一类的长串已隐藏）。只进诊断日志，不显示在界面上。
    var detail: String?

    init(_ message: String, status: Int? = nil, code: String? = nil, retryAfter: TimeInterval? = nil,
         network: Bool = false, detail: String? = nil) {
        self.message = message
        self.status = status
        self.code = code
        self.retryAfter = retryAfter
        isNetwork = network
        self.detail = detail
    }

    var errorDescription: String? { message }

    var isReauthorizationRequired: Bool { status == 401 && code == "reauthorization_required" }
}

/// 诊断文字：给同步诊断日志和登录回调页的「详细过程」用。
/// 令牌一类的字段和 40 个字符以上的长串一律隐藏，响应体只取开头。
enum DiagnosticText {
    static let bodyLimit = 800

    /// 没拿到 HTTP 响应时的底层错误（域名、错误码、说明，以及更底层的错误）。
    static func describe(_ error: Error, url: URL) -> String {
        let ns = error as NSError
        var lines = ["\(url.host ?? "")：\(ns.domain) \(ns.code) \(ns.localizedDescription)"]
        if let underlying = ns.userInfo[NSUnderlyingErrorKey] as? NSError {
            lines.append("  底层错误：\(underlying.domain) \(underlying.code) \(underlying.localizedDescription)")
        }
        return lines.joined(separator: "\n")
    }

    /// 响应状态、响应头（去掉 Cookie 和令牌类）和响应体开头。
    static func response(_ http: HTTPURLResponse, _ data: Data) -> String {
        var lines = ["响应 HTTP \(http.statusCode)（\(HTTPURLResponse.localizedString(forStatusCode: http.statusCode))）"]
        let headers = http.allHeaderFields.compactMap { pair -> (String, String)? in
            guard let name = pair.key as? String else { return nil }
            return (name, "\(pair.value)")
        }.sorted { $0.0.lowercased() < $1.0.lowercased() }
        for (name, value) in headers {
            let lower = name.lowercased()
            if lower.contains("cookie") || lower.contains("token") || lower == "authorization" { continue }
            lines.append("  \(name): \(clip(redact(value), 160))")
        }
        lines.append("  响应体（\(data.count) 字节）：\(body(data))")
        return lines.joined(separator: "\n")
    }

    static func body(_ data: Data) -> String {
        if data.isEmpty { return "（空）" }
        let text = String(decoding: data.prefix(4096), as: UTF8.self)
            .replacingOccurrences(of: "\r", with: " ")
            .replacingOccurrences(of: "\n", with: " ")
        return clip(redact(text), bodyLimit)
    }

    static func clip(_ text: String, _ limit: Int) -> String {
        text.count <= limit ? text : String(text.prefix(limit)) + "…（截断）"
    }

    private static let secretField = try! NSRegularExpression(
        pattern: "(\"(?:access_token|refresh_token|id_token|client_secret)\"\\s*:\\s*\")[^\"]*\"",
        options: [.caseInsensitive])
    private static let longToken = try! NSRegularExpression(pattern: "[A-Za-z0-9_\\-+/=]{40,}")

    static func redact(_ text: String) -> String {
        var out = secretField.stringByReplacingMatches(
            in: text, range: NSRange(text.startIndex..., in: text), withTemplate: "$1‹已隐藏›\"")
        out = longToken.stringByReplacingMatches(
            in: out, range: NSRange(out.startIndex..., in: out), withTemplate: "‹已隐藏长串›")
        return out
    }
}

/// 不跟随任何重定向；3xx 按失败处理，与 Python 的 NoRedirect 一致。
private final class NoRedirectDelegate: NSObject, URLSessionTaskDelegate {
    func urlSession(_ session: URLSession, task: URLSessionTask,
                    willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest,
                    completionHandler: @escaping (URLRequest?) -> Void) {
        completionHandler(nil)
    }
}

enum HTTPTransport {
    static let session: URLSession = {
        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 25
        config.timeoutIntervalForResource = 60
        config.urlCache = nil
        config.httpCookieStorage = nil
        config.httpShouldSetCookies = false
        return URLSession(configuration: config, delegate: NoRedirectDelegate(), delegateQueue: nil)
    }()

    /// 发送请求并返回 JSON 对象。空响应体返回空对象。
    /// 响应里出现非空的 `errors` / `error` 时按失败处理。
    static func requestJSON(method: String, url: URL, headers: [String: String] = [:],
                            body: Data? = nil) async throws -> JSONObject {
        try await requestJSONTraced(method: method, url: url, headers: headers, body: body).json
    }

    /// 同 requestJSON，另外返回这次请求的网络细节（DNS / TCP / TLS / 首字节等分段耗时、两端地址和归属地、协议、证书）。
    /// 失败时网络细节放在 CloudError.detail 里。
    static func requestJSONTraced(method: String, url: URL, headers: [String: String] = [:],
                                  body: Data? = nil) async throws -> (json: JSONObject, network: String) {
        var request = URLRequest(url: url)
        request.httpMethod = method
        request.httpBody = body
        request.cachePolicy = .reloadIgnoringLocalAndRemoteCacheData
        for (name, value) in headers {
            request.setValue(value, forHTTPHeaderField: name)
        }
        let data: Data
        let response: URLResponse
        let trace = TransferTrace()
        do {
            (data, response) = try await session.data(for: request, delegate: trace)
        } catch is CancellationError {
            throw CancellationError()
        } catch {
            let network = await trace.report()
            throw CloudError("\(method) 无法连接服务或请求超时", network: true,
                             detail: DiagnosticText.describe(error, url: url) + "\n" + network)
        }
        let network = await trace.report()
        guard let http = response as? HTTPURLResponse else {
            throw CloudError("服务返回了无法识别的响应", detail: "响应类型 \(type(of: response))\n" + network)
        }
        guard (200..<300).contains(http.statusCode) else {
            var code: String?
            if http.statusCode == 401,
               let failure = try? JSONValue.parseObject(data.prefix(4096)),
               failure.string("error") == "reauthorization_required" {
                code = "reauthorization_required"
            }
            let retry = http.value(forHTTPHeaderField: "Retry-After").flatMap { TimeInterval($0) }
            throw CloudError("\(method) 失败，HTTP \(http.statusCode)", status: http.statusCode,
                             code: code, retryAfter: retry, detail: DiagnosticText.response(http, data) + "\n" + network)
        }
        if data.isEmpty { return ([:], network) }
        guard let value = try? JSONValue.parse(data), case .object(let object) = value else {
            throw CloudError("服务返回了无效的 JSON", detail: DiagnosticText.response(http, data) + "\n" + network)
        }
        if object["errors"]?.isTruthy == true || object["error"]?.isTruthy == true {
            throw CloudError("服务返回了错误或意外的响应", detail: DiagnosticText.response(http, data) + "\n" + network)
        }
        return (object, network)
    }

    // MARK: - 编码工具

    /// 与 Python `urllib.parse.urlencode`（quote_plus）一致：只保留 ASCII 字母数字和 `-._~`，空格写成 `+`。
    static func formEncode(_ pairs: [(String, String)]) -> String {
        pairs.map { escape($0.0) + "=" + escape($0.1) }.joined(separator: "&")
    }

    static func escape(_ text: String) -> String {
        var out = ""
        for byte in text.utf8 {
            switch byte {
            case UInt8(ascii: "a")...UInt8(ascii: "z"), UInt8(ascii: "A")...UInt8(ascii: "Z"),
                 UInt8(ascii: "0")...UInt8(ascii: "9"),
                 UInt8(ascii: "-"), UInt8(ascii: "."), UInt8(ascii: "_"), UInt8(ascii: "~"):
                out.append(Character(UnicodeScalar(byte)))
            case UInt8(ascii: " "):
                out.append("+")
            default:
                out += String(format: "%%%02X", byte)
            }
        }
        return out
    }

    /// 与 Python `parse_qs(keep_blank_values=True)` 一致：`+` 视为空格，再做百分号解码。
    static func parseQuery(_ query: String?) -> [String: [String]] {
        var result: [String: [String]] = [:]
        guard let query, !query.isEmpty else { return result }
        for part in query.split(separator: "&", omittingEmptySubsequences: true) {
            let pieces = part.split(separator: "=", maxSplits: 1, omittingEmptySubsequences: false)
            func decode(_ s: Substring) -> String {
                let spaced = s.replacingOccurrences(of: "+", with: " ")
                return spaced.removingPercentEncoding ?? spaced
            }
            let key = decode(pieces[0])
            let value = pieces.count > 1 ? decode(pieces[1]) : ""
            result[key, default: []].append(value)
        }
        return result
    }
}
