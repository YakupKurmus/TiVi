import AVFoundation
import Libmpv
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

/// Custom CAMetalLayer that avoids MoltenVK 1x1 drawableSize flicker & ensures EDR updates run on main thread.
private final class MPVMetalLayer: CAMetalLayer {
    override var drawableSize: CGSize {
        get { super.drawableSize }
        set {
            if Int(newValue.width) > 1 && Int(newValue.height) > 1 {
                super.drawableSize = newValue
            }
        }
    }

    override var wantsExtendedDynamicRangeContent: Bool {
        get { super.wantsExtendedDynamicRangeContent }
        set {
            if Thread.isMainThread {
                super.wantsExtendedDynamicRangeContent = newValue
            } else {
                DispatchQueue.main.sync {
                    super.wantsExtendedDynamicRangeContent = newValue
                }
            }
        }
    }
}

private final class MPVSurfaceView: UIView {
    let metalLayer = MPVMetalLayer()

    override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = .black
        isUserInteractionEnabled = false
        autoresizingMask = [.flexibleWidth, .flexibleHeight]
        metalLayer.contentsScale = UIScreen.main.nativeScale
        metalLayer.framebufferOnly = true
        metalLayer.backgroundColor = UIColor.black.cgColor
        metalLayer.frame = bounds
        layer.addSublayer(metalLayer)
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        let scale = window?.screen.nativeScale ?? UIScreen.main.nativeScale
        metalLayer.contentsScale = scale
        metalLayer.frame = bounds
        let w = bounds.width * scale
        let h = bounds.height * scale
        if w > 1 && h > 1 {
            metalLayer.drawableSize = CGSize(width: w, height: h)
        }
        CATransaction.commit()
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }
}

/// Thin Swift wrapper around libmpv (`MPVKit` with `gpu-next` + `MoltenVK` + `VideoToolbox` hardware decoding).
/// Plays Live TV (`.ts`, `.m3u8`), Movies & Series (`.mkv`, `.mp4`, `.avi`, HEVC, AC3/DTS, ASS/SRT/PGS subtitles).
@MainActor
final class MPVEngine: NSObject {
    let view: UIView
    private let surfaceView = MPVSurfaceView(frame: .zero)
    var onState: ((EngineState) -> Void)?
    var onTick: (() -> Void)?

    private var mpv: OpaquePointer?
    private let eventQueue = DispatchQueue(label: "com.tivi.mpv.events", qos: .userInitiated)
    private(set) var currentTime: TimeInterval = 0
    private(set) var duration: TimeInterval = 0
    private(set) var isPlaying: Bool = false
    private(set) var isSeekable: Bool = false
    private var rateValue: Float = 1.0
    private var muted = false
    private var fillMode = false
    private var isLiveStream = false
    private var isDestroyed = false

    override init() {
        self.view = surfaceView
        super.init()
    }

    deinit {
        let handle = mpv
        mpv = nil
        if let h = handle {
            mpv_set_wakeup_callback(h, nil, nil)
            mpv_terminate_destroy(h)
        }
    }

    // MARK: - Lifecycle

