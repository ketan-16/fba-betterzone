import Foundation

/// Decides when a zone change is real enough to say out loud.
///
/// A change counts once readings have stayed outside the current zone for `hold` seconds.
/// Hovering on a limit would still flip back and forth, so returning to the zone you just
/// left takes longer while you are within `margin` bpm of the line.
struct ZoneTracker {
    var hold: TimeInterval = 5
    var margin = 2
    var slowHold: TimeInterval = 15
    var recent: TimeInterval = 60

    private(set) var current: Int?
    private var previous: Int?
    private var changedAt: Date?
    private var outsideSince: Date?

    /// Returns the new zone when it should be announced, otherwise nil.
    mutating func reading(_ bpm: Int, limits: ZoneLimits, at now: Date) -> Int? {
        let zone = limits.zone(for: bpm)
        if zone == current {
            outsideSince = nil
            return nil
        }
        let since = outsideSince ?? now
        outsideSince = since
        let needed = isHovering(bpm, zone: zone, limits: limits, now: now) ? max(hold, slowHold) : hold
        guard now.timeIntervalSince(since) >= needed else { return nil }
        previous = current
        current = zone
        changedAt = now
        outsideSince = nil
        return zone
    }

    /// Forget everything, so the next steady zone is announced again.
    mutating func reset() {
        current = nil
        previous = nil
        changedAt = nil
        outsideSince = nil
    }

    private func isHovering(_ bpm: Int, zone: Int, limits: ZoneLimits, now: Date) -> Bool {
        guard let current, let changedAt, zone == previous,
              now.timeIntervalSince(changedAt) < recent else { return false }
        return zone < current
            ? bpm >= limits.start(of: current) - margin
            : bpm < limits.start(of: current + 1) + margin
    }
}
