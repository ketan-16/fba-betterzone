import Foundation
import CoreBluetooth
import UIKit

/// A point on the live chart.
struct HRSample: Identifiable {
    let id = UUID()
    let date: Date
    let bpm: Int
}

/// A point of history (average over an interval).
struct HRPoint: Codable, Equatable {
    let date: Date
    let bpm: Int
}

/// Connects to any standard Bluetooth heart rate sensor (service 0x180D),
/// including a Fitbit Air that is sharing its heart rate. It only listens.
final class HeartRateManager: NSObject, ObservableObject {

    enum State: Equatable {
        case bluetoothOff
        case unauthorized
        case idle
        case scanning
        case connecting
        case connected(String)
    }

    // MARK: Published data
    @Published var state: State = .idle
    @Published var bpm: Int?
    @Published var lastUpdate: Date?
    /// Zone of the latest reading, 1 to 4. 0 until there is one.
    @Published var zone: Int = 0
    /// Last zone held long enough to be announced.
    @Published var steadyZone: Int?
    @Published private(set) var limits = ZoneLimits(stored: UserDefaults.standard.string(forKey: SettingsKey.zoneLimits) ?? "")
    /// When we connected, to explain why no heart rate is arriving.
    @Published var connectedAt: Date?
    @Published var samples: [HRSample] = []
    @Published var found: [CBPeripheral] = []
    @Published var sessionStart: Date?
    @Published var minBPM: Int?
    @Published var maxBPM: Int?
    @Published var avgBPM: Int?
    @Published var zoneSeconds: [Double] = Array(repeating: 0, count: Zone.all.count + 1)

    // MARK: History (kept when the app closes)
    /// 10 s averages, last hour.
    @Published var hourPoints: [HRPoint] = []
    /// 5 min averages, last 24 h.
    @Published var dayPoints: [HRPoint] = []

    private struct Bucket {
        let start: Date
        var sum = 0
        var count = 0
    }
    private struct History: Codable {
        var hour: [HRPoint]
        var day: [HRPoint]
    }
    private var hourBucket: Bucket?
    private var dayBucket: Bucket?
    private let historyURL = FileManager.default
        .urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("historique.json")

    /// After this much silence the next reading starts a new session.
    private let sessionGap: TimeInterval = 30 * 60
    /// A sudden jump waiting to be confirmed by the next reading.
    private var suspect: Int?

    // MARK: Voice
    let voice = VoiceCoach()
    private var tracker = ZoneTracker()
    private var signalLost = false
    private var signalCheck: DispatchWorkItem?
    private var backgroundTask = UIBackgroundTaskIdentifier.invalid

    // MARK: Lock Screen
    private let live = LiveActivityController()
    private var liveEnabled: Bool {
        UserDefaults.standard.bool(forKey: SettingsKey.liveActivity)
    }

    // MARK: Bluetooth
    private let hrService = CBUUID(string: "180D")
    private let hrMeasurement = CBUUID(string: "2A37")
    private var central: CBCentralManager!
    private var peripheral: CBPeripheral?
    private var userDisconnected = false
    private let lastDeviceKey = "lastDeviceID"

    // MARK: Stats
    private var sum = 0
    private var count = 0
    private let window: TimeInterval = 120

