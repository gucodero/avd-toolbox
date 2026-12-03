import Foundation

/// Rutas del Android SDK y del directorio de AVDs.
struct SDKPaths: Sendable {
    var sdk: URL
    var avdHome: URL

    var emulator: URL { sdk.appendingPathComponent("emulator/emulator") }
    var adb: URL { sdk.appendingPathComponent("platform-tools/adb") }
    var mksdcard: URL { sdk.appendingPathComponent("emulator/mksdcard") }
    var systemImages: URL { sdk.appendingPathComponent("system-images") }
    var skins: URL { sdk.appendingPathComponent("skins") }

    var hasEmulator: Bool { FileManager.default.isExecutableFile(atPath: emulator.path) }
    var hasAdb: Bool { FileManager.default.isExecutableFile(atPath: adb.path) }

    static var home: URL { FileManager.default.homeDirectoryForCurrentUser }

    /// Busca el SDK en las ubicaciones habituales.
    static func detectSDK() -> String? {
        let env = ProcessInfo.processInfo.environment
        let candidates = [
            env["ANDROID_HOME"],
            env["ANDROID_SDK_ROOT"],
            home.appendingPathComponent("Library/Android/sdk").path,
            "/opt/homebrew/share/android-commandlinetools",
            "/usr/local/share/android-sdk",
        ].compactMap { $0 }
        return candidates.first { FileManager.default.fileExists(atPath: $0 + "/emulator/emulator") }
    }

    static var defaultSDKPath: String {
        detectSDK() ?? home.appendingPathComponent("Library/Android/sdk").path
    }

    static var defaultAVDHome: URL {
        let env = ProcessInfo.processInfo.environment
        if let dir = env["ANDROID_AVD_HOME"], !dir.isEmpty { return URL(fileURLWithPath: dir) }
        if let dir = env["ANDROID_USER_HOME"], !dir.isEmpty {
            return URL(fileURLWithPath: dir).appendingPathComponent("avd")
        }
        return home.appendingPathComponent(".android/avd")
    }

    static var logsDir: URL {
        home.appendingPathComponent("Library/Logs/AVDToolbox")
    }

    /// Variables de entorno que se pasan al emulador y a adb.
    var environment: [String: String] {
        var env = ProcessInfo.processInfo.environment
        env["ANDROID_HOME"] = sdk.path
        env["ANDROID_SDK_ROOT"] = sdk.path
        env["ANDROID_AVD_HOME"] = avdHome.path
        return env
    }
}

enum Shell {
    struct Result: Sendable {
        let status: Int32
        let output: String
        var ok: Bool { status == 0 }
    }

    /// Ejecuta un comando y espera a que termine. La salida se redirige a un archivo temporal
    /// (no a un pipe) porque `adb` puede dejar un daemon que hereda el descriptor y bloquearía la lectura.
    static func run(_ executable: URL, _ args: [String], timeout: TimeInterval = 10,
                    environment: [String: String]? = nil) -> Result {
        let tmp = FileManager.default.temporaryDirectory
            .appendingPathComponent("avdtoolbox-\(UUID().uuidString).out")
        FileManager.default.createFile(atPath: tmp.path, contents: nil)
        defer { try? FileManager.default.removeItem(at: tmp) }
        guard let handle = try? FileHandle(forWritingTo: tmp) else {
            return Result(status: -1, output: "No se pudo crear archivo temporal")
        }
        defer { try? handle.close() }

        let process = Process()
        process.executableURL = executable
        process.arguments = args
        process.standardOutput = handle
        process.standardError = handle
        process.standardInput = FileHandle.nullDevice
        if let environment { process.environment = environment }

        let done = DispatchSemaphore(value: 0)
        process.terminationHandler = { _ in done.signal() }
        do { try process.run() } catch {
            return Result(status: -1, output: error.localizedDescription)
        }
        if done.wait(timeout: .now() + timeout) == .timedOut {
            process.terminate()
            _ = done.wait(timeout: .now() + 2)
            return Result(status: -2, output: "Tiempo de espera agotado")
        }
        let data = (try? Data(contentsOf: tmp)) ?? Data()
        return Result(status: process.terminationStatus, output: String(decoding: data, as: UTF8.self))
    }
}

/// Archivo .ini simple (clave=valor) que conserva el orden y las líneas desconocidas al reescribirlo.
struct IniFile {
    private(set) var lines: [String]

    init(lines: [String] = []) { self.lines = lines }

    init(url: URL) {
        let text = (try? String(contentsOf: url, encoding: .utf8)) ?? ""
        lines = text.components(separatedBy: .newlines).filter { !$0.isEmpty }
    }

    var values: [String: String] {
        var dict: [String: String] = [:]
        for line in lines {
            guard let eq = line.firstIndex(of: "=") else { continue }
            let key = line[..<eq].trimmingCharacters(in: .whitespaces)
            let value = line[line.index(after: eq)...].trimmingCharacters(in: .whitespaces)
            dict[key] = value
        }
        return dict
    }

    subscript(key: String) -> String? {
        get { values[key] }
        set {
            let index = lines.firstIndex {
                guard let eq = $0.firstIndex(of: "=") else { return false }
                return $0[..<eq].trimmingCharacters(in: .whitespaces) == key
            }
            switch (index, newValue) {
            case let (i?, v?): lines[i] = "\(key)=\(v)"
            case let (i?, nil): lines.remove(at: i)
            case let (nil, v?): lines.append("\(key)=\(v)")
            case (nil, nil): break
            }
        }
    }

    func write(to url: URL) throws {
        try (lines.joined(separator: "\n") + "\n").write(to: url, atomically: true, encoding: .utf8)
    }
}
