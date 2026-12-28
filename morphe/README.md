# Experimental Morphe integration (C01)

This is separate from the existing JVM metadata prototype. It does not contain a Samsung APK or copy of decompiled Samsung source.

Target: Samsung Notes 4.4.46.22 (444622000), stock APK SHA-256:
`4da53031e8da992cea39c250875174eadcf74c285e4e644cab218a0d56f5f721`.

## Build

Use JDK 21, Gradle 9.8.1, Android SDK as required by the Morphe plugin, and Morphe's package registry credentials (GitHub Packages read access). From this directory, run `gradle :patches:buildAndroid --no-daemon`. The CI workflow attempts the same build and uploads only the .mpp. A successful build is not proof of runtime compatibility.

The plugin configuration follows Morphe patch plugin 2.0.0 conventions as observed in https://github.com/jibon-k/notes-morphe-patches (which targets a different Notes version); no upstream Samsung compatibility patches are bundled.

## C01 experimental testing

1. Export/back up important notes. **Do not uninstall stock Samsung Notes or clear its data.** Use a separate test installation/device only if a compatible package coexistence method is proven; this patch does not implement package renaming or grant signature permissions.
2. Load the built MPP into a compatible Morphe patcher and select C01 explicitly; it is off by default. Supply the exact stock APK above.
3. If installation is safely possible, create a disposable note, set a cover, and save it. Reopen its cover style editor.
4. Long-press the cover picture, then choose Export PNG. The dialog explicitly exports the last saved cover, not edits pending in the current session.
5. Check Download/SNotePlus in My Files. Compare title, stickers, dimensions and colors against the original. PNG retains the cached JPEG's decoded pixels; this is not lossless recovery of the original template artwork or a high-resolution renderer.
6. Test no-cover, missing cache, repeated entry, no existing long-press handler replacement, cancelled export, rotation, dark mode, and the original short-click action. Inspect logs via `adb logcat -s SNotePlus.C01`.
7. If a Samsung listener is already present, the patch intentionally skips attaching. Missing internal APIs fail closed. No notes database or cover cache is written by the extension.

Status: implementation draft, statically grounded in the supplied APK. Compilation, patch application, side-by-side installation and on-device behavior are not yet verified.

## Offline input verifier

From repository root with Python 3.11+, run `python tools/verify_target.py path/to/SamsungNotes-4.4.46.22.apk`. The verifier checks the SHA-256 and six required class-defined DEX members without exporting any APK data. Verified on the supplied input.
