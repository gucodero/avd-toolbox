import Combine
import SwiftUI

private let ramOptions = [1024, 1536, 2048, 3072, 4096, 6144, 8192, 12288, 16384]
private let storageOptions = [2, 4, 6, 8, 16, 32, 64, 128]
private let hostCores = ProcessInfo.processInfo.activeProcessorCount

private func ramLabel(_ mb: Int) -> String {
    mb % 1024 == 0 ? "\(mb / 1024) GB" : String(format: "%.1f GB", Double(mb) / 1024)
}

// MARK: - Crear

struct CreateDeviceView: View {
    @EnvironmentObject var store: AVDStore
    @Binding var route: Route

    @State private var name = ""
    @State private var nameEdited = false
    @State private var profileID = "pixel_9"
    @State private var imageID = ""
    @State private var ramMB = 2048
    @State private var storageGB = 8
    @State private var cores = 4
    @State private var showFrame = true
    @State private var launchAfter = true
    @State private var customWidth = 1080
    @State private var customHeight = 2400
    @State private var customDensity = 420

    private var usableImages: [SystemImage] { store.images.filter(\.supportedOnHost) }
    private var image: SystemImage? { usableImages.first { $0.id == imageID } ?? usableImages.first }

    private var profile: DeviceProfile {
        if profileID == DeviceProfile.custom.id {
            var p = DeviceProfile.custom
            p.width = customWidth; p.height = customHeight; p.density = customDensity
            return p
        }
        return DeviceProfile.all.first { $0.id == profileID } ?? DeviceProfile.all[0]
    }

    private var skinAvailable: Bool {
        guard let skin = profile.skin else { return false }
        return FileManager.default.fileExists(atPath: store.paths.skins.appendingPathComponent("\(skin)/layout").path)
    }

    private var suggestedName: String {
        guard let image else { return profile.name }
        return "\(profile.name) API \(image.api)"
    }

    var body: some View {
        VStack(spacing: 0) {
            PanelHeader(title: "Nuevo dispositivo", onBack: { route = .list })
            Divider().opacity(0.5)

            if usableImages.isEmpty {
                VStack(spacing: 8) {
                    Image(systemName: "shippingbox").font(.system(size: 28)).foregroundStyle(.secondary)
                    Text("No hay imágenes de sistema instaladas").font(.headline)
                    Text("Descarga una system image (\(hostArch)) con Android Studio o sdkmanager y vuelve a intentarlo.")
                        .font(.caption).foregroundStyle(.secondary).multilineTextAlignment(.center)
                }
                .padding(24)
                .frame(maxHeight: .infinity)
            } else {
                Form {
                    Section {
                        TextField("Nombre", text: Binding(
                            get: { nameEdited ? name : suggestedName },
                            set: { name = $0; nameEdited = true }))
                        Picker("Dispositivo", selection: $profileID) {
                            ForEach(DeviceProfile.all) { p in
                                Text("\(p.name)  ·  \(p.width)×\(p.height)").tag(p.id)
                            }
                            Divider()
                            Text("Personalizado…").tag(DeviceProfile.custom.id)
                        }
                        if profileID == DeviceProfile.custom.id {
                            HStack {
                                TextField("Ancho", value: $customWidth, format: .number.grouping(.never))
                                Text("×").foregroundStyle(.secondary)
                                TextField("Alto", value: $customHeight, format: .number.grouping(.never))
                                TextField("DPI", value: $customDensity, format: .number.grouping(.never))
                                    .frame(width: 70)
                            }
                            .labelsHidden()
                        }
                        Picker("Sistema", selection: Binding(get: { image?.id ?? "" }, set: { imageID = $0 })) {
                            ForEach(usableImages) { img in
                                Text(img.label).tag(img.id)
                            }
                        }
                    }
                    Section("Hardware") {
                        Picker("Memoria RAM", selection: $ramMB) {
                            ForEach(ramOptions, id: \.self) { Text(ramLabel($0)).tag($0) }
                        }
                        Picker("Almacenamiento", selection: $storageGB) {
                            ForEach(storageOptions, id: \.self) { Text("\($0) GB").tag($0) }
                        }
                        Stepper("Núcleos de CPU: \(cores)", value: $cores, in: 1...max(1, min(hostCores, 16)))
                        Toggle("Mostrar marco del dispositivo", isOn: $showFrame)
                            .disabled(!skinAvailable)
                    }
                    Section {
                        Toggle("Iniciar al crear", isOn: $launchAfter)
                    }
                }
                .formStyle(.grouped)
                .scrollContentBackground(.hidden)
                .frame(maxHeight: .infinity)

                Divider().opacity(0.5)
                HStack {
                    if let image, image.playStore {
                        Label("Google Play", systemImage: "play.circle").font(.caption).foregroundStyle(.secondary)
                    }
                    Spacer()
                    Button("Cancelar") { route = .list }
                    Button("Crear") { create() }
                        .keyboardShortcut(.defaultAction)
                        .disabled(image == nil || finalName.isEmpty)
                }
                .padding(12)
            }
        }
        .onChange(of: profileID) { _, _ in
            if profile.kind == .tablet && ramMB < 3072 { ramMB = 4096 }
        }
    }

