import Foundation
import ActivityKit
import UIKit

/// Shows the heart rate on the Lock Screen and in the Dynamic Island.
final class LiveActivityController {
    private var activity: Activity<ZoneAttributes>?
    private var lastState: ZoneAttributes.ContentState?
    private var lastSent: Date = .distantPast

    /// Closes an activity left open after the app was killed.
    func cleanupLeftovers() {
        for a in Activity<ZoneAttributes>.activities {
            Task { await a.end(nil, dismissalPolicy: .immediate) }
        }
    }

    /// True while it is still on screen (not swiped away or expired).
    var isAlive: Bool {
        guard let a = activity else { return false }
        switch a.activityState {
        case .active, .stale: return true
        default: return false
        }
    }

    /// iOS only allows this while the app is open.
    func start() {
        if isAlive { return }
        activity = nil
        lastState = nil
        guard ActivityAuthorizationInfo().areActivitiesEnabled else { return }
        cleanupLeftovers()
        let initial = ZoneAttributes.ContentState(bpm: 0, zone: 0, range: "")
        do {
            activity = try Activity.request(
                attributes: ZoneAttributes(),
                content: ActivityContent(state: initial, staleDate: Date().addingTimeInterval(30)),
                pushType: nil
            )
            log("started")
        } catch {
            activity = nil
            log("failed: \(error)")
        }
    }

    func update(bpm: Int, zone: Int, range: String) {
        // Swiped away or expired: forget it, it restarts when the app opens.
        guard isAlive, let activity else {
            self.activity = nil
            lastState = nil
            return
        }
        let state = ZoneAttributes.ContentState(bpm: bpm, zone: zone, range: range)
        let now = Date()
        let elapsed = now.timeIntervalSince(lastSent)
        let zoneChanged = lastState?.zone != zone
        let valueChanged = state != lastState
        // Zone change: right away. New value: at most once a second.
        // Same value: resent every 5 s, or the Lock Screen would report a lost signal.
        guard zoneChanged || (valueChanged && elapsed >= 1) || elapsed >= 5 else { return }
        lastState = state
        lastSent = now
        // After 15 s without an update the Lock Screen shows "Signal lost".
        let content = ActivityContent(state: state, staleDate: now.addingTimeInterval(15))
        Task { await activity.update(content) }
        log("shows \(bpm)")
    }

    private func log(_ text: String) {
        #if DEBUG
        let place = UIApplication.shared.applicationState == .background ? "background" : "open"
        print("LIVE \(text) (app \(place))")
        #endif
    }

    func end() {
        guard let a = activity else { return }
        activity = nil
        lastState = nil
        Task { await a.end(nil, dismissalPolicy: .immediate) }
    }
}
