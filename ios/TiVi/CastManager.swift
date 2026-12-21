import Foundation
import GoogleCast
import UIKit

/// Manages Google Cast (Chromecast) initialization, cast button creation, and media handoff.
@MainActor
final class CastManager: NSObject, GCKSessionManagerListener {
    static let shared = CastManager()

    var onCastStarted: (() -> Void)?
    var onCastEnded: ((TimeInterval) -> Void)?

    private var isConfigured = false
    private var lastCastPosition: TimeInterval = 0

    func configureIfNeeded() {
        guard !isConfigured else { return }
        isConfigured = true
        let criteria = GCKDiscoveryCriteria(applicationID: kGCKDefaultMediaReceiverApplicationID)
        let options = GCKCastOptions(discoveryCriteria: criteria)
        options.physicalVolumeButtonsWillControlDeviceVolume = true
        options.suspendSessionsWhenBackgrounded = false
        GCKCastContext.setSharedInstanceWith(options)
        GCKCastContext.sharedInstance().sessionManager.add(self)
    }

    func makeCastButton() -> GCKUICastButton {
        configureIfNeeded()
        let btn = GCKUICastButton(frame: CGRect(x: 0, y: 0, width: 32, height: 32))
        btn.tintColor = .white
        btn.backgroundColor = UIColor.white.withAlphaComponent(0.14)
        btn.layer.cornerRadius = 16
        btn.clipsToBounds = true
        return btn
    }

    var isCasting: Bool {
        guard isConfigured else { return false }
        return GCKCastContext.sharedInstance().sessionManager.hasConnectedCastSession()
    }

    func castMedia(url: URL, title: String, subtitle: String, isLive: Bool, startTime: TimeInterval) {
        configureIfNeeded()
        guard let session = GCKCastContext.sharedInstance().sessionManager.currentCastSession,
              let remoteClient = session.remoteMediaClient else { return }

        let metadata = GCKMediaMetadata(metadataType: .movie)
        metadata.setString(title, forKey: kGCKMetadataKeyTitle)
        if !subtitle.isEmpty {
            metadata.setString(subtitle, forKey: kGCKMetadataKeySubtitle)
        }

        let builder = GCKMediaInformationBuilder(contentURL: url)
        builder.streamType = isLive ? .live : .buffered
        builder.contentType = Self.mimeType(for: url, isLive: isLive)
        builder.metadata = metadata
        let mediaInfo = builder.build()

        let loadOptions = GCKMediaLoadOptions()
        loadOptions.autoplay = true
        loadOptions.playPosition = isLive ? 0 : max(0, startTime)
        remoteClient.loadMedia(mediaInfo, with: loadOptions)
    }

    private static func mimeType(for url: URL, isLive: Bool) -> String {
        let ext = url.pathExtension.lowercased()
        switch ext {
        case "m3u8": return "application/x-mpegurl"
        case "mp4", "m4v": return "video/mp4"
        case "webm": return "video/webm"
        case "mkv": return "video/x-matroska"
        case "ts": return "video/mp2t"
        default: return isLive ? "application/x-mpegurl" : "video/mp4"
        }
    }

    // MARK: - GCKSessionManagerListener

    nonisolated func sessionManager(_ sessionManager: GCKSessionManager, didStart session: GCKSession) {
        Task { @MainActor in
            self.onCastStarted?()
        }
    }

    nonisolated func sessionManager(_ sessionManager: GCKSessionManager, didResumeSession session: GCKSession) {
        Task { @MainActor in
            self.onCastStarted?()
        }
    }

    nonisolated func sessionManager(_ sessionManager: GCKSessionManager, willEnd session: GCKSession) {
        let pos = session.remoteMediaClient?.approximateStreamPosition() ?? 0
        Task { @MainActor in
            self.lastCastPosition = pos
        }
    }

    nonisolated func sessionManager(_ sessionManager: GCKSessionManager, didEnd session: GCKSession, withError error: Error?) {
        Task { @MainActor in
            let pos = self.lastCastPosition
            self.lastCastPosition = 0
            self.onCastEnded?(pos)
        }
    }
}