    private var finalName: String {
        (nameEdited ? name : suggestedName).trimmingCharacters(in: .whitespaces)
    }

    private var hostArch: String {
        #if arch(arm64)
        "arm64-v8a"
        #else
        "x86_64"
        #endif
    }

    private func create() {
        guard let image else { return }
        let spec = NewAVDSpec(name: finalName, profile: profile, image: image, ramMB: ramMB,
                              storageGB: storageGB, cores: cores, showFrame: showFrame && skinAvailable)
        if store.create(spec, launchAfter: launchAfter) { route = .list }
    }
}

// MARK: - Editar

struct EditDeviceView: View {
    @EnvironmentObject var store: AVDStore
    let avd: AVD
    @Binding var route: Route

    @State private var name = ""
    @State private var ramMB = 2048
    @State private var storageGB = 6
    @State private var cores = 4
    @State private var showFrame = true

    var body: some View {
        VStack(spacing: 0) {
            PanelHeader(title: "Editar dispositivo", onBack: { route = .list })
            Divider().opacity(0.5)
            Form {
                Section {
                    TextField("Nombre", text: $name)
                    LabeledContent("Dispositivo", value: avd.deviceLabel)
                    LabeledContent("Sistema", value: "\(avd.androidName) · API \(avd.apiLevel)")
                    LabeledContent("ABI", value: avd.abi)
                    LabeledContent("Pantalla", value: "\(avd.width)×\(avd.height) · \(avd.density) dpi")
                    LabeledContent("ID", value: avd.id)
                }
                Section {
                    Picker("Memoria RAM", selection: $ramMB) {
                        ForEach(Array(Set(ramOptions + [avd.ramMB])).sorted(), id: \.self) { Text(ramLabel($0)).tag($0) }
                    }
                    Picker("Almacenamiento", selection: $storageGB) {
                        ForEach(Array(Set(storageOptions + [avd.storageGB])).sorted().filter { $0 >= avd.storageGB }, id: \.self) {
                            Text("\($0) GB").tag($0)
                        }
                    }
                    Stepper("Núcleos de CPU: \(cores)", value: $cores, in: 1...max(1, min(hostCores, 16)))
                    Toggle("Mostrar marco del dispositivo", isOn: $showFrame).disabled(!avd.hasSkin)
                } header: {
                    Text("Hardware")
                } footer: {
                    if storageGB != avd.storageGB {
                        Text("Si el nuevo almacenamiento no se aplica, usa “Borrar datos” o un arranque en frío.")
                            .font(.caption).foregroundStyle(.secondary)
                    }
                }
            }
            .formStyle(.grouped)
            .scrollContentBackground(.hidden)
            .frame(maxHeight: .infinity)

            Divider().opacity(0.5)
            HStack {
                Button("Mostrar en Finder") { store.revealInFinder(avd) }
                Spacer()
                Button("Cancelar") { route = .list }
                Button("Guardar") {
                    let edit = AVDEdit(displayName: name.trimmingCharacters(in: .whitespaces), ramMB: ramMB,
                                       storageGB: storageGB, cores: cores, showFrame: showFrame)
                    if store.update(avd, with: edit) { route = .list }
                }
                .keyboardShortcut(.defaultAction)
                .disabled(name.trimmingCharacters(in: .whitespaces).isEmpty || store.running[avd.id] != nil)
            }
            .padding(12)
        }
        .onAppear {
            name = avd.displayName
            ramMB = avd.ramMB
            storageGB = avd.storageGB
            cores = avd.cores
            showFrame = avd.showsFrame
        }
    }
}

