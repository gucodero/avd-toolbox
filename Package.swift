// swift-tools-version:5.9
import PackageDescription

let package = Package(
    name: "AVDToolbox",
    platforms: [.macOS(.v14)],
    targets: [
        .executableTarget(name: "AVDToolbox", path: "Sources/AVDToolbox")
    ]
)
