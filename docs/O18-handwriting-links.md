# O18 — Handwriting-area hyperlinks

Target: Samsung Notes 4.4.46.22 (444622000), Galaxy Tab S11 Ultra. O18 is a separate, opt-in extension of the existing O01 outline patch.

## User-facing goal

A user can select a handwritten label such as “C语言” on page 1, choose “Create link”, navigate to the explanation on page 3, and set that as the destination. In navigation mode, tapping the source handwriting region jumps to the destination page and position. The handwriting itself is never converted to text or modified.

## Interaction contract

1. Enter a dedicated link-edit mode from the existing editor toolbar.
2. Use the native lasso selection to select the source handwriting strokes. Do not infer text with OCR.
3. Choose “Create link” from a contextual action. The source anchor is derived from the selected strokes' page-space bounds.
4. Navigate to the destination page and tap/confirm the destination point.
5. Save the link in per-note extension metadata.
6. In normal writing mode, never intercept pen input. Link activation must be explicit and must not conflict with handwriting, eraser, lasso, zoom, or page navigation. A dedicated link-navigation mode or a deliberate tap gesture is required.
7. Offer edit and delete actions for existing links. Broken destination page IDs must be reported and must never silently fall back to a page number.

## Data model

- note UUID scopes all links to one note.
- Source anchor: stable source page ID plus a normalized page-content rectangle (left, top, right, bottom).
- Destination anchor: stable target page ID plus normalized page-content point (x, y).
- Stable link UUID and optional display label.
- Coordinates are normalized to the page content bounds, not view pixels, so zoom, density and panel geometry do not change anchors.
- On page deletion, links whose source is deleted can be removed; links targeting the deleted page remain identifiable as broken.
- The first release is same-note only. Cross-note links are deferred until note identity and lifecycle behavior are verified.

## Implementation status

- [x] Immutable link anchor model with coordinate validation.
- [x] Immutable per-note link index, hit testing and overlap resolution.
- [x] JVM tests for page isolation, coordinate bounds, overlapping regions, CRUD and limits.
- [ ] Confirm native lasso selection model and obtain selected stroke IDs / page-space bounds.
- [ ] Confirm page-content coordinate transform and destination viewport positioning API.
- [ ] Add persistent metadata codec/store under a separate SharedPreferences namespace.
- [ ] Add link-edit and link-navigation UI without changing native writing gesture dispatch.
- [ ] Build MPP and run on-device regression checks.

## Safety / compatibility constraints

Do not modify native stroke data, page objects, note database or Samsung Cloud records. Do not globally replace dispatchTouchEvent or consume stylus events. Hook only verified 4.4.46.22 methods and fail closed if internal APIs are absent. The original Samsung Notes installation and its data must remain untouched.

## Device acceptance

1. Create a disposable multi-page note with handwritten “C语言” on page 1 and a heading/body on page 3.
2. Create the link by lasso-selecting the handwritten label and selecting the target point on page 3.
3. Return to page 1 and activate link navigation mode. Tap the label; verify page 3 opens and scrolls to the target point.
4. Tap outside the source rectangle; verify no navigation.
5. Test overlapping links; the most specific (smallest) source region should win.
6. Test source and target page reordering; stable page IDs must preserve destinations.
7. Delete the target page; activation must report a broken link and must not jump to an unrelated page.
8. Test S Pen writing, finger scrolling, eraser, lasso, zoom, outline panel, O07 import/export, C01 cover export and official Notes regression.
9. Force-stop and reopen the clone; verify links persist and remain isolated per note.
10. Verify the original Samsung Notes app and its notes are unaffected.

A passing JVM model test is not proof that the Samsung Notes lasso, canvas-coordinate transform, gesture dispatch or navigation integration works. Those require exact APK static inspection and physical-device testing.
