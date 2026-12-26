import WidgetKit
import SwiftUI
import ActivityKit

@main
struct BetterZoneWidgetBundle: WidgetBundle {
    var body: some Widget {
        BetterZoneLiveActivity()
    }
}

struct BetterZoneLiveActivity: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: ZoneAttributes.self) { context in
            LockScreenView(state: context.state, stale: context.isStale)
                .activityBackgroundTint(Color.black.opacity(0.8))
                .activitySystemActionForegroundColor(.white)
        } dynamicIsland: { context in
            let s = context.state
            let color = Zone.color(s.zone)
            let waiting = s.bpm == 0
            let stale = context.isStale
            return DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    HStack(alignment: .firstTextBaseline, spacing: 4) {
                        Image(systemName: "heart.fill")
                            .foregroundStyle(color)
                        Text(waiting ? "--" : "\(s.bpm)")
                            .font(.system(size: 40, weight: .bold, design: .rounded))
                            .monospacedDigit()
                            .contentTransition(.numericText(value: Double(s.bpm)))
                        Text("BPM")
                            .font(.caption2.weight(.bold))
                            .foregroundStyle(.secondary)
                    }
                    .padding(.leading, 4)
                    .opacity(stale ? 0.5 : 1)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    VStack(alignment: .trailing, spacing: 2) {
                        Text(stale ? "Signal lost" : (waiting ? "Waiting" : "Zone \(s.zone)"))
                            .font(.headline)
                            .foregroundStyle(stale ? Color.secondary : color)
                        if !stale && !waiting {
                            Text(s.range)
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    }
                    .padding(.trailing, 4)
                    .padding(.top, 6)
                }
                DynamicIslandExpandedRegion(.bottom) {
                    ZoneBar(current: (stale || waiting) ? nil : s.zone)
                        .padding(.horizontal, 4)
                        .padding(.top, 4)
                }
            } compactLeading: {
                Image(systemName: "heart.fill")
                    .foregroundStyle(color)
            } compactTrailing: {
                Text(waiting ? "--" : "\(s.bpm)")
                    .font(.system(.body, design: .rounded).weight(.bold))
                    .monospacedDigit()
                    .foregroundStyle(stale ? Color.secondary : color)
                    .contentTransition(.numericText(value: Double(s.bpm)))
            } minimal: {
                Text(waiting ? "--" : "\(s.bpm)")
                    .font(.system(.caption, design: .rounded).weight(.bold))
                    .monospacedDigit()
                    .foregroundStyle(stale ? Color.secondary : color)
            }
            .keylineTint(color)
        }
    }
}

// MARK: - Lock Screen

struct LockScreenView: View {
    let state: ZoneAttributes.ContentState
    let stale: Bool

    private var color: Color { Zone.color(state.zone) }
    private var waiting: Bool { state.bpm == 0 }

    var body: some View {
        HStack(alignment: .center, spacing: 12) {
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                Image(systemName: "heart.fill")
                    .font(.title2)
                    .foregroundStyle(color)
                Text(waiting ? "--" : "\(state.bpm)")
                    .font(.system(size: 52, weight: .bold, design: .rounded))
                    .monospacedDigit()
                    .contentTransition(.numericText(value: Double(state.bpm)))
                Text("BPM")
                    .font(.caption.weight(.bold))
                    .foregroundStyle(.secondary)
            }
            .fixedSize()
            .opacity(stale ? 0.5 : 1)

            Spacer(minLength: 0)

            VStack(alignment: .trailing, spacing: 6) {
                Text(stale ? "Signal lost" : (waiting ? "Waiting for heart rate" : "Zone \(state.zone)"))
                    .font(.headline)
                    .foregroundStyle(stale ? Color.secondary : color)
                    .lineLimit(1)
                if !stale && !waiting {
                    Text("\(Zone.name(state.zone)) · \(state.range)")
                        .lineLimit(1)
                        .minimumScaleFactor(0.7)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }
                ZoneBar(current: (stale || waiting) ? nil : state.zone)
                    .frame(width: 120)
            }
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 14)
        .foregroundStyle(.white)
    }
}

// MARK: - Zone bar

struct ZoneBar: View {
    let current: Int?

    var body: some View {
        HStack(spacing: 4) {
            ForEach(Zone.all, id: \.number) { z in
                Capsule()
                    .fill(z.color.opacity(current == z.number ? 1 : 0.25))
                    .frame(height: current == z.number ? 8 : 5)
                    .frame(maxWidth: .infinity)
            }
        }
        .frame(height: 8)
    }
}
