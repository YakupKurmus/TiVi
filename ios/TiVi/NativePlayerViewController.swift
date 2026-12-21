import AVFoundation
import AVKit
import MediaPlayer
import UIKit

struct NativeQueueItem {
    let url: URL
    let title: String
    let subtitle: String
    let group: String
    let isLive: Bool
    let itemId: String
    let episodeId: String
    let startPosition: Float
}

/// Native full-screen iOS video player backed by Hybrid KSPlayer (AVPlayer for HLS/MP4 + FFmpeg/Metal for MKV/TS),
/// with original clean HUD layout, transparent glass Live-TV playlist overlay, AirPlay, Chromecast, Bluetooth & background audio.
final class NativePlayerViewController: UIViewController, UITableViewDataSource, UITableViewDelegate {
    private var queue: [NativeQueueItem]
    private var currentIndex: Int
    private let autoPlayNext: Bool
    private let onProgressUpdate: ((String, String, Float) -> Void)?

    private var mediaPlayer: KSEngine?
    private var videoContainerView = UIView()
    private var tapBackgroundView = UIView()
    private var didApplyInitialSeek = false
    private var isScrubbing = false
    private var controlsVisible = true
    private var zoomFill = false
    private var hideTimer: Timer?
    private var toastTimer: Timer?
    private var lastKnownPosition: Float = 0
    private var lastReportedPosition: Float = 0
    private var remoteTargets: [(MPRemoteCommand, Any)] = []
    private var wasPlayingBeforeBackground = false
    private var resumeAfterInterruption = false

    // Original clean HUD views
    private let topGradientView = GradientPassthroughView(topToBottom: true)
    private let bottomGradientView = GradientPassthroughView(topToBottom: false)
    private let topBar = UIStackView()
    private let titleLabel = UILabel()
    private let subtitleLabel = UILabel()
    private let listButton = UIButton(type: .system)
    private let audioButton = UIButton(type: .system)
    private let subtitleButton = UIButton(type: .system)
    private let zoomButton = UIButton(type: .system)

    // Transparent frosted-glass playlist overlay (Groups + Channels)
    private let playlistBackdrop = UIView()
    private let playlistGlass = UIVisualEffectView(effect: UIBlurEffect(style: .systemUltraThinMaterialDark))
    private let playlistHeaderLabel = UILabel()
    private let groupScrollView = UIScrollView()
    private let groupStackView = UIStackView()
    private let playlistTableView = UITableView(frame: .zero, style: .plain)
    private var availableGroups: [String] = ["Alle"]
    private var selectedGroup: String = "Alle"
    private var filteredIndices: [Int] = []
    private var isPlaylistVisible = false

    private let centerControls = UIStackView()
    private let prevButton = UIButton(type: .system)
    private let rewindButton = UIButton(type: .system)
    private let playPauseButton = UIButton(type: .system)
    private let forwardButton = UIButton(type: .system)
    private let nextButton = UIButton(type: .system)

    private let bottomBar = UIView()
    private let timeLabel = UILabel()
    private let remainingLabel = UILabel()
    private let slider = UISlider()
    private let liveBadge = UILabel()

    private let spinner = UIActivityIndicatorView(style: .large)
    private let toastLabel = UILabel()
    private let errorCard = UIView()
    private let errorHeadingLabel = UILabel()
    private let errorMessageLabel = UILabel()

    private var currentItem: NativeQueueItem {
        let safeIdx = max(0, min(currentIndex, queue.count - 1))
        return queue[safeIdx]
    }

