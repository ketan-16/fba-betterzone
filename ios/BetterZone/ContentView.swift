import SwiftUI
import Charts
import CoreBluetooth

// MARK: - Main screen

struct ContentView: View {
    @EnvironmentObject private var hr: HeartRateManager
    @AppStorage(SettingsKey.voice) private var voiceOn = true
    @AppStorage(SettingsKey.keepAwake) private var keepAwake = true
    @AppStorage(SettingsKey.haptics) private var haptics = true
    @AppStorage(SettingsKey.liveActivity) private var liveActivity = true

    @State private var showSetup = false
    @State private var showDevices = false
    @State private var showSettings = false
    @State private var confirmReset = false
    @State private var range: ChartRange = .twoMinutes

    private var accent: Color {
        hr.bpm == nil ? Color.secondary : Zone.color(hr.zone)
    }
    private var isConnected: Bool {
        if case .connected = hr.state { return true }
        return false
    }
    private var busy: Bool { isConnected || hr.state == .connecting }
    private var blocked: Bool { hr.state == .bluetoothOff || hr.state == .unauthorized }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 20) {
                    hero
                    ZoneGauge(current: hr.bpm == nil ? nil : hr.zone)
                    chartCard
                    statsGrid
                    zonesCard
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 24)
            }
            .scrollIndicators(.hidden)
            .background(Color.screen.ignoresSafeArea())
            .safeAreaInset(edge: .bottom) { actionBar }
            .toolbar {
                ToolbarItem(placement: .topBarLeading) { statusPill }
                ToolbarItem(placement: .topBarTrailing) {
                    Button { voiceOn.toggle() } label: {
                        Image(systemName: voiceOn ? "speaker.wave.2.fill" : "speaker.slash.fill")
                    }
                    .accessibilityLabel(voiceOn ? "Turn voice off" : "Turn voice on")
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button { showSettings = true } label: {
                        Image(systemName: "gearshape.fill")
                    }
                    .accessibilityLabel("Settings")
                }
            }
            .sheet(isPresented: $showDevices) {
                DeviceSheet().environmentObject(hr)
            }
            .sheet(isPresented: $showSettings) {
                SettingsSheet().environmentObject(hr)
            }
            .fullScreenCover(isPresented: $showSetup) {
                NavigationStack {
                    ZoneLimitsEditor(current: nil) { limits in
                        hr.save(limits)
                        showSetup = false
                    }
                }
            }
            .onAppear {
                if hr.limits == nil { showSetup = true }
                #if DEBUG
                if UserDefaults.standard.bool(forKey: "demoSettings") { showSettings = true }
                print("SCREEN READY")
                #endif
            }
            .confirmationDialog("Reset the session?",
                                isPresented: $confirmReset,
                                titleVisibility: .visible) {
                Button("Reset", role: .destructive) { hr.resetSession() }
            } message: {
                Text("The chart, stats and time in zones will be cleared.")
            }
        }
        .tint(.primary)
        .sensoryFeedback(trigger: hr.steadyZone) { _, new in
            (haptics && new != nil) ? .impact(weight: .medium) : nil
        }
        .onChange(of: liveActivity) { hr.setLiveActivity(enabled: liveActivity) }
        .onChange(of: keepAwake && isConnected, initial: true) { _, on in
            UIApplication.shared.isIdleTimerDisabled = on
        }
    }

    // MARK: Main number

    private var hero: some View {
        TimelineView(.periodic(from: .now, by: 1)) { ctx in
            let stale = isConnected && (hr.lastUpdate.map { ctx.date.timeIntervalSince($0) > 5 } ?? true)
            VStack(spacing: 4) {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(hr.bpm.map(String.init) ?? "--")
                        .font(.system(size: 120, weight: .bold, design: .rounded))
                        .monospacedDigit()
                        .foregroundStyle(accent)
                        .contentTransition(.numericText(value: Double(hr.bpm ?? 0)))
                        .animation(.snappy, value: hr.bpm)
                        .opacity(stale ? 0.35 : 1)
                    VStack(spacing: 2) {
                        Image(systemName: "heart.fill")
                            .font(.system(size: 28, weight: .semibold))
                            .foregroundStyle(accent)
                            .symbolEffect(.bounce, value: hr.bpm)
                        Text("BPM")
                            .font(.caption.weight(.bold))
                            .foregroundStyle(Color.secondary)
                    }
                }
                .lineLimit(1)
                .minimumScaleFactor(0.6)

                Text(subtitle(stale: stale))
                    .font(.headline)
                    .foregroundStyle((hr.bpm == nil || stale) ? Color.secondary : Color.primary)
                    .multilineTextAlignment(.center)
            }
            .frame(maxWidth: .infinity)
            .padding(.top, 4)
            .accessibilityElement(children: .combine)
        }
    }

    private func subtitle(stale: Bool) -> String {
        switch hr.state {
        case .bluetoothOff: return "Turn on Bluetooth"
        case .unauthorized: return "Allow Bluetooth in Settings › BetterZone"
        case .idle, .scanning: return "Connect your Fitbit to start"
        case .connecting: return "Connecting…"
        case .connected:
            if stale && hr.lastUpdate != nil && hr.bpm != nil { return "Signal lost. Is the band on and nearby?" }
            guard let b = hr.bpm else {
                if let since = hr.connectedAt, Date().timeIntervalSince(since) > 10 {
                    return "No heart rate yet: turn on heart rate sharing in Google Health"
                }
                return "Waiting for heart rate…"
            }
            guard let limits = hr.limits else { return "Set your zones in Settings" }
            let zone = limits.zone(for: b)
            return "Zone \(zone) · \(Zone.name(zone)) · \(limits.rangeText(zone))"
        }
    }

    // MARK: Connection status

    private var statusPill: some View {
        let (text, color): (String, Color) = {
            switch hr.state {
            case .connected:           return ("Connected", .green)
            case .connecting:          return ("Connecting…", .orange)
            case .scanning:            return ("Searching…", .orange)
            case .idle:                return ("Not connected", .gray)
            case .bluetoothOff:        return ("Bluetooth off", .red)
            case .unauthorized:        return ("Bluetooth denied", .red)
            }
        }()
        return HStack(spacing: 6) {
            Circle().fill(color).frame(width: 8, height: 8)
            Text(text).font(.subheadline.weight(.medium)).lineLimit(1)
        }
        .fixedSize()
        .padding(.horizontal, 6)
        .foregroundStyle(Color.secondary)
    }

    // MARK: Chart (swipe to change period)

    private var chartCard: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(alignment: .firstTextBaseline) {
                Text(range.title)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(Color.secondary)
                    .contentTransition(.opacity)
                Spacer()
                Text(rangeSummary)
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(Color.secondary)
            }
            .animation(.snappy, value: range)

            TabView(selection: $range) {
                ForEach(ChartRange.allCases, id: \.self) { r in
                    rangeChart(r).tag(r)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .never))
            .frame(height: 190)

            HStack(spacing: 6) {
                ForEach(ChartRange.allCases, id: \.self) { r in
                    Capsule()
                        .fill(r == range ? Color.primary : Color.secondary.opacity(0.4))
                        .frame(width: r == range ? 16 : 6, height: 6)
                }
            }
            .frame(maxWidth: .infinity)
            .animation(.snappy, value: range)
            .accessibilityHidden(true)
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.card, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
    }

    private func rangeChart(_ r: ChartRange) -> some View {
        TimelineView(.periodic(from: .now, by: 1)) { ctx in
            let data = chartPoints(r)
            Chart(data) { p in
                if r == .twoMinutes {
                    AreaMark(x: .value("Time", p.date),
                             yStart: .value("Low", 40),
                             yEnd: .value("BPM", p.bpm))
                        .interpolationMethod(.catmullRom)
                        .foregroundStyle(LinearGradient(colors: [accent.opacity(0.35), accent.opacity(0)],
                                                        startPoint: .top, endPoint: .bottom))
                }
                LineMark(x: .value("Time", p.date),
                         y: .value("BPM", p.bpm),
                         series: .value("Segment", p.segment))
                    .interpolationMethod(.catmullRom)
                    .lineStyle(StrokeStyle(lineWidth: r == .twoMinutes ? 3 : 2, lineCap: .round, lineJoin: .round))
                    .foregroundStyle(accent)
            }
            .chartXScale(domain: ctx.date.addingTimeInterval(-r.span)...ctx.date)
            .chartYScale(domain: 40...max(200, (hr.maxBPM ?? 0) + 10))
            .chartXAxis {
                AxisMarks(values: .stride(by: r.strideUnit, count: r.strideCount)) { _ in
                    AxisGridLine(stroke: StrokeStyle(lineWidth: 0.5))
                        .foregroundStyle(Color.primary.opacity(0.08))
                    AxisValueLabel(format: .dateTime.hour().minute())
                        .foregroundStyle(Color.secondary)
                }
            }
            .chartYAxis {
                AxisMarks(position: .trailing, values: [60, 100, 140, 180]) { _ in
                    AxisGridLine(stroke: StrokeStyle(lineWidth: 0.5))
                        .foregroundStyle(Color.primary.opacity(0.12))
                    AxisValueLabel()
                        .foregroundStyle(Color.secondary)
                }
            }
            .overlay {
                if data.count < 2 {
                    Text(r.emptyText)
                        .font(.subheadline)
                        .foregroundStyle(Color.secondary)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 24)
                }
            }
        }
        .padding(.horizontal, 2)
    }

    private func rawPoints(_ r: ChartRange) -> [HRPoint] {
        switch r {
        case .twoMinutes: return hr.samples.map { HRPoint(date: $0.date, bpm: $0.bpm) }
        case .hour:       return hr.hourPoints
        case .day:        return hr.dayPoints
        }
    }

    /// Breaks the line where data is missing instead of joining the gaps.
    private func chartPoints(_ r: ChartRange) -> [ChartPoint] {
        var segment = 0
        var last: Date?
        var out: [ChartPoint] = []
        for (i, p) in rawPoints(r).enumerated() {
            if let l = last, p.date.timeIntervalSince(l) > r.maxGap { segment += 1 }
            out.append(ChartPoint(id: i, date: p.date, bpm: p.bpm, segment: segment))
            last = p.date
        }
        return out
    }

    private var rangeSummary: String {
        let values = rawPoints(range).map(\.bpm)
        guard !values.isEmpty, let mx = values.max() else { return "" }
        let avg = Int((Double(values.reduce(0, +)) / Double(values.count)).rounded())
        return "avg \(avg) · max \(mx)"
    }

    // MARK: Stats

    private var statsGrid: some View {
        LazyVGrid(columns: [GridItem(.flexible(), spacing: 12),
                            GridItem(.flexible(), spacing: 12)],
                  spacing: 12) {
            StatTile(label: "Minimum", value: hr.minBPM.map(String.init) ?? "--", unit: "bpm")
            StatTile(label: "Maximum", value: hr.maxBPM.map(String.init) ?? "--", unit: "bpm")
            StatTile(label: "Average", value: hr.avgBPM.map(String.init) ?? "--", unit: "bpm")
            TimelineView(.periodic(from: .now, by: 1)) { ctx in
                let end = isConnected ? ctx.date : (hr.lastUpdate ?? ctx.date)
                StatTile(label: "Duration",
                         value: hr.sessionStart.map { formatDuration(end.timeIntervalSince($0)) } ?? "0:00",
                         unit: nil)
            }
        }
    }

    // MARK: Time in zones

    private var zonesCard: some View {
        let total = max(hr.zoneSeconds.reduce(0, +), 1)
        return Card(title: "Time in zones") {
            VStack(spacing: 14) {
                ForEach(Zone.all.reversed(), id: \.number) { z in
                    let seconds = hr.zoneSeconds[z.number]
                    HStack(spacing: 12) {
                        VStack(alignment: .leading, spacing: 1) {
                            Text("Zone \(z.number) · \(z.name)").font(.subheadline.weight(.medium))
                            Text(hr.limits?.rangeText(z.number) ?? "")
                                .font(.caption)
                                .foregroundStyle(Color.secondary)
                        }
                        .frame(width: 140, alignment: .leading)
                        GeometryReader { g in
                            ZStack(alignment: .leading) {
                                Capsule().fill(Color.primary.opacity(0.08))
                                Capsule().fill(z.color)
                                    .frame(width: g.size.width * seconds / total)
                            }
                        }
                        .frame(height: 8)
                        Text(formatDuration(seconds))
                            .font(.subheadline.monospacedDigit())
                            .foregroundStyle(Color.secondary)
                            .frame(width: 54, alignment: .trailing)
                    }
                }
            }
            .animation(.easeOut, value: hr.zoneSeconds)
        }
    }

    // MARK: Action bar

    private var actionBar: some View {
        HStack(spacing: 12) {
            Button(action: primaryAction) {
                Label(primaryTitle, systemImage: busy ? "xmark" : "dot.radiowaves.left.and.right")
            }
            .buttonStyle(PillButton(prominent: !busy))
            .disabled(blocked)

            Button { confirmReset = true } label: {
                Image(systemName: "arrow.counterclockwise")
                    .font(.headline)
                    .frame(width: 44, height: 44)
            }
            .buttonStyle(.bordered)
            .buttonBorderShape(.circle)
            .tint(.primary)
            .disabled(hr.sessionStart == nil)
            .accessibilityLabel("Reset")
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 12)
        .background(.ultraThinMaterial)
    }

    private var primaryTitle: String {
        if isConnected { return "Disconnect" }
        if hr.state == .connecting { return "Cancel" }
        return "Connect Fitbit"
    }

    private func primaryAction() {
        if busy { hr.disconnect() } else { showDevices = true }
    }
}

