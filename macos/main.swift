import AppKit
import AVFoundation
import Carbon
import ServiceManagement

private let keyMap: [UInt16: UInt16] = [
    50:41,18:2,19:3,20:4,21:5,23:6,22:7,26:8,28:9,25:10,29:11,27:12,24:13,51:14,
    12:16,13:17,14:18,15:19,17:20,16:21,32:22,34:23,31:24,35:25,33:26,30:27,42:43,
    0:30,1:31,2:32,3:33,5:34,4:35,38:36,40:37,37:38,41:39,39:40,36:28,
    6:44,7:45,8:46,9:47,11:48,45:49,46:50,43:51,47:52,44:53,49:57
]

struct Station {
    let name: String
    let url: URL

    static func parse(_ text: String) -> [Station] {
        var name: String?
        var result: [Station] = []
        for raw in text.components(separatedBy: .newlines) {
            let line = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            if line.hasPrefix("#EXTINF:"), let comma = line.firstIndex(of: ",") {
                name = String(line[line.index(after: comma)...])
            } else if !line.isEmpty && !line.hasPrefix("#") {
                if let url = URL(string: line), ["http", "https"].contains(url.scheme?.lowercased() ?? ""), let host = url.host {
                    result.append(Station(name: name ?? host, url: url))
                }
                name = nil
            }
        }
        return result
    }
}

final class PetView: NSView {
    weak var owner: DesktopCat?
    private var dragStart = NSPoint.zero
    private var windowStart = NSPoint.zero
    private var dragged = false
    private var radioPress = false
    override var isFlipped: Bool { true }
    override func draw(_ dirtyRect: NSRect) { owner?.draw(in: bounds) }
    override func rightMouseDown(with event: NSEvent) {
        if let menu = owner?.makeMenu() { NSMenu.popUpContextMenu(menu, with: event, for: self) }
    }
    override func mouseUp(with event: NSEvent) {
        guard !dragged else { return }
        let point = convert(event.locationInWindow, from: nil)
        owner?.click(x: Float(point.x / bounds.width * 208), y: Float(point.y / bounds.height * 208))
    }
    override func mouseDown(with event: NSEvent) {
        let point = convert(event.locationInWindow, from: nil)
        let x = Float(point.x / bounds.width * 208)
        let y = Float(point.y / bounds.height * 208)
        radioPress = cat_radio_button(x, y) >= 0
        dragStart = NSEvent.mouseLocation
        windowStart = window?.frame.origin ?? .zero
        dragged = false
    }
    override func mouseDragged(with event: NSEvent) {
        guard !radioPress else { return }
        let current = NSEvent.mouseLocation
        let dx = current.x - dragStart.x, dy = current.y - dragStart.y
        guard dragged || abs(dx) + abs(dy) > 3 else { return }
        dragged = true
        window?.setFrameOrigin(NSPoint(x: windowStart.x + dx, y: windowStart.y + dy))
    }
}

final class DesktopCat: NSObject, NSApplicationDelegate {
    private let prefs = UserDefaults.standard
    private let dataDirectory = FileManager.default.homeDirectoryForCurrentUser
        .appendingPathComponent("Library/Application Support/DesktopCat")
    private var customDirectory: URL { dataDirectory.appendingPathComponent("custom") }
    private var editedPlaylist: URL { customDirectory.appendingPathComponent("stations.m3u") }
    private let born = ProcessInfo.processInfo.systemUptime
    private var typed: Float = -100, clicked: Float = -100, scrolled: Float = -100
    private var scan: UInt16 = 0, paw = false, phase = false
    private var panel: NSPanel!
    private var view: PetView!
    private var status: NSStatusItem!
    private var monitors: [Any] = []
    private var timer: Timer?
    private var effects: AVAudioPlayer?
    private var lastSound: URL?
    private var radio: AVPlayer?
    private var stations: [Station] = []
    private var checking = false

    private var coat: Int {
        let index = prefs.integer(forKey: "coat")
        return (0..<Int(cat_coat_count())).contains(index) ? index : 0
    }

    private var language: Int { min(2, max(0, prefs.integer(forKey: "language"))) }
    private var isPrivate: Bool { prefs.bool(forKey: "privacy") || IsSecureEventInputEnabled() }
    private var now: Float { Float(ProcessInfo.processInfo.systemUptime - born) }
    private var version: String { Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "0.0.0" }

