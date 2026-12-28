# O01 first device test

Target: Samsung Notes 4.4.46.22, SHA-256 4da53031e8da992cea39c250875174eadcf74c285e4e644cab218a0d56f5f721.

- Open a saved multi-page test note. Open page thumbnails, then the page-list More menu (not the top-level editor menu). Select `SNotePlus · 笔记大纲`.
- Add named entries for page 1 and page 3. Select each entry and check navigation.
- Close and reopen note, then force stop and reopen app. Verify titles remain.
- Insert or reorder a page before the anchor and verify it still goes to the intended content. Delete an anchored page and verify it reports missing instead of navigating elsewhere.
- Long-press entry to rename/delete; verify no document page is deleted.
- Test original page-list functions and C01 export again if enabled.
- Test a second note for independent entries.

Local-only experimental flat outline. Hierarchy, data export, deleted note cleanup, encrypted note-specific metadata and cloud sync are not implemented. Do not put sensitive titles in the test outline. Clear app data or uninstall removes local outline data. No device test has yet been performed for O01.
