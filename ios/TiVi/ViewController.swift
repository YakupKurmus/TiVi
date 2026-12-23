import AVFoundation
import AVKit
import Compression
import MediaPlayer
import SafariServices
import UIKit
import UserNotifications
import WebKit

final class ViewController: UIViewController, WKNavigationDelegate, WKScriptMessageHandler {
    private var webView: WKWebView!
    private let schemeHandler = BundleSchemeHandler()
    private let fetchHandler = NativeFetchHandler()
    private let downloadManager = OfflineDownloadManager()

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
        ucc.add(self, name: "nativePlay")
        ucc.add(self, name: "nativeShare")
        ucc.add(self, name: "nativeTrailer")
        ucc.add(self, name: "nativeDownload")
        ucc.add(self, name: "nativeNotify")
        ucc.addUserScript(WKUserScript(
            source: Self.nativeFetchShim,
            injectionTime: .atDocumentStart,
            forMainFrameOnly: true
        ))
        config.userContentController = ucc

        webView = WKWebView(frame: .zero, configuration: config)
        webView.navigationDelegate = self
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

        downloadManager.onUpdate = { [weak self] json in
            DispatchQueue.main.async {
                self?.webView?.evaluateJavaScript(
                    "window.__tiviOnDownloadsUpdate && window.__tiviOnDownloadsUpdate(\(json));",
                    completionHandler: nil
                )
            }
        }

