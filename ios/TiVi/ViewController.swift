import UIKit
import WebKit

final class ViewController: UIViewController {
    private var webView: WKWebView!
    private let schemeHandler = BundleSchemeHandler()
    private let fetchHandler = NativeFetchHandler()

    override var preferredStatusBarStyle: UIStatusBarStyle {
        .lightContent
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        let bg = UIColor(red: 10.0 / 255.0, green: 10.0 / 255.0, blue: 13.0 / 255.0, alpha: 1.0)
        view.backgroundColor = bg

        let config = WKWebViewConfiguration()
        config.setURLSchemeHandler(schemeHandler, forURLScheme: "tivi")
        config.allowsInlineMediaPlayback = true
        config.allowsPictureInPictureMediaPlayback = true
        config.allowsAirPlayForMediaPlayback = true
        config.mediaTypesRequiringUserActionForPlayback = []

        let ucc = WKUserContentController()
        ucc.addScriptMessageHandler(fetchHandler, contentWorld: .page, name: "nativeFetch")
        ucc.addUserScript(WKUserScript(
            source: Self.nativeFetchShim,
            injectionTime: .atDocumentStart,
            forMainFrameOnly: true
        ))
        config.userContentController = ucc

        webView = WKWebView(frame: .zero, configuration: config)
        webView.translatesAutoresizingMaskIntoConstraints = false
        webView.isOpaque = false
        webView.backgroundColor = bg
        webView.scrollView.backgroundColor = bg
        webView.scrollView.bounces = false
        webView.scrollView.contentInsetAdjustmentBehavior = .never
        webView.allowsBackForwardNavigationGestures = false

        view.addSubview(webView)
        NSLayoutConstraint.activate([
            webView.topAnchor.constraint(equalTo: view.topAnchor),
            webView.bottomAnchor.constraint(equalTo: view.bottomAnchor),
            webView.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            webView.trailingAnchor.constraint(equalTo: view.trailingAnchor)
        ])

        if let url = URL(string: "tivi://app/index.html") {
            webView.load(URLRequest(url: url))
        }
    }

    /// Routes external HTTP/HTTPS playlist & Xtream API requests through native URLSession (bypasses CORS).
    private static let nativeFetchShim = """
    (function() {
      if (window.__tiviNativeFetchInstalled) return;
      window.__tiviNativeFetchInstalled = true;
      const origFetch = window.fetch.bind(window);
      window.fetch = async function(input, init) {
        try {
          const url = typeof input === 'string' ? input : (input && input.url) || '';
          const method = (init && init.method) || 'GET';
          if (/^https?:\\/\\//i.test(url) && method.toUpperCase() === 'GET' && !/\\.(ts|m4s|mp4|aac|mp3)(\\?|$)/i.test(url)) {
            const res = await window.webkit.messageHandlers.nativeFetch.postMessage({ url: url, method: 'GET' });
            if (res && typeof res.status === 'number') {
              return new Response(res.body || '', {
                status: res.status,
                statusText: res.statusText || '',
                headers: { 'Content-Type': res.contentType || 'text/plain; charset=utf-8' }
              });
            }
          }
        } catch (e) {
          // Fallback to standard fetch
        }
        return origFetch(input, init);
      };
    })();
    """
}

private final class BundleSchemeHandler: NSObject, WKURLSchemeHandler {
    private let webRoot: URL? = Bundle.main.resourceURL?.appendingPathComponent("web", isDirectory: true)

    func webView(_ webView: WKWebView, start urlSchemeTask: WKURLSchemeTask) {
        guard let reqUrl = urlSchemeTask.request.url, let root = webRoot else {
            urlSchemeTask.didFailWithError(NSError(domain: "TiVi", code: 404))
            return
        }

        var path = reqUrl.path
        if path.isEmpty || path == "/" {
            path = "/index.html"
        }
        let rel = path.hasPrefix("/") ? String(path.dropFirst()) : path
        let fileUrl = root.appendingPathComponent(rel).standardizedFileURL

        guard fileUrl.path.hasPrefix(root.standardizedFileURL.path),
              let data = try? Data(contentsOf: fileUrl) else {
            let notFound = HTTPURLResponse(
                url: reqUrl,
                statusCode: 404,
                httpVersion: "HTTP/1.1",
                headerFields: ["Content-Type": "text/plain"]
            )!
            urlSchemeTask.didReceive(notFound)
            urlSchemeTask.didReceive(Data())
            urlSchemeTask.didFinish()
            return
        }

        let headers: [String: String] = [
            "Content-Type": mimeType(for: fileUrl.pathExtension.lowercased()),
            "Content-Length": "\(data.count)",
            "Access-Control-Allow-Origin": "*",
            "Cache-Control": "no-cache"
        ]
        let response = HTTPURLResponse(
            url: reqUrl,
            statusCode: 200,
            httpVersion: "HTTP/1.1",
            headerFields: headers
        )!
        urlSchemeTask.didReceive(response)
        urlSchemeTask.didReceive(data)
        urlSchemeTask.didFinish()
    }

    func webView(_ webView: WKWebView, stop urlSchemeTask: WKURLSchemeTask) {}

    private func mimeType(for ext: String) -> String {
        switch ext {
        case "html", "htm": return "text/html; charset=utf-8"
        case "js", "mjs": return "application/javascript; charset=utf-8"
        case "css": return "text/css; charset=utf-8"
        case "json": return "application/json; charset=utf-8"
        case "webmanifest": return "application/manifest+json; charset=utf-8"
        case "svg": return "image/svg+xml"
        case "png": return "image/png"
        case "jpg", "jpeg": return "image/jpeg"
        case "ico": return "image/x-icon"
        case "woff2": return "font/woff2"
        default: return "application/octet-stream"
        }
    }
}

private final class NativeFetchHandler: NSObject, WKScriptMessageHandlerWithReply {
    func userContentController(
        _ userContentController: WKUserContentController,
        didReceive message: WKScriptMessage,
        replyHandler: @escaping (Any?, String?) -> Void
    ) {
        guard let dict = message.body as? [String: Any],
              let urlStr = dict["url"] as? String,
              let url = URL(string: urlStr) else {
            replyHandler(nil, "Ungültige URL")
            return
        }

        var request = URLRequest(url: url)
        request.httpMethod = (dict["method"] as? String) ?? "GET"
        request.timeoutInterval = 20
        request.setValue("TiVi/1.0 (iOS)", forHTTPHeaderField: "User-Agent")

        URLSession.shared.dataTask(with: request) { data, response, error in
            DispatchQueue.main.async {
                if let error = error {
                    replyHandler(nil, error.localizedDescription)
                    return
                }
                let http = response as? HTTPURLResponse
                let body = data.flatMap { String(data: $0, encoding: .utf8) ?? String(data: $0, encoding: .isoLatin1) } ?? ""
                let payload: [String: Any] = [
                    "status": http?.statusCode ?? 200,
                    "statusText": HTTPURLResponse.localizedString(forStatusCode: http?.statusCode ?? 200),
                    "contentType": http?.value(forHTTPHeaderField: "Content-Type") ?? "text/plain; charset=utf-8",
                    "body": body
                ]
                replyHandler(payload, nil)
            }
        }.resume()
    }
}