    override init() {
        super.init()
        loadHistory()
        live.cleanupLeftovers()
        central = CBCentralManager(delegate: self, queue: nil)
        #if DEBUG
        if ProcessInfo.processInfo.arguments.contains("-simulate") { simulate() }
        let demo = UserDefaults.standard.integer(forKey: "demoBPM")
        if demo > 0 { showDemo(around: demo) }
        if UserDefaults.standard.bool(forKey: "demoIdle") {   // The Simulator has no Bluetooth, so pretend it is on.
            Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in
                self?.state = .idle
                print("DEMO READY")
            }
        }
        #endif
    }

    func save(_ new: ZoneLimits) {
        UserDefaults.standard.set(new.stored, forKey: SettingsKey.zoneLimits)
        limits = new
        tracker.reset()
        if let b = bpm { zone = new.zone(for: b) }
    }

    // MARK: Actions

    func startScan() {
        guard central.state == .poweredOn else { return }
        found = []
        // Already linked to the iPhone by Google Health, so it does not show up in a scan.
        for p in central.retrieveConnectedPeripherals(withServices: [hrService]) {
            addFound(p)
        }
        central.scanForPeripherals(withServices: [hrService], options: nil)
        if case .connected = state { return }
        if state == .connecting { return }
        state = .scanning
    }

    func stopScan() {
        central.stopScan()
        if state == .scanning { state = .idle }
    }

    /// The user picked this band.
    func choose(_ p: CBPeripheral) {
        connect(p)
        showLive()
    }

    private func connect(_ p: CBPeripheral) {
        central.stopScan()
        userDisconnected = false
        peripheral = p
        p.delegate = self
        state = .connecting
        UserDefaults.standard.set(p.identifier.uuidString, forKey: lastDeviceKey)
        central.connect(p, options: nil)
    }

    func disconnect() {
        userDisconnected = true
        if let p = peripheral { central.cancelPeripheralConnection(p) }
        bpm = nil
        suspect = nil
        connectedAt = nil
        state = .idle
        live.end()
        signalCheck?.cancel()
        endBackgroundTask()
        signalLost = false
        steadyZone = nil
        tracker.reset()
        voice.stop()
    }

    /// Turns the Lock Screen display on or off.
    func setLiveActivity(enabled: Bool) {
        if !enabled {
            live.end()
        } else if let b = bpm {
            pushLive(b)
        } else if case .connected = state {
            showLive()
        }
    }

    /// Restarts the Lock Screen display if it was swiped away or expired.
    func appBecameActive() {
        if let b = bpm, case .connected = state { pushLive(b) }
    }

    /// Starts the Lock Screen display. iOS only allows this while the app is open, so it is done on
    /// connecting: waiting for the first reading would be too late if the phone is locked right away.
    private func showLive() {
        guard liveEnabled, UIApplication.shared.applicationState != .background else { return }
        live.start()
    }

    private func pushLive(_ value: Int) {
        guard liveEnabled else { return }
        if !live.isAlive { showLive() }
        live.update(bpm: value, zone: zone, range: limits?.rangeText(zone) ?? "")
    }

    /// Says the zone once it has settled, and mentions when a lost signal returns.
    private func announce(_ value: Int, at now: Date) {
        guard let limits else { return }
        if signalLost {
            signalLost = false
            voice.say(.signalBack)
        }
        tracker.hold = TimeInterval(UserDefaults.standard.integer(forKey: SettingsKey.holdSeconds))
        if let settled = tracker.reading(value, limits: limits, at: now) {
            steadyZone = settled
            voice.say(.zone(settled))
        }
    }

    // MARK: Lost signal

    /// Restarted by every reading, so it only fires when readings stop.
    /// The background task gives iOS a reason to keep the app awake until then.
    private func watchSignal(for seconds: TimeInterval) {
        signalCheck?.cancel()
        let previous = backgroundTask
        backgroundTask = UIApplication.shared.beginBackgroundTask(withName: "signal check") { [weak self] in
            self?.endBackgroundTask()
        }
        if previous != .invalid { UIApplication.shared.endBackgroundTask(previous) }
        let check = DispatchWorkItem { [weak self] in self?.signalDropped() }
        signalCheck = check
        DispatchQueue.main.asyncAfter(deadline: .now() + seconds, execute: check)
    }

    private func signalDropped() {
        signalLost = true
        steadyZone = nil
        tracker.reset()
        voice.say(.signalLost)
        let done = DispatchWorkItem { [weak self] in self?.endBackgroundTask() }
        signalCheck = done
        DispatchQueue.main.asyncAfter(deadline: .now() + 5, execute: done)
    }

    private func endBackgroundTask() {
        guard backgroundTask != .invalid else { return }
        UIApplication.shared.endBackgroundTask(backgroundTask)
        backgroundTask = .invalid
    }

    /// Drops impossible values and one-off jumps from the optical sensor.
    private func filtered(_ value: Int, now: Date) -> Int? {
        guard (30...230).contains(value) else { return nil }
        if let prev = bpm, let last = lastUpdate,
           now.timeIntervalSince(last) < 5, abs(value - prev) > 25 {
            // A real change this sudden is confirmed by the next reading.
            if let s = suspect, abs(value - s) <= 10 {
                suspect = nil
                return value
            }
            suspect = value
            return nil
        }
        suspect = nil
        return value
    }

    func resetSession() {
        samples = []
        sessionStart = nil
        lastUpdate = nil
        minBPM = nil
        maxBPM = nil
        avgBPM = nil
        sum = 0
        count = 0
        zoneSeconds = Array(repeating: 0, count: Zone.all.count + 1)
    }

    // MARK: Private

    private func addFound(_ p: CBPeripheral) {
        if !found.contains(where: { $0.identifier == p.identifier }) {
            found.append(p)
        }
    }

    private func reconnectLast() {
        guard let idString = UserDefaults.standard.string(forKey: lastDeviceKey),
              let id = UUID(uuidString: idString),
              let p = central.retrievePeripherals(withIdentifiers: [id]).first
        else { return }
        connect(p)
    }

    private func record(_ raw: Int) {
        let now = Date()
        guard let value = filtered(raw, now: now) else { return }

        // More than 30 min without a heart rate: this is a new session.
        if let last = lastUpdate, now.timeIntervalSince(last) > sessionGap { resetSession() }

        if sessionStart == nil { sessionStart = now }
        zone = limits?.zone(for: value) ?? 0
        if let last = lastUpdate {
            let dt = now.timeIntervalSince(last)
            // Gaps over 10 s (lost signal) do not count.
            if dt < 10 { zoneSeconds[zone] += dt } else { tracker.reset() }
        }
        lastUpdate = now

        bpm = value
        minBPM = min(minBPM ?? value, value)
        maxBPM = max(maxBPM ?? value, value)
        sum += value
        count += 1
        avgBPM = Int((Double(sum) / Double(count)).rounded())

        samples.append(HRSample(date: now, bpm: value))
        samples.removeAll { now.timeIntervalSince($0.date) > window }
        pushLive(value)
        announce(value, at: now)
        watchSignal(for: 12)

        var changed = false
        if let p = accumulate(value, now: now, bucket: &hourBucket, size: 10) {
            hourPoints.append(p)
            hourPoints.removeAll { now.timeIntervalSince($0.date) > 3600 }
            changed = true
        }
        if let p = accumulate(value, now: now, bucket: &dayBucket, size: 300) {
            dayPoints.append(p)
            dayPoints.removeAll { now.timeIntervalSince($0.date) > 86400 }
            changed = true
        }
        if changed { saveHistory() }
    }

    /// Adds a value to the current interval and returns the average of the one that just ended.
    private func accumulate(_ value: Int, now: Date, bucket: inout Bucket?, size: TimeInterval) -> HRPoint? {
        let start = Date(timeIntervalSince1970: (now.timeIntervalSince1970 / size).rounded(.down) * size)
        var closed: HRPoint?
        if let b = bucket, b.start != start {
            if b.count > 0 {
                closed = HRPoint(date: b.start.addingTimeInterval(size / 2),
                                 bpm: Int((Double(b.sum) / Double(b.count)).rounded()))
            }
            bucket = nil
        }
        if bucket == nil { bucket = Bucket(start: start) }
        bucket?.sum += value
        bucket?.count += 1
        return closed
    }

    private func loadHistory() {
        guard let data = try? Data(contentsOf: historyURL),
              let h = try? JSONDecoder().decode(History.self, from: data) else { return }
        let now = Date()
        hourPoints = h.hour.filter { now.timeIntervalSince($0.date) <= 3600 }
        dayPoints = h.day.filter { now.timeIntervalSince($0.date) <= 86400 }
    }

    private func saveHistory() {
        guard let data = try? JSONEncoder().encode(History(hour: hourPoints, day: dayPoints)) else { return }
        try? FileManager.default.createDirectory(at: historyURL.deletingLastPathComponent(),
                                                 withIntermediateDirectories: true)
        try? data.write(to: historyURL, options: .atomic)
    }

    func clearHistory() {
        hourPoints = []
        dayPoints = []
        hourBucket = nil
        dayBucket = nil
        saveHistory()
    }

    /// Decodes a reading as defined by the Bluetooth heart rate standard.
    private func parse(_ data: Data) -> Int? {
        let bytes = [UInt8](data)
        guard bytes.count >= 2 else { return nil }
        if bytes[0] & 0x01 == 0 { return Int(bytes[1]) }
        guard bytes.count >= 3 else { return nil }
        return Int(bytes[1]) | (Int(bytes[2]) << 8)
    }
}

