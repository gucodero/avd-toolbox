import Foundation

enum DeviceKind: String, Sendable {
    case phone, foldable, tablet, tv, wear, automotive, desktop, xr

    var symbol: String {
        switch self {
        case .phone: "iphone"
        case .foldable: "rectangle.split.2x1"
        case .tablet: "ipad.landscape"
        case .tv: "tv"
        case .wear: "applewatch"
        case .automotive: "car"
        case .desktop: "desktopcomputer"
        case .xr: "visionpro"
        }
    }

    static func detect(tags: String, deviceName: String, width: Int, height: Int, density: Int) -> DeviceKind {
        let t = tags.lowercased(), d = deviceName.lowercased()
        if t.contains("tv") || d.contains("tv") { return .tv }
        if t.contains("wear") || d.contains("wear") { return .wear }
        if t.contains("automotive") || d.contains("automotive") { return .automotive }
        if t.contains("xr") || d.contains("xr") { return .xr }
        if t.contains("desktop") || d.contains("desktop") { return .desktop }
        if d.contains("fold") { return .foldable }
        if d.contains("tablet") { return .tablet }
        if density > 0 {
            let smallestDp = Double(min(width, height)) / (Double(density) / 160)
            if smallestDp >= 600 { return .tablet }
        }
        return .phone
    }
}

enum Android {
    /// Nombre comercial a partir del nivel de API ("37.1" -> "Android 17").
    static func name(api: String) -> String {
        let major = Int(api.split(separator: ".").first ?? "") ?? 0
        let version: String? = switch major {
        case 37: "17"
        case 36: "16"
        case 35: "15"
        case 34: "14"
        case 33: "13"
        case 31, 32: "12"
        case 30: "11"
        case 29: "10"
        case 28: "9"
        case 26, 27: "8"
        case 24, 25: "7"
        case 23: "6"
        default: nil
        }
        return version.map { "Android \($0)" } ?? "API \(api)"
    }
}

struct AVD: Identifiable, Hashable, Sendable {
    let id: String              // nombre interno (AvdId), p. ej. "Pixel_9_API_37"
    var displayName: String
    var path: URL
    var config: [String: String]
    var sizeOnDisk: Int64

    var apiLevel: String {
        if let target = config["target"], target.hasPrefix("android-") {
            return String(target.dropFirst("android-".count))
        }
        if let sysdir = config["image.sysdir.1"] {
            let parts = sysdir.split(separator: "/")
            if parts.count > 1, parts[1].hasPrefix("android-") {
                return String(parts[1].dropFirst("android-".count))
            }
        }
        return "?"
    }

    var androidName: String { Android.name(api: apiLevel) }
    var abi: String { config["abi.type"] ?? "" }
    var tagDisplay: String { config["tag.display"] ?? "" }
    var deviceName: String { config["hw.device.name"] ?? "" }
    var width: Int { Int(config["hw.lcd.width"] ?? "") ?? 0 }
    var height: Int { Int(config["hw.lcd.height"] ?? "") ?? 0 }
    var density: Int { Int(config["hw.lcd.density"] ?? "") ?? 0 }
    var ramMB: Int { Int(config["hw.ramSize"]?.filter(\.isNumber) ?? "") ?? 2048 }
    var cores: Int { Int(config["hw.cpu.ncore"] ?? "") ?? 2 }
    var playStore: Bool { config["PlayStore.enabled"] == "true" }
    var showsFrame: Bool { config["showDeviceFrame"] != "no" }
    var hasSkin: Bool {
        if let skin = config["skin.path"], skin != "_no_skin", !skin.isEmpty { return true }
        return false
    }

    /// Tamaño de la partición de datos en GB.
    var storageGB: Int {
        guard let raw = config["disk.dataPartition.size"]?.uppercased() else { return 6 }
        let number = Double(raw.filter { $0.isNumber || $0 == "." }) ?? 6
        if raw.hasSuffix("M") { return max(1, Int(number / 1024)) }
        if raw.hasSuffix("K") || raw.hasSuffix("B") { return max(1, Int(number / 1024 / 1024 / 1024)) }
        return Int(number)
    }

    var kind: DeviceKind {
        DeviceKind.detect(tags: config["tag.ids"] ?? config["tag.id"] ?? "", deviceName: deviceName,
                          width: width, height: height, density: density)
    }

    var deviceLabel: String {
        if let profile = DeviceProfile.all.first(where: { $0.id == deviceName }) { return profile.name }
        if deviceName.isEmpty { return "\(width)×\(height)" }
        return deviceName.replacingOccurrences(of: "_", with: " ").capitalized
    }

    var configURL: URL { path.appendingPathComponent("config.ini") }
    var logURL: URL { SDKPaths.logsDir.appendingPathComponent("\(id).log") }
}

struct RunningInfo: Hashable, Sendable {
    var pid: Int32
    var serial: String?     // p. ej. "emulator-5554"
    var booted: Bool
}

enum RunState: Equatable {
    case stopped, starting, booting, running, restarting, stopping

    var label: String {
        switch self {
        case .stopped: "Detenido"
        case .starting: "Iniciando…"
        case .booting: "Arrancando Android…"
        case .running: "En ejecución"
        case .restarting: "Reiniciando…"
        case .stopping: "Deteniendo…"
        }
    }

    var isActive: Bool { self != .stopped }
}

