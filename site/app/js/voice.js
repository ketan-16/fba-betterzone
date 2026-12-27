// Speaks short prompts over whatever is playing.
//
// The prompts are small audio files. In Chrome on Android a clip this short lowers the music while it plays, and it
// needs no speech engine. Built-in speech does neither there. On Apple's engine it is the other way around: a clip
// can pause the music, while built-in speech lowers it. Each one is the fallback for the other.
//
// The clips were made with Kokoro (Apache 2.0), voice af_heart. Each starts with a short silence, which lets the
// music dip first and wakes Bluetooth headphones.

const PHRASES = {
  zone1: 'Zone 1',
  zone2: 'Zone 2',
  zone3: 'Zone 3',
  zone4: 'Zone 4',
  lost: 'Heart rate signal lost',
  back: 'Heart rate is back',
};

export class Voice {
  #settings;
  #player = new Audio();
  #clips = {};
  #ready;
  #unlocked = false;
  #speech = window.speechSynthesis;
  #prefersSpeech = 'audioSession' in navigator && !!window.speechSynthesis;
  #utterance;   // Kept, or some browsers forget it halfway through.

  constructor(settings) { this.#settings = settings; }

  /** Loads the clips into memory, so a prompt never waits for the network. */
  prepare() {
    return this.#ready ??= Promise.all(Object.keys(PHRASES).map(async (name) => {
      try {
        const response = await fetch(`voice/${name}.m4a`);
        if (response.ok) this.#clips[name] = URL.createObjectURL(await response.blob());
      } catch { /* Built-in speech takes over. */ }
    }));
  }

  /** Call this inside a tap: Apple's engine only lets a page speak later if it spoke during one. */
  unlock() {
    this.prepare();
    if (this.#unlocked || !this.#prefersSpeech) return;
    this.#unlocked = true;
    const silence = new SpeechSynthesisUtterance(' ');
    silence.volume = 0;
    this.#speech.speak(silence);
  }

  /** `test` ignores the voice setting. */
  async say(name, { test = false } = {}) {
    if (!test && !this.#settings.voice) return;
    await this.prepare();
    this.stop();
    if (this.#prefersSpeech || !this.#clips[name]) return this.#speak(name);
    this.#player.src = this.#clips[name];
    try {
      await this.#player.play();
    } catch (error) {
      if (error.name !== 'AbortError') this.#speak(name);   // Aborted: a newer prompt took over.
    }
  }

  #speak(name) {
    if (!this.#speech) return;
    this.#utterance = new SpeechSynthesisUtterance(PHRASES[name]);
    this.#utterance.lang = 'en-US';
    this.#speech.speak(this.#utterance);
  }

  stop() {
    this.#player.pause();
    if (this.#speech?.speaking) this.#speech.cancel();
  }
}