    private func tr(_ ru: String, _ en: String, _ lt: String) -> String { [ru, en, lt][language] }

    func applicationDidFinishLaunching(_ notification: Notification) {
        prefs.register(defaults: ["meowClick": true, "soundVolume": 1.0, "radioVolume": 0.6,
                                  "size": 208, "opacity": 1.0, "language": 0])
        if let file = Bundle.main.url(forResource: "christmas", withExtension: "m3u", subdirectory: "assets/radio"),
           let text = try? String(contentsOf: file, encoding: .utf8) { stations = Station.parse(text) }
        let legacy = prefs.string(forKey: "stations") ?? ""
        if let edited = try? String(contentsOf: editedPlaylist, encoding: .utf8) {
            stations = Station.parse(edited)
        } else {
            stations += Station.parse(legacy)
            if !legacy.isEmpty {
                try? FileManager.default.createDirectory(at: dataDirectory, withIntermediateDirectories: true)
                try? legacy.write(to: dataDirectory.appendingPathComponent("stations.m3u"), atomically: true, encoding: .utf8)
            }
        }
        let side = CGFloat(prefs.integer(forKey: "size"))
        let origin = NSScreen.main?.visibleFrame.origin ?? .zero
        panel = NSPanel(contentRect: NSRect(x: origin.x+36, y: origin.y+46, width: side, height: side),
                        styleMask: [.borderless, .nonactivatingPanel], backing: .buffered, defer: false)
        panel.isOpaque = false
        panel.backgroundColor = .clear
        panel.hasShadow = false
        // The menu-bar app normally stays inactive while Finder or another app has focus.
        panel.hidesOnDeactivate = false
        panel.isMovable = true
        panel.alphaValue = CGFloat(prefs.double(forKey: "opacity"))
        view = PetView(frame: NSRect(x: 0, y: 0, width: side, height: side))
        view.owner = self
        panel.contentView = view
        panel.setFrameAutosaveName("DesktopCatWindow")
        applyWindowMode()
        status = NSStatusBar.system.statusItem(withLength: NSStatusItem.variableLength)
        status.button?.title = "🐾"
        status.button?.target = self
        status.button?.action = #selector(showMenu(_:))

        let mask: NSEvent.EventTypeMask = [.keyDown, .leftMouseDown, .rightMouseDown, .scrollWheel]
        if let monitor = NSEvent.addGlobalMonitorForEvents(matching: mask, handler: { [weak self] in self?.input($0) }) {
            monitors.append(monitor)
        }
        if let monitor = NSEvent.addLocalMonitorForEvents(matching: .keyDown, handler: { [weak self] event in
            self?.input(event)
            return event
        }) { monitors.append(monitor) }
        let tick = Timer(timeInterval: 1.0/30, repeats: true) { [weak self] _ in
            if self?.panel.isVisible == true { self?.view.needsDisplay = true }
        }
        timer = tick
        RunLoop.main.add(tick, forMode: .common)
    }

    func applicationWillTerminate(_ notification: Notification) {
        timer?.invalidate()
        monitors.forEach(NSEvent.removeMonitor)
    }

    private func input(_ event: NSEvent) {
        switch event.type {
        case .keyDown:
            guard !isPrivate, !event.isARepeat, event.modifierFlags.intersection([.command, .control, .option]).isEmpty else { return }
            typed = now
            scan = keyMap[event.keyCode] ?? 0
            paw.toggle()
            phase.toggle()
            if scan != 0 && prefs.bool(forKey: "meowKey") { sound(interrupt: false) }
        case .scrollWheel: scrolled = now
        default:
            if coat == 17 { phase.toggle(); clicked = now }
        }
    }

