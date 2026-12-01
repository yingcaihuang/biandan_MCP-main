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

#if !os(macOS)
import SwiftUI

/// iOS 没有独立的设置窗口：与 macOS 的 `\.openSettings` 同名同用法，默认什么也不做，由 iOS 界面按需注入切到设置页的动作。
struct OpenSettingsAction {
    var handler: @MainActor () -> Void = {}
    @MainActor func callAsFunction() { handler() }
}

private struct OpenSettingsKey: EnvironmentKey {
    static let defaultValue = OpenSettingsAction()
}

extension EnvironmentValues {
    var openSettings: OpenSettingsAction {
        get { self[OpenSettingsKey.self] }
        set { self[OpenSettingsKey.self] = newValue }
    }
}
#endif

import SwiftUI

extension View {
    /// macOS 用复选框样式，iOS 没有复选框样式，退回开关。
    func checkboxToggleStyle() -> some View {
        #if os(macOS)
        toggleStyle(.checkbox)
        #else
        toggleStyle(.switch)
        #endif
    }

    /// macOS 的链接按钮样式；iOS 用无边框按钮。
    func linkButtonStyle() -> some View {
        #if os(macOS)
        buttonStyle(.link)
        #else
        buttonStyle(.borderless)
        #endif
    }
}

extension PlatformActions {
    /// 轻触反馈：Mac 触控板轻震一下（没有力度触控板时什么也不发生），iOS 轻震动。
    static func hapticTap() {
        #if os(macOS)
        NSHapticFeedbackManager.defaultPerformer.perform(.alignment, performanceTime: .now)
        #else
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
        #endif
    }
}
