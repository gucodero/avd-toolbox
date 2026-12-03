import AppKit
import Foundation
import ServiceManagement

enum LaunchMode {
    case normal, coldBoot, headless, wipeData

    var arguments: [String] {
        switch self {
        case .normal: []
        case .coldBoot: ["-no-snapshot-load"]
        case .headless: ["-no-window"]
        case .wipeData: ["-wipe-data"]
        }
    }
}

struct Banner: Equatable {
    enum Kind { case info, error }
    let kind: Kind
    let text: String
}

@MainActor
final class AVDStore: ObservableObject {
    @Published private(set) var avds: [AVD] = []
    @Published private(set) var running: [String: RunningInfo] = [:]
    @Published private(set) var images: [SystemImage] = []
    @Published private(set) var loaded = false
    @Published var banner: Banner?
    @Published var needsAccessibility = false
    let placement = WindowPlacement()
    @Published var sdkPath: String {
        didSet {
            UserDefaults.standard.set(sdkPath, forKey: "sdkPath")
            refresh()
        }
    }

    private enum Transition { case starting(Date), stopping(Date), restarting(Date) }
    @Published private var transitions: [String: Transition] = [:]

    private var refreshing = false
    private var pendingRefresh = false
    private var timer: Timer?
    private var knownSerials: [Int32: String] = [:]
    private var bootedSerials = Set<String>()
    private var launched: [String: Process] = [:]

    var paths: SDKPaths { SDKPaths(sdk: URL(fileURLWithPath: sdkPath), avdHome: SDKPaths.defaultAVDHome) }
    var runningCount: Int { avds.filter { state(of: $0).isActive }.count }

    init() {
        sdkPath = UserDefaults.standard.string(forKey: "sdkPath") ?? SDKPaths.defaultSDKPath
        placement.onNeedsAccessibility = { [weak self] in
            if !WindowPlacement.isTrusted { self?.needsAccessibility = true }
        }
        refresh()
        let timer = Timer(timeInterval: 2.5, repeats: true) { [weak self] _ in
            Task { @MainActor in self?.refresh() }
        }
        RunLoop.main.add(timer, forMode: .common)
        self.timer = timer
    }

    // MARK: Estado

    func state(of avd: AVD) -> RunState {
        let info = running[avd.id]
        switch transitions[avd.id] {
        case .stopping: return .stopping
        case .restarting: return .restarting
        case .starting:
            guard let info else { return .starting }
            return info.booted ? .running : .booting
        case nil:
            guard let info else { return .stopped }
            return info.booted ? .running : .booting
        }
    }

    func refresh() {
        guard !refreshing else { pendingRefresh = true; return }
        refreshing = true
        let paths = self.paths, serials = knownSerials, booted = bootedSerials
        Task.detached(priority: .utility) { [weak self] in
            let snapshot = Scanner.scan(paths: paths, knownSerials: serials, bootedSerials: booted)
            await self?.apply(snapshot)
        }
    }

    private func apply(_ s: Scanner.Snapshot) {
        refreshing = false
        if avds != s.avds { avds = s.avds }
        if running != s.running { running = s.running }
        if images != s.images { images = s.images }
        loaded = true
        knownSerials = Dictionary(s.running.values.compactMap { i in i.serial.map { (i.pid, $0) } },
                                  uniquingKeysWith: { a, _ in a })
        bootedSerials = Set(s.running.values.filter(\.booted).compactMap(\.serial))
        placement.update(running: s.running)
        if needsAccessibility && WindowPlacement.isTrusted { needsAccessibility = false }

        let now = Date()
        for (id, t) in transitions {
            let info = s.running[id]
            switch t {
            case .starting(let since):
                if info?.booted == true { transitions[id] = nil }
                else if info == nil, now.timeIntervalSince(since) > 120 { transitions[id] = nil }
            case .stopping(let since):
                if info == nil || now.timeIntervalSince(since) > 30 { transitions[id] = nil }
            case .restarting(let since):
                if now.timeIntervalSince(since) > 8, info?.booted == true { transitions[id] = nil }
                else if info == nil || now.timeIntervalSince(since) > 180 { transitions[id] = nil }
            }
        }
        if pendingRefresh { pendingRefresh = false; refresh() }
    }

