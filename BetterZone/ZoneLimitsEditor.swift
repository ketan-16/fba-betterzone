import SwiftUI

/// Where the user enters the bpm at which each zone starts.
struct ZoneLimitsEditor: View {
    let onSave: (ZoneLimits) -> Void

    @State private var zone2: String
    @State private var zone3: String
    @State private var zone4: String
    @State private var age = ""
    @State private var resting = ""

    init(current: ZoneLimits?, onSave: @escaping (ZoneLimits) -> Void) {
        self.onSave = onSave
        _zone2 = State(initialValue: current.map { String($0.zone2) } ?? "")
        _zone3 = State(initialValue: current.map { String($0.zone3) } ?? "")
        _zone4 = State(initialValue: current.map { String($0.zone4) } ?? "")
    }

    private var draft: ZoneLimits? {
        guard let a = Int(zone2), let b = Int(zone3), let c = Int(zone4) else { return nil }
        return ZoneLimits(a, b, c)
    }
    private var estimate: ZoneLimits? {
        guard let age = Int(age), let resting = Int(resting) else { return nil }
        return ZoneLimits(age: age, restingBPM: resting)
    }
    private var allFilled: Bool { ![zone2, zone3, zone4].contains("") }

    var body: some View {
        Form {
            Section {
                row("Zone 2 (Moderate) starts at", $zone2, unit: "bpm")
                row("Zone 3 (Vigorous) starts at", $zone3, unit: "bpm")
                row("Zone 4 (Peak) starts at", $zone4, unit: "bpm")
            } header: {
                Text("Your zones")
            } footer: {
                if allFilled && draft == nil {
                    Text("Each zone must start higher than the one before it, between 40 and 230 bpm.")
                        .foregroundStyle(Color.red)
                } else {
                    Text("Copy these from Google Health so both apps agree. Anything below zone 2 counts as zone 1.")
                }
            }
            Section {
                row("Age", $age, unit: "years")
                row("Resting heart rate", $resting, unit: "bpm")
                Button("Fill in my zones") {
                    guard let e = estimate else { return }
                    zone2 = String(e.zone2)
                    zone3 = String(e.zone3)
                    zone4 = String(e.zone4)
                }
                .disabled(estimate == nil)
            } header: {
                Text("Don't know them?")
            } footer: {
                Text("Uses the method Google publishes: 40%, 60% and 85% of the range between your resting and maximum heart rate. Google Health may differ by a few bpm.")
            }
        }
        .scrollDismissesKeyboard(.interactively)
        .navigationTitle("Heart rate zones")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .confirmationAction) {
                Button("Save") { if let draft { onSave(draft) } }
                    .disabled(draft == nil)
            }
        }
        .preferredColorScheme(.dark)
    }

    private func row(_ label: String, _ value: Binding<String>, unit: String) -> some View {
        HStack {
            Text(label)
            Spacer()
            TextField("–", text: value)
                .keyboardType(.numberPad)
                .multilineTextAlignment(.trailing)
                .frame(width: 60)
                .accessibilityLabel(label)
            Text(unit).foregroundStyle(Color.secondary)
        }
    }
}
