import UIKit

/// Shared full-height frosted-glass Playlist Overlay (Group Dropdown, channel logos, name filter, ":" prefix stripping).
/// Animates flying in from bottom to top, and out from top to bottom.
final class GlassPlaylistOverlayView: UIView, UITableViewDataSource, UITableViewDelegate, UITableViewDataSourcePrefetching, UITextFieldDelegate, UIGestureRecognizerDelegate {
    var onSelectIndex: ((Int) -> Void)?
    var onToggleFavorite: ((Int) -> Void)?
    var onClose: (() -> Void)?

    private static let cellReuseId = "SharedGlassChannelCell"
    private static let logoCache: NSCache<NSString, UIImage> = {
        let c = NSCache<NSString, UIImage>()
        c.countLimit = 600
        return c
    }()
    private static let logoSession: URLSession = {
        let cfg = URLSessionConfiguration.default
        cfg.timeoutIntervalForRequest = 6
        cfg.timeoutIntervalForResource = 10
        cfg.httpMaximumConnectionsPerHost = 8
        cfg.urlCache = URLCache(memoryCapacity: 32 * 1024 * 1024, diskCapacity: 128 * 1024 * 1024, diskPath: "tivi_logo_cache")
        cfg.requestCachePolicy = .returnCacheDataElseLoad
        return URLSession(configuration: cfg)
    }()

    private var queue: [NativeQueueItem] = []
    private var cleanTitles: [String] = []
    private var lowerCleanTitles: [String] = []
    private var lowerSubtitles: [String] = []
    private var displaySubtitles: [String] = []
    private var currentIndex: Int = 0
    private var availableGroups: [String] = ["Alle"]
    private var selectedGroup: String = "Alle"
    private var searchQuery: String = ""
    private var filteredIndices: [Int] = []

    private let backdropTapView = UIView()
    private let glassPanel = UIVisualEffectView(effect: UIBlurEffect(style: .systemUltraThinMaterialDark))
    private let headerLabel = UILabel()
    private let groupDropdownButton = UIButton(type: .system)
    private let searchField = UITextField()
    private let tableView = UITableView(frame: .zero, style: .plain)

