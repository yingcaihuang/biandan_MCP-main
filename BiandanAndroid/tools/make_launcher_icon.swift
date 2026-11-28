// 由 BiandanMac/Assets/icon-source.png（与 iOS/macOS 同一图标）生成 Android 自适应图标前景与单色层。
// 用法：swift tools/make_launcher_icon.swift <icon-source.png> <res 目录>
import AppKit
import CoreGraphics
import Foundation

let args = CommandLine.arguments
guard args.count == 3, let src = NSImage(contentsOfFile: args[1]),
      let cg = src.cgImage(forProposedRect: nil, context: nil, hints: nil) else {
    FileHandle.standardError.write(Data("usage: make_launcher_icon <source.png> <res-dir>\n".utf8)); exit(1)
}
let res = args[2]
// 自适应图标画布 108dp，安全区约 66dp。源图字形约占画布的 64%，放大到 0.96 倍可让字形约 67dp。
let sizes: [(String, Int)] = [("mdpi", 108), ("hdpi", 162), ("xhdpi", 216), ("xxhdpi", 324), ("xxxhdpi", 432)]
let fill: CGFloat = 0.96

func render(_ px: Int, mono: Bool) -> Data {
    let cs = CGColorSpaceCreateDeviceRGB()
    let ctx = CGContext(data: nil, width: px, height: px, bitsPerComponent: 8, bytesPerRow: 0, space: cs,
                        bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
    ctx.interpolationQuality = .high
    let side = CGFloat(px) * fill
    let rect = CGRect(x: (CGFloat(px) - side) / 2, y: (CGFloat(px) - side) / 2, width: side, height: side)
    if mono {
        // 单色层：用源图的 alpha 作蒙版，填纯黑（系统会按主题着色）。
        ctx.clip(to: rect, mask: cg)
        ctx.setFillColor(CGColor(red: 0, green: 0, blue: 0, alpha: 1))
        ctx.fill(rect)
    } else {
        ctx.draw(cg, in: rect)
    }
    let image = ctx.makeImage()!
    let rep = NSBitmapImageRep(cgImage: image)
    return rep.representation(using: .png, properties: [:])!
}
for (density, px) in sizes {
    let dir = "\(res)/mipmap-\(density)"
    try FileManager.default.createDirectory(atPath: dir, withIntermediateDirectories: true)
    try render(px, mono: false).write(to: URL(fileURLWithPath: "\(dir)/ic_launcher_foreground.png"))
    try render(px, mono: true).write(to: URL(fileURLWithPath: "\(dir)/ic_launcher_monochrome.png"))
}
print("ok")