    func draw(in bounds: NSRect) {
        let cursor = NSEvent.mouseLocation
        let box = panel.frame
        let scale = panel.backingScaleFactor
        let side = Int(min(1024, max(1, bounds.width * scale)))
        let hidden = isPrivate
        let flags: UInt16 = (hidden ? 1 : 0) | (radio != nil ? 2 : 0) | (paw ? 4 : 0) | (phase ? 8 : 0)
        let frame = Frame(time: now, typed: hidden ? -100 : typed, clicked: clicked, scrolled: scrolled,
                          cursor_x: Float((cursor.x-box.minX)/box.width*208),
                          cursor_y: Float((box.maxY-cursor.y)/box.height*208),
                          coat: UInt32(coat), scan: scan, flags: flags)
        var pixels = Data(count: side*side*4)
        guard pixels.withUnsafeMutableBytes({ cat_render(frame, UInt32(side),
              $0.bindMemory(to: UInt8.self).baseAddress, $0.count) }),
              let provider = CGDataProvider(data: pixels as CFData),
              let image = CGImage(width: side, height: side, bitsPerComponent: 8, bitsPerPixel: 32,
                                 bytesPerRow: side*4, space: CGColorSpaceCreateDeviceRGB(),
                                 bitmapInfo: [.byteOrder32Big, CGBitmapInfo(rawValue: CGImageAlphaInfo.premultipliedLast.rawValue)],
                                 provider: provider, decode: nil, shouldInterpolate: true, intent: .defaultIntent)
        else { return }
        NSImage(cgImage: image, size: bounds.size).draw(in: bounds, from: .zero, operation: .sourceOver, fraction: 1, respectFlipped: true, hints: nil)
    }

    func click(x: Float, y: Float) {
        switch cat_radio_button(x, y) {
        case 0: radio?.pause(); radio = nil
        case 1: if radio == nil { playStation(prefs.integer(forKey: "station")) }
        default:
            clicked = now
            phase.toggle()
            if coat == 19 { toggleRadio(nil) }
            else if prefs.bool(forKey: "meowClick") { sound(interrupt: true) }
        }
    }

    private func sound(interrupt: Bool) {
        if coat == 19 || (!interrupt && effects?.isPlaying == true) { return }
        let pack: [(String, String, Int)]
        switch coat {
        case 17: pack = [("holiday", "bells-", 4)]
        case 18: pack = [("griffin", "voice-", 11)]
        case 20: pack = [("wall-e", "robot-", 4)]
        case 21: pack = [("gizmo", "sound-", 7)]
        case 22: pack = [("eve", "tone-", 4)]
        case 23: pack = [("chip", "tone-", 4)]
        case 24: pack = [("dale", "tone-", 3)]
        case 25: pack = [("frog-cat", "croak-", 3), ("meow", "meow-", 3)]
        case 26: pack = [("pikachu", "sound-", 9)]
        default: pack = [("meow", "meow-", 4)]
        }
        let custom = (0..<16).map { customDirectory.appendingPathComponent("\(coat)-\($0).wav") }
            .filter { FileManager.default.fileExists(atPath: $0.path) }
        let clips = custom.isEmpty ? pack.flatMap { directory, prefix, count in
            (1...count).compactMap { Bundle.main.url(forResource: prefix + String($0), withExtension: "wav", subdirectory: "assets/" + directory) }
        } : custom
        guard let clip = clips.filter({ $0 != lastSound }).randomElement() ?? clips.first,
              let player = try? AVAudioPlayer(contentsOf: clip) else { return }
        player.volume = Float(prefs.double(forKey: "soundVolume"))
        effects?.stop()
        effects = player
        lastSound = clip
        player.play()
    }

    private func playStation(_ index: Int) {
        guard !stations.isEmpty else { return }
        let selected = min(max(index, 0), stations.count-1)
        prefs.set(selected, forKey: "station")
        radio?.pause()
        radio = AVPlayer(url: stations[selected].url)
        radio?.volume = Float(prefs.double(forKey: "radioVolume"))
        radio?.play()
    }

    private func add(_ menu: NSMenu, _ title: String, _ action: Selector, _ tag: Int = 0, _ checked: Bool = false) {
        let item = NSMenuItem(title: title, action: action, keyEquivalent: "")
        item.target = self
        item.tag = tag
        item.state = checked ? .on : .off
        menu.addItem(item)
    }

    private func submenu(_ menu: NSMenu, _ title: String, _ build: (NSMenu) -> Void) {
        let item = NSMenuItem(title: title, action: nil, keyEquivalent: "")
        let children = NSMenu(title: title)
        build(children)
        item.submenu = children
        menu.addItem(item)
    }

