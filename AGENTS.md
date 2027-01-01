# Modemade Voice agent guide

Android dictation app for the Modemade family. It adds a button to the keyboard already in use, records through a microphone foreground service and connects directly to Gemini Live with the owner's own key. There is no backend.

## Ownership

- `app/src/main`: all behavior, shared by every skin. `app/src/material`, `app/src/nothing` and `app/src/oneui`: only what a skin supplies. Never fork behavior per skin.
- `modemade-ui/` is a submodule pinned to a reviewed commit. Don't edit it here or follow a branch. Shared components are changed in their own repository.
- The Nothing and One UI builds stay free of Material 3 (`checkSkinIsolation` checks it).
- Never copy OEM assets, fonts or artwork.

## The engine comes from Sooner Said

Recording, the Gemini connection, delivery, encryption, recovery and keyboard placement came from Sooner Said 2.1.1 (`01c83f6`), a separate app whose repository has since been deleted. The files keep their original names, and the changes made here are listed under those names in [NOTICE.md](NOTICE.md). Avoid renaming or restructuring them without a reason.

Read [docs/architecture.md](docs/architecture.md) before changing dictation, [PRIVACY.md](PRIVACY.md) before changing data handling, and [docs/phone-checklist.md](docs/phone-checklist.md) for checks on a phone.

## Build and verify

JDK 21 and the Android SDK from `app/build.gradle.kts`; `gradlew.bat` on Windows. minSdk 37 is needed for the button's window: don't lower it.

```sh
./gradlew :app:lintMaterialDebug :app:lintNothingDebug :app:lintOneuiDebug
./gradlew :app:testMaterialDebugUnitTest :app:testNothingDebugUnitTest :app:testOneuiDebugUnitTest
./gradlew :app:assembleMaterialDebug :app:assembleNothingDebug :app:assembleOneuiDebug
./gradlew :app:assembleMaterialDebugAndroidTest :app:assembleNothingDebugAndroidTest :app:assembleOneuiDebugAndroidTest
./gradlew :app:checkSkinIsolation --no-configuration-cache
```

Release builds are made only for a release, by the Release check workflow: start it from the Actions tab on `main`, or push a version tag. It also checks the built apps with `modemade-ui/scripts/check_release.py` (permissions against `tools/permissions.txt`), and signs and publishes nothing. After a dependency update, run it before the release to see any new permission.

A new checkout needs `git submodule update --init` and an SDK path in `ANDROID_HOME`, since `local.properties` doesn't reach the included build. Tests use synthetic audio and a local server, so no key is needed. For visual changes, look at the renders in `app/build/screens/`. Say which checks were not run, above all those that need a phone.

## Preserve these invariants

- **Keyboard and capture:** use window-relative geometry and fail closed when a safe slot is unknown; never cover IME controls, gesture bar or keys. Keep all triggers routed through the service. Recorder callbacks are off the main thread, but service state and UI are main-thread owned. Capture must remain controllable and stop on lock, loss of microphone control, or service teardown; stale callbacks must not act on a newer take. Keep recording independent of network setup; drain before finalizing and retain bounded audio buffers.
- **Protocol and delivery:** preserve ordered PCM audio, stop/final-frame ordering, SMART replacement vs VERBATIM accumulation, and bounded reconnect replay. A replacement live session replays from the beginning of the recording. Never send editor/selection text or history to Gemini. Check editor epoch, revision, selection and composition before committing; never retry an uncertain insert or type a recovered result into a newly focused field.
- **Privacy and recovery:** password fields block starting; a take that passes through a private/unknown editor must not persist audio or text. Honor the save-history setting, retire checkpoints when a take becomes private or saving is disabled, and do not auto-copy private results. Keep credential, history and saved audio encryption and backup exclusion intact. Never log audio, transcripts, editor context, vocabulary or keys. Keep retries serialized, retention independent of upload eligibility, cooldowns intact on ordinary wake-ups, credential refusals blocked until an appropriate reset, and deleted items from reappearing after an in-flight retry. Use `GeminiTranscriberTest`, `OutboxTest` and `HistoryTest` for protocol, retry and storage regressions.
- Use existing Kotlin/service boundaries and coroutine cancellation conventions; keep user-visible strings in resources.

## Changes

No signing, tags, releases or publishing without the owner's direction. Keep `local.properties`, `keystore.properties`, keys and builds out of commits.