// MARK: - Ajustes

struct SettingsView: View {
    @EnvironmentObject var store: AVDStore
    @Binding var route: Route
    @State private var path = ""
    @State private var trusted = WindowPlacement.isTrusted
    private let trustTimer = Timer.publish(every: 1.5, on: .main, in: .common).autoconnect()

    var body: some View {
        VStack(spacing: 0) {
            PanelHeader(title: "Ajustes", onBack: { route = .list })
            Divider().opacity(0.5)
            Form {
                Section("Android SDK") {
                    HStack {
                        TextField("Ruta", text: $path)
                            .labelsHidden()
                            .onSubmit { store.sdkPath = path }
                        Button("Elegir…", action: choose)
                    }
                    check("emulator", ok: store.paths.hasEmulator)
                    check("adb (platform-tools)", ok: store.paths.hasAdb)
                    check("\(store.images.count) imagen(es) de sistema", ok: !store.images.isEmpty)
                    LabeledContent("Carpeta de AVDs", value: store.paths.avdHome.path)
                }
                Section {
                    Toggle("Recordar pantalla y posición de los emuladores", isOn: Binding(
                        get: { store.placement.enabled },
                        set: { store.placement.enabled = $0; store.objectWillChange.send() }))
                    if store.placement.enabled {
                        HStack {
                            check(trusted ? "Permiso de Accesibilidad concedido" : "Falta permiso de Accesibilidad", ok: trusted)
                            Spacer()
                            if !trusted {
                                Button("Conceder…") {
                                    WindowPlacement.requestTrust()
                                    WindowPlacement.openAccessibilitySettings()
                                }
                                .controlSize(.small)
                            }
                        }
                    }
                } header: {
                    Text("Ventanas")
                } footer: {
                    Text("Al abrir un emulador se mueve a la pantalla y posición donde lo dejaste la última vez.")
                        .font(.caption).foregroundStyle(.secondary)
                }
                Section("General") {
                    Toggle("Abrir al iniciar sesión", isOn: Binding(
                        get: { store.launchAtLogin }, set: { store.launchAtLogin = $0 }))
                }
            }
            .formStyle(.grouped)
            .scrollContentBackground(.hidden)
            .frame(maxHeight: .infinity)

            Divider().opacity(0.5)
            HStack {
                Button("Detectar automáticamente") {
                    path = SDKPaths.defaultSDKPath
                    store.sdkPath = path
                }
                Spacer()
                Button("Listo") {
                    if path != store.sdkPath { store.sdkPath = path }
                    route = .list
                }
                .keyboardShortcut(.defaultAction)
            }
            .padding(12)
        }
        .onAppear { path = store.sdkPath }
        .onReceive(trustTimer) { _ in trusted = WindowPlacement.isTrusted }
    }

    private func check(_ text: String, ok: Bool) -> some View {
        Label {
            Text(text)
        } icon: {
            Image(systemName: ok ? "checkmark.circle.fill" : "xmark.circle.fill")
                .foregroundStyle(ok ? .green : .red)
        }
    }

    private func choose() {
        let panel = NSOpenPanel()
        panel.canChooseDirectories = true
        panel.canChooseFiles = false
        panel.directoryURL = URL(fileURLWithPath: path)
        panel.prompt = "Usar esta carpeta"
        NSApp.activate(ignoringOtherApps: true)
        if panel.runModal() == .OK, let url = panel.url {
            path = url.path
            store.sdkPath = url.path
        }
    }
}
