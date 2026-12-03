import Foundation

struct NewAVDSpec: Sendable {
    var name: String
    var profile: DeviceProfile
    var image: SystemImage
    var ramMB: Int
    var storageGB: Int
    var cores: Int
    var showFrame: Bool
}

struct AVDEdit: Sendable {
    var displayName: String
    var ramMB: Int
    var storageGB: Int
    var cores: Int
    var showFrame: Bool
}

enum AVDError: LocalizedError {
    case message(String)
    var errorDescription: String? { if case .message(let m) = self { return m }; return nil }
}

/// Crear / editar / borrar AVDs escribiendo directamente sus archivos (no requiere avdmanager ni Java).
enum AVDFiles {
    static func makeID(from name: String, existing: Set<String>) -> String {
        let allowed = CharacterSet.alphanumerics.union(CharacterSet(charactersIn: "._-"))
        var id = name.folding(options: .diacriticInsensitive, locale: nil)
            .unicodeScalars.map { allowed.contains($0) ? String($0) : "_" }.joined()
        while id.contains("__") { id = id.replacingOccurrences(of: "__", with: "_") }
        id = id.trimmingCharacters(in: CharacterSet(charactersIn: "_"))
        if id.isEmpty { id = "AVD" }
        var candidate = id, n = 2
        while existing.contains(candidate.lowercased()) { candidate = "\(id)_\(n)"; n += 1 }
        return candidate
    }

    static func skinResolution(_ skinDir: URL) -> (Int, Int)? {
        guard let text = try? String(contentsOf: skinDir.appendingPathComponent("layout"), encoding: .utf8),
              let display = text.range(of: "display") else { return nil }
        let rest = text[display.upperBound...]
        func value(_ key: String) -> Int? {
            guard let r = rest.range(of: "\(key) ") else { return nil }
            return Int(rest[r.upperBound...].prefix { $0.isNumber })
        }
        guard let w = value("width"), let h = value("height") else { return nil }
        return (w, h)
    }

