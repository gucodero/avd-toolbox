import Foundation

/// Lectura del estado del disco y de los procesos. Todo es síncrono: llamar fuera del hilo principal.
enum Scanner {
    struct Snapshot: Sendable {
        var avds: [AVD]
        var running: [String: RunningInfo]
        var images: [SystemImage]
    }

    static func scan(paths: SDKPaths, knownSerials: [Int32: String], bootedSerials: Set<String>) -> Snapshot {
        let avds = scanAVDs(home: paths.avdHome)
        let running = scanRunning(paths: paths, knownSerials: knownSerials, bootedSerials: bootedSerials)
        let images = scanImages(paths: paths)
        return Snapshot(avds: avds, running: running, images: images)
    }

    // MARK: AVDs

    static func scanAVDs(home: URL) -> [AVD] {
        let fm = FileManager.default
        guard let entries = try? fm.contentsOfDirectory(at: home, includingPropertiesForKeys: nil) else { return [] }
        var result: [AVD] = []
        for ini in entries where ini.pathExtension == "ini" {
            let id = ini.deletingPathExtension().lastPathComponent
            let meta = IniFile(url: ini).values
            var dir = home.appendingPathComponent("\(id).avd")
            if let p = meta["path"], fm.fileExists(atPath: p) {
                dir = URL(fileURLWithPath: p)
            } else if let rel = meta["path.rel"] {
                dir = home.deletingLastPathComponent().appendingPathComponent(rel)
            }
            guard fm.fileExists(atPath: dir.path) else { continue }
            var config = IniFile(url: dir.appendingPathComponent("config.ini")).values
            if config["target"] == nil { config["target"] = meta["target"] }
            let name = config["avd.ini.displayname"] ?? id.replacingOccurrences(of: "_", with: " ")
            result.append(AVD(id: id, displayName: name, path: dir, config: config, sizeOnDisk: diskUsage(dir)))
        }
        return result.sorted { $0.displayName.localizedCaseInsensitiveCompare($1.displayName) == .orderedAscending }
    }

    static func diskUsage(_ dir: URL) -> Int64 {
        let keys: [URLResourceKey] = [.totalFileAllocatedSizeKey, .isRegularFileKey]
        guard let e = FileManager.default.enumerator(at: dir, includingPropertiesForKeys: keys) else { return 0 }
        var total: Int64 = 0
        for case let url as URL in e {
            let v = try? url.resourceValues(forKeys: Set(keys))
            if v?.isRegularFile == true { total += Int64(v?.totalFileAllocatedSize ?? 0) }
        }
        return total
    }

    // MARK: System images

    static func scanImages(paths: SDKPaths) -> [SystemImage] {
        let fm = FileManager.default
        var images: [SystemImage] = []
        let platforms = (try? fm.contentsOfDirectory(atPath: paths.systemImages.path)) ?? []
        for platform in platforms where !platform.hasPrefix(".") {
            let tags = (try? fm.contentsOfDirectory(atPath: paths.systemImages.appendingPathComponent(platform).path)) ?? []
            for tag in tags where !tag.hasPrefix(".") {
                let abis = (try? fm.contentsOfDirectory(atPath: paths.systemImages.appendingPathComponent("\(platform)/\(tag)").path)) ?? []
                for abi in abis where !abi.hasPrefix(".") {
                    let dir = paths.systemImages.appendingPathComponent("\(platform)/\(tag)/\(abi)")
                    let props = IniFile(url: dir.appendingPathComponent("source.properties")).values
                    guard !props.isEmpty,
                          fm.fileExists(atPath: dir.appendingPathComponent("system.img").path) else { continue }
                    let api = props["AndroidVersion.ApiLevel"].map { level in
                        // "36" + CodeName opcional; algunos SDK guardan "37.0"
                        level.hasSuffix(".0") && !platform.hasSuffix(".0") ? String(level.dropLast(2)) : level
                    } ?? String(platform.dropFirst("android-".count))
                    let ids = (props["SystemImage.TagId"] ?? tag).split(separator: ",").map(String.init)
                    let displays = (props["SystemImage.TagDisplay"] ?? tag).split(separator: ",").map(String.init)
                    images.append(SystemImage(
                        relativePath: "system-images/\(platform)/\(tag)/\(abi)/",
                        platformDir: platform,
                        api: api,
                        tagIds: ids,
                        tagDisplays: displays,
                        abi: props["SystemImage.Abi"] ?? abi))
                }
            }
        }
        return images.sorted {
            let a = Double($0.api) ?? 0, b = Double($1.api) ?? 0
            if a != b { return a > b }
            return $0.relativePath < $1.relativePath
        }
    }