struct SystemImage: Identifiable, Hashable, Sendable {
    var id: String { relativePath }
    let relativePath: String   // "system-images/android-37.1/google_apis_playstore_ps16k/arm64-v8a/"
    let platformDir: String    // "android-37.1"
    let api: String            // "37.1"
    let tagIds: [String]
    let tagDisplays: [String]
    let abi: String

    var playStore: Bool { tagIds.contains { $0.contains("playstore") } }
    var supportedOnHost: Bool {
        #if arch(arm64)
        return abi.hasPrefix("arm64")
        #else
        return abi.hasPrefix("x86")
        #endif
    }
    var cpuArch: String {
        switch abi {
        case "arm64-v8a": "arm64"
        case "armeabi-v7a": "arm"
        case "x86": "x86"
        default: "x86_64"
        }
    }
    var flavor: String {
        if playStore { return "Google Play" }
        if tagIds.contains(where: { $0.hasPrefix("google_apis") }) { return "Google APIs" }
        return tagDisplays.first ?? "AOSP"
    }
    var label: String {
        let pageSize = tagIds.contains("page_size_16kb") ? " · 16 KB" : ""
        return "\(Android.name(api: api)) (API \(api)) · \(flavor)\(pageSize)"
    }
    var shortLabel: String { "\(Android.name(api: api)) · API \(api)" }
    var kind: DeviceKind {
        DeviceKind.detect(tags: tagIds.joined(separator: ","), deviceName: "", width: 0, height: 0, density: 0)
    }
}

struct DeviceProfile: Identifiable, Hashable, Sendable {
    let id: String          // hw.device.name
    let name: String
    let manufacturer: String
    var width: Int
    var height: Int
    var density: Int
    let skin: String?
    let kind: DeviceKind

    static let custom = DeviceProfile(id: "custom", name: "Personalizado", manufacturer: "Generic",
                                      width: 1080, height: 2400, density: 420, skin: nil, kind: .phone)

    static let all: [DeviceProfile] = [
        .init(id: "medium_phone", name: "Medium Phone", manufacturer: "Generic", width: 1080, height: 2400, density: 420, skin: nil, kind: .phone),
        .init(id: "small_phone", name: "Small Phone", manufacturer: "Generic", width: 720, height: 1280, density: 320, skin: nil, kind: .phone),
        .init(id: "pixel_10", name: "Pixel 10", manufacturer: "Google", width: 1080, height: 2424, density: 420, skin: "pixel_10", kind: .phone),
        .init(id: "pixel_10_pro", name: "Pixel 10 Pro", manufacturer: "Google", width: 1280, height: 2856, density: 480, skin: "pixel_10_pro", kind: .phone),
        .init(id: "pixel_10_pro_xl", name: "Pixel 10 Pro XL", manufacturer: "Google", width: 1344, height: 2992, density: 480, skin: "pixel_10_pro_xl", kind: .phone),
        .init(id: "pixel_10a", name: "Pixel 10a", manufacturer: "Google", width: 1080, height: 2424, density: 420, skin: "pixel_10a", kind: .phone),
        .init(id: "pixel_9", name: "Pixel 9", manufacturer: "Google", width: 1080, height: 2424, density: 420, skin: "pixel_9", kind: .phone),
        .init(id: "pixel_9_pro", name: "Pixel 9 Pro", manufacturer: "Google", width: 1280, height: 2856, density: 480, skin: "pixel_9_pro", kind: .phone),
        .init(id: "pixel_9_pro_xl", name: "Pixel 9 Pro XL", manufacturer: "Google", width: 1344, height: 2992, density: 480, skin: "pixel_9_pro_xl", kind: .phone),
        .init(id: "pixel_9a", name: "Pixel 9a", manufacturer: "Google", width: 1080, height: 2424, density: 420, skin: "pixel_9a", kind: .phone),
        .init(id: "pixel_8", name: "Pixel 8", manufacturer: "Google", width: 1080, height: 2400, density: 420, skin: "pixel_8", kind: .phone),
        .init(id: "pixel_8_pro", name: "Pixel 8 Pro", manufacturer: "Google", width: 1344, height: 2992, density: 480, skin: "pixel_8_pro", kind: .phone),
        .init(id: "pixel_8a", name: "Pixel 8a", manufacturer: "Google", width: 1080, height: 2400, density: 420, skin: "pixel_8a", kind: .phone),
        .init(id: "pixel_7", name: "Pixel 7", manufacturer: "Google", width: 1080, height: 2400, density: 420, skin: "pixel_7", kind: .phone),
        .init(id: "pixel_7_pro", name: "Pixel 7 Pro", manufacturer: "Google", width: 1440, height: 3120, density: 560, skin: "pixel_7_pro", kind: .phone),
        .init(id: "pixel_7a", name: "Pixel 7a", manufacturer: "Google", width: 1080, height: 2400, density: 420, skin: "pixel_7a", kind: .phone),
        .init(id: "pixel_6", name: "Pixel 6", manufacturer: "Google", width: 1080, height: 2400, density: 420, skin: "pixel_6", kind: .phone),
        .init(id: "pixel_6_pro", name: "Pixel 6 Pro", manufacturer: "Google", width: 1440, height: 3120, density: 560, skin: "pixel_6_pro", kind: .phone),
        .init(id: "medium_tablet", name: "Medium Tablet", manufacturer: "Generic", width: 2560, height: 1600, density: 320, skin: nil, kind: .tablet),
        .init(id: "pixel_tablet", name: "Pixel Tablet", manufacturer: "Google", width: 2560, height: 1600, density: 320, skin: "pixel_tablet", kind: .tablet),
    ]
}
