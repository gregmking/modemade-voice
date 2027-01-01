# Android dictation

Modemade Voice runs on Android 17 or later. The user supplies a Google AI Studio key on their own device. There is no account service or developer-operated backend. See [privacy](../PRIVACY.md) for the data sent and stored.

## Components

| Component | Responsibility |
|---|---|
| `DictationService` | Android's callbacks, the state of dictation, and what each tap or key does in it |
| `KeyboardController` | Finds the open keyboard and keeps the button on it |
| `KeyboardLayout` | Works out a safe place from Android's own controls |
| `RecordingSession` | One take: microphone, checkpoint, privacy and cancellation |
| `LiveConnection` | The Gemini connection of a take, and its replacement when it drops |
| `SpeechCheck` | Whether someone spoke, and whether the text can be what they said |
| `SpeechDetector` | Silero VAD in plain Kotlin, with its weights in `src/main/resources` |
| `TranscriptDelivery` | The focused field, and one confirmed insertion |
| `RecoveryManager` | History, saved recordings and their retries |

## Keyboard placement

Android [attaches the overlay to the input method window](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#attachAccessibilityOverlayToWindow(int,%20android.view.SurfaceControl)). The service reads [window-relative bounds](https://developer.android.com/reference/android/view/accessibility/AccessibilityNodeInfo#getBoundsInWindow(android.graphics.Rect)) so the button follows the keyboard during transitions. Android owns the hide and keyboard-switcher actions. Covering the arrow would intercept taps and leave its accessibility action underneath.

The navigation row, back key and switcher IDs are internal Android resources. Android's own [layout](https://github.com/aosp-mirror/platform_frameworks_base/blob/main/core/java/android/inputmethodservice/navigationbar/NavigationBarInflaterView.java) gives the row two ends alike: 70 dp for the arrow and 70 dp for the switcher, with the same distance from the edges, which each phone sets for its own corners. While the switcher is hidden its end stays empty, so the button goes there, as the mirror image of the arrow. That needs no margins of our own and nothing for single phone models.

With several keyboards the switcher can show. Then the button goes between the arrow and the bar for gestures, up to 8 dp from the arrow, and can narrow from 56 to 44 dp. The bar belongs to the system UI, and accessibility doesn't report it. It is always in the middle, and its width comes from the system UI's `navigation_home_handle_width`. The bar drawn can be narrower, as on the Nothing A069P (132 dp there, about 48 on the screen), which only leaves more room. If the width can't be read, the widest one known (132 dp) counts.

If neither place is free there is no overlay, and none without an arrow to measure, as an estimate could cover a key or the app, and there is no setting to move the button. That includes three-button navigation, where the system bar holds the controls, and floating keyboards without a row of their own. The tile, the widget and the action button still work there.

For device checks, compare the navigation views in `adb shell dumpsys input_method` with a screenshot. Measured so far, in dp from the left edge:

| Phone | Arrow | Bar for gestures | Button |
|---|---|---|---|
| Nothing A069P | 8–78 | 186–234 seen, 144–276 kept free | 349–405 |
| Pixel 11 Pro | 35–104 | 152–260 | 314–370 |

`KeyboardLayoutTest` holds both, and fails if the button touches the bar or a control.

Turning the phone keeps the overlay and only moves it. A change of density, font size, language or colors makes a new one. The button is drawn again only when its state changes.

## Skins

The installed build decides the skin. `app/src/material` (Pixel), `app/src/nothing` and `app/src/oneui` (Samsung) each supply `SelectedSkin`, `SelectedCapsule`, the license list, `SkinScreens.kt`, the mark and icons, and the colors used outside Compose. Compose screens use modemade-ui components only.

modemade-ui can't draw over other apps, so the button, capsule, widget and tile are Android views in this app. The button and capsule take every color by name from the skin's `colors.xml`, with a dark set in `values-night`: Pixel's follow the wallpaper, and Nothing's and One UI's refer to the `modemade_` colors in modemade-ui where those fit. Each skin lays out the widget from modemade-ui's widget shapes and `modemade_widget_` colors. `LookTest` checks the contrast of both.

The button has its own filled background, since Android gives no reliable keyboard color to match: on Android 17 with Gboard on the Nothing A069P, three opens of a blank editor returned only transparent or missing [background colors](https://developer.android.com/reference/android/view/accessibility/AccessibilityNodeInfo.ExtraRenderingInfo#getBackgroundColor()). In light mode a keyboard with a dark theme of its own can therefore sit close to Nothing's black button, so that and the capsule have a thin gray outline (`overlay_edge`).

`Pill` is the capsule: every state, what each tap does, and how things move. It has no skin of its own. `CapsuleStyle` holds what a skin decides, and `Meter` is what follows the voice:

| | Pixel | Nothing | One UI |
|---|---|---|---|
| Listening | `WaveLine` | `DotGrid`, whose red column says that the microphone is on, and the time | The word, `VoiceBars` and the time, with a light around the capsule (`CapsuleGlow`) |
| Cancel | On the capsule, at its start | A button beside it | On the capsule, at its start |
| Keyboard button while recording | Less round | Same shape, red | Same shape, blue |
| A message | Its button on a plate | The same, and a cross beside the capsule | Its button as plain words, then the cross |

While it listens, the capsule is as wide as it will get (on Pixel 70% of the screen, up to 320 dp, unless its words need more), so nothing moves when the check or the first words come. The row is higher than a message by the same amount at both ends, so its middle stays put. The microphone hears the phone vibrate, as it does when recording starts, so the meter leaves out what was recorded in the 0.4 seconds after that, and the first tenth of a second. It goes by the time of recording, as the levels can arrive late while the app is busy. With the action button held, the buzz waits until a voice could be seen. The recording itself is whole. In a pause the dots lie flat and the wave ripples on, as the microphone is still on. After 5 seconds without a voice, on Pixel, `FinishButton` grows from its end over the free part of the meter until it says Done. Where the meter can't spare the room for the whole word, as with Word for word or on a very narrow screen, the check stays as it is.

On Pixel and Nothing the capsule is at the left, 40% down the screen, and on One UI in the middle, 52% down, where it is clear of most keyboards and the message above them. It stays there whether a keyboard is open or not. Just above the message box was tried on Pixel and dropped.

`ModeMenu` is a window of its own above the keyboard's button, opened by holding it, and `KeyboardController` closes it when the button moves, goes or starts recording. Live words are Gemini's interim text: `GeminiTranscriber` hands it on only when asked, `RecordingSession` holds it back in private fields, and `LiveText` draws it. It never becomes the result.

`App` in `MainActivity.kt` holds the screens and the way back. During setup it skips what is already there. `Look.kt` has short names for the modemade-ui pieces the screens use most. Each skin's `SkinScreens.kt` draws the meter panel of setup, the head of the main page, the choice of mode and the list under it, from the same data. A skin can light the pages that listen (`ListeningPage`), and list recent dictations by day with menus instead of buttons (`SkinRecentMenus`). It can also keep the pages in a list beside the one that is open, on a screen with room for both (`SkinSidePages`). Its `words.xml` has the few texts a skin says in its own way. `Ear` listens for the setup page that shows the microphone works: it measures loudness only, while that page is on the screen, and leaves the microphone to a dictation that is going on. What is typed in a field (key, vocabulary, the try-out) is kept out of the activity's saved state.

## Recording and delivery

1. The keyboard mark, optional hardware key, widget and Quick Settings tile all reach DictationService. It checks eligibility and TranscriptDelivery snapshots the active editor. MicService keeps the microphone foreground notification visible.
2. Each take is a RecordingSession with its own Recorder, Recording, LiveConnection and coroutine lifetime. AudioRecord produces 100 ms chunks of mono 16 kHz signed 16-bit little-endian PCM. Capture begins independently of the network. The recorder writes bounded blocks and signals a single writer. Notifications can coalesce because the writer keeps its own byte offset.
3. GeminiTranscriber opens a fresh TLS WebSocket for each take. It sends the user credential in the upgrade header. Setup selects `models/gemini-transcribe-live-1`, TEXT, SMART or VERBATIM, the custom vocabulary, manual activity detection and automatic language detection. It never supplies source text. Credential verification stops at setup acknowledgement.
4. After `setupComplete`, the writer sends `activityStart` and ordered PCM frames. On release, the recorder drains, the buffer freezes, and the writer sends the final bytes before `activityEnd`. In SMART mode each finalized `inputTranscription` replaces the current result. In VERBATIM mode it is added to it. Interim text is never the result, only evidence for it (step 5). An empty final clears the result. Text may still follow `generationComplete`, but not `turnComplete`. A missing final, timeout or interrupted turn is a failure, except that a missing final with less than half a second of speech, and no interim text either, is an empty result.
5. Gemini is a generative model. Without speech it can answer like an assistant ("How can I help you?") instead of returning nothing, and it reports no confidence. `SpeechCheck` never judges what a text says, only whether someone spoke. `SpeechDetector` runs [Silero VAD](https://github.com/snakers4/silero-vad) on the recording. Speech is at least three pieces of 32 ms that it finds likely, no more than a quarter of a second apart. A take without speech, in which Gemini reported no interim words either, is not used: nothing is typed, copied or kept, and the capsule closes. After that, a final text needs two of three: speech in the sound outside the 0.4 seconds after each buzz of the phone (which sounds like a short hum), interim words, and a length that anyone can say within the recording (45 letters a second, over twice as fast as quick speech). Each can be wrong alone: a whisper isn't always found, interim words can come late, and SMART can write more than was said. With only the first or second of these, the text can't be what was said, so that is a failure of this recording alone (422) and can be tried again. Otherwise the text is dropped, as is punctuation alone without interim words. An answer to what was said, instead of the words themselves, isn't noticed. Noise that Silero takes for speech, such as a television, still counts as speech. Saved recordings are always sent, and their text is checked in the same way. When the phone buzzed isn't saved with them, so their first 0.8 seconds count as a buzz.
6. SMART can interpret commands as edits. The editor only receives the finished text for this take. TranscriptDelivery checks focus, editor revision, composition, selection and nearby text locally. A single-line field flattens line breaks. Tidy handles surrounding whitespace. The app avoids repeating unconfirmed inserts. Confirmed insertions and successful copies dismiss the pill immediately. Cancelled recordings of at least two seconds briefly offer Undo.
7. LiveConnection replaces a connection that drops while the microphone is on, with growing pauses. A new session has none of the earlier audio, so the writer starts over from the first sample. It sends the last ten seconds at once and anything older at four times the speed of speech, at most three times per recording. Google documents no rate for this, so treat it as unproven until the device checklist passes. Refusals (key, quota, invalid request) are not repeated. Once recording stops, a failure goes to History.
8. A disconnecting service saves the whole eligible recording before it retires the checkpoint. The Outbox sends it when the service is back. After a crash only complete checkpoint intervals remain, and those need a tap.
9. Eligible failures are encrypted in History. Outbox retries pending recordings serially, with bounded delays on network and transient service failures. None starts during a take, but one that is under way goes on. A new key starts them again. Replay sends PCM at recording speed into a new independent session, with the mode and vocabulary set at that time. A background result goes to history and may be offered for copying. It never types into a newly focused field.

## Writing for Modemade Search

`SearchRecognizer` is an Android `RecognitionService` that takes sound from Modemade Search and returns text, through the same `LiveConnection` as a dictation. The `Recording` is only in memory, and nothing reaches the outbox, history or checkpoints. It reports a connection that is lost for good at once, so that Search can go on without it.

It is off until a Gemini key is saved, which is also how Search sees whether Voice is ready. Android refuses to connect anyone to a recognizer without the `android.speech.RecognitionService` intent filter, even by name, so it has one. Other apps can therefore see it, but it turns them away, and `selectableAsDefault` keeps it from becoming the phone's own recognizer. It names Search as the one that uses the microphone (`setNextAttributionSource`), so it also works while Voice's button is off or its own microphone permission is missing. The two apps have different signing keys and can't share a permission, so it checks the caller's certificate instead. Debug builds made on one computer have the same certificate, which counts too.

## Constraints

The app limits recordings to 570 seconds to allow time within the ten-minute connection limit. SMART has an 8,192-token output limit. Long results can be truncated, and recognition and formatting are fallible. SMART keeps no word-for-word record beside its result. VERBATIM is the choice for that. Review long or sensitive results.

## Verification

Run the Gradle tasks in [CI](../.github/workflows/ci.yml). GeminiTranscriberTest uses a local WebSocket server and synthetic audio. No API key is needed to build or test. See the [device checklist](phone-checklist.md) for Android keyboard behavior and real-service checks.

## Google references

- [Live transcription protocol](https://aistudio.google.com/docs/live-api/live-transcribe)
- [Model limits and pricing](https://aistudio.google.com/docs/models/gemini-transcribe-live-1)
- [Gemini API terms](https://ai.google.dev/gemini-api/terms)
- [Credential handling](https://ai.google.dev/gemini-api/docs/api-key)
