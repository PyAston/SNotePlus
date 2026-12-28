# Samsung Notes / Morphe integration investigation

Status: **PARTIAL PROTOTYPE**. The JVM core is not an APK patch. The optional
Morphe bundle in `morphe/` now implements the C01 cover-export experiment and
the O01/O18 outline and navigation experiments; see `FEATURES.md` and
`NAVIGATION.md` for the exact split between models, compiled UI and physical-device
verification. Cloud/account features remain unimplemented.

## Prerequisites

1. Read the installed Samsung Notes version, versionCode and APK paths from ADB.
2. Preserve *all* split APKs if present; do not publish proprietary APK files.
3. Read [Morphe Patcher](https://github.com/MorpheApp/morphe-patcher) and [reference Samsung Notes patches](https://github.com/jibon-k/notes-morphe-patches) sources.
4. Establish patch compatibility fingerprints from the exact target DEX.
5. Test only with disposable notebooks and backups. Never uninstall the official app.

## T03/T04/T05: template integration

Locate the custom template data provider, stable template identifiers, list adapter, selection and context menu. Determine whether the native app already offers rename/favorite/filter features. Add a rename action, star toggle and search input without changing the underlying image/PDF template assets.

Persist custom names and favorites in a versioned extension-owned storage area, keyed by **stable** template ID. Determine migration strategy and collisions on import/reimport; do not assume filename or list position is unique.

## O01: named bookmarks

Inspect Samsung's bookmark model and distinguish document ID, stable page ID and page index. Only bind names to a stable page ID (or a proven persistent alternate). Determine how page deletion and duplicate-copy events should invalidate or copy names. Never silently bind by page number alone.

## C01: export cover image

Locate the cover storage/rendering pipeline, including overlays and text. Confirm the rendered image is obtainable independently of a live UI screenshot. Use Android ACTION_CREATE_DOCUMENT / content URI for output; ensure PNG bitmap encoding, background composition and clear failure handling. No content should be sent to third-party services.

## Patch module acceptance gate

Do not claim any feature is injected until: (a) patch compiles to .mpp with pinned framework versions; (b) a matching APK is patched; (c) clone/signed APK installs; (d) persistence/selection/export tests pass on a disposable note.

## Data safety

Never commit APKs, signing keys, device logs with personal information, Samsung Notes backups, or proprietary notes into a public repository.
