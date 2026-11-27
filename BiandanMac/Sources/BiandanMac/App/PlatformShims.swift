import Foundation
#if os(macOS)
import AppKit
typealias PlatformImage = NSImage
#else
import AudioToolbox
import UIKit
typealias PlatformImage = UIImage
#endif
/// macOS / iOS 通用的小动作。共享代码不要直接调用 NSWorkspace、NSPasteboard、NSSound 等 AppKit 类型。
@MainActor
enum PlatformActions {
    /// 用系统默认方式打开链接（macOS 交给 NSWorkspace，iOS 交给 UIApplication）。
    @discardableResult
    static func open(_ url: URL) -> Bool {
        #if os(macOS)
        return NSWorkspace.shared.open(url)
        #else
        UIApplication.shared.open(url)
        return true
        #endif
    }
    /// 应用回到前台的通知名。
    static var didBecomeActive: Notification.Name {
        #if os(macOS)
        NSApplication.didBecomeActiveNotification
        #else
        UIApplication.didBecomeActiveNotification
        #endif
    }
    static func copyToPasteboard(_ text: String) {
        #if os(macOS)
        NSPasteboard.general.clearContents()
        NSPasteboard.general.setString(text, forType: .string)
        #else
        UIPasteboard.general.string = text
        #endif
    }
    /// 系统提示音。
    static func playBeep() {
        #if os(macOS)
        NSSound.beep()
        #else
        AudioServicesPlaySystemSound(1007)
        #endif
    }
    /// 把应用切到前台。iOS 上无法由应用自己激活，空操作。
    static func activateApp() {
        #if os(macOS)
        NSApp.activate(ignoringOtherApps: true)
        #endif
    }
    /// 在访达里选中文件。iOS 没有访达，空操作。
    static func revealInFinder(_ urls: [URL]) {
        #if os(macOS)
        NSWorkspace.shared.activateFileViewerSelecting(urls)
        #endif
    }
}

import SwiftUI
extension Image {
    init(platformImage: PlatformImage) {
        #if os(macOS)
        self.init(nsImage: platformImage)
        #else
        self.init(uiImage: platformImage)
        #endif
    }
}
