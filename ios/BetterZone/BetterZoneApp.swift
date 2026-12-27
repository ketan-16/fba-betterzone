import SwiftUI

enum SettingsKey {
    static let zoneLimits = "zoneLimits"
    static let voice = "voice"
    static let headphonesOnly = "headphonesOnly"
    static let holdSeconds = "holdSeconds"
    static let liveActivity = "liveActivity"
    static let keepAwake = "keepAwake"
    static let haptics = "haptics"

    static let defaults: [String: Any] = [
        voice: true, headphonesOnly: true, holdSeconds: 5,
        liveActivity: true, keepAwake: true, haptics: true
    ]
}

@main
struct BetterZoneApp: App {
    @StateObject private var hr: HeartRateManager
    @Environment(\.scenePhase) private var scenePhase

    init() {
        UserDefaults.standard.register(defaults: SettingsKey.defaults)
        _hr = StateObject(wrappedValue: HeartRateManager())
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
                .environmentObject(hr)
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { hr.appBecameActive() }
        }
    }
}
