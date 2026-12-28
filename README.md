# Modemade Voice

Dictation for the keyboard you already use, styled to feel at home on your phone. It comes in two builds, Pixel and Nothing, with the same behavior.

**In development.** The dictation engine works as in [Sooner Said](https://github.com/gregmking/SoonerSaid), where it comes from. The button and capsule have a design for each skin. The app itself is one plain page for now. Nothing is signed or released.

It needs Android 17 and your own Google AI Studio key. See [privacy](PRIVACY.md) for what is sent and stored.

## Build

```sh
git submodule update --init
./gradlew :app:assembleMaterialDebug :app:assembleNothingDebug
```

Use JDK 21 and set `ANDROID_HOME`. The two debug builds install side by side. Release builds share the ID `com.gregmking.modemade.voice`, so one replaces the other.

[Architecture](docs/architecture.md) · [Phone checklist](docs/phone-checklist.md) · [Notices](NOTICE.md) · [MIT license](LICENSE)

Not affiliated with Google or Nothing.