    func open(url: URL, isLive: Bool) {
        isDestroyed = false
        isLiveStream = isLive
        currentTime = 0
        duration = 0
        isPlaying = false
        isSeekable = !isLive

        if mpv == nil {
            guard let ctx = mpv_create() else {
                onState?(.error)
                return
            }
            mpv = ctx

            var layerPtr = Unmanaged.passUnretained(surfaceView.metalLayer).toOpaque()
            mpv_set_option(ctx, "wid", MPV_FORMAT_INT64, &layerPtr)
            mpv_set_option_string(ctx, "vo", "gpu-next")
            mpv_set_option_string(ctx, "gpu-api", "vulkan")
            mpv_set_option_string(ctx, "gpu-context", "moltenvk")
            mpv_set_option_string(ctx, "hwdec", "videotoolbox")
            mpv_set_option_string(ctx, "video-rotate", "no")
            mpv_set_option_string(ctx, "subs-match-os-language", "yes")
            mpv_set_option_string(ctx, "subs-fallback", "yes")
            mpv_set_option_string(ctx, "user-agent", "VLC/3.0.20 LibVLC/3.0.20")
            mpv_set_option_string(ctx, "keep-open", "no")
            mpv_set_option_string(ctx, "cache", "yes")
            mpv_set_option_string(ctx, "network-timeout", "15")

            guard mpv_initialize(ctx) >= 0 else {
                mpv_terminate_destroy(ctx)
                mpv = nil
                onState?(.error)
                return
            }

            mpv_observe_property(ctx, 1, "time-pos", MPV_FORMAT_DOUBLE)
            mpv_observe_property(ctx, 2, "duration", MPV_FORMAT_DOUBLE)
            mpv_observe_property(ctx, 3, "pause", MPV_FORMAT_FLAG)
            mpv_observe_property(ctx, 4, "paused-for-cache", MPV_FORMAT_FLAG)
            mpv_observe_property(ctx, 5, "seekable", MPV_FORMAT_FLAG)

            let weakSelf = UnsafeMutableRawPointer(Unmanaged.passUnretained(self).toOpaque())
            mpv_set_wakeup_callback(ctx, { raw in
                guard let raw = raw else { return }
                let engine = Unmanaged<MPVEngine>.fromOpaque(raw).takeUnretainedValue()
                engine.scheduleEventDrain()
            }, weakSelf)
        }

        if let ctx = mpv {
            mpv_set_property_string(ctx, "demuxer-max-bytes", isLive ? "32MiB" : "80MiB")
            mpv_set_property_string(ctx, "demuxer-readahead-secs", isLive ? "5" : "20")
            mpv_set_property_string(ctx, "pause", "no")
        }

        setFlag("mute", muted)
        setDouble("panscan", fillMode ? 1.0 : 0.0)
        setDouble("speed", isLive ? 1.0 : Double(rateValue))

        onState?(.opening)
        command("loadfile", args: [url.absoluteString, "replace"])
    }

    func stop() {
        isDestroyed = true
        isPlaying = false
        guard let ctx = mpv else { return }
        mpv = nil
        mpv_set_wakeup_callback(ctx, nil, nil)
        mpv_terminate_destroy(ctx)
    }

    // MARK: - Background / Foreground

    func handleEnterBackground() {
        guard let ctx = mpv else { return }
        // Disable video decoding/rendering in background so Metal does not crash & audio keeps playing
        mpv_set_property_string(ctx, "vid", "no")
    }

    func handleEnterForeground() {
        guard let ctx = mpv else { return }
        mpv_set_property_string(ctx, "vid", "auto")
    }

    // MARK: - Transport

    func play() {
        setFlag("pause", false)
    }