// MARK: - Chart periods

struct ChartPoint: Identifiable {
    let id: Int
    let date: Date
    let bpm: Int
    let segment: Int
}

enum ChartRange: Int, CaseIterable {
    case twoMinutes, hour, day

    var title: String {
        switch self {
        case .twoMinutes: return "Last 2 minutes"
        case .hour:       return "Last hour"
        case .day:        return "Last 24 hours"
        }
    }
    var span: TimeInterval {
        switch self {
        case .twoMinutes: return 120
        case .hour:       return 3600
        case .day:        return 86400
        }
    }
    /// A longer gap between two points breaks the line.
    var maxGap: TimeInterval {
        switch self {
        case .twoMinutes: return 10
        case .hour:       return 60
        case .day:        return 900
        }
    }
    var strideUnit: Calendar.Component {
        switch self {
        case .twoMinutes: return .minute
        case .hour:       return .minute
        case .day:        return .hour
        }
    }
    var strideCount: Int {
        switch self {
        case .twoMinutes: return 1
        case .hour:       return 15
        case .day:        return 6
        }
    }
    var emptyText: String {
        switch self {
        case .twoMinutes: return "The chart will appear here"
        case .hour:       return "The last hour fills in as you train"
        case .day:        return "History fills in while BetterZone is connected"
        }
    }
}

