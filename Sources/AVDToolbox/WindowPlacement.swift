import AppKit
import ApplicationServices

/// Recuerda en qué pantalla y posición estaba la ventana de cada emulador y la restaura al abrirlo.
///
/// El emulador no conserva bien su posición con varios monitores (sobre todo si están a la izquierda
/// o encima del principal, con coordenadas negativas): siempre vuelve a la pantalla principal.
/// - Leer la posición: CGWindowList (no requiere permisos).
/// - Mover la ventana: API de accesibilidad (requiere permiso de Accesibilidad).
@MainActor
final class WindowPlacement {
    struct Saved: Codable, Equatable {
        var x: Double
        var y: Double
        var width: Double
        var height: Double
        var screen: String?
    }

    private let defaultsKey = "windowPositions"
    private var saved: [String: Saved]
    /// Emuladores ya gestionados. Si `baseline` no es nil, la restauración no se pudo hacer y solo
    /// guardamos cuando el usuario mueve la ventana (para no pisar la posición recordada).
    private struct Tracked { let pid: Int32; var protect: Bool; var baseline: CGRect?; var since = Date() }
    private var tracked: [String: Tracked] = [:]
    /// Se llama cuando hay una posición que restaurar pero falta el permiso de Accesibilidad.
    var onNeedsAccessibility: (() -> Void)?
    /// pid en proceso de restauración (no guardar mientras tanto).
    private var restoring: Set<Int32> = []

    var enabled: Bool {
        get { UserDefaults.standard.object(forKey: "rememberWindowPositions") as? Bool ?? true }
        set { UserDefaults.standard.set(newValue, forKey: "rememberWindowPositions") }
    }

    init() {
        if let data = UserDefaults.standard.data(forKey: defaultsKey),
           let dict = try? JSONDecoder().decode([String: Saved].self, from: data) {
            saved = dict
        } else {
            saved = [:]
        }
    }

    static var isTrusted: Bool { AXIsProcessTrusted() }

    static func requestTrust() {
        let key = kAXTrustedCheckOptionPrompt.takeUnretainedValue() as String
        _ = AXIsProcessTrustedWithOptions([key: true] as CFDictionary)
    }

    static func openAccessibilitySettings() {
        if let url = URL(string: "x-apple.systempreferences:com.apple.preference.security?Privacy_Accessibility") {
            NSWorkspace.shared.open(url)
        }
    }

    func hasSaved(_ avdID: String) -> Bool { saved[avdID] != nil }

    func forget(_ avdID: String) {
        saved[avdID] = nil
        persist()
    }

    /// Se llama en cada refresco con los emuladores en ejecución.
    func update(running: [String: RunningInfo]) {
        guard enabled else { return }
        tracked = tracked.filter { running[$0.key]?.pid == $0.value.pid }

        for (avd, info) in running {
            if var t = tracked[avd], t.pid == info.pid {
                // Ya gestionado: guardamos la posición actual si cambió.
                guard let frame = Self.mainWindowFrame(pid: info.pid) else { continue }
                if t.protect {
                    // Primera posición vista: es donde la puso el emulador, no el usuario.
                    guard let baseline = t.baseline else {
                        t.baseline = frame; t.since = Date(); tracked[avd] = t; continue
                    }
                    if baseline.origin == frame.origin { continue }
                    // El emulador se recoloca solo al arrancar: esos movimientos no cuentan.
                    if Date().timeIntervalSince(t.since) < 6 { t.baseline = frame; tracked[avd] = t; continue }
                    t.protect = false
                    tracked[avd] = t
                }
                let s = Saved(x: frame.minX, y: frame.minY, width: frame.width, height: frame.height,
                              screen: Self.screenName(containing: frame))
                if saved[avd] != s { saved[avd] = s; persist() }
            } else if !restoring.contains(info.pid) {
                restoring.insert(info.pid)
                Task { await self.restore(avd: avd, pid: info.pid) }
            }
        }
    }

