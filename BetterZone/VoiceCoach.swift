import AVFoundation
import os

/// Speaks short prompts over whatever is playing, lowering the music while it talks.
///
/// Phrases are rendered to audio files once and then played back, because live speech
/// can be cut off when the screen locks. Live speech is only the fallback.
final class VoiceCoach: NSObject {

    enum Phrase: Hashable {
        case zone(Int)
        case signalLost
        case signalBack

        static let all: [Phrase] = [.zone(1), .zone(2), .zone(3), .zone(4), .signalLost, .signalBack]

        var text: String {
            switch self {
            case .zone(let n): return "Zone \(n)"
            case .signalLost: return "Heart rate signal lost"
            case .signalBack: return "Heart rate is back"
            }
        }
        var fileName: String {
            switch self {
            case .zone(let n): return "zone\(n)"
            case .signalLost: return "lost"
            case .signalBack: return "back"
            }
        }
    }

    private let logger = Logger(subsystem: "com.fba.betterzone", category: "voice")
    private let session = AVAudioSession.sharedInstance()
    private let folder = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("voice-1", isDirectory: true)
    private let speaker = AVSpeechSynthesizer()
    private var renderer: AVSpeechSynthesizer?
    private var player: AVAudioPlayer?

    override init() {
        super.init()
        speaker.delegate = self
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        render(Phrase.all)
    }

    // MARK: Where sound goes

    /// Name of the current output, such as "AirPods Pro" or "Speaker".
    var outputName: String { session.currentRoute.outputs.first?.portName ?? "nothing" }

    private var onPhoneSpeaker: Bool {
        let outputs = session.currentRoute.outputs.map(\.portType)
        return outputs.isEmpty || outputs.contains(.builtInSpeaker) || outputs.contains(.builtInReceiver)
    }

    // MARK: Speaking

    /// `test` ignores the voice and headphone settings.
    func say(_ phrase: Phrase, test: Bool = false) {
        let settings = UserDefaults.standard
        if !test {
            guard settings.bool(forKey: SettingsKey.voice) else { return log(phrase, "voice off") }
            if settings.bool(forKey: SettingsKey.headphonesOnly), onPhoneSpeaker {
                return log(phrase, "no headphones")
            }
        }
        do {
            try session.setCategory(.playback, mode: .voicePrompt,
                                    options: [.duckOthers, .interruptSpokenAudioAndMixWithOthers])
            try session.setActive(true)
        } catch {
            // Usually a phone call. Stay quiet.
            return log(phrase, "audio unavailable: \(error.localizedDescription)")
        }
        player?.stop()
        if let clip = try? AVAudioPlayer(contentsOf: url(phrase)) {
            player = clip
            clip.delegate = self
            clip.prepareToPlay()
            // A short lead lets the music dip first and wakes Bluetooth headphones.
            if clip.play(atTime: clip.deviceCurrentTime + 0.35) { return log(phrase, "clip") }
        }
        player = nil
        speaker.speak(utterance(phrase))
        log(phrase, "live speech")
    }

    func stop() {
        player?.stop()
        speaker.stopSpeaking(at: .immediate)
        release()
    }

    /// Hands audio back so the music returns to full volume.
    private func release() {
        player = nil
        try? session.setActive(false, options: .notifyOthersOnDeactivation)
    }

    /// Readable from a Mac with: idevicesyslog -m VOICE
    private func log(_ phrase: Phrase, _ outcome: String) {
        logger.notice("VOICE \(phrase.fileName, privacy: .public) -> \(outcome, privacy: .public)")
        #if DEBUG
        print("VOICE \(phrase.fileName) -> \(outcome)")
        #endif
    }

    // MARK: Preparing the clips

    private func url(_ phrase: Phrase) -> URL { folder.appendingPathComponent(phrase.fileName + ".caf") }

    private func utterance(_ phrase: Phrase) -> AVSpeechUtterance {
        let u = AVSpeechUtterance(string: phrase.text)
        let phoneLanguage = AVSpeechSynthesisVoice.currentLanguageCode()
        u.voice = AVSpeechSynthesisVoice(language: phoneLanguage.hasPrefix("en") ? phoneLanguage : "en-US")
        return u
    }

    /// Renders missing clips one after another.
    private func render(_ phrases: [Phrase]) {
        guard let phrase = phrases.first else { renderer = nil; return }
        let rest = Array(phrases.dropFirst())
        let target = url(phrase)
        guard !FileManager.default.fileExists(atPath: target.path) else { return render(rest) }

        let partial = folder.appendingPathComponent(phrase.fileName + "-partial.caf")
        try? FileManager.default.removeItem(at: partial)
        let synth = AVSpeechSynthesizer()
        renderer = synth
        var file: AVAudioFile?
        var finished = false
        synth.write(utterance(phrase)) { [weak self] buffer in
            guard !finished, let pcm = buffer as? AVAudioPCMBuffer else { return }
            var complete = false
            if pcm.frameLength > 0 {
                do {
                    if file == nil {
                        file = try AVAudioFile(forWriting: partial, settings: pcm.format.settings,
                                               commonFormat: pcm.format.commonFormat,
                                               interleaved: pcm.format.isInterleaved)
                    }
                    try file?.write(from: pcm)
                    return
                } catch {
                    finished = true
                }
            } else {
                finished = true          // An empty buffer marks the end.
                complete = file != nil
            }
            file = nil                   // Closes the file.
            DispatchQueue.main.async {
                if complete { try? FileManager.default.moveItem(at: partial, to: target) }
                self?.render(rest)
            }
        }
    }
}

extension VoiceCoach: AVAudioPlayerDelegate {
    func audioPlayerDidFinishPlaying(_ finished: AVAudioPlayer, successfully flag: Bool) {
        DispatchQueue.main.async { if self.player === finished { self.release() } }
    }
}

extension VoiceCoach: AVSpeechSynthesizerDelegate {
    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        DispatchQueue.main.async { if self.player == nil { self.release() } }
    }
}
