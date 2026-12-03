import SwiftUI

struct DeviceListView: View {
    @EnvironmentObject var store: AVDStore
    @Binding var route: Route

    private var sorted: [AVD] {
        store.avds.sorted { a, b in
            let ra = store.state(of: a).isActive, rb = store.state(of: b).isActive
            if ra != rb { return ra }
            return a.displayName.localizedCaseInsensitiveCompare(b.displayName) == .orderedAscending
        }
    }

    var body: some View {
        VStack(spacing: 0) {
            PanelHeader(title: "Emuladores Android") {
                IconButton(symbol: "plus", help: "Nuevo dispositivo") { route = .create }
                IconButton(symbol: "arrow.clockwise", help: "Actualizar") { store.refresh() }
                Menu {
                    Button("Ajustes…") { route = .settings }
                    Button("Abrir carpeta de AVDs") { store.openAVDFolder() }
                    Divider()
                    Button("Salir de AVD Toolbox") { NSApp.terminate(nil) }
                } label: {
                    Image(systemName: "gearshape").font(.system(size: 13, weight: .medium))
                }
                .menuStyle(.borderlessButton)
                .menuIndicator(.hidden)
                .fixedSize()
                .padding(.horizontal, 4)
            }

            if let banner = store.banner {
                BannerView(banner: banner) { store.banner = nil }
            }
            if store.needsAccessibility {
                AccessibilityBanner { store.needsAccessibility = false }
            }

            Divider().opacity(0.5)

            if !store.paths.hasEmulator {
                emptyState(symbol: "exclamationmark.triangle",
                           title: "No se encontró el Android SDK",
                           text: "Indica la ruta del SDK (la carpeta que contiene “emulator” y “platform-tools”).",
                           button: "Abrir ajustes") { route = .settings }
            } else if store.loaded && store.avds.isEmpty {
                emptyState(symbol: "iphone.badge.plus",
                           title: "No hay dispositivos",
                           text: "Crea tu primer dispositivo virtual.",
                           button: "Nuevo dispositivo") { route = .create }
            } else {
                ScrollView {
                    LazyVStack(spacing: 2) {
                        ForEach(sorted) { avd in
                            DeviceRow(avd: avd, route: $route)
                        }
                    }
                    .padding(6)
                }
                .frame(maxHeight: .infinity)
            }

            Divider().opacity(0.5)
            footer
        }
    }

    private var footer: some View {
        HStack {
            let running = store.runningCount
            Text("\(store.avds.count) dispositivo\(store.avds.count == 1 ? "" : "s")" +
                 (running > 0 ? " · \(running) en ejecución" : ""))
                .font(.caption)
                .foregroundStyle(.secondary)
            Spacer()
            Button("Salir") { NSApp.terminate(nil) }
                .buttonStyle(.plain)
                .font(.caption)
                .foregroundStyle(.secondary)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 8)
    }