    // MARK: Acciones

    func launch(_ avd: AVD, mode: LaunchMode = .normal) {
        let paths = self.paths
        guard paths.hasEmulator else {
            banner = Banner(kind: .error, text: "No se encontró el emulador en \(paths.emulator.path). Revisa la ruta del SDK en Ajustes.")
            return
        }
        guard running[avd.id] == nil else { return }

        let fm = FileManager.default
        try? fm.createDirectory(at: SDKPaths.logsDir, withIntermediateDirectories: true)
        fm.createFile(atPath: avd.logURL.path, contents: nil)
        let log = try? FileHandle(forWritingTo: avd.logURL)

        let process = Process()
        process.executableURL = paths.emulator
        process.arguments = ["-avd", avd.id] + mode.arguments
        process.environment = paths.environment
        process.currentDirectoryURL = paths.emulator.deletingLastPathComponent()
        process.standardInput = FileHandle.nullDevice
        process.standardOutput = log ?? FileHandle.nullDevice
        process.standardError = log ?? FileHandle.nullDevice
        let id = avd.id, name = avd.displayName, logURL = avd.logURL
        process.terminationHandler = { [weak self] proc in
            let status = proc.terminationStatus, reason = proc.terminationReason
            try? log?.close()
            Task { @MainActor in
                guard let self else { return }
                self.launched[id] = nil
                let wasStopping: Bool
                if case .stopping = self.transitions[id] { wasStopping = true } else { wasStopping = false }
                if case .starting = self.transitions[id] { self.transitions[id] = nil }
                if reason == .exit, status != 0, !wasStopping {
                    let tail = Self.lastErrorLine(of: logURL)
                    self.banner = Banner(kind: .error, text: "“\(name)” terminó con código \(status)." + (tail.map { "\n\($0)" } ?? ""))
                }
                self.refresh()
            }
        }
        do {
            try process.run()
            launched[id] = process
            transitions[id] = .starting(Date())
            refresh()
        } catch {
            banner = Banner(kind: .error, text: "No se pudo iniciar el emulador: \(error.localizedDescription)")
        }
    }

    func stop(_ avd: AVD, force: Bool = false) {
        guard let info = running[avd.id] else { return }
        transitions[avd.id] = .stopping(Date())
        let paths = self.paths
        Task.detached { [weak self] in
            var done = false
            if !force, let serial = info.serial, paths.hasAdb {
                done = Shell.run(paths.adb, ["-s", serial, "emu", "kill"], timeout: 6, environment: paths.environment).ok
            }
            if !done { kill(info.pid, force ? SIGKILL : SIGTERM) }
            await self?.refresh()
        }
    }

    /// Reinicio de Android dentro del emulador (como mantener pulsado el botón de encendido → Reiniciar).
    func restart(_ avd: AVD) {
        guard let info = running[avd.id] else { return }
        guard let serial = info.serial, paths.hasAdb else { coldRestart(avd); return }
        transitions[avd.id] = .restarting(Date())
        bootedSerials.remove(serial)
        let paths = self.paths
        Task.detached { [weak self] in
            let r = Shell.run(paths.adb, ["-s", serial, "reboot"], timeout: 10, environment: paths.environment)
            await self?.finish(r, failure: "adb reboot falló")
        }
    }

    /// Cierra el emulador y lo vuelve a abrir con arranque en frío.
    func coldRestart(_ avd: AVD) {
        stop(avd)
        Task { [weak self] in
            for _ in 0..<60 {
                try? await Task.sleep(for: .milliseconds(500))
                guard let self else { return }
                let pid = self.running[avd.id]?.pid
                if pid == nil || kill(pid!, 0) != 0 {
                    self.running[avd.id] = nil
                    self.transitions[avd.id] = nil
                    self.launch(avd, mode: .coldBoot)
                    return
                }
            }
            self?.banner = Banner(kind: .error, text: "“\(avd.displayName)” no se detuvo a tiempo.")
        }
    }