    @discardableResult
    static func create(_ spec: NewAVDSpec, paths: SDKPaths, existingIDs: Set<String>) throws -> String {
        let fm = FileManager.default
        let id = makeID(from: spec.name, existing: existingIDs)
        try fm.createDirectory(at: paths.avdHome, withIntermediateDirectories: true)
        let dir = paths.avdHome.appendingPathComponent("\(id).avd")
        let ini = paths.avdHome.appendingPathComponent("\(id).ini")
        guard !fm.fileExists(atPath: dir.path), !fm.fileExists(atPath: ini.path) else {
            throw AVDError.message("Ya existe un AVD con el identificador \(id)")
        }
        try fm.createDirectory(at: dir, withIntermediateDirectories: true)

        do {
            let profile = spec.profile, image = spec.image
            var width = profile.width, height = profile.height
            var skinDir: URL?
            if let skin = profile.skin {
                let d = paths.skins.appendingPathComponent(skin)
                if fm.fileExists(atPath: d.appendingPathComponent("layout").path) {
                    skinDir = d
                    if let (w, h) = skinResolution(d) { width = w; height = h }
                }
            }
            let landscape = width > height

            // Tarjeta SD (opcional, la crea mksdcard del propio emulador)
            var hasSD = false
            if fm.isExecutableFile(atPath: paths.mksdcard.path) {
                let r = Shell.run(paths.mksdcard, ["-l", "", "512M", dir.appendingPathComponent("sdcard.img").path], timeout: 30)
                hasSD = r.ok
            }

            var c: [(String, String)] = [
                ("AvdId", id),
                ("PlayStore.enabled", image.playStore ? "true" : "false"),
                ("abi.type", image.abi),
                ("avd.ini.displayname", spec.name),
                ("avd.ini.encoding", "UTF-8"),
                ("disk.dataPartition.size", "\(spec.storageGB)G"),
                ("fastboot.chosenSnapshotFile", ""),
                ("fastboot.forceChosenSnapshotBoot", "no"),
                ("fastboot.forceColdBoot", "no"),
                ("fastboot.forceFastBoot", "yes"),
                ("hw.accelerometer", "yes"),
                ("hw.arc", "false"),
                ("hw.audioInput", "yes"),
                ("hw.battery", "yes"),
                ("hw.camera.back", "virtualscene"),
                ("hw.camera.front", "emulated"),
                ("hw.cpu.arch", image.cpuArch),
                ("hw.cpu.ncore", "\(spec.cores)"),
                ("hw.dPad", "no"),
                ("hw.device.manufacturer", profile.manufacturer),
                ("hw.device.name", profile.id),
                ("hw.gps", "yes"),
                ("hw.gpu.enabled", "yes"),
                ("hw.gpu.mode", "auto"),
                ("hw.gyroscope", "yes"),
                ("hw.initialOrientation", landscape ? "landscape" : "portrait"),
                ("hw.keyboard", "yes"),
                ("hw.lcd.density", "\(profile.density)"),
                ("hw.lcd.height", "\(height)"),
                ("hw.lcd.width", "\(width)"),
                ("hw.mainKeys", "no"),
                ("hw.ramSize", "\(spec.ramMB)"),
                ("hw.sdCard", hasSD ? "yes" : "no"),
                ("hw.sensors.light", "yes"),
                ("hw.sensors.magnetic_field", "yes"),
                ("hw.sensors.orientation", "yes"),
                ("hw.sensors.pressure", "yes"),
                ("hw.sensors.proximity", "yes"),
                ("hw.trackBall", "no"),
                ("image.sysdir.1", image.relativePath),
                ("runtime.network.latency", "none"),
                ("runtime.network.speed", "full"),
            ]
            if hasSD { c.append(("sdcard.size", "512M")) }
            c.append(("showDeviceFrame", spec.showFrame && skinDir != nil ? "yes" : "no"))
            c.append(("skin.dynamic", "yes"))
            if let skinDir {
                c.append(("skin.name", skinDir.lastPathComponent))
                c.append(("skin.path", skinDir.path))
            }
            c += [
                ("tag.display", image.tagDisplays.first ?? ""),
                ("tag.displaynames", image.tagDisplays.joined(separator: ",")),
                ("tag.id", image.tagIds.first ?? "default"),
                ("tag.ids", image.tagIds.joined(separator: ",")),
                ("target", image.platformDir),
                ("vm.heapSize", profile.kind == .tablet ? "512" : "256"),
            ]
            try IniFile(lines: c.map { "\($0.0)=\($0.1)" }).write(to: dir.appendingPathComponent("config.ini"))

            try IniFile(lines: [
                "avd.ini.encoding=UTF-8",
                "path=\(dir.path)",
                "path.rel=avd/\(id).avd",
                "target=\(image.platformDir)",
            ]).write(to: ini)
        } catch {
            try? fm.removeItem(at: dir)
            try? fm.removeItem(at: ini)
            throw error
        }
        return id
    }

    static func update(_ avd: AVD, with edit: AVDEdit) throws {
        var ini = IniFile(url: avd.configURL)
        ini["avd.ini.displayname"] = edit.displayName
        ini["hw.ramSize"] = "\(edit.ramMB)"
        ini["disk.dataPartition.size"] = "\(edit.storageGB)G"
        ini["hw.cpu.ncore"] = "\(edit.cores)"
        ini["showDeviceFrame"] = edit.showFrame ? "yes" : "no"
        try ini.write(to: avd.configURL)
    }

    /// Restablece el estado de fábrica: borra datos de usuario, caché y snapshots.
    static func wipeData(_ avd: AVD) throws {
        let fm = FileManager.default
        let names = ["userdata-qemu.img", "userdata-qemu.img.qcow2", "cache.img", "cache.img.qcow2",
                     "snapshots", "bootcompleted.ini", "multiinstance.lock", "hardware-qemu.ini.lock"]
        for name in names {
            let url = avd.path.appendingPathComponent(name)
            if fm.fileExists(atPath: url.path) { try fm.removeItem(at: url) }
        }
    }

    static func delete(_ avd: AVD, avdHome: URL) throws {
        let fm = FileManager.default
        try fm.removeItem(at: avd.path)
        let ini = avdHome.appendingPathComponent("\(avd.id).ini")
        if fm.fileExists(atPath: ini.path) { try fm.removeItem(at: ini) }
        try? fm.removeItem(at: avd.logURL)
    }
}
