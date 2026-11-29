import SwiftUI

/// iPad 页面的系统导航栏：标题 + 右侧「番茄钟 / 智能添加 / 头像」；新建改为右下角可拖动的悬浮「+」。侧栏开关由 NavigationSplitView 提供。
struct IOSPadChrome: ViewModifier {
    @Environment(AppModel.self) private var model
    @Environment(\.iosShowAI) private var showAI
    @Environment(\.iosShowSettings) private var showSettings
    let title: String

    func body(content: Content) -> some View {
        content
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.large)
            .toolbar {
                ToolbarItemGroup(placement: .primaryAction) {
                    IOSPomodoroChip()
                    Button(action: showAI) {
                        Circle()
                            .strokeBorder(AngularGradient(colors: IOSColors.ring, center: .center), lineWidth: 4)
                            .frame(width: 24, height: 24)
                    }
                    .accessibilityLabel("智能添加")
                    Button(action: showSettings) {
                        AccountAvatar(profile: model.profile, size: 28)
                    }
                    .accessibilityLabel("设置")
                }
            }
    }
}

extension View {
    func iosPadChrome(title: String) -> some View { modifier(IOSPadChrome(title: title)) }
}