// MARK: - CBCentralManagerDelegate

extension HeartRateManager: CBCentralManagerDelegate {

    func centralManagerDidUpdateState(_ central: CBCentralManager) {
        switch central.state {
        case .poweredOn:
            state = .idle
            reconnectLast()
        case .unauthorized:
            state = .unauthorized
        default:
            bpm = nil
            state = .bluetoothOff
        }
    }

    func centralManager(_ central: CBCentralManager,
                        didDiscover peripheral: CBPeripheral,
                        advertisementData: [String: Any],
                        rssi RSSI: NSNumber) {
        addFound(peripheral)
    }

    func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
        state = .connected(peripheral.name ?? "Heart rate sensor")
        connectedAt = Date()
        showLive()
        peripheral.discoverServices([hrService])
    }

    func centralManager(_ central: CBCentralManager,
                        didFailToConnect peripheral: CBPeripheral,
                        error: Error?) {
        guard !userDisconnected else { state = .idle; return }
        DispatchQueue.main.asyncAfter(deadline: .now() + 2) { [weak self] in
            guard let self, !self.userDisconnected, central.state == .poweredOn else { return }
            central.connect(peripheral, options: nil)
        }
    }

    func centralManager(_ central: CBCentralManager,
                        didDisconnectPeripheral peripheral: CBPeripheral,
                        error: Error?) {
        bpm = nil
        suspect = nil
        connectedAt = nil
        if userDisconnected {
            state = .idle
        } else {
            // Unplanned: iOS reconnects as soon as the band is back.
            state = .connecting
            central.connect(peripheral, options: nil)
            if let last = lastUpdate, Date().timeIntervalSince(last) < 30, !signalLost { watchSignal(for: 6) }
        }
    }
}