// MARK: - Zone gauge

struct ZoneGauge: View {
    let current: Int?

    var body: some View {
        HStack(spacing: 6) {
            ForEach(Zone.all.map(\.number), id: \.self) { i in
                VStack(spacing: 6) {
                    Capsule()
                        .fill(Zone.color(i).opacity(current == i ? 1 : 0.22))
                        .frame(height: current == i ? 10 : 6)
                    Text("Z\(i)")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(current == i ? Color.primary : Color.secondary)
                }
                .frame(maxWidth: .infinity)
            }
        }
        .frame(height: 30, alignment: .top)
        .animation(.snappy, value: current)
        .accessibilityHidden(true)
    }
}

// MARK: - Components

/// The main button. Keeps its text readable when disabled, which the system style does not.
struct PillButton: ButtonStyle {
    let prominent: Bool

    func makeBody(configuration: Configuration) -> some View {
        Pill(configuration: configuration, prominent: prominent)
    }

    private struct Pill: View {
        let configuration: Configuration
        let prominent: Bool
        @Environment(\.isEnabled) private var isEnabled

        private var solid: Bool { prominent && isEnabled }

        var body: some View {
            configuration.label
                .font(.headline)
                .foregroundStyle(solid ? Color(.systemBackground) : isEnabled ? Color.primary : Color.secondary)
                .frame(maxWidth: .infinity)
                .frame(height: 56)
                .background(Color(solid ? .label : .systemGray5), in: Capsule())   // Color.primary turns gray on the blurred bar
                .contentShape(Capsule())
                .opacity(configuration.isPressed ? 0.7 : 1)
        }
    }
}

