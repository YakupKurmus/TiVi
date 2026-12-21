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
    let isLive: Bool
    let itemId: String
    let episodeId: String
    let startPosition: Float
}

/// Native full-screen iOS video player backed by Hybrid KSPlayer (AVPlayer for HLS/MP4 + FFmpeg/Metal for MKV/TS),
/// styled after the Apple iOS System Player (frosted glass pills & circles), with a bottom-aligned frosted-glass
/// Live-TV channel/group overlay (logos, name filter, ":" prefix stripping), AirPlay, Chromecast, Bluetooth & background audio.
final class NativePlayerViewController: UIViewController, UITableViewDataSource, UITableViewDelegate, UITextFieldDelegate {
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
    private var isMuted = false
    private var hideTimer: Timer?
    private var toastTimer: Timer?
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
    private let topLeftPill = UIVisualEffectView(effect: UIBlurEffect(style: .systemUltraThinMaterialDark))
    private let audioButton = UIButton(type: .system)
    private let subtitleButton = UIButton(type: .system)
    private let zoomButton = UIButton(type: .system)
    private let muteGlass = UIVisualEffectView(effect: UIBlurEffect(style: .systemUltraThinMaterialDark))
    private let muteButton = UIButton(type: .system)
    private let listGlass = UIVisualEffectView(effect: UIBlurEffect(style: .systemUltraThinMaterialDark))
    private let listButton = UIButton(type: .system)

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
    private let liveListHintLabel = UILabel()

    // Bottom-aligned frosted-glass Channel/Group Overlay
    private let playlistBackdrop = UIView()
    private let playlistGlass = UIVisualEffectView(effect: UIBlurEffect(style: .systemUltraThinMaterialDark))
    private let playlistHeaderLabel = UILabel()
    private let searchField = UITextField()
    private let groupScrollView = UIScrollView()
    private let groupStackView = UIStackView()
    private let playlistTableView = UITableView(frame: .zero, style: .plain)
    private var availableGroups: [String] = ["Alle"]
    private var selectedGroup: String = "Alle"
    private var searchQuery: String = ""
    private var filteredIndices: [Int] = []
    private var isPlaylistVisible = false

    private let spinner = UIActivityIndicatorView(style: .large)
    private let toastLabel = UILabel()
    private let errorCard = UIView()
    private let errorHeadingLabel = UILabel()
    private let errorMessageLabel = UILabel()

    private static let logoCache = NSCache<NSString, UIImage>()

    private var currentItem: NativeQueueItem {
        let safeIdx = max(0, min(currentIndex, queue.count - 1))
        return queue[safeIdx]
    }

    /// Strips leading channel numbers (e.g. "#12 ") and everything before and including ":" (e.g. "DE: Das Erste" -> "Das Erste").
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
        if let colonIdx = s.firstIndex(of: ":") {
            let after = String(s[s.index(after: colonIdx)...]).trimmingCharacters(in: .whitespaces)
            if !after.isEmpty {
                s = after
            }
        }
        return s.isEmpty ? raw : s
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

