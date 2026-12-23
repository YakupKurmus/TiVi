import AVFoundation
import AVKit
import GLKit
import Libmpv
import OpenGLES
import UIKit

@MainActor
protocol PlayerEngine: AnyObject {
    var view: UIView { get }
    var onState: ((EngineState) -> Void)? { get set }
    var onTick: (() -> Void)? { get set }
    var currentTime: TimeInterval { get }
    var duration: TimeInterval { get }
    var isPlaying: Bool { get }
    var isSeekable: Bool { get }
    var timeMs: Int32 { get }
    var lengthMs: Int32 { get }
    var position: Float { get set }
    var rate: Float { get set }
    var isMuted: Bool { get set }
    var supportsPiP: Bool { get }

    func open(url: URL, isLive: Bool)
    func stop()
    func play()
    func pause()
    func seek(toSeconds t: TimeInterval)
    func jump(by delta: TimeInterval)
    func setFill(_ fill: Bool)
    func audioTracks() -> [EngineTrack]
    func subtitleTracks() -> [EngineTrack]
    func selectAudio(_ id: Int)
    func selectSubtitle(_ id: Int)
    func disableSubtitles()
    func handleEnterBackground()
    func handleEnterForeground()
    func forceRedraw()
    func startPiP()
}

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

private final class MPVGLView: GLKView {
    var onLayout: (() -> Void)?
    private var lastLayoutSize: CGSize = .zero

    override init(frame: CGRect, context: EAGLContext) {
        super.init(frame: frame, context: context)
        backgroundColor = .black
        isUserInteractionEnabled = false
        autoresizingMask = [.flexibleWidth, .flexibleHeight]
        contentScaleFactor = min(UIScreen.main.scale, 2.0)
        enableSetNeedsDisplay = false
        drawableColorFormat = .RGBA8888
        drawableDepthFormat = .formatNone
        drawableStencilFormat = .formatNone
        drawableMultisample = .multisampleNone
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        if bounds.size != lastLayoutSize {
            lastLayoutSize = bounds.size
            onLayout?()
        }
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }
}

/// Thin Swift wrapper around libmpv (`MPVKit` with `vo=libmpv` + `GLKView` OpenGL ES 2.0 + `VideoToolbox` NV12).
/// Renders directly into `GLKView`'s current `drawableWidth × drawableHeight` so portrait, landscape,
/// and fullscreen transitions always fill 100% of the viewport with accurate colors.
@MainActor
final class MPVEngine: NSObject, GLKViewDelegate, PlayerEngine {
    var supportsPiP: Bool { false }
    func startPiP() {}
    let view: UIView
    private let glContext: EAGLContext
    private let glView: MPVGLView
    var onState: ((EngineState) -> Void)?
    var onTick: (() -> Void)?

    private var mpv: OpaquePointer?
    private var mpvGL: OpaquePointer?
    private nonisolated let pendingFlags = MPVPendingFlags()
    private(set) var currentTime: TimeInterval = 0
    private(set) var duration: TimeInterval = 0
    private(set) var isPlaying: Bool = false
    private(set) var isSeekable: Bool = false
    private var rateValue: Float = 1.0
    private var muted = false
    private var fillMode = false
    private var isLiveStream = false
    private var isDestroyed = false
    private var isInBackground = false