    func create(_ spec: NewAVDSpec, launchAfter: Bool) -> Bool {
        do {
            let id = try AVDFiles.create(spec, paths: paths, existingIDs: Set(avds.map { $0.id.lowercased() }))
            banner = Banner(kind: .info, text: "Se creó “\(spec.name)”.")
            let paths = self.paths
            Task.detached { [weak self] in
                let list = Scanner.scanAVDs(home: paths.avdHome)
                await self?.didCreate(id: id, list: list, launchAfter: launchAfter)
            }
            return true
        } catch {
            banner = Banner(kind: .error, text: "No se pudo crear el dispositivo: \(error.localizedDescription)")
            return false
        }
    }

    private func finish(_ r: Shell.Result, failure: String) {
        if !r.ok { banner = Banner(kind: .error, text: "\(failure): \(r.output)") }
        refresh()
    }

    private func didCreate(id: String, list: [AVD], launchAfter: Bool) {
        avds = list
        if launchAfter, let avd = list.first(where: { $0.id == id }) { launch(avd) }
    }

    func update(_ avd: AVD, with edit: AVDEdit) -> Bool {
        do {
            try AVDFiles.update(avd, with: edit)
            refresh()
            return true
        } catch {
            banner = Banner(kind: .error, text: "No se pudo guardar: \(error.localizedDescription)")
            return false
        }
    }

    func wipeData(_ avd: AVD) {
        guard running[avd.id] == nil else { return }
        do {
            try AVDFiles.wipeData(avd)
            banner = Banner(kind: .info, text: "Datos de “\(avd.displayName)” borrados. El próximo arranque será como nuevo.")
        } catch {
            banner = Banner(kind: .error, text: "No se pudieron borrar los datos: \(error.localizedDescription)")
        }
        refresh()
    }

    func delete(_ avd: AVD) {
        guard running[avd.id] == nil else { return }
        do {
            try AVDFiles.delete(avd, avdHome: paths.avdHome)
            placement.forget(avd.id)
            avds.removeAll { $0.id == avd.id }
        } catch {
            banner = Banner(kind: .error, text: "No se pudo eliminar: \(error.localizedDescription)")
        }
        refresh()
    }

    func revealInFinder(_ avd: AVD) {
        NSWorkspace.shared.activateFileViewerSelecting([avd.path])
    }

    func openLog(_ avd: AVD) {
        if FileManager.default.fileExists(atPath: avd.logURL.path) {
            NSWorkspace.shared.open(avd.logURL)
        } else {
            banner = Banner(kind: .info, text: "Aún no hay registro: solo existe para emuladores iniciados desde esta app.")
        }
    }

    func openAVDFolder() {
        NSWorkspace.shared.open(paths.avdHome)
    }

    // MARK: Inicio de sesión

    var launchAtLogin: Bool {
        get { SMAppService.mainApp.status == .enabled }
        set {
            objectWillChange.send()
            do {
                if newValue { try SMAppService.mainApp.register() } else { try SMAppService.mainApp.unregister() }
            } catch {
                banner = Banner(kind: .error, text: "No se pudo cambiar el inicio automático: \(error.localizedDescription)")
            }
        }
    }

    // MARK: Utilidades

    nonisolated static func lastErrorLine(of url: URL) -> String? {
        guard let text = try? String(contentsOf: url, encoding: .utf8) else { return nil }
        let lines = text.split(whereSeparator: \.isNewline).map(String.init)
        let error = lines.last { $0.contains("ERROR") || $0.contains("FATAL") || $0.contains("PANIC") }
        return (error ?? lines.last).map { String($0.prefix(220)) }
    }
}
