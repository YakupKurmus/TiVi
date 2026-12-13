// swift-tools-version:5.7
import PackageDescription

let package = Package(
    name: "TiViVLCKit",
    platforms: [
        .iOS(.v15)
    ],
    products: [
        .library(
            name: "TiViVLCKit",
            targets: ["TiViVLCKit"]
        )
    ],
    targets: [
        .target(
            name: "TiViVLCKit",
            dependencies: [
                .target(name: "MobileVLCKit")
            ],
            linkerSettings: [
                .linkedFramework("QuartzCore"),
                .linkedFramework("CoreText"),
                .linkedFramework("AVFoundation"),
                .linkedFramework("Security"),
                .linkedFramework("CFNetwork"),
                .linkedFramework("AudioToolbox"),
                .linkedFramework("OpenGLES"),
                .linkedFramework("CoreGraphics"),
                .linkedFramework("VideoToolbox"),
                .linkedFramework("CoreMedia"),
                .linkedLibrary("c++"),
                .linkedLibrary("xml2"),
                .linkedLibrary("z"),
                .linkedLibrary("bz2"),
                .linkedLibrary("iconv")
            ]
        ),
        .binaryTarget(
            name: "MobileVLCKit",
            url: "https://github.com/rsalesas/VLCKit/releases/download/3.6.4/MobileVLCKit.xcframework.zip",
            checksum: "8c47c9c819a6a055828affa1d82e42cf19df986023470dad825e6d69d8af90d8"
        )
    ]
)