    override init() {
        let ctx = EAGLContext(api: .openGLES2)!
        let gv = MPVGLView(frame: .zero, context: ctx)
        self.glContext = ctx
        self.glView = gv
        self.view = gv
        super.init()
        gv.delegate = self
        gv.onLayout = { [weak self] in
            self?.forceRedraw()
        }
        let nc = NotificationCenter.default
        nc.addObserver(self, selector: #selector(onDidEnterBackground), name: UIApplication.didEnterBackgroundNotification, object: nil)
        nc.addObserver(self, selector: #selector(onDidBecomeActive), name: UIApplication.willEnterForegroundNotification, object: nil)
        nc.addObserver(self, selector: #selector(onDidBecomeActive), name: UIApplication.didBecomeActiveNotification, object: nil)
    }

    func forceRedraw() {
        guard !isInBackground, !isDestroyed, mpvGL != nil else { return }
        guard UIApplication.shared.applicationState != .background else { return }
        if glView.bounds.width > 1 && glView.bounds.height > 1 {
            glView.display()
        }
    }

    deinit {
        NotificationCenter.default.removeObserver(self)
        let gl = mpvGL
        let handle = mpv
        mpvGL = nil
        mpv = nil
        if let gl {
            EAGLContext.setCurrent(glContext)
            mpv_render_context_set_update_callback(gl, nil, nil)
            mpv_render_context_free(gl)
        }
        if let handle {
            mpv_set_wakeup_callback(handle, nil, nil)
            mpv_terminate_destroy(handle)
        }
    }

    @objc private func onDidEnterBackground() {
        handleEnterBackground()
    }

    @objc private func onDidBecomeActive() {
        handleEnterForeground()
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

            mpv_set_option_string(ctx, "vo", "libmpv")
            mpv_set_option_string(ctx, "hwdec", "videotoolbox")
            mpv_set_option_string(ctx, "hwdec-image-format", "nv12")
            mpv_set_option_string(ctx, "framedrop", "vo")
            mpv_set_option_string(ctx, "vd-lavc-threads", "4")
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

            EAGLContext.setCurrent(glContext)
            let api = UnsafeMutableRawPointer(mutating: (MPV_RENDER_API_TYPE_OPENGL as NSString).utf8String)
            var initParams = mpv_opengl_init_params(
                get_proc_address: { ctx, name in
                    MPVEngine.getProcAddress(ctx, name)
                },
                get_proc_address_ctx: nil
            )

            var renderCtx: OpaquePointer?
            let renderStatus: CInt = withUnsafeMutablePointer(to: &initParams) { initPtr in
                var params = [
                    mpv_render_param(type: MPV_RENDER_PARAM_API_TYPE, data: api),
                    mpv_render_param(type: MPV_RENDER_PARAM_OPENGL_INIT_PARAMS, data: initPtr),
                    mpv_render_param()
                ]
                return mpv_render_context_create(&renderCtx, ctx, &params)
            }

            guard renderStatus >= 0, let renderCtx else {
                mpv_terminate_destroy(ctx)
                mpv = nil
                onState?(.error)
                return
            }
            self.mpvGL = renderCtx
            attachRenderUpdateCallback()

            mpv_observe_property(ctx, 1, "time-pos", MPV_FORMAT_DOUBLE)
            mpv_observe_property(ctx, 2, "duration", MPV_FORMAT_DOUBLE)
            mpv_observe_property(ctx, 3, "pause", MPV_FORMAT_FLAG)
            mpv_observe_property(ctx, 4, "paused-for-cache", MPV_FORMAT_FLAG)
            mpv_observe_property(ctx, 5, "seekable", MPV_FORMAT_FLAG)

            let weakSelf = UnsafeMutableRawPointer(Unmanaged.passUnretained(self).toOpaque())
            mpv_set_wakeup_callback(ctx, { raw in
                guard let raw else { return }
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
        if let gl = mpvGL {
            mpvGL = nil
            EAGLContext.setCurrent(glContext)
            mpv_render_context_set_update_callback(gl, nil, nil)
            mpv_render_context_free(gl)
        }
        if let ctx = mpv {
            mpv = nil
            mpv_set_wakeup_callback(ctx, nil, nil)
            mpv_terminate_destroy(ctx)
        }
    }

    private func attachRenderUpdateCallback() {
        guard let gl = mpvGL else { return }
        let weakSelf = UnsafeMutableRawPointer(Unmanaged.passUnretained(self).toOpaque())
        mpv_render_context_set_update_callback(gl, { raw in
            guard let raw else { return }
            let engine = Unmanaged<MPVEngine>.fromOpaque(raw).takeUnretainedValue()
            engine.scheduleRender()
        }, weakSelf)
    }

    private nonisolated func scheduleRender() {
        guard pendingFlags.tryBeginRender() else { return }

        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            self.pendingFlags.endRender()
            self.forceRedraw()
        }
    }

    // MARK: - GLKViewDelegate

    nonisolated func glkView(_ view: GLKView, drawIn rect: CGRect) {
        MainActor.assumeIsolated {
            guard !isInBackground, !isDestroyed, UIApplication.shared.applicationState != .background, let mpvGL else { return }

            glClearColor(0, 0, 0, 1)
            glClear(UInt32(GL_COLOR_BUFFER_BIT))

            var defaultFBO: GLint = 0
            glGetIntegerv(UInt32(GL_FRAMEBUFFER_BINDING), &defaultFBO)

            var dims: [GLint] = [0, 0, 0, 0]
            glGetIntegerv(GLenum(GL_VIEWPORT), &dims)
            let w = dims[2] > 0 ? Int32(dims[2]) : Int32(view.drawableWidth)
            let h = dims[3] > 0 ? Int32(dims[3]) : Int32(view.drawableHeight)
            guard w > 0, h > 0 else { return }

            var data = mpv_opengl_fbo(
                fbo: Int32(defaultFBO),
                w: w,
                h: h,
                internal_format: 0
            )
            var flip: CInt = 1

            withUnsafeMutablePointer(to: &flip) { flipPtr in
                withUnsafeMutablePointer(to: &data) { dataPtr in
                    var params = [
                        mpv_render_param(type: MPV_RENDER_PARAM_OPENGL_FBO, data: dataPtr),
                        mpv_render_param(type: MPV_RENDER_PARAM_FLIP_Y, data: flipPtr),
                        mpv_render_param()
                    ]
                    mpv_render_context_render(mpvGL, &params)
                }
            }
            mpv_render_context_report_swap(mpvGL)
        }
    }

    private static func getProcAddress(_: UnsafeMutableRawPointer?, _ name: UnsafePointer<Int8>?) -> UnsafeMutableRawPointer? {
        guard let name else { return nil }
        let symbolName = CFStringCreateWithCString(kCFAllocatorDefault, name, CFStringBuiltInEncodings.ASCII.rawValue)
        let identifier = CFBundleGetBundleWithIdentifier("com.apple.opengles" as CFString)
        return CFBundleGetFunctionPointerForName(identifier, symbolName)
    }

    // MARK: - Background / Foreground

    func handleEnterBackground() {
        guard !isInBackground else { return }
        isInBackground = true
        if let gl = mpvGL {
            // Stop all OpenGL ES update callbacks immediately and flush GPU before entering background
            mpv_render_context_set_update_callback(gl, nil, nil)
            EAGLContext.setCurrent(glContext)
            glFinish()
        }
        if let ctx = mpv {
            // Disable video decoding in background so audio continues smoothly
            mpv_set_property_string(ctx, "vid", "no")
        }
    }

    func handleEnterForeground() {
        guard isInBackground else { return }
        isInBackground = false
        attachRenderUpdateCallback()
        if let ctx = mpv {
            mpv_set_property_string(ctx, "vid", "auto")
        }
        if mpvGL != nil, glView.bounds.width > 1, glView.bounds.height > 1 {
            glView.display()
        }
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
        guard pendingFlags.tryBeginDrain() else { return }

        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            self.pendingFlags.endDrain()
            self.drainEvents()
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

private final class MPVPendingFlags: @unchecked Sendable {
    private let lock = NSLock()
    private var renderPending = false
    private var drainPending = false

    func tryBeginRender() -> Bool {
        lock.lock()
        defer { lock.unlock() }
        if renderPending { return false }
        renderPending = true
        return true
    }

    func endRender() {
        lock.lock()
        renderPending = false
        lock.unlock()
    }

    func tryBeginDrain() -> Bool {
        lock.lock()
        defer { lock.unlock() }
        if drainPending { return false }
        drainPending = true
        return true
    }

    func endDrain() {
        lock.lock()
        drainPending = false
        lock.unlock()
    }
}

// MARK: - AVEngine (Hardware AVPlayer + Seamless Automatic iOS Picture-in-Picture)

private final class AVPlayerLayerView: UIView {
    override class var layerClass: AnyClass { AVPlayerLayer.self }
    var playerLayer: AVPlayerLayer { layer as! AVPlayerLayer }

    override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = .black
        isUserInteractionEnabled = false
        autoresizingMask = [.flexibleWidth, .flexibleHeight]
        playerLayer.videoGravity = .resizeAspect
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }
}

@MainActor
final class AVEngine: NSObject, PlayerEngine, AVPictureInPictureControllerDelegate {
    let view: UIView
    private let playerView = AVPlayerLayerView(frame: .zero)
    private var player: AVPlayer?
    private var pipController: AVPictureInPictureController?
    private var timeObserver: Any?
    private var statusObserver: NSKeyValueObservation?
    private var rateObserver: NSKeyValueObservation?
    private var endObserver: NSObjectProtocol?
    private var stallObserver: NSObjectProtocol?

    var onState: ((EngineState) -> Void)?
    var onTick: (() -> Void)?
    var onRestoreFromPiP: ((@escaping (Bool) -> Void) -> Void)?

    private(set) var currentTime: TimeInterval = 0
    private(set) var duration: TimeInterval = 0
    private(set) var isPlaying: Bool = false
    private(set) var isSeekable: Bool = false
    private var rateValue: Float = 1.0
    private var muted = false
    private var fillMode = false
    private var isLiveStream = false
    private var isPiPActive = false

    var supportsPiP: Bool {
        AVPictureInPictureController.isPictureInPictureSupported()
    }

    override init() {
        self.view = playerView
        super.init()
    }

    deinit {
        if let obs = timeObserver, let p = player {
            p.removeTimeObserver(obs)
        }
        statusObserver?.invalidate()
        rateObserver?.invalidate()
        if let endObserver { NotificationCenter.default.removeObserver(endObserver) }
        if let stallObserver { NotificationCenter.default.removeObserver(stallObserver) }
    }

    func open(url: URL, isLive: Bool) {
        cleanupObservers()
        isLiveStream = isLive
        currentTime = 0
        duration = 0
        isPlaying = false
        isSeekable = !isLive

        let headers = ["User-Agent": "VLC/3.0.20 LibVLC/3.0.20"]
        let asset = AVURLAsset(url: url, options: ["AVURLAssetHTTPHeaderFieldsKey": headers])
        let item = AVPlayerItem(asset: asset)

        let avPlayer: AVPlayer
        if let existing = player {
            avPlayer = existing
            existing.replaceCurrentItem(with: item)
        } else {
            avPlayer = AVPlayer(playerItem: item)
            avPlayer.allowsExternalPlayback = true
            avPlayer.usesExternalPlaybackWhileExternalScreenIsActive = true
            player = avPlayer
            playerView.playerLayer.player = avPlayer

            if AVPictureInPictureController.isPictureInPictureSupported(),
               let pip = AVPictureInPictureController(playerLayer: playerView.playerLayer) {
                pip.delegate = self
                if #available(iOS 14.2, *) {
                    pip.canStartPictureInPictureAutomaticallyFromInline = true
                }
                pipController = pip
            }

            let interval = CMTime(seconds: 0.5, preferredTimescale: 600)
            timeObserver = avPlayer.addPeriodicTimeObserver(forInterval: interval, queue: .main) { [weak self] cur in
                guard let self else { return }
                let sec = CMTimeGetSeconds(cur)
                if sec.isFinite && sec >= 0 { self.currentTime = sec }
                if let durT = self.player?.currentItem?.duration {
                    let dur = CMTimeGetSeconds(durT)
                    if dur.isFinite && dur > 0 {
                        self.duration = dur
                        self.isSeekable = !self.isLiveStream
                    }
                }
                self.onTick?()
            }

            rateObserver = avPlayer.observe(\.timeControlStatus, options: [.new]) { [weak self] p, _ in
                Task { @MainActor [weak self] in
                    guard let self else { return }
                    switch p.timeControlStatus {
                    case .playing:
                        self.isPlaying = true
                        self.onState?(.playing)
                    case .paused:
                        self.isPlaying = false
                        self.onState?(.paused)
                    case .waitingToPlayAtSpecifiedRate:
                        self.onState?(.opening)
                    @unknown default:
                        break
                    }
                }
            }
        }

        statusObserver = item.observe(\.status, options: [.new]) { [weak self] pi, _ in
            Task { @MainActor [weak self] in
                guard let self else { return }
                if pi.status == .failed {
                    self.isPlaying = false
                    self.onState?(.error)
                } else if pi.status == .readyToPlay {
                    let dur = CMTimeGetSeconds(pi.duration)
                    if dur.isFinite && dur > 0 {
                        self.duration = dur
                        self.isSeekable = !self.isLiveStream
                    }
                    self.isPlaying = true
                    self.onState?(.playing)
                }
            }
        }

        endObserver = NotificationCenter.default.addObserver(forName: .AVPlayerItemDidPlayToEndTime, object: item, queue: .main) { [weak self] _ in
            Task { @MainActor [weak self] in
                self?.isPlaying = false
                self?.onState?(.ended)
            }
        }

        avPlayer.isMuted = muted
        playerView.playerLayer.videoGravity = fillMode ? .resizeAspectFill : .resizeAspect
        onState?(.opening)
        avPlayer.play()
        if !isLive && abs(rateValue - 1.0) > 0.01 {
            avPlayer.rate = rateValue
        }
    }

    private func cleanupObservers() {
        statusObserver?.invalidate()
        statusObserver = nil
        if let endObserver {
            NotificationCenter.default.removeObserver(endObserver)
            self.endObserver = nil
        }
        if let stallObserver {
            NotificationCenter.default.removeObserver(stallObserver)
            self.stallObserver = nil
        }
    }

    func stop() {
        cleanupObservers()
        if let obs = timeObserver, let p = player {
            p.removeTimeObserver(obs)
            timeObserver = nil
        }
        rateObserver?.invalidate()
        rateObserver = nil
        if pipController?.isPictureInPictureActive == true {
            pipController?.stopPictureInPicture()
        }
        pipController = nil
        player?.pause()
        player?.replaceCurrentItem(with: nil)
        player = nil
        isPlaying = false
    }

    func play() {
        player?.play()
        if !isLiveStream && abs(rateValue - 1.0) > 0.01 {
            player?.rate = rateValue
        }
    }

    func pause() {
        player?.pause()
    }

    var timeMs: Int32 { Int32(max(0, min(currentTime * 1000.0, Double(Int32.max)))) }
    var lengthMs: Int32 { Int32(max(0, min(duration * 1000.0, Double(Int32.max)))) }

    var position: Float {
        get { duration > 0 ? Float(min(max(currentTime / duration, 0), 1)) : 0 }
        set { seek(toSeconds: Double(newValue) * duration) }
    }

    func seek(toSeconds t: TimeInterval) {
        let target = max(0, duration > 0 ? min(t, duration) : t)
        currentTime = target
        player?.seek(to: CMTime(seconds: target, preferredTimescale: 600), toleranceBefore: .zero, toleranceAfter: .zero)
    }

    func jump(by delta: TimeInterval) {
        seek(toSeconds: currentTime + delta)
    }

    var rate: Float {
        get { rateValue }
        set {
            rateValue = newValue
            if isPlaying && !isLiveStream {
                player?.rate = newValue
            }
        }
    }

    var isMuted: Bool {
        get { muted }
        set {
            muted = newValue
            player?.isMuted = newValue
        }
    }

    func setFill(_ fill: Bool) {
        fillMode = fill
        playerView.playerLayer.videoGravity = fill ? .resizeAspectFill : .resizeAspect
    }

    func audioTracks() -> [EngineTrack] {
        guard let item = player?.currentItem,
              let group = item.asset.mediaSelectionGroup(forMediaCharacteristic: .audible) else { return [] }
        let selected = item.currentMediaSelection.selectedMediaOption(in: group)
        return group.options.enumerated().map { idx, opt in
            EngineTrack(id: idx, name: opt.displayName, selected: opt == selected)
        }
    }

    func subtitleTracks() -> [EngineTrack] {
        guard let item = player?.currentItem,
              let group = item.asset.mediaSelectionGroup(forMediaCharacteristic: .legible) else { return [] }
        let selected = item.currentMediaSelection.selectedMediaOption(in: group)
        return group.options.enumerated().map { idx, opt in
            EngineTrack(id: idx, name: opt.displayName, selected: opt == selected)
        }
    }

    func selectAudio(_ id: Int) {
        guard let item = player?.currentItem,
              let group = item.asset.mediaSelectionGroup(forMediaCharacteristic: .audible),
              id >= 0, id < group.options.count else { return }
        item.select(group.options[id], in: group)
    }

    func selectSubtitle(_ id: Int) {
        guard let item = player?.currentItem,
              let group = item.asset.mediaSelectionGroup(forMediaCharacteristic: .legible),
              id >= 0, id < group.options.count else { return }
        item.select(group.options[id], in: group)
    }

    func disableSubtitles() {
        guard let item = player?.currentItem,
              let group = item.asset.mediaSelectionGroup(forMediaCharacteristic: .legible) else { return }
        item.select(nil, in: group)
    }

    func handleEnterBackground() {
        // When PiP is active or starting automatically, AVPlayer continues hardware decoding in background!
    }

    func handleEnterForeground() {
        // Nothing needed; AVPlayerLayer resumes seamlessly
    }

    func forceRedraw() {}

    func startPiP() {
        guard let pip = pipController else { return }
        if pip.isPictureInPictureActive {
            pip.stopPictureInPicture()
        } else {
            pip.startPictureInPicture()
        }
    }

    nonisolated func pictureInPictureControllerWillStartPictureInPicture(_ pictureInPictureController: AVPictureInPictureController) {
        Task { @MainActor in self.isPiPActive = true }
    }

    nonisolated func pictureInPictureControllerDidStopPictureInPicture(_ pictureInPictureController: AVPictureInPictureController) {
        Task { @MainActor in self.isPiPActive = false }
    }

    nonisolated func pictureInPictureController(
        _ pictureInPictureController: AVPictureInPictureController,
        restoreUserInterfaceForPictureInPictureStopWithCompletionHandler completionHandler: @escaping (Bool) -> Void
    ) {
        Task { @MainActor in
            if let handler = self.onRestoreFromPiP {
                handler(completionHandler)
            } else {
                completionHandler(true)
            }
        }
    }
}