    func makeMenu() -> NSMenu {
        let menu = NSMenu()
        add(menu, tr("Поверх всех окон", "Always on top", "Visada viršuje"),
            #selector(toggleWindowLevel(_:)), 0, panel.level == .floating)
        add(menu, tr("Запускать при входе", "Launch at login", "Paleisti prisijungus"),
            #selector(toggleLogin(_:)), 0, launchAtLogin)
        submenu(menu, tr("Язык интерфейса", "Interface language", "Sąsajos kalba")) { list in
            for (index, label) in ["Русский", "English", "Lietuvių"].enumerated() {
                add(list, label, #selector(changeLanguage(_:)), index, language == index)
            }
        }
        submenu(menu, tr("Окрасы", "Coats", "Kailio spalvos")) { list in
            for index in 0..<Int(cat_coat_count()) {
                var bytes = [UInt8](repeating: 0, count: 128)
                let length = bytes.withUnsafeMutableBufferPointer {
                    cat_coat_name(UInt32(index), UInt32(language), $0.baseAddress, $0.count)
                }
                add(list, String(decoding: bytes.prefix(length), as: UTF8.self), #selector(changeCoat(_:)), index, coat == index)
            }
        }
        submenu(menu, tr("Размер", "Size", "Dydis")) { list in
            for size in [112,208,320] { add(list, "\(size) px", #selector(changeSize(_:)), size, prefs.integer(forKey: "size") == size) }
        }
        submenu(menu, tr("Прозрачность", "Transparency", "Skaidrumas")) { list in
            for level in [0,20,40,60,75] {
                add(list, "\(level) %", #selector(changeOpacity(_:)), level, abs(panel.alphaValue - (1 - CGFloat(level)/100)) < 0.01)
            }
        }
        add(menu, tr("Звук при нажатии", "Sound on click", "Garsas spustelėjus"), #selector(togglePreference(_:)), 0, prefs.bool(forKey: "meowClick"))
        add(menu, tr("Звук при наборе", "Sound while typing", "Garsas rašant"), #selector(togglePreference(_:)), 1, prefs.bool(forKey: "meowKey"))
        add(menu, tr("Закрыть глаза", "Close eyes", "Užmerkti akis"), #selector(togglePreference(_:)), 2, prefs.bool(forKey: "privacy"))
        submenu(menu, tr("Громкость звуков", "Sound volume", "Garsumas")) { list in
            for volume in [0,25,50,75,100] {
                add(list, "\(volume) %", #selector(changeVolume(_:)), volume, Int(prefs.double(forKey: "soundVolume")*100) == volume)
            }
        }
        submenu(menu, tr("Спотифон — радио", "Spotiphone radio", "Spotifono radijas")) { list in
            add(list, radio == nil ? tr("Включить радио", "Play radio", "Įjungti radiją") : tr("Остановить радио", "Stop radio", "Sustabdyti radiją"), #selector(toggleRadio(_:)))
            for (index, station) in stations.enumerated() {
                add(list, station.name, #selector(selectStation(_:)), index, prefs.integer(forKey: "station") == index)
            }
            add(list, tr("Импорт M3U…", "Import M3U…", "Importuoti M3U…"), #selector(importStations(_:)))
        }
        add(menu, tr("Разрешения клавиатуры", "Keyboard permissions", "Klaviatūros leidimai"), #selector(keyboardPermissions(_:)))
        add(menu, tr("Проверить обновления", "Check for updates", "Tikrinti naujinimus") + " · v" + version, #selector(checkUpdates(_:)))
        add(menu, tr("Выход", "Quit", "Išeiti"), #selector(quit(_:)))
        return menu
    }

    @objc private func showMenu(_ sender: Any?) {
        status.menu = makeMenu()
        status.button?.performClick(nil)
        status.menu = nil
    }
    private var loginFile: URL {
        FileManager.default.homeDirectoryForCurrentUser
            .appendingPathComponent("Library/LaunchAgents/dev.desktopcat.macos.login.plist")
    }

    private var launchAtLogin: Bool {
        if FileManager.default.fileExists(atPath: loginFile.path) { return true }
        if #available(macOS 13.0, *) { return SMAppService.mainApp.status == .enabled }
        return false
    }

    @objc private func toggleLogin(_ item: NSMenuItem) {
        do {
            // Also handle a login entry retained after upgrading from Monterey.
            if FileManager.default.fileExists(atPath: loginFile.path) {
                try FileManager.default.removeItem(at: loginFile)
                return
            }
            if #available(macOS 13.0, *) {
                let service = SMAppService.mainApp
                if service.status == .enabled {
                    try service.unregister()
                    return
                }
                if service.status != .requiresApproval { try service.register() }
                if service.status == .requiresApproval {
                    SMAppService.openSystemSettingsLoginItems()
                }
            } else {
                let entry: [String: Any] = [
                    "Label": "dev.desktopcat.macos.login",
                    "ProgramArguments": ["/usr/bin/open", "-g", Bundle.main.bundlePath],
                    "RunAtLoad": true
                ]
                let data = try PropertyListSerialization.data(fromPropertyList: entry, format: .xml, options: 0)
                try FileManager.default.createDirectory(at: loginFile.deletingLastPathComponent(),
                                                        withIntermediateDirectories: true)
                try data.write(to: loginFile, options: .atomic)
            }
        } catch {
            message(item.title, error.localizedDescription)
        }
    }

    private func applyWindowMode() {
        let pinned = !prefs.bool(forKey: "normalWindowLevel")
        // Remove the panel from any fullscreen Space it already joined.
        panel.orderOut(nil)
        panel.collectionBehavior = petWindowBehavior(pinned: pinned)
        panel.level = pinned ? .floating : .normal
        // Show once at the selected level without activating the app. At .normal
        // other windows can subsequently cover the pet.
        panel.orderFrontRegardless()
    }
    @objc private func toggleWindowLevel(_ item: NSMenuItem) {
        prefs.set(panel.level == .floating, forKey: "normalWindowLevel")
        applyWindowMode()
    }
    @objc private func changeLanguage(_ item: NSMenuItem) { prefs.set(item.tag, forKey: "language") }
    @objc private func changeCoat(_ item: NSMenuItem) { prefs.set(item.tag, forKey: "coat"); view.needsDisplay = true }
    @objc private func changeSize(_ item: NSMenuItem) {
        prefs.set(item.tag, forKey: "size")
        let side = CGFloat(item.tag)
        panel.setContentSize(NSSize(width: side, height: side))
    }
    @objc private func changeOpacity(_ item: NSMenuItem) {
        panel.alphaValue = 1 - CGFloat(item.tag)/100
        prefs.set(Double(panel.alphaValue), forKey: "opacity")
    }
    @objc private func changeVolume(_ item: NSMenuItem) {
        prefs.set(Double(item.tag)/100, forKey: "soundVolume")
        effects?.volume = Float(item.tag)/100
    }
    @objc private func togglePreference(_ item: NSMenuItem) {
        let key = ["meowClick", "meowKey", "privacy"][item.tag]
        prefs.set(!prefs.bool(forKey: key), forKey: key)
        if key == "privacy" && prefs.bool(forKey: key) { effects?.stop() }
    }
    @objc private func toggleRadio(_ sender: Any?) {
        if let playing = radio { playing.pause(); radio = nil }
        else { playStation(prefs.integer(forKey: "station")) }
    }
    @objc private func selectStation(_ item: NSMenuItem) { playStation(item.tag) }
    @objc private func importStations(_ sender: Any?) {
        NSApp.activate(ignoringOtherApps: true)
        let dialog = NSOpenPanel()
        dialog.allowsMultipleSelection = false
        dialog.canChooseDirectories = false
        guard dialog.runModal() == .OK, let url = dialog.url else { return }
        let incoming = Station.parse((try? String(contentsOf: url, encoding: .utf8)) ?? "")
        var added: [String] = []
        var known = Set(stations.map { $0.url })
        for station in incoming where stations.count < 102 {
            if known.insert(station.url).inserted {
                stations.append(station)
                added.append("#EXTINF:-1,\(station.name)\n\(station.url.absoluteString)\n")
            }
        }
        guard !added.isEmpty else { return }
        do {
            if FileManager.default.fileExists(atPath: editedPlaylist.path) {
                let current = try String(contentsOf: editedPlaylist, encoding: .utf8)
                try (current + "\n" + added.joined()).write(to: editedPlaylist, atomically: true, encoding: .utf8)
            } else {
                let contents = (prefs.string(forKey: "stations") ?? "") + added.joined()
                try FileManager.default.createDirectory(at: dataDirectory, withIntermediateDirectories: true)
                try contents.write(to: dataDirectory.appendingPathComponent("stations.m3u"), atomically: true, encoding: .utf8)
                prefs.set(contents, forKey: "stations")
            }
        } catch {
            stations.removeLast(added.count)
            message("Desktop Cat", error.localizedDescription)
        }
    }

    @objc private func keyboardPermissions(_ sender: Any?) {
        if !CGPreflightListenEventAccess() { _ = CGRequestListenEventAccess() }
        message(tr("Разрешения клавиатуры", "Keyboard permissions", "Klaviatūros leidimai"),
                tr("При необходимости разрешите «Мониторинг ввода» и перезапустите приложение.",
                   "If prompted, allow Input Monitoring and reopen the app.",
                   "Jei prašoma, leiskite įvesties stebėjimą ir paleiskite programą iš naujo."))
    }

    private func message(_ title: String, _ text: String) {
        NSApp.activate(ignoringOtherApps: true)
        let alert = NSAlert()
        alert.messageText = title
        alert.informativeText = text
        alert.runModal()
    }

    @objc private func checkUpdates(_ sender: Any?) {
        guard !checking,
              let repo = Bundle.main.object(forInfoDictionaryKey: "DesktopCatRepository") as? String,
              let url = URL(string: "https://api.github.com/repos/\(repo)/releases/latest") else { return }
        checking = true
        URLSession.shared.dataTask(with: url) { [weak self] data, _, _ in
            DispatchQueue.main.async {
                guard let self = self else { return }
                self.checking = false
                guard let data = data, let json = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
                      let tag = json["tag_name"] as? String, tag.range(of: "^v[0-9]+\\.[0-9]+\\.[0-9]+$", options: .regularExpression) != nil
                else {
                    self.message("Desktop Cat", self.tr("Не удалось проверить обновления.", "Could not check for updates.", "Nepavyko patikrinti naujinimų."))
                    return
                }
                let candidate = String(tag.dropFirst())
                if candidate.compare(self.version, options: .numeric) == .orderedDescending,
                   let release = URL(string: "https://github.com/\(repo)/releases/tag/\(tag)") {
                    NSWorkspace.shared.open(release)
                } else {
                    self.message("Desktop Cat", self.tr("Установлена последняя версия.", "The latest version is installed.", "Įdiegta naujausia versija."))
                }
            }
        }.resume()
    }
    @objc private func quit(_ sender: Any?) { NSApp.terminate(nil) }
}

private func petWindowBehavior(pinned: Bool) -> NSWindow.CollectionBehavior {
    pinned ? [.canJoinAllSpaces, .fullScreenAuxiliary] : [.managed, .fullScreenNone]
}

if CommandLine.arguments.contains("--smoke-test") {
    let normal = petWindowBehavior(pinned: false)
    precondition(normal.contains(.fullScreenNone))
    precondition(normal.intersection([.canJoinAllSpaces, .fullScreenAuxiliary]).isEmpty)
    precondition(petWindowBehavior(pinned: true).contains([.canJoinAllSpaces, .fullScreenAuxiliary]))
    let side = 112
    for coat in 0..<cat_coat_count() {
        let frame = Frame(time: 1, typed: 0.9, clicked: -100, scrolled: -100,
                          cursor_x: 104, cursor_y: 100, coat: coat, scan: 16, flags: 0)
        var pixels = [UInt8](repeating: 0, count: side*side*4)
        precondition(pixels.withUnsafeMutableBufferPointer {
            cat_render(frame, UInt32(side), $0.baseAddress, $0.count)
        })
        precondition(pixels.contains { $0 != 0 })
    }
    precondition(cat_radio_button(75, 198) == 1 && cat_radio_button(130, 198) == 0)
} else {
    let app = NSApplication.shared
    let delegate = DesktopCat()
    app.setActivationPolicy(.accessory)
    app.delegate = delegate
    app.run()
}
