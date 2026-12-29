# Contributing to Modemade Voice

Clone with `--recurse-submodules`, or run `git submodule update --init`. You need JDK 21, the Android SDK 37.2 and a phone with Android 17 to try the app.

```sh
./gradlew :app:installMaterialDebug
./gradlew :app:installNothingDebug
```

| Variant | Application ID | Signing |
| --- | --- | --- |
| materialDebug | com.gregmking.modemade.voice.material.debug | Android debug key |
| nothingDebug | com.gregmking.modemade.voice.nothing.debug | Android debug key |
| materialRelease, nothingRelease | com.gregmking.modemade.voice | unsigned |

The checks, and what must stay as it is, are in [AGENTS.md](AGENTS.md). CI runs the same ones. Say which phone checks from the [checklist](docs/phone-checklist.md) you did.

Work on a branch and open a pull request to `main`. Never commit keys, signing files or recordings. Releases need the owner's decision.

Startup profiles are recorded by the Baseline profile workflow and committed under `app/src/<skin>Release/generated`.
