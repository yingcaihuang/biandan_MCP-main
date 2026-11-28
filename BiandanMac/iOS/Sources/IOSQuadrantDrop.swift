import CoreTransferable
import Foundation
import UniformTypeIdentifiers

/// 拖动载荷：只用通用二进制类型，应用内可放到象限面板，拖到备忘录、信息等其他应用时不会落下文字。
struct IOSQuadrantDragItem: Transferable {
    var text: String
    static var transferRepresentation: some TransferRepresentation {
        DataRepresentation(contentType: .data) { item in
            Data(item.text.utf8)
        } importing: { data in
            IOSQuadrantDragItem(text: String(decoding: data, as: UTF8.self))
        }
    }
}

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
