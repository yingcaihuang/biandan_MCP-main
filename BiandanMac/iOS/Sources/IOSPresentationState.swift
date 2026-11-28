import Foundation

/// 根视图持有的弹层状态。放在根上，紧凑 / 宽屏换壳（Split View 缩放）时弹层不会被收掉。
/// 设置、智能添加、详情同一时间只开一个。
struct IOSPresentationState: Equatable {
    var detail: OccurrenceItem?
    var opensRepeat = false
    var showSettings = false
    var showAI = false

    var isPresenting: Bool { detail != nil || showSettings || showAI }

    mutating func openDetail(_ item: OccurrenceItem) {
        closeAll()
        detail = item
    }

    /// 打开详情并展开「时间 / 重复」区。
    mutating func openRepeat(_ item: OccurrenceItem) {
        closeAll()
        detail = item
        opensRepeat = true
    }

    mutating func openSettings() {
        closeAll()
        showSettings = true
    }

    mutating func openAI() {
        closeAll()
        showAI = true
    }

    mutating func closeDetail() {
        detail = nil
        opensRepeat = false
    }

    mutating func closeAll() {
        closeDetail()
        showSettings = false
        showAI = false
    }
}
