import Foundation

// Plain checks for the zone logic. Run with: Tests/run.sh
var failures = 0
func check<T: Equatable>(_ name: String, _ got: T, _ want: T) {
    if got == want { print("ok   \(name)") } else { failures += 1; print("FAIL \(name): got \(got), want \(want)") }
}
let limits = ZoneLimits(114, 135, 160)!
let t0 = Date(timeIntervalSince1970: 0)

/// Feeds one reading per second and lists "second:zone" for every announcement.
func run(_ bpms: [Int], hold: TimeInterval = 5) -> [String] {
    var tracker = ZoneTracker()
    tracker.hold = hold
    return bpms.enumerated().compactMap { i, bpm in
        tracker.reading(bpm, limits: limits, at: t0.addingTimeInterval(Double(i))).map { "\(i):\($0)" }
    }
}
func rep(_ bpm: Int, _ n: Int) -> [Int] { Array(repeating: bpm, count: n) }

// Google's own example: age 45, resting 74 -> 114-134, 135-159, 160+
check("matches Google's published example", ZoneLimits(age: 45, restingBPM: 74), limits)
check("zone edges", [113, 114, 134, 135, 159, 160].map(limits.zone(for:)), [1, 2, 2, 3, 3, 4])
check("range text", (1...4).map(limits.rangeText), ["under 114 bpm", "114–134 bpm", "135–159 bpm", "160+ bpm"])
check("save and load", ZoneLimits(stored: limits.stored), limits)
check("rejects limits out of order", ZoneLimits(135, 114, 160), nil)
check("rejects equal limits", ZoneLimits(114, 114, 160), nil)
check("rejects damaged settings", ZoneLimits(stored: "114,x,160"), nil)
check("rejects nonsense age", ZoneLimits(age: 200, restingBPM: 74), nil)

check("announces the first steady zone", run(rep(100, 10)), ["5:1"])
check("announces a held change", run(rep(100, 10) + rep(120, 10)), ["5:1", "15:2"])
check("ignores a 3 second blip", run(rep(100, 10) + rep(120, 3) + rep(100, 10)), ["5:1"])
check("ignores bouncing on the line", run(rep(100, 10) + (0..<40).map { $0 % 2 == 0 ? 113 : 114 }), ["5:1"])
check("says only the final zone on a fast climb", run(rep(100, 10) + rep(120, 3) + rep(140, 8)), ["5:1", "15:3"])
check("speaks when resting exactly on a limit", run(rep(100, 10) + rep(114, 10)), ["5:1", "15:2"])
check("hovering just below the line waits 15 s", run(rep(100, 10) + rep(115, 10) + rep(113, 20)), ["5:1", "15:2", "35:1"])
check("a clear drop is announced at normal speed", run(rep(100, 10) + rep(120, 10) + rep(105, 10)), ["5:1", "15:2", "25:1"])
check("hold time is adjustable", run(rep(100, 5) + rep(120, 6), hold: 3), ["3:1", "8:2"])

var tracker = ZoneTracker()
for i in 0...5 { _ = tracker.reading(120, limits: limits, at: t0.addingTimeInterval(Double(i))) }
tracker.reset()
check("reset forgets the zone", tracker.current, nil)

check("reads an ordinary heart rate", parseHeartRate(Data([0x00, 142])), 142)
check("reads the two byte format", parseHeartRate(Data([0x01, 0x2C, 0x01])), 300)
check("ignores the number when the band is off", parseHeartRate(Data([0x14, 75, 1, 2])), 0)
check("reads the number when the band is on", parseHeartRate(Data([0x06, 75])), 75)
check("reads the number when the band can't tell", parseHeartRate(Data([0x00, 75])), 75)
check("rejects short data", parseHeartRate(Data([0x00])), nil)

var frozen = FrozenCheck()
func feed(_ bpm: Int, _ seconds: ClosedRange<Int>) -> [Bool] {
    seconds.map { frozen.isFrozen(bpm, at: t0.addingTimeInterval(Double($0))) }
}
check("a steady heart rate is fine for a while", feed(75, 0...29).contains(true), false)
check("a changed number starts over", feed(76, 30...30), [false])
check("notices a frozen band after 30 seconds", feed(75, 31...61).firstIndex(of: true), 30)
check("still off after a dropped link", feed(75, 90...90), [true])
check("back on the wrist", feed(80, 91...91), [false])
check("an ordinary gap starts over", feed(80, 200...200), [false])

print(failures == 0 ? "All checks passed" : "\(failures) failed")
exit(failures == 0 ? 0 : 1)
