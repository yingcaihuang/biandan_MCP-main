import Foundation

/// 从快速添加的文字里用本机规则识别地点。不联网；查坐标由 `PlaceLocator`（MapKit）另外完成。
/// 先用核心里和 Mac 版「聊天识别」相同的 `SentenceScheduleParser.extractPlace`（「在X开会」「在X举行」「在…路/楼」），
/// 再补一条「去 / 到 / 前往 X + 活动」（「去芙蓉湖爬山」），这是 Mac 规则没有覆盖的常见说法。
enum IOSPlaceRecognizer {
    private static let activities = [
        "爬山", "登山", "徒步", "露营", "野餐", "钓鱼", "骑行", "骑车", "跑步", "散步", "遛弯", "游泳", "健身", "打球",
        "打羽毛球", "打篮球", "踢球", "滑雪", "旅游", "旅行", "玩", "逛街", "逛", "游", "看展", "看电影", "看病", "看望",
        "吃饭", "聚餐", "聚会", "开会", "上课", "培训", "参观", "拜访", "探望", "接人", "接", "送", "取快递", "取", "办事",
        "办", "面试", "见面", "见客户", "见", "出差", "拍照", "采购", "买", "购物", "洗澡", "理发", "剪头发", "做",
    ]
    private static let verbPattern = activities.sorted { $0.count > $1.count }.joined(separator: "|")
    private static let goRegex = try! NSRegularExpression(
        pattern: "(?:去|到|前往|赶往|来到)\\s*([^\\s，,。；;！!？?、]{2,14}?)\\s*(?:" + verbPattern + ")")
    /// 这些不是地点（时间、人称、模糊处所）。
    private static let notPlaces: Set<String> = ["这里", "那里", "哪里", "附近", "外面", "里面", "家里", "现场", "那边", "这边", "一下", "一趟"]

    /// 返回识别出的地点名；没有则 nil。传入已去掉日期、时刻的正文效果更好。
    static func place(in text: String) -> String? {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        if let found = SentenceScheduleParser.extractPlace(trimmed)?.place, valid(found) { return found }
        let range = NSRange(trimmed.startIndex..., in: trimmed)
        if let match = goRegex.firstMatch(in: trimmed, range: range), match.numberOfRanges > 1,
           let r = Range(match.range(at: 1), in: trimmed) {
            let found = String(trimmed[r])
            if valid(found) { return found }
        }
        return nil
    }

    private static func valid(_ place: String) -> Bool {
        let p = place.trimmingCharacters(in: .whitespaces)
        guard p.count >= 2, !notPlaces.contains(p) else { return false }
        // 以日期、时间、数量词开头的不是地点。
        if let first = p.first, "今明后昨下上这那每周星".contains(first), p.count <= 3 { return false }
        return true
    }
}
