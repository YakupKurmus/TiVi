import AVFoundation
import AVKit
import TiViVLCKit
import UIKit

/// Native full-screen iOS video player backed by MobileVLCKit (libVLC 3.6).
/// Plays MKV, AVI, MP4, TS, HLS, H.264, H.265/HEVC, AC3, EAC3, DTS and subtitles directly inside TiVi.
final class NativePlayerViewController: UIViewController, VLCMediaPlayerDelegate {
    private let streamURL: URL
    private let titleText: String
    private let subtitleText: String
    private let isLive: Bool
    private let startPosition: Float
    private let onDismissProgress: ((Float) -> Void)?

    private var mediaPlayer: VLCMediaPlayer!
    private var didApplyInitialSeek = false
    private var isScrubbing = false
    private var controlsVisible = true
    private var isZoomed = false
    private var hideTimer: Timer?
    private var lastKnownPosition: Float = 0

    // UI elements
    private let videoView = UIView()
    private let overlayView = UIView()
    private let topGradient = CAGradientLayer()
    private let bottomGradient = CAGradientLayer()
    private let topBar = UIStackView()
    private let titleLabel = UILabel()
    private let subtitleLabel = UILabel()
    private let centerControls = UIStackView()
    private let playPauseButton = UIButton(type: .system)
    private let rewindButton = UIButton(type: .system)
    private let forwardButton = UIButton(type: .system)
    private let audioButton = UIButton(type: .system)
    private let subtitleButton = UIButton(type: .system)
    private let zoomButton = UIButton(type: .system)
    private let bottomBar = UIView()
    private let timeLabel = UILabel()
    private let remainingLabel = UILabel()
    private let slider = UISlider()
    private let liveBadge = UILabel()
    private let spinner = UIActivityIndicatorView(style: .large)
    private let errorCard = UIView()
    private let errorMessageLabel = UILabel()

    init(
        url: URL,
        title: String,
        subtitle: String,
        isLive: Bool,
        startPosition: Float = 0,
        onDismissProgress: ((Float) -> Void)? = nil
    ) {
        self.streamURL = url
        self.titleText = title
        self.subtitleText = subtitle
        self.isLive = isLive
        self.startPosition = startPosition
        self.onDismissProgress = onDismissProgress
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
        setupPlayer()
        startPlayback()
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        topGradient.frame = CGRect(x: 0, y: 0, width: view.bounds.width, height: 140)
        bottomGradient.frame = CGRect(x: 0, y: view.bounds.height - 150, width: view.bounds.width, height: 150)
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
    }

    deinit {
        hideTimer?.invalidate()
        mediaPlayer?.delegate = nil
        mediaPlayer?.drawable = nil
        mediaPlayer?.stop()
    }

