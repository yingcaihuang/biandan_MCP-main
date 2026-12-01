import SwiftUI

// MARK: - 像素图（P3 番茄钟小猫用）
//
// 每个字符代表一种颜色，"." 为透明。改造型直接改字符串。
// 颜色定义在 Theme.Pixel（Theme.swift），见 DESIGN.md「颜色」。

enum PixelMath {
    /// 小数部分（0…1）。
    static func frac(_ x: Double) -> Double { x - floor(x) }
}

struct PixelSprite: Equatable {
    var rows: [[Character]]

    init(_ lines: [String], width: Int? = nil) {
        let w = width ?? (lines.map { $0.count }.max() ?? 0)
        rows = lines.map { line in
            var row = Array(line)
            if row.count < w { row.append(contentsOf: Array(repeating: Character("."), count: w - row.count)) }
            return row
        }
    }

    var width: Int { rows.first?.count ?? 0 }
    var height: Int { rows.count }

    func contains(_ x: Int, _ y: Int) -> Bool {
        y >= 0 && y < height && x >= 0 && x < rows[y].count
    }

    /// 覆盖指定格子（换眼睛、张嘴等）。
    func setting(_ cells: [(Int, Int, Character)]) -> PixelSprite {
        var copy = self
        for (x, y, c) in cells where contains(x, y) { copy.rows[y][x] = c }
        return copy
    }

    /// 填充一组格子，并给周围的透明格子自动描边（画尾巴用）。
    func addingOutlined(_ cells: [(Int, Int)], fill: Character, outline: Character) -> PixelSprite {
        var copy = self
        for (x, y) in cells where contains(x, y) { copy.rows[y][x] = fill }
        for (x, y) in cells {
            for (dx, dy) in [(1, 0), (-1, 0), (0, 1), (0, -1)] {
                let nx = x + dx, ny = y + dy
                if contains(nx, ny) && copy.rows[ny][nx] == "." { copy.rows[ny][nx] = outline }
            }
        }
        return copy
    }
}

/// 把像素图画成方块，保持锐利的像素边缘。
/// 遵循 Equatable：配合 `.equatable()`，画面没变的帧跳过重绘。
struct PixelArtView: View, Equatable {
    let sprite: PixelSprite
    let palette: [Character: Color]
    var pixel: CGFloat = 3

    var body: some View {
        Canvas { context, _ in
            for (y, row) in sprite.rows.enumerated() {
                for (x, ch) in row.enumerated() where ch != "." {
                    guard let color = palette[ch] else { continue }
                    // 多画 0.3pt，避免方块之间出现细缝。
                    let rect = CGRect(x: CGFloat(x) * pixel, y: CGFloat(y) * pixel,
                                      width: pixel + 0.3, height: pixel + 0.3)
                    context.fill(Path(rect), with: .color(color))
                }
            }
        }
        .frame(width: CGFloat(sprite.width) * pixel, height: CGFloat(sprite.height) * pixel)
        .allowsHitTesting(false)
    }
}

// MARK: - 小猫

enum CatEyes {
    case open, closed, happy
}

enum CatSprites {
    static let width = 22
    static let height = 14
    /// 猫身占 0…15 列，右边多出的列留给尾巴。
    static let bodyCenterColumn = 8

    /// 脚底中心：压扁、伸懒腰、呼吸的锚点。
    static var footAnchor: UnitPoint {
        UnitPoint(x: Double(bodyCenterColumn) / Double(width), y: 1)
    }

    /// 后颈：被拎起来时的旋转支点。
    static var scruffAnchor: UnitPoint {
        UnitPoint(x: Double(bodyCenterColumn) / Double(width), y: 0)
    }

    // K 描边 · B 身体 · L 肚子 · P 粉色（耳朵 / 腮红 / 鼻子）· E 眼睛 · W 眼睛高光
    static let base = PixelSprite([
        "..K..........K..",
        ".KPK........KPK.",
        ".KPBK......KBPK.",
        ".KBBBKKKKKKBBBK.",
        "KBBBBBBBBBBBBBBK",
        "KBBEWBBBBBBEWBBK",
        "KBBEEBBBBBBEEBBK",
        "KBPBBBBPPBBBBPBK",
        ".KBBBBBBBBBBBBK.",
        ".KBBLLLLLLLLBBK.",
        ".KBLLLLLLLLLLBK.",
        ".KBBLLLLLLLLBBK.",
        ".KBBKBBKKBBKBBK.",
        "..KK.KK..KK.KK.."
    ], width: width)

    /// 尾巴翘起。
    static let tailUp: [(Int, Int)] = [(15, 10), (16, 10), (17, 9), (17, 8), (17, 7), (18, 6)]
    /// 尾巴放平。
    static let tailDown: [(Int, Int)] = [(15, 11), (16, 11), (17, 11), (18, 11), (19, 10), (20, 9)]

    private static let eyeColumns = [3, 4, 11, 12]

    private static func cells(_ xs: [Int], _ y: Int, _ c: Character) -> [(Int, Int, Character)] {
        xs.map { ($0, y, c) }
    }

    private struct FrameKey: Hashable {
        let eyes: CatEyes
        let tailUp: Bool
        let mouthOpen: Bool
    }

    /// 一共只有 3 × 2 × 2 = 12 种画面，第一次用到时一次性生成，之后直接取。
    private static let frames: [FrameKey: PixelSprite] = {
        var result: [FrameKey: PixelSprite] = [:]
        for eyes in [CatEyes.open, .closed, .happy] {
            for up in [true, false] {
                for mouth in [true, false] {
                    result[FrameKey(eyes: eyes, tailUp: up, mouthOpen: mouth)] = makeFrame(eyes: eyes, tailUp: up, mouthOpen: mouth)
                }
            }
        }
        return result
    }()

    static func frame(eyes: CatEyes, tailUp up: Bool, mouthOpen: Bool) -> PixelSprite {
        frames[FrameKey(eyes: eyes, tailUp: up, mouthOpen: mouthOpen)]
            ?? makeFrame(eyes: eyes, tailUp: up, mouthOpen: mouthOpen)
    }

    private static func makeFrame(eyes: CatEyes, tailUp up: Bool, mouthOpen: Bool) -> PixelSprite {
        var sprite = base.addingOutlined(up ? tailUp : tailDown, fill: "B", outline: "K")
        switch eyes {
        case .open:
            break
        case .closed:
            // 闭眼：一条横线。
            sprite = sprite.setting(cells(eyeColumns, 5, "B") + cells(eyeColumns, 6, "K"))
        case .happy:
            // 开心：^ ^
            sprite = sprite.setting(cells(eyeColumns, 5, "K") + cells(eyeColumns, 6, "B") + cells([2, 5, 10, 13], 6, "K"))
        }
        if mouthOpen {
            sprite = sprite.setting([(7, 8, "K"), (8, 8, "K")])
        }
        return sprite
    }

    static let palette: [Character: Color] = [
        "K": Theme.Pixel.outline,
        "B": Theme.Pixel.fur,
        "L": Theme.Pixel.belly,
        "P": Theme.Pixel.blush,
        "E": Theme.Pixel.eye,
        "W": Theme.card
    ]
}

// MARK: - 爱心

enum PixelHeart {
    static let sprite = PixelSprite([
        ".KK.KK.",
        "KPPKPPK",
        "KPWPPPK",
        ".KPPPK.",
        "..KPK..",
        "...K..."
    ])

    static let palette: [Character: Color] = [
        "K": Theme.Pixel.heartOutline,
        "P": Quadrant.importantUrgent.tint,
        "W": Theme.Pixel.heartLight
    ]
}