    private func emptyState(symbol: String, title: String, text: String, button: String,
                            action: @escaping () -> Void) -> some View {
        VStack(spacing: 8) {
            Image(systemName: symbol).font(.system(size: 28)).foregroundStyle(.secondary)
            Text(title).font(.headline)
            Text(text).font(.caption).foregroundStyle(.secondary).multilineTextAlignment(.center)
            Button(button, action: action).controlSize(.small).padding(.top, 4)
        }
        .padding(24)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

struct AccessibilityBanner: View {
    let onClose: () -> Void

    var body: some View {
        HStack(alignment: .top, spacing: 8) {
            Image(systemName: "macwindow.on.rectangle").foregroundStyle(.blue)
            VStack(alignment: .leading, spacing: 6) {
                Text("Para devolver cada emulador a su pantalla y posición, AVD Toolbox necesita permiso de Accesibilidad.")
                    .font(.caption)
                    .fixedSize(horizontal: false, vertical: true)
                Button("Conceder acceso…") {
                    WindowPlacement.requestTrust()
                    WindowPlacement.openAccessibilitySettings()
                }
                .controlSize(.small)
            }
            Spacer(minLength: 0)
            Button(action: onClose) { Image(systemName: "xmark").font(.system(size: 9, weight: .bold)) }
                .buttonStyle(.plain)
                .foregroundStyle(.secondary)
        }
        .padding(8)
        .background(RoundedRectangle(cornerRadius: 8).fill(Color.blue.opacity(0.08)))
        .padding(.horizontal, 10)
        .padding(.bottom, 6)
    }
}

struct DeviceRow: View {
    @EnvironmentObject var store: AVDStore
    let avd: AVD
    @Binding var route: Route
    @State private var hovering = false
    @State private var confirm: Confirm?

    enum Confirm { case delete, wipe }

    var body: some View {
        let state = store.state(of: avd)
        Group {
            if let confirm {
                confirmation(confirm)
            } else {
                HStack(spacing: 10) {
                    DeviceIcon(kind: avd.kind, active: state == .running)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(avd.displayName)
                            .font(.system(size: 13, weight: .semibold))
                            .lineLimit(1)
                        Text("\(avd.androidName) · API \(avd.apiLevel) · \(avd.deviceLabel)")
                            .font(.system(size: 11))
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                        HStack(spacing: 5) {
                            StatusDot(state: state)
                            Text(statusText(state))
                                .font(.system(size: 11))
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                        }
                    }
                    Spacer(minLength: 4)
                    actions(state)
                }
            }
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 7)
        .background(RoundedRectangle(cornerRadius: 9, style: .continuous)
            .fill(Color.primary.opacity(hovering || confirm != nil ? 0.06 : 0)))
        .contentShape(Rectangle())
        .onHover { hovering = $0 }
        .onTapGesture(count: 2) { if state == .stopped { store.launch(avd) } }
        .contextMenu { menuItems(state) }
    }

    private func statusText(_ state: RunState) -> String {
        switch state {
        case .stopped:
            return avd.sizeOnDisk > 0 ? "Detenido · \(avd.sizeOnDisk.byteString)" : "Detenido"
        case .running, .booting:
            if let serial = store.running[avd.id]?.serial { return "\(state.label) · \(serial)" }
            return state.label
        default:
            return state.label
        }
    }

    @ViewBuilder
    private func actions(_ state: RunState) -> some View {
        HStack(spacing: 4) {
            switch state {
            case .stopped:
                RoundActionButton(symbol: "play.fill", help: "Iniciar", color: .green) { store.launch(avd) }
            case .running, .booting:
                IconButton(symbol: "arrow.counterclockwise", help: "Reiniciar") { store.restart(avd) }
                RoundActionButton(symbol: "stop.fill", help: "Detener", color: .red) { store.stop(avd) }
            case .starting, .restarting, .stopping:
                ProgressView().controlSize(.small).frame(width: 28, height: 28)
            }
            Menu { menuItems(state) } label: {
                Image(systemName: "ellipsis")
                    .font(.system(size: 13, weight: .semibold))
                    .frame(width: 22, height: 26)
                    .contentShape(Rectangle())
            }
            .menuStyle(.borderlessButton)
            .menuIndicator(.hidden)
            .fixedSize()
        }
    }

    @ViewBuilder
    private func menuItems(_ state: RunState) -> some View {
        if state == .stopped {
            Button("Iniciar") { store.launch(avd) }
            Button("Arranque en frío") { store.launch(avd, mode: .coldBoot) }
            Button("Iniciar sin ventana") { store.launch(avd, mode: .headless) }
            Divider()
            Button("Editar…") { route = .edit(avd) }
            Button("Borrar datos…") { confirm = .wipe }
        } else {
            Button("Reiniciar Android") { store.restart(avd) }
            Button("Reinicio en frío") { store.coldRestart(avd) }
            Button("Detener") { store.stop(avd) }
            Button("Forzar detención") { store.stop(avd, force: true) }
        }
        Divider()
        Button("Mostrar en Finder") { store.revealInFinder(avd) }
        Button("Ver registro del emulador") { store.openLog(avd) }
        if state == .stopped {
            Divider()
            Button("Eliminar…", role: .destructive) { confirm = .delete }
        }
    }

    private func confirmation(_ kind: Confirm) -> some View {
        HStack(spacing: 10) {
            Image(systemName: kind == .delete ? "trash" : "eraser")
                .font(.system(size: 16))
                .foregroundStyle(.red)
                .frame(width: 36, height: 36)
            VStack(alignment: .leading, spacing: 2) {
                Text(kind == .delete ? "¿Eliminar “\(avd.displayName)”?" : "¿Borrar datos de “\(avd.displayName)”?")
                    .font(.system(size: 12, weight: .semibold))
                    .lineLimit(1)
                Text(kind == .delete ? "Se borrará el dispositivo y todo su contenido."
                                     : "Volverá al estado de fábrica (apps, datos y snapshots).")
                    .font(.system(size: 11))
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 4)
            Button("Cancelar") { confirm = nil }.controlSize(.small)
            Button(kind == .delete ? "Eliminar" : "Borrar") {
                if kind == .delete { store.delete(avd) } else { store.wipeData(avd) }
                confirm = nil
            }
            .controlSize(.small)
            .tint(.red)
            .buttonStyle(.borderedProminent)
        }
    }
}
