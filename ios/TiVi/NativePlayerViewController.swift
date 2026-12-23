import AVFoundation
import AVKit
import MediaPlayer
import UIKit

struct NativeQueueItem {
    let url: URL
    let title: String
    let subtitle: String
    let group: String
    let logo: String
    var isFavorite: Bool
    let isLive: Bool
    let itemId: String
    let episodeId: String
    let startPosition: Float
}

/// Native full-screen iOS video player backed by MPVKit (libmpv + Metal/OpenGL ES + VideoToolbox),
/// styled after the Apple iOS System Player (frosted glass pills & circles), with a bottom-aligned frosted-glass
/// Live-TV channel/group overlay (logos, name filter, ":" prefix stripping), AirPlay, Chromecast, Bluetooth & background audio.
final class NativePlayerViewController: UIViewController {
    private var queue: [NativeQueueItem]
    private var currentIndex: Int
    private let autoPlayNext: Bool
    private let onProgressUpdate: ((String, String, Float) -> Void)?
    private let onToggleFavorite: ((String, Bool) -> Void)?

    private var mediaPlayer: PlayerEngine?
    private var forceMPV = false
    private var videoContainerView = UIView()
    private var tapBackgroundView = UIView()
    private var didApplyInitialSeek = false
    private var initialSeekAppliedAt: TimeInterval = 0
    private var isScrubbing = false
    private var controlsVisible = true
    private var isLocked = false
    private var zoomFill = false
    private var isMuted = false
    private var hideTimer: Timer?
    private var toastTimer: Timer?
    private var unlockHideTimer: Timer?
    private var sleepTimer: Timer?
    private var sleepEndDate: Date?
    private var currentSpeed: Float = 1.0
    private var reconnectAttempts = 0
    private var reconnectWorkItem: DispatchWorkItem?
    private var lastKnownPosition: Float = 0
    private var lastReportedPosition: Float = 0
    private var remoteTargets: [(MPRemoteCommand, Any)] = []
    private var wasPlayingBeforeBackground = false
    private var resumeAfterInterruption = false

    // Apple iOS System-Player style HUD
    private let topGradientView = GradientPassthroughView(topToBottom: true)
    private let bottomGradientView = GradientPassthroughView(topToBottom: false)
    private let topRow = UIView()
    private let closeGlassButton = UIVisualEffectView(effect: UIBlurEffect(style: .systemUltraThinMaterialDark))
    private let topRightPill = UIVisualEffectView(effect: UIBlurEffect(style: .systemUltraThinMaterialDark))
    private let listButton = UIButton(type: .system)
    private let pipButton = UIButton(type: .system)
    private let muteButton = UIButton(type: .system)
    private let moreButton = UIButton(type: .system)
    private let unlockGlass = UIVisualEffectView(effect: UIBlurEffect(style: .systemUltraThinMaterialDark))
    private let unlockButton = UIButton(type: .system)

    // Center frosted-glass circles (Apple iOS style)
    private let centerControls = UIStackView()
    private let leftGlass = UIVisualEffectView(effect: UIBlurEffect(style: .systemUltraThinMaterialDark))
    private let leftButton = UIButton(type: .system)
    private let playGlass = UIVisualEffectView(effect: UIBlurEffect(style: .systemUltraThinMaterialDark))
    private let playPauseButton = UIButton(type: .system)
    private let rightGlass = UIVisualEffectView(effect: UIBlurEffect(style: .systemUltraThinMaterialDark))
    private let rightButton = UIButton(type: .system)

    // Bottom frosted-glass pill bar
    private let bottomPill = UIVisualEffectView(effect: UIBlurEffect(style: .systemUltraThinMaterialDark))
    private let timeLabel = UILabel()
    private let remainingLabel = UILabel()
    private let slider = UISlider()
    private let livePillRow = UIStackView()
    private let liveBadge = UILabel()
    private let liveTitleLabel = UILabel()
    private let liveSubtitleLabel = UILabel()
    private let liveListHintLabel = UILabel()

    private let playlistOverlay = GlassPlaylistOverlayView()

    private let spinner = UIActivityIndicatorView(style: .large)
    private let toastLabel = UILabel()
    private let errorCard = UIView()
    private let errorHeadingLabel = UILabel()
    private let errorMessageLabel = UILabel()

    private var currentItem: NativeQueueItem {
        let safeIdx = max(0, min(currentIndex, queue.count - 1))
        return queue[safeIdx]
    }

    /// Strips leading channel numbers (e.g. "#12 ") and everything before and including "|" or ":" (e.g. "DE | Das Erste" -> "Das Erste").
    private static func cleanChannelName(_ raw: String) -> String {
        var s = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if s.hasPrefix("#") {
            if let spaceIdx = s.firstIndex(of: " ") {
                let numPart = s[s.index(after: s.startIndex)..<spaceIdx]
                if !numPart.isEmpty && numPart.allSatisfy({ $0.isNumber }) {
                    s = String(s[s.index(after: spaceIdx)...]).trimmingCharacters(in: .whitespaces)
                }
            }
        }
        for sep: Character in ["|", ":"] {
            if let sepIdx = s.firstIndex(of: sep) {
                let after = String(s[s.index(after: sepIdx)...]).trimmingCharacters(in: .whitespaces)
                if !after.isEmpty {
                    s = after
                }
            }
        }
        return s.isEmpty ? raw : s
    }