struct Card<Content: View>: View {
    let title: String
    @ViewBuilder var content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text(title)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(Color.secondary)
            content
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.card, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
    }
}

struct StatTile: View {
    let label: String
    let value: String
    let unit: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(label)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(Color.secondary)
            HStack(alignment: .firstTextBaseline, spacing: 4) {
                Text(value)
                    .font(.system(size: 32, weight: .bold, design: .rounded))
                    .monospacedDigit()
                    .contentTransition(.numericText())
                if let unit {
                    Text(unit)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(Color.secondary)
                }
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.card, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
        .accessibilityElement(children: .combine)
    }
}

// MARK: - Sensor picker

struct DeviceSheet: View {
    @EnvironmentObject private var hr: HeartRateManager
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                Section {
                    ForEach(hr.found, id: \.identifier) { p in
                        Button {
                            hr.choose(p)
                            dismiss()
                        } label: {
                            HStack(spacing: 12) {
                                Image(systemName: "heart.circle.fill")
                                    .font(.title2)
                                    .foregroundStyle(Color.primary)
                                Text(p.name ?? "Unnamed sensor")
                                    .foregroundStyle(Color.primary)
                                Spacer()
                                Image(systemName: "chevron.right")
                                    .font(.footnote.weight(.semibold))
                                    .foregroundStyle(.tertiary)
                            }
                        }
                    }
                    if hr.found.isEmpty {
                        HStack(spacing: 12) {
                            ProgressView()
                            Text("Searching for sensors…")
                                .foregroundStyle(Color.secondary)
                        }
                    }
                } footer: {
                    Text("Can't see your Fitbit? Turn on heart rate sharing in the Google Health app and keep the band close to your iPhone.")
                }
            }
            .navigationTitle("Choose a sensor")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
            }
        }
        .onAppear { hr.startScan() }
        .onDisappear { hr.stopScan() }
        .presentationDetents([.medium, .large])
    }
}