// MARK: - CBPeripheralDelegate

extension HeartRateManager: CBPeripheralDelegate {

    /// Happens when heart rate sharing is switched off and on again in Google Health.
    func peripheral(_ peripheral: CBPeripheral, didModifyServices invalidatedServices: [CBService]) {
        peripheral.discoverServices([hrService])
    }

    func peripheral(_ peripheral: CBPeripheral, didDiscoverServices error: Error?) {
        for s in peripheral.services ?? [] where s.uuid == hrService {
            peripheral.discoverCharacteristics([hrMeasurement], for: s)
        }
    }

    func peripheral(_ peripheral: CBPeripheral,
                    didDiscoverCharacteristicsFor service: CBService,
                    error: Error?) {
        for c in service.characteristics ?? [] where c.uuid == hrMeasurement {
            peripheral.setNotifyValue(true, for: c)
        }
    }

    func peripheral(_ peripheral: CBPeripheral,
                    didUpdateValueFor characteristic: CBCharacteristic,
                    error: Error?) {
        guard characteristic.uuid == hrMeasurement,
              let data = characteristic.value,
              let value = parse(data),
              value > 0 else { return }
        record(value)
    }
}

#if DEBUG
// MARK: - Simulated workout (launch with -simulate)

extension HeartRateManager {
    /// Climbs through all four zones, drops the signal, then comes back.
    private func simulate() {
        let plan: [Int?] = [(100, 8), (120, 8), (140, 8), (160, 8)].flatMap { Array(repeating: $0.0, count: $0.1) }
            + Array(repeating: nil, count: 15) + Array(repeating: 120, count: 8)
        state = .connected("Simulated band")
        for (second, value) in plan.enumerated() {
            DispatchQueue.main.asyncAfter(deadline: .now() + 6 + Double(second)) { [weak self] in
                self?.state = .connected("Simulated band")
                if let value { self?.record(value) }
            }
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + 7 + Double(plan.count)) { print("SIMULATION DONE") }
    }

    /// Fills the screen with a believable session for screenshots (launch with -demoBPM 126).
    private func showDemo(around target: Int) {
        func bpm(_ t: Double) -> Int {
            let warmUp = max(0, 70 - t) / 70 * 16
            return Int((Double(target) - warmUp + 2.5 * sin(t / 9) + 1.5 * sin(t / 3.7)).rounded())
        }
        let now = Date()
        for t in 0..<118 {
            samples.append(HRSample(date: now.addingTimeInterval(Double(t) - 118), bpm: bpm(Double(t))))
        }
        sessionStart = now.addingTimeInterval(-1473)
        zoneSeconds = [0, 312, 846, 274, 41]
        minBPM = 84
        maxBPM = max(163, target + 4)
        count = 1473
        sum = 121 * count
        var t = 118.0
        // Like a real band: connected first, readings a little later (-demoDelay 8).
        let firstReading = t + UserDefaults.standard.double(forKey: "demoDelay")
        _ = UIApplication.shared.beginBackgroundTask(withName: "demo")
        Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in
            guard let self else { return }
            self.state = .connected("Fitbit Air")
            if t < firstReading { self.showLive() } else { self.record(bpm(t)) }
            if t == firstReading + 2 { print("DEMO READY") }
            t += 1
        }
    }
}
#endif