    private func refreshNowPlaying() {
        guard let p = mediaPlayer else { return }
        let item = currentItem
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: Self.cleanChannelName(item.title),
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
        setupRemoteCommands()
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
        timeLabel.text = "0:00"
        remainingLabel.text = "-0:00"

        updateModeUI()
        rebuildPlayer()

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
        listGlass.isHidden = !hasMultiple
        playlistHeaderLabel.text = isLive ? "Senderliste" : "Wiedergabeliste"

        timeLabel.isHidden = isLive
        remainingLabel.isHidden = isLive
        slider.isHidden = isLive
        livePillRow.isHidden = !isLive
        liveTitleLabel.text = displayTitle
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

        if isPlaylistVisible {
            playlistTableView.reloadData()
        }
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
        let swipeDown = UISwipeGestureRecognizer(target: self, action: #selector(handleSwipeDown))
        swipeDown.direction = .down
        tapBackgroundView.addGestureRecognizer(swipeUp)
        tapBackgroundView.addGestureRecognizer(swipeDown)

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

        // Frosted-glass pill: AirPlay + Chromecast + Audio + Subtitles + Zoom
        styleGlassPill(topLeftPill, radius: 21)
        topRow.addSubview(topLeftPill)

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

        configurePillIcon(audioButton, systemName: "waveform", action: #selector(audioTracksTapped))
        configurePillIcon(subtitleButton, systemName: "captions.bubble", action: #selector(subtitleTracksTapped))
        configurePillIcon(zoomButton, systemName: "arrow.up.left.and.arrow.down.right", action: #selector(zoomTapped))

        let pillStack = UIStackView(arrangedSubviews: [routePicker, castButton, audioButton, subtitleButton, zoomButton])
        pillStack.axis = .horizontal
        pillStack.alignment = .center
        pillStack.spacing = 8
        pillStack.translatesAutoresizingMaskIntoConstraints = false
        topLeftPill.contentView.addSubview(pillStack)
        NSLayoutConstraint.activate([
            pillStack.topAnchor.constraint(equalTo: topLeftPill.contentView.topAnchor, constant: 6),
            pillStack.bottomAnchor.constraint(equalTo: topLeftPill.contentView.bottomAnchor, constant: -6),
            pillStack.leadingAnchor.constraint(equalTo: topLeftPill.contentView.leadingAnchor, constant: 12),
            pillStack.trailingAnchor.constraint(equalTo: topLeftPill.contentView.trailingAnchor, constant: -12),
            topLeftPill.heightAnchor.constraint(equalToConstant: 42)
        ])

        muteButton.setImage(UIImage(systemName: "speaker.wave.2.fill", withConfiguration: UIImage.SymbolConfiguration(pointSize: 16, weight: .semibold)), for: .normal)
        muteButton.tintColor = .white
        muteButton.addTarget(self, action: #selector(muteTapped), for: .touchUpInside)
        configureGlassCircle(muteGlass, button: muteButton, size: 42)
        topRow.addSubview(muteGlass)

        listButton.setImage(UIImage(systemName: "list.bullet", withConfiguration: UIImage.SymbolConfiguration(pointSize: 16, weight: .semibold)), for: .normal)
        listButton.tintColor = .white
        listButton.addTarget(self, action: #selector(playlistButtonTapped), for: .touchUpInside)
        configureGlassCircle(listGlass, button: listButton, size: 42)
        topRow.addSubview(listGlass)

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

        liveTitleLabel.font = .systemFont(ofSize: 14, weight: .semibold)
        liveTitleLabel.textColor = .white
        liveTitleLabel.lineBreakMode = .byTruncatingTail
        liveTitleLabel.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)

        liveListHintLabel.text = "Senderliste ▲"
        liveListHintLabel.font = .systemFont(ofSize: 12, weight: .semibold)
        liveListHintLabel.textColor = UIColor.white.withAlphaComponent(0.8)
        liveListHintLabel.setContentHuggingPriority(.required, for: .horizontal)

        livePillRow.axis = .horizontal
        livePillRow.alignment = .center
        livePillRow.spacing = 10
        livePillRow.translatesAutoresizingMaskIntoConstraints = false
        livePillRow.addArrangedSubview(liveBadge)
        livePillRow.addArrangedSubview(liveTitleLabel)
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

            topLeftPill.leadingAnchor.constraint(equalTo: closeGlassButton.trailingAnchor, constant: 10),
            topLeftPill.centerYAnchor.constraint(equalTo: topRow.centerYAnchor),

            muteGlass.trailingAnchor.constraint(equalTo: topRow.trailingAnchor),
            muteGlass.centerYAnchor.constraint(equalTo: topRow.centerYAnchor),

            listGlass.trailingAnchor.constraint(equalTo: muteGlass.leadingAnchor, constant: -8),
            listGlass.centerYAnchor.constraint(equalTo: topRow.centerYAnchor),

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
            toastLabel.heightAnchor.constraint(equalToConstant: 32)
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
            guard playing, !self.isScrubbing, !self.isPlaylistVisible, self.presentedViewController == nil, self.errorCard.isHidden else { return }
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
        guard currentItem.isLive, queue.count > 1 else { return }
        stepNextTapped()
    }

    @objc private func handleSwipeDown() {
        guard currentItem.isLive, queue.count > 1 else { return }
        stepPrevTapped()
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
        playPauseButton.setImage(UIImage(systemName: name, withConfiguration: UIImage.SymbolConfiguration(pointSize: 32, weight: .bold)), for: .normal)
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
                    showToast("Nächste: \(Self.cleanChannelName(currentItem.title))")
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

    // MARK: - Bottom-Aligned Transparent Glass Channel/Group Overlay

    private func setupBottomPlaylistOverlay() {
        playlistBackdrop.backgroundColor = UIColor.black.withAlphaComponent(0.38)
        playlistBackdrop.alpha = 0
        playlistBackdrop.isHidden = true
        playlistBackdrop.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(playlistBackdrop)

        let backdropTapView = UIView()
        backdropTapView.backgroundColor = .clear
        backdropTapView.translatesAutoresizingMaskIntoConstraints = false
        backdropTapView.addGestureRecognizer(UITapGestureRecognizer(target: self, action: #selector(closePlaylistOverlay)))
        playlistBackdrop.addSubview(backdropTapView)

        playlistGlass.layer.cornerRadius = 24
        playlistGlass.layer.borderWidth = 1
        playlistGlass.layer.borderColor = UIColor.white.withAlphaComponent(0.18).cgColor
        playlistGlass.clipsToBounds = true
        playlistGlass.translatesAutoresizingMaskIntoConstraints = false
        playlistBackdrop.addSubview(playlistGlass)

        let content = playlistGlass.contentView

        playlistHeaderLabel.text = "Senderliste"
        playlistHeaderLabel.font = .systemFont(ofSize: 17, weight: .bold)
        playlistHeaderLabel.textColor = .white

        let closeOverlayBtn = UIButton(type: .system)
        closeOverlayBtn.setImage(UIImage(systemName: "xmark", withConfiguration: UIImage.SymbolConfiguration(pointSize: 14, weight: .bold)), for: .normal)
        closeOverlayBtn.tintColor = .white
        closeOverlayBtn.backgroundColor = UIColor.white.withAlphaComponent(0.14)
        closeOverlayBtn.layer.cornerRadius = 15
        closeOverlayBtn.translatesAutoresizingMaskIntoConstraints = false
        closeOverlayBtn.addTarget(self, action: #selector(closePlaylistOverlay), for: .touchUpInside)
        NSLayoutConstraint.activate([
            closeOverlayBtn.widthAnchor.constraint(equalToConstant: 30),
            closeOverlayBtn.heightAnchor.constraint(equalToConstant: 30)
        ])

        let headerRow = UIStackView(arrangedSubviews: [playlistHeaderLabel, closeOverlayBtn])
        headerRow.axis = .horizontal
        headerRow.alignment = .center
        headerRow.translatesAutoresizingMaskIntoConstraints = false
        content.addSubview(headerRow)

        // Filter search bar
        searchField.delegate = self
        searchField.backgroundColor = UIColor.white.withAlphaComponent(0.12)
        searchField.textColor = .white
        searchField.tintColor = .white
        searchField.font = .systemFont(ofSize: 14)
        searchField.layer.cornerRadius = 14
        searchField.clearButtonMode = .whileEditing
        searchField.returnKeyType = .done
        searchField.attributedPlaceholder = NSAttributedString(
            string: "Sender filtern…",
            attributes: [.foregroundColor: UIColor.white.withAlphaComponent(0.48)]
        )
        let searchIcon = UIImageView(image: UIImage(systemName: "magnifyingglass"))
        searchIcon.tintColor = UIColor.white.withAlphaComponent(0.55)
        searchIcon.contentMode = .scaleAspectFit
        let iconWrap = UIView(frame: CGRect(x: 0, y: 0, width: 32, height: 20))
        searchIcon.frame = CGRect(x: 10, y: 2, width: 16, height: 16)
        iconWrap.addSubview(searchIcon)
        searchField.leftView = iconWrap
        searchField.leftViewMode = .always
        searchField.addTarget(self, action: #selector(searchChanged), for: .editingChanged)
        searchField.translatesAutoresizingMaskIntoConstraints = false
        content.addSubview(searchField)

        // Group switcher pills
        groupScrollView.showsHorizontalScrollIndicator = false
        groupScrollView.translatesAutoresizingMaskIntoConstraints = false
        groupStackView.axis = .horizontal
        groupStackView.spacing = 8
        groupStackView.translatesAutoresizingMaskIntoConstraints = false
        groupScrollView.addSubview(groupStackView)
        content.addSubview(groupScrollView)

        playlistTableView.backgroundColor = .clear
        playlistTableView.separatorColor = UIColor.white.withAlphaComponent(0.08)
        playlistTableView.separatorInset = UIEdgeInsets(top: 0, left: 66, bottom: 0, right: 14)
        playlistTableView.dataSource = self
        playlistTableView.delegate = self
        playlistTableView.rowHeight = 58
        playlistTableView.keyboardDismissMode = .onDrag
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

            // Bottom-aligned sheet
            playlistGlass.leadingAnchor.constraint(equalTo: safe.leadingAnchor, constant: 12),
            playlistGlass.trailingAnchor.constraint(equalTo: safe.trailingAnchor, constant: -12),
            playlistGlass.bottomAnchor.constraint(equalTo: safe.bottomAnchor, constant: -10),
            playlistGlass.heightAnchor.constraint(equalTo: view.heightAnchor, multiplier: 0.54).withPriority(.defaultHigh),
            playlistGlass.heightAnchor.constraint(lessThanOrEqualToConstant: 460),
            playlistGlass.heightAnchor.constraint(greaterThanOrEqualToConstant: 260),

            headerRow.topAnchor.constraint(equalTo: content.topAnchor, constant: 14),
            headerRow.leadingAnchor.constraint(equalTo: content.leadingAnchor, constant: 16),
            headerRow.trailingAnchor.constraint(equalTo: content.trailingAnchor, constant: -14),

            searchField.topAnchor.constraint(equalTo: headerRow.bottomAnchor, constant: 10),
            searchField.leadingAnchor.constraint(equalTo: content.leadingAnchor, constant: 14),
            searchField.trailingAnchor.constraint(equalTo: content.trailingAnchor, constant: -14),
            searchField.heightAnchor.constraint(equalToConstant: 36),

            groupScrollView.topAnchor.constraint(equalTo: searchField.bottomAnchor, constant: 10),
            groupScrollView.leadingAnchor.constraint(equalTo: content.leadingAnchor, constant: 14),
            groupScrollView.trailingAnchor.constraint(equalTo: content.trailingAnchor, constant: -14),
            groupScrollView.heightAnchor.constraint(equalToConstant: 32),

            groupStackView.topAnchor.constraint(equalTo: groupScrollView.contentLayoutGuide.topAnchor),
            groupStackView.bottomAnchor.constraint(equalTo: groupScrollView.contentLayoutGuide.bottomAnchor),
            groupStackView.leadingAnchor.constraint(equalTo: groupScrollView.contentLayoutGuide.leadingAnchor),
            groupStackView.trailingAnchor.constraint(equalTo: groupScrollView.contentLayoutGuide.trailingAnchor),
            groupStackView.heightAnchor.constraint(equalTo: groupScrollView.frameLayoutGuide.heightAnchor),

            playlistTableView.topAnchor.constraint(equalTo: groupScrollView.bottomAnchor, constant: 8),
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
        applyFilter()

        playlistBackdrop.isHidden = false
        playlistGlass.transform = CGAffineTransform(translationX: 0, y: 40)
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
        searchField.resignFirstResponder()
        UIView.animate(withDuration: 0.18, animations: {
            self.playlistBackdrop.alpha = 0
            self.playlistGlass.transform = CGAffineTransform(translationX: 0, y: 32)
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
            btn.layer.cornerRadius = 14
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
        applyFilter()
    }

    @objc private func searchChanged() {
        searchQuery = (searchField.text ?? "").trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        applyFilter()
    }

    func textFieldShouldReturn(_ textField: UITextField) -> Bool {
        textField.resignFirstResponder()
        return true
    }

    private func applyFilter() {
        filteredIndices = queue.enumerated().compactMap { idx, item in
            if selectedGroup != "Alle" && item.group != selectedGroup {
                return nil
            }
            if !searchQuery.isEmpty {
                let clean = Self.cleanChannelName(item.title).lowercased()
                let sub = item.subtitle.lowercased()
                if !clean.contains(searchQuery) && !sub.contains(searchQuery) {
                    return nil
                }
            }
            return idx
        }
        playlistTableView.reloadData()
    }

    func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int {
        filteredIndices.count
    }

    func tableView(_ tableView: UITableView, cellForRowAt indexPath: IndexPath) -> UITableViewCell {
        let reuseId = "GlassChannelLogoCell"
        let cell = (tableView.dequeueReusableCell(withIdentifier: reuseId) as? GlassChannelCell)
            ?? GlassChannelCell(style: .default, reuseIdentifier: reuseId)
        let qIdx = filteredIndices[indexPath.row]
        let item = queue[qIdx]
        let cleanTitle = Self.cleanChannelName(item.title)
        let sub = [item.subtitle, item.group].filter { !$0.isEmpty }.joined(separator: " · ")
        cell.configure(title: cleanTitle, subtitle: sub, logoUrl: item.logo, isLive: item.isLive, isCurrent: qIdx == currentIndex, cache: Self.logoCache)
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
        showToast(Self.cleanChannelName(currentItem.title))
    }
}

private final class GlassChannelCell: UITableViewCell {
    private let logoBox = UIView()
    private let logoImageView = UIImageView()
    private let monogramLabel = UILabel()
    private let titleLbl = UILabel()
    private let subtitleLbl = UILabel()
    private let livePill = UILabel()
    private var currentLogoKey: String = ""

    override init(style: UITableViewCell.CellStyle, reuseIdentifier: String?) {
        super.init(style: style, reuseIdentifier: reuseIdentifier)
        selectionStyle = .none

        logoBox.backgroundColor = UIColor.white.withAlphaComponent(0.10)
        logoBox.layer.cornerRadius = 10
        logoBox.layer.borderWidth = 0.75
        logoBox.layer.borderColor = UIColor.white.withAlphaComponent(0.14).cgColor
        logoBox.clipsToBounds = true
        logoBox.translatesAutoresizingMaskIntoConstraints = false
        contentView.addSubview(logoBox)

        logoImageView.contentMode = .scaleAspectFit
        logoImageView.translatesAutoresizingMaskIntoConstraints = false
        logoBox.addSubview(logoImageView)

        monogramLabel.font = .systemFont(ofSize: 13, weight: .bold)
        monogramLabel.textColor = UIColor.white.withAlphaComponent(0.7)
        monogramLabel.textAlignment = .center
        monogramLabel.translatesAutoresizingMaskIntoConstraints = false
        logoBox.addSubview(monogramLabel)

        titleLbl.font = .systemFont(ofSize: 14, weight: .semibold)
        titleLbl.textColor = .white
        titleLbl.lineBreakMode = .byTruncatingTail

        subtitleLbl.font = .systemFont(ofSize: 11, weight: .regular)
        subtitleLbl.textColor = UIColor.white.withAlphaComponent(0.62)
        subtitleLbl.lineBreakMode = .byTruncatingTail

        let textStack = UIStackView(arrangedSubviews: [titleLbl, subtitleLbl])
        textStack.axis = .vertical
        textStack.spacing = 2
        textStack.translatesAutoresizingMaskIntoConstraints = false
        contentView.addSubview(textStack)

        livePill.text = " ● LIVE "
        livePill.font = .systemFont(ofSize: 10, weight: .bold)
        livePill.textColor = .black
        livePill.backgroundColor = .white
        livePill.layer.cornerRadius = 8
        livePill.clipsToBounds = true
        livePill.translatesAutoresizingMaskIntoConstraints = false
        livePill.setContentHuggingPriority(.required, for: .horizontal)
        contentView.addSubview(livePill)

        NSLayoutConstraint.activate([
            logoBox.leadingAnchor.constraint(equalTo: contentView.leadingAnchor, constant: 14),
            logoBox.centerYAnchor.constraint(equalTo: contentView.centerYAnchor),
            logoBox.widthAnchor.constraint(equalToConstant: 40),
            logoBox.heightAnchor.constraint(equalToConstant: 40),

            logoImageView.topAnchor.constraint(equalTo: logoBox.topAnchor, constant: 3),
            logoImageView.bottomAnchor.constraint(equalTo: logoBox.bottomAnchor, constant: -3),
            logoImageView.leadingAnchor.constraint(equalTo: logoBox.leadingAnchor, constant: 3),
            logoImageView.trailingAnchor.constraint(equalTo: logoBox.trailingAnchor, constant: -3),

            monogramLabel.centerXAnchor.constraint(equalTo: logoBox.centerXAnchor),
            monogramLabel.centerYAnchor.constraint(equalTo: logoBox.centerYAnchor),

            textStack.leadingAnchor.constraint(equalTo: logoBox.trailingAnchor, constant: 12),
            textStack.centerYAnchor.constraint(equalTo: contentView.centerYAnchor),
            textStack.trailingAnchor.constraint(lessThanOrEqualTo: livePill.leadingAnchor, constant: -8),

            livePill.trailingAnchor.constraint(equalTo: contentView.trailingAnchor, constant: -14),
            livePill.centerYAnchor.constraint(equalTo: contentView.centerYAnchor),
            livePill.heightAnchor.constraint(equalToConstant: 18)
        ])
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    func configure(title: String, subtitle: String, logoUrl: String, isLive: Bool, isCurrent: Bool, cache: NSCache<NSString, UIImage>) {
        backgroundColor = isCurrent ? UIColor.white.withAlphaComponent(0.16) : .clear
        titleLbl.text = title
        titleLbl.font = .systemFont(ofSize: 14, weight: isCurrent ? .bold : .medium)
        subtitleLbl.text = subtitle
        subtitleLbl.isHidden = subtitle.isEmpty
        livePill.isHidden = !isCurrent
        livePill.text = isLive ? " ● LIVE " : " ▶ "

        currentLogoKey = logoUrl
        logoImageView.image = nil
        monogramLabel.text = String(title.prefix(2)).uppercased()
        monogramLabel.isHidden = false

        guard !logoUrl.isEmpty, let url = URL(string: logoUrl) else { return }
        if let cached = cache.object(forKey: logoUrl as NSString) {
            logoImageView.image = cached
            monogramLabel.isHidden = true
            return
        }
        URLSession.shared.dataTask(with: url) { [weak self] data, _, _ in
            guard let data = data, let img = UIImage(data: data) else { return }
            cache.setObject(img, forKey: logoUrl as NSString)
            DispatchQueue.main.async {
                guard let self = self, self.currentLogoKey == logoUrl else { return }
                self.logoImageView.image = img
                self.monogramLabel.isHidden = true
            }
        }.resume()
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
            ? [UIColor.black.withAlphaComponent(0.72).cgColor, UIColor.clear.cgColor]
            : [UIColor.clear.cgColor, UIColor.black.withAlphaComponent(0.78).cgColor]
        grad.startPoint = CGPoint(x: 0.5, y: 0.0)
        grad.endPoint = CGPoint(x: 0.5, y: 1.0)
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }
}
