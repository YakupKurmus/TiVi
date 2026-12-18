import AVFoundation
import AVKit
import MediaPlayer
import TiViVLCKit
import UIKit

struct NativeQueueItem {
    let url: URL
    let title: String
    let subtitle: String
    let isLive: Bool
    let itemId: String
    let episodeId: String
    let startPosition: Float
}

/// Native full-screen iOS video player backed by MobileVLCKit (libVLC 3.6).
/// Plays MKV, AVI, MP4, TS, HLS, H.264, H.265/HEVC, AC3, EAC3, DTS and subtitles directly inside TiVi
/// with complete transport controls (Play/Pause, Vor/Zurück ±10s/±30s, Vorherige/Nächste, Liste, Tonspur, UT, Speed, Zoom, Mute, Lock & AirPlay).
final class NativePlayerViewController: UIViewController, VLCMediaPlayerDelegate {
    private var queue: [NativeQueueItem]
    private var currentIndex: Int
    private let autoPlayNext: Bool
    private let onProgressUpdate: ((String, String, Float) -> Void)?

    private var mediaPlayer: VLCMediaPlayer?
    private var videoSurfaceView: UIView?
    private var didApplyInitialSeek = false
    private var isScrubbing = false
    private var controlsVisible = true
    private var isLocked = false
    private var isMuted = false
    private var zoomStep = 0 // 0 = Fit, 1 = Zoom 118%, 2 = Full 135%
    private var currentRate: Float = 1.0
    private var remoteTargets: [(MPRemoteCommand, Any)] = []
    private var savedVideoTrackIndex: Int32 = -1
    private var wasPlayingBeforeBackground = false
    private var resumeAfterInterruption = false
    private var hideTimer: Timer?
    private var toastTimer: Timer?
    private var lastKnownPosition: Float = 0
    private var lastReportedPosition: Float = 0

    // Root layers (strict z-order so MobileVLCKit OpenGL/Metal drawable never swallows touches)
    private let videoContainerView = UIView()
    private let tapBackgroundView = UIView()
    private let topGradientView = GradientPassthroughView(topToBottom: true)
    private let bottomGradientView = GradientPassthroughView(topToBottom: false)

    // Top bar
    private let topBar = UIStackView()
    private let titleLabel = UILabel()
    private let subtitleLabel = UILabel()
    private let queueButton = UIButton(type: .system)
    private let lockButton = UIButton(type: .system)
    private let unlockFloatingButton = UIButton(type: .system)

    // Center transport controls (Vorherige, -10s, Play/Pause, +10s, Nächste)
    private let centerControls = UIStackView()
    private let centerPrevButton = UIButton(type: .system)
    private let centerRewindButton = UIButton(type: .system)
    private let centerPlayPauseButton = UIButton(type: .system)
    private let centerForwardButton = UIButton(type: .system)
    private let centerNextButton = UIButton(type: .system)

    // Bottom frosted-glass control deck (always clear & complete)
    private let bottomDeck = UIVisualEffectView(effect: UIBlurEffect(style: .systemThinMaterialDark))
    private let timeLabel = UILabel()
    private let remainingLabel = UILabel()
    private let slider = UISlider()
    private let liveBadge = UILabel()
    private let queueCounterLabel = UILabel()

    // Bottom Row 2: Main transport buttons
    private let bottomPrevButton = UIButton(type: .system)
    private let bottomBack30Button = UIButton(type: .system)
    private let bottomBack10Button = UIButton(type: .system)
    private let bottomPlayPauseButton = UIButton(type: .system)
    private let bottomFwd10Button = UIButton(type: .system)
    private let bottomFwd30Button = UIButton(type: .system)
    private let bottomNextButton = UIButton(type: .system)

    // Bottom Row 3: Audio / Subtitle / Speed / Zoom / Mute
    private let muteButton = UIButton(type: .system)
    private let audioTrackButton = UIButton(type: .system)
    private let subtitleTrackButton = UIButton(type: .system)
    private let speedButton = UIButton(type: .system)
    private let zoomButton = UIButton(type: .system)

    // Feedback & Error views
    private let toastLabel = UILabel()
    private let spinner = UIActivityIndicatorView(style: .large)
    private let errorCard = UIView()
    private let errorHeadingLabel = UILabel()
    private let errorMessageLabel = UILabel()

    private var currentItem: NativeQueueItem {
        queue[max(0, min(currentIndex, queue.count - 1))]
    }

