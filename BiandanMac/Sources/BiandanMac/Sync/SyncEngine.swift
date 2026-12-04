import Foundation

extension RecordKind {
    var title: String {
        switch self {
        case .task: return "待办定义"
        case .showTask: return "执行实例"
        case .favorites: return "分类"
        case .tomato: return "专注记录"
        }
    }

    /// 拉取顺序：先待办单和任务，再实例和专注记录。
    static let pullOrder: [RecordKind] = [.favorites, .task, .showTask, .tomato]
}

/// 同步，顺序与 Python MCP v0.5.1 和 docs/developers/cloud-access.md「增量读取」一致：
/// - 完整同步：先取增量起点（/getStartCursor），再把四张表完整拉下来，和起点一起在一个事务里写入本地库。
/// - 增量同步：从上次保存的起点读变更（/changes），全部页读完后，把变更和新起点在一个事务里写入。
/// 任何一步失败都不改动本地数据。游标失效、变更解析不了、要核对的记录太多时改做完整同步。
/// v0.5.1：变更流可能暂时是空的，而别的设备刚上传的记录已经能在完整列表里读到。所以手动同步、启动、
/// 登录后首次同步都做完整同步；只有自动同步读变更，距上次完整同步超过 1 小时也做一次完整核对。
actor SyncEngine {
    /// 自动同步距上次完整同步超过这个时间就做一次完整核对。
    static let fullCheckInterval: TimeInterval = 3_600
    /// 云端不支持增量接口（403 / 404 / 405 / 501）后，多久内不再尝试（与 Python 的 900 秒一致）。
    static let unsupportedBackoff: TimeInterval = 900
    /// 一轮增量里最多按 ID 补读多少条详情，超过就改做完整同步。
    static let maxDetailReads = 100

    private let client: SyncAPIClient
    private let store: LocalStore
    private var current: (id: UUID, full: Bool, task: Task<SyncReport, Error>)?
    private var incrementalRetryAt = Date.distantPast

    init(client: SyncAPIClient, store: LocalStore) {
        self.client = client
        self.store = store
    }

    var isSyncing: Bool { current != nil }

    /// `full` 为 true 时做完整同步（手动、启动、登录后）；false 时允许只读变更（自动同步）。
    /// 同时触发多次时合并为一次；但正在跑的是增量、这次要完整同步时，等它结束再做一次完整同步。
    func syncNow(full: Bool = true,
                 progress: @escaping @Sendable (String) -> Void = { _ in }) async throws -> SyncReport {
        var waited: UUID?
        while let running = current, running.id != waited {
            if !full || running.full { return try await running.task.value }
            waited = running.id
            _ = try? await running.task.value
        }
        let id = UUID()
        let task = Task { try await self.pull(full: full, progress: progress) }
        current = (id, full, task)
        defer { if current?.id == id { current = nil } }
        return try await task.value
    }

    func cancel() {
        current?.task.cancel()
    }

    /// 换账号或退出登录时调用：忘掉「云端不支持增量」的记录。
    func resetIncremental() {
        incrementalRetryAt = .distantPast
    }

    /// 这次为什么要做完整同步；返回 nil 表示可以只读变更。
    static func fullSyncReason(requestedFull: Bool, snapshotAt: Date?, now: Date, retryAt: Date) -> String? {
        if requestedFull { return "手动同步、启动或登录后，做完整同步" }
        guard let snapshotAt else { return "本机没有同步起点，做完整同步" }
        if now < retryAt { return "云端暂不支持读取变更，这次做完整同步" }
        let age = now.timeIntervalSince(snapshotAt)
        if age < 0 || age >= fullCheckInterval {
            return String(format: "距上次完整同步 %.1f 小时，这次做完整核对", age / 3600)
        }
        return nil
    }

    private func pull(full requestedFull: Bool,
                      progress: @escaping @Sendable (String) -> Void) async throws -> SyncReport {
        SyncDiagnostics.reset()
        SyncDiagnostics.log("开始同步：\(SyncAPIClient.baseURL)")
        // 同步服务器的域名现在解析到哪些 IP、在哪里（华为切换网关节点时能看出来）。
        if let host = URL(string: SyncAPIClient.baseURL)?.host {
            SyncDiagnostics.log(await NetworkDiagnostics.resolve(host))
        }
        progress("正在检查云端容器…")
        try await client.check()
        let saved = try store.syncCursor()
        if let reason = Self.fullSyncReason(requestedFull: requestedFull, snapshotAt: saved?.snapshotAt,
                                            now: Date(), retryAt: incrementalRetryAt) {
            SyncDiagnostics.log(reason)
        } else if let saved {
            do {
                return try await incremental(from: saved.cursor, progress: progress)
            } catch let error as CloudError where Self.fallsBackToFull(error) {
                noteUnsupported(error)
                SyncDiagnostics.log("增量同步没有完成（\(error.localizedDescription)），改做完整同步")
            }
        }
        return try await full(progress: progress)
    }

    /// 网络不通、被限流、服务繁忙、授权失效时直接报错；其余失败（游标失效、响应异常、接口不支持）改做完整同步。
    static func fallsBackToFull(_ error: CloudError) -> Bool {
        !error.isNetwork && ![401, 429, 503].contains(error.status ?? 0)
    }

    private func noteUnsupported(_ error: CloudError) {
        guard [403, 404, 405, 501].contains(error.status ?? 0) else { return }
        incrementalRetryAt = Date().addingTimeInterval(Self.unsupportedBackoff)
        SyncDiagnostics.log("云端不支持读取变更（HTTP \(error.status ?? 0)），\(Int(Self.unsupportedBackoff / 60)) 分钟内只做完整同步")
    }

    // MARK: - 完整同步

    private func full(progress: @escaping @Sendable (String) -> Void) async throws -> SyncReport {
        var cursor: String?
        if Date() >= incrementalRetryAt {
            progress("正在取同步起点…")
            do {
                cursor = try await client.startCursor()
            } catch let error as CloudError where Self.fallsBackToFull(error) {
                noteUnsupported(error)
                SyncDiagnostics.log("没有取到同步起点（\(error.localizedDescription)），这次只做完整同步")
            }
        }
        var pulled: [RecordKind: [RawRecord]] = [:]
        for kind in RecordKind.pullOrder {
            try Task.checkCancellation()
            progress("正在同步\(kind.title)…")
            let records = try await client.listAll(kind) { count in
                progress("正在同步\(kind.title)… \(count)")
            }
            SyncDiagnostics.log("\(kind.rawValue) 合计 \(records.count) 条")
            pulled[kind] = records
        }
        try Task.checkCancellation()
        progress("正在写入本地数据库…")
        let report = try store.apply(pulled, startCursor: cursor, at: Date())
        SyncDiagnostics.log(cursor == nil ? "完整同步完成，没有同步起点，下次仍完整同步"
                                          : "完整同步完成，已保存同步起点，下次只读取变更")
        return report
    }

    // MARK: - 增量同步

    private func incremental(from start: String,
                             progress: @escaping @Sendable (String) -> Void) async throws -> SyncReport {
        progress("正在读取云端变更…")
        var cursor = start
        var seen: Set<String> = [start]
        var events: [RemovedRecord: SyncAPIClient.ChangeEvent] = [:]
        for page in 1...SyncAPIClient.maxPages {
            try Task.checkCancellation()
            let result = try await client.changes(cursor: cursor)
            for var event in result.changes {
                let key = RemovedRecord(kind: event.kind, cloudID: event.cloudID)
                // 同一条记录本轮出现多次：不信事件里的内容，按 ID 读云端当前状态。
                if events[key] != nil { event.record = nil }
                events[key] = event
            }
            if let next = result.nextCursor {
                guard seen.insert(next).inserted else {
                    throw CloudError("变更的分页游标重复", code: SyncAPIClient.snapshotRequired)
                }
                cursor = next
                progress("正在读取云端变更… \(events.count)")
                continue
            }
            guard let checkpoint = result.newStartCursor else {
                throw CloudError("变更的最后一页没有新的同步起点", code: SyncAPIClient.snapshotRequired)
            }
            if !events.isEmpty && checkpoint == start {
                throw CloudError("有变更但同步起点没有前进", code: SyncAPIClient.snapshotRequired)
            }
            return try await commit(events, checkpoint: checkpoint, pages: page, progress: progress)
        }
        throw CloudError("变更页数过多，已在使用不完整数据前停止", code: SyncAPIClient.snapshotRequired)
    }

    private func commit(_ events: [RemovedRecord: SyncAPIClient.ChangeEvent], checkpoint: String, pages: Int,
                        progress: @escaping @Sendable (String) -> Void) async throws -> SyncReport {
        let plan = Self.plan(events, stored: try store.storedRecords(Array(events.keys)))
        guard plan.details.count <= Self.maxDetailReads else {
            throw CloudError("变更太多（要核对 \(plan.details.count) 条）", code: SyncAPIClient.snapshotRequired)
        }
        var upserted = plan.upserted
        var removed: [RemovedRecord] = []
        for (index, key) in plan.details.enumerated() {
            try Task.checkCancellation()
            progress("正在核对变更… \(index + 1)/\(plan.details.count)")
            do {
                upserted.append(try await client.get(key.kind, key.cloudID))
            } catch let error as CloudError where error.status == 404 {
                // 只在详情返回 404 时删本地记录，迟到的删除通知不会误删还在的记录。
                removed.append(key)
            }
        }
        try Task.checkCancellation()
        progress("正在写入本地数据库…")
        let report = try store.applyIncremental(upserted, removed: removed, startCursor: checkpoint, at: Date())
        SyncDiagnostics.log("增量同步：\(pages) 页变更，涉及 \(events.count) 条记录；直接采用 \(plan.upserted.count) 条，"
                            + "按 ID 核对 \(plan.details.count) 条（其中 \(removed.count) 条已删除），跳过旧版本 \(plan.skipped) 条")
        return report
    }

    struct ChangePlan: Equatable {
        /// 事件自带的记录可以直接写入。
        var upserted: [RawRecord] = []
        /// 要按 ID 读详情核对的记录。
        var details: [RemovedRecord] = []
        /// 比本地版本旧、跳过的事件数。
        var skipped = 0
    }

    /// 与 Python `advance_snapshot` 的判断一致：删除、本地没有、事件里没有完整记录、字段比本地少、
    /// 版本相同但内容不同时按 ID 核对；否则版本不旧于本地就直接采用。
    static func plan(_ events: [RemovedRecord: SyncAPIClient.ChangeEvent],
                     stored: [RemovedRecord: RawRecord]) -> ChangePlan {
        var plan = ChangePlan()
        let ordered = events.sorted { ($0.key.kind.rawValue, $0.key.cloudID) < ($1.key.kind.rawValue, $1.key.cloudID) }
        for (key, event) in ordered {
            guard !event.deleted, let old = stored[key], let oldVersion = old.version,
                  let record = event.record, let newVersion = record.version, let attributes = record.attributes,
                  Set((old.attributes ?? [:]).keys).isSubset(of: attributes.keys),
                  !(oldVersion == newVersion && (old.attributes ?? [:]) != attributes) else {
                plan.details.append(key)
                continue
            }
            if newVersion >= oldVersion {
                plan.upserted.append(record)
            } else {
                plan.skipped += 1
            }
        }
        return plan
    }
}
