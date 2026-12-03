import SwiftUI

@main
struct AVDToolboxApp: App {
    @StateObject private var store = AVDStore()

    var body: some Scene {
        MenuBarExtra {
            RootView()
                .environmentObject(store)
                .frame(width: 380, height: 540)
        } label: {
            MenuBarLabel(store: store)
        }
        .menuBarExtraStyle(.window)
    }
}

struct MenuBarLabel: View {
    @ObservedObject var store: AVDStore

    var body: some View {
        let count = store.runningCount
        HStack(spacing: 3) {
            Image(systemName: count > 0 ? "iphone.radiowaves.left.and.right" : "iphone")
            if count > 0 { Text("\(count)") }
        }
    }
}

enum Route: Equatable {
    case list
    case create
    case edit(AVD)
    case settings
}

struct RootView: View {
    @EnvironmentObject var store: AVDStore
    @State private var route: Route = .list

    var body: some View {
        VStack(spacing: 0) {
            switch route {
            case .list: DeviceListView(route: $route)
            case .create: CreateDeviceView(route: $route)
            case .edit(let avd): EditDeviceView(avd: avd, route: $route)
            case .settings: SettingsView(route: $route)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .animation(.easeInOut(duration: 0.15), value: route)
    }
}
