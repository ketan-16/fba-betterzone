import SwiftUI
import ActivityKit

// Shared between the app and the Lock Screen extension.

struct Zone {
    let number: Int
    let name: String
    let color: Color

    /// The four zones Google Health uses for the Fitbit Air.
    static let all: [Zone] = [
        Zone(number: 1, name: "Light", color: .blue),
        Zone(number: 2, name: "Moderate", color: .green),
        Zone(number: 3, name: "Vigorous", color: .orange),
        Zone(number: 4, name: "Peak", color: .red)
    ]

    /// 0 means "no zone yet".
    static func color(_ number: Int) -> Color { all.first { $0.number == number }?.color ?? .gray }
    static func name(_ number: Int) -> String { all.first { $0.number == number }?.name ?? "" }
}

/// Live Activity data (Lock Screen and Dynamic Island).
struct ZoneAttributes: ActivityAttributes {
    struct ContentState: Codable, Hashable {
        var bpm: Int
        var zone: Int
        var range: String
    }
}
