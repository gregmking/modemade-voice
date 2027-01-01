# Contributing to Modemade Voice

Clone with `--recurse-submodules`, or run `git submodule update --init`. You need JDK 21, the Android SDK 37.2 and a phone with Android 17 to try the app.

```sh
./gradlew :app:installMaterialDebug
./gradlew :app:installNothingDebug
./gradlew :app:installOneuiDebug
```

| Variant | Application ID | Signing |
| --- | --- | --- |
| materialDebug | com.gregmking.modemade.voice.material.debug | Android debug key |
| nothingDebug | com.gregmking.modemade.voice.nothing.debug | Android debug key |
| oneuiDebug | com.gregmking.modemade.voice.oneui.debug | Android debug key |
| materialRelease, nothingRelease, oneuiRelease | com.gregmking.modemade.voice | signed for each release |

## Trying it on a phone over Wi-Fi

Turn on Wireless debugging in the phone's developer options, choose Pair device with pairing code, and use the addresses it shows. The pairing address and the connection address have different ports. A computer needs pairing once.

```sh
adb pair <address>:<pairing port>
adb connect <address>:<port>
./gradlew :app:installNothingDebug
./gradlew :app:connectedNothingDebugAndroidTest
```

The last command runs the device tests on every phone that is connected. Either look installs on any phone, beside the other one, but the phone needs Android 17.

## Changes

The checks, and what must stay as it is, are in [AGENTS.md](AGENTS.md). CI runs the same ones on debug builds. Release builds are made only for a release, by the Release check workflow: start it from the Actions tab on `main`, or push a version tag. It signs and publishes nothing. Say which phone checks from the [checklist](docs/phone-checklist.md) you did.

Work on a branch and open a pull request to `main`. Never commit keys, signing files or recordings. Releases need the owner's decision.

Startup profiles are recorded by the Baseline profile workflow and committed under `app/src/<skin>Release/generated`.
