# CORE-01: Coexistence acceptance test

Target: Samsung Notes 4.4.46.22. Preserve the official application and its data.

Use Morphe's Clone app option if available for this target. Do not uninstall the official application. Select D00 only for the first test; leave C01 disabled. Confirm the generated APK has a distinct application ID before installation. A proposed ID is com.samsung.android.app.notes.morphe; verify the actual ID rather than assuming it.

Acceptance criteria:
- Official Notes remains installed and can open existing notes and use official cloud sync.
- Clone installs separately, launches, and creates and reopens a disposable note.
- Clone can export and import a disposable SDOCX file.
- Neither app modifies the other's private data.
- Repeat with C01 enabled and test cover export.

Read-only device check: `pm list packages | grep -i com.samsung.android.app.notes`.

D00 device logs showed Samsung Account provider signature mismatch and GroupProvider permission denial. Cloning does not restore Samsung signature permissions. Cloud sync and shared notes in the clone remain unverified and are not acceptance criteria for CORE-01. Do not remove the system account or bypass signature checks.

If Clone app is unavailable or installation fails, stop and inspect the manifest and provider authority conflicts before implementing a dedicated patch. No clone implementation is included by this document.
