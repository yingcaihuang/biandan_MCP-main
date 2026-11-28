import SwiftUI
/// 待办所属分类（清单）的标签文案和颜色。
enum IOSCategoryLabel {
    /// 返回 nil 表示不显示（该清单正是当前所选清单，标签多余）。清单不存在时显示灰色「未分类」。
    static func make(_ item: OccurrenceItem, snapshot: DataSnapshot, hideListID: String?) -> (name: String, color: Color)? {
        let id = item.task.id3
        if let hideListID, hideListID == id { return nil }
        guard let list = snapshot.list(id) else { return ("未分类", Theme.subtext) }
        return (list.displayName, list.swatch)
    }
}
/// 圆点 + 分类名的小胶囊。
struct IOSCategoryTag: View {
    let name: String
    let color: Color
    var body: some View {
        HStack(spacing: 4) {
            Circle().fill(color).frame(width: 8, height: 8)
            Text(name).font(.system(size: 11)).foregroundStyle(Theme.subtext).lineLimit(1)
        }
        .padding(.horizontal, 7).padding(.vertical, 2)
        .background(color.opacity(0.12), in: Capsule())
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("分类：\(name)")
    }
}
