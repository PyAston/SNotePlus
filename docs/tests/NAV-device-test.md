# Navigation suite device checklist

Target: Samsung Notes 4.4.46.22, O01 patch with O18 enabled. Use disposable notes
and back up first. The stock/original installation must remain untouched.

## Automated prerequisites (already runnable without a tablet)

- Core Kotlin tests via Gradle.
- Pure models: `JsonLiteTest`, `NavigationModelTest`, `PdfTocTest`,
  `OutlineTreeTest`, `OutlineTransferTest`, `HandwritingLinkTest`.
- Android SDK compilation of all extension Java sources.
- `tools/test_pdf_outline.py` with pypdf.
- MPP CI workflow build.

## On-device checks

1. [ ] Open a saved 4+ page note; open the outline panel and verify old O01–O07
       data still renders, including nested/collapsed headings.
2. [ ] Panel menu →“目录与搜索”: filter by title, tap a normal heading and a
       handwriting heading; verify correct page and scroll position.
3. [ ] “批量编辑大纲”: expand all, collapse all, remove invalid headings. Confirm no
       note page or stroke is deleted.
4. [ ] Lasso one page of pure handwriting; `SNotePlus · 套索工具` → set outline
       title. Cancel/blank/long title handling. Verify title/region persist after
       force-stop and backup import.
5. [ ] Lasso a multi-page selection and a text/object selection; both must be
       rejected without creating data.
6. [ ] From lasso create same-page, cross-page and cross-note links. Verify the
       target picker lists known headings/pages. Reopen notes and verify links
       remain.
7. [ ] Panel menu →“链接与反向链接”: verify outgoing/backlink rows, jump both
       directions, long-press/delete an outgoing link. Delete a target page and
       verify a visible broken-target error, never a guessed page.
8. [ ] Turn on “链接点击模式”, tap inside/outside a handwriting link, then turn it
       off via the panel menu. Verify ordinary S Pen writing, finger scroll, lasso,
       eraser, zoom, page navigation and native menus work after turning it off.
9. [ ] Page reorder/insertion: jumps still target original stable page IDs.
10. [ ] “返回上一位置” and “跳转历史” across pages and notes; force-stop and verify
        history remains bounded/correct.
11. [ ] “知识图谱”: draw, tap nodes, copy Mermaid, dark/light theme and rotation.
12. [ ] PDF TOC: extract bookmarks with `tools/pdf_outline.py extract`, import the
        JSON through the app picker, preview ordinal mapping. Then export an outline
        backup, run `apply-snoteplus` on a PDF exported from Samsung Notes, and
        verify bookmark hierarchy and page jumps.
13. [ ] C01 cover export and official Notes regression (existing tests).
14. [ ] Capture logcat tags `SNotePlus-O01`, `SNotePlus-O18`, `SNotePlus-Nav` for
        any reflection failure. Do not attach personal note content to the repo.

Model/compile results are not a substitute for this checklist. Record device
results separately, with no note content or private identifiers committed.
