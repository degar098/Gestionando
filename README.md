<p align="center">
  <img src="design/icono-app/play_store_512.png" width="120" alt="Gestionando icon">
</p>

<h1 align="center">Gestionando</h1>

<p align="center">
  <b>An Android file manager with no ads, no accounts and no internet: nothing leaves your phone unless you share it.</b><br>
  <a href="README.es.md">Leer en español</a>
</p>

<p align="center">
  <img src="docs/screenshots/files.png" width="200" alt="Files">
  <img src="docs/screenshots/folder.png" width="200" alt="A folder">
  <img src="docs/screenshots/cleanup.png" width="200" alt="Cleanup">
</p>

Gestionando ("managing") does everything I need with the files on my phone: browse, move, compress, share and free up space. It started as the file manager inside [LeemosTodos](https://github.com/degar098/LeemosTodos), my document reader, and became its own app so each one could focus on a single job. It's built natively in Kotlin and Jetpack Compose with a hand-made pixel-art look.

## Features

**Files**
- Internal storage and SD cards, with shortcuts to the usual folders and your own favorites.
- Copy, move, rename and delete, with multiple selection and a folder picker for the destination.
- When a name is already taken, choose to keep both, replace or skip.
- List or grid, sorted by name, date, size or type, with natural order ("Vol 2" before "Vol 10").
- Thumbnails for photos, videos, PDFs and APKs.
- Files by category (images, videos, audio, documents, APKs, archives) and a list of recent ones.
- Search by name in the whole phone or a single folder, ignoring accents, case and word order.

**Archives**

| Format | View contents | Extract | Create |
|---|---|---|---|
| ZIP | Yes | Yes, also with a password | Yes, without a password |
| RAR, 7z, TAR and TAR.GZ, among others ([libarchive](https://github.com/zhanghai/libarchive-android)) | Yes | Yes, without a password | No |

**Cleanup**
- Storage analysis: what each file type takes up, plus the largest folders and files.
- Duplicate finder that only reports identical files and always keeps at least one copy.
- Trash that keeps deleted items for 30 days and restores them to their original folder.

**With other apps**
- Open and share files with any app.
- Receive files or text through Android's "Share" menu and save them in the folder you choose.

**Interface**
- 7 languages: Spanish, English, German, French, Italian, Chinese and Japanese.
- 50+ pixel-art icons drawn on 16×16 grids and turned into Compose vectors.
- Custom light ("paper") and dark ("night") palettes, 6 interface fonts and an animated launch screen.

## Under the hood

Some of the parts I enjoyed building the most:

- **Copies that don't lose files.** A copy is completed under a temporary name and only then takes its place, so an error, a full disk or a cancellation doesn't cost you the file being replaced or leave a half-copied one behind.
- **Extraction in two steps.** Archives are unpacked into a hidden folder first and moved into place at the end, so existing files are never overwritten. Entries that try to escape the destination folder (zip slip) are rejected.
- **Duplicates without reading everything.** Files are compared by size, then by their first 64 KB, and only the remaining candidates get a full SHA-256. When choosing which copy to keep, your own folders win over WhatsApp's.
- **Instant trash.** Each volume has its own trash, so deleting is a rename no matter how big the file is. The original path is written down before moving anything.
- **Long operations that survive leaving the app.** They run outside the screens, one at a time and cancellable, with a foreground service that shows progress in a notification.
- **Nothing trusted from other apps.** Received names are cleaned up, and only `content://` addresses that don't point back at the app are accepted.

## Tech stack

- Kotlin 2.2, Jetpack Compose (Material 3), Navigation Compose
- Coroutines and Flow, ViewModels, manual dependency injection
- libarchive-android 1.1.6
- MediaStore, FileProvider, Core SplashScreen
- Android Gradle Plugin 9 with R8, `minSdk` 26, `targetSdk` 36

## Project structure

```
app/src/main/java/dev/edgardeleonortega/gestionando/
├── data/
│   ├── files/     # Operations, archives, trash, search, duplicates and storage analysis
│   └── settings/  # Preferences
├── i18n/          # In-app language switching
├── work/          # Foreground service for long operations
└── ui/            # Compose screens
    ├── main/  files/  lists/  cleanup/  receive/  settings/
    └── common/  theme/  icons/
```

## Building

1. Clone the repository and open it in a recent version of Android Studio (AGP 9 needs JDK 17 or newer).
2. Let Gradle sync, then run the `app` configuration on a device or emulator with Android 8.0 or newer.

Unit tests cover the file operations, extraction, trash, search and duplicate finder. They run without a device: `./gradlew testDebugUnitTest`.

Release builds are signed with the key described in a `keystore.properties` file in the project root (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`), which is never committed. Without it they use the debug key.

## Permissions

| Permission | What for |
|---|---|
| All files access (storage permission on Android 8 to 10) | Browsing and managing your files |
| Install apps | Opening an APK you tap; Android always asks you to confirm |
| Foreground service and notifications | Showing the progress of long operations when you leave the app |

Gestionando doesn't request internet access and has no ads, analytics or accounts.

## Download

Coming soon to Google Play.

## Credits

- [libarchive-android](https://github.com/zhanghai/libarchive-android) — Apache License 2.0
- Fonts Anta, Pixelify Sans, Silkscreen, VT323 and Jacquard 12 — SIL Open Font License (see `app/src/main/assets/licenses/`)

## License

Copyright 2026 Edgar De León Ortega.
Licensed under the [Apache License 2.0](LICENSE).

## Author

**Edgar De León Ortega** — [github.com/degar098](https://github.com/degar098)
