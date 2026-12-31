# Modemade Voice privacy

Modemade Voice has no account system, backend, ads, analytics or crash reporting. It connects directly to Google using the Gemini API key you enter.

## What Google receives

The app verifies your key with a Gemini Live session without microphone audio. When you dictate, the app streams microphone audio. If you save vocabulary, the terms are encrypted on the device and included in each new transcription and retry. Key verification does not send those terms. Google detects the language and returns formatted text. A new session starts for each recording. The app does not send the text around the cursor, your selection, the active app name or your dictation history.

While you set the app up, one page shows that the microphone hears you. It only measures how loud it is, for as long as that page is on the screen. That sound is not kept or sent.

Cancel stops the stream. It cannot withdraw data already transmitted. If the connection drops while you speak, the app reconnects and sends the recording again from its start, at most three times. Retrying a recording also sends its audio again using the current key. Your Google project may incur charges.

Check the [Gemini API terms](https://ai.google.dev/gemini-api/terms) for data use, retention and regional exceptions. Google may use unpaid API submissions to improve its products and human reviewers may see them. Avoid sensitive dictation. Google describes separate data protections and limited logging for paid services.

## Modemade Search

If you turn on **Use Modemade Voice** in Modemade Search, Search sends what its microphone hears to this app while you talk to it. Voice passes the sound on to Google in the same way as a dictation, with your key, your vocabulary and the mode you chose. It keeps none of it: no history, no checkpoint and no recording to try again. Only Modemade Search can do this. Voice checks its certificate, and doesn't turn on the microphone itself.

## What stays on your phone

- The API key, ten most recent completed dictations and saved recordings use Android Keystore-backed encryption. The running app can access your key. Settings and the last error category are in private app storage. Android backup is disabled.
- With saving enabled, the app writes encrypted five-second checkpoints during eligible recordings. Success and cancellation retire the checkpoint. After a crash you can manually retry the saved portion. If the accessibility service is switched off mid-recording, the app keeps the recording and sends it once the service is back. Undo briefly keeps canceled audio in memory. If transcription fails, the app can save encrypted audio and retry automatically. Pending recordings expire after seven days on the next startup or retry check. Delete them under **Recent dictations**. Clear the history separately.
- Password fields block new recordings. A private editor that asks keyboards not to remember content still uses Google for dictation. The app retires the checkpoint and excludes the entire dictation from history and pending files once it encounters a private editor. Entering a password field stops capture, and only what was said before it is used. Turning off saving under **Dictation and privacy** stops new history, checkpoints and automatic retries. Existing items can be deleted separately.
- The accessibility service checks the focused field, keyboard and nearby text locally to position the button, avoid unsafe fields, insert text and verify delivery. It can recognize a hardware button you select. It does not log keystrokes.
- Live words are off by default. When you turn them on, the capsule shows the interim text Google already sends while you talk. The app does not save or log it, and hides it for the rest of a dictation that starts in or enters a private field. Anyone who can see your screen, or a screen recording, can read it.
- When you start without an editor, the app may copy the result to the system clipboard. You can turn off automatic copying under **Ways to start**. Other apps with clipboard access may see copied text.
- Diagnostic logs include timings, state changes and error categories. The app does not log microphone audio, Gemini messages, text field contents or API keys.
