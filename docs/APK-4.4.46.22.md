# Target APK inspection — Samsung Notes 4.4.46.22

Input from the developer's own tablet: 208,215,597 bytes, SHA-256
`4da53031e8da992cea39c250875174eadcf74c285e4e644cab218a0d56f5f721`.
This hash was independently verified locally. Archive contains 11 DEX files. No stock APK or decompiled sources are committed. The device reports versionCode 444622000 and a single base APK.

## Confirmed integration points

| Task | DEX | Observation / decision |
|---|---|---|
| T03 | classes2.dex | BaseTemplateStyleFragment.showRenameDialog(), onItemLongPressed(), CommonTemplateStyleLayout.requestShowRenameDialog(), TemplateNameDialog, NotesTemplateRepository.updateTitle(String,String). Existing rename path; check on-device availability before implementing anew. |
| T04 | classes2.dex | TemplateItem.getUuid(), getName(), getPath(); NotesTemplateEntity.getUuid(); CustomItemPresenter.createItem reads entity title and UUID; BaseItemAdapter. Store favorites in an independent metadata namespace keyed by stable UUID, not adapter positions. |
| T05 | classes2.dex | Same model; getName() supplies names. Filtering needs click/selection mapping validation; do not mutate native list indexes until verified. |
| C01 | classes2.dex, classes8.dex | CoverPreviewLayout.initCoverPreview(), private mCoverPreview and getCoverData(), CoverData.getNoteUuid()/isEnabled(), CoverThumbnailCreator.getCoverPath(Context,String). Native saveCoverFile calls bitmap draw and JPEG encoding. C01 uses the existing saved file, converting to PNG without editing the native cache. |
| O01 | classes7.dex | BookmarkModel.isBookmarked(String), update(PageInfo); PageInfo.getPageId()/getPageIndex(); PageManager.getPageInfo(String). Persist custom labels separately by document UUID and page ID; verify deletion/reorder migration. |

C01 patch source is in `morphe/`. The target fingerprint uses exact class/name/signature and only declares 4.4.46.22. A fingerprint match does not establish ABI compatibility for other versions. For another APK, repeat the static and device verification.

## Development checkpoints

- Build and inspect the MPP with CI; no stock APK in CI.
- Verify patch loader/import, then a separate, disposable test installation. Samsung's original signature and privileged permissions may prevent an APK from installing or running after being re-signed. The patch itself does not bypass these requirements.
- C01: confirm native cache contents and behavior of the cover picture's long-press gesture; verify PNG output and original behaviors.
- T03: test stock custom template long press/edit/rename, persistence after restart.
- T04: attach a separate metadata store to stable template UUIDs; validate built-in/custom template identifiers and deleted entries.
- T05: use existing titles; verify filtering and selection without modifying native adapter index mapping.
- O01: bind document/page identity to separate names; test insert/delete/reorder and bookmark removal. Hierarchical directory structure is a later extension beyond bookmark labels.

Static analysis is evidence of methods and calls, not confirmation of a visible UI or runtime success.