        if let url = URL(string: "tivi://app/index.html") {
            webView.load(URLRequest(url: url))
        }
    }

    /// Opens native full-screen MPVKit/Apple player, resolves direct trailer video playback, handles offline downloads, or Share Sheet for backups.
    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        if message.name == "nativeNotify",
           let body = message.body as? [String: Any],
           let action = body["action"] as? String,
           let id = body["id"] as? String, !id.isEmpty {
            let center = UNUserNotificationCenter.current()
            if action == "cancel" {
                center.removePendingNotificationRequests(withIdentifiers: [id])
                return
            }
            if action == "schedule" {
                let title = (body["title"] as? String) ?? "Sendung startet gleich"
                let channel = (body["channel"] as? String) ?? "Live TV"
                let fireMs = (body["fireMs"] as? Double) ?? 0
                center.requestAuthorization(options: [.alert, .sound]) { granted, _ in
                    guard granted else { return }
                    let content = UNMutableNotificationContent()
                    content.title = "Gleich im TV: \(title)"
                    content.body = "\(channel) beginnt in Kürze."
                    content.sound = .default
                    let targetSec = (fireMs / 1000.0) - 300.0 - Date().timeIntervalSince1970
                    let interval = max(5.0, targetSec)
                    let trigger = UNTimeIntervalNotificationTrigger(timeInterval: interval, repeats: false)
                    let req = UNNotificationRequest(identifier: id, content: content, trigger: trigger)
                    center.add(req, withCompletionHandler: nil)
                }
            }
            return
        }

        if message.name == "nativeDownload",
           let body = message.body as? [String: Any],
           let action = body["action"] as? String {
            downloadManager.handle(action: action, body: body)
            return
        }

        if message.name == "nativeTrailer",
           let body = message.body as? [String: Any],
           let urlStr = body["url"] as? String,
           let trailerUrl = URL(string: urlStr),
           let scheme = trailerUrl.scheme?.lowercased(),
           scheme == "https" || scheme == "http" {
            let trailerTitle = (body["title"] as? String) ?? "Trailer"
            let playerEngine = (body["playerEngine"] as? String) ?? "ksplayer"
            let ext = trailerUrl.pathExtension.lowercased()
            if ["mp4", "m3u8", "mov", "mkv", "webm", "ts"].contains(ext) {
                presentSinglePlayer(url: trailerUrl, title: trailerTitle, subtitle: "Trailer", playerEngine: playerEngine)
                return
            }
            YouTubeTrailerResolver.resolveDirectStream(from: trailerUrl) { [weak self] resolvedUrl in
                DispatchQueue.main.async {
                    guard let self = self else { return }
                    if let streamUrl = resolvedUrl {
                        self.presentSinglePlayer(url: streamUrl, title: trailerTitle, subtitle: "Trailer", playerEngine: playerEngine)
                    } else {
                        let safari = SFSafariViewController(url: trailerUrl)
                        safari.preferredBarTintColor = UIColor(red: 10.0 / 255.0, green: 10.0 / 255.0, blue: 13.0 / 255.0, alpha: 1.0)
                        safari.preferredControlTintColor = .white
                        safari.dismissButtonStyle = .close
                        safari.modalPresentationStyle = .pageSheet
                        self.present(safari, animated: true)
                    }
                }
            }
            return
        }

        if message.name == "nativeShare",
           let body = message.body as? [String: Any],
           let content = body["content"] as? String {
            let rawName = (body["filename"] as? String) ?? "tivi-backup.json"
            let safeName = (rawName as NSString).lastPathComponent
            let tmpUrl = FileManager.default.temporaryDirectory.appendingPathComponent(safeName)
            try? content.write(to: tmpUrl, atomically: true, encoding: .utf8)
            DispatchQueue.main.async { [weak self] in
                guard let self = self else { return }
                let activity = UIActivityViewController(activityItems: [tmpUrl], applicationActivities: nil)
                if let pop = activity.popoverPresentationController {
                    pop.sourceView = self.view
                    pop.sourceRect = CGRect(x: self.view.bounds.midX, y: self.view.bounds.midY, width: 1, height: 1)
                }
                self.present(activity, animated: true)
            }
            return
        }

        guard message.name == "nativePlay",
              let body = message.body as? [String: Any] else { return }

        let fallbackIsLive = (body["live"] as? Bool) ?? false
        let autoPlayNext = (body["autoPlayNext"] as? Bool) ?? true
        var parsedQueue: [NativeQueueItem] = []

        if let rawQueue = body["queue"] as? [[String: Any]] {
            for entry in rawQueue {
                guard let uStr = entry["url"] as? String, let u = URL(string: uStr) else { continue }
                parsedQueue.append(
                    NativeQueueItem(
                        url: u,
                        title: (entry["title"] as? String) ?? "TiVi",
                        subtitle: (entry["subtitle"] as? String) ?? "",
                        group: (entry["group"] as? String) ?? "",
                        logo: (entry["logo"] as? String) ?? "",
                        isFavorite: (entry["isFavorite"] as? Bool) ?? false,
                        isLive: (entry["live"] as? Bool) ?? fallbackIsLive,
                        itemId: (entry["itemId"] as? String) ?? "",
                        episodeId: (entry["episodeId"] as? String) ?? "",
                        startPosition: Float((entry["startPosition"] as? Double) ?? 0.0)
                    )
                )
            }
        }

        if parsedQueue.isEmpty {
            guard let rawUrl = body["url"] as? String, let url = URL(string: rawUrl) else { return }
            parsedQueue = [
                NativeQueueItem(
                    url: url,
                    title: (body["title"] as? String) ?? "TiVi",
                    subtitle: (body["subtitle"] as? String) ?? "",
                    group: (body["group"] as? String) ?? "",
                    logo: (body["logo"] as? String) ?? "",
                    isFavorite: (body["isFavorite"] as? Bool) ?? false,
                    isLive: fallbackIsLive,
                    itemId: (body["itemId"] as? String) ?? "",
                    episodeId: (body["episodeId"] as? String) ?? "",
                    startPosition: Float((body["startPosition"] as? Double) ?? 0.0)
                )
            ]
        }

        let initialIndex = (body["currentIndex"] as? Int) ?? 0
        let playerEngine = (body["playerEngine"] as? String) ?? "ksplayer"

        DispatchQueue.main.async { [weak self] in
            guard let self = self else { return }
            let progressCallback: (String, String, Float) -> Void = { [weak self] itemId, episodeId, progress in
                guard let self = self, (!itemId.isEmpty || !episodeId.isEmpty), progress > 0 else { return }
                if let escapedData = try? JSONSerialization.data(withJSONObject: [itemId, Double(progress), episodeId]),
                   let json = String(data: escapedData, encoding: .utf8) {
                    self.webView.evaluateJavaScript(
                        "window.__tiviOnNativeProgress && window.__tiviOnNativeProgress.apply(null, \(json));",
                        completionHandler: nil
                    )
                }
            }

            let favoriteCallback: (String, Bool) -> Void = { [weak self] itemId, isFav in
                guard let self = self, !itemId.isEmpty else { return }
                if let escapedData = try? JSONSerialization.data(withJSONObject: [itemId, isFav]),
                   let json = String(data: escapedData, encoding: .utf8) {
                    self.webView.evaluateJavaScript(
                        "window.__tiviOnNativeFavorite && window.__tiviOnNativeFavorite.apply(null, \(json));",
                        completionHandler: nil
                    )
                }
            }

            let targetVC: UIViewController
            if playerEngine == "apple" {
                targetVC = AppleSystemPlayerViewController(
                    queue: parsedQueue,
                    initialIndex: initialIndex,
                    onProgressUpdate: progressCallback
                )
            } else {
                targetVC = NativePlayerViewController(
                    queue: parsedQueue,
                    initialIndex: initialIndex,
                    autoPlayNext: autoPlayNext,
                    onProgressUpdate: progressCallback,
                    onToggleFavorite: favoriteCallback
                )
            }

            if let presented = self.presentedViewController {
                presented.dismiss(animated: false) {
                    self.present(targetVC, animated: true)
                }
            } else {
                self.present(targetVC, animated: true)
            }
        }
    }

    private func presentSinglePlayer(url: URL, title: String, subtitle: String, playerEngine: String) {
        let item = NativeQueueItem(
            url: url,
            title: title,
            subtitle: subtitle,
            group: "Trailer",
            logo: "",
            isFavorite: false,
            isLive: false,
            itemId: "",
            episodeId: "",
            startPosition: 0.0
        )
        let targetVC: UIViewController
        if playerEngine == "apple" {
            targetVC = AppleSystemPlayerViewController(queue: [item], initialIndex: 0, onProgressUpdate: nil)
        } else {
            targetVC = NativePlayerViewController(
                queue: [item],
                initialIndex: 0,
                autoPlayNext: false,
                onProgressUpdate: nil,
                onToggleFavorite: nil
            )
        }
        if let presented = self.presentedViewController {
            presented.dismiss(animated: false) {
                self.present(targetVC, animated: true)
            }
        } else {
            self.present(targetVC, animated: true)
        }
    }

    /// Forward external player URL schemes (VLC, Infuse, Outplayer) from WKWebView to iOS.
    func webView(
        _ webView: WKWebView,
        decidePolicyFor navigationAction: WKNavigationAction,
        decisionHandler: @escaping (WKNavigationActionPolicy) -> Void
    ) {
        if let url = navigationAction.request.url,
           let scheme = url.scheme?.lowercased(),
           ["vlc-x-callback", "vlc", "infuse", "outplayer"].contains(scheme) {
            UIApplication.shared.open(url, options: [:], completionHandler: nil)
            decisionHandler(.cancel)
            return
        }
        decisionHandler(.allow)
    }

    /// Automatically recover if iOS terminates the WKWebView content process under memory pressure.
    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        if let url = URL(string: "tivi://app/index.html") {
            webView.load(URLRequest(url: url))
        } else {
            webView.reload()
        }
    }

    /// Routes external HTTP/HTTPS playlist & Xtream API requests through native URLSession (bypasses CORS).
    private static let nativeFetchShim = """
    (function() {
      if (window.__tiviNativeFetchInstalled) return;
      window.__tiviNativeFetchInstalled = true;
      const origFetch = window.fetch.bind(window);
      window.fetch = async function(input, init) {
        const url = typeof input === 'string' ? input : (input && input.url) || '';
        const method = (init && init.method) || 'GET';
        if (
          /^https?:\\/\\//i.test(url) &&
          method.toUpperCase() === 'GET' &&
          !/\\.(ts|m4s|mp4|aac|mp3)(\\?|$)/i.test(url) &&
          window.webkit &&
          window.webkit.messageHandlers &&
          window.webkit.messageHandlers.nativeFetch
        ) {
          const res = await window.webkit.messageHandlers.nativeFetch.postMessage({ url: url, method: 'GET' });
          if (res && res.error) {
            throw new Error(res.error);
          }
          if (res && typeof res.status === 'number') {
            const body = (res.status === 204 || res.status === 304) ? null : (res.body || '');
            return new Response(body, {
              status: res.status,
              statusText: res.statusText || '',
              headers: { 'Content-Type': res.contentType || 'text/plain; charset=utf-8' }
            });
          }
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
    private let session: URLSession = {
        let cfg = URLSessionConfiguration.default
        cfg.timeoutIntervalForRequest = 120
        cfg.timeoutIntervalForResource = 300
        cfg.requestCachePolicy = .reloadIgnoringLocalCacheData
        return URLSession(configuration: cfg)
    }()

    func userContentController(
        _ userContentController: WKUserContentController,
        didReceive message: WKScriptMessage,
        replyHandler: @escaping (Any?, String?) -> Void
    ) {
        guard let dict = message.body as? [String: Any],
              let urlStr = dict["url"] as? String,
              let url = URL(string: urlStr) else {
            replyHandler(["error": "Ungültige URL"], nil)
            return
        }

        var request = URLRequest(url: url)
        request.httpMethod = (dict["method"] as? String) ?? "GET"
        request.timeoutInterval = 120
        request.setValue("TiVi/1.2 (iOS)", forHTTPHeaderField: "User-Agent")

        session.dataTask(with: request) { data, response, error in
            if let error = error {
                DispatchQueue.main.async {
                    replyHandler(["error": error.localizedDescription], nil)
                }
                return
            }
            let http = response as? HTTPURLResponse
            let finalData: Data
            if let raw = data, let unzipped = Self.gunzip(raw) {
                finalData = unzipped
            } else {
                finalData = data ?? Data()
            }
            let body = String(data: finalData, encoding: .utf8) ?? String(data: finalData, encoding: .isoLatin1) ?? ""
            let payload: [String: Any] = [
                "status": http?.statusCode ?? 200,
                "statusText": HTTPURLResponse.localizedString(forStatusCode: http?.statusCode ?? 200),
                "contentType": http?.value(forHTTPHeaderField: "Content-Type") ?? "text/plain; charset=utf-8",
                "body": body
            ]
            DispatchQueue.main.async {
                replyHandler(payload, nil)
            }
        }.resume()
    }

    /// Decompresses raw GZIP files (.m3u.gz / .xml.gz) using Apple's built-in Compression framework.
    private static func gunzip(_ data: Data) -> Data? {
        return data.withUnsafeBytes { (raw: UnsafeRawBufferPointer) -> Data? in
            guard raw.count >= 18 else { return nil }
            let buf = raw.bindMemory(to: UInt8.self)
            guard let base = buf.baseAddress, buf[0] == 0x1f, buf[1] == 0x8b, buf[2] == 0x08 else { return nil }
            let flags = buf[3]
            var offset = 10
            if (flags & 0x04) != 0 { // FEXTRA
                guard offset + 2 <= buf.count else { return nil }
                let extraLen = Int(buf[offset]) | (Int(buf[offset + 1]) << 8)
                offset += 2 + extraLen
            }
            if (flags & 0x08) != 0 { // FNAME
                while offset < buf.count && buf[offset] != 0 { offset += 1 }
                offset += 1
            }
            if (flags & 0x10) != 0 { // FCOMMENT
                while offset < buf.count && buf[offset] != 0 { offset += 1 }
                offset += 1
            }
            if (flags & 0x02) != 0 { // FHCRC
                offset += 2
            }
            guard offset < buf.count else { return nil }

            let dstBufSize = 65536
            let dstBuf = UnsafeMutablePointer<UInt8>.allocate(capacity: dstBufSize)
            defer { dstBuf.deallocate() }

            let streamPtr = UnsafeMutablePointer<compression_stream>.allocate(capacity: 1)
            defer { streamPtr.deallocate() }

            var status = compression_stream_init(streamPtr, COMPRESSION_STREAM_DECODE, COMPRESSION_ZLIB)
            guard status != COMPRESSION_STATUS_ERROR else { return nil }
            defer { compression_stream_destroy(streamPtr) }

            streamPtr.pointee.src_ptr = base.advanced(by: offset)
            streamPtr.pointee.src_size = buf.count - offset

            var output = Data()
            while true {
                streamPtr.pointee.dst_ptr = dstBuf
                streamPtr.pointee.dst_size = dstBufSize
                status = compression_stream_process(streamPtr, 0)
                let written = dstBufSize - streamPtr.pointee.dst_size
                if written > 0 {
                    output.append(dstBuf, count: written)
                }
                if status == COMPRESSION_STATUS_END {
                    return output
                }
                if status == COMPRESSION_STATUS_ERROR {
                    return nil
                }
                if written == 0 && streamPtr.pointee.src_size == 0 {
                    return output.isEmpty ? nil : output
                }
            }
        }
    }
}

/// Native Apple iOS System-Player (`AVPlayerViewController`) with full-group glass playlist, AirPlay, PiP,
/// Bluetooth remote control, background audio playback & progress reporting.
private final class AppleSystemPlayerViewController: AVPlayerViewController, UIGestureRecognizerDelegate, AVPlayerViewControllerDelegate {
    private let queue: [NativeQueueItem]
    private var currentIndex: Int
    private let onProgressUpdate: ((String, String, Float) -> Void)?

    private var activePlayer: AVPlayer?
    private var timeObserver: Any?
    private var statusObserver: NSKeyValueObservation?
    private var didSeekInitial = false
    private var remoteTargets: [(MPRemoteCommand, Any)] = []
    private var wasPlayingBeforeBackground = false
    private var isPiPActive = false

    private let playlistOverlay = GlassPlaylistOverlayView()
    private let toastLabel = UILabel()
    private var toastTimer: Timer?

    private var currentItem: NativeQueueItem {
        let idx = max(0, min(currentIndex, max(0, queue.count - 1)))
        return queue[idx]
    }

    init(queue: [NativeQueueItem], initialIndex: Int, onProgressUpdate: ((String, String, Float) -> Void)?) {
        self.queue = queue
        self.currentIndex = max(0, min(initialIndex, max(0, queue.count - 1)))
        self.onProgressUpdate = onProgressUpdate
        super.init(nibName: nil, bundle: nil)
        delegate = self
        allowsPictureInPicturePlayback = true
        if #available(iOS 14.2, *) {
            canStartPictureInPictureAutomaticallyFromInline = true
        }
        updatesNowPlayingInfoCenter = false
        showsPlaybackControls = true
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback, options: [])
        try? AVAudioSession.sharedInstance().setActive(true)

        setupGesturesAndOverlay()
        setupRemoteCommands()
        registerBackgroundObservers()
        loadCurrentItem()
    }

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        UIApplication.shared.isIdleTimerDisabled = true
    }

    override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated)
        UIApplication.shared.isIdleTimerDisabled = false
        toastTimer?.invalidate()
        toastTimer = nil
        if !currentItem.isLive,
           (didSeekInitial || currentItem.startPosition <= 0.02 || currentItem.startPosition >= 0.94),
           let durTime = activePlayer?.currentItem?.duration,
           let cur = activePlayer?.currentTime() {
            let dur = CMTimeGetSeconds(durTime)
            let curSec = CMTimeGetSeconds(cur)
            if dur.isFinite, dur > 0, curSec.isFinite, curSec > 0 {
                let progress = Float(min(max(curSec / dur, 0), 1))
                if progress > 0.005 {
                    onProgressUpdate?(currentItem.itemId, currentItem.episodeId, progress)
                }
            }
        }
    }

    deinit {
        NotificationCenter.default.removeObserver(self)
        for (cmd, token) in remoteTargets { cmd.removeTarget(token) }
        remoteTargets.removeAll()
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
        statusObserver?.invalidate()
        if let obs = timeObserver {
            activePlayer?.removeTimeObserver(obs)
        }
        activePlayer?.pause()
        activePlayer = nil
    }

    private func setupGesturesAndOverlay() {
        toastLabel.font = .systemFont(ofSize: 13, weight: .semibold)
        toastLabel.textColor = .white
        toastLabel.backgroundColor = UIColor.black.withAlphaComponent(0.72)
        toastLabel.layer.cornerRadius = 16
        toastLabel.clipsToBounds = true
        toastLabel.textAlignment = .center
        toastLabel.alpha = 0
        toastLabel.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(toastLabel)

        let safe = view.safeAreaLayoutGuide
        NSLayoutConstraint.activate([
            toastLabel.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            toastLabel.topAnchor.constraint(equalTo: safe.topAnchor, constant: 14),
            toastLabel.heightAnchor.constraint(equalToConstant: 32)
        ])

        guard queue.count > 1 else { return }

        playlistOverlay.translatesAutoresizingMaskIntoConstraints = false
        playlistOverlay.onSelectIndex = { [weak self] idx in
            guard let self = self, idx != self.currentIndex else { return }
            self.currentIndex = idx
            self.loadCurrentItem()
            self.showToast(GlassPlaylistOverlayView.cleanTitle(self.currentItem.title))
        }
        view.addSubview(playlistOverlay)
        NSLayoutConstraint.activate([
            playlistOverlay.topAnchor.constraint(equalTo: view.topAnchor),
            playlistOverlay.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            playlistOverlay.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            playlistOverlay.bottomAnchor.constraint(equalTo: view.bottomAnchor)
        ])

        let swipeUp = UISwipeGestureRecognizer(target: self, action: #selector(handleSwipeUp))
        swipeUp.direction = .up
        swipeUp.delegate = self

        let swipeRight = UISwipeGestureRecognizer(target: self, action: #selector(handleSwipeRight))
        swipeRight.direction = .right
        swipeRight.delegate = self

        let swipeLeft = UISwipeGestureRecognizer(target: self, action: #selector(handleSwipeLeft))
        swipeLeft.direction = .left
        swipeLeft.delegate = self

        view.addGestureRecognizer(swipeUp)
        view.addGestureRecognizer(swipeRight)
        view.addGestureRecognizer(swipeLeft)
    }

    func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith otherGestureRecognizer: UIGestureRecognizer) -> Bool {
        true
    }

    @objc private func handleSwipeUp() {
        guard queue.count > 1, playlistOverlay.isHidden else { return }
        let title = currentItem.isLive ? "Senderliste" : "Wiedergabeliste"
        playlistOverlay.show(queue: queue, currentIndex: currentIndex, title: title)
    }

    @objc private func handleSwipeRight() {
        guard playlistOverlay.isHidden else { return }
        stepItem(-1)
    }

    @objc private func handleSwipeLeft() {
        guard playlistOverlay.isHidden else { return }
        stepItem(1)
    }

    private func stepItem(_ delta: Int) {
        guard queue.count > 1 else { return }
        if currentItem.isLive {
            currentIndex = (currentIndex + delta + queue.count) % queue.count
        } else {
            let next = currentIndex + delta
            guard next >= 0 && next < queue.count else { return }
            currentIndex = next
        }
        loadCurrentItem()
        showToast(GlassPlaylistOverlayView.cleanTitle(currentItem.title))
    }

    private func showToast(_ text: String) {
        toastTimer?.invalidate()
        toastLabel.text = "   \(text)   "
        UIView.animate(withDuration: 0.16) { self.toastLabel.alpha = 1 }
        toastTimer = Timer.scheduledTimer(withTimeInterval: 1.8, repeats: false) { [weak self] _ in
            UIView.animate(withDuration: 0.25) { self?.toastLabel.alpha = 0 }
        }
    }

    private func loadCurrentItem() {
        let item = currentItem
        statusObserver?.invalidate()
        statusObserver = nil
        didSeekInitial = false

        let headers = ["User-Agent": "VLC/3.0.20 LibVLC/3.0.20"]
        let asset = AVURLAsset(url: item.url, options: ["AVURLAssetHTTPHeaderFieldsKey": headers])
        let playerItem = AVPlayerItem(asset: asset)

        if let existing = activePlayer {
            existing.replaceCurrentItem(with: playerItem)
        } else {
            let avPlayer = AVPlayer(playerItem: playerItem)
            avPlayer.allowsExternalPlayback = true
            avPlayer.usesExternalPlaybackWhileExternalScreenIsActive = true
            activePlayer = avPlayer
            self.player = avPlayer

            let interval = CMTime(seconds: 5, preferredTimescale: 1)
            timeObserver = avPlayer.addPeriodicTimeObserver(forInterval: interval, queue: .main) { [weak self] cur in
                guard let self = self else { return }
                self.refreshNowPlaying()
                guard !self.currentItem.isLive,
                      (self.didSeekInitial || self.currentItem.startPosition <= 0.02 || self.currentItem.startPosition >= 0.94),
                      let durTime = self.activePlayer?.currentItem?.duration else { return }
                let dur = CMTimeGetSeconds(durTime)
                let curSec = CMTimeGetSeconds(cur)
                guard dur.isFinite, dur > 0, curSec.isFinite, curSec > 0 else { return }
                let progress = Float(min(max(curSec / dur, 0), 1))
                if progress > 0.005 {
                    self.onProgressUpdate?(self.currentItem.itemId, self.currentItem.episodeId, progress)
                }
            }
        }

        if !item.isLive {
            statusObserver = playerItem.observe(\.status, options: [.new]) { [weak self] pi, _ in
                guard let self = self, !self.didSeekInitial, pi.status == .readyToPlay else { return }
                let dur = CMTimeGetSeconds(pi.duration)
                if dur.isFinite, dur > 0, self.currentItem.startPosition > 0.02, self.currentItem.startPosition < 0.94 {
                    self.didSeekInitial = true
                    let target = CMTime(seconds: dur * Double(self.currentItem.startPosition), preferredTimescale: 600)
                    self.activePlayer?.seek(to: target)
                }
            }
        }

        activePlayer?.play()
        refreshNowPlaying()
    }

    // MARK: - Background Playback & Bluetooth Remote Control

    private func registerBackgroundObservers() {
        let nc = NotificationCenter.default
        nc.addObserver(self, selector: #selector(didEnterBg), name: UIApplication.didEnterBackgroundNotification, object: nil)
        nc.addObserver(self, selector: #selector(willEnterFg), name: UIApplication.willEnterForegroundNotification, object: nil)
        nc.addObserver(self, selector: #selector(audioRouteChanged(_:)), name: AVAudioSession.routeChangeNotification, object: nil)
    }

    @objc private func didEnterBg() {
        guard let p = activePlayer else { return }
        wasPlayingBeforeBackground = (p.rate > 0)
        // Detach player from AVPlayerViewController only when PiP is not active so iOS does not cancel PiP
        if !isPiPActive {
            self.player = nil
        }
        try? AVAudioSession.sharedInstance().setActive(true)
        if wasPlayingBeforeBackground && p.rate == 0 {
            p.play()
        }
        refreshNowPlaying()
    }

    @objc private func willEnterFg() {
        if self.player == nil {
            self.player = activePlayer
        }
        refreshNowPlaying()
    }

    func playerViewControllerWillStartPictureInPicture(_ playerViewController: AVPlayerViewController) {
        isPiPActive = true
    }

    func playerViewControllerDidStopPictureInPicture(_ playerViewController: AVPlayerViewController) {
        isPiPActive = false
        if self.player == nil {
            self.player = activePlayer
        }
    }

    @objc private func audioRouteChanged(_ note: Notification) {
        guard let raw = note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt,
              AVAudioSession.RouteChangeReason(rawValue: raw) == .oldDeviceUnavailable else { return }
        DispatchQueue.main.async { [weak self] in
            self?.activePlayer?.pause()
            self?.refreshNowPlaying()
        }
    }

    private func setupRemoteCommands() {
        let cc = MPRemoteCommandCenter.shared()
        func bind(_ cmd: MPRemoteCommand, _ action: @escaping () -> Void) {
            cmd.isEnabled = true
            let token = cmd.addTarget { _ in
                DispatchQueue.main.async { action() }
                return .success
            }
            remoteTargets.append((cmd, token))
        }
        bind(cc.playCommand) { [weak self] in
            self?.activePlayer?.play()
            self?.refreshNowPlaying()
        }
        bind(cc.pauseCommand) { [weak self] in
            self?.activePlayer?.pause()
            self?.refreshNowPlaying()
        }
        bind(cc.togglePlayPauseCommand) { [weak self] in
            guard let p = self?.activePlayer else { return }
            if p.rate > 0 { p.pause() } else { p.play() }
            self?.refreshNowPlaying()
        }
        bind(cc.nextTrackCommand) { [weak self] in
            guard let self = self, self.queue.count > 1 else { return }
            self.currentIndex = (self.currentIndex + 1) % self.queue.count
            self.loadCurrentItem()
        }
        bind(cc.previousTrackCommand) { [weak self] in
            guard let self = self, self.queue.count > 1 else { return }
            self.currentIndex = (self.currentIndex - 1 + self.queue.count) % self.queue.count
            self.loadCurrentItem()
        }
    }

    private func refreshNowPlaying() {
        guard let p = activePlayer else { return }
        let item = currentItem
        let isPlaying = p.rate > 0
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: GlassPlaylistOverlayView.cleanTitle(item.title),
            MPNowPlayingInfoPropertyIsLiveStream: item.isLive,
            MPNowPlayingInfoPropertyPlaybackRate: isPlaying ? Double(p.rate) : 0.0,
            MPNowPlayingInfoPropertyDefaultPlaybackRate: 1.0
        ]
        if !item.subtitle.isEmpty { info[MPMediaItemPropertyArtist] = item.subtitle }
        if !item.isLive, let cur = p.currentItem {
            let elapsed = CMTimeGetSeconds(p.currentTime())
            let total = CMTimeGetSeconds(cur.duration)
            if elapsed.isFinite && elapsed >= 0 { info[MPNowPlayingInfoPropertyElapsedPlaybackTime] = elapsed }
            if total.isFinite && total > 0 { info[MPMediaItemPropertyPlaybackDuration] = total }
        }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
        MPNowPlayingInfoCenter.default().playbackState = isPlaying ? .playing : .paused
    }
}

// MARK: - YouTube Direct Trailer Video Resolver

private enum YouTubeTrailerResolver {
    static func extractVideoId(from url: URL) -> String? {
        let host = url.host?.lowercased() ?? ""
        if host.contains("youtu.be") {
            let candidate = url.pathComponents.dropFirst().first ?? ""
            return candidate.count == 11 ? candidate : nil
        }
        if host.contains("youtube.com") || host.contains("youtube-nocookie.com") {
            if let comps = URLComponents(url: url, resolvingAgainstBaseURL: false),
               let v = comps.queryItems?.first(where: { $0.name == "v" })?.value,
               v.count == 11 {
                return v
            }
            let parts = url.pathComponents
            if let idx = parts.firstIndex(where: { $0 == "embed" || $0 == "shorts" || $0 == "v" }),
               parts.count > idx + 1 {
                let candidate = parts[idx + 1]
                return candidate.count == 11 ? candidate : nil
            }
        }
        return nil
    }

    static func resolveDirectStream(from url: URL, completion: @escaping (URL?) -> Void) {
        guard let videoId = extractVideoId(from: url) else {
            completion(nil)
            return
        }
        resolveWithClient(
            videoId: videoId,
            clientName: "IOS",
            clientVersion: "19.29.1",
            userAgent: "com.google.ios.youtube/19.29.1 (iPhone16,2; U; CPU iOS 17_5_1 like Mac OS X)"
        ) { iosUrl in
            if let iosUrl {
                completion(iosUrl)
                return
            }
            resolveWithClient(
                videoId: videoId,
                clientName: "ANDROID",
                clientVersion: "19.29.37",
                userAgent: "com.google.android.youtube/19.29.37 (Linux; U; Android 14)"
            ) { androidUrl in
                completion(androidUrl)
            }
        }
    }

    private static func resolveWithClient(
        videoId: String,
        clientName: String,
        clientVersion: String,
        userAgent: String,
        completion: @escaping (URL?) -> Void
    ) {
        guard let apiUrl = URL(string: "https://www.youtube.com/youtubei/v1/player?prettyPrint=false") else {
            completion(nil)
            return
        }
        var req = URLRequest(url: apiUrl)
        req.httpMethod = "POST"
        req.timeoutInterval = 7
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue(userAgent, forHTTPHeaderField: "User-Agent")
        let payload: [String: Any] = [
            "videoId": videoId,
            "context": [
                "client": [
                    "clientName": clientName,
                    "clientVersion": clientVersion,
                    "hl": "de",
                    "gl": "DE"
                ]
            ]
        ]
        req.httpBody = try? JSONSerialization.data(withJSONObject: payload)

        URLSession.shared.dataTask(with: req) { data, _, _ in
            guard let data = data,
                  let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                  let streaming = root["streamingData"] as? [String: Any] else {
                completion(nil)
                return
            }
            if let hlsStr = streaming["hlsManifestUrl"] as? String,
               let hlsUrl = URL(string: hlsStr) {
                completion(hlsUrl)
                return
            }
            if let formats = streaming["formats"] as? [[String: Any]] {
                let sorted = formats.sorted {
                    (($0["height"] as? Int) ?? 0) > (($1["height"] as? Int) ?? 0)
                }
                for fmt in sorted {
                    if let urlStr = fmt["url"] as? String, let mp4Url = URL(string: urlStr) {
                        completion(mp4Url)
                        return
                    }
                }
            }
            completion(nil)
        }.resume()
    }
}

// MARK: - Offline Download Manager

private struct OfflineDownloadRecord: Codable {
    let id: String
    let title: String
    let posterUrl: String
    let type: String
    let genre: String
    let subtitle: String
    let fileName: String
    let status: String // "downloading" | "completed" | "failed"
    var progress: Double
    var bytesWritten: Int64
    var totalBytes: Int64
    var error: String?
    var customLocalUrl: String?

    var localUrl: String {
        if let customLocalUrl, !customLocalUrl.isEmpty { return customLocalUrl }
        let dir = OfflineDownloadManager.downloadsDirectory
        return dir.appendingPathComponent(fileName).absoluteString
    }

    func toDict() -> [String: Any] {
        var d: [String: Any] = [
            "id": id,
            "title": title,
            "posterUrl": posterUrl,
            "type": type,
            "genre": genre,
            "subtitle": subtitle,
            "fileName": fileName,
            "localUrl": localUrl,
            "status": status,
            "progress": progress,
            "bytesWritten": bytesWritten,
            "totalBytes": totalBytes
        ]
        if let error = error { d["error"] = error }
        return d
    }
}

private final class OfflineDownloadManager: NSObject, URLSessionDownloadDelegate, AVAssetDownloadDelegate {
    static var downloadsDirectory: URL {
        let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
        let dir = docs.appendingPathComponent("TiViDownloads", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    private var indexUrl: URL {
        Self.downloadsDirectory.appendingPathComponent("index.json")
    }

    private let lock = NSLock()
    private var records: [String: OfflineDownloadRecord] = [:]
    private var activeTasks: [Int: String] = [:] // taskIdentifier -> record.id
    private var tasksById: [String: URLSessionTask] = [:]
    private var lastNotifyTime: Date = .distantPast

    private lazy var session: URLSession = {
        let cfg = URLSessionConfiguration.default
        cfg.waitsForConnectivity = true
        return URLSession(configuration: cfg, delegate: self, delegateQueue: nil)
    }()

    private lazy var hlsSession: AVAssetDownloadURLSession = {
        let cfg = URLSessionConfiguration.background(withIdentifier: "com.tivi.hls.downloads")
        cfg.waitsForConnectivity = true
        return AVAssetDownloadURLSession(configuration: cfg, assetDownloadDelegate: self, delegateQueue: nil)
    }()

    var onUpdate: ((String) -> Void)?

    override init() {
        super.init()
        loadIndex()
    }

    func handle(action: String, body: [String: Any]) {
        switch action {
        case "list":
            notify(force: true)
        case "start":
            guard let id = body["id"] as? String, !id.isEmpty,
                  let urlStr = body["url"] as? String, let url = URL(string: urlStr) else { return }
            let title = (body["title"] as? String) ?? "Download"
            let posterUrl = (body["posterUrl"] as? String) ?? ""
            let type = (body["type"] as? String) ?? "movie"
            let genre = (body["genre"] as? String) ?? ""
            let subtitle = (body["subtitle"] as? String) ?? ""
            let rawExt = ((body["ext"] as? String) ?? url.pathExtension).lowercased()
            let isHls = rawExt == "m3u8" || urlStr.lowercased().contains(".m3u8")
            let ext = isHls ? "movpkg" : (["mp4", "mkv", "mov", "m4v", "ts", "avi"].contains(rawExt) ? rawExt : "mp4")
            startDownload(id: id, url: url, title: title, posterUrl: posterUrl, type: type, genre: genre, subtitle: subtitle, ext: ext, isHls: isHls)
        case "cancel":
            guard let id = body["id"] as? String else { return }
            cancelDownload(id: id)
        case "delete":
            guard let id = body["id"] as? String else { return }
            deleteDownload(id: id)
        default:
            break
        }
    }

    private func safeFileName(id: String, ext: String) -> String {
        let allowed = CharacterSet.alphanumerics.union(CharacterSet(charactersIn: "_-"))
        let cleaned = id.unicodeScalars.map { allowed.contains($0) ? Character($0) : "_" }
        return String(cleaned) + "." + ext
    }

    private func startDownload(
        id: String,
        url: URL,
        title: String,
        posterUrl: String,
        type: String,
        genre: String,
        subtitle: String,
        ext: String,
        isHls: Bool
    ) {
        lock.lock()
        if let existing = records[id], existing.status == "completed" {
            let checkUrl = existing.customLocalUrl.flatMap { URL(string: $0) } ?? Self.downloadsDirectory.appendingPathComponent(existing.fileName)
            if FileManager.default.fileExists(atPath: checkUrl.path) {
                lock.unlock()
                notify(force: true)
                return
            }
        }
        if let oldTask = tasksById[id] {
            oldTask.cancel()
        }
        let fileName = safeFileName(id: id, ext: ext)
        let record = OfflineDownloadRecord(
            id: id,
            title: title,
            posterUrl: posterUrl,
            type: type,
            genre: genre,
            subtitle: subtitle,
            fileName: fileName,
            status: "downloading",
            progress: 0,
            bytesWritten: 0,
            totalBytes: 0,
            error: nil,
            customLocalUrl: nil
        )
        records[id] = record
        let task: URLSessionTask
        if isHls, let hlsTask = hlsSession.makeAssetDownloadTask(
            asset: AVURLAsset(url: url, options: ["AVURLAssetHTTPHeaderFieldsKey": ["User-Agent": "VLC/3.0.20 LibVLC/3.0.20"]]),
            assetTitle: title,
            assetArtworkData: nil,
            options: nil
        ) {
            task = hlsTask
        } else {
            task = session.downloadTask(with: url)
        }
        activeTasks[task.taskIdentifier] = id
        tasksById[id] = task
        saveIndexLocked()
        lock.unlock()

        task.resume()
        notify(force: true)
    }

    private func cancelDownload(id: String) {
        lock.lock()
        if let task = tasksById[id] {
            activeTasks.removeValue(forKey: task.taskIdentifier)
            tasksById.removeValue(forKey: id)
            task.cancel()
        }
        records.removeValue(forKey: id)
        saveIndexLocked()
        lock.unlock()
        notify(force: true)
    }

    private func deleteDownload(id: String) {
        lock.lock()
        if let task = tasksById[id] {
            activeTasks.removeValue(forKey: task.taskIdentifier)
            tasksById.removeValue(forKey: id)
            task.cancel()
        }
        if let rec = records.removeValue(forKey: id) {
            let fileUrl = Self.downloadsDirectory.appendingPathComponent(rec.fileName)
            try? FileManager.default.removeItem(at: fileUrl)
        }
        saveIndexLocked()
        lock.unlock()
        notify(force: true)
    }

    private func loadIndex() {
        guard let data = try? Data(contentsOf: indexUrl),
              let list = try? JSONDecoder().decode([OfflineDownloadRecord].self, from: data) else { return }
        lock.lock()
        for var rec in list {
            let fileUrl = Self.downloadsDirectory.appendingPathComponent(rec.fileName)
            if rec.status == "completed" && FileManager.default.fileExists(atPath: fileUrl.path) {
                records[rec.id] = rec
            } else if rec.status == "downloading" {
                rec = OfflineDownloadRecord(
                    id: rec.id, title: rec.title, posterUrl: rec.posterUrl,
                    type: rec.type, genre: rec.genre, subtitle: rec.subtitle,
                    fileName: rec.fileName, status: "failed", progress: rec.progress,
                    bytesWritten: rec.bytesWritten, totalBytes: rec.totalBytes, error: "Unterbrochen"
                )
                records[rec.id] = rec
            }
        }
        lock.unlock()
    }

    private func saveIndexLocked() {
        let list = Array(records.values)
        if let data = try? JSONEncoder().encode(list) {
            try? data.write(to: indexUrl, options: .atomic)
        }
    }

    private func notify(force: Bool) {
        lock.lock()
        let now = Date()
        if !force && now.timeIntervalSince(lastNotifyTime) < 0.25 {
            lock.unlock()
            return
        }
        lastNotifyTime = now
        let list = Array(records.values).map { $0.toDict() }
        lock.unlock()

        guard let data = try? JSONSerialization.data(withJSONObject: list),
              let json = String(data: data, encoding: .utf8) else { return }
        onUpdate?(json)
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didWriteData bytesWritten: Int64, totalBytesWritten: Int64, totalBytesExpectedToWrite: Int64) {
        lock.lock()
        guard let id = activeTasks[downloadTask.taskIdentifier], var rec = records[id] else {
            lock.unlock()
            return
        }
        rec.bytesWritten = totalBytesWritten
        rec.totalBytes = totalBytesExpectedToWrite
        if totalBytesExpectedToWrite > 0 {
            rec.progress = min(1.0, max(0.0, Double(totalBytesWritten) / Double(totalBytesExpectedToWrite)))
        }
        records[id] = rec
        lock.unlock()
        notify(force: false)
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        lock.lock()
        guard let id = activeTasks[downloadTask.taskIdentifier], let rec = records[id] else {
            lock.unlock()
            return
        }
        let dest = Self.downloadsDirectory.appendingPathComponent(rec.fileName)
        try? FileManager.default.removeItem(at: dest)
        do {
            try FileManager.default.moveItem(at: location, to: dest)
            let attrs = try? FileManager.default.attributesOfItem(atPath: dest.path)
            let size = (attrs?[.size] as? NSNumber)?.int64Value ?? rec.bytesWritten
            records[id] = OfflineDownloadRecord(
                id: rec.id, title: rec.title, posterUrl: rec.posterUrl,
                type: rec.type, genre: rec.genre, subtitle: rec.subtitle,
                fileName: rec.fileName, status: "completed", progress: 1.0,
                bytesWritten: size, totalBytes: size, error: nil
            )
        } catch {
            records[id] = OfflineDownloadRecord(
                id: rec.id, title: rec.title, posterUrl: rec.posterUrl,
                type: rec.type, genre: rec.genre, subtitle: rec.subtitle,
                fileName: rec.fileName, status: "failed", progress: 0,
                bytesWritten: 0, totalBytes: 0, error: error.localizedDescription
            )
        }
        activeTasks.removeValue(forKey: downloadTask.taskIdentifier)
        tasksById.removeValue(forKey: id)
        saveIndexLocked()
        lock.unlock()
        notify(force: true)
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        guard let error = error else { return }
        if (error as NSError).code == NSURLErrorCancelled { return }
        lock.lock()
        guard let id = activeTasks[task.taskIdentifier], let rec = records[id] else {
            lock.unlock()
            return
        }
        records[id] = OfflineDownloadRecord(
            id: rec.id, title: rec.title, posterUrl: rec.posterUrl,
            type: rec.type, genre: rec.genre, subtitle: rec.subtitle,
            fileName: rec.fileName, status: "failed", progress: rec.progress,
            bytesWritten: rec.bytesWritten, totalBytes: rec.totalBytes, error: error.localizedDescription
        )
        activeTasks.removeValue(forKey: task.taskIdentifier)
        tasksById.removeValue(forKey: id)
        saveIndexLocked()
        lock.unlock()
        notify(force: true)
    }

    func urlSession(_ session: URLSession, assetDownloadTask: AVAssetDownloadTask, didFinishDownloadingTo location: URL) {
        lock.lock()
        guard let id = activeTasks[assetDownloadTask.taskIdentifier], let rec = records[id] else {
            lock.unlock()
            return
        }
        records[id] = OfflineDownloadRecord(
            id: rec.id, title: rec.title, posterUrl: rec.posterUrl,
            type: rec.type, genre: rec.genre, subtitle: rec.subtitle,
            fileName: rec.fileName, status: "completed", progress: 1.0,
            bytesWritten: rec.bytesWritten, totalBytes: rec.bytesWritten, error: nil,
            customLocalUrl: location.absoluteString
        )
        activeTasks.removeValue(forKey: assetDownloadTask.taskIdentifier)
        tasksById.removeValue(forKey: id)
        saveIndexLocked()
        lock.unlock()
        notify(force: true)
    }

    func urlSession(_ session: URLSession, assetDownloadTask: AVAssetDownloadTask, didLoad timeRange: CMTimeRange, totalTimeRangesLoaded loadedTimeRanges: [NSValue], timeRangeExpectedToLoad: CMTimeRange) {
        let dur = CMTimeGetSeconds(timeRangeExpectedToLoad.duration)
        guard dur.isFinite && dur > 0 else { return }
        var loaded: Double = 0
        for val in loadedTimeRanges {
            loaded += CMTimeGetSeconds(val.timeRangeValue.duration)
        }
        let prog = min(1.0, max(0.0, loaded / dur))
        lock.lock()
        guard let id = activeTasks[assetDownloadTask.taskIdentifier], var rec = records[id] else {
            lock.unlock()
            return
        }
        rec.progress = prog
        records[id] = rec
        lock.unlock()
        notify(force: false)
    }
}



