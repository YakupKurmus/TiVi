import UIKit

/// Shared bottom-aligned frosted-glass Playlist Overlay (all groups, channel logos, name filter, ":" prefix stripping).
/// Used by both KSPlayer (`NativePlayerViewController`) and Apple iOS System-Player (`AppleSystemPlayerViewController`).
final class GlassPlaylistOverlayView: UIView, UITableViewDataSource, UITableViewDelegate, UITextFieldDelegate {
    var onSelectIndex: ((Int) -> Void)?
    var onClose: (() -> Void)?

    private var queue: [NativeQueueItem] = []
    private var currentIndex: Int = 0
    private var availableGroups: [String] = ["Alle"]
    private var selectedGroup: String = "Alle"
    private var searchQuery: String = ""
    private var filteredIndices: [Int] = []

    private let backdropTapView = UIView()
    private let glassPanel = UIVisualEffectView(effect: UIBlurEffect(style: .systemUltraThinMaterialDark))
    private let headerLabel = UILabel()
    private let searchField = UITextField()
    private let groupScrollView = UIScrollView()
    private let groupStackView = UIStackView()
    private let tableView = UITableView(frame: .zero, style: .plain)

    private static let logoCache = NSCache<NSString, UIImage>()

    /// Strips leading channel numbers (e.g. "#12 ") and everything before and including ":".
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
        if let colonIdx = s.firstIndex(of: ":") {
            let after = String(s[s.index(after: colonIdx)...]).trimmingCharacters(in: .whitespaces)
            if !after.isEmpty {
                s = after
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

        glassPanel.layer.cornerRadius = 24
        glassPanel.layer.borderWidth = 1
        glassPanel.layer.borderColor = UIColor.white.withAlphaComponent(0.18).cgColor
        glassPanel.clipsToBounds = true
        glassPanel.translatesAutoresizingMaskIntoConstraints = false
        addSubview(glassPanel)

        let content = glassPanel.contentView

        headerLabel.text = "Senderliste"
        headerLabel.font = .systemFont(ofSize: 17, weight: .bold)
        headerLabel.textColor = .white

        let closeBtn = UIButton(type: .system)
        closeBtn.setImage(UIImage(systemName: "xmark", withConfiguration: UIImage.SymbolConfiguration(pointSize: 14, weight: .bold)), for: .normal)
        closeBtn.tintColor = .white
        closeBtn.backgroundColor = UIColor.white.withAlphaComponent(0.14)
        closeBtn.layer.cornerRadius = 15
        closeBtn.translatesAutoresizingMaskIntoConstraints = false
        closeBtn.addTarget(self, action: #selector(closeTapped), for: .touchUpInside)
        NSLayoutConstraint.activate([
            closeBtn.widthAnchor.constraint(equalToConstant: 30),
            closeBtn.heightAnchor.constraint(equalToConstant: 30)
        ])

        let headerRow = UIStackView(arrangedSubviews: [headerLabel, closeBtn])
        headerRow.axis = .horizontal
        headerRow.alignment = .center
        headerRow.translatesAutoresizingMaskIntoConstraints = false
        content.addSubview(headerRow)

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

        groupScrollView.showsHorizontalScrollIndicator = false
        groupScrollView.translatesAutoresizingMaskIntoConstraints = false
        groupStackView.axis = .horizontal
        groupStackView.spacing = 8
        groupStackView.translatesAutoresizingMaskIntoConstraints = false
        groupScrollView.addSubview(groupStackView)
        content.addSubview(groupScrollView)

        tableView.backgroundColor = .clear
        tableView.separatorColor = UIColor.white.withAlphaComponent(0.08)
        tableView.separatorInset = UIEdgeInsets(top: 0, left: 66, bottom: 0, right: 14)
        tableView.dataSource = self
        tableView.delegate = self
        tableView.rowHeight = 58
        tableView.keyboardDismissMode = .onDrag
        tableView.translatesAutoresizingMaskIntoConstraints = false
        content.addSubview(tableView)

        let safe = safeAreaLayoutGuide
        let heightPref = glassPanel.heightAnchor.constraint(equalTo: heightAnchor, multiplier: 0.56)
        heightPref.priority = .defaultHigh

        NSLayoutConstraint.activate([
            backdropTapView.topAnchor.constraint(equalTo: topAnchor),
            backdropTapView.leadingAnchor.constraint(equalTo: leadingAnchor),
            backdropTapView.trailingAnchor.constraint(equalTo: trailingAnchor),
            backdropTapView.bottomAnchor.constraint(equalTo: bottomAnchor),

            glassPanel.leadingAnchor.constraint(equalTo: safe.leadingAnchor, constant: 12),
            glassPanel.trailingAnchor.constraint(equalTo: safe.trailingAnchor, constant: -12),
            glassPanel.bottomAnchor.constraint(equalTo: safe.bottomAnchor, constant: -10),
            heightPref,
            glassPanel.heightAnchor.constraint(lessThanOrEqualToConstant: 480),
            glassPanel.heightAnchor.constraint(greaterThanOrEqualToConstant: 260),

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

            tableView.topAnchor.constraint(equalTo: groupScrollView.bottomAnchor, constant: 8),
            tableView.leadingAnchor.constraint(equalTo: content.leadingAnchor),
            tableView.trailingAnchor.constraint(equalTo: content.trailingAnchor),
            tableView.bottomAnchor.constraint(equalTo: content.bottomAnchor)
        ])
    }

    func show(queue: [NativeQueueItem], currentIndex: Int, title: String) {
        self.queue = queue
        self.currentIndex = currentIndex
        headerLabel.text = title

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

        isHidden = false
        glassPanel.transform = CGAffineTransform(translationX: 0, y: 40)
        UIView.animate(withDuration: 0.22, delay: 0, options: .curveEaseOut) {
            self.alpha = 1
            self.glassPanel.transform = .identity
        }

        if let row = filteredIndices.firstIndex(of: currentIndex) {
            tableView.scrollToRow(at: IndexPath(row: row, section: 0), at: .middle, animated: false)
        }
    }

    func hide() {
        guard !isHidden else { return }
        searchField.resignFirstResponder()
        UIView.animate(withDuration: 0.18, animations: {
            self.alpha = 0
            self.glassPanel.transform = CGAffineTransform(translationX: 0, y: 32)
        }) { _ in
            self.isHidden = true
            self.glassPanel.transform = .identity
        }
    }

    @objc private func closeTapped() {
        hide()
        onClose?()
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
                let clean = Self.cleanTitle(item.title).lowercased()
                let sub = item.subtitle.lowercased()
                if !clean.contains(searchQuery) && !sub.contains(searchQuery) {
                    return nil
                }
            }
            return idx
        }
        tableView.reloadData()
    }

    func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int {
        filteredIndices.count
    }

    func tableView(_ tableView: UITableView, cellForRowAt indexPath: IndexPath) -> UITableViewCell {
        let reuseId = "SharedGlassChannelCell"
        let cell = (tableView.dequeueReusableCell(withIdentifier: reuseId) as? SharedGlassChannelCell)
            ?? SharedGlassChannelCell(style: .default, reuseIdentifier: reuseId)
        let qIdx = filteredIndices[indexPath.row]
        let item = queue[qIdx]
        let cleanTitle = Self.cleanTitle(item.title)
        let sub = [item.subtitle, item.group].filter { !$0.isEmpty }.joined(separator: " · ")
        cell.configure(title: cleanTitle, subtitle: sub, logoUrl: item.logo, isLive: item.isLive, isCurrent: qIdx == currentIndex, cache: Self.logoCache)
        return cell
    }

    func tableView(_ tableView: UITableView, didSelectRowAt indexPath: IndexPath) {
        let qIdx = filteredIndices[indexPath.row]
        hide()
        onSelectIndex?(qIdx)
    }
}

private final class SharedGlassChannelCell: UITableViewCell {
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