    // MARK: Procesos en ejecución

    static func scanRunning(paths: SDKPaths, knownSerials: [Int32: String], bootedSerials: Set<String>) -> [String: RunningInfo] {
        // 1. Procesos del emulador: `qemu-system-* ... -avd <id>`
        let ps = Shell.run(URL(fileURLWithPath: "/bin/ps"), ["-axo", "pid=,args="], timeout: 5)
        var pids: [String: Int32] = [:]
        for line in ps.output.split(separator: "\n") {
            let trimmed = line.trimmingCharacters(in: .whitespaces)
            guard trimmed.contains("qemu-system") || trimmed.contains("/emulator/emulator") else { continue }
            let parts = trimmed.split(separator: " ", omittingEmptySubsequences: true)
            guard let pid = Int32(parts.first ?? ""),
                  let i = parts.firstIndex(of: "-avd"), i + 1 < parts.count else { continue }
            let avd = String(parts[i + 1])
            // Preferimos el proceso qemu (el que realmente ejecuta la VM).
            if pids[avd] == nil || trimmed.contains("qemu-system") { pids[avd] = pid }
        }
        guard !pids.isEmpty else { return [:] }

        // 2. Serial adb: primero desde los archivos de descubrimiento del emulador.
        var serialByAVD: [String: String] = [:]
        let discovery = SDKPaths.home.appendingPathComponent("Library/Caches/TemporaryItems/avd/running")
        for file in (try? FileManager.default.contentsOfDirectory(at: discovery, includingPropertiesForKeys: nil)) ?? []
        where file.pathExtension == "ini" {
            let v = IniFile(url: file).values
            guard let port = v["port.serial"], let name = v["avd.id"] ?? v["avd.name"] else { continue }
            serialByAVD[name] = "emulator-\(port)"
        }
        for (avd, pid) in pids where serialByAVD[avd] == nil {
            if let s = knownSerials[pid] { serialByAVD[avd] = s }
        }

        // 3. Si falta alguno, preguntamos a adb.
        let hasAdb = paths.hasAdb
        if hasAdb, pids.keys.contains(where: { serialByAVD[$0] == nil }) {
            let devices = Shell.run(paths.adb, ["devices"], timeout: 8, environment: paths.environment)
            let serials = devices.output.split(separator: "\n").compactMap { line -> String? in
                let s = line.split(whereSeparator: { $0 == "\t" || $0 == " " }).first.map(String.init)
                return s?.hasPrefix("emulator-") == true ? s : nil
            }
            for serial in serials where !serialByAVD.values.contains(serial) {
                let r = Shell.run(paths.adb, ["-s", serial, "emu", "avd", "name"], timeout: 4, environment: paths.environment)
                if let name = r.output.split(whereSeparator: \.isNewline).first.map({ $0.trimmingCharacters(in: .whitespaces) }),
                   pids[name] != nil {
                    serialByAVD[name] = serial
                }
            }
        }

        // 4. ¿Terminó de arrancar Android?
        var result: [String: RunningInfo] = [:]
        for (avd, pid) in pids {
            let serial = serialByAVD[avd]
            var booted = !hasAdb
            if let serial, hasAdb {
                if bootedSerials.contains(serial) {
                    booted = true
                } else {
                    let r = Shell.run(paths.adb, ["-s", serial, "shell", "getprop", "sys.boot_completed"],
                                      timeout: 4, environment: paths.environment)
                    booted = r.output.trimmingCharacters(in: .whitespacesAndNewlines) == "1"
                }
            }
            result[avd] = RunningInfo(pid: pid, serial: serial, booted: booted)
        }
        return result
    }
}
