# SNotePlus (SNP)

An experimental, **unofficial** enhancement project for Samsung Notes.

## Current status

Target: **Samsung Notes 4.4.46.22** (`com.samsung.android.app.notes`, versionCode `444622000`).

This repository contains:

- an opt-in **Morphe patch bundle** (`morphe/`) for the exact target APK;
- a dependency-free Kotlin/JVM metadata core (`src/`);
- pure-Java navigation/handwriting models and Android extension UI (`morphe/extensions/`);
- an offline **PDF outline bridge** (`tools/pdf_outline.py`);
- tests and device checklists under `morphe/tests/` and `docs/`.

| Area | What exists now | Verification |
| --- | --- | --- |
| C01 | Export the saved native cover as PNG | 7/7 user-reported device checks passed (see `docs/tests/C01-device-test-2026-12-28.md`) |
| O01–O07 | Custom hierarchical outline, floating editable panel, drag/reorder, page navigation, JSON backup, Markdown export, undo | Code and CI build pass; physical-device regression is still required |
| Navigation suite | Directory/search, bulk expand/collapse/remove-invalid, handwriting-region outline headings, precise page/region jumps, cross-note links, backlinks, jump history, note knowledge graph | Models tested; Android UI compiled in CI; **not yet device-verified** |
| O18 / handwriting links | Lasso selection → outline heading or link source region; link picker; explicit link-tap mode that does not replace pen dispatch | Model tests + Android compile pass; **not yet device-verified** |
| PDF TOC | Extract PDF bookmarks to importable JSON; add SNotePlus outline JSON as PDF bookmarks | Automated tests pass |
| Samsung account / Cloud (R01–R08) | Not implemented | Blocked by Samsung account/provider signature checks; see `docs/FEATURES.md` |

The feature-by-feature matrix, including known gaps such as native in-page embedded directories, is in [`docs/FEATURES.md`](docs/FEATURES.md). Integration design and safety notes are in [`docs/NAVIGATION.md`](docs/NAVIGATION.md).

## Build and test

The repository is **not** an installable standalone application. The Morphe bundle is loaded by a compatible Morphe patcher against the exact stock APK; see `morphe/README.md`.

Core Kotlin tests:

```sh
gradle --no-daemon test
```

Pure navigation models and PDF bridge tests are listed in `.github/workflows/test.yml`; CI runs them on every push. Locally, with the matching JDK and Python `pypdf==6.21.4` installed:

```sh
python tools/test_pdf_outline.py -v
```

Build the patch bundle (JDK 21, Gradle 9.8.1, Android SDK, Morphe registry read token):

```sh
cd morphe
gradle :patches:buildAndroid --no-daemon
```

A successful build is not proof of runtime compatibility. The extension reads Samsung Notes internals only through the exact 4.4.46.22 hooks declared in `morphe/patches/` and fails closed when an expected API is absent.

## Safety and scope

Keep the official Samsung Notes installation and its data intact. **Back up important notes** before installing any clone or modified build. Test only on disposable notes first. Never commit APKs, SDOCX/SDOC note contents, signing keys, account tokens, or personal device logs.

A re-signed or cloned APK does not inherit Samsung's account/provider signature. SNotePlus does not attempt to bypass signature checks, account login, Knox, or Samsung Cloud enforcement; see `docs/CORE-01-coexistence.md` and `docs/FEATURES.md`.

## Attribution

- Morphe: https://github.com/MorpheApp/morphe-patcher
- Reference implementation: https://github.com/jibon-k/notes-morphe-patches

No third-party Samsung source code is copied into this repository.