    /// Strips leading channel numbers (e.g. "#12 ") and everything before and including "|" or ":".
    static func cleanTitle(_ raw: String) -> String {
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

    override init(frame: CGRect) {
        super.init(frame: frame)
        setupUI()
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    private func setupUI() {
        backgroundColor = UIColor.black.withAlphaComponent(0.38)
        alpha = 0
        isHidden = true

        backdropTapView.backgroundColor = .clear
        backdropTapView.translatesAutoresizingMaskIntoConstraints = false
        backdropTapView.addGestureRecognizer(UITapGestureRecognizer(target: self, action: #selector(closeTapped)))
        addSubview(backdropTapView)

        glassPanel.layer.cornerRadius = 26
        glassPanel.layer.borderWidth = 1
        glassPanel.layer.borderColor = UIColor.white.withAlphaComponent(0.18).cgColor
        glassPanel.clipsToBounds = true
        glassPanel.translatesAutoresizingMaskIntoConstraints = false
        addSubview(glassPanel)

        let content = glassPanel.contentView
        content.backgroundColor = UIColor(white: 0.08, alpha: 0.68)

        let grabber = UIView()
        grabber.backgroundColor = UIColor.white.withAlphaComponent(0.32)
        grabber.layer.cornerRadius = 2.5
        grabber.translatesAutoresizingMaskIntoConstraints = false
        content.addSubview(grabber)

        headerLabel.text = "Senderliste"
        headerLabel.font = .systemFont(ofSize: 18, weight: .bold)
        headerLabel.textColor = .white

        let closeBtn = UIButton(type: .system)
        closeBtn.setImage(UIImage(systemName: "xmark", withConfiguration: UIImage.SymbolConfiguration(pointSize: 14, weight: .bold)), for: .normal)
        closeBtn.tintColor = .white
        closeBtn.backgroundColor = UIColor.white.withAlphaComponent(0.14)
        closeBtn.layer.cornerRadius = 16
        closeBtn.translatesAutoresizingMaskIntoConstraints = false
        closeBtn.addTarget(self, action: #selector(closeTapped), for: .touchUpInside)
        NSLayoutConstraint.activate([
            closeBtn.widthAnchor.constraint(equalToConstant: 32),
            closeBtn.heightAnchor.constraint(equalToConstant: 32)
        ])

        let headerRow = UIStackView(arrangedSubviews: [headerLabel, closeBtn])
        headerRow.axis = .horizontal
        headerRow.alignment = .center
        headerRow.translatesAutoresizingMaskIntoConstraints = false
        content.addSubview(headerRow)

        // Group Dropdown Button (UIMenu)
        groupDropdownButton.backgroundColor = UIColor.white.withAlphaComponent(0.14)
        groupDropdownButton.tintColor = .white
        groupDropdownButton.setTitleColor(.white, for: .normal)
        groupDropdownButton.titleLabel?.font = .systemFont(ofSize: 14, weight: .semibold)
        groupDropdownButton.contentHorizontalAlignment = .leading
        groupDropdownButton.layer.cornerRadius = 14
        groupDropdownButton.layer.borderWidth = 0.75
        groupDropdownButton.layer.borderColor = UIColor.white.withAlphaComponent(0.18).cgColor
        groupDropdownButton.contentEdgeInsets = UIEdgeInsets(top: 0, left: 14, bottom: 0, right: 14)
        groupDropdownButton.showsMenuAsPrimaryAction = true
        groupDropdownButton.translatesAutoresizingMaskIntoConstraints = false
        content.addSubview(groupDropdownButton)

        let chevron = UIImageView(image: UIImage(systemName: "chevron.up.chevron.down", withConfiguration: UIImage.SymbolConfiguration(pointSize: 12, weight: .semibold)))
        chevron.tintColor = UIColor.white.withAlphaComponent(0.75)
        chevron.translatesAutoresizingMaskIntoConstraints = false
        groupDropdownButton.addSubview(chevron)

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

        tableView.backgroundColor = .clear
        tableView.separatorColor = UIColor.white.withAlphaComponent(0.08)
        tableView.separatorInset = UIEdgeInsets(top: 0, left: 66, bottom: 0, right: 14)
        tableView.dataSource = self
        tableView.delegate = self
        tableView.prefetchDataSource = self
        tableView.rowHeight = 58
        tableView.estimatedRowHeight = 0
        tableView.indicatorStyle = .white
        tableView.keyboardDismissMode = .onDrag
        tableView.register(SharedGlassChannelCell.self, forCellReuseIdentifier: Self.cellReuseId)
        tableView.translatesAutoresizingMaskIntoConstraints = false
        content.addSubview(tableView)

        let safe = safeAreaLayoutGuide
        NSLayoutConstraint.activate([
            backdropTapView.topAnchor.constraint(equalTo: topAnchor),
            backdropTapView.leadingAnchor.constraint(equalTo: leadingAnchor),
            backdropTapView.trailingAnchor.constraint(equalTo: trailingAnchor),
            backdropTapView.bottomAnchor.constraint(equalTo: bottomAnchor),

            // Full-screen height glass panel
            glassPanel.topAnchor.constraint(equalTo: safe.topAnchor, constant: 8),
            glassPanel.leadingAnchor.constraint(equalTo: safe.leadingAnchor, constant: 10),
            glassPanel.trailingAnchor.constraint(equalTo: safe.trailingAnchor, constant: -10),
            glassPanel.bottomAnchor.constraint(equalTo: safe.bottomAnchor, constant: -8),

            grabber.topAnchor.constraint(equalTo: content.topAnchor, constant: 8),
            grabber.centerXAnchor.constraint(equalTo: content.centerXAnchor),
            grabber.widthAnchor.constraint(equalToConstant: 40),
            grabber.heightAnchor.constraint(equalToConstant: 5),

            headerRow.topAnchor.constraint(equalTo: grabber.bottomAnchor, constant: 10),
            headerRow.leadingAnchor.constraint(equalTo: content.leadingAnchor, constant: 16),
            headerRow.trailingAnchor.constraint(equalTo: content.trailingAnchor, constant: -14),

            groupDropdownButton.topAnchor.constraint(equalTo: headerRow.bottomAnchor, constant: 12),
            groupDropdownButton.leadingAnchor.constraint(equalTo: content.leadingAnchor, constant: 14),
            groupDropdownButton.trailingAnchor.constraint(equalTo: content.trailingAnchor, constant: -14),
            groupDropdownButton.heightAnchor.constraint(equalToConstant: 40),

            chevron.trailingAnchor.constraint(equalTo: groupDropdownButton.trailingAnchor, constant: -14),
            chevron.centerYAnchor.constraint(equalTo: groupDropdownButton.centerYAnchor),

            searchField.topAnchor.constraint(equalTo: groupDropdownButton.bottomAnchor, constant: 10),
            searchField.leadingAnchor.constraint(equalTo: content.leadingAnchor, constant: 14),
            searchField.trailingAnchor.constraint(equalTo: content.trailingAnchor, constant: -14),
            searchField.heightAnchor.constraint(equalToConstant: 38),

            tableView.topAnchor.constraint(equalTo: searchField.bottomAnchor, constant: 10),
            tableView.leadingAnchor.constraint(equalTo: content.leadingAnchor),
            tableView.trailingAnchor.constraint(equalTo: content.trailingAnchor),
            tableView.bottomAnchor.constraint(equalTo: content.bottomAnchor)
        ])
    }

    func show(queue: [NativeQueueItem], currentIndex: Int, title: String) {
        self.queue = queue
        self.currentIndex = currentIndex
        headerLabel.text = title

        cleanTitles = queue.map { Self.cleanTitle($0.title) }
        lowerCleanTitles = cleanTitles.map { $0.lowercased() }
        lowerSubtitles = queue.map { $0.subtitle.lowercased() }
        displaySubtitles = queue.map { [$0.subtitle, $0.group].filter { !$0.isEmpty }.joined(separator: " · ") }

        var seen = Set<String>()
        var groups = ["Alle", "Favoriten"]
        for item in queue where !item.group.isEmpty {
            if seen.insert(item.group).inserted {
                groups.append(item.group)
            }
        }
        availableGroups = groups

        // Always focus the active channel's group and clear any stale search query
        searchQuery = ""
        searchField.text = ""
        if currentIndex >= 0 && currentIndex < queue.count {
            let activeGroup = queue[currentIndex].group
            selectedGroup = (!activeGroup.isEmpty && availableGroups.contains(activeGroup)) ? activeGroup : "Alle"
        } else {
            selectedGroup = "Alle"
        }

        rebuildGroupMenu()
        applyFilter()

        isHidden = false
        layoutIfNeeded()
        tableView.layoutIfNeeded()
        focusActiveChannel()

        let travel = max(bounds.height, UIScreen.main.bounds.height)
        alpha = 0
        glassPanel.transform = CGAffineTransform(translationX: 0, y: travel)
        UIView.animate(withDuration: 0.34, delay: 0, usingSpringWithDamping: 0.88, initialSpringVelocity: 0.4, options: .curveEaseOut) {
            self.alpha = 1
            self.glassPanel.transform = .identity
        } completion: { _ in
            self.focusActiveChannel()
        }
    }

    private func focusActiveChannel() {
        guard let row = filteredIndices.firstIndex(of: currentIndex), row < tableView.numberOfRows(inSection: 0) else { return }
        let ip = IndexPath(row: row, section: 0)
        tableView.selectRow(at: ip, animated: false, scrollPosition: .middle)
    }

    func hide() {
        guard !isHidden else { return }
        searchField.resignFirstResponder()
        let travel = max(bounds.height, UIScreen.main.bounds.height)
        UIView.animate(withDuration: 0.28, delay: 0, options: .curveEaseIn, animations: {
            self.alpha = 0
            self.glassPanel.transform = CGAffineTransform(translationX: 0, y: travel)
        }) { _ in
            self.isHidden = true
            self.glassPanel.transform = .identity
        }
    }

    @objc private func closeTapped() {
        hide()
        onClose?()
    }

    private func rebuildGroupMenu() {
        groupDropdownButton.isHidden = availableGroups.count <= 1
        groupDropdownButton.setTitle("Gruppe: \(selectedGroup)", for: .normal)
        let actions = availableGroups.map { grp in
            UIAction(title: grp, state: grp == selectedGroup ? .on : .off) { [weak self] _ in
                guard let self = self else { return }
                self.selectedGroup = grp
                self.rebuildGroupMenu()
                self.applyFilter()
                if let row = self.filteredIndices.firstIndex(of: self.currentIndex) {
                    let ip = IndexPath(row: row, section: 0)
                    self.tableView.selectRow(at: ip, animated: false, scrollPosition: .middle)
                } else if !self.filteredIndices.isEmpty {
                    self.tableView.scrollToRow(at: IndexPath(row: 0, section: 0), at: .top, animated: false)
                }
            }
        }
        groupDropdownButton.menu = UIMenu(title: "Gruppe wählen", children: actions)
    }

    @objc private func searchChanged() {
        searchQuery = (searchField.text ?? "").trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        applyFilter()
    }

    func textFieldShouldReturn(_ textField: UITextField) -> Bool {
        textField.resignFirstResponder()
        return true
    }

    func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith otherGestureRecognizer: UIGestureRecognizer) -> Bool {
        if otherGestureRecognizer.view === tableView {
            return tableView.contentOffset.y <= 1
        }
        return true
    }

    private func applyFilter() {
        var result: [Int] = []
        result.reserveCapacity(queue.count)
        for idx in queue.indices {
            let item = queue[idx]
            if selectedGroup == "Favoriten" {
                if !item.isFavorite { continue }
            } else if selectedGroup != "Alle" && item.group != selectedGroup {
                continue
            }
            if !searchQuery.isEmpty {
                if !lowerCleanTitles[idx].contains(searchQuery) && !lowerSubtitles[idx].contains(searchQuery) {
                    continue
                }
            }
            result.append(idx)
        }
        filteredIndices = result
        tableView.reloadData()
    }

    func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int {
        filteredIndices.count
    }

    func tableView(_ tableView: UITableView, cellForRowAt indexPath: IndexPath) -> UITableViewCell {
        let cell = tableView.dequeueReusableCell(withIdentifier: Self.cellReuseId, for: indexPath) as! SharedGlassChannelCell
        let qIdx = filteredIndices[indexPath.row]
        let item = queue[qIdx]
        cell.configure(
            title: cleanTitles[qIdx],
            subtitle: displaySubtitles[qIdx],
            logoUrl: item.logo,
            isLive: item.isLive,
            isCurrent: qIdx == currentIndex,
            isFavorite: item.isFavorite,
            showFavorite: !item.itemId.isEmpty && item.isLive,
            cache: Self.logoCache,
            session: Self.logoSession,
            onFavoriteTap: { [weak self] in
                guard let self = self, qIdx < self.queue.count else { return }
                self.queue[qIdx].isFavorite.toggle()
                self.onToggleFavorite?(qIdx)
                if self.selectedGroup == "Favoriten" {
                    self.applyFilter()
                } else if let currentRow = self.filteredIndices.firstIndex(of: qIdx) {
                    self.tableView.reloadRows(at: [IndexPath(row: currentRow, section: 0)], with: .none)
                }
            }
        )
        return cell
    }

    func tableView(_ tableView: UITableView, prefetchRowsAt indexPaths: [IndexPath]) {
        for ip in indexPaths {
            guard ip.row < filteredIndices.count else { continue }
            let logoUrl = queue[filteredIndices[ip.row]].logo
            guard !logoUrl.isEmpty,
                  Self.logoCache.object(forKey: logoUrl as NSString) == nil,
                  let url = URL(string: logoUrl) else { continue }
            Self.logoSession.dataTask(with: url) { data, _, _ in
                guard let data = data, let rawImg = UIImage(data: data) else { return }
                let thumb = rawImg.preparingThumbnail(of: CGSize(width: 80, height: 80)) ?? rawImg
                Self.logoCache.setObject(thumb, forKey: logoUrl as NSString)
            }.resume()
        }
    }

    func tableView(_ tableView: UITableView, didSelectRowAt indexPath: IndexPath) {
        let qIdx = filteredIndices[indexPath.row]
        hide()
        onSelectIndex?(qIdx)
    }
}

private final class SharedGlassChannelCell: UITableViewCell {
    private static let starImage = UIImage(
        systemName: "star",
        withConfiguration: UIImage.SymbolConfiguration(pointSize: 14, weight: .semibold)
    )
    private static let starFillImage = UIImage(
        systemName: "star.fill",
        withConfiguration: UIImage.SymbolConfiguration(pointSize: 14, weight: .semibold)
    )
    private let logoBox = UIView()
    private let logoImageView = UIImageView()
    private let monogramLabel = UILabel()
    private let titleLbl = UILabel()
    private let subtitleLbl = UILabel()
    private let livePill = UILabel()
    private let favButton = UIButton(type: .system)
    private var onFavoriteTap: (() -> Void)?
    private var currentLogoKey: String = ""
    private var imageTask: URLSessionDataTask?

    override init(style: UITableViewCell.CellStyle, reuseIdentifier: String?) {
        super.init(style: style, reuseIdentifier: reuseIdentifier)
        selectionStyle = .none
        backgroundColor = .clear

        logoBox.backgroundColor = UIColor.white.withAlphaComponent(0.10)
        logoBox.layer.cornerRadius = 10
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
        livePill.layer.masksToBounds = true
        livePill.translatesAutoresizingMaskIntoConstraints = false
        livePill.setContentHuggingPriority(.required, for: .horizontal)
        contentView.addSubview(livePill)

        favButton.translatesAutoresizingMaskIntoConstraints = false
        favButton.addTarget(self, action: #selector(favTapped), for: .touchUpInside)
        contentView.addSubview(favButton)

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

            favButton.trailingAnchor.constraint(equalTo: contentView.trailingAnchor, constant: -10),
            favButton.centerYAnchor.constraint(equalTo: contentView.centerYAnchor),
            favButton.widthAnchor.constraint(equalToConstant: 34),
            favButton.heightAnchor.constraint(equalToConstant: 34),

            livePill.trailingAnchor.constraint(equalTo: favButton.leadingAnchor, constant: -6),
            livePill.centerYAnchor.constraint(equalTo: contentView.centerYAnchor),
            livePill.heightAnchor.constraint(equalToConstant: 18)
        ])
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    @objc private func favTapped() {
        onFavoriteTap?()
    }

    override func prepareForReuse() {
        super.prepareForReuse()
        imageTask?.cancel()
        imageTask = nil
        onFavoriteTap = nil
        currentLogoKey = ""
        logoImageView.image = nil
        monogramLabel.isHidden = false
    }

    func configure(
        title: String,
        subtitle: String,
        logoUrl: String,
        isLive: Bool,
        isCurrent: Bool,
        isFavorite: Bool,
        showFavorite: Bool,
        cache: NSCache<NSString, UIImage>,
        session: URLSession,
        onFavoriteTap: @escaping () -> Void
    ) {
        backgroundColor = isCurrent ? UIColor.white.withAlphaComponent(0.16) : .clear
        titleLbl.text = title
        titleLbl.font = .systemFont(ofSize: 14, weight: isCurrent ? .bold : .medium)
        subtitleLbl.text = subtitle
        subtitleLbl.isHidden = subtitle.isEmpty
        livePill.isHidden = !isCurrent
        livePill.text = isLive ? " ● LIVE " : " ▶ "
        favButton.isHidden = !showFavorite
        favButton.setImage(isFavorite ? Self.starFillImage : Self.starImage, for: .normal)
        favButton.tintColor = isFavorite ? .systemYellow : UIColor.white.withAlphaComponent(0.45)
        self.onFavoriteTap = onFavoriteTap

        imageTask?.cancel()
        imageTask = nil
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
        let task = session.dataTask(with: url) { [weak self] data, _, _ in
            guard let data = data, let rawImg = UIImage(data: data) else { return }
            let thumb = rawImg.preparingThumbnail(of: CGSize(width: 80, height: 80)) ?? rawImg
            cache.setObject(thumb, forKey: logoUrl as NSString)
            DispatchQueue.main.async {
                guard let self = self, self.currentLogoKey == logoUrl else { return }
                self.logoImageView.image = thumb
                self.monogramLabel.isHidden = true
            }
        }
        imageTask = task
        task.resume()
    }
}
