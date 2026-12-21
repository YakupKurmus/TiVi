import AVFoundation
import KSPlayer
import UIKit

enum EngineState {
    case opening
    case playing
    case paused
    case ended
    case error
}

struct EngineTrack {
    let id: Int
    let name: String
    let selected: Bool
}

/// Hybrid KSPlayer engine for iOS:
/// - `KSAVPlayer` (native AVPlayer) for HLS (`.m3u8`) and MP4/MOV → true native Video AirPlay, PiP & low-power background audio.
/// - `KSMEPlayer` (FFmpeg + Metal renderer) automatically for MKV, AVI, MPEG-TS (`.ts`), AC3/EAC3/DTS & fallback.
@MainActor
final class KSEngine: NSObject, KSPlayerLayerDelegate {
    let view = UIView()
    var onState: ((EngineState) -> Void)?
    var onTick: (() -> Void)?

    private var layer: KSPlayerLayer?
    private(set) var currentTime: TimeInterval = 0
    private(set) var duration: TimeInterval = 0
    private var rateValue: Float = 1.0
    private var muted = false
    private var fillMode = false
    private static var didConfigure = false

    override init() {
        super.init()
        view.backgroundColor = .black
        view.isUserInteractionEnabled = false
        Self.configureOnce()
    }

    private static func configureOnce() {
        guard !didConfigure else { return }
        didConfigure = true
        KSOptions.firstPlayerType = KSAVPlayer.self
        KSOptions.secondPlayerType = KSMEPlayer.self
        KSOptions.isAutoPlay = true
        KSOptions.hardwareDecode = true
        KSOptions.canStartPictureInPictureAutomaticallyFromInline = true
    }

    // MARK: - Lifecycle

    func open(url: URL, isLive: Bool) {
        stop()
        currentTime = 0
        duration = 0

        let ext = url.pathExtension.lowercased()
        let forceMetalFFmpeg = ["mkv", "avi", "ts", "flv", "wmv", "divx", "mpeg", "mpg"].contains(ext)
        KSOptions.firstPlayerType = forceMetalFFmpeg ? KSMEPlayer.self : KSAVPlayer.self
        KSOptions.secondPlayerType = forceMetalFFmpeg ? KSAVPlayer.self : KSMEPlayer.self

        let options = KSOptions()
        options.registerRemoteControll = false // Managed centrally by NativePlayerViewController (Bluetooth / Lock Screen)
        options.userAgent = "VLC/3.0.20 LibVLC/3.0.20"
        options.startPlayRate = rateValue
        options.isAccurateSeek = false
        if isLive {
            options.isSecondOpen = true
        }

        let l = KSPlayerLayer(url: url, options: options, delegate: self)
        layer = l
        attachPlayerView(l)
        l.player.allowsExternalPlayback = true
        l.player.usesExternalPlaybackWhileExternalScreenIsActive = true
        l.player.isMuted = muted
        applyContentMode()
    }

    private func attachPlayerView(_ l: KSPlayerLayer) {
        guard let v = l.player.view else { return }
        v.frame = view.bounds
        v.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        v.isUserInteractionEnabled = false
        view.addSubview(v)
    }

    func stop() {
        layer?.delegate = nil
        layer?.stop()
        layer?.player.view?.removeFromSuperview()
        layer = nil
    }

    // MARK: - Background / Foreground

    func handleEnterBackground() {
        layer?.player.enterBackground()
    }

    func handleEnterForeground() {
        layer?.player.enterForeground()
        if let l = layer, l.player.view?.superview == nil {
            attachPlayerView(l)
        }
    }

    // MARK: - Transport

    func play() { layer?.play() }
    func pause() { layer?.pause() }

    var isPlaying: Bool {
        guard let l = layer else { return false }
        return l.state.isPlaying || l.player.isPlaying
    }

    var isSeekable: Bool { layer?.player.seekable ?? false }
    var timeMs: Int32 { Int32(max(0, min(currentTime * 1000.0, Double(Int32.max)))) }
    var lengthMs: Int32 { Int32(max(0, min(duration * 1000.0, Double(Int32.max)))) }

    var position: Float {
        get { duration > 0 ? Float(min(max(currentTime / duration, 0), 1)) : 0 }
        set { seek(toSeconds: Double(newValue) * duration) }
    }

    func seek(toSeconds t: TimeInterval) {
        guard duration > 0 || t == 0 else { return }
        let target = max(0, duration > 0 ? min(t, duration) : t)
        currentTime = target
        layer?.seek(time: target, autoPlay: true) { _ in }
    }

    func jump(by delta: TimeInterval) {
        seek(toSeconds: currentTime + delta)
    }

    // MARK: - Settings

    var rate: Float {
        get { rateValue }
        set {
            rateValue = newValue
            layer?.player.playbackRate = newValue
        }
    }

    var isMuted: Bool {
        get { muted }
        set {
            muted = newValue
            layer?.player.isMuted = newValue
        }
    }

    func setFill(_ fill: Bool) {
        fillMode = fill
        applyContentMode()
    }

    private func applyContentMode() {
        layer?.player.contentMode = fillMode ? .scaleAspectFill : .scaleAspectFit
    }

    // MARK: - Tracks

    func audioTracks() -> [EngineTrack] { tracks(.audio) }
    func subtitleTracks() -> [EngineTrack] { tracks(.subtitle) }

    private func tracks(_ type: AVMediaType) -> [EngineTrack] {
        guard let p = layer?.player else { return [] }
        return p.tracks(mediaType: type).enumerated().map { idx, t in
            EngineTrack(id: idx, name: t.name.isEmpty ? "Spur \(idx + 1)" : t.name, selected: t.isEnabled)
        }
    }

    func selectAudio(_ id: Int) { select(.audio, id) }
    func selectSubtitle(_ id: Int) { select(.subtitle, id) }

    func disableSubtitles() {
        guard let p = layer?.player else { return }
        for t in p.tracks(mediaType: .subtitle) { t.isEnabled = false }
    }

    private func select(_ type: AVMediaType, _ id: Int) {
        guard let p = layer?.player else { return }
        let all = p.tracks(mediaType: type)
        guard id >= 0, id < all.count else { return }
        p.select(track: all[id])
    }

    // MARK: - KSPlayerLayerDelegate

    func player(layer: KSPlayerLayer, state: KSPlayerState) {
        // Ensure Metal/AVPlayer fallback view is attached if KSPlayer switched engines internally
        if let v = layer.player.view, v.superview !== view {
            v.frame = view.bounds
            v.autoresizingMask = [.flexibleWidth, .flexibleHeight]
            v.isUserInteractionEnabled = false
            view.addSubview(v)
        }
        layer.player.allowsExternalPlayback = true
        layer.player.usesExternalPlaybackWhileExternalScreenIsActive = true

        switch state {
        case .initialized, .preparing, .buffering:
            onState?(.opening)
        case .readyToPlay, .bufferFinished:
            onState?(.playing)
        case .paused:
            onState?(.paused)
        case .playedToTheEnd:
            onState?(.ended)
        case .error:
            onState?(.error)
        }
    }

    func player(layer: KSPlayerLayer, currentTime: TimeInterval, totalTime: TimeInterval) {
        if currentTime.isFinite { self.currentTime = currentTime }
        if totalTime.isFinite { self.duration = totalTime }
        onTick?()
    }

    func player(layer: KSPlayerLayer, finish error: Error?) {
        if error != nil { onState?(.error) }
    }

    func player(layer: KSPlayerLayer, bufferedCount: Int, consumeTime: TimeInterval) {}
}
