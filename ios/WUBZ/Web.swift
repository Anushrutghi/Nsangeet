import Combine
import WebKit

/// Shows the WUBZ website. The website asks for songs and the player here plays them; the website's side is app/lib/phone.ts.
@MainActor
final class Web: NSObject, ObservableObject {
    @Published private(set) var offline = false
    let view: WKWebView
    /// The page sleeps in the background. It hears the latest when it wakes.
    var awake = true { didSet { if awake, !oldValue { report() } } }

    private let player: Player
    private let site: URL
    private var saved: URL?

    init(player: Player, site: URL = Web.address()) {
        self.player = player
        self.site = site
        let setup = WKWebViewConfiguration()
        setup.mediaTypesRequiringUserActionForPlayback = []
        #if os(iOS)
        setup.allowsInlineMediaPlayback = true
        #endif
        view = WKWebView(frame: .zero, configuration: setup)
        super.init()
        setup.userContentController.addScriptMessageHandler(self, contentWorld: .page, name: "wubz")
        view.navigationDelegate = self
        view.uiDelegate = self
        view.allowsBackForwardNavigationGestures = true
        #if os(iOS)
        view.isOpaque = false
        view.backgroundColor = .clear
        view.scrollView.contentInsetAdjustmentBehavior = .never
        #endif
        player.onChange = { [weak self] in self?.report() }
        open()
    }

    /// For a test, local-site.txt can name a copy of the website on this Wi-Fi. It is not in git.
    nonisolated static func address() -> URL {
        #if DEBUG
        if let file = Bundle.main.url(forResource: "local-site", withExtension: "txt"), let text = try? String(contentsOf: file, encoding: .utf8),
           let url = URL(string: text.trimmingCharacters(in: .whitespacesAndNewlines)), url.host != nil { return url }
        #endif
        return URL(string: "https://wubz.anushrut.com.np/")!
    }

    func open() {
        offline = false
        view.load(URLRequest(url: site))
    }

    private func report() {
        guard awake, let data = try? JSONSerialization.data(withJSONObject: player.report()), let text = String(data: data, encoding: .utf8) else { return }
        view.evaluateJavaScript("window.wubzPhone?.(\(text)); 0")
    }
}

extension Web: WKScriptMessageHandlerWithReply {
    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage, replyHandler: @escaping (Any?, String?) -> Void) {
        // Only WUBZ itself: not YouTube's frame inside it, nor another site.
        guard message.frameInfo.isMainFrame, message.frameInfo.securityOrigin.host == site.host, let body = message.body as? [String: Any] else {
            return replyHandler(nil, "not allowed")
        }
        let number = body["to"] as? Double
        switch body["do"] as? String {
        case "hello": return replyHandler(player.song == nil ? NSNull() : player.hello(), nil)
        case "load":
            guard let song = Song(body["song"]), let load = body["load"] as? Int else { return replyHandler(nil, "no song") }
            player.load(song, number: load, play: body["play"] as? Bool ?? false, at: body["at"] as? Double ?? 0,
                        rate: body["rate"] as? Double ?? 1, past: Song.list(body["past"]))
        case "line":
            let loop = body["loop"] as? [String: Any]
            player.setLine(after: body["after"] as? String ?? "", songs: Song.list(body["songs"]), times: body["times"] as? Int ?? 1, one: body["one"] as? Bool ?? false,
                           loop: (loop?["start"] as? Double).flatMap { a in (loop?["end"] as? Double).flatMap { $0 > a ? a...$0 : nil } },
                           sleepAt: (body["sleepAt"] as? Double).map { Date(timeIntervalSince1970: $0 / 1000) })
        case "play": player.resume()
        case "pause": player.pause()
        case "next": player.next()
        case "stop": player.stop(number: body["load"] as? Int ?? 0)
        case "seek": if let number { player.seek(number) }
        case "rate": if let number { player.setRate(number) }
        case "volume": if let number { player.setVolume(number) }
        default: return replyHandler(nil, "unknown")
        }
        replyHandler(NSNull(), nil)
    }
}

extension Web: WKNavigationDelegate, WKUIDelegate {
    func webView(_ view: WKWebView, decidePolicyFor action: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        guard let url = action.request.url else { return decisionHandler(.cancel) }
        // The backup from Settings.
        if url.scheme == "blob", action.shouldPerformDownload { return decisionHandler(.download) }
        if action.targetFrame?.isMainFrame == false { return decisionHandler(.allow) }
        let host = url.host ?? ""
        // Signing in to Spotify comes back here. Everything else opens in the browser.
        if action.targetFrame != nil, !action.shouldPerformDownload, host == site.host || host == "accounts.spotify.com" { return decisionHandler(.allow) }
        outside(url)
        decisionHandler(.cancel)
    }

    func webView(_ view: WKWebView, createWebViewWith configuration: WKWebViewConfiguration, for action: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
        if let url = action.request.url { outside(url) }
        return nil
    }

    private func outside(_ url: URL) {
        #if os(iOS)
        if url.scheme == "https" { UIApplication.shared.open(url) }
        #endif
    }

    func webView(_ view: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        // Stopped by us, or replaced by another page.
        let code = (error as NSError).code
        if code != NSURLErrorCancelled, code != 102 { offline = true }
    }

    /// iOS threw the page away to save memory. The music goes on, and the new page asks what is on.
    func webViewWebContentProcessDidTerminate(_ view: WKWebView) { view.reload() }

    func webView(_ view: WKWebView, navigationAction: WKNavigationAction, didBecome download: WKDownload) { download.delegate = self }
}

extension Web: WKDownloadDelegate {
    func download(_ download: WKDownload, decideDestinationUsing response: URLResponse, suggestedFilename: String, completionHandler: @escaping (URL?) -> Void) {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        saved = folder.appendingPathComponent((suggestedFilename as NSString).lastPathComponent)
        completionHandler(saved)
    }

    func downloadDidFinish(_ download: WKDownload) {
        #if os(iOS)
        guard let saved, let root = view.window?.rootViewController else { return }
        let share = UIActivityViewController(activityItems: [saved], applicationActivities: nil)
        share.popoverPresentationController?.sourceView = view
        root.present(share, animated: true)
        #endif
    }
}