    func pause() {
        setFlag("pause", true)
    }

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
        command("seek", args: [String(format: "%.3f", target), "absolute"])
    }

    func jump(by delta: TimeInterval) {
        command("seek", args: [String(format: "%.3f", delta), "relative"])
    }

    // MARK: - Settings

    var rate: Float {
        get { rateValue }
        set {
            rateValue = newValue
            setDouble("speed", Double(newValue))
        }
    }

    var isMuted: Bool {
        get { muted }
        set {
            muted = newValue
            setFlag("mute", newValue)
        }
    }

    func setFill(_ fill: Bool) {
        fillMode = fill
        setDouble("panscan", fill ? 1.0 : 0.0)
    }

    // MARK: - Tracks

    func audioTracks() -> [EngineTrack] { readTracks(type: "audio") }
    func subtitleTracks() -> [EngineTrack] { readTracks(type: "sub") }

    private func readTracks(type: String) -> [EngineTrack] {
        guard let ctx = mpv else { return [] }
        var count: Int64 = 0
        mpv_get_property(ctx, "track-list/count", MPV_FORMAT_INT64, &count)
        var result: [EngineTrack] = []
        for i in 0..<Int(count) {
            guard getString("track-list/\(i)/type") == type else { continue }
            var tid: Int64 = 0
            mpv_get_property(ctx, "track-list/\(i)/id", MPV_FORMAT_INT64, &tid)
            var sel: Int64 = 0
            mpv_get_property(ctx, "track-list/\(i)/selected", MPV_FORMAT_FLAG, &sel)
            let title = getString("track-list/\(i)/title") ?? ""
            let lang = getString("track-list/\(i)/lang") ?? ""
            let label = [title, lang].filter { !$0.isEmpty }.joined(separator: " · ")
            result.append(EngineTrack(id: Int(tid), name: label.isEmpty ? "Spur \(tid)" : label, selected: sel > 0))
        }
        return result
    }

    func selectAudio(_ id: Int) {
        setInt64("aid", Int64(id))
    }

    func selectSubtitle(_ id: Int) {
        setInt64("sid", Int64(id))
    }

    func disableSubtitles() {
        guard let ctx = mpv else { return }
        mpv_set_property_string(ctx, "sid", "no")
    }

    // MARK: - Event Loop & Helpers

    private nonisolated func scheduleEventDrain() {
        eventQueue.async { [weak self] in
            Task { @MainActor in
                self?.drainEvents()
            }
        }
    }

    private func drainEvents() {
        guard !isDestroyed, let ctx = mpv else { return }
        while let ev = mpv_wait_event(ctx, 0) {
            let eid = ev.pointee.event_id
            if eid == MPV_EVENT_NONE { break }

            switch eid {
            case MPV_EVENT_START_FILE:
                onState?(.opening)
            case MPV_EVENT_FILE_LOADED:
                isPlaying = true
                onState?(.playing)
            case MPV_EVENT_END_FILE:
                if let endPtr = UnsafePointer<mpv_event_end_file>(OpaquePointer(ev.pointee.data)) {
                    let reason = endPtr.pointee.reason
                    if reason == MPV_END_FILE_REASON_ERROR {
                        isPlaying = false
                        onState?(.error)
                    } else if reason == MPV_END_FILE_REASON_EOF {
                        isPlaying = false
                        onState?(.ended)
                    }
                }
            case MPV_EVENT_PROPERTY_CHANGE:
                if let prop = UnsafePointer<mpv_event_property>(OpaquePointer(ev.pointee.data))?.pointee {
                    let name = String(cString: prop.name)
                    switch name {
                    case "time-pos":
                        if prop.format == MPV_FORMAT_DOUBLE, let val = UnsafePointer<Double>(OpaquePointer(prop.data))?.pointee, val.isFinite {
                            currentTime = val
                            onTick?()
                        }
                    case "duration":
                        if prop.format == MPV_FORMAT_DOUBLE, let val = UnsafePointer<Double>(OpaquePointer(prop.data))?.pointee, val.isFinite {
                            duration = val
                        }
                    case "pause":
                        if prop.format == MPV_FORMAT_FLAG, let flag = UnsafePointer<Int32>(OpaquePointer(prop.data))?.pointee {
                            isPlaying = (flag == 0)
                            onState?(isPlaying ? .playing : .paused)
                        }
                    case "paused-for-cache":
                        if prop.format == MPV_FORMAT_FLAG, let flag = UnsafePointer<Int32>(OpaquePointer(prop.data))?.pointee, flag != 0 {
                            onState?(.opening)
                        }
                    case "seekable":
                        if prop.format == MPV_FORMAT_FLAG, let flag = UnsafePointer<Int32>(OpaquePointer(prop.data))?.pointee {
                            isSeekable = (flag != 0)
                        }
                    default:
                        break
                    }
                }
            case MPV_EVENT_SHUTDOWN:
                isDestroyed = true
                return
            default:
                break
            }
        }
    }

    private func command(_ cmd: String, args: [String]) {
        guard let ctx = mpv else { return }
        var all: [String?] = [cmd] + args + [nil]
        var cargs = all.map { $0.flatMap { UnsafePointer<CChar>(strdup($0)) } }
        defer {
            for ptr in cargs where ptr != nil {
                free(UnsafeMutablePointer(mutating: ptr!))
            }
        }
        mpv_command_async(ctx, 0, &cargs)
    }

    private func setFlag(_ name: String, _ val: Bool) {
        guard let ctx = mpv else { return }
        var v: Int32 = val ? 1 : 0
        mpv_set_property_async(ctx, 0, name, MPV_FORMAT_FLAG, &v)
    }

    private func setDouble(_ name: String, _ val: Double) {
        guard let ctx = mpv else { return }
        var v = val
        mpv_set_property_async(ctx, 0, name, MPV_FORMAT_DOUBLE, &v)
    }

    private func setInt64(_ name: String, _ val: Int64) {
        guard let ctx = mpv else { return }
        var v = val
        mpv_set_property_async(ctx, 0, name, MPV_FORMAT_INT64, &v)
    }

    private func getString(_ name: String) -> String? {
        guard let ctx = mpv, let cstr = mpv_get_property_string(ctx, name) else { return nil }
        let s = String(cString: cstr)
        mpv_free(cstr)
        return s
    }
}
