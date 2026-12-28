# Source and notices

The dictation engine and its tests come from Greg King's MIT-licensed [Sooner Said 2.1.1](https://github.com/gregmking/SoonerSaid) (commit `01c83f6`). Copyright (c) 2026 Greg King. Its repository and app are unchanged. Not carried over: its name, quote marks, colors, handwriting, screens and the Schibsted Grotesk typeface.

Changed in the copied files, apart from the package, log tags, window titles and storage key name:

- `Pill` has a new layout with a finish button, and gets its shape, place and voice graphic from the skin's `CapsuleStyle`. `Meter` with `WaveLine` or `DotGrid` replaces `PenLine`.
- `PillWindow` can also place the capsule above the keyboard, and `KeyboardController` tells where that begins.
- `PillColors`, `KeyboardBar`, `Motion` (its dots) and the widget take colors, icons and typeface from the skin. `Swap` is gone.
- `KeyboardController` also makes a new button when the wallpaper colors change.
- `KeyboardBarTest` checks the skin's colors instead of blue. `LookTest` and `ShellTest` replace `ScreensTest` and `FlowTest`.

modemade-ui carries the licenses of its fonts and icons: Google Sans Flex (OFL 1.1), Material Symbols (Apache 2.0) and MaterialKolor (MIT) in the Pixel build; Geist and Geist Serif (OFL 1.1) and Lucide (ISC/MIT) in the Nothing build. Each is readable in the app under Open-source licenses.
