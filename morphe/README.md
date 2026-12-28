# Experimental Morphe integration

This directory is separate from the Kotlin/JVM metadata prototype. It does not
contain a Samsung APK or copy of decompiled Samsung source.

Target: Samsung Notes **4.4.46.22** (`com.samsung.android.app.notes`, versionCode
444622000), stock APK SHA-256
`4da53031e8da992cea39c250875174eadcf74c285e4e644cab218a0d56f5f721`.

## Build

Use JDK 21, Gradle 9.8.1, the Android SDK required by the Morphe plugin, and
Morphe's package-registry read credentials. From this directory:

```sh
gradle :patches:buildAndroid --no-daemon
```

The GitHub Actions workflow builds and uploads only the `.mpp`; no stock APK is
committed. A successful build is not proof of runtime compatibility.

## Patch contents

All patches are opt-in and only declare 4.4.46.22:

- **C01** — export the last saved native cover cache as PNG. User-reported
  7/7 device checks passed on Galaxy Tab S11 Ultra; see
  `docs/tests/C01-device-test-2026-12-28.md`.
- **D00** — no-op diagnostic baseline.
- **O01** — custom note outline, now including O02 hierarchy, O04 toolbar/floating
  panel, O07 backup/import preview/undo, and the navigation UI:
  - directory/search and bulk expand/collapse/remove-invalid;
  - links, backlinks, jump history and note-level knowledge graph;
  - normalized handwriting-region headings and links created from the native lasso;
  - explicit link-tap mode, precise page/region scroll and cross-note applink;
  - PDF TOC JSON import via the same SAF picker.
- **O18** — inner classes of the O01 extension (`HandwritingLink`, link index,
  lasso bridge). The lasso overflow action is `SNotePlus · 套索工具`.

The navigation model and Android UI are compiled and unit-tested where they do
not depend on Android. The composer integration is reflective and fail-closed:
missing 4.4.46.22 APIs produce user-visible errors without modifying original
notes. **No full on-device navigation regression has been performed yet.**

## Testing notes

1. Export/back up important notes. **Do not uninstall stock Samsung Notes or
   clear its data.**
2. Load the MPP in a compatible Morphe patcher, select only the desired options,
   and supply the exact stock APK above. Package coexistence depends on the
   patcher's clone support; no signature bypass is included.
3. For outline/navigation checks use disposable notes. Follow
   `docs/NAVIGATION.md`, `docs/O18-handwriting-links.md`,
   `docs/tests/O04-device-test.md` and `docs/tests/O07-device-test.md`.
4. Logs: `adb logcat -s SNotePlus-O01 SNotePlus-O18 SNotePlus-Nav`.
5. C01: long-press the cover picture in the note style editor; it exports the
   last saved cover to `Download/SNotePlus`, not unsaved edits.

Known limits: no Samsung account/Cloud restoration, no OCR, no native embedded
directory object, no PDF export from inside the app (use `tools/pdf_outline.py`
on a PDF exported by Samsung Notes). Extension metadata is local plaintext and is
lost when the clone's app data is cleared.

## Offline target verifier

With Python 3.11+ from the repository root:

```sh
python tools/verify_target.py path/to/SamsungNotes-4.4.46.22.apk
```

It verifies the SHA-256 and the six C01 DEX contracts without exporting APK data.
It was verified on the supplied input. Additional navigation DEX findings are
recorded in `docs/O18-apk-reverse-engineering.md`.
