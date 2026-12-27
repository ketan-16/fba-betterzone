import Foundation

/// Decodes a reading as defined by the Bluetooth heart rate standard. 0 means the band says it is off the wrist.
/// Not every band does: see FrozenCheck.
func parseHeartRate(_ data: Data) -> Int? {
    let bytes = [UInt8](data)
    guard bytes.count >= 2 else { return nil }
    // The band can tell (bit 2), and it doesn't feel skin (bit 1).
    if bytes[0] & 0b110 == 0b100 { return 0 }
    if bytes[0] & 0x01 == 0 { return Int(bytes[1]) }
    guard bytes.count >= 3 else { return nil }
    return Int(bytes[1]) | (Int(bytes[2]) << 8)
}

/// Notices a band that was taken off. A Fitbit Air never says so: it keeps repeating its last heart rate every second.
/// A real heart rate doesn't hold still like that. On a real band the longest pause measured was about 9 seconds.
struct FrozenCheck {
    private static let limit: TimeInterval = 30
    private var value: Int?
    private var since = Date.distantPast
    private var last = Date.distantPast
    private var frozen = false

    /// Give it every reading. Once frozen, it stays that way until the number changes, also when the link drops.
    mutating func isFrozen(_ bpm: Int, at now: Date) -> Bool {
        if bpm != value || (!frozen && now.timeIntervalSince(last) > 10) {
            value = bpm
            since = now
        }
        last = now
        frozen = now.timeIntervalSince(since) >= Self.limit
        return frozen
    }
}