// MARK: - Settings

struct SettingsSheet: View {
    @EnvironmentObject private var hr: HeartRateManager
    @Environment(\.dismiss) private var dismiss
    @State private var confirmClear = false
    @State private var editZones = false
    @AppStorage(SettingsKey.voice) private var voiceOn = true
    @AppStorage(SettingsKey.headphonesOnly) private var headphonesOnly = true
    @AppStorage(SettingsKey.holdSeconds) private var holdSeconds = 5
    @AppStorage(SettingsKey.keepAwake) private var keepAwake = true
    @AppStorage(SettingsKey.haptics) private var haptics = true
    @AppStorage(SettingsKey.liveActivity) private var liveActivity = true

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Toggle("Speak zone changes", isOn: $voiceOn)
                    Toggle("Only through headphones", isOn: $headphonesOnly)
                    Picker("Speak after", selection: $holdSeconds) {
                        ForEach([3, 5, 10], id: \.self) { Text("\($0) seconds in the zone").tag($0) }
                    }
                    Button("Test voice") { hr.voice.say(.zone(2), test: true) }
                } header: {
                    Text("Voice")
                } footer: {
                    Text("Sound is going to: \(hr.voice.outputName). Play some music and tap Test voice: the music should dip while it speaks.")
                }

                Section {
                    ForEach(Zone.all, id: \.number) { z in
                        LabeledContent("Zone \(z.number) · \(z.name)", value: hr.limits?.rangeText(z.number) ?? "Not set")
                    }
                    Button("Edit zones") { editZones = true }
                } header: {
                    Text("Zones")
                } footer: {
                    Text("Google Health can adjust your zones over time. If the two apps stop matching, update them here.")
                }

                Section("During a session") {
                    Toggle("Heart rate on Lock Screen", isOn: $liveActivity)
                    Toggle("Keep screen awake", isOn: $keepAwake)
                    Toggle("Vibrate on zone change (app open)", isOn: $haptics)
                }

                Section {
                    Button("Clear history", role: .destructive) { confirmClear = true }
                } header: {
                    Text("History")
                } footer: {
                    Text("The charts only cover times BetterZone was connected. Nothing is saved to Apple Health or Google Health.")
                }

                Section("Fitbit Air") {
                    Text("Turn on heart rate sharing in Google Health before your session, and turn it off afterwards to save battery. BetterZone reconnects on its own to the last band used.")
                        .font(.footnote)
                        .foregroundStyle(Color.secondary)
                }
            }
            .toggleStyle(SwitchToggleStyle(tint: .switchOn))
            .navigationTitle("Settings")
            .navigationBarTitleDisplayMode(.inline)
            .navigationDestination(isPresented: $editZones) {
                ZoneLimitsEditor(current: hr.limits) { limits in
                    hr.save(limits)
                    editZones = false
                }
            }
            .confirmationDialog("Clear the last 24 hours of history?",
                                isPresented: $confirmClear,
                                titleVisibility: .visible) {
                Button("Clear", role: .destructive) { hr.clearHistory() }
            }
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
    }
}

// MARK: - Helpers

/// Black and white, following the phone's appearance. Only the four zones have a color.
extension Color {
    static let screen = Color(.systemGroupedBackground)
    static let card = Color(.secondarySystemGroupedBackground)
    /// Black in light mode. Gray in dark mode, so the white knob stays visible.
    static let switchOn = Color(UIColor { $0.userInterfaceStyle == .dark ? UIColor(white: 0.5, alpha: 1) : .black })
}

func formatDuration(_ s: TimeInterval) -> String {
    let t = max(0, Int(s))
    return t >= 3600
        ? String(format: "%d:%02d:%02d", t / 3600, (t % 3600) / 60, t % 60)
        : String(format: "%d:%02d", t / 60, t % 60)
}

#Preview {
    ContentView().environmentObject(HeartRateManager())
}