    private func restore(avd: String, pid: Int32) async {
        var restored = false
        defer {
            restoring.remove(pid)
            // Si no se restauró, tomamos la posición actual como referencia para no sobrescribir lo guardado.
            let protect = !restored && saved[avd] != nil
            tracked[avd] = Tracked(pid: pid, protect: protect, baseline: protect ? Self.mainWindowFrame(pid: pid) : nil)
        }
        guard let target = saved[avd] else { return }
        let targetRect = CGRect(x: target.x, y: target.y, width: target.width, height: target.height)
        guard Self.isVisibleOnSomeScreen(targetRect) else { return }
        guard Self.isTrusted else { onNeedsAccessibility?(); return }

        // Esperar a que aparezca la ventana (hasta ~90 s: el arranque puede tardar).
        var appeared = false
        for _ in 0..<360 {
            if Self.mainWindowFrame(pid: pid) != nil { appeared = true; break }
            if kill(pid, 0) != 0 { return }
            try? await Task.sleep(for: .milliseconds(250))
        }
        guard appeared else { return }

        // El emulador se recoloca él mismo justo después de mostrarse: reintentamos hasta que se quede.
        try? await Task.sleep(for: .milliseconds(600))
        for _ in 0..<5 {
            Self.move(pid: pid, to: CGPoint(x: target.x, y: target.y))
            try? await Task.sleep(for: .milliseconds(700))
            if let now = Self.mainWindowFrame(pid: pid),
               abs(now.minX - target.x) < 4, abs(now.minY - target.y) < 4 { restored = true; return }
        }
    }

    private func persist() {
        if let data = try? JSONEncoder().encode(saved) {
            UserDefaults.standard.set(data, forKey: defaultsKey)
        }
    }

    // MARK: Ventanas

    /// Marco (coordenadas globales, origen arriba-izquierda) de la ventana principal del proceso.
    static func mainWindowFrame(pid: Int32) -> CGRect? {
        guard let list = CGWindowListCopyWindowInfo([.optionOnScreenOnly, .excludeDesktopElements],
                                                    kCGNullWindowID) as? [[String: Any]] else { return nil }
        var best: CGRect?
        for info in list {
            guard (info[kCGWindowOwnerPID as String] as? Int32) == pid,
                  (info[kCGWindowLayer as String] as? Int) == 0,
                  let boundsDict = info[kCGWindowBounds as String] as? NSDictionary,
                  let rect = CGRect(dictionaryRepresentation: boundsDict),
                  rect.width > 120, rect.height > 120 else { continue }
            if best == nil || rect.width * rect.height > best!.width * best!.height { best = rect }
        }
        return best
    }

    /// Mueve la ventana más grande del proceso usando Accesibilidad.
    static func move(pid: Int32, to point: CGPoint) {
        let app = AXUIElementCreateApplication(pid)
        var value: CFTypeRef?
        guard AXUIElementCopyAttributeValue(app, kAXWindowsAttribute as CFString, &value) == .success,
              let windows = value as? [AXUIElement] else { return }

        var best: (AXUIElement, CGFloat)?
        for window in windows {
            var sizeRef: CFTypeRef?
            var size = CGSize.zero
            if AXUIElementCopyAttributeValue(window, kAXSizeAttribute as CFString, &sizeRef) == .success,
               let sizeRef, CFGetTypeID(sizeRef) == AXValueGetTypeID() {
                AXValueGetValue(sizeRef as! AXValue, .cgSize, &size)
            }
            let area = size.width * size.height
            if best == nil || area > best!.1 { best = (window, area) }
        }
        guard let window = best?.0 else { return }
        var origin = point
        if let axValue = AXValueCreate(.cgPoint, &origin) {
            AXUIElementSetAttributeValue(window, kAXPositionAttribute as CFString, axValue)
        }
    }

    // MARK: Pantallas

    /// Convierte un rect de coordenadas CG (arriba-izquierda) a coordenadas Cocoa (abajo-izquierda).
    private static func cocoaRect(_ r: CGRect) -> CGRect {
        let mainHeight = NSScreen.screens.first?.frame.height ?? 0
        return CGRect(x: r.minX, y: mainHeight - r.maxY, width: r.width, height: r.height)
    }

    static func isVisibleOnSomeScreen(_ r: CGRect) -> Bool {
        let rect = cocoaRect(r)
        // Al menos la barra superior de la ventana debe quedar dentro de alguna pantalla.
        let top = CGRect(x: rect.minX, y: rect.maxY - 40, width: rect.width, height: 40)
        return NSScreen.screens.contains { $0.frame.intersection(top).width >= 80 }
    }

    static func screenName(containing r: CGRect) -> String? {
        let rect = cocoaRect(r)
        return NSScreen.screens.max { a, b in
            a.frame.intersection(rect).width * a.frame.intersection(rect).height <
            b.frame.intersection(rect).width * b.frame.intersection(rect).height
        }?.localizedName
    }
}
