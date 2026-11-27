import AuthenticationServices
import SwiftUI

/// iOS 登录：ASWebAuthenticationSession 打开华为授权页；授权页回到网页后，也可把回调链接（或授权码）粘贴进来完成登录。
struct IOSLoginView: View {
    @Environment(AppModel.self) private var model
    @State private var pasted = ""
    @State private var session: ASWebAuthenticationSession?
    @State private var presenter = IOSPresentationContext()

    var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                BrandLogo(size: 88).padding(.top, 48)
                Text("登录便单").font(.system(size: 28, weight: .bold))
                Text("登录华为账号后，待办会和你的鸿蒙手机、平板、Mac 保持同步")
                    .multilineTextAlignment(.center)
                    .foregroundStyle(Theme.subtext)
                    .padding(.horizontal, 24)
                Button { start() } label: {
                    Text(model.authState == .signingIn ? "重新打开授权页" : "使用华为账号登录")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 32).padding(.vertical, 12)
                        .background(Capsule().fill(Theme.huawei))
                }
                if model.authState == .signingIn {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("授权完成后如果没有自动回到便单，请把浏览器地址栏里的完整链接（或其中的 code）粘贴到这里：")
                            .font(.footnote).foregroundStyle(Theme.subtext)
                        TextField("回调链接或授权码", text: $pasted, axis: .vertical)
                            .textFieldStyle(.roundedBorder)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                        HStack {
                            Button("粘贴") { pasted = UIPasteboard.general.string ?? pasted }
                            Spacer()
                            Button("取消") { session?.cancel(); model.cancelSignIn(); model.authState = .signedOut }
                            Button("完成登录") { Task { await model.completeSignIn(callback: pasted) } }
                                .buttonStyle(.borderedProminent)
                                .disabled(pasted.trimmingCharacters(in: .whitespaces).isEmpty)
                        }
                    }
                    .padding(.horizontal, 24)
                    .frame(maxWidth: 520)
                }
                if let error = model.lastError {
                    Label(error, systemImage: "exclamationmark.triangle.fill")
                        .foregroundStyle(Theme.overdue).font(.callout)
                        .multilineTextAlignment(.center).padding(.horizontal, 24)
                }
                Text("使用便单网页版的华为 OAuth 客户端登录，凭据只保存在本机钥匙串。")
                    .font(.caption).foregroundStyle(Theme.fieldName).padding(.top, 24)
            }
            .frame(maxWidth: .infinity)
        }
        .background(Theme.background)
    }

    private func start() {
        session?.cancel()
        if model.authState == .signingIn { model.cancelSignIn() }
        // 授权页必须在应用内打开：官网会把授权码中转到 127.0.0.1:42681，由本应用监听接收。
        // 切到外部 Safari 会让应用进入后台、监听被挂起，页面就会显示「无法连接服务器」。
        let presenter = presenter
        model.authorizationOpener = { url in
            DispatchQueue.main.async {
                let s = ASWebAuthenticationSession(url: url, callbackURLScheme: "biandan") { callback, _ in
                    // 正常情况由本机监听收到授权码；若授权页直接回跳 biandan://，也能完成。
                    if let callback {
                        Task { @MainActor in await model.completeSignIn(callback: callback.absoluteString) }
                    }
                }
                s.presentationContextProvider = presenter
                s.prefersEphemeralWebBrowserSession = false
                self.session = s
                s.start()
            }
        }
        model.authorizationDismisser = { session?.cancel(); session = nil }
        model.signIn()
    }
}
final class IOSPresentationContext: NSObject, ASWebAuthenticationPresentationContextProviding {
    func presentationAnchor(for session: ASWebAuthenticationSession) -> ASPresentationAnchor {
        UIApplication.shared.connectedScenes.compactMap { ($0 as? UIWindowScene)?.keyWindow }.first ?? ASPresentationAnchor()
    }
}
