import Foundation

/// 四象限拖放：拖动载荷的编码与解析（纯逻辑，便于测试）。
enum IOSQuadrantDrop {
    static let prefix = "biandan-occ:"

    static func payload(for item: OccurrenceItem) -> String { prefix + item.id }

    /// 返回应移动的 occurrenceID；外来文本、未知 id、已在目标象限时返回 nil。
    static func resolve(payload: String, target: Quadrant, snapshot: DataSnapshot) -> String? {
        guard payload.hasPrefix(prefix) else { return nil }
        let id = String(payload.dropFirst(prefix.count))
        guard let item = snapshot.item(occurrenceID: id), item.task.quadrant != target else { return nil }
        return id
    }
}