    init(
        queue: [NativeQueueItem],
        initialIndex: Int,
        autoPlayNext: Bool,
        onProgressUpdate: ((String, String, Float) -> Void)? = nil
    ) {
        self.queue = queue
        self.currentIndex = max(0, min(initialIndex, max(0, queue.count - 1)))
        self.autoPlayNext = autoPlayNext
        self.onProgressUpdate = onProgressUpdate
        super.init(nibName: nil, bundle: nil)
        modalPresentationStyle = .fullScreen
        modalTransitionStyle = .coverVertical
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

    // MARK: - Audio Session, Bluetooth / AirPods & Background

    private func configureAudioSession() {
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback, mode: .moviePlayback, options: [])
            try session.setActive(true)
        } catch {
            // Best effort
        }
        setupRemoteCommands()
        registerSystemObservers()
    }

    private func setupRemoteCommands() {
        for (cmd, token) in remoteTargets { cmd.removeTarget(token) }
        remoteTargets.removeAll()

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
            if p.isPlaying { p.pause() }
            self?.refreshNowPlaying()
        }
        bind(cc.togglePlayPauseCommand) { [weak self] in
            guard let self = self, let p = self.mediaPlayer else { return }
            if p.isPlaying { p.pause() } else { p.play() }
            self.refreshNowPlaying()
        }
        bind(cc.nextTrackCommand) { [weak self] in self?.nextTapped() }
        bind(cc.previousTrackCommand) { [weak self] in self?.prevTapped() }

        cc.skipForwardCommand.preferredIntervals = [30]
        cc.skipBackwardCommand.preferredIntervals = [10]
        bind(cc.skipForwardCommand) { [weak self] in self?.mediaPlayer?.jump(by: 30) }
        bind(cc.skipBackwardCommand) { [weak self] in self?.mediaPlayer?.jump(by: -10) }

        cc.changePlaybackPositionCommand.isEnabled = true
        let posToken = cc.changePlaybackPositionCommand.addTarget { [weak self] event in
            guard let e = event as? MPChangePlaybackPositionCommandEvent else { return .commandFailed }
            DispatchQueue.main.async {
                guard let self = self, let p = self.mediaPlayer, !self.currentItem.isLive,
                      p.lengthMs > 0, p.isSeekable else { return }
                p.seek(toSeconds: e.positionTime)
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
        NotificationCenter.default.removeObserver(self)
    }

    private func refreshNowPlaying() {
        guard let p = mediaPlayer else { return }
        let item = currentItem
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: item.title,
            MPNowPlayingInfoPropertyIsLiveStream: item.isLive,
            MPNowPlayingInfoPropertyPlaybackRate: p.isPlaying ? Double(p.rate) : 0.0,
            MPNowPlayingInfoPropertyDefaultPlaybackRate: 1.0
        ]
        if !item.subtitle.isEmpty { info[MPMediaItemPropertyArtist] = item.subtitle }
        if !item.isLive {
            let elapsed = Double(max(0, p.timeMs)) / 1000.0
            let total = Double(max(0, p.lengthMs)) / 1000.0
            info[MPNowPlayingInfoPropertyElapsedPlaybackTime] = elapsed
            if total > 0 { info[MPMediaItemPropertyPlaybackDuration] = total }
        }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
        MPNowPlayingInfoCenter.default().playbackState = p.isPlaying ? .playing : .paused
        let cc = MPRemoteCommandCenter.shared()
        cc.nextTrackCommand.isEnabled = currentIndex + 1 < queue.count
        cc.previousTrackCommand.isEnabled = currentIndex > 0
        cc.skipForwardCommand.isEnabled = !item.isLive
        cc.skipBackwardCommand.isEnabled = !item.isLive
        cc.changePlaybackPositionCommand.isEnabled = !item.isLive
    }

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
        p.handleEnterBackground()
        try? AVAudioSession.sharedInstance().setActive(true)
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { [weak self] in
            guard let self = self, let p = self.mediaPlayer else { return }
            if self.wasPlayingBeforeBackground && !p.isPlaying { p.play() }
            self.refreshNowPlaying()
        }
    }

    @objc private func appWillEnterForeground() {
        mediaPlayer?.handleEnterForeground()
        refreshNowPlaying()
    }

    @objc private func audioInterrupted(_ note: Notification) {
        guard let raw = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt,
              let type = AVAudioSession.InterruptionType(rawValue: raw) else { return }
        DispatchQueue.main.async { [weak self] in
            guard let self = self, let p = self.mediaPlayer else { return }
            if type == .began {
                self.resumeAfterInterruption = p.isPlaying
                if p.isPlaying { p.pause() }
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
        DispatchQueue.main.async { [weak self] in
            guard let p = self?.mediaPlayer else { return }
            if p.isPlaying { p.pause() }
            self?.refreshNowPlaying()
        }
    }

    // MARK: - Player Lifecycle

    private func teardownPlayer() {
        mediaPlayer?.onState = nil
        mediaPlayer?.onTick = nil
        mediaPlayer?.stop()
        mediaPlayer?.view.removeFromSuperview()
        mediaPlayer = nil
    }

    private func rebuildPlayer() {
        teardownPlayer()
        let engine = KSEngine()
        engine.view.frame = videoContainerView.bounds
        engine.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        videoContainerView.addSubview(engine.view)
        engine.onState = { [weak self] st in self?.handleEngineState(st) }
        engine.onTick = { [weak self] in self?.handleEngineTick() }
        mediaPlayer = engine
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

        updateModeUI()
        rebuildPlayer()

        if CastManager.shared.isCasting {
            spinner.stopAnimating()
            CastManager.shared.castMedia(
                url: item.url,
                title: item.title,
                subtitle: item.subtitle,
                isLive: item.isLive,
                startTime: 0
            )
            updatePlayPauseIcon(isPlaying: false)
            showControls(autoHide: true)
            return
        }

        mediaPlayer?.setFill(zoomFill)
        mediaPlayer?.open(url: item.url, isLive: item.isLive)
        updatePlayPauseIcon(isPlaying: true)
        showControls(autoHide: true)
    }

    private func updateModeUI() {
        let item = currentItem
        let isLive = item.isLive
        let hasMultiple = queue.count > 1

        titleLabel.text = item.title
        subtitleLabel.text = item.subtitle
        subtitleLabel.isHidden = item.subtitle.isEmpty
        errorHeadingLabel.text = item.title

        timeLabel.isHidden = isLive
        remainingLabel.isHidden = isLive
        slider.isHidden = isLive
        liveBadge.isHidden = !isLive

        rewindButton.isHidden = isLive
        forwardButton.isHidden = isLive
        prevButton.isHidden = !hasMultiple
        nextButton.isHidden = !hasMultiple
        prevButton.isEnabled = isLive ? hasMultiple : currentIndex > 0
        nextButton.isEnabled = isLive ? hasMultiple : currentIndex + 1 < queue.count
        prevButton.alpha = prevButton.isEnabled ? 1.0 : 0.35
        nextButton.alpha = nextButton.isEnabled ? 1.0 : 0.35
    }

    // MARK: - Original Clean Layout

    private func setupViews() {
        // 1. Video surface (never intercepts touches)
        videoContainerView.backgroundColor = .black
        videoContainerView.isUserInteractionEnabled = false
        videoContainerView.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(videoContainerView)

        // 2. Dedicated tap/gesture layer behind HUD buttons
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

        let swipeUp = UISwipeGestureRecognizer(target: self, action: #selector(handleSwipeUp))
        swipeUp.direction = .up
        let swipeDown = UISwipeGestureRecognizer(target: self, action: #selector(handleSwipeDown))
        swipeDown.direction = .down
        let swipeRight = UISwipeGestureRecognizer(target: self, action: #selector(playlistButtonTapped))
        swipeRight.direction = .right
        tapBackgroundView.addGestureRecognizer(swipeUp)
        tapBackgroundView.addGestureRecognizer(swipeDown)
        tapBackgroundView.addGestureRecognizer(swipeRight)

        // 3. Soft gradients
        topGradientView.translatesAutoresizingMaskIntoConstraints = false
        bottomGradientView.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(topGradientView)
        view.addSubview(bottomGradientView)

        // 4. Original Top Bar: Close + Title/Subtitle + List + Audio + Subtitles + Zoom + AirPlay + Chromecast
        let closeBtn = makeGlassIconButton(systemName: "xmark", action: #selector(closeTapped))

        listButton.setImage(UIImage(systemName: "list.bullet"), for: .normal)
        styleGlassButton(listButton)
        listButton.addTarget(self, action: #selector(playlistButtonTapped), for: .touchUpInside)

        audioButton.setImage(UIImage(systemName: "speaker.wave.2.fill"), for: .normal)
        styleGlassButton(audioButton)
        audioButton.addTarget(self, action: #selector(audioTracksTapped), for: .touchUpInside)

        subtitleButton.setImage(UIImage(systemName: "captions.bubble.fill"), for: .normal)
        styleGlassButton(subtitleButton)
        subtitleButton.addTarget(self, action: #selector(subtitleTracksTapped), for: .touchUpInside)

        zoomButton.setImage(UIImage(systemName: "arrow.up.left.and.arrow.down.right"), for: .normal)
        styleGlassButton(zoomButton)
        zoomButton.addTarget(self, action: #selector(zoomTapped), for: .touchUpInside)

        let routePicker = AVRoutePickerView()
        routePicker.tintColor = .white
        routePicker.activeTintColor = .systemBlue
        routePicker.backgroundColor = UIColor.white.withAlphaComponent(0.16)
        routePicker.layer.cornerRadius = 19
        routePicker.clipsToBounds = true
        routePicker.translatesAutoresizingMaskIntoConstraints = false
        NSLayoutConstraint.activate([
            routePicker.widthAnchor.constraint(equalToConstant: 38),
            routePicker.heightAnchor.constraint(equalToConstant: 38)
        ])

        let castButton = CastManager.shared.makeCastButton()
        castButton.backgroundColor = UIColor.white.withAlphaComponent(0.16)
        castButton.layer.cornerRadius = 19
        castButton.translatesAutoresizingMaskIntoConstraints = false
        NSLayoutConstraint.activate([
            castButton.widthAnchor.constraint(equalToConstant: 38),
            castButton.heightAnchor.constraint(equalToConstant: 38)
        ])

        CastManager.shared.onCastStarted = { [weak self] in
            guard let self = self else { return }
            let item = self.currentItem
            let pos = self.mediaPlayer?.currentTime ?? 0
            self.mediaPlayer?.pause()
            self.updatePlayPauseIcon(isPlaying: false)
            CastManager.shared.castMedia(
                url: item.url,
                title: item.title,
                subtitle: item.subtitle,
                isLive: item.isLive,
                startTime: pos
            )
            self.showToast("Übertragung an Chromecast gestartet")
        }
        CastManager.shared.onCastEnded = { [weak self] resumePos in
            guard let self = self else { return }
            if !self.currentItem.isLive && resumePos > 1 {
                self.mediaPlayer?.seek(toSeconds: resumePos)
            }
            self.mediaPlayer?.play()
            self.updatePlayPauseIcon(isPlaying: true)
            self.showToast("Wiedergabe wieder auf iPhone")
        }

        titleLabel.font = .systemFont(ofSize: 17, weight: .bold)
        titleLabel.textColor = .white
        titleLabel.lineBreakMode = .byTruncatingTail

        subtitleLabel.font = .systemFont(ofSize: 13, weight: .medium)
        subtitleLabel.textColor = UIColor.white.withAlphaComponent(0.72)
        subtitleLabel.lineBreakMode = .byTruncatingTail

        let titleStack = UIStackView(arrangedSubviews: [titleLabel, subtitleLabel])
        titleStack.axis = .vertical
        titleStack.spacing = 2
        titleStack.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)

        topBar.axis = .horizontal
        topBar.alignment = .center
        topBar.spacing = 8
        topBar.translatesAutoresizingMaskIntoConstraints = false
        topBar.addArrangedSubview(closeBtn)
        topBar.addArrangedSubview(titleStack)
        topBar.addArrangedSubview(listButton)
        topBar.addArrangedSubview(audioButton)
        topBar.addArrangedSubview(subtitleButton)
        topBar.addArrangedSubview(zoomButton)
        topBar.addArrangedSubview(routePicker)
        topBar.addArrangedSubview(castButton)
        view.addSubview(topBar)

        // 5. Original Center Playback Controls
        configureCenterButton(prevButton, systemName: "backward.end.fill", size: 46, pointSize: 20, action: #selector(prevTapped))
        configureCenterButton(rewindButton, systemName: "gobackward.10", size: 52, pointSize: 24, action: #selector(rewindTapped))

        playPauseButton.setImage(UIImage(systemName: "pause.fill", withConfiguration: UIImage.SymbolConfiguration(pointSize: 30, weight: .bold)), for: .normal)
        playPauseButton.tintColor = .black
        playPauseButton.backgroundColor = .white
        playPauseButton.layer.cornerRadius = 34
        playPauseButton.translatesAutoresizingMaskIntoConstraints = false
        playPauseButton.addTarget(self, action: #selector(playPauseTapped), for: .touchUpInside)
        NSLayoutConstraint.activate([
            playPauseButton.widthAnchor.constraint(equalToConstant: 68),
            playPauseButton.heightAnchor.constraint(equalToConstant: 68)
        ])

        configureCenterButton(forwardButton, systemName: "goforward.10", size: 52, pointSize: 24, action: #selector(forwardTapped))
        configureCenterButton(nextButton, systemName: "forward.end.fill", size: 46, pointSize: 20, action: #selector(nextTapped))

        centerControls.axis = .horizontal
        centerControls.alignment = .center
        centerControls.spacing = 22
        centerControls.translatesAutoresizingMaskIntoConstraints = false
        centerControls.addArrangedSubview(prevButton)
        centerControls.addArrangedSubview(rewindButton)
        centerControls.addArrangedSubview(playPauseButton)
        centerControls.addArrangedSubview(forwardButton)
        centerControls.addArrangedSubview(nextButton)
        view.addSubview(centerControls)

        // 6. Original Clean Bottom Bar (Scrubber for VOD, LIVE pill for Live TV)
        bottomBar.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(bottomBar)

        timeLabel.text = "00:00"
        timeLabel.font = .monospacedDigitSystemFont(ofSize: 12, weight: .semibold)
        timeLabel.textColor = .white
        timeLabel.translatesAutoresizingMaskIntoConstraints = false

        remainingLabel.text = "--:--"
        remainingLabel.font = .monospacedDigitSystemFont(ofSize: 12, weight: .semibold)
        remainingLabel.textColor = UIColor.white.withAlphaComponent(0.75)
        remainingLabel.textAlignment = .right
        remainingLabel.translatesAutoresizingMaskIntoConstraints = false

        slider.minimumValue = 0
        slider.maximumValue = 1
        slider.value = 0
        slider.minimumTrackTintColor = .white
        slider.maximumTrackTintColor = UIColor.white.withAlphaComponent(0.3)
        slider.translatesAutoresizingMaskIntoConstraints = false
        slider.addTarget(self, action: #selector(sliderTouchDown), for: .touchDown)
        slider.addTarget(self, action: #selector(sliderValueChanged), for: .valueChanged)
        slider.addTarget(self, action: #selector(sliderTouchUp), for: [.touchUpInside, .touchUpOutside, .touchCancel])

        liveBadge.text = "  ● LIVE  "
        liveBadge.font = .systemFont(ofSize: 12, weight: .bold)
        liveBadge.textColor = .white
        liveBadge.backgroundColor = UIColor.systemRed.withAlphaComponent(0.85)
        liveBadge.layer.cornerRadius = 11
        liveBadge.clipsToBounds = true
        liveBadge.translatesAutoresizingMaskIntoConstraints = false

        bottomBar.addSubview(timeLabel)
        bottomBar.addSubview(slider)
        bottomBar.addSubview(remainingLabel)
        bottomBar.addSubview(liveBadge)

        spinner.color = .white
        spinner.hidesWhenStopped = true
        spinner.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(spinner)

        toastLabel.font = .systemFont(ofSize: 13, weight: .semibold)
        toastLabel.textColor = .white
        toastLabel.backgroundColor = UIColor.black.withAlphaComponent(0.72)
        toastLabel.layer.cornerRadius = 16
        toastLabel.clipsToBounds = true
        toastLabel.textAlignment = .center
        toastLabel.alpha = 0
        toastLabel.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(toastLabel)

        setupErrorCard()
        setupPlaylistOverlay()

        let safe = view.safeAreaLayoutGuide
        NSLayoutConstraint.activate([
            videoContainerView.topAnchor.constraint(equalTo: view.topAnchor),
            videoContainerView.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            videoContainerView.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            videoContainerView.bottomAnchor.constraint(equalTo: view.bottomAnchor),

            tapBackgroundView.topAnchor.constraint(equalTo: view.topAnchor),
            tapBackgroundView.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            tapBackgroundView.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            tapBackgroundView.bottomAnchor.constraint(equalTo: view.bottomAnchor),

            topGradientView.topAnchor.constraint(equalTo: view.topAnchor),
            topGradientView.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            topGradientView.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            topGradientView.heightAnchor.constraint(equalToConstant: 120),

            bottomGradientView.bottomAnchor.constraint(equalTo: view.bottomAnchor),
            bottomGradientView.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            bottomGradientView.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            bottomGradientView.heightAnchor.constraint(equalToConstant: 130),

            topBar.topAnchor.constraint(equalTo: safe.topAnchor, constant: 12),
            topBar.leadingAnchor.constraint(equalTo: safe.leadingAnchor, constant: 16),
            topBar.trailingAnchor.constraint(equalTo: safe.trailingAnchor, constant: -16),

            centerControls.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            centerControls.centerYAnchor.constraint(equalTo: view.centerYAnchor),

            bottomBar.leadingAnchor.constraint(equalTo: safe.leadingAnchor, constant: 18),
            bottomBar.trailingAnchor.constraint(equalTo: safe.trailingAnchor, constant: -18),
            bottomBar.bottomAnchor.constraint(equalTo: safe.bottomAnchor, constant: -16),
            bottomBar.heightAnchor.constraint(equalToConstant: 40),

            timeLabel.leadingAnchor.constraint(equalTo: bottomBar.leadingAnchor),
            timeLabel.centerYAnchor.constraint(equalTo: bottomBar.centerYAnchor),
            timeLabel.widthAnchor.constraint(greaterThanOrEqualToConstant: 48),

            remainingLabel.trailingAnchor.constraint(equalTo: bottomBar.trailingAnchor),
            remainingLabel.centerYAnchor.constraint(equalTo: bottomBar.centerYAnchor),
            remainingLabel.widthAnchor.constraint(greaterThanOrEqualToConstant: 56),

            slider.leadingAnchor.constraint(equalTo: timeLabel.trailingAnchor, constant: 10),
            slider.trailingAnchor.constraint(equalTo: remainingLabel.leadingAnchor, constant: -10),
            slider.centerYAnchor.constraint(equalTo: bottomBar.centerYAnchor),

            liveBadge.leadingAnchor.constraint(equalTo: bottomBar.leadingAnchor),
            liveBadge.centerYAnchor.constraint(equalTo: bottomBar.centerYAnchor),
            liveBadge.heightAnchor.constraint(equalToConstant: 24),

            spinner.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            spinner.centerYAnchor.constraint(equalTo: view.centerYAnchor),

            toastLabel.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            toastLabel.topAnchor.constraint(equalTo: topBar.bottomAnchor, constant: 14),
            toastLabel.heightAnchor.constraint(equalToConstant: 32)
        ])
    }

    private func setupErrorCard() {
        errorCard.backgroundColor = UIColor(red: 18 / 255, green: 18 / 255, blue: 22 / 255, alpha: 0.94)
        errorCard.layer.cornerRadius = 22
        errorCard.layer.borderWidth = 1
        errorCard.layer.borderColor = UIColor.white.withAlphaComponent(0.14).cgColor
        errorCard.translatesAutoresizingMaskIntoConstraints = false
        errorCard.isHidden = true
        view.addSubview(errorCard)

        errorHeadingLabel.font = .systemFont(ofSize: 16, weight: .bold)
        errorHeadingLabel.textColor = .white
        errorHeadingLabel.textAlignment = .center
        errorHeadingLabel.numberOfLines = 2

        errorMessageLabel.text = "Stream konnte nicht geöffnet werden. Server oder Verbindung prüfen."
        errorMessageLabel.font = .systemFont(ofSize: 13)
        errorMessageLabel.textColor = UIColor.white.withAlphaComponent(0.75)
        errorMessageLabel.textAlignment = .center
        errorMessageLabel.numberOfLines = 0

        let retryBtn = UIButton(type: .system)
        retryBtn.setTitle("Erneut versuchen", for: .normal)
        retryBtn.backgroundColor = .white
        retryBtn.setTitleColor(.black, for: .normal)
        retryBtn.titleLabel?.font = .systemFont(ofSize: 13, weight: .bold)
        retryBtn.layer.cornerRadius = 18
        retryBtn.contentEdgeInsets = UIEdgeInsets(top: 10, left: 16, bottom: 10, right: 16)
        retryBtn.addTarget(self, action: #selector(retryTapped), for: .touchUpInside)

        let avBtn = UIButton(type: .system)
        avBtn.setTitle("Apple Player testen", for: .normal)
        avBtn.backgroundColor = UIColor.white.withAlphaComponent(0.16)
        avBtn.setTitleColor(.white, for: .normal)
        avBtn.titleLabel?.font = .systemFont(ofSize: 13, weight: .semibold)
        avBtn.layer.cornerRadius = 18
        avBtn.contentEdgeInsets = UIEdgeInsets(top: 10, left: 16, bottom: 10, right: 16)
        avBtn.addTarget(self, action: #selector(openAVPlayerFallback), for: .touchUpInside)

        let backBtn = UIButton(type: .system)
        backBtn.setTitle("Zurück", for: .normal)
        backBtn.backgroundColor = UIColor.white.withAlphaComponent(0.12)
        backBtn.setTitleColor(.white, for: .normal)
        backBtn.titleLabel?.font = .systemFont(ofSize: 13, weight: .semibold)
        backBtn.layer.cornerRadius = 18
        backBtn.contentEdgeInsets = UIEdgeInsets(top: 10, left: 16, bottom: 10, right: 16)
        backBtn.addTarget(self, action: #selector(closeTapped), for: .touchUpInside)

        let btnRow = UIStackView(arrangedSubviews: [retryBtn, avBtn, backBtn])
        btnRow.axis = .horizontal
        btnRow.spacing = 8
        btnRow.distribution = .fillEqually

        let stack = UIStackView(arrangedSubviews: [errorHeadingLabel, errorMessageLabel, btnRow])
        stack.axis = .vertical
        stack.spacing = 12
        stack.translatesAutoresizingMaskIntoConstraints = false
        errorCard.addSubview(stack)

        NSLayoutConstraint.activate([
            errorCard.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            errorCard.centerYAnchor.constraint(equalTo: view.centerYAnchor),
            errorCard.widthAnchor.constraint(lessThanOrEqualToConstant: 420),
            errorCard.leadingAnchor.constraint(greaterThanOrEqualTo: view.leadingAnchor, constant: 24),
            errorCard.trailingAnchor.constraint(lessThanOrEqualTo: view.trailingAnchor, constant: -24),
            stack.topAnchor.constraint(equalTo: errorCard.topAnchor, constant: 20),
            stack.bottomAnchor.constraint(equalTo: errorCard.bottomAnchor, constant: -20),
            stack.leadingAnchor.constraint(equalTo: errorCard.leadingAnchor, constant: 18),
            stack.trailingAnchor.constraint(equalTo: errorCard.trailingAnchor, constant: -18)
        ])
    }

    private func makeGlassIconButton(systemName: String, action: Selector) -> UIButton {
        let btn = UIButton(type: .system)
        btn.setImage(UIImage(systemName: systemName, withConfiguration: UIImage.SymbolConfiguration(pointSize: 16, weight: .semibold)), for: .normal)
        styleGlassButton(btn)
        btn.addTarget(self, action: action, for: .touchUpInside)
        return btn
    }

    private func styleGlassButton(_ btn: UIButton) {
        btn.tintColor = .white
        btn.backgroundColor = UIColor.white.withAlphaComponent(0.16)
        btn.layer.cornerRadius = 19
        btn.translatesAutoresizingMaskIntoConstraints = false
        NSLayoutConstraint.activate([
            btn.widthAnchor.constraint(equalToConstant: 38),
            btn.heightAnchor.constraint(equalToConstant: 38)
        ])
    }

    private func configureCenterButton(_ btn: UIButton, systemName: String, size: CGFloat, pointSize: CGFloat, action: Selector) {
        btn.setImage(UIImage(systemName: systemName, withConfiguration: UIImage.SymbolConfiguration(pointSize: pointSize, weight: .semibold)), for: .normal)
        btn.tintColor = .white
        btn.backgroundColor = UIColor.white.withAlphaComponent(0.16)
        btn.layer.cornerRadius = size / 2
        btn.translatesAutoresizingMaskIntoConstraints = false
        btn.addTarget(self, action: action, for: .touchUpInside)
        NSLayoutConstraint.activate([
            btn.widthAnchor.constraint(equalToConstant: size),
            btn.heightAnchor.constraint(equalToConstant: size)
        ])
    }

    // MARK: - HUD Visibility & Gestures

    private func setHudHidden(_ hidden: Bool) {
        topGradientView.isHidden = hidden
        bottomGradientView.isHidden = hidden
        topBar.isHidden = hidden
        centerControls.isHidden = hidden
        bottomBar.isHidden = hidden
    }

    private func showControls(autoHide: Bool) {
        controlsVisible = true
        setHudHidden(false)
        UIView.animate(withDuration: 0.2) {
            self.topGradientView.alpha = 1
            self.bottomGradientView.alpha = 1
            self.topBar.alpha = 1
            self.centerControls.alpha = 1
            self.bottomBar.alpha = 1
        }
        if autoHide { scheduleHideControls() } else { hideTimer?.invalidate() }
    }

    private func hideControlsAnimated() {
        controlsVisible = false
        hideTimer?.invalidate()
        UIView.animate(withDuration: 0.22, animations: {
            self.topGradientView.alpha = 0
            self.bottomGradientView.alpha = 0
            self.topBar.alpha = 0
            self.centerControls.alpha = 0
            self.bottomBar.alpha = 0
        }) { _ in
            if !self.controlsVisible {
                self.setHudHidden(true)
            }
        }
    }

    private func scheduleHideControls() {
        hideTimer?.invalidate()
        hideTimer = Timer.scheduledTimer(withTimeInterval: 4.5, repeats: false) { [weak self] _ in
            guard let self = self else { return }
            let playing = self.mediaPlayer?.isPlaying ?? false
            guard playing, !self.isScrubbing, self.presentedViewController == nil, self.errorCard.isHidden else { return }
            self.hideControlsAnimated()
        }
    }

    @objc private func backgroundTapped() {
        if controlsVisible { hideControlsAnimated() } else { showControls(autoHide: true) }
    }

    @objc private func backgroundDoubleTapped(_ gesture: UITapGestureRecognizer) {
        guard !currentItem.isLive else {
            playPauseTapped()
            return
        }
        let x = gesture.location(in: view).x
        if x < view.bounds.width * 0.4 {
            rewindTapped()
        } else if x > view.bounds.width * 0.6 {
            forwardTapped()
        } else {
            playPauseTapped()
        }
    }

    @objc private func handleSwipeUp() {
        guard currentItem.isLive, queue.count > 1 else { return }
        nextTapped()
    }

    @objc private func handleSwipeDown() {
        guard currentItem.isLive, queue.count > 1 else { return }
        prevTapped()
    }

    private func showToast(_ text: String) {
        toastTimer?.invalidate()
        toastLabel.text = "   \(text)   "
        UIView.animate(withDuration: 0.16) { self.toastLabel.alpha = 1 }
        toastTimer = Timer.scheduledTimer(withTimeInterval: 1.8, repeats: false) { [weak self] _ in
            UIView.animate(withDuration: 0.25) { self?.toastLabel.alpha = 0 }
        }
    }

    // MARK: - Actions

    @objc private func playPauseTapped() {
        guard let player = mediaPlayer else { return }
        if player.isPlaying {
            player.pause()
            updatePlayPauseIcon(isPlaying: false)
            showControls(autoHide: false)
        } else {
            player.play()
            updatePlayPauseIcon(isPlaying: true)
            showControls(autoHide: true)
        }
        refreshNowPlaying()
    }

    @objc private func rewindTapped() {
        guard !currentItem.isLive else { return }
        mediaPlayer?.jump(by: -10)
        showToast("-10s")
        showControls(autoHide: true)
    }

    @objc private func forwardTapped() {
        guard !currentItem.isLive else { return }
        mediaPlayer?.jump(by: 10)
        showToast("+10s")
        showControls(autoHide: true)
    }

    @objc private func prevTapped() {
        guard queue.count > 1 else { return }
        reportCurrentProgressIfNeeded()
        if currentItem.isLive {
            currentIndex = (currentIndex - 1 + queue.count) % queue.count
        } else if currentIndex > 0 {
            currentIndex -= 1
        } else {
            return
        }
        loadCurrentItem(useSavedStartPosition: false)
        showToast(currentItem.title)
    }

    @objc private func nextTapped() {
        guard queue.count > 1 else { return }
        reportCurrentProgressIfNeeded()
        if currentItem.isLive {
            currentIndex = (currentIndex + 1) % queue.count
        } else if currentIndex + 1 < queue.count {
            currentIndex += 1
        } else {
            return
        }
        loadCurrentItem(useSavedStartPosition: false)
        showToast(currentItem.title)
    }

    @objc private func sliderTouchDown() {
        isScrubbing = true
        hideTimer?.invalidate()
    }

    @objc private func sliderValueChanged() {
        guard !currentItem.isLive, let totalMs = mediaPlayer?.lengthMs, totalMs > 0 else { return }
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

    @objc private func zoomTapped() {
        zoomFill.toggle()
        mediaPlayer?.setFill(zoomFill)
        showToast(zoomFill ? "Bildformat: Füllen" : "Bildformat: Einpassen")
        showControls(autoHide: true)
    }

    @objc private func audioTracksTapped() {
        guard let player = mediaPlayer else { return }
        hideTimer?.invalidate()
        let tracks = player.audioTracks()
        let sheet = UIAlertController(title: "Tonspur wählen", message: tracks.isEmpty ? "Keine alternativen Tonspuren gemeldet." : nil, preferredStyle: .actionSheet)
        for t in tracks {
            let prefix = t.selected ? "✓ " : ""
            sheet.addAction(UIAlertAction(title: "\(prefix)\(t.name)", style: .default) { [weak self] _ in
                self?.mediaPlayer?.selectAudio(t.id)
                self?.showToast("Tonspur: \(t.name)")
                self?.scheduleHideControls()
            })
        }
        sheet.addAction(UIAlertAction(title: "Abbrechen", style: .cancel) { [weak self] _ in
            self?.scheduleHideControls()
        })
        if let pop = sheet.popoverPresentationController {
            pop.sourceView = audioButton
            pop.sourceRect = audioButton.bounds
        }
        present(sheet, animated: true)
    }

    @objc private func subtitleTracksTapped() {
        guard let player = mediaPlayer else { return }
        hideTimer?.invalidate()
        let tracks = player.subtitleTracks()
        let anySelected = tracks.contains { $0.selected }
        let sheet = UIAlertController(title: "Untertitel wählen", message: nil, preferredStyle: .actionSheet)
        sheet.addAction(UIAlertAction(title: "\(anySelected ? "" : "✓ ")Aus", style: .default) { [weak self] _ in
            self?.mediaPlayer?.disableSubtitles()
            self?.showToast("Untertitel: Aus")
            self?.scheduleHideControls()
        })
        for t in tracks {
            let prefix = t.selected ? "✓ " : ""
            sheet.addAction(UIAlertAction(title: "\(prefix)\(t.name)", style: .default) { [weak self] _ in
                self?.mediaPlayer?.selectSubtitle(t.id)
                self?.showToast("Untertitel: \(t.name)")
                self?.scheduleHideControls()
            })
        }
        sheet.addAction(UIAlertAction(title: "Abbrechen", style: .cancel) { [weak self] _ in
            self?.scheduleHideControls()
        })
        if let pop = sheet.popoverPresentationController {
            pop.sourceView = subtitleButton
            pop.sourceRect = subtitleButton.bounds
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

    private func updatePlayPauseIcon(isPlaying: Bool) {
        let name = isPlaying ? "pause.fill" : "play.fill"
        playPauseButton.setImage(UIImage(systemName: name, withConfiguration: UIImage.SymbolConfiguration(pointSize: 30, weight: .bold)), for: .normal)
    }

    private static func formatSeconds(_ totalSec: Int) -> String {
        let s = max(0, totalSec)
        let h = s / 3600
        let m = (s % 3600) / 60
        let sec = s % 60
        return h > 0 ? String(format: "%d:%02d:%02d", h, m, sec) : String(format: "%02d:%02d", m, sec)
    }

    // MARK: - KSPlayer Callbacks

    private func handleEngineState(_ state: EngineState) {
        guard let player = mediaPlayer else { return }
        switch state {
        case .opening:
            spinner.startAnimating()
        case .playing:
            spinner.stopAnimating()
            errorCard.isHidden = true
            updatePlayPauseIcon(isPlaying: true)
            let item = currentItem
            if !didApplyInitialSeek && !item.isLive && item.startPosition > 0.02 && item.startPosition < 0.94 && player.isSeekable && player.lengthMs > 0 {
                didApplyInitialSeek = true
                player.position = item.startPosition
            }
            scheduleHideControls()
        case .paused:
            spinner.stopAnimating()
            updatePlayPauseIcon(isPlaying: false)
            hideTimer?.invalidate()
        case .ended:
            spinner.stopAnimating()
            if !currentItem.isLive {
                lastKnownPosition = 1.0
                reportCurrentProgressIfNeeded(overrideProgress: 1.0)
                if autoPlayNext && currentIndex + 1 < queue.count {
                    currentIndex += 1
                    loadCurrentItem(useSavedStartPosition: false)
                    showToast("Nächste: \(currentItem.title)")
                } else {
                    closeTapped()
                }
            }
        case .error:
            spinner.stopAnimating()
            errorCard.isHidden = false
            showControls(autoHide: false)
        }
        refreshNowPlaying()
    }

    private func handleEngineTick() {
        guard let player = mediaPlayer else { return }
        spinner.stopAnimating()
        if !currentItem.isLive && !isScrubbing {
            let pos = player.position
            if pos.isFinite && pos >= 0 && pos <= 1 && player.lengthMs > 0 {
                slider.value = pos
                lastKnownPosition = pos
                if abs(pos - lastReportedPosition) >= 0.03 {
                    lastReportedPosition = pos
                    reportCurrentProgressIfNeeded(overrideProgress: pos)
                }
            }
            timeLabel.text = Self.formatSeconds(Int(player.currentTime))
            if player.duration > 0 {
                remainingLabel.text = "-" + Self.formatSeconds(Int(max(0, player.duration - player.currentTime)))
            }
            if Int(player.currentTime) % 5 == 0 { refreshNowPlaying() }
        }
    }

    // MARK: - Transparent Glass Playlist Overlay (Groups + Channels)

    private func setupPlaylistOverlay() {
        playlistBackdrop.backgroundColor = UIColor.black.withAlphaComponent(0.35)
        playlistBackdrop.alpha = 0
        playlistBackdrop.isHidden = true
        playlistBackdrop.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(playlistBackdrop)

        let bgTap = UITapGestureRecognizer(target: self, action: #selector(closePlaylistOverlay))
        bgTap.cancelsTouchesInView = false
        let backdropTapView = UIView()
        backdropTapView.backgroundColor = .clear
        backdropTapView.translatesAutoresizingMaskIntoConstraints = false
        backdropTapView.addGestureRecognizer(bgTap)
        playlistBackdrop.addSubview(backdropTapView)

        playlistGlass.layer.cornerRadius = 24
        playlistGlass.layer.borderWidth = 1
        playlistGlass.layer.borderColor = UIColor.white.withAlphaComponent(0.16).cgColor
        playlistGlass.clipsToBounds = true
        playlistGlass.translatesAutoresizingMaskIntoConstraints = false
        playlistBackdrop.addSubview(playlistGlass)

        let content = playlistGlass.contentView

        playlistHeaderLabel.text = "Senderliste"
        playlistHeaderLabel.font = .systemFont(ofSize: 18, weight: .bold)
        playlistHeaderLabel.textColor = .white

        let closeOverlayBtn = makeGlassIconButton(systemName: "xmark", action: #selector(closePlaylistOverlay))
        let headerRow = UIStackView(arrangedSubviews: [playlistHeaderLabel, closeOverlayBtn])
        headerRow.axis = .horizontal
        headerRow.alignment = .center
        headerRow.translatesAutoresizingMaskIntoConstraints = false
        content.addSubview(headerRow)

        groupScrollView.showsHorizontalScrollIndicator = false
        groupScrollView.translatesAutoresizingMaskIntoConstraints = false
        groupStackView.axis = .horizontal
        groupStackView.spacing = 8
        groupStackView.translatesAutoresizingMaskIntoConstraints = false
        groupScrollView.addSubview(groupStackView)
        content.addSubview(groupScrollView)

        playlistTableView.backgroundColor = .clear
        playlistTableView.separatorColor = UIColor.white.withAlphaComponent(0.08)
        playlistTableView.separatorInset = UIEdgeInsets(top: 0, left: 14, bottom: 0, right: 14)
        playlistTableView.dataSource = self
        playlistTableView.delegate = self
        playlistTableView.rowHeight = 56
        playlistTableView.translatesAutoresizingMaskIntoConstraints = false
        content.addSubview(playlistTableView)

        let safe = view.safeAreaLayoutGuide
        NSLayoutConstraint.activate([
            playlistBackdrop.topAnchor.constraint(equalTo: view.topAnchor),
            playlistBackdrop.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            playlistBackdrop.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            playlistBackdrop.bottomAnchor.constraint(equalTo: view.bottomAnchor),

            backdropTapView.topAnchor.constraint(equalTo: playlistBackdrop.topAnchor),
            backdropTapView.leadingAnchor.constraint(equalTo: playlistBackdrop.leadingAnchor),
            backdropTapView.trailingAnchor.constraint(equalTo: playlistBackdrop.trailingAnchor),
            backdropTapView.bottomAnchor.constraint(equalTo: playlistBackdrop.bottomAnchor),

            playlistGlass.topAnchor.constraint(equalTo: safe.topAnchor, constant: 12),
            playlistGlass.bottomAnchor.constraint(equalTo: safe.bottomAnchor, constant: -12),
            playlistGlass.leadingAnchor.constraint(equalTo: safe.leadingAnchor, constant: 12),
            playlistGlass.widthAnchor.constraint(equalTo: view.widthAnchor, multiplier: 0.44).withPriority(.defaultHigh),
            playlistGlass.widthAnchor.constraint(greaterThanOrEqualToConstant: 290),
            playlistGlass.widthAnchor.constraint(lessThanOrEqualToConstant: 420),
            playlistGlass.trailingAnchor.constraint(lessThanOrEqualTo: safe.trailingAnchor, constant: -12),

            headerRow.topAnchor.constraint(equalTo: content.topAnchor, constant: 14),
            headerRow.leadingAnchor.constraint(equalTo: content.leadingAnchor, constant: 16),
            headerRow.trailingAnchor.constraint(equalTo: content.trailingAnchor, constant: -14),

            groupScrollView.topAnchor.constraint(equalTo: headerRow.bottomAnchor, constant: 10),
            groupScrollView.leadingAnchor.constraint(equalTo: content.leadingAnchor, constant: 14),
            groupScrollView.trailingAnchor.constraint(equalTo: content.trailingAnchor, constant: -14),
            groupScrollView.heightAnchor.constraint(equalToConstant: 34),

            groupStackView.topAnchor.constraint(equalTo: groupScrollView.contentLayoutGuide.topAnchor),
            groupStackView.bottomAnchor.constraint(equalTo: groupScrollView.contentLayoutGuide.bottomAnchor),
            groupStackView.leadingAnchor.constraint(equalTo: groupScrollView.contentLayoutGuide.leadingAnchor),
            groupStackView.trailingAnchor.constraint(equalTo: groupScrollView.contentLayoutGuide.trailingAnchor),
            groupStackView.heightAnchor.constraint(equalTo: groupScrollView.frameLayoutGuide.heightAnchor),

            playlistTableView.topAnchor.constraint(equalTo: groupScrollView.bottomAnchor, constant: 10),
            playlistTableView.leadingAnchor.constraint(equalTo: content.leadingAnchor),
            playlistTableView.trailingAnchor.constraint(equalTo: content.trailingAnchor),
            playlistTableView.bottomAnchor.constraint(equalTo: content.bottomAnchor)
        ])
    }

    @objc private func playlistButtonTapped() {
        guard queue.count > 1 else { return }
        if isPlaylistVisible {
            closePlaylistOverlay()
        } else {
            openPlaylistOverlay()
        }
    }

    private func openPlaylistOverlay() {
        isPlaylistVisible = true
        hideTimer?.invalidate()

        var seen = Set<String>()
        var groups = ["Alle"]
        for item in queue where !item.group.isEmpty {
            if seen.insert(item.group).inserted {
                groups.append(item.group)
            }
        }
        availableGroups = groups
        if !availableGroups.contains(selectedGroup) {
            selectedGroup = "Alle"
        }
        rebuildGroupChips()
        applyGroupFilter()

        playlistBackdrop.isHidden = false
        playlistGlass.transform = CGAffineTransform(translationX: -28, y: 0)
        UIView.animate(withDuration: 0.22, delay: 0, options: .curveEaseOut) {
            self.playlistBackdrop.alpha = 1
            self.playlistGlass.transform = .identity
        }

        if let row = filteredIndices.firstIndex(of: currentIndex) {
            playlistTableView.scrollToRow(at: IndexPath(row: row, section: 0), at: .middle, animated: false)
        }
    }

    @objc private func closePlaylistOverlay() {
        guard isPlaylistVisible else { return }
        isPlaylistVisible = false
        UIView.animate(withDuration: 0.18, animations: {
            self.playlistBackdrop.alpha = 0
            self.playlistGlass.transform = CGAffineTransform(translationX: -24, y: 0)
        }) { _ in
            self.playlistBackdrop.isHidden = true
            self.playlistGlass.transform = .identity
        }
        scheduleHideControls()
    }

    private func rebuildGroupChips() {
        for v in groupStackView.arrangedSubviews {
            groupStackView.removeArrangedSubview(v)
            v.removeFromSuperview()
        }
        groupScrollView.isHidden = availableGroups.count <= 1
        for (idx, grp) in availableGroups.enumerated() {
            let btn = UIButton(type: .system)
            btn.tag = idx
            btn.setTitle("  \(grp)  ", for: .normal)
            btn.titleLabel?.font = .systemFont(ofSize: 12, weight: .semibold)
            btn.layer.cornerRadius = 15
            let active = (grp == selectedGroup)
            btn.backgroundColor = active ? .white : UIColor.white.withAlphaComponent(0.14)
            btn.setTitleColor(active ? .black : .white, for: .normal)
            btn.addTarget(self, action: #selector(groupChipTapped(_:)), for: .touchUpInside)
            groupStackView.addArrangedSubview(btn)
        }
    }

    @objc private func groupChipTapped(_ sender: UIButton) {
        guard sender.tag >= 0 && sender.tag < availableGroups.count else { return }
        selectedGroup = availableGroups[sender.tag]
        rebuildGroupChips()
        applyGroupFilter()
    }

    private func applyGroupFilter() {
        if selectedGroup == "Alle" {
            filteredIndices = Array(0..<queue.count)
        } else {
            filteredIndices = queue.enumerated().compactMap { $0.element.group == selectedGroup ? $0.offset : nil }
        }
        playlistTableView.reloadData()
    }

    func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int {
        filteredIndices.count
    }

    func tableView(_ tableView: UITableView, cellForRowAt indexPath: IndexPath) -> UITableViewCell {
        let reuseId = "GlassChannelCell"
        let cell = tableView.dequeueReusableCell(withIdentifier: reuseId)
            ?? UITableViewCell(style: .subtitle, reuseIdentifier: reuseId)
        let qIdx = filteredIndices[indexPath.row]
        let item = queue[qIdx]
        let isCurrent = (qIdx == currentIndex)

        cell.backgroundColor = isCurrent ? UIColor.white.withAlphaComponent(0.16) : .clear
        cell.selectionStyle = .none
        cell.textLabel?.text = item.title
        cell.textLabel?.font = .systemFont(ofSize: 14, weight: isCurrent ? .bold : .medium)
        cell.textLabel?.textColor = .white

        let sub = [item.subtitle, item.group].filter { !$0.isEmpty }.joined(separator: " · ")
        cell.detailTextLabel?.text = sub
        cell.detailTextLabel?.font = .systemFont(ofSize: 11, weight: .regular)
        cell.detailTextLabel?.textColor = UIColor.white.withAlphaComponent(0.62)

        if isCurrent {
            let badge = UILabel()
            badge.text = item.isLive ? " ● LIVE " : " ▶ "
            badge.font = .systemFont(ofSize: 10, weight: .bold)
            badge.textColor = .black
            badge.backgroundColor = .white
            badge.layer.cornerRadius = 8
            badge.clipsToBounds = true
            badge.sizeToFit()
            badge.frame.size.width += 6
            badge.frame.size.height = 18
            cell.accessoryView = badge
        } else {
            cell.accessoryView = nil
        }
        return cell
    }

    func tableView(_ tableView: UITableView, didSelectRowAt indexPath: IndexPath) {
        let qIdx = filteredIndices[indexPath.row]
        guard qIdx != currentIndex else {
            closePlaylistOverlay()
            return
        }
        reportCurrentProgressIfNeeded()
        currentIndex = qIdx
        closePlaylistOverlay()
        loadCurrentItem(useSavedStartPosition: false)
        showToast(currentItem.title)
    }
}

private extension NSLayoutConstraint {
    func withPriority(_ p: UILayoutPriority) -> NSLayoutConstraint {
        priority = p
        return self
    }
}

private final class GradientPassthroughView: UIView {
    override class var layerClass: AnyClass { CAGradientLayer.self }

    init(topToBottom: Bool) {
        super.init(frame: .zero)
        isUserInteractionEnabled = false
        guard let grad = layer as? CAGradientLayer else { return }
        grad.colors = topToBottom
            ? [UIColor.black.withAlphaComponent(0.75).cgColor, UIColor.clear.cgColor]
            : [UIColor.clear.cgColor, UIColor.black.withAlphaComponent(0.82).cgColor]
        grad.startPoint = CGPoint(x: 0.5, y: 0.0)
        grad.endPoint = CGPoint(x: 0.5, y: 1.0)
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }
}
