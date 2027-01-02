# Modemade Voice

**Dictation for the keyboard you already use.**

Modemade Voice adds a dictation button to your keyboard and types what you say. It is free and open source, and uses your own Gemini API key.

[![Latest release](https://img.shields.io/github/v/release/gregmking/modemade-voice?style=flat-square&label=release&color=3DDC84)](https://github.com/gregmking/modemade-voice/releases/latest) [![Android 17+](https://img.shields.io/badge/Android-17%2B-3DDC84?style=flat-square)](#get-the-app) [![MIT license](https://img.shields.io/badge/license-MIT-222222?style=flat-square)](LICENSE) [![Build status](https://github.com/gregmking/modemade-voice/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/gregmking/modemade-voice/actions/workflows/ci.yml)

## Three looks

Every release comes in three versions with the same features. One follows Google's Material 3 Expressive design for Pixel phones, one is made for Nothing phones, and one follows Samsung's One UI. Each of them runs on any phone with Android 17 or newer.

### Pixel

<img src="docs/readme/pixel-home.png" width="240" alt="Home page in the Pixel look"> <img src="docs/readme/pixel-ways.png" width="240" alt="Ways to start dictation in the Pixel look"> <img src="docs/readme/pixel-recent.png" width="240" alt="Recent dictations in the Pixel look">

### Nothing

<img src="docs/readme/nothing-home.png" width="240" alt="Home page in the Nothing look, with a dot display"> <img src="docs/readme/nothing-ways.png" width="240" alt="Ways to start dictation in the Nothing look"> <img src="docs/readme/nothing-recent.png" width="240" alt="Recent dictations in the Nothing look">

### One UI

<img src="docs/readme/oneui-home.png" width="240" alt="Home page in the One UI look"> <img src="docs/readme/oneui-ways.png" width="240" alt="Ways to start dictation in the One UI look"> <img src="docs/readme/oneui-recent.png" width="240" alt="Recent dictations in the One UI look">

*The dictations shown are examples.*

## Features

- Dictate into the text field you are using, without changing keyboards
- Smart mode removes filler words and formats; Word for word keeps your wording
- Start from the keyboard, a Quick Settings tile, a widget or your phone's action button
- See the words as you speak, if you turn it on
- Copy recent dictations again
- Add names and terms to your vocabulary
- Write down what you ask [Modemade Search](https://github.com/gregmking/modemade-search), if you turn it on there

## Get the app

1. Open the [latest release](https://github.com/gregmking/modemade-voice/releases/latest).
2. Download the file ending in `Pixel.apk`, `Nothing.apk` or `OneUI.apk`.
3. Open it on your phone and allow the install if Android asks.

Modemade Voice needs Android 17 or newer and your own [Gemini API key](https://aistudio.google.com/apikey). Google may charge for its use. The One UI version hasn't been tried beside Samsung Keyboard yet.

You can switch looks at any time by installing another file over the one you have. Your key and settings stay.

## Privacy

There are no accounts, ads or analytics. Your audio goes from your phone to Google for transcription, using your key. With a free key, Google may review what you send. Your key, recent dictations and any saved recordings are encrypted on your phone. The [privacy notes](PRIVACY.md) say what is sent and what is kept.

## Build it yourself

```sh
git clone --recurse-submodules https://github.com/gregmking/modemade-voice.git
cd modemade-voice
./gradlew :app:installMaterialDebug :app:installNothingDebug :app:installOneuiDebug
```

This needs JDK 21 and Android SDK 37.2. `material` is the Pixel look. The [contributing guide](CONTRIBUTING.md) covers setup, tests and pull requests.

## More from Modemade

[Music](https://github.com/gregmking/modemade-music) · [Podcasts](https://github.com/gregmking/modemade-podcasts) · [Voice](https://github.com/gregmking/modemade-voice) · [Search](https://github.com/gregmking/modemade-search) · [Reader](https://github.com/gregmking/modemade-reader) · [Shared design system](https://github.com/gregmking/modemade-ui)

[MIT license](LICENSE) · [Third-party notices](NOTICE.md) · Not affiliated with Google, Nothing or Samsung.
