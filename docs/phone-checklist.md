# Try it on a phone

What the automatic tests can't see. Go through it with the release build before publishing, and note the phone, Android
version and keyboard next to anything that is off.

## Update

- [ ] Install over the previous release: the key, the settings and the accessibility switch are as they were
- [ ] The main page is right about what is missing, also after its permission is taken away

## Screens

- [ ] A fresh install: setup goes from step to step, skips what is already allowed, and comes back from Android's settings by itself
- [ ] Back, by gesture and by button, leads to where a page was opened, at the same place in it
- [ ] Setup, after the microphone: the wave or dots move with a voice and lie flat without one, the system microphone sign goes when the page or the app is left, and with microphone access off for all apps the page says there is no sound
- [ ] Launch: the mark draws itself and hands over to the page without a jump, in light and dark
- [ ] With another dictation button switched on (Sooner Said, or the other build), setup and Setup check say so
- [ ] A word added under Vocabulary is still there unsaved after turning the phone, and saved after a restart
- [ ] TalkBack reads every page in order, with the mode, switches and steps as what they are

## Mode menu and live words

- [ ] Holding the keyboard button opens the menu above it, letting go leaves it open, and a tap beside it only closes it: nothing is typed
- [ ] The chosen mode is used for the next dictation, and Home shows it
- [ ] Closing the keyboard, turning the phone or locking it closes the menu
- [ ] With live words on, they grow upwards in both modes, and the buttons stay in place
- [ ] In a private browser tab no live words show, also when a dictation started elsewhere

## Phones and keyboards

- [ ] Pixel with Gboard
- [ ] Samsung with Samsung Keyboard
- [ ] A phone with SwiftKey, or another keyboard
- [ ] Three navigation buttons, and a floating keyboard: the button is in the row with the arrow, or not there at all
- [ ] With a second keyboard switched on, so that Android shows its switcher: the button is between the arrow and the bar for
      gestures and touches neither. With one keyboard it is across from the arrow
- [ ] Turn the phone back and forth ten times with the keyboard open: the button stays in its row and takes taps
- [ ] Landscape, a floating or one-handed keyboard, and a tablet or foldable if there is one
- [ ] One UI on a foldable or tablet: the list beside the pages, folding on a page further in, typing beside the list, and TalkBack reading the list before the page
- [ ] Android 17 or later: the button slides in and out as one with the keyboard, also when reopened at once, after turning
      the phone, after a dictation, after a password field, and when an app opens with the keyboard after another app was
      swiped away with it. It keeps its place in the keyboard while the app is swiped up, held, and in recent apps.

- [ ] The pill comes and goes without a flicker, stays in one place when the keyboard opens or closes, and is clear of the
      camera and the navigation bar in landscape
- [ ] The check finishes, the cross cancels, and neither is hit by accident while typing or scrolling
- [ ] Start in a quiet room without a word, with the keyboard button and by holding the action button: the dots stay flat and the wave only ripples, also while the phone buzzes
- [ ] The wave or dots follow a quiet and a loud voice, and stand still with animations off. In a pause the dots lie flat and the wave ripples on. On Pixel the check stays as it is through a short pause, and after 5 seconds without a voice it grows until it says Done (not in Word for word, where there is no room). A tap on either half of it finishes
- [ ] After a dictation with the keyboard's button, its three dots move until the text is in (a soft wave on Pixel, one dot at a time on Nothing, a soft wave on One UI), and stand still with animations off. Checking a key and sending a saved recording show a small sign beside their words
- [ ] On One UI the capsule is in the middle and glows while the microphone is on, and only then. It stands clear of the keyboard and of the message being written
- [ ] On a Samsung phone with its own keyboard: whether the button shows, and where
- [ ] The app beside, above and below the pill still takes taps, and the keyboard stays open
- [ ] Nothing of the pill is on the lock screen, also when the phone is locked in the middle of a take
- [ ] Close the keyboard mid-dictation. Capture goes on, and the text still goes in at the cursor. Switch apps instead, and the pill offers **Copy** and leaves the clipboard alone until then.

On each: the button is across from the arrow that hides the keyboard, covers no key and no part of the bar for gestures, keeps its size, and goes away with the keyboard.

## Typing

- [ ] WhatsApp, Gmail, Chrome's address bar, Google Docs, Slack: the text arrives once, in the right spot
- [ ] A minute of rambling talk, with stumbles and a sentence said twice: those go, every other word stays
- [ ] In the middle of a sentence, and over selected text
- [ ] After insertion or copy, the pill fades away and immediately lets touches through. Check with animations disabled as well.
- [ ] With automatic copying off, tap Copy and check that the pill dismisses and the text pastes.
- [ ] Verbatim: the same rambling minute keeps its stumbles. A pause in the middle loses and repeats nothing
- [ ] Custom vocabulary: a name that was misheard before is right, also in a retry
- [ ] Start in a normal field, pass through a private one and come back: nothing is saved. Start again and go to a password field: recording stops, what was said before is under Recent dictations, and the pill offers it in the next normal field
- [ ] With **Save recent dictations** off, nothing new is listed, also after a failure
- [ ] No button in a password field, and a private browser tab adds nothing to "Recent dictations"

## Recording

