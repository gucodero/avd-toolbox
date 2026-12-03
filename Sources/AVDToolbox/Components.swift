import SwiftUI

struct IconButton: View {
    let symbol: String
    let help: String
    var size: CGFloat = 26
    var tint: Color = .primary
    let action: () -> Void
    @State private var hovering = false

    var body: some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(tint)
                .frame(width: size, height: size)
                .background(Circle().fill(Color.primary.opacity(hovering ? 0.1 : 0)))
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .help(help)
        .onHover { hovering = $0 }
    }
}

/// Botón redondo principal (Iniciar / Detener).
struct RoundActionButton: View {
    let symbol: String
    let help: String
    let color: Color
    let action: () -> Void
    @State private var hovering = false

    var body: some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: 11, weight: .bold))
                .foregroundStyle(.white)
                .frame(width: 28, height: 28)
                .background(Circle().fill(color.opacity(hovering ? 1 : 0.85)))
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .help(help)
        .onHover { hovering = $0 }
    }
}

struct StatusDot: View {
    let state: RunState
    @State private var pulse = false

    var color: Color {
        switch state {
        case .running: .green
        case .starting, .booting, .restarting: .orange
        case .stopping: .gray
        case .stopped: .secondary.opacity(0.4)
        }
    }

    var transient: Bool { [.starting, .booting, .restarting, .stopping].contains(state) }

    var body: some View {
        Circle()
            .fill(color)
            .frame(width: 7, height: 7)
            .opacity(transient && pulse ? 0.3 : 1)
            .onAppear { pulse = false }
            .onChange(of: transient, initial: true) { _, isTransient in
                if isTransient {
                    withAnimation(.easeInOut(duration: 0.7).repeatForever()) { pulse = true }
                } else {
                    withAnimation(.default) { pulse = false }
                }
            }
    }
}

struct DeviceIcon: View {
    let kind: DeviceKind
    let active: Bool

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: 9, style: .continuous)
                .fill(active
                      ? LinearGradient(colors: [Color(red: 0.24, green: 0.86, blue: 0.52), Color(red: 0.05, green: 0.62, blue: 0.42)], startPoint: .topLeading, endPoint: .bottomTrailing)
                      : LinearGradient(colors: [Color.primary.opacity(0.12), Color.primary.opacity(0.07)], startPoint: .topLeading, endPoint: .bottomTrailing))
            Image(systemName: kind.symbol)
                .font(.system(size: 16, weight: .medium))
                .foregroundStyle(active ? Color.white : Color.primary.opacity(0.75))
        }
        .frame(width: 36, height: 36)
    }
}

struct PanelHeader<Trailing: View>: View {
    let title: String
    var onBack: (() -> Void)?
    @ViewBuilder var trailing: Trailing

    var body: some View {
        HStack(spacing: 6) {
            if let onBack {
                IconButton(symbol: "chevron.left", help: "Volver", action: onBack)
            }
            Text(title).font(.system(size: 14, weight: .semibold))
            Spacer()
            trailing
        }
        .padding(.horizontal, 12)
        .padding(.top, 10)
        .padding(.bottom, 8)
    }
}

extension PanelHeader where Trailing == EmptyView {
    init(title: String, onBack: (() -> Void)? = nil) {
        self.init(title: title, onBack: onBack) { EmptyView() }
    }
}

struct BannerView: View {
    let banner: Banner
    let onClose: () -> Void

    var body: some View {
        HStack(alignment: .top, spacing: 8) {
            Image(systemName: banner.kind == .error ? "exclamationmark.triangle.fill" : "checkmark.circle.fill")
                .foregroundStyle(banner.kind == .error ? .orange : .green)
            Text(banner.text)
                .font(.caption)
                .fixedSize(horizontal: false, vertical: true)
                .textSelection(.enabled)
            Spacer(minLength: 0)
            Button(action: onClose) { Image(systemName: "xmark").font(.system(size: 9, weight: .bold)) }
                .buttonStyle(.plain)
                .foregroundStyle(.secondary)
        }
        .padding(8)
        .background(RoundedRectangle(cornerRadius: 8).fill(Color.primary.opacity(0.06)))
        .padding(.horizontal, 10)
        .padding(.bottom, 6)
    }
}

extension Int64 {
    var byteString: String { ByteCountFormatter.string(fromByteCount: self, countStyle: .file) }
}
