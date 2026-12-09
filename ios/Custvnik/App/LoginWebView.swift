import SwiftUI
import WebKit

struct LoginWebView: UIViewRepresentable {
    let url: URL
    let onSession: (String, String, String) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(onSession: onSession) }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .default()
        let web = WKWebView(frame: .zero, configuration: config)
        web.navigationDelegate = context.coordinator
        web.allowsBackForwardNavigationGestures = true
        context.coordinator.webView = web
        web.load(URLRequest(url: url))
        return web
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    final class Coordinator: NSObject, WKNavigationDelegate {
        let onSession: (String, String, String) -> Void
        weak var webView: WKWebView?

        init(onSession: @escaping (String, String, String) -> Void) {
            self.onSession = onSession
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            captureSession(from: webView)
        }

        private func captureSession(from webView: WKWebView) {
            guard let host = webView.url?.host, let scheme = webView.url?.scheme else { return }
            let base = "\(scheme)://\(host)"
            WKWebsiteDataStore.default().httpCookieStore.getAllCookies { cookies in
                let relevant = cookies.filter { $0.domain.contains("tatar.ru") || $0.domain.contains("edu.tatar.ru") }
                let cookieHeader = relevant.map { "\($0.name)=\($0.value)" }.joined(separator: "; ")
                let token = relevant.first(where: { $0.name == "aupd_token" })?.value ?? ""
                if !cookieHeader.isEmpty || !token.isEmpty {
                    DispatchQueue.main.async {
                        self.onSession(base, token, cookieHeader)
                    }
                }
            }
        }
    }
}