    init(
        queue: [NativeQueueItem],
        initialIndex: Int = 0,
        autoPlayNext: Bool = true,
        onProgressUpdate: ((String, String, Float) -> Void)? = nil
    ) {
        self.queue = queue
        self.currentIndex = max(0, min(initialIndex, max(0, queue.count - 1)))
        self.autoPlayNext = autoPlayNext
        self.onProgressUpdate = onProgressUpdate
        super.init(nibName: nil, bundle: nil)
        modalPresentationStyle = .fullScreen
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    override var prefersStatusBarHidden: Bool { true }
    override var prefersHomeIndicatorAutoHidden: Bool { true }
    override var supportedInterfaceOrientations: UIInterfaceOrientationMask { .allButUpsideDown }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black

        configureAudioSession()
        setupViews()
        loadCurrentItem(useSavedStartPosition: true)
    }

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        UIApplication.shared.isIdleTimerDisabled = true
    }

    override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated)
        UIApplication.shared.isIdleTimerDisabled = false
        hideTimer?.invalidate()
        hideTimer = nil
        toastTimer?.invalidate()
        toastTimer = nil
    }

    deinit {
        hideTimer?.invalidate()
        toastTimer?.invalidate()
        teardownRemoteCommands()
        teardownPlayer()
    }

    private func configureAudioSession() {
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback, mode: .moviePlayback, options: [])
            try session.setActive(true)
        } catch {
            // Best effort
        }
        UIApplication.shared.beginReceivingRemoteControlEvents()
        setupRemoteCommands()
        registerSystemObservers()
    }

    // MARK: - AirPods / Lock Screen remote control + Now Playing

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
            guard let p = self?.mediaPlayer else { return }
            if !p.isPlaying { p.play() }
            self?.refreshNowPlaying()
        }
        bind(cc.pauseCommand) { [weak self] in
            guard let p = self?.mediaPlayer else { return }
            if p.isPlaying, p.canPause { p.pause() }
            self?.refreshNowPlaying()
        }
        // AirPods single press
        bind(cc.togglePlayPauseCommand) { [weak self] in
            guard let self = self, let p = self.mediaPlayer else { return }
            if p.isPlaying { if p.canPause { p.pause() } } else { p.play() }
            self.refreshNowPlaying()
        }
        // AirPods double / triple press
        bind(cc.nextTrackCommand) { [weak self] in self?.nextItemTapped() }
        bind(cc.previousTrackCommand) { [weak self] in self?.prevItemTapped() }

        cc.skipForwardCommand.preferredIntervals = [30]
        cc.skipBackwardCommand.preferredIntervals = [10]
        bind(cc.skipForwardCommand) { [weak self] in self?.mediaPlayer?.jumpForward(30) }
        bind(cc.skipBackwardCommand) { [weak self] in self?.mediaPlayer?.jumpBackward(10) }

        cc.changePlaybackPositionCommand.isEnabled = true
        let posToken = cc.changePlaybackPositionCommand.addTarget { [weak self] event in
            guard let e = event as? MPChangePlaybackPositionCommandEvent else { return .commandFailed }
            DispatchQueue.main.async {
                guard let self = self, let p = self.mediaPlayer, !self.currentItem.isLive,
                      let total = p.media?.length.intValue, total > 0, p.isSeekable else { return }
                p.position = Float(min(max(e.positionTime * 1000.0 / Double(total), 0), 1))
                self.refreshNowPlaying()
            }
            return .success
        }
        remoteTargets.append((cc.changePlaybackPositionCommand, posToken))
    }

    private func teardownRemoteCommands() {
        for (cmd, token) in remoteTargets { cmd.removeTarget(token) }
        remoteTargets.removeAll()
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
        UIApplication.shared.endReceivingRemoteControlEvents()
        NotificationCenter.default.removeObserver(self)
    }

    private func refreshNowPlaying() {
        guard let p = mediaPlayer else { return }
        let item = currentItem
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: item.title,
            MPNowPlayingInfoPropertyIsLiveStream: item.isLive,
            MPNowPlayingInfoPropertyPlaybackRate: p.isPlaying ? Double(currentRate) : 0.0,
            MPNowPlayingInfoPropertyDefaultPlaybackRate: 1.0
        ]
        if !item.subtitle.isEmpty { info[MPMediaItemPropertyArtist] = item.subtitle }
        if !item.isLive {
            let elapsed = Double(max(0, p.time.intValue)) / 1000.0
            let total = Double(max(0, p.media?.length.intValue ?? 0)) / 1000.0
            info[MPNowPlayingInfoPropertyElapsedPlaybackTime] = elapsed
            if total > 0 { info[MPMediaItemPropertyPlaybackDuration] = total }
        }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
        let cc = MPRemoteCommandCenter.shared()
        cc.nextTrackCommand.isEnabled = currentIndex + 1 < queue.count
        cc.previousTrackCommand.isEnabled = currentIndex > 0
        cc.skipForwardCommand.isEnabled = !item.isLive
        cc.skipBackwardCommand.isEnabled = !item.isLive
        cc.changePlaybackPositionCommand.isEnabled = !item.isLive
    }

    // MARK: - Background / interruption / route handling

    private func registerSystemObservers() {
        let nc = NotificationCenter.default
        nc.addObserver(self, selector: #selector(appDidEnterBackground),
                       name: UIApplication.didEnterBackgroundNotification, object: nil)
        nc.addObserver(self, selector: #selector(appWillEnterForeground),
                       name: UIApplication.willEnterForegroundNotification, object: nil)
        nc.addObserver(self, selector: #selector(audioInterrupted(_:)),
                       name: AVAudioSession.interruptionNotification, object: nil)
        nc.addObserver(self, selector: #selector(audioRouteChanged(_:)),
                       name: AVAudioSession.routeChangeNotification, object: nil)
    }

    @objc private func appDidEnterBackground() {
        guard let p = mediaPlayer else { return }
        wasPlayingBeforeBackground = p.isPlaying
        // Video-Dekodierung im Hintergrund abschalten, Audio läuft weiter.
        savedVideoTrackIndex = p.currentVideoTrackIndex
        if savedVideoTrackIndex >= 0 { p.currentVideoTrackIndex = -1 }
        try? AVAudioSession.sharedInstance().setActive(true)
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) { [weak self] in
            guard let self = self, let p = self.mediaPlayer else { return }
            if self.wasPlayingBeforeBackground && !p.isPlaying { p.play() }
            self.refreshNowPlaying()
        }
    }

    @objc private func appWillEnterForeground() {
        guard let p = mediaPlayer else { return }
        if savedVideoTrackIndex >= 0 { p.currentVideoTrackIndex = savedVideoTrackIndex }
        savedVideoTrackIndex = -1
        refreshNowPlaying()
    }

    @objc private func audioInterrupted(_ note: Notification) {
        guard let raw = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt,
              let type = AVAudioSession.InterruptionType(rawValue: raw) else { return }
        DispatchQueue.main.async { [weak self] in
            guard let self = self, let p = self.mediaPlayer else { return }
            if type == .began {
                self.resumeAfterInterruption = p.isPlaying
                if p.isPlaying, p.canPause { p.pause() }
            } else {
                let optRaw = note.userInfo?[AVAudioSessionInterruptionOptionKey] as? UInt ?? 0
                if AVAudioSession.InterruptionOptions(rawValue: optRaw).contains(.shouldResume), self.resumeAfterInterruption {
                    try? AVAudioSession.sharedInstance().setActive(true)
                    p.play()
                }
                self.resumeAfterInterruption = false
            }
            self.refreshNowPlaying()
        }
    }

    @objc private func audioRouteChanged(_ note: Notification) {
        guard let raw = note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt,
              AVAudioSession.RouteChangeReason(rawValue: raw) == .oldDeviceUnavailable else { return }
        // AirPods herausgenommen / Bluetooth getrennt → pausieren
        DispatchQueue.main.async { [weak self] in
            guard let p = self?.mediaPlayer else { return }
            if p.isPlaying, p.canPause { p.pause() }
            self?.refreshNowPlaying()
        }
    }

    private func teardownPlayer() {
        mediaPlayer?.delegate = nil
        mediaPlayer?.stop()
        mediaPlayer?.drawable = nil
        mediaPlayer = nil
        videoSurfaceView?.removeFromSuperview()
        videoSurfaceView = nil
    }

    private func rebuildPlayer() {
        teardownPlayer()

        let surface = UIView(frame: videoContainerView.bounds)
        surface.backgroundColor = .black
        surface.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        surface.isUserInteractionEnabled = false
        videoContainerView.addSubview(surface)
        videoSurfaceView = surface

        let options: [String] = [
            "--network-caching=2000",
            "--live-caching=1500",
            "--http-reconnect",
            "--http-user-agent=VLC/3.0.20 LibVLC/3.0.20",
            "--avcodec-hw=any"
        ]
        let player = VLCMediaPlayer(options: options)
        player.delegate = self
        player.drawable = surface
        mediaPlayer = player
    }

    private func loadCurrentItem(useSavedStartPosition: Bool) {
        let item = currentItem
        errorCard.isHidden = true
        spinner.startAnimating()
        didApplyInitialSeek = !useSavedStartPosition
        lastKnownPosition = 0
        lastReportedPosition = 0
        slider.value = 0
        timeLabel.text = "00:00"
        remainingLabel.text = item.isLive ? "LIVE" : "--:--"

        updateHeaderAndModeUI()
        rebuildPlayer()

        let media = VLCMedia(url: item.url)
        media.addOptions([
            "network-caching": item.isLive ? 1500 : 2500,
            "http-reconnect": true,
            "http-user-agent": "VLC/3.0.20 LibVLC/3.0.20"
        ])
        mediaPlayer?.media = media
        mediaPlayer?.play()
        if currentRate != 1.0 && !item.isLive {
            mediaPlayer?.rate = currentRate
        }
        applyZoomScale()
        applyMuteState()
        updatePlayPauseIcons(isPlaying: true)
        showControls(autoHide: true)
    }

    private func updateHeaderAndModeUI() {
        let item = currentItem
        let isLive = item.isLive
        let hasPrev = currentIndex > 0
        let hasNext = currentIndex + 1 < queue.count
        let hasMultiple = queue.count > 1

        titleLabel.text = item.title
        errorHeadingLabel.text = item.title
        if hasMultiple {
            let prefix = "\(currentIndex + 1)/\(queue.count)"
            subtitleLabel.text = item.subtitle.isEmpty ? prefix : "\(prefix) · \(item.subtitle)"
            queueCounterLabel.text = "\(currentIndex + 1) / \(queue.count)"
        } else {
            subtitleLabel.text = item.subtitle
            queueCounterLabel.text = ""
        }
        subtitleLabel.isHidden = (subtitleLabel.text ?? "").isEmpty
        queueButton.isHidden = !hasMultiple

        // Seek controls enabled for VOD (and visible/dimmed for Live)
        slider.isHidden = isLive
        timeLabel.isHidden = isLive
        remainingLabel.isHidden = isLive
        liveBadge.isHidden = !isLive
        queueCounterLabel.isHidden = !isLive || !hasMultiple

        centerRewindButton.isHidden = isLive
        centerForwardButton.isHidden = isLive
        bottomBack10Button.isEnabled = !isLive
        bottomBack10Button.alpha = isLive ? 0.35 : 1.0
        bottomFwd10Button.isEnabled = !isLive
        bottomFwd10Button.alpha = isLive ? 0.35 : 1.0
        bottomBack30Button.isEnabled = !isLive
        bottomBack30Button.alpha = isLive ? 0.35 : 1.0
        bottomFwd30Button.isEnabled = !isLive
        bottomFwd30Button.alpha = isLive ? 0.35 : 1.0
        speedButton.isHidden = isLive

        // Previous / Next buttons ALWAYS visible so user always sees full transport deck;
        // wrap around for Live TV zapping, or enable when neighbor exists for VOD
        let canStepPrev = isLive ? hasMultiple : hasPrev
        let canStepNext = isLive ? hasMultiple : hasNext
        for btn in [centerPrevButton, bottomPrevButton] {
            btn.isEnabled = canStepPrev
            btn.alpha = canStepPrev ? 1.0 : 0.35
        }
        for btn in [centerNextButton, bottomNextButton] {
            btn.isEnabled = canStepNext
            btn.alpha = canStepNext ? 1.0 : 0.35
        }
    }

    // MARK: - View Hierarchy Setup

    private func setupViews() {
        // 1. Video container (user interaction DISABLED so VLC OpenGL view never blocks touches)
        videoContainerView.backgroundColor = .black
        videoContainerView.isUserInteractionEnabled = false
        videoContainerView.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(videoContainerView)

        // 2. Dedicated background tap catcher (sits BELOW all buttons/sliders!)
        tapBackgroundView.backgroundColor = .clear
        tapBackgroundView.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(tapBackgroundView)

        let singleTap = UITapGestureRecognizer(target: self, action: #selector(backgroundTapped))
        singleTap.numberOfTapsRequired = 1

        let doubleTap = UITapGestureRecognizer(target: self, action: #selector(backgroundDoubleTapped(_:)))
        doubleTap.numberOfTapsRequired = 2
        singleTap.require(toFail: doubleTap)

        tapBackgroundView.addGestureRecognizer(singleTap)
        tapBackgroundView.addGestureRecognizer(doubleTap)

        // Vertical swipe on Live TV to zap channels quickly
        let swipeUp = UISwipeGestureRecognizer(target: self, action: #selector(handleSwipeUp))
        swipeUp.direction = .up
        let swipeDown = UISwipeGestureRecognizer(target: self, action: #selector(handleSwipeDown))
        swipeDown.direction = .down
        tapBackgroundView.addGestureRecognizer(swipeUp)
        tapBackgroundView.addGestureRecognizer(swipeDown)

        // 3. Soft top & bottom gradients (passthrough touches)
        topGradientView.translatesAutoresizingMaskIntoConstraints = false
        bottomGradientView.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(topGradientView)
        view.addSubview(bottomGradientView)

        // 4. Top Bar
        let closeBtn = makeCircleIconButton(systemName: "chevron.left", size: 42, pointSize: 18, action: #selector(closeTapped))
        closeBtn.accessibilityLabel = "Zurück"

        titleLabel.font = .systemFont(ofSize: 16, weight: .bold)
        titleLabel.textColor = .white
        titleLabel.lineBreakMode = .byTruncatingTail

        subtitleLabel.font = .systemFont(ofSize: 12, weight: .medium)
        subtitleLabel.textColor = UIColor.white.withAlphaComponent(0.75)
        subtitleLabel.lineBreakMode = .byTruncatingTail

        let titleStack = UIStackView(arrangedSubviews: [titleLabel, subtitleLabel])
        titleStack.axis = .vertical
        titleStack.spacing = 1
        titleStack.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
        titleStack.setContentHuggingPriority(.defaultLow, for: .horizontal)

        configureCircleIconButton(queueButton, systemName: "list.bullet", size: 40, pointSize: 16, action: #selector(queueTapped))
        queueButton.accessibilityLabel = "Liste"

        let routePicker = AVRoutePickerView()
        routePicker.tintColor = .white
        routePicker.activeTintColor = .systemBlue
        routePicker.backgroundColor = UIColor.white.withAlphaComponent(0.16)
        routePicker.layer.cornerRadius = 20
        routePicker.clipsToBounds = true
        routePicker.translatesAutoresizingMaskIntoConstraints = false
        NSLayoutConstraint.activate([
            routePicker.widthAnchor.constraint(equalToConstant: 40),
            routePicker.heightAnchor.constraint(equalToConstant: 40)
        ])

        configureCircleIconButton(lockButton, systemName: "lock.open.fill", size: 40, pointSize: 15, action: #selector(lockTapped))
        lockButton.accessibilityLabel = "Touch-Sperre"

        topBar.axis = .horizontal
        topBar.alignment = .center
        topBar.spacing = 8
        topBar.translatesAutoresizingMaskIntoConstraints = false
        topBar.addArrangedSubview(closeBtn)
        topBar.addArrangedSubview(titleStack)
        topBar.addArrangedSubview(queueButton)
        topBar.addArrangedSubview(routePicker)
        topBar.addArrangedSubview(lockButton)
        view.addSubview(topBar)

        // Floating unlock pill (shown only when screen is locked)
        unlockFloatingButton.setImage(UIImage(systemName: "lock.fill"), for: .normal)
        unlockFloatingButton.setTitle("  Entsperren", for: .normal)
        unlockFloatingButton.tintColor = .black
        unlockFloatingButton.setTitleColor(.black, for: .normal)
        unlockFloatingButton.titleLabel?.font = .systemFont(ofSize: 13, weight: .bold)
        unlockFloatingButton.backgroundColor = .white
        unlockFloatingButton.layer.cornerRadius = 20
        unlockFloatingButton.contentEdgeInsets = UIEdgeInsets(top: 10, left: 16, bottom: 10, right: 16)
        unlockFloatingButton.translatesAutoresizingMaskIntoConstraints = false
        unlockFloatingButton.isHidden = true
        unlockFloatingButton.addTarget(self, action: #selector(unlockTapped), for: .touchUpInside)
        view.addSubview(unlockFloatingButton)

        // 5. Center large transport buttons (Vorherige, -10s, Play/Pause, +10s, Nächste)
        configureCircleIconButton(centerPrevButton, systemName: "backward.end.fill", size: 48, pointSize: 20, action: #selector(prevItemTapped))
        centerPrevButton.accessibilityLabel = "Vorherige"

        configureCircleIconButton(centerRewindButton, systemName: "gobackward.10", size: 52, pointSize: 23, action: #selector(rewind10Tapped))
        centerRewindButton.accessibilityLabel = "10 Sekunden zurück"

        centerPlayPauseButton.setImage(
            UIImage(systemName: "pause.fill", withConfiguration: UIImage.SymbolConfiguration(pointSize: 28, weight: .bold)),
            for: .normal
        )
        centerPlayPauseButton.tintColor = .black
        centerPlayPauseButton.backgroundColor = .white
        centerPlayPauseButton.layer.cornerRadius = 33
        centerPlayPauseButton.layer.shadowColor = UIColor.black.cgColor
        centerPlayPauseButton.layer.shadowOpacity = 0.35
        centerPlayPauseButton.layer.shadowRadius = 10
        centerPlayPauseButton.translatesAutoresizingMaskIntoConstraints = false
        NSLayoutConstraint.activate([
            centerPlayPauseButton.widthAnchor.constraint(equalToConstant: 66),
            centerPlayPauseButton.heightAnchor.constraint(equalToConstant: 66)
        ])
        centerPlayPauseButton.addTarget(self, action: #selector(playPauseTapped), for: .touchUpInside)
        centerPlayPauseButton.accessibilityLabel = "Play / Pause"

        configureCircleIconButton(centerForwardButton, systemName: "goforward.10", size: 52, pointSize: 23, action: #selector(forward10Tapped))
        centerForwardButton.accessibilityLabel = "10 Sekunden vor"

        configureCircleIconButton(centerNextButton, systemName: "forward.end.fill", size: 48, pointSize: 20, action: #selector(nextItemTapped))
        centerNextButton.accessibilityLabel = "Nächste"

        centerControls.axis = .horizontal
        centerControls.alignment = .center
        centerControls.spacing = 14
        centerControls.translatesAutoresizingMaskIntoConstraints = false
        centerControls.addArrangedSubview(centerPrevButton)
        centerControls.addArrangedSubview(centerRewindButton)
        centerControls.addArrangedSubview(centerPlayPauseButton)
        centerControls.addArrangedSubview(centerForwardButton)
        centerControls.addArrangedSubview(centerNextButton)
        view.addSubview(centerControls)

        // 6. Bottom Frosted-Glass Control Deck (Scrubber + Transport Row + Audio/Sub/Speed/Zoom Row)
        bottomDeck.layer.cornerRadius = 24
        bottomDeck.clipsToBounds = true
        bottomDeck.layer.borderWidth = 1
        bottomDeck.layer.borderColor = UIColor.white.withAlphaComponent(0.16).cgColor
        bottomDeck.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(bottomDeck)

        // Row 1: Timeline / Live status
        timeLabel.text = "00:00"
        timeLabel.font = .monospacedDigitSystemFont(ofSize: 12, weight: .semibold)
        timeLabel.textColor = .white
        timeLabel.setContentHuggingPriority(.required, for: .horizontal)

        remainingLabel.text = "--:--"
        remainingLabel.font = .monospacedDigitSystemFont(ofSize: 12, weight: .semibold)
        remainingLabel.textColor = UIColor.white.withAlphaComponent(0.75)
        remainingLabel.textAlignment = .right
        remainingLabel.setContentHuggingPriority(.required, for: .horizontal)

        slider.minimumValue = 0
        slider.maximumValue = 1
        slider.value = 0
        slider.minimumTrackTintColor = .white
        slider.maximumTrackTintColor = UIColor.white.withAlphaComponent(0.28)
        slider.addTarget(self, action: #selector(sliderTouchDown), for: .touchDown)
        slider.addTarget(self, action: #selector(sliderValueChanged), for: .valueChanged)
        slider.addTarget(self, action: #selector(sliderTouchUp), for: [.touchUpInside, .touchUpOutside, .touchCancel])

        liveBadge.text = "  ● LIVE-STREAM  "
        liveBadge.font = .systemFont(ofSize: 11, weight: .bold)
        liveBadge.textColor = .white
        liveBadge.backgroundColor = UIColor.systemRed.withAlphaComponent(0.88)
        liveBadge.layer.cornerRadius = 10
        liveBadge.clipsToBounds = true
        liveBadge.heightAnchor.constraint(equalToConstant: 22).isActive = true

        queueCounterLabel.font = .monospacedDigitSystemFont(ofSize: 12, weight: .semibold)
        queueCounterLabel.textColor = UIColor.white.withAlphaComponent(0.75)

        let timelineRow = UIStackView(arrangedSubviews: [liveBadge, timeLabel, slider, remainingLabel, queueCounterLabel])
        timelineRow.axis = .horizontal
        timelineRow.alignment = .center
        timelineRow.spacing = 10

        // Row 2: Full Transport Buttons (Vorherige, -30s, -10s, Play/Pause, +10s, +30s, Nächste)
        configureDeckIconButton(bottomPrevButton, systemName: "backward.end.fill", action: #selector(prevItemTapped))
        configureDeckIconButton(bottomBack30Button, systemName: "gobackward.30", action: #selector(rewind30Tapped))
        configureDeckIconButton(bottomBack10Button, systemName: "gobackward.10", action: #selector(rewind10Tapped))

        bottomPlayPauseButton.setImage(
            UIImage(systemName: "pause.fill", withConfiguration: UIImage.SymbolConfiguration(pointSize: 20, weight: .bold)),
            for: .normal
        )
        bottomPlayPauseButton.tintColor = .black
        bottomPlayPauseButton.backgroundColor = .white
        bottomPlayPauseButton.layer.cornerRadius = 22
        bottomPlayPauseButton.translatesAutoresizingMaskIntoConstraints = false
        NSLayoutConstraint.activate([
            bottomPlayPauseButton.widthAnchor.constraint(equalToConstant: 56),
            bottomPlayPauseButton.heightAnchor.constraint(equalToConstant: 44)
        ])
        bottomPlayPauseButton.addTarget(self, action: #selector(playPauseTapped), for: .touchUpInside)

        configureDeckIconButton(bottomFwd10Button, systemName: "goforward.10", action: #selector(forward10Tapped))
        configureDeckIconButton(bottomFwd30Button, systemName: "goforward.30", action: #selector(forward30Tapped))
        configureDeckIconButton(bottomNextButton, systemName: "forward.end.fill", action: #selector(nextItemTapped))

        let transportRow = UIStackView(arrangedSubviews: [
            bottomPrevButton,
            bottomBack30Button,
            bottomBack10Button,
            bottomPlayPauseButton,
            bottomFwd10Button,
            bottomFwd30Button,
            bottomNextButton
        ])
        transportRow.axis = .horizontal
        transportRow.alignment = .center
        transportRow.distribution = .equalSpacing

        // Row 3: Feature Chips (Ton/Stumm, Tonspur, Untertitel, Geschwindigkeit, Zoom/Format)
        configureFeatureChip(muteButton, systemName: "speaker.wave.2.fill", title: "Ton", action: #selector(muteTapped))
        configureFeatureChip(audioTrackButton, systemName: "waveform", title: "Spur", action: #selector(audioTracksTapped))
        configureFeatureChip(subtitleTrackButton, systemName: "captions.bubble.fill", title: "UT", action: #selector(subtitleTracksTapped))
        configureFeatureChip(speedButton, systemName: "speedometer", title: "1.0×", action: #selector(speedTapped))
        configureFeatureChip(zoomButton, systemName: "arrow.up.left.and.arrow.down.right", title: "Format", action: #selector(zoomTapped))

        let featureRow = UIStackView(arrangedSubviews: [
            muteButton,
            audioTrackButton,
            subtitleTrackButton,
            speedButton,
            zoomButton
        ])
        featureRow.axis = .horizontal
        featureRow.alignment = .center
        featureRow.distribution = .fillEqually
        featureRow.spacing = 6

        let deckStack = UIStackView(arrangedSubviews: [timelineRow, transportRow, featureRow])
        deckStack.axis = .vertical
        deckStack.spacing = 10
        deckStack.translatesAutoresizingMaskIntoConstraints = false
        bottomDeck.contentView.addSubview(deckStack)

        // 7. Toast pill & Spinner & Error card
        toastLabel.font = .systemFont(ofSize: 13, weight: .semibold)
        toastLabel.textColor = .white
        toastLabel.textAlignment = .center
        toastLabel.backgroundColor = UIColor(white: 0.12, alpha: 0.9)
        toastLabel.layer.cornerRadius = 16
        toastLabel.clipsToBounds = true
        toastLabel.alpha = 0
        toastLabel.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(toastLabel)

        spinner.color = .white
        spinner.hidesWhenStopped = true
        spinner.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(spinner)

        setupErrorCard()

        let safe = view.safeAreaLayoutGuide
        let deckWidthConstraint = bottomDeck.widthAnchor.constraint(lessThanOrEqualToConstant: 640)
        let deckLeading = bottomDeck.leadingAnchor.constraint(greaterThanOrEqualTo: safe.leadingAnchor, constant: 12)
        let deckTrailing = bottomDeck.trailingAnchor.constraint(lessThanOrEqualTo: safe.trailingAnchor, constant: -12)
        let deckFill = bottomDeck.widthAnchor.constraint(equalTo: safe.widthAnchor, constant: -24)
        deckFill.priority = .defaultHigh

        NSLayoutConstraint.activate([
            videoContainerView.topAnchor.constraint(equalTo: view.topAnchor),
            videoContainerView.bottomAnchor.constraint(equalTo: view.bottomAnchor),
            videoContainerView.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            videoContainerView.trailingAnchor.constraint(equalTo: view.trailingAnchor),

            tapBackgroundView.topAnchor.constraint(equalTo: view.topAnchor),
            tapBackgroundView.bottomAnchor.constraint(equalTo: view.bottomAnchor),
            tapBackgroundView.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            tapBackgroundView.trailingAnchor.constraint(equalTo: view.trailingAnchor),

            topGradientView.topAnchor.constraint(equalTo: view.topAnchor),
            topGradientView.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            topGradientView.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            topGradientView.heightAnchor.constraint(equalToConstant: 120),

            bottomGradientView.bottomAnchor.constraint(equalTo: view.bottomAnchor),
            bottomGradientView.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            bottomGradientView.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            bottomGradientView.heightAnchor.constraint(equalToConstant: 210),

            topBar.topAnchor.constraint(equalTo: safe.topAnchor, constant: 8),
            topBar.leadingAnchor.constraint(equalTo: safe.leadingAnchor, constant: 14),
            topBar.trailingAnchor.constraint(equalTo: safe.trailingAnchor, constant: -14),

            unlockFloatingButton.topAnchor.constraint(equalTo: safe.topAnchor, constant: 12),
            unlockFloatingButton.trailingAnchor.constraint(equalTo: safe.trailingAnchor, constant: -16),

            centerControls.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            centerControls.centerYAnchor.constraint(equalTo: view.centerYAnchor, constant: -24),

            bottomDeck.centerXAnchor.constraint(equalTo: safe.centerXAnchor),
            bottomDeck.bottomAnchor.constraint(equalTo: safe.bottomAnchor, constant: -8),
            deckWidthConstraint,
            deckLeading,
            deckTrailing,
            deckFill,

            deckStack.topAnchor.constraint(equalTo: bottomDeck.contentView.topAnchor, constant: 12),
            deckStack.bottomAnchor.constraint(equalTo: bottomDeck.contentView.bottomAnchor, constant: -12),
            deckStack.leadingAnchor.constraint(equalTo: bottomDeck.contentView.leadingAnchor, constant: 14),
            deckStack.trailingAnchor.constraint(equalTo: bottomDeck.contentView.trailingAnchor, constant: -14),

            toastLabel.topAnchor.constraint(equalTo: topBar.bottomAnchor, constant: 12),
            toastLabel.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            toastLabel.heightAnchor.constraint(equalToConstant: 32),
            toastLabel.widthAnchor.constraint(greaterThanOrEqualToConstant: 140),

            spinner.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            spinner.centerYAnchor.constraint(equalTo: view.centerYAnchor, constant: -24)
        ])
    }

    private func setupErrorCard() {
        errorCard.backgroundColor = UIColor(white: 0.1, alpha: 0.95)
        errorCard.layer.cornerRadius = 24
        errorCard.layer.borderWidth = 1
        errorCard.layer.borderColor = UIColor.white.withAlphaComponent(0.18).cgColor
        errorCard.translatesAutoresizingMaskIntoConstraints = false
        errorCard.isHidden = true
        view.addSubview(errorCard)

        let icon = UIImageView(image: UIImage(systemName: "exclamationmark.triangle.fill"))
        icon.tintColor = .systemOrange
        icon.contentMode = .scaleAspectFit
        icon.translatesAutoresizingMaskIntoConstraints = false

        errorHeadingLabel.text = currentItem.title
        errorHeadingLabel.font = .systemFont(ofSize: 16, weight: .bold)
        errorHeadingLabel.textColor = .white
        errorHeadingLabel.textAlignment = .center
        errorHeadingLabel.numberOfLines = 2

        errorMessageLabel.text = "Stream konnte nicht geöffnet werden."
        errorMessageLabel.font = .systemFont(ofSize: 13)
        errorMessageLabel.textColor = UIColor.white.withAlphaComponent(0.75)
        errorMessageLabel.textAlignment = .center
        errorMessageLabel.numberOfLines = 3

        let retryBtn = makePillButton(title: "Erneut versuchen", bg: .white, fg: .black, action: #selector(retryTapped))
        let nextBtn = makePillButton(title: "Nächste abspielen", bg: UIColor.white.withAlphaComponent(0.2), fg: .white, action: #selector(nextItemTapped))
        nextBtn.isHidden = queue.count <= 1
        let avBtn = makePillButton(title: "Apple AVPlayer testen", bg: UIColor.systemBlue.withAlphaComponent(0.35), fg: .white, action: #selector(openAVPlayerFallback))
        let backBtn = makePillButton(title: "Zurück", bg: UIColor.white.withAlphaComponent(0.14), fg: .white, action: #selector(closeTapped))

        let stack = UIStackView(arrangedSubviews: [icon, errorHeadingLabel, errorMessageLabel, retryBtn, nextBtn, avBtn, backBtn])
        stack.axis = .vertical
        stack.spacing = 9
        stack.alignment = .fill
        stack.translatesAutoresizingMaskIntoConstraints = false
        errorCard.addSubview(stack)

        NSLayoutConstraint.activate([
            icon.heightAnchor.constraint(equalToConstant: 30),
            errorCard.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            errorCard.centerYAnchor.constraint(equalTo: view.centerYAnchor),
            errorCard.widthAnchor.constraint(equalToConstant: 305),
            stack.topAnchor.constraint(equalTo: errorCard.topAnchor, constant: 18),
            stack.bottomAnchor.constraint(equalTo: errorCard.bottomAnchor, constant: -18),
            stack.leadingAnchor.constraint(equalTo: errorCard.leadingAnchor, constant: 18),
            stack.trailingAnchor.constraint(equalTo: errorCard.trailingAnchor, constant: -18)
        ])
    }

    // MARK: - Button Builders

    private func makeCircleIconButton(systemName: String, size: CGFloat, pointSize: CGFloat, action: Selector) -> UIButton {
        let btn = UIButton(type: .system)
        configureCircleIconButton(btn, systemName: systemName, size: size, pointSize: pointSize, action: action)
        return btn
    }

    private func configureCircleIconButton(_ btn: UIButton, systemName: String, size: CGFloat, pointSize: CGFloat, action: Selector) {
        let cfg = UIImage.SymbolConfiguration(pointSize: pointSize, weight: .semibold)
        btn.setImage(UIImage(systemName: systemName, withConfiguration: cfg), for: .normal)
        btn.tintColor = .white
        btn.backgroundColor = UIColor.black.withAlphaComponent(0.5)
        btn.layer.cornerRadius = size / 2
        btn.layer.borderWidth = 1
        btn.layer.borderColor = UIColor.white.withAlphaComponent(0.22).cgColor
        btn.translatesAutoresizingMaskIntoConstraints = false
        NSLayoutConstraint.activate([
            btn.widthAnchor.constraint(equalToConstant: size),
            btn.heightAnchor.constraint(equalToConstant: size)
        ])
        btn.addTarget(self, action: action, for: .touchUpInside)
    }

    private func configureDeckIconButton(_ btn: UIButton, systemName: String, action: Selector) {
        let cfg = UIImage.SymbolConfiguration(pointSize: 17, weight: .semibold)
        btn.setImage(UIImage(systemName: systemName, withConfiguration: cfg), for: .normal)
        btn.tintColor = .white
        btn.backgroundColor = UIColor.white.withAlphaComponent(0.14)
        btn.layer.cornerRadius = 19
        btn.translatesAutoresizingMaskIntoConstraints = false
        NSLayoutConstraint.activate([
            btn.widthAnchor.constraint(equalToConstant: 40),
            btn.heightAnchor.constraint(equalToConstant: 38)
        ])
        btn.addTarget(self, action: action, for: .touchUpInside)
    }

    private func configureFeatureChip(_ btn: UIButton, systemName: String, title: String, action: Selector) {
        let cfg = UIImage.SymbolConfiguration(pointSize: 12, weight: .semibold)
        btn.setImage(UIImage(systemName: systemName, withConfiguration: cfg), for: .normal)
        btn.setTitle(" \(title)", for: .normal)
        btn.tintColor = .white
        btn.setTitleColor(.white, for: .normal)
        btn.titleLabel?.font = .systemFont(ofSize: 11, weight: .semibold)
        btn.titleLabel?.lineBreakMode = .byTruncatingTail
        btn.backgroundColor = UIColor.white.withAlphaComponent(0.12)
        btn.layer.cornerRadius = 15
        btn.translatesAutoresizingMaskIntoConstraints = false
        btn.heightAnchor.constraint(equalToConstant: 32).isActive = true
        btn.addTarget(self, action: action, for: .touchUpInside)
    }

    private func makePillButton(title: String, bg: UIColor, fg: UIColor, action: Selector) -> UIButton {
        let btn = UIButton(type: .system)
        btn.setTitle(title, for: .normal)
        btn.setTitleColor(fg, for: .normal)
        btn.titleLabel?.font = .systemFont(ofSize: 14, weight: .semibold)
        btn.backgroundColor = bg
        btn.layer.cornerRadius = 20
        btn.heightAnchor.constraint(equalToConstant: 42).isActive = true
        btn.addTarget(self, action: action, for: .touchUpInside)
        return btn
    }

    // MARK: - HUD Visibility & Toast

    private func setHudViewsHidden(_ hidden: Bool) {
        topBar.isHidden = hidden
        centerControls.isHidden = hidden
        bottomDeck.isHidden = hidden
        topGradientView.isHidden = hidden
        bottomGradientView.isHidden = hidden
    }

    private func showControls(autoHide: Bool) {
        if isLocked {
            unlockFloatingButton.isHidden = false
            unlockFloatingButton.alpha = 1
            scheduleHideControls()
            return
        }
        controlsVisible = true
        setHudViewsHidden(false)
        UIView.animate(withDuration: 0.2) {
            self.topBar.alpha = 1
            self.centerControls.alpha = 1
            self.bottomDeck.alpha = 1
            self.topGradientView.alpha = 1
            self.bottomGradientView.alpha = 1
        }
        if autoHide {
            scheduleHideControls()
        } else {
            hideTimer?.invalidate()
        }
    }

    private func hideControlsAnimated() {
        hideTimer?.invalidate()
        if isLocked {
            UIView.animate(withDuration: 0.22, animations: {
                self.unlockFloatingButton.alpha = 0
            }, completion: { _ in
                if self.isLocked { self.unlockFloatingButton.isHidden = true }
            })
            return
        }
        controlsVisible = false
        UIView.animate(withDuration: 0.22, animations: {
            self.topBar.alpha = 0
            self.centerControls.alpha = 0
            self.bottomDeck.alpha = 0
            self.topGradientView.alpha = 0
            self.bottomGradientView.alpha = 0
        }, completion: { _ in
            if !self.controlsVisible {
                self.setHudViewsHidden(true)
            }
        })
    }

    @objc private func backgroundTapped() {
        guard errorCard.isHidden else { return }
        if isLocked {
            if unlockFloatingButton.isHidden || unlockFloatingButton.alpha < 0.5 {
                showControls(autoHide: true)
            } else {
                hideControlsAnimated()
            }
            return
        }
        if controlsVisible {
            hideControlsAnimated()
        } else {
            showControls(autoHide: true)
        }
    }

    @objc private func backgroundDoubleTapped(_ gesture: UITapGestureRecognizer) {
        guard !isLocked, !currentItem.isLive, errorCard.isHidden else { return }
        let pt = gesture.location(in: view)
        if pt.x < view.bounds.width * 0.42 {
            rewind10Tapped()
        } else if pt.x > view.bounds.width * 0.58 {
            forward10Tapped()
        } else {
            playPauseTapped()
        }
    }

    @objc private func handleSwipeUp() {
        guard !isLocked, currentItem.isLive, queue.count > 1 else { return }
        nextItemTapped()
    }

    @objc private func handleSwipeDown() {
        guard !isLocked, currentItem.isLive, queue.count > 1 else { return }
        prevItemTapped()
    }

    private func scheduleHideControls() {
        hideTimer?.invalidate()
        hideTimer = Timer.scheduledTimer(withTimeInterval: 6.5, repeats: false) { [weak self] _ in
            guard let self = self else { return }
            let playing = self.mediaPlayer?.isPlaying ?? false
            guard playing, !self.isScrubbing, self.presentedViewController == nil, self.errorCard.isHidden else { return }
            self.hideControlsAnimated()
        }
    }

    private func showToast(_ text: String) {
        toastTimer?.invalidate()
        toastLabel.text = "   \(text)   "
        UIView.animate(withDuration: 0.16) {
            self.toastLabel.alpha = 1
        }
        toastTimer = Timer.scheduledTimer(withTimeInterval: 1.8, repeats: false) { [weak self] _ in
            UIView.animate(withDuration: 0.25) {
                self?.toastLabel.alpha = 0
            }
        }
    }

    // MARK: - Transport & Feature Actions

    @objc private func playPauseTapped() {
        guard let player = mediaPlayer else { return }
        if player.isPlaying {
            player.pause()
            updatePlayPauseIcons(isPlaying: false)
            showToast("Pause")
            showControls(autoHide: false)
        } else {
            player.play()
            updatePlayPauseIcons(isPlaying: true)
            showToast("Wiedergabe")
            showControls(autoHide: true)
        }
    }

    @objc private func rewind10Tapped() {
        guard !currentItem.isLive else { return }
        mediaPlayer?.jumpBackward(10)
        showToast("⏪ -10 Sek.")
        showControls(autoHide: true)
    }

    @objc private func forward10Tapped() {
        guard !currentItem.isLive else { return }
        mediaPlayer?.jumpForward(10)
        showToast("+10 Sek. ⏩")
        showControls(autoHide: true)
    }

    @objc private func rewind30Tapped() {
        guard !currentItem.isLive else { return }
        mediaPlayer?.jumpBackward(30)
        showToast("⏪ -30 Sek.")
        showControls(autoHide: true)
    }

    @objc private func forward30Tapped() {
        guard !currentItem.isLive else { return }
        mediaPlayer?.jumpForward(30)
        showToast("+30 Sek. ⏩")
        showControls(autoHide: true)
    }

    @objc private func prevItemTapped() {
        guard queue.count > 1 else { return }
        reportCurrentProgressIfNeeded()
        if currentItem.isLive {
            currentIndex = (currentIndex - 1 + queue.count) % queue.count
        } else {
            guard currentIndex > 0 else { return }
            currentIndex -= 1
        }
        loadCurrentItem(useSavedStartPosition: false)
        showToast("⏮ \(currentItem.title)")
    }

    @objc private func nextItemTapped() {
        guard queue.count > 1 else { return }
        reportCurrentProgressIfNeeded()
        if currentItem.isLive {
            currentIndex = (currentIndex + 1) % queue.count
        } else {
            guard currentIndex + 1 < queue.count else { return }
            currentIndex += 1
        }
        loadCurrentItem(useSavedStartPosition: false)
        showToast("⏭ \(currentItem.title)")
    }

    @objc private func queueTapped() {
        guard queue.count > 1 else { return }
        hideTimer?.invalidate()
        let heading = currentItem.isLive ? "Sender wechseln" : "Folge / Titel wählen"
        let sheet = UIAlertController(title: heading, message: nil, preferredStyle: .actionSheet)
        let windowStart = max(0, currentIndex - 25)
        let windowEnd = min(queue.count, windowStart + 60)
        for idx in windowStart..<windowEnd {
            let entry = queue[idx]
            let prefix = idx == currentIndex ? "▶ " : ""
            let label = entry.subtitle.isEmpty ? "\(prefix)\(entry.title)" : "\(prefix)\(entry.title) · \(entry.subtitle)"
            sheet.addAction(UIAlertAction(title: label, style: .default) { [weak self] _ in
                guard let self = self else { return }
                if idx != self.currentIndex {
                    self.reportCurrentProgressIfNeeded()
                    self.currentIndex = idx
                    self.loadCurrentItem(useSavedStartPosition: false)
                } else {
                    self.scheduleHideControls()
                }
            })
        }
        sheet.addAction(UIAlertAction(title: "Abbrechen", style: .cancel) { [weak self] _ in
            self?.scheduleHideControls()
        })
        if let pop = sheet.popoverPresentationController {
            pop.sourceView = queueButton
            pop.sourceRect = queueButton.bounds
        }
        present(sheet, animated: true)
    }

    @objc private func sliderTouchDown() {
        isScrubbing = true
        hideTimer?.invalidate()
    }

    @objc private func sliderValueChanged() {
        guard !currentItem.isLive, let totalMs = mediaPlayer?.media?.length.intValue, totalMs > 0 else { return }
        let targetSec = Int(Double(totalMs) / 1000.0 * Double(slider.value))
        timeLabel.text = Self.formatSeconds(targetSec)
    }

    @objc private func sliderTouchUp() {
        isScrubbing = false
        if let player = mediaPlayer, player.isSeekable {
            player.position = slider.value
            lastKnownPosition = slider.value
        }
        scheduleHideControls()
    }

    @objc private func muteTapped() {
        isMuted.toggle()
        applyMuteState()
        showToast(isMuted ? "Stumm" : "Ton ein")
        showControls(autoHide: true)
    }

    private func applyMuteState() {
        mediaPlayer?.audio?.isMuted = isMuted
        mediaPlayer?.audio?.volume = isMuted ? 0 : 100
        let iconName = isMuted ? "speaker.slash.fill" : "speaker.wave.2.fill"
        let cfg = UIImage.SymbolConfiguration(pointSize: 12, weight: .semibold)
        muteButton.setImage(UIImage(systemName: iconName, withConfiguration: cfg), for: .normal)
        muteButton.setTitle(isMuted ? " Stumm" : " Ton", for: .normal)
    }

    @objc private func speedTapped() {
        guard !currentItem.isLive else { return }
        hideTimer?.invalidate()
        let rates: [Float] = [0.5, 0.75, 1.0, 1.25, 1.5, 2.0]
        let sheet = UIAlertController(title: "Wiedergabegeschwindigkeit", message: nil, preferredStyle: .actionSheet)
        for r in rates {
            let lbl = r == 1.0 ? "1.0× (Normal)" : String(format: "%.2g×", r)
            let prefix = abs(currentRate - r) < 0.01 ? "✓ " : ""
            sheet.addAction(UIAlertAction(title: "\(prefix)\(lbl)", style: .default) { [weak self] _ in
                guard let self = self else { return }
                self.currentRate = r
                self.mediaPlayer?.rate = r
                let shortLbl = String(format: "%.2g×", r)
                self.speedButton.setTitle(" \(shortLbl)", for: .normal)
                self.showToast("Geschwindigkeit: \(shortLbl)")
                self.scheduleHideControls()
            })
        }
        sheet.addAction(UIAlertAction(title: "Abbrechen", style: .cancel) { [weak self] _ in
            self?.scheduleHideControls()
        })
        if let pop = sheet.popoverPresentationController {
            pop.sourceView = speedButton
            pop.sourceRect = speedButton.bounds
        }
        present(sheet, animated: true)
    }

    @objc private func zoomTapped() {
        zoomStep = (zoomStep + 1) % 3
        applyZoomScale()
        let label: String
        switch zoomStep {
        case 1: label = "Zoom (118 %)"
        case 2: label = "Vollbild (135 %)"
        default: label = "Einpassen (Original)"
        }
        showToast("Bildformat: \(label)")
        showControls(autoHide: true)
    }

    private func applyZoomScale() {
        let scale: Float
        let shortTitle: String
        switch zoomStep {
        case 1:
            scale = 1.18
            shortTitle = "Zoom"
        case 2:
            scale = 1.35
            shortTitle = "Voll"
        default:
            scale = 0.0
            shortTitle = "Format"
        }
        mediaPlayer?.scaleFactor = scale
        zoomButton.setTitle(" \(shortTitle)", for: .normal)
    }

    @objc private func lockTapped() {
        isLocked = true
        setHudViewsHidden(true)
        unlockFloatingButton.isHidden = false
        unlockFloatingButton.alpha = 1
        showToast("Touch-Steuerung gesperrt")
        scheduleHideControls()
    }

    @objc private func unlockTapped() {
        isLocked = false
        unlockFloatingButton.isHidden = true
        showToast("Entsperrt")
        showControls(autoHide: true)
    }

    @objc private func audioTracksTapped() {
        guard let player = mediaPlayer else { return }
        hideTimer?.invalidate()
        let names = player.audioTrackNames
        let indexes = player.audioTrackIndexes
        let current = player.currentAudioTrackIndex

        let sheet = UIAlertController(title: "Tonspur wählen", message: nil, preferredStyle: .actionSheet)
        if names.isEmpty {
            sheet.message = "Keine alternativen Tonspuren im Stream gemeldet."
        }
        for i in 0..<min(names.count, indexes.count) {
            let name = String(describing: names[i])
            let idx = (indexes[i] as? NSNumber)?.int32Value ?? Int32(i)
            let prefix = idx == current ? "✓ " : ""
            sheet.addAction(UIAlertAction(title: "\(prefix)\(name)", style: .default) { [weak self] _ in
                self?.mediaPlayer?.currentAudioTrackIndex = idx
                self?.showToast("Tonspur: \(name)")
                self?.scheduleHideControls()
            })
        }
        sheet.addAction(UIAlertAction(title: "Abbrechen", style: .cancel) { [weak self] _ in
            self?.scheduleHideControls()
        })
        if let pop = sheet.popoverPresentationController {
            pop.sourceView = audioTrackButton
            pop.sourceRect = audioTrackButton.bounds
        }
        present(sheet, animated: true)
    }

    @objc private func subtitleTracksTapped() {
        guard let player = mediaPlayer else { return }
        hideTimer?.invalidate()
        let names = player.videoSubTitlesNames
        let indexes = player.videoSubTitlesIndexes
        let current = player.currentVideoSubTitleIndex

        let sheet = UIAlertController(title: "Untertitel wählen", message: nil, preferredStyle: .actionSheet)
        let offPrefix = current == -1 ? "✓ " : ""
        sheet.addAction(UIAlertAction(title: "\(offPrefix)Aus", style: .default) { [weak self] _ in
            self?.mediaPlayer?.currentVideoSubTitleIndex = -1
            self?.showToast("Untertitel: Aus")
            self?.scheduleHideControls()
        })
        for i in 0..<min(names.count, indexes.count) {
            let name = String(describing: names[i])
            let idx = (indexes[i] as? NSNumber)?.int32Value ?? Int32(i)
            if idx == -1 { continue }
            let prefix = idx == current ? "✓ " : ""
            sheet.addAction(UIAlertAction(title: "\(prefix)\(name)", style: .default) { [weak self] _ in
                self?.mediaPlayer?.currentVideoSubTitleIndex = idx
                self?.showToast("Untertitel: \(name)")
                self?.scheduleHideControls()
            })
        }
        sheet.addAction(UIAlertAction(title: "Abbrechen", style: .cancel) { [weak self] _ in
            self?.scheduleHideControls()
        })
        if let pop = sheet.popoverPresentationController {
            pop.sourceView = subtitleTrackButton
            pop.sourceRect = subtitleTrackButton.bounds
        }
        present(sheet, animated: true)
    }

    @objc private func retryTapped() {
        loadCurrentItem(useSavedStartPosition: true)
    }

    @objc private func openAVPlayerFallback() {
        mediaPlayer?.stop()
        let headers = ["User-Agent": "VLC/3.0.20 LibVLC/3.0.20"]
        let asset = AVURLAsset(url: currentItem.url, options: ["AVURLAssetHTTPHeaderFieldsKey": headers])
        let player = AVPlayer(playerItem: AVPlayerItem(asset: asset))
        let vc = AVPlayerViewController()
        vc.player = player
        vc.allowsPictureInPicturePlayback = true
        present(vc, animated: true) {
            player.play()
        }
    }

    private func reportCurrentProgressIfNeeded(overrideProgress: Float? = nil) {
        let item = currentItem
        guard !item.isLive else { return }
        let pos = overrideProgress ?? lastKnownPosition
        guard pos > 0.005 else { return }
        onProgressUpdate?(item.itemId, item.episodeId, pos)
    }

    @objc private func closeTapped() {
        reportCurrentProgressIfNeeded()
        hideTimer?.invalidate()
        toastTimer?.invalidate()
        teardownRemoteCommands()
        teardownPlayer()
        dismiss(animated: true)
    }

    private func updatePlayPauseIcons(isPlaying: Bool) {
        let iconName = isPlaying ? "pause.fill" : "play.fill"
        centerPlayPauseButton.setImage(
            UIImage(systemName: iconName, withConfiguration: UIImage.SymbolConfiguration(pointSize: 28, weight: .bold)),
            for: .normal
        )
        bottomPlayPauseButton.setImage(
            UIImage(systemName: iconName, withConfiguration: UIImage.SymbolConfiguration(pointSize: 20, weight: .bold)),
            for: .normal
        )
    }

    private static func formatSeconds(_ totalSec: Int) -> String {
        let s = max(0, totalSec)
        let h = s / 3600
        let m = (s % 3600) / 60
        let sec = s % 60
        return h > 0 ? String(format: "%d:%02d:%02d", h, m, sec) : String(format: "%02d:%02d", m, sec)
    }

    // MARK: - VLCMediaPlayerDelegate

    func mediaPlayerStateChanged(_ aNotification: Notification) {
        DispatchQueue.main.async { [weak self] in
            guard let self = self, let player = self.mediaPlayer else { return }
            defer { self.refreshNowPlaying() }
            switch player.state {
            case .opening, .buffering:
                self.spinner.startAnimating()
            case .playing:
                self.spinner.stopAnimating()
                self.errorCard.isHidden = true
                self.updatePlayPauseIcons(isPlaying: true)
                let item = self.currentItem
                if !self.didApplyInitialSeek && !item.isLive && item.startPosition > 0.02 && item.startPosition < 0.94 && player.isSeekable {
                    self.didApplyInitialSeek = true
                    player.position = item.startPosition
                }
                self.scheduleHideControls()
            case .paused:
                self.spinner.stopAnimating()
                self.updatePlayPauseIcons(isPlaying: false)
                self.hideTimer?.invalidate()
            case .ended:
                self.spinner.stopAnimating()
                if !self.currentItem.isLive {
                    self.lastKnownPosition = 1.0
                    self.reportCurrentProgressIfNeeded(overrideProgress: 1.0)
                    if self.autoPlayNext && self.currentIndex + 1 < self.queue.count {
                        self.currentIndex += 1
                        self.loadCurrentItem(useSavedStartPosition: false)
                        self.showToast("⏭ Nächste: \(self.currentItem.title)")
                    } else {
                        self.closeTapped()
                    }
                }
            case .error:
                self.spinner.stopAnimating()
                self.errorMessageLabel.text = "Stream konnte von VLCKit nicht geöffnet werden. Server oder Verbindung prüfen."
                self.errorCard.isHidden = false
                self.isLocked = false
                self.unlockFloatingButton.isHidden = true
                self.showControls(autoHide: false)
            case .stopped, .esAdded:
                break
            @unknown default:
                break
            }
        }
    }

    func mediaPlayerTimeChanged(_ aNotification: Notification) {
        DispatchQueue.main.async { [weak self] in
            guard let self = self, let player = self.mediaPlayer else { return }
            self.spinner.stopAnimating()
            if !self.currentItem.isLive && !self.isScrubbing {
                let pos = player.position
                if pos.isFinite && pos >= 0 && pos <= 1 {
                    self.slider.value = pos
                    self.lastKnownPosition = pos
                    if abs(pos - self.lastReportedPosition) >= 0.03 {
                        self.lastReportedPosition = pos
                        self.reportCurrentProgressIfNeeded(overrideProgress: pos)
                    }
                }
                self.timeLabel.text = player.time.stringValue
                if Int(player.time.intValue / 1000) % 5 == 0 { self.refreshNowPlaying() }
                if let rem = player.remainingTime?.stringValue, !rem.isEmpty {
                    self.remainingLabel.text = rem
                } else if let len = player.media?.length.stringValue, !len.isEmpty {
                    self.remainingLabel.text = len
                }
            }
        }
    }
}

/// Gradient backdrop that never intercepts touch events.
private final class GradientPassthroughView: UIView {
    override class var layerClass: AnyClass { CAGradientLayer.self }

    init(topToBottom: Bool) {
        super.init(frame: .zero)
        isUserInteractionEnabled = false
        guard let grad = layer as? CAGradientLayer else { return }
        if topToBottom {
            grad.colors = [UIColor.black.withAlphaComponent(0.82).cgColor, UIColor.clear.cgColor]
        } else {
            grad.colors = [UIColor.clear.cgColor, UIColor.black.withAlphaComponent(0.88).cgColor]
        }
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }
}