    init(
        queue: [NativeQueueItem],
        initialIndex: Int,
        autoPlayNext: Bool,
        onProgressUpdate: ((String, String, Float) -> Void)? = nil,
        onToggleFavorite: ((String, Bool) -> Void)? = nil
    ) {
        self.queue = queue
        self.currentIndex = max(0, min(initialIndex, max(0, queue.count - 1)))
        self.autoPlayNext = autoPlayNext
        self.onProgressUpdate = onProgressUpdate
        self.onToggleFavorite = onToggleFavorite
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

    override var keyCommands: [UIKeyCommand]? {
        [
            UIKeyCommand(input: " ", modifierFlags: [], action: #selector(playPauseTapped)),
            UIKeyCommand(input: UIKeyCommand.inputLeftArrow, modifierFlags: [], action: #selector(leftCenterTapped)),
            UIKeyCommand(input: UIKeyCommand.inputRightArrow, modifierFlags: [], action: #selector(rightCenterTapped)),
            UIKeyCommand(input: "m", modifierFlags: [], action: #selector(muteTapped)),
            UIKeyCommand(input: "f", modifierFlags: [], action: #selector(zoomTapped)),
            UIKeyCommand(input: UIKeyCommand.inputEscape, modifierFlags: [], action: #selector(closeTapped))
        ]
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        if let mpvView = mediaPlayer?.view, mpvView.frame != videoContainerView.bounds {
            mpvView.frame = videoContainerView.bounds
        }
    }

    override func viewWillTransition(to size: CGSize, with coordinator: UIViewControllerTransitionCoordinator) {
        super.viewWillTransition(to: size, with: coordinator)
        coordinator.animate(alongsideTransition: { _ in
            self.mediaPlayer?.view.frame = CGRect(origin: .zero, size: size)
        }, completion: { _ in
            self.mediaPlayer?.view.frame = self.videoContainerView.bounds
            self.mediaPlayer?.forceRedraw()
        })
    }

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
        sleepTimer?.invalidate()
        reconnectWorkItem?.cancel()
        teardownRemoteCommands()
        teardownPlayer()
    }

    // MARK: - Audio Session, Bluetooth / AirPods & Background (no Apple Music hijack)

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
        bind(cc.nextTrackCommand) { [weak self] in self?.stepNextTapped() }
        bind(cc.previousTrackCommand) { [weak self] in self?.stepPrevTapped() }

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

    private func refreshNowPlaying(forcePlaying: Bool? = nil) {
        guard let p = mediaPlayer else { return }
        let playing = forcePlaying ?? p.isPlaying
        let item = currentItem
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: Self.cleanChannelName(item.title),
            MPNowPlayingInfoPropertyIsLiveStream: item.isLive,
            MPNowPlayingInfoPropertyPlaybackRate: playing ? Double(p.rate) : 0.0,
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
        MPNowPlayingInfoCenter.default().playbackState = playing ? .playing : .paused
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
        nc.addObserver(self, selector: #selector(appWillEnterForeground),
                       name: UIApplication.didBecomeActiveNotification, object: nil)
        nc.addObserver(self, selector: #selector(audioInterrupted(_:)),
                       name: AVAudioSession.interruptionNotification, object: nil)
        nc.addObserver(self, selector: #selector(audioRouteChanged(_:)),
                       name: AVAudioSession.routeChangeNotification, object: nil)
    }

    @objc private func appDidEnterBackground() {
        guard let p = mediaPlayer else { return }
        wasPlayingBeforeBackground = p.isPlaying
        p.handleEnterBackground()
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback, options: [])
        try? AVAudioSession.sharedInstance().setActive(true)
        refreshNowPlaying(forcePlaying: wasPlayingBeforeBackground)
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { [weak self] in
            guard let self = self, let p = self.mediaPlayer else { return }
            if self.wasPlayingBeforeBackground && !p.isPlaying { p.play() }
            self.refreshNowPlaying(forcePlaying: self.wasPlayingBeforeBackground)
        }
    }

    @objc private func appWillEnterForeground() {
        mediaPlayer?.handleEnterForeground()
        view.setNeedsLayout()
        view.layoutIfNeeded()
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

    private static func shouldUseAVEngine(for url: URL) -> Bool {
        let ext = url.pathExtension.lowercased()
        if ["m3u8", "mp4", "mov", "m4v", "movpkg"].contains(ext) { return true }
        return url.absoluteString.lowercased().contains(".m3u8")
    }

    private func rebuildPlayer(for url: URL) {
        let wantAV = !forceMPV && Self.shouldUseAVEngine(for: url)
        if let existing = mediaPlayer {
            let isAV = existing is AVEngine
            if isAV == wantAV {
                view.layoutIfNeeded()
                return
            }
            teardownPlayer()
        }
        let engine: PlayerEngine
        if wantAV {
            let av = AVEngine()
            av.onRestoreFromPiP = { [weak self] completion in
                self?.showControls(autoHide: true)
                completion(true)
            }
            engine = av
        } else {
            engine = MPVEngine()
        }
        engine.view.translatesAutoresizingMaskIntoConstraints = false
        videoContainerView.addSubview(engine.view)
        NSLayoutConstraint.activate([
            engine.view.topAnchor.constraint(equalTo: videoContainerView.topAnchor),
            engine.view.leadingAnchor.constraint(equalTo: videoContainerView.leadingAnchor),
            engine.view.trailingAnchor.constraint(equalTo: videoContainerView.trailingAnchor),
            engine.view.bottomAnchor.constraint(equalTo: videoContainerView.bottomAnchor)
        ])
        view.layoutIfNeeded()
        engine.onState = { [weak self] st in self?.handleEngineState(st) }
        engine.onTick = { [weak self] in self?.handleEngineTick() }
        mediaPlayer = engine
    }

    private func loadCurrentItem(useSavedStartPosition: Bool) {
        reconnectWorkItem?.cancel()
        reconnectWorkItem = nil
        reconnectAttempts = 0
        forceMPV = false

        let item = currentItem
        errorCard.isHidden = true
        spinner.startAnimating()
        didApplyInitialSeek = !useSavedStartPosition
        initialSeekAppliedAt = 0
        let hasResume = useSavedStartPosition && !item.isLive && item.startPosition > 0.02 && item.startPosition < 0.94
        lastKnownPosition = hasResume ? item.startPosition : 0
        lastReportedPosition = hasResume ? item.startPosition : 0
        slider.value = hasResume ? item.startPosition : 0
        timeLabel.text = "0:00"
        remainingLabel.text = "-0:00"

        updateModeUI()
        rebuildPlayer(for: item.url)

        if CastManager.shared.isCasting {
            spinner.stopAnimating()
            CastManager.shared.castMedia(
                url: item.url,
                title: Self.cleanChannelName(item.title),
                subtitle: item.subtitle,
                isLive: item.isLive,
                startTime: 0
            )
            updatePlayPauseIcon(isPlaying: false)
            refreshNowPlaying()
            showControls(autoHide: true)
            return
        }

        mediaPlayer?.isMuted = isMuted
        mediaPlayer?.setFill(zoomFill)
        mediaPlayer?.rate = item.isLive ? 1.0 : currentSpeed
        mediaPlayer?.open(url: item.url, isLive: item.isLive)
        updatePlayPauseIcon(isPlaying: true)
        refreshNowPlaying()
        showControls(autoHide: true)
    }

    private func updateModeUI() {
        let item = currentItem
        let isLive = item.isLive
        let hasMultiple = queue.count > 1
        let displayTitle = Self.cleanChannelName(item.title)

        errorHeadingLabel.text = displayTitle
        listButton.isHidden = !hasMultiple
        updateFavoriteIcon()
        rebuildMoreMenu()

        timeLabel.isHidden = isLive
        remainingLabel.isHidden = isLive
        slider.isHidden = isLive
        livePillRow.isHidden = !isLive
        liveTitleLabel.text = displayTitle
        liveSubtitleLabel.text = item.subtitle
        liveSubtitleLabel.isHidden = item.subtitle.isEmpty
        liveListHintLabel.isHidden = !hasMultiple

        if isLive {
            leftButton.setImage(UIImage(systemName: "backward.end.fill", withConfiguration: UIImage.SymbolConfiguration(pointSize: 20, weight: .semibold)), for: .normal)
            rightButton.setImage(UIImage(systemName: "forward.end.fill", withConfiguration: UIImage.SymbolConfiguration(pointSize: 20, weight: .semibold)), for: .normal)
            leftGlass.isHidden = !hasMultiple
            rightGlass.isHidden = !hasMultiple
        } else {
            leftButton.setImage(UIImage(systemName: "gobackward.10", withConfiguration: UIImage.SymbolConfiguration(pointSize: 24, weight: .semibold)), for: .normal)
            rightButton.setImage(UIImage(systemName: "goforward.10", withConfiguration: UIImage.SymbolConfiguration(pointSize: 24, weight: .semibold)), for: .normal)
            leftGlass.isHidden = false
            rightGlass.isHidden = false
        }
    }

    private func updateFavoriteIcon() {
        rebuildMoreMenu()
    }

    // MARK: - Apple iOS System-Player Layout

    private func setupViews() {
        videoContainerView.backgroundColor = .black
        videoContainerView.isUserInteractionEnabled = false
        videoContainerView.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(videoContainerView)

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
        let swipeRight = UISwipeGestureRecognizer(target: self, action: #selector(handleSwipeRight))
        swipeRight.direction = .right
        let swipeLeft = UISwipeGestureRecognizer(target: self, action: #selector(handleSwipeLeft))
        swipeLeft.direction = .left
        tapBackgroundView.addGestureRecognizer(swipeUp)
        tapBackgroundView.addGestureRecognizer(swipeRight)
        tapBackgroundView.addGestureRecognizer(swipeLeft)

        topGradientView.translatesAutoresizingMaskIntoConstraints = false
        bottomGradientView.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(topGradientView)
        view.addSubview(bottomGradientView)

        // Top Bar (Apple iOS System-Player style: × + Control Pill on left; Mute + List on right)
        topRow.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(topRow)

        let closeBtn = UIButton(type: .system)
        closeBtn.setImage(UIImage(systemName: "xmark", withConfiguration: UIImage.SymbolConfiguration(pointSize: 16, weight: .semibold)), for: .normal)
        closeBtn.tintColor = .white
        closeBtn.addTarget(self, action: #selector(closeTapped), for: .touchUpInside)
        configureGlassCircle(closeGlassButton, button: closeBtn, size: 42)
        topRow.addSubview(closeGlassButton)

        // Consolidated single frosted-glass header pill on the right: Senderliste + AirPlay + Chromecast + Mute + More (UIMenu)
        styleGlassPill(topRightPill, radius: 21)
        topRow.addSubview(topRightPill)

        configurePillIcon(listButton, systemName: "list.bullet", action: #selector(playlistButtonTapped))

        let routePicker = AVRoutePickerView()
        routePicker.tintColor = .white
        routePicker.activeTintColor = .systemBlue
        routePicker.translatesAutoresizingMaskIntoConstraints = false
        NSLayoutConstraint.activate([
            routePicker.widthAnchor.constraint(equalToConstant: 30),
            routePicker.heightAnchor.constraint(equalToConstant: 30)
        ])

        let castButton = CastManager.shared.makeCastButton()
        castButton.backgroundColor = .clear
        castButton.translatesAutoresizingMaskIntoConstraints = false
        NSLayoutConstraint.activate([
            castButton.widthAnchor.constraint(equalToConstant: 30),
            castButton.heightAnchor.constraint(equalToConstant: 30)
        ])

        CastManager.shared.onCastStarted = { [weak self] in
            guard let self = self else { return }
            let item = self.currentItem
            let pos = self.mediaPlayer?.currentTime ?? 0
            self.mediaPlayer?.pause()
            self.updatePlayPauseIcon(isPlaying: false)
            CastManager.shared.castMedia(
                url: item.url,
                title: Self.cleanChannelName(item.title),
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

        configurePillIcon(pipButton, systemName: "pip.enter", action: #selector(pipTapped))
        pipButton.isHidden = !AVPictureInPictureController.isPictureInPictureSupported()
        configurePillIcon(muteButton, systemName: "speaker.wave.2.fill", action: #selector(muteTapped))

        moreButton.setImage(UIImage(systemName: "ellipsis.circle", withConfiguration: UIImage.SymbolConfiguration(pointSize: 16, weight: .semibold)), for: .normal)
        moreButton.tintColor = .white
        moreButton.translatesAutoresizingMaskIntoConstraints = false
        moreButton.showsMenuAsPrimaryAction = true
        NSLayoutConstraint.activate([
            moreButton.widthAnchor.constraint(equalToConstant: 30),
            moreButton.heightAnchor.constraint(equalToConstant: 30)
        ])
        rebuildMoreMenu()

        let pillStack = UIStackView(arrangedSubviews: [listButton, pipButton, routePicker, castButton, muteButton, moreButton])
        pillStack.axis = .horizontal
        pillStack.alignment = .center
        pillStack.spacing = 8
        pillStack.translatesAutoresizingMaskIntoConstraints = false
        topRightPill.contentView.addSubview(pillStack)
        NSLayoutConstraint.activate([
            pillStack.topAnchor.constraint(equalTo: topRightPill.contentView.topAnchor, constant: 6),
            pillStack.bottomAnchor.constraint(equalTo: topRightPill.contentView.bottomAnchor, constant: -6),
            pillStack.leadingAnchor.constraint(equalTo: topRightPill.contentView.leadingAnchor, constant: 10),
            pillStack.trailingAnchor.constraint(equalTo: topRightPill.contentView.trailingAnchor, constant: -10),
            topRightPill.heightAnchor.constraint(equalToConstant: 42)
        ])

        unlockButton.setImage(UIImage(systemName: "lock.fill", withConfiguration: UIImage.SymbolConfiguration(pointSize: 17, weight: .bold)), for: .normal)
        unlockButton.tintColor = .systemYellow
        unlockButton.addTarget(self, action: #selector(unlockTapped), for: .touchUpInside)
        configureGlassCircle(unlockGlass, button: unlockButton, size: 48)
        unlockGlass.isHidden = true
        unlockGlass.alpha = 0
        view.addSubview(unlockGlass)

        // Center frosted-glass circles (Apple iOS style)
        leftButton.tintColor = .white
        leftButton.addTarget(self, action: #selector(leftCenterTapped), for: .touchUpInside)
        configureGlassCircle(leftGlass, button: leftButton, size: 56)

        playPauseButton.setImage(UIImage(systemName: "pause.fill", withConfiguration: UIImage.SymbolConfiguration(pointSize: 32, weight: .bold)), for: .normal)
        playPauseButton.tintColor = .white
        playPauseButton.addTarget(self, action: #selector(playPauseTapped), for: .touchUpInside)
        configureGlassCircle(playGlass, button: playPauseButton, size: 78)

        rightButton.tintColor = .white
        rightButton.addTarget(self, action: #selector(rightCenterTapped), for: .touchUpInside)
        configureGlassCircle(rightGlass, button: rightButton, size: 56)

        centerControls.axis = .horizontal
        centerControls.alignment = .center
        centerControls.spacing = 28
        centerControls.translatesAutoresizingMaskIntoConstraints = false
        centerControls.addArrangedSubview(leftGlass)
        centerControls.addArrangedSubview(playGlass)
        centerControls.addArrangedSubview(rightGlass)
        view.addSubview(centerControls)

        // Bottom frosted-glass pill (Scrubber for VOD, Live title + Senderliste trigger for Live TV)
        styleGlassPill(bottomPill, radius: 22)
        view.addSubview(bottomPill)

        let bottomContent = bottomPill.contentView

        timeLabel.text = "0:00"
        timeLabel.font = .monospacedDigitSystemFont(ofSize: 12, weight: .semibold)
        timeLabel.textColor = UIColor.white.withAlphaComponent(0.85)
        timeLabel.translatesAutoresizingMaskIntoConstraints = false

        remainingLabel.text = "-0:00"
        remainingLabel.font = .monospacedDigitSystemFont(ofSize: 12, weight: .semibold)
        remainingLabel.textColor = UIColor.white.withAlphaComponent(0.85)
        remainingLabel.textAlignment = .right
        remainingLabel.translatesAutoresizingMaskIntoConstraints = false

        slider.minimumValue = 0
        slider.maximumValue = 1
        slider.value = 0
        slider.minimumTrackTintColor = .white
        slider.maximumTrackTintColor = UIColor.white.withAlphaComponent(0.28)
        slider.translatesAutoresizingMaskIntoConstraints = false
        slider.addTarget(self, action: #selector(sliderTouchDown), for: .touchDown)
        slider.addTarget(self, action: #selector(sliderValueChanged), for: .valueChanged)
        slider.addTarget(self, action: #selector(sliderTouchUp), for: [.touchUpInside, .touchUpOutside, .touchCancel])

        bottomContent.addSubview(timeLabel)
        bottomContent.addSubview(slider)
        bottomContent.addSubview(remainingLabel)

        liveBadge.text = " ● LIVE "
        liveBadge.font = .systemFont(ofSize: 11, weight: .bold)
        liveBadge.textColor = .white
        liveBadge.backgroundColor = UIColor.systemRed.withAlphaComponent(0.88)
        liveBadge.layer.cornerRadius = 10
        liveBadge.clipsToBounds = true
        liveBadge.setContentHuggingPriority(.required, for: .horizontal)

        liveTitleLabel.font = .systemFont(ofSize: 13, weight: .semibold)
        liveTitleLabel.textColor = .white
        liveTitleLabel.lineBreakMode = .byTruncatingTail
        liveTitleLabel.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)

        liveSubtitleLabel.font = .systemFont(ofSize: 11, weight: .regular)
        liveSubtitleLabel.textColor = UIColor.white.withAlphaComponent(0.72)
        liveSubtitleLabel.lineBreakMode = .byTruncatingTail
        liveSubtitleLabel.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)

        let liveTextStack = UIStackView(arrangedSubviews: [liveTitleLabel, liveSubtitleLabel])
        liveTextStack.axis = .vertical
        liveTextStack.spacing = 1
        liveTextStack.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)

        liveListHintLabel.text = "Senderliste ▲"
        liveListHintLabel.font = .systemFont(ofSize: 12, weight: .semibold)
        liveListHintLabel.textColor = UIColor.white.withAlphaComponent(0.8)
        liveListHintLabel.setContentHuggingPriority(.required, for: .horizontal)

        livePillRow.axis = .horizontal
        livePillRow.alignment = .center
        livePillRow.spacing = 10
        livePillRow.translatesAutoresizingMaskIntoConstraints = false
        livePillRow.addArrangedSubview(liveBadge)
        livePillRow.addArrangedSubview(liveTextStack)
        livePillRow.addArrangedSubview(liveListHintLabel)
        let liveBarTap = UITapGestureRecognizer(target: self, action: #selector(playlistButtonTapped))
        livePillRow.addGestureRecognizer(liveBarTap)
        livePillRow.isUserInteractionEnabled = true
        bottomContent.addSubview(livePillRow)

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
        setupBottomPlaylistOverlay()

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
            topGradientView.heightAnchor.constraint(equalToConstant: 110),

            bottomGradientView.bottomAnchor.constraint(equalTo: view.bottomAnchor),
            bottomGradientView.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            bottomGradientView.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            bottomGradientView.heightAnchor.constraint(equalToConstant: 115),

            topRow.topAnchor.constraint(equalTo: safe.topAnchor, constant: 10),
            topRow.leadingAnchor.constraint(equalTo: safe.leadingAnchor, constant: 14),
            topRow.trailingAnchor.constraint(equalTo: safe.trailingAnchor, constant: -14),
            topRow.heightAnchor.constraint(equalToConstant: 44),

            closeGlassButton.leadingAnchor.constraint(equalTo: topRow.leadingAnchor),
            closeGlassButton.centerYAnchor.constraint(equalTo: topRow.centerYAnchor),

            topRightPill.trailingAnchor.constraint(equalTo: topRow.trailingAnchor),
            topRightPill.centerYAnchor.constraint(equalTo: topRow.centerYAnchor),
            topRightPill.leadingAnchor.constraint(greaterThanOrEqualTo: closeGlassButton.trailingAnchor, constant: 10),

            centerControls.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            centerControls.centerYAnchor.constraint(equalTo: view.centerYAnchor),

            bottomPill.leadingAnchor.constraint(equalTo: safe.leadingAnchor, constant: 16),
            bottomPill.trailingAnchor.constraint(equalTo: safe.trailingAnchor, constant: -16),
            bottomPill.bottomAnchor.constraint(equalTo: safe.bottomAnchor, constant: -14),
            bottomPill.heightAnchor.constraint(equalToConstant: 44),

            timeLabel.leadingAnchor.constraint(equalTo: bottomContent.leadingAnchor, constant: 14),
            timeLabel.centerYAnchor.constraint(equalTo: bottomContent.centerYAnchor),
            timeLabel.widthAnchor.constraint(greaterThanOrEqualToConstant: 38),

            remainingLabel.trailingAnchor.constraint(equalTo: bottomContent.trailingAnchor, constant: -14),
            remainingLabel.centerYAnchor.constraint(equalTo: bottomContent.centerYAnchor),
            remainingLabel.widthAnchor.constraint(greaterThanOrEqualToConstant: 44),

            slider.leadingAnchor.constraint(equalTo: timeLabel.trailingAnchor, constant: 10),
            slider.trailingAnchor.constraint(equalTo: remainingLabel.leadingAnchor, constant: -10),
            slider.centerYAnchor.constraint(equalTo: bottomContent.centerYAnchor),

            livePillRow.leadingAnchor.constraint(equalTo: bottomContent.leadingAnchor, constant: 14),
            livePillRow.trailingAnchor.constraint(equalTo: bottomContent.trailingAnchor, constant: -14),
            livePillRow.centerYAnchor.constraint(equalTo: bottomContent.centerYAnchor),
            liveBadge.heightAnchor.constraint(equalToConstant: 22),

            spinner.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            spinner.centerYAnchor.constraint(equalTo: view.centerYAnchor),

            toastLabel.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            toastLabel.topAnchor.constraint(equalTo: topRow.bottomAnchor, constant: 14),
            toastLabel.heightAnchor.constraint(equalToConstant: 32),

            unlockGlass.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            unlockGlass.topAnchor.constraint(equalTo: safe.topAnchor, constant: 12)
        ])
    }

    private func configureGlassCircle(_ glass: UIVisualEffectView, button: UIButton, size: CGFloat) {
        glass.layer.cornerRadius = size / 2
        glass.layer.borderWidth = 0.75
        glass.layer.borderColor = UIColor.white.withAlphaComponent(0.18).cgColor
        glass.clipsToBounds = true
        glass.translatesAutoresizingMaskIntoConstraints = false
        button.translatesAutoresizingMaskIntoConstraints = false
        glass.contentView.addSubview(button)
        NSLayoutConstraint.activate([
            glass.widthAnchor.constraint(equalToConstant: size),
            glass.heightAnchor.constraint(equalToConstant: size),
            button.topAnchor.constraint(equalTo: glass.contentView.topAnchor),
            button.bottomAnchor.constraint(equalTo: glass.contentView.bottomAnchor),
            button.leadingAnchor.constraint(equalTo: glass.contentView.leadingAnchor),
            button.trailingAnchor.constraint(equalTo: glass.contentView.trailingAnchor)
        ])
    }

    private func styleGlassPill(_ glass: UIVisualEffectView, radius: CGFloat) {
        glass.layer.cornerRadius = radius
        glass.layer.borderWidth = 0.75
        glass.layer.borderColor = UIColor.white.withAlphaComponent(0.18).cgColor
        glass.clipsToBounds = true
        glass.translatesAutoresizingMaskIntoConstraints = false
    }

    private func configurePillIcon(_ btn: UIButton, systemName: String, action: Selector) {
        btn.setImage(UIImage(systemName: systemName, withConfiguration: UIImage.SymbolConfiguration(pointSize: 15, weight: .semibold)), for: .normal)
        btn.tintColor = .white
        btn.translatesAutoresizingMaskIntoConstraints = false
        btn.addTarget(self, action: action, for: .touchUpInside)
        NSLayoutConstraint.activate([
            btn.widthAnchor.constraint(equalToConstant: 30),
            btn.heightAnchor.constraint(equalToConstant: 30)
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

    // MARK: - HUD Visibility & Gestures

    private func setHudHidden(_ hidden: Bool) {
        topGradientView.isHidden = hidden
        bottomGradientView.isHidden = hidden
        topRow.isHidden = hidden
        centerControls.isHidden = hidden
        bottomPill.isHidden = hidden
    }

    private func showControls(autoHide: Bool) {
        controlsVisible = true
        setHudHidden(false)
        UIView.animate(withDuration: 0.2) {
            self.topGradientView.alpha = 1
            self.bottomGradientView.alpha = 1
            self.topRow.alpha = 1
            self.centerControls.alpha = 1
            self.bottomPill.alpha = 1
        }
        if autoHide { scheduleHideControls() } else { hideTimer?.invalidate() }
    }

    private func hideControlsAnimated() {
        controlsVisible = false
        hideTimer?.invalidate()
        UIView.animate(withDuration: 0.22, animations: {
            self.topGradientView.alpha = 0
            self.bottomGradientView.alpha = 0
            self.topRow.alpha = 0
            self.centerControls.alpha = 0
            self.bottomPill.alpha = 0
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
            guard playing, !self.isScrubbing, self.playlistOverlay.isHidden, self.presentedViewController == nil, self.errorCard.isHidden else { return }
            self.hideControlsAnimated()
        }
    }

    @objc private func backgroundTapped() {
        if isLocked {
            showUnlockButtonTemporarily()
            return
        }
        if controlsVisible { hideControlsAnimated() } else { showControls(autoHide: true) }
    }

    @objc private func backgroundDoubleTapped(_ gesture: UITapGestureRecognizer) {
        guard !isLocked else {
            showUnlockButtonTemporarily()
            return
        }
        guard !currentItem.isLive else {
            playPauseTapped()
            return
        }
        let x = gesture.location(in: view).x
        if x < view.bounds.width * 0.4 {
            mediaPlayer?.jump(by: -10)
            showToast("-10s")
        } else if x > view.bounds.width * 0.6 {
            mediaPlayer?.jump(by: 10)
            showToast("+10s")
        } else {
            playPauseTapped()
        }
    }

    @objc private func handleSwipeUp() {
        guard !isLocked, queue.count > 1, playlistOverlay.isHidden else { return }
        hideTimer?.invalidate()
        let title = currentItem.isLive ? "Senderliste" : "Wiedergabeliste"
        playlistOverlay.show(queue: queue, currentIndex: currentIndex, title: title)
    }

    @objc private func handleSwipeRight() {
        guard !isLocked, playlistOverlay.isHidden else { return }
        stepPrevTapped()
    }

    @objc private func handleSwipeLeft() {
        guard !isLocked, playlistOverlay.isHidden else { return }
        stepNextTapped()
    }

    @objc private func lockTapped() {
        isLocked = true
        hideControlsAnimated()
        showUnlockButtonTemporarily()
        showToast("Bildschirm gesperrt")
    }

    @objc private func unlockTapped() {
        isLocked = false
        unlockHideTimer?.invalidate()
        unlockHideTimer = nil
        UIView.animate(withDuration: 0.18, animations: {
            self.unlockGlass.alpha = 0
        }) { _ in
            self.unlockGlass.isHidden = true
        }
        showControls(autoHide: true)
        showToast("Entsperrt")
    }

    private func showUnlockButtonTemporarily() {
        unlockHideTimer?.invalidate()
        unlockGlass.isHidden = false
        UIView.animate(withDuration: 0.18) {
            self.unlockGlass.alpha = 1
        }
        unlockHideTimer = Timer.scheduledTimer(withTimeInterval: 3.0, repeats: false) { [weak self] _ in
            guard let self = self, self.isLocked else { return }
            UIView.animate(withDuration: 0.22, animations: {
                self.unlockGlass.alpha = 0
            }) { _ in
                if self.isLocked {
                    self.unlockGlass.isHidden = true
                }
            }
        }
    }

    private func showToast(_ text: String) {
        toastTimer?.invalidate()
        toastLabel.text = "   \(text)   "
        UIView.animate(withDuration: 0.16) { self.toastLabel.alpha = 1 }
        toastTimer = Timer.scheduledTimer(withTimeInterval: 1.8, repeats: false) { [weak self] _ in
            UIView.animate(withDuration: 0.25) { self?.toastLabel.alpha = 0 }
        }
    }

    // MARK: - Transport & Feature Actions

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

    @objc private func leftCenterTapped() {
        if currentItem.isLive {
            stepPrevTapped()
        } else {
            mediaPlayer?.jump(by: -10)
            showToast("-10s")
            showControls(autoHide: true)
        }
    }

    @objc private func rightCenterTapped() {
        if currentItem.isLive {
            stepNextTapped()
        } else {
            mediaPlayer?.jump(by: 10)
            showToast("+10s")
            showControls(autoHide: true)
        }
    }

    private func stepPrevTapped() {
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
        showToast(Self.cleanChannelName(currentItem.title))
    }

    private func stepNextTapped() {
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
        showToast(Self.cleanChannelName(currentItem.title))
    }

    @objc private func muteTapped() {
        isMuted.toggle()
        mediaPlayer?.isMuted = isMuted
        let name = isMuted ? "speaker.slash.fill" : "speaker.wave.2.fill"
        muteButton.setImage(UIImage(systemName: name, withConfiguration: UIImage.SymbolConfiguration(pointSize: 16, weight: .semibold)), for: .normal)
        showToast(isMuted ? "Stumm" : "Ton ein")
        showControls(autoHide: true)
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

    private func rebuildMoreMenu() {
        var actions: [UIMenuElement] = []

        actions.append(UIAction(title: "Tonspur wählen", image: UIImage(systemName: "waveform")) { [weak self] _ in
            self?.audioTracksTapped()
        })
        actions.append(UIAction(title: "Untertitel wählen", image: UIImage(systemName: "captions.bubble")) { [weak self] _ in
            self?.subtitleTracksTapped()
        })

        if !currentItem.isLive {
            let speedLabel = abs(currentSpeed - 1.0) < 0.01 ? "1×" : "\(String(format: "%g", currentSpeed))×"
            let speedActions = [0.75, 1.0, 1.25, 1.5, 2.0].map { (spd: Float) -> UIAction in
                let title = spd == 1.0 ? "1× (Normal)" : "\(String(format: "%g", spd))×"
                return UIAction(title: title, state: abs(currentSpeed - spd) < 0.01 ? .on : .off) { [weak self] _ in
                    guard let self else { return }
                    self.currentSpeed = spd
                    self.mediaPlayer?.rate = spd
                    self.rebuildMoreMenu()
                    self.showToast("Tempo: \(title)")
                    self.scheduleHideControls()
                }
            }
            actions.append(UIMenu(title: "Tempo (\(speedLabel))", image: UIImage(systemName: "gauge.medium"), children: speedActions))
        }

        let sleepActive = sleepTimer != nil
        actions.append(UIAction(
            title: sleepActive ? "Sleep-Timer (Aktiv)" : "Sleep-Timer",
            image: UIImage(systemName: sleepActive ? "moon.zzz.fill" : "moon.zzz")
        ) { [weak self] _ in
            self?.sleepTimerTapped()
        })

        actions.append(UIAction(
            title: zoomFill ? "Bildformat: Einpassen" : "Bildformat: Füllen",
            image: UIImage(systemName: "arrow.up.left.and.arrow.down.right")
        ) { [weak self] _ in
            self?.zoomTapped()
        })

        actions.append(UIAction(title: "Bild-in-Bild (PiP)", image: UIImage(systemName: "pip.enter")) { [weak self] _ in
            self?.pipTapped()
        })

        if currentItem.isLive && !currentItem.itemId.isEmpty {
            let isFav = currentItem.isFavorite
            actions.append(UIAction(
                title: isFav ? "Aus Favoriten entfernen" : "Zu Favoriten",
                image: UIImage(systemName: isFav ? "star.fill" : "star")
            ) { [weak self] _ in
                self?.favoriteTapped()
            })
        }

        actions.append(UIAction(title: "Bildschirm sperren", image: UIImage(systemName: "lock")) { [weak self] _ in
            self?.lockTapped()
        })

        moreButton.menu = UIMenu(title: "", children: actions)
    }

    @objc private func pipTapped() {
        if let player = mediaPlayer, player.supportsPiP {
            player.startPiP()
            return
        }
        // For Xtream .ts Live-TV streams, seamlessly switch to .m3u8 in AVEngine for native PiP
        let raw = currentItem.url.absoluteString
        if currentItem.isLive, raw.lowercased().hasSuffix(".ts"),
           let hlsUrl = URL(string: String(raw.dropLast(3)) + ".m3u8") {
            let item = currentItem
            forceMPV = false
            teardownPlayer()
            let av = AVEngine()
            av.onRestoreFromPiP = { [weak self] completion in
                self?.showControls(autoHide: true)
                completion(true)
            }
            av.view.translatesAutoresizingMaskIntoConstraints = false
            videoContainerView.addSubview(av.view)
            NSLayoutConstraint.activate([
                av.view.topAnchor.constraint(equalTo: videoContainerView.topAnchor),
                av.view.leadingAnchor.constraint(equalTo: videoContainerView.leadingAnchor),
                av.view.trailingAnchor.constraint(equalTo: videoContainerView.trailingAnchor),
                av.view.bottomAnchor.constraint(equalTo: videoContainerView.bottomAnchor)
            ])
            view.layoutIfNeeded()
            av.onState = { [weak self] st in self?.handleEngineState(st) }
            av.onTick = { [weak self] in self?.handleEngineTick() }
            mediaPlayer = av
            av.isMuted = isMuted
            av.setFill(zoomFill)
            av.open(url: hlsUrl, isLive: item.isLive)
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) {
                av.startPiP()
            }
            return
        }
        openAVPlayerFallback()
    }

    @objc private func zoomTapped() {
        zoomFill.toggle()
        mediaPlayer?.setFill(zoomFill)
        rebuildMoreMenu()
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
            pop.sourceView = moreButton
            pop.sourceRect = moreButton.bounds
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
            pop.sourceView = moreButton
            pop.sourceRect = moreButton.bounds
        }
        present(sheet, animated: true)
    }

    @objc private func retryTapped() {
        loadCurrentItem(useSavedStartPosition: true)
    }

    @objc private func favoriteTapped() {
        guard currentIndex >= 0, currentIndex < queue.count else { return }
        let newState = !queue[currentIndex].isFavorite
        queue[currentIndex].isFavorite = newState
        updateFavoriteIcon()
        onToggleFavorite?(queue[currentIndex].itemId, newState)
        showToast(newState ? "Zu Favoriten hinzugefügt" : "Aus Favoriten entfernt")
        showControls(autoHide: true)
    }

    @objc private func speedTapped() {
        guard !currentItem.isLive else { return }
        hideTimer?.invalidate()
        let speeds: [Float] = [0.75, 1.0, 1.25, 1.5, 2.0]
        let sheet = UIAlertController(title: "Wiedergabegeschwindigkeit", message: nil, preferredStyle: .actionSheet)
        for spd in speeds {
            let label = spd == 1.0 ? "1× (Normal)" : "\(String(format: "%g", spd))×"
            let prefix = abs(currentSpeed - spd) < 0.01 ? "✓ " : ""
            sheet.addAction(UIAlertAction(title: "\(prefix)\(label)", style: .default) { [weak self] _ in
                guard let self = self else { return }
                self.currentSpeed = spd
                self.mediaPlayer?.rate = spd
                self.rebuildMoreMenu()
                self.showToast("Tempo: \(label)")
                self.scheduleHideControls()
            })
        }
        sheet.addAction(UIAlertAction(title: "Abbrechen", style: .cancel) { [weak self] _ in
            self?.scheduleHideControls()
        })
        if let pop = sheet.popoverPresentationController {
            pop.sourceView = moreButton
            pop.sourceRect = moreButton.bounds
        }
        present(sheet, animated: true)
    }

    @objc private func sleepTimerTapped() {
        hideTimer?.invalidate()
        var statusMsg: String? = nil
        if let end = sleepEndDate, end > Date() {
            let mins = max(1, Int(ceil(end.timeIntervalSinceNow / 60)))
            statusMsg = "Aktiv: noch ca. \(mins) Min."
        }
        let sheet = UIAlertController(title: "Sleep-Timer", message: statusMsg, preferredStyle: .actionSheet)
        if sleepTimer != nil {
            sheet.addAction(UIAlertAction(title: "Timer ausschalten", style: .destructive) { [weak self] _ in
                self?.cancelSleepTimer()
                self?.showToast("Sleep-Timer deaktiviert")
                self?.scheduleHideControls()
            })
        }
        for mins in [15, 30, 45, 60, 90] {
            sheet.addAction(UIAlertAction(title: "\(mins) Minuten", style: .default) { [weak self] _ in
                self?.startSleepTimer(minutes: mins)
                self?.showToast("Sleep-Timer: \(mins) Min.")
                self?.scheduleHideControls()
            })
        }
        sheet.addAction(UIAlertAction(title: "Abbrechen", style: .cancel) { [weak self] _ in
            self?.scheduleHideControls()
        })
        if let pop = sheet.popoverPresentationController {
            pop.sourceView = moreButton
            pop.sourceRect = moreButton.bounds
        }
        present(sheet, animated: true)
    }

    private func startSleepTimer(minutes: Int) {
        sleepTimer?.invalidate()
        let seconds = TimeInterval(minutes * 60)
        sleepEndDate = Date().addingTimeInterval(seconds)
        rebuildMoreMenu()
        sleepTimer = Timer.scheduledTimer(withTimeInterval: seconds, repeats: false) { [weak self] _ in
            guard let self = self else { return }
            self.cancelSleepTimer()
            self.mediaPlayer?.pause()
            self.updatePlayPauseIcon(isPlaying: false)
            self.refreshNowPlaying()
            self.showToast("Sleep-Timer abgelaufen")
        }
    }

    private func cancelSleepTimer() {
        sleepTimer?.invalidate()
        sleepTimer = nil
        sleepEndDate = nil
        rebuildMoreMenu()
    }

    @objc private func openAVPlayerFallback() {
        let resumeSeconds = (!currentItem.isLive && (mediaPlayer?.currentTime ?? 0) > 1) ? (mediaPlayer?.currentTime ?? 0) : 0
        mediaPlayer?.stop()
        let headers = ["User-Agent": "VLC/3.0.20 LibVLC/3.0.20"]
        let asset = AVURLAsset(url: currentItem.url, options: ["AVURLAssetHTTPHeaderFieldsKey": headers])
        let player = AVPlayer(playerItem: AVPlayerItem(asset: asset))
        if resumeSeconds > 1 {
            player.seek(to: CMTime(seconds: resumeSeconds, preferredTimescale: 600))
        }
        let vc = AVPlayerViewController()
        vc.player = player
        vc.allowsPictureInPicturePlayback = true
        if #available(iOS 14.2, *) {
            vc.canStartPictureInPictureAutomaticallyFromInline = true
        }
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
        reconnectWorkItem?.cancel()
        reconnectWorkItem = nil
        sleepTimer?.invalidate()
        sleepTimer = nil
        hideTimer?.invalidate()
        toastTimer?.invalidate()
        teardownRemoteCommands()
        teardownPlayer()
        dismiss(animated: true)
    }

    private func updatePlayPauseIcon(isPlaying: Bool) {
        let name = isPlaying ? "pause.fill" : "play.fill"
        playPauseButton.setImage(UIImage(systemName: name, withConfiguration: UIImage.SymbolConfiguration(pointSize: 32, weight: .bold)), for: .normal)
    }

    private static func formatSeconds(_ totalSec: Int) -> String {
        let s = max(0, totalSec)
        let h = s / 3600
        let m = (s % 3600) / 60
        let sec = s % 60
        return h > 0 ? String(format: "%d:%02d:%02d", h, m, sec) : String(format: "%02d:%02d", m, sec)
    }

    // MARK: - MPVEngine Callbacks

    private func applyInitialSeekIfNeeded() {
        guard !didApplyInitialSeek,
              let player = mediaPlayer,
              !currentItem.isLive,
              currentItem.startPosition > 0.02,
              currentItem.startPosition < 0.94,
              player.isSeekable,
              player.lengthMs > 0 else { return }
        didApplyInitialSeek = true
        initialSeekAppliedAt = CACurrentMediaTime()
        let targetPos = currentItem.startPosition
        lastKnownPosition = targetPos
        lastReportedPosition = targetPos
        slider.value = targetPos
        player.position = targetPos
    }

    private func handleEngineState(_ state: EngineState) {
        guard let player = mediaPlayer else { return }
        switch state {
        case .opening:
            spinner.startAnimating()
        case .playing:
            reconnectAttempts = 0
            reconnectWorkItem?.cancel()
            reconnectWorkItem = nil
            spinner.stopAnimating()
            errorCard.isHidden = true
            updatePlayPauseIcon(isPlaying: true)
            applyInitialSeekIfNeeded()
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
                    showToast("Nächste: \(Self.cleanChannelName(currentItem.title))")
                } else {
                    closeTapped()
                }
            }
        case .error:
            if player is AVEngine && !forceMPV {
                forceMPV = true
                let item = currentItem
                rebuildPlayer(for: item.url)
                mediaPlayer?.isMuted = isMuted
                mediaPlayer?.setFill(zoomFill)
                mediaPlayer?.rate = item.isLive ? 1.0 : currentSpeed
                mediaPlayer?.open(url: item.url, isLive: item.isLive)
                return
            }
            if currentItem.isLive && reconnectAttempts < 3 {
                reconnectAttempts += 1
                spinner.startAnimating()
                showToast("Verbindung wird neu aufgebaut (\(reconnectAttempts)/3)…")
                let targetUrl = currentItem.url
                let work = DispatchWorkItem { [weak self] in
                    guard let self = self, self.currentItem.url == targetUrl else { return }
                    self.mediaPlayer?.open(url: targetUrl, isLive: true)
                }
                reconnectWorkItem?.cancel()
                reconnectWorkItem = work
                DispatchQueue.main.asyncAfter(deadline: .now() + 1.5, execute: work)
                return
            }
            spinner.stopAnimating()
            errorCard.isHidden = false
            showControls(autoHide: false)
        }
        refreshNowPlaying()
    }

    private func handleEngineTick() {
        guard let player = mediaPlayer else { return }
        spinner.stopAnimating()
        applyInitialSeekIfNeeded()
        if !currentItem.isLive && !isScrubbing {
            let pendingInitialSeek = !didApplyInitialSeek && currentItem.startPosition > 0.02 && currentItem.startPosition < 0.94
            let pos = player.position
            let settlingSeek = initialSeekAppliedAt > 0
                && (CACurrentMediaTime() - initialSeekAppliedAt) < 2.5
                && abs(pos - currentItem.startPosition) > 0.02
            if !pendingInitialSeek && !settlingSeek && pos.isFinite && pos >= 0 && pos <= 1 && player.lengthMs > 0 {
                if settlingSeek == false { initialSeekAppliedAt = 0 }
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

    // MARK: - Shared Full-Screen Glass Playlist Overlay

    private func setupBottomPlaylistOverlay() {
        playlistOverlay.translatesAutoresizingMaskIntoConstraints = false
        playlistOverlay.onSelectIndex = { [weak self] qIdx in
            guard let self = self, qIdx != self.currentIndex else { return }
            self.reportCurrentProgressIfNeeded()
            self.currentIndex = qIdx
            self.loadCurrentItem(useSavedStartPosition: true)
            self.showToast(Self.cleanChannelName(self.currentItem.title))
        }
        playlistOverlay.onToggleFavorite = { [weak self] qIdx in
            guard let self = self, qIdx >= 0, qIdx < self.queue.count else { return }
            let newState = !self.queue[qIdx].isFavorite
            self.queue[qIdx].isFavorite = newState
            if qIdx == self.currentIndex {
                self.updateFavoriteIcon()
            }
            self.onToggleFavorite?(self.queue[qIdx].itemId, newState)
        }
        playlistOverlay.onClose = { [weak self] in
            self?.scheduleHideControls()
        }
        view.addSubview(playlistOverlay)
        NSLayoutConstraint.activate([
            playlistOverlay.topAnchor.constraint(equalTo: view.topAnchor),
            playlistOverlay.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            playlistOverlay.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            playlistOverlay.bottomAnchor.constraint(equalTo: view.bottomAnchor)
        ])
    }

    @objc private func playlistButtonTapped() {
        handleSwipeUp()
    }
}

private final class GradientPassthroughView: UIView {
    override class var layerClass: AnyClass { CAGradientLayer.self }

    init(topToBottom: Bool) {
        super.init(frame: .zero)
        isUserInteractionEnabled = false
        guard let grad = layer as? CAGradientLayer else { return }
        grad.colors = topToBottom
            ? [UIColor.black.withAlphaComponent(0.72).cgColor, UIColor.clear.cgColor]
            : [UIColor.clear.cgColor, UIColor.black.withAlphaComponent(0.78).cgColor]
        grad.startPoint = CGPoint(x: 0.5, y: 0.0)
        grad.endPoint = CGPoint(x: 0.5, y: 1.0)
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }
}
