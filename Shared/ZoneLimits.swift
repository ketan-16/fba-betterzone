import Foundation

/// The heart rate (bpm) at which zones 2, 3 and 4 start. Everything below zone 2 is zone 1.
struct ZoneLimits: Equatable {
    let zone2: Int
    let zone3: Int
    let zone4: Int

    static let allowed = 40...230

    /// Nil unless the limits go up and sit in a sensible range.
    init?(_ zone2: Int, _ zone3: Int, _ zone4: Int) {
        guard Self.allowed.contains(zone2), Self.allowed.contains(zone4),
              zone2 < zone3, zone3 < zone4 else { return nil }
        self.zone2 = zone2
        self.zone3 = zone3
        self.zone4 = zone4
    }

    /// Google's published method: 40%, 60% and 85% of heart rate reserve, with max = 220 - age.
    init?(age: Int, restingBPM: Int) {
        let reserve = Double(220 - age - restingBPM)
        func start(_ share: Double) -> Int { Int((share * reserve).rounded()) + restingBPM }
        self.init(start(0.40), start(0.60), start(0.85))
    }

    /// Saved in settings as "114,135,160".
    init?(stored: String) {
        let parts = stored.split(separator: ",").compactMap { Int($0) }
        guard parts.count == 3 else { return nil }
        self.init(parts[0], parts[1], parts[2])
    }

    var stored: String { "\(zone2),\(zone3),\(zone4)" }

    func zone(for bpm: Int) -> Int {
        if bpm >= zone4 { return 4 }
        if bpm >= zone3 { return 3 }
        if bpm >= zone2 { return 2 }
        return 1
    }

    /// First bpm of a zone. Zone 1 has no lower limit.
    func start(of zone: Int) -> Int {
        switch zone {
        case 2: return zone2
        case 3: return zone3
        case 4: return zone4
        default: return 0
        }
    }

    func rangeText(_ zone: Int) -> String {
        switch zone {
        case 1: return "under \(zone2) bpm"
        case 2: return "\(zone2)–\(zone3 - 1) bpm"
        case 3: return "\(zone3)–\(zone4 - 1) bpm"
        case 4: return "\(zone4)+ bpm"
        default: return ""
        }
    }
}