    private func configureAudioSession() {
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback, mode: .moviePlayback, options: [])
            try session.setActive(true)
        } catch {
            // Best effort
        }
    }

    private func setupPlayer() {
        let options: [String] = [
            "--network-caching=2000",
            "--live-caching=1500",
            "--http-reconnect",
            "--http-user-agent=VLC/3.0.20 LibVLC/3.0.20",
            "--avcodec-hw=any"
        ]
        mediaPlayer = VLCMediaPlayer(options: options)
        mediaPlayer.delegate = self
        mediaPlayer.drawable = videoView
    }

    private func startPlayback() {
        errorCard.isHidden = true
        spinner.startAnimating()
        didApplyInitialSeek = false

        let media = VLCMedia(url: streamURL)
        media.addOptions([
            "network-caching": isLive ? 1500 : 2500,
            "http-reconnect": true,
            "http-user-agent": "VLC/3.0.20 LibVLC/3.0.20"
        ])
        mediaPlayer.media = media
        mediaPlayer.play()
        scheduleHideControls()
    }

    private func setupViews() {
        // Video surface
        videoView.backgroundColor = .black
        videoView.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(videoView)

        // Overlay HUD
        overlayView.backgroundColor = .clear
        overlayView.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(overlayView)

        topGradient.colors = [UIColor.black.withAlphaComponent(0.78).cgColor, UIColor.clear.cgColor]
        overlayView.layer.addSublayer(topGradient)

        bottomGradient.colors = [UIColor.clear.cgColor, UIColor.black.withAlphaComponent(0.84).cgColor]
        overlayView.layer.addSublayer(bottomGradient)

        let tap = UITapGestureRecognizer(target: self, action: #selector(toggleControls))
        tap.cancelsTouchesInView = false
        view.addGestureRecognizer(tap)

        // Top Bar
        let closeBtn = makeGlassIconButton(systemName: "xmark", action: #selector(closeTapped))
        audioButton.setImage(UIImage(systemName: "speaker.wave.2.fill"), for: .normal)
        styleGlassButton(audioButton)
        audioButton.addTarget(self, action: #selector(audioTracksTapped), for: .touchUpInside)

        subtitleButton.setImage(UIImage(systemName: "captions.bubble.fill"), for: .normal)
        styleGlassButton(subtitleButton)
        subtitleButton.addTarget(self, action: #selector(subtitleTracksTapped), for: .touchUpInside)

        zoomButton.setImage(UIImage(systemName: "arrow.up.left.and.arrow.down.right"), for: .normal)
        styleGlassButton(zoomButton)
        zoomButton.addTarget(self, action: #selector(zoomTapped), for: .touchUpInside)

        titleLabel.text = titleText
        titleLabel.font = .systemFont(ofSize: 17, weight: .bold)
        titleLabel.textColor = .white
        titleLabel.lineBreakMode = .byTruncatingTail

        subtitleLabel.text = subtitleText
        subtitleLabel.font = .systemFont(ofSize: 13, weight: .medium)
        subtitleLabel.textColor = UIColor.white.withAlphaComponent(0.72)
        subtitleLabel.lineBreakMode = .byTruncatingTail

        let titleStack = UIStackView(arrangedSubviews: [titleLabel, subtitleLabel])
        titleStack.axis = .vertical
        titleStack.spacing = 2
        titleStack.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)

        topBar.axis = .horizontal
        topBar.alignment = .center
        topBar.spacing = 10
        topBar.translatesAutoresizingMaskIntoConstraints = false
        topBar.addArrangedSubview(closeBtn)
        topBar.addArrangedSubview(titleStack)
        topBar.addArrangedSubview(audioButton)
        topBar.addArrangedSubview(subtitleButton)
        topBar.addArrangedSubview(zoomButton)
        overlayView.addSubview(topBar)

        // Center playback controls
        rewindButton.setImage(UIImage(systemName: "gobackward.10", withConfiguration: UIImage.SymbolConfiguration(pointSize: 26, weight: .semibold)), for: .normal)
        rewindButton.tintColor = .white
        rewindButton.backgroundColor = UIColor.white.withAlphaComponent(0.16)
        rewindButton.layer.cornerRadius = 26
        rewindButton.translatesAutoresizingMaskIntoConstraints = false
        rewindButton.addTarget(self, action: #selector(rewindTapped), for: .touchUpInside)
        rewindButton.isHidden = isLive

        playPauseButton.setImage(UIImage(systemName: "pause.fill", withConfiguration: UIImage.SymbolConfiguration(pointSize: 30, weight: .bold)), for: .normal)
        playPauseButton.tintColor = .black
        playPauseButton.backgroundColor = .white
        playPauseButton.layer.cornerRadius = 34
        playPauseButton.translatesAutoresizingMaskIntoConstraints = false
        playPauseButton.addTarget(self, action: #selector(playPauseTapped), for: .touchUpInside)

        forwardButton.setImage(UIImage(systemName: "goforward.10", withConfiguration: UIImage.SymbolConfiguration(pointSize: 26, weight: .semibold)), for: .normal)
        forwardButton.tintColor = .white
        forwardButton.backgroundColor = UIColor.white.withAlphaComponent(0.16)
        forwardButton.layer.cornerRadius = 26
        forwardButton.translatesAutoresizingMaskIntoConstraints = false
        forwardButton.addTarget(self, action: #selector(forwardTapped), for: .touchUpInside)
        forwardButton.isHidden = isLive

        centerControls.axis = .horizontal
        centerControls.alignment = .center
        centerControls.spacing = 28
        centerControls.translatesAutoresizingMaskIntoConstraints = false
        centerControls.addArrangedSubview(rewindButton)
        centerControls.addArrangedSubview(playPauseButton)
        centerControls.addArrangedSubview(forwardButton)
        overlayView.addSubview(centerControls)

        // Bottom bar (Scrubber for VOD, LIVE pill for Live TV)
        bottomBar.translatesAutoresizingMaskIntoConstraints = false
        overlayView.addSubview(bottomBar)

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
        slider.addTarget(self, action: #selector(sliderTouchUp), for: [.touchUpInside, .touchUpOutside, .touchCancel])

        liveBadge.text = "  ● LIVE  "
        liveBadge.font = .systemFont(ofSize: 12, weight: .bold)
        liveBadge.textColor = .white
        liveBadge.backgroundColor = UIColor.systemRed.withAlphaComponent(0.85)
        liveBadge.layer.cornerRadius = 11
        liveBadge.clipsToBounds = true
        liveBadge.translatesAutoresizingMaskIntoConstraints = false
        liveBadge.isHidden = !isLive

        timeLabel.isHidden = isLive
        remainingLabel.isHidden = isLive
        slider.isHidden = isLive

        bottomBar.addSubview(timeLabel)
        bottomBar.addSubview(slider)
        bottomBar.addSubview(remainingLabel)
        bottomBar.addSubview(liveBadge)

        // Buffering spinner
        spinner.color = .white
        spinner.hidesWhenStopped = true
        spinner.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(spinner)

        // Error card
        setupErrorCard()

        let safe = view.safeAreaLayoutGuide
        NSLayoutConstraint.activate([
            videoView.topAnchor.constraint(equalTo: view.topAnchor),
            videoView.bottomAnchor.constraint(equalTo: view.bottomAnchor),
            videoView.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            videoView.trailingAnchor.constraint(equalTo: view.trailingAnchor),

            overlayView.topAnchor.constraint(equalTo: view.topAnchor),
            overlayView.bottomAnchor.constraint(equalTo: view.bottomAnchor),
            overlayView.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            overlayView.trailingAnchor.constraint(equalTo: view.trailingAnchor),

            topBar.topAnchor.constraint(equalTo: safe.topAnchor, constant: 12),
            topBar.leadingAnchor.constraint(equalTo: safe.leadingAnchor, constant: 16),
            topBar.trailingAnchor.constraint(equalTo: safe.trailingAnchor, constant: -16),

            rewindButton.widthAnchor.constraint(equalToConstant: 52),
            rewindButton.heightAnchor.constraint(equalToConstant: 52),
            playPauseButton.widthAnchor.constraint(equalToConstant: 68),
            playPauseButton.heightAnchor.constraint(equalToConstant: 68),
            forwardButton.widthAnchor.constraint(equalToConstant: 52),
            forwardButton.heightAnchor.constraint(equalToConstant: 52),

            centerControls.centerXAnchor.constraint(equalTo: overlayView.centerXAnchor),
            centerControls.centerYAnchor.constraint(equalTo: overlayView.centerYAnchor),

            bottomBar.leadingAnchor.constraint(equalTo: safe.leadingAnchor, constant: 18),
            bottomBar.trailingAnchor.constraint(equalTo: safe.trailingAnchor, constant: -18),
            bottomBar.bottomAnchor.constraint(equalTo: safe.bottomAnchor, constant: -16),
            bottomBar.heightAnchor.constraint(equalToConstant: 44),

            timeLabel.leadingAnchor.constraint(equalTo: bottomBar.leadingAnchor),
            timeLabel.centerYAnchor.constraint(equalTo: bottomBar.centerYAnchor),
            timeLabel.widthAnchor.constraint(greaterThanOrEqualToConstant: 48),

            remainingLabel.trailingAnchor.constraint(equalTo: bottomBar.trailingAnchor),
            remainingLabel.centerYAnchor.constraint(equalTo: bottomBar.centerYAnchor),
            remainingLabel.widthAnchor.constraint(greaterThanOrEqualToConstant: 54),

            slider.leadingAnchor.constraint(equalTo: timeLabel.trailingAnchor, constant: 10),
            slider.trailingAnchor.constraint(equalTo: remainingLabel.leadingAnchor, constant: -10),
            slider.centerYAnchor.constraint(equalTo: bottomBar.centerYAnchor),

            liveBadge.leadingAnchor.constraint(equalTo: bottomBar.leadingAnchor),
            liveBadge.centerYAnchor.constraint(equalTo: bottomBar.centerYAnchor),
            liveBadge.heightAnchor.constraint(equalToConstant: 24),

            spinner.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            spinner.centerYAnchor.constraint(equalTo: view.centerYAnchor)
        ])
    }

    private func setupErrorCard() {
        errorCard.backgroundColor = UIColor(white: 0.1, alpha: 0.94)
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

        let heading = UILabel()
        heading.text = titleText
        heading.font = .systemFont(ofSize: 16, weight: .bold)
        heading.textColor = .white
        heading.textAlignment = .center
        heading.numberOfLines = 2

        errorMessageLabel.text = "Stream konnte nicht geöffnet werden."
        errorMessageLabel.font = .systemFont(ofSize: 13)
        errorMessageLabel.textColor = UIColor.white.withAlphaComponent(0.75)
        errorMessageLabel.textAlignment = .center
        errorMessageLabel.numberOfLines = 3

        let retryBtn = makePillButton(title: "Erneut versuchen", bg: .white, fg: .black, action: #selector(retryTapped))
        let avBtn = makePillButton(title: "Apple AVPlayer testen", bg: UIColor.systemBlue.withAlphaComponent(0.35), fg: .white, action: #selector(openAVPlayerFallback))
        let backBtn = makePillButton(title: "Zurück", bg: UIColor.white.withAlphaComponent(0.15), fg: .white, action: #selector(closeTapped))

        let stack = UIStackView(arrangedSubviews: [icon, heading, errorMessageLabel, retryBtn, avBtn, backBtn])
        stack.axis = .vertical
        stack.spacing = 10
        stack.alignment = .fill
        stack.translatesAutoresizingMaskIntoConstraints = false
        errorCard.addSubview(stack)

        NSLayoutConstraint.activate([
            icon.heightAnchor.constraint(equalToConstant: 32),
            errorCard.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            errorCard.centerYAnchor.constraint(equalTo: view.centerYAnchor),
            errorCard.widthAnchor.constraint(equalToConstant: 300),
            stack.topAnchor.constraint(equalTo: errorCard.topAnchor, constant: 20),
            stack.bottomAnchor.constraint(equalTo: errorCard.bottomAnchor, constant: -20),
            stack.leadingAnchor.constraint(equalTo: errorCard.leadingAnchor, constant: 18),
            stack.trailingAnchor.constraint(equalTo: errorCard.trailingAnchor, constant: -18)
        ])
    }

    private func makeGlassIconButton(systemName: String, action: Selector) -> UIButton {
        let btn = UIButton(type: .system)
        btn.setImage(UIImage(systemName: systemName), for: .normal)
        styleGlassButton(btn)
        btn.addTarget(self, action: action, for: .touchUpInside)
        return btn
    }

    private func styleGlassButton(_ btn: UIButton) {
        btn.tintColor = .white
        btn.backgroundColor = UIColor.white.withAlphaComponent(0.18)
        btn.layer.cornerRadius = 20
        btn.translatesAutoresizingMaskIntoConstraints = false
        NSLayoutConstraint.activate([
            btn.widthAnchor.constraint(equalToConstant: 40),
            btn.heightAnchor.constraint(equalToConstant: 40)
        ])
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

    // MARK: - Actions

    @objc private func toggleControls() {
        guard errorCard.isHidden else { return }
        controlsVisible.toggle()
        UIView.animate(withDuration: 0.22) {
            self.overlayView.alpha = self.controlsVisible ? 1.0 : 0.0
        }
        if controlsVisible {
            scheduleHideControls()
        } else {
            hideTimer?.invalidate()
        }
    }

    private func scheduleHideControls() {
        hideTimer?.invalidate()
        hideTimer = Timer.scheduledTimer(withTimeInterval: 4.5, repeats: false) { [weak self] _ in
            guard let self = self, self.mediaPlayer.isPlaying, !self.isScrubbing else { return }
            self.controlsVisible = false
            UIView.animate(withDuration: 0.25) {
                self.overlayView.alpha = 0.0
            }
        }
    }

    @objc private func playPauseTapped() {
        if mediaPlayer.isPlaying {
            mediaPlayer.pause()
        } else {
            mediaPlayer.play()
        }
        updatePlayPauseIcon()
        scheduleHideControls()
    }

    @objc private func rewindTapped() {
        mediaPlayer.jumpBackward(10)
        scheduleHideControls()
    }

    @objc private func forwardTapped() {
        mediaPlayer.jumpForward(10)
        scheduleHideControls()
    }

    @objc private func sliderTouchDown() {
        isScrubbing = true
        hideTimer?.invalidate()
    }

    @objc private func sliderTouchUp() {
        isScrubbing = false
        if mediaPlayer.isSeekable {
            mediaPlayer.position = slider.value
            lastKnownPosition = slider.value
        }
        scheduleHideControls()
    }

    @objc private func zoomTapped() {
        isZoomed.toggle()
        mediaPlayer.scaleFactor = isZoomed ? 1.18 : 0.0
        let iconName = isZoomed ? "arrow.down.right.and.arrow.up.left" : "arrow.up.left.and.arrow.down.right"
        zoomButton.setImage(UIImage(systemName: iconName), for: .normal)
        scheduleHideControls()
    }

    @objc private func audioTracksTapped() {
        hideTimer?.invalidate()
        let names = mediaPlayer.audioTrackNames
        let indexes = mediaPlayer.audioTrackIndexes
        let current = mediaPlayer.currentAudioTrackIndex

        let sheet = UIAlertController(title: "Tonspur wählen", message: nil, preferredStyle: .actionSheet)
        for i in 0..<min(names.count, indexes.count) {
            let name = String(describing: names[i])
            let idx = (indexes[i] as? NSNumber)?.int32Value ?? Int32(i)
            let prefix = idx == current ? "✓ " : ""
            sheet.addAction(UIAlertAction(title: "\(prefix)\(name)", style: .default) { [weak self] _ in
                self?.mediaPlayer.currentAudioTrackIndex = idx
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
        hideTimer?.invalidate()
        let names = mediaPlayer.videoSubTitlesNames
        let indexes = mediaPlayer.videoSubTitlesIndexes
        let current = mediaPlayer.currentVideoSubTitleIndex

        let sheet = UIAlertController(title: "Untertitel wählen", message: nil, preferredStyle: .actionSheet)
        for i in 0..<min(names.count, indexes.count) {
            let name = String(describing: names[i])
            let idx = (indexes[i] as? NSNumber)?.int32Value ?? Int32(i)
            let prefix = idx == current ? "✓ " : ""
            sheet.addAction(UIAlertAction(title: "\(prefix)\(name)", style: .default) { [weak self] _ in
                self?.mediaPlayer.currentVideoSubTitleIndex = idx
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
        startPlayback()
    }

    @objc private func openAVPlayerFallback() {
        mediaPlayer.stop()
        let headers = ["User-Agent": "VLC/3.0.20 LibVLC/3.0.20"]
        let asset = AVURLAsset(url: streamURL, options: ["AVURLAssetHTTPHeaderFieldsKey": headers])
        let player = AVPlayer(playerItem: AVPlayerItem(asset: asset))
        let vc = AVPlayerViewController()
        vc.player = player
        vc.allowsPictureInPicturePlayback = true
        present(vc, animated: true) {
            player.play()
        }
    }

    @objc private func closeTapped() {
        let finalPos = lastKnownPosition
        hideTimer?.invalidate()
        mediaPlayer.delegate = nil
        mediaPlayer.stop()
        mediaPlayer.drawable = nil
        dismiss(animated: true) { [onDismissProgress] in
            onDismissProgress?(finalPos)
        }
    }

    private func updatePlayPauseIcon() {
        let iconName = mediaPlayer.isPlaying ? "pause.fill" : "play.fill"
        playPauseButton.setImage(
            UIImage(systemName: iconName, withConfiguration: UIImage.SymbolConfiguration(pointSize: 30, weight: .bold)),
            for: .normal
        )
    }

    // MARK: - VLCMediaPlayerDelegate

    func mediaPlayerStateChanged(_ aNotification: Notification) {
        DispatchQueue.main.async { [weak self] in
            guard let self = self else { return }
            switch self.mediaPlayer.state {
            case .opening, .buffering:
                self.spinner.startAnimating()
            case .playing:
                self.spinner.stopAnimating()
                self.errorCard.isHidden = true
                self.updatePlayPauseIcon()
                if !self.didApplyInitialSeek && !self.isLive && self.startPosition > 0.02 && self.startPosition < 0.94 && self.mediaPlayer.isSeekable {
                    self.didApplyInitialSeek = true
                    self.mediaPlayer.position = self.startPosition
                }
                self.scheduleHideControls()
            case .paused:
                self.spinner.stopAnimating()
                self.updatePlayPauseIcon()
            case .ended:
                self.spinner.stopAnimating()
                if !self.isLive {
                    self.lastKnownPosition = 1.0
                    self.closeTapped()
                }
            case .error:
                self.spinner.stopAnimating()
                self.errorMessageLabel.text = "Stream konnte von VLCKit nicht geöffnet werden. Server oder Verbindung prüfen."
                self.errorCard.isHidden = false
                self.overlayView.alpha = 1.0
                self.controlsVisible = true
            case .stopped, .esAdded:
                break
            @unknown default:
                break
            }
        }
    }

    func mediaPlayerTimeChanged(_ aNotification: Notification) {
        DispatchQueue.main.async { [weak self] in
            guard let self = self else { return }
            self.spinner.stopAnimating()
            if !self.isLive && !self.isScrubbing {
                let pos = self.mediaPlayer.position
                if pos.isFinite && pos >= 0 && pos <= 1 {
                    self.slider.value = pos
                    self.lastKnownPosition = pos
                }
                self.timeLabel.text = self.mediaPlayer.time.stringValue
                if let rem = self.mediaPlayer.remainingTime?.stringValue, !rem.isEmpty {
                    self.remainingLabel.text = rem
                } else if let len = self.mediaPlayer.media?.length.stringValue, !len.isEmpty {
                    self.remainingLabel.text = len
                }
            }
        }
    }
}
