# Source and notices

The dictation engine and its tests come from Greg King's MIT-licensed Sooner Said 2.1.1 (commit `01c83f6`). Copyright (c) 2026 Greg King. Its repository has since been deleted. Not carried over: its name, quote marks, colors, handwriting, screens and the Schibsted Grotesk typeface.

Changed in the copied files, apart from the package, log tags, window titles and storage key name:

- `Pill` has a new layout with a finish button, and gets its shape and voice graphic from the skin's `CapsuleStyle`. `Meter` with `WaveLine`, `DotGrid` or `VoiceBars` replaces `PenLine`. `FinishButton` is the check, which steps forward once the voice has been gone for 5 seconds.
- `PillColors`, `KeyboardBar`, `Motion` (its dots) and the widget take colors, icons and typeface from the skin. `Swap` is gone.
- `KeyboardController` also makes a new button when the wallpaper colors change.
- Holding the keyboard button opens the new `ModeMenu`. This changed `KeyboardBar`, `KeyboardController`, `KeyboardLayout` and `DictationService`.
- Live words, off at first, pass Gemini's interim text through `GeminiTranscriber`, `LiveConnection` and `RecordingSession` to `Pill`, which draws it with the new `LiveText`. `Settings` holds the switch. Interim text is never saved or typed.
- `SpeechCheck` is new. With it, `DictationService`, `LiveConnection`, `RecoveryManager` and `RecordingSession` drop a recording without a voice, and text that Gemini made up. `GeminiTranscriber` reports whether the interim text had words for that, and `Recording` notes when the phone vibrated.
- `Recorder` measures loudness around the average of the sound, and the meter leaves out the start of a recording and the moments when the phone vibrates.
- `KeyboardBarTest` checks the skin's colors instead of blue. `LookTest` is new, and `ScreensTest` and `FlowTest` are rewritten for the new screens.
- The screens (`MainActivity`, `Home`, `Setup`, `Recent`, `Ways`, `TranscriptionOptions`, `Diagnostics`, `Look`) keep the steps and most texts, with a new design on modemade-ui. Setup has one more, `HearYou`, which shows with `Ear` that the microphone works. Mode, vocabulary, the key and the history settings are together under Dictation and privacy.

`SpeechDetector` follows [Silero VAD](https://github.com/snakers4/silero-vad) 6.3 (MIT, copyright (c) 2020-present Silero Team) and uses the weights of its 16 kHz model, which `tools/silero-weights.py` copies to `silero_vad_16k.bin`. Its license is in every build and readable in the app.

modemade-ui carries the licenses of its fonts and icons: Google Sans Flex (OFL 1.1), Material Symbols (Apache 2.0) and MaterialKolor (MIT) in the Pixel build; Geist and Geist Serif (OFL 1.1) and Lucide (ISC/MIT) in the Nothing build; Figtree (OFL 1.1) in the One UI build. Each is readable in the app under Open-source licenses.
