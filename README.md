# SNotePlus (SNP)

An experimental, **unofficial** enhancement project for Samsung Notes.

## Current status

**Phase 0: core prototype**. The repository currently contains a standalone Kotlin/JVM metadata engine and tests. It is **not** yet a Morphe `.mpp` patch, a modified Samsung Notes APK, or an installable Android application. No injection into Samsung Notes is implemented.

The first release scope is:

| ID | Feature | Core logic | Samsung Notes integration |
| --- | --- | --- | --- |
| T03 | Custom template names | Implemented | Pending APK analysis |
| T04 | Favorite templates | Implemented | Pending APK analysis |
| T05 | Search templates | Implemented | Pending APK analysis |
| C01 | Export note cover as PNG | Interface/requirements defined | Pending APK analysis |
| O01 | Custom bookmark names | Implemented | Pending APK analysis |

Metadata uses stable opaque IDs and stores no note content. Import/export of metadata is intentionally separate from Samsung's proprietary document formats.

## Build and test

Use **JDK 17 or later** and Gradle 8.x (the GitHub Actions workflow supplies both):

```sh
gradle test
```

There is no Gradle wrapper yet. The CI workflow installs Gradle through GitHub Actions.

## Architecture

- `src/main/kotlin/io/github/pyaston/snoteplus/core` — dependency-free template/bookmark metadata and search.
- `src/test/kotlin/...` — JVM unit tests.
- `docs/INTEGRATION.md` — reverse engineering checklist, identity, save/export and safety requirements.
- `docs/ROADMAP.md` — phased deliverables and acceptance criteria.

The core is deliberately independent of Android APIs and Morphe classes until a target Samsung Notes APK can be inspected and its stable hooks verified. We will later create a separate Morphe patch module and an Android runtime extension.

## Safety and scope

Keep the official Samsung Notes installation intact and **back up your notes** before testing. Test any modified APK on disposable notes first. Do not commit APKs, SDOCX files, note contents, signing keys or private device logs. A re-signed or cloned APK may not have access to the original app's data or Samsung-account integration.

## Attribution

Morphe: https://github.com/MorpheApp/morphe-patcher

Reference implementation: https://github.com/jibon-k/notes-morphe-patches

No third-party source code has been copied into this repository.