- [ ] Music pauses, and goes on afterwards
- [ ] The screen stays on for longer than its usual timeout, and goes off normally afterwards
- [ ] The phone buzzes after 8 min 30 s and finishes recording at 9 min 30 s
- [ ] A call in the middle: what was said before it is typed
- [ ] A Bluetooth headset is connected
- [ ] Cancel, then **Undo**

## Ways to start

- [ ] Widget on the home screen: tap, talk, tap. The pill fades and the result can be pasted. It changes color while recording, also when started with something else. Two cells wide, it also shows the time from the moment it listens
- [ ] Quick settings tile over an app with a field: the shade closes, and the text goes in the field
- [ ] Action button, held with and without a keyboard: the first word is there, and letting go finishes. A short press does nothing
- [ ] Volume keys, and typing on a Bluetooth keyboard, are as quick as ever with a button chosen
- [ ] "Dictate" as an app, from the phone's own button setting

## Modemade Search

- [ ] With a key saved, Search offers Use Modemade Voice. Without one it doesn't
- [ ] Talk to Search with it on, with long pauses: words appear, and the final text is as clean as a dictation
- [ ] The same with Voice's button off, and with its microphone permission taken away
- [ ] Speech in other apps still uses the same recognizer as before, not Voice
- [ ] Nothing of it is in Recent dictations
- [ ] Dictating with Voice itself works as before afterwards
- [ ] It isn't among the phone's voice input choices

## Without a connection

- [ ] Airplane mode: the pill says "Not sent" and offers to try again, the main screen says why, and the button works again after a few seconds
- [ ] Two recordings are waiting under "Recent dictations", also after a restart of the phone
- [ ] Back online: both become text, and the pill offers to copy. **Try again** says that it is sending, and a new dictation doesn't stop it
- [ ] From Wi-Fi to mobile data in the middle of a sentence
- [ ] Airplane mode for 20 seconds in the middle of a two-minute recording: the pill says it records locally, goes back to
      the level bars, and the text is complete. The debug log shows `reconnect`. Note how long finishing takes
- [ ] Switch the accessibility service off while recording, then on again: the whole recording becomes text under "Recent dictations"

## Gemini

- [ ] Verify a fresh key, reject an invalid key, remove the saved key, then reconnect.
- [ ] Start, say nothing and stop, in a quiet room, with a fan or music on, and in both modes, ten times each: nothing is typed or copied, and the pill closes. Then whisper, and say only "yes": both arrive. Also hold the action button for half a second to three seconds without speaking, ten times, moving the phone in the hand: nothing is typed.
- [ ] Check very short messages, soft endings, long pauses and a stop during connection setup.
- [ ] Dictate “Delete the previous paragraph” and “Write me a short email”. Record any change of intent. No earlier text outside the selected range should change.
- [ ] Dictate a list, a correction, numbers and names. Check emphasis and negation.
- [ ] Check quota errors and retry on a restored connection. Delete a pending item mid-replay.

## Android 17 attachment acceptance

Install the debug build, enable its accessibility service and use a software keyboard. Run `./gradlew :app:connectedMaterialDebugAndroidTest`. If Android stops the service when instrumentation starts, switch the debug accessibility service off and on within 90 seconds. The test opens two same-ID fields and a password field. It checks focus, requested surface visibility and input lifecycle. It cannot establish that the compositor actually showed the pixels.

The test ends by stopping the app, after which Android lists the service as crashed and shows no button although its switch is on. Install the build again with `adb install -r` or switch the service off and on. `adb shell am force-stop` switches the service off altogether.

- [ ] Tap both edges and center. Tap adjacent keys, Back, hide, gestures and switcher. Check touch follows the button throughout rotation and resize.
- [ ] Verify TalkBack traversal, switch access, RTL, large font, disabled animation and dark keyboard on light OS.
- [ ] Film open/close and interrupted Back. Compare 20 cycles, median and p95 motion drift. Target under two display frames and zero stranded pixels or touch targets.
- [ ] Switch chats, move cursor, change selection, compose CJK text and switch apps during finalization. Never replace a new selection or repeat an uncertain commit.
- [ ] Test Stop from notification, rapid cancel/restart, lock, mic privacy toggle, Bluetooth disconnect and service disable. Check audio never continues without an active control.
- [ ] Kill during save, delete during retry, exercise low storage and clear history. Check private editors never persist text or audio.
- [ ] Test mixed language, loud onset/quiet ending, exact prices, phone numbers and a maximum-length take. Measure tap to first sample and stop to final delivery separately.

### Local timing

Capture one configuration per run with `adb logcat -T 1 -v raw -s VoiceTiming:D > timing.txt` and stop with Ctrl+C. In PowerShell use `Get-Content timing.txt | python tools/timing.py`. Keep logs local. Debug events include elapsed milliseconds, state, surface geometry and outcome only. Compare at least 20 runs per keyboard, size, network and device. The start event precedes microphone startup. The drained event follows recorder shutdown and audio capture. The report marks a stage that misses its target:

| Stage | Median | p95 |
|---|---|---|
| Start to first audio, warm | 300 ms | 600 ms |
| Start to first audio, first take after starting the phone | 1,000 ms | 1,500 ms |
| Stop to transcript, takes up to 30 seconds on Wi-Fi | 1,500 ms | 3,000 ms |

Attachment records the request, so use frame recordings for visible timing. Separate retries from successful first attempts.
