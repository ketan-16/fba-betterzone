import Foundation

/// Decodes a reading as defined by the Bluetooth heart rate standard. 0 means the band is off the wrist: a Fitbit then
/// keeps repeating its last heart rate, and only the skin contact flags tell.
func parseHeartRate(_ data: Data) -> Int? {
    let bytes = [UInt8](data)
    guard bytes.count >= 2 else { return nil }
    // The band can tell (bit 2), and it doesn't feel skin (bit 1).
    if bytes[0] & 0b110 == 0b100 { return 0 }
    if bytes[0] & 0x01 == 0 { return Int(bytes[1]) }
    guard bytes.count >= 3 else { return nil }
    return Int(bytes[1]) | (Int(bytes[2]) << 8)
}
