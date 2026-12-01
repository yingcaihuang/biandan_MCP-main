import Foundation

// MARK: - 查询结果缓存
//
// `snapshot.items(query)` 每次都要把全部执行实例扫一遍再排序。重复任务多的账号，实例可能有几千条。
// iOS 每切一次标签，新页面要重新算好几次（列表 / 日历 / 四象限 / 打卡 + 时光轴卡片的完成率和时间条），
// 全在主线程上做，切换就会掉帧。Mac 上每次重绘也会重复算。
//
// 这里按查询条件缓存结果：同一份数据、同一个查询只算一次。数据一变（`snapshot` 被赋值或原地修改）缓存就清空，
// 见 AppModel.swift 里 `snapshot` 的 didSet。查询条件里已经带着搜索词、日期范围，所以搜索、跨天也不会拿到旧结果。

extension AppModel {
    /// 缓存最多放这么多种查询，超过就整个清掉（主要是边打搜索词边出现的新查询）。
    static let queryCacheLimit = 48

    /// `snapshot.items(query)` 的缓存版。
    func cachedItems(_ query: OccurrenceQuery) -> [OccurrenceItem] {
        // 先读一次 snapshot：命中缓存时调用它的视图也照常跟踪数据变化，数据变了会重绘。
        let current = snapshot
        if let hit = queryCache[query] { return hit }
        let result = current.items(query)
        if queryCache.count >= Self.queryCacheLimit { queryCache.removeAll(keepingCapacity: true) }
        queryCache[query] = result
        return result
    }
}
