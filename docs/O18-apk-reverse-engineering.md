# O18 APK reverse-engineering findings — Samsung Notes 4.4.46.22

APK SHA-256: 4da53031e8da992cea39c250875174eadcf74c285e4e644cab218a0d56f5f721
APK size: 208,215,597 bytes; 11 DEX files.
Target package: com.samsung.android.app.notes

This report is based on DEX class/method/field tables and referenced SDK method IDs from the supplied exact APK. It is static evidence; runtime behavior still needs a device test.

## Confirmed integration points

### Selection source
Samsung Notes' own composer model exposes:
- `com.samsung.android.support.senl.nt.composer.main.base.model.composer.ObjectManager.getSelectedObjectList(): java.util.List`
- `ObjectManager.getSelectedSafeObjectList(): java.util.ArrayList`
- `ObjectManager.getSelectedObjectPageList(): java.util.ArrayList`
- `ObjectManager.getSelectedObjectManager(): SelectedObjectManager`
- `SelectedObjectManager.getSelectedObjectList(): java.util.List`
- `SelectedObjectManager.getRectSelectedObjectList(): android.graphics.RectF`
- `SelectedObjectManager.isPureStrokeSelectedOnly(): boolean`

The `SelectedObjectManager` contains an `mSelectedObjectList` field. This is the most promising source for the current lasso selection. The separate `SpenSelectionChangeListenerImpl.onChanged(SpenSettingSelectionInfo)` is a selection-setting callback, not by itself proof of the selected stroke list.

### Stroke/object bounds and page association
SDK method references present in the APK:
- `SpenObjectBase.getRect(): RectF`
- `SpenObjectBase.getDrawnRect(): RectF`
- `SpenObjectBase.getPageIndex(): int`
- `SpenObjectBase.getType(): int`
- `SpenObjectBase.getId(): String`
- `SpenWNote.getPage(int): SpenWPage`
- `SpenWPage.getId(): String`
- `SpenWPage.getWidth(): int`
- `SpenWPage.getHeight(): int`

This provides a practical first implementation path: collect selected objects, require pure-stroke selection (or explicitly filter stroke type), group by page index, and union each stroke's page-space rectangle. Resolve the page's stable ID through `SpenWNote.getPage(index).getId()`. Do not rely on adapter position or page ordinal for persistence.

### Page navigation and target positioning
Confirmed composer navigation:
- `ComposerControllerManager.getScrollController(): ScrollController`
- `ScrollController.goToPage(int): void`

Confirmed zoom-scroller API references:
- `ISpenNoteZoomScroller.convertViewPointIntoContentPoint(PointF): PointF`
- `ISpenNoteZoomScroller.convertContentRectIntoViewRect(RectF): RectF`
- `ISpenNoteZoomScroller.scrollToContentRect(RectF): void`
- `ISpenNoteZoomScroller.getContentRectInView(): RectF`
- `ISpenNoteZoomScroller.getZoomScale(): float`
- `ISpenNoteZoomScroller.getPan(): PointF`

The likely navigation sequence is: resolve target page ID to current page index, call `ScrollController.goToPage(index)`, then position the viewport using a small content-space RectF around the stored target point via the zoom scroller. The exact call order and timing must be verified on device; page transition may be asynchronous.

## Selection settings
`SpenSettingSelectionInfo` contains public fields:
- `type`
- `typeFilter`
- `includePartiallySelected`

It also declares selection modes/types including `TYPE_LASSO`, `TYPE_RECT`, `TYPE_CIRCLE`, `TYPE_OBJECT`, and `TYPE_MAGIC_WAND`, plus `FIND_TYPE_STROKE` and other object filters. This is selection configuration, not the selected object collection itself.

## Recommended implementation design

1. Add a toolbar action to enter an explicit Link Edit mode; do not globally intercept stylus dispatch.
2. User performs the native lasso selection. Read the selected object list only after the native selection has completed.
3. Validate `isPureStrokeSelectedOnly()` before creating a handwriting link. If false, show a clear "请只选择手写笔迹" message.
4. Get each selected object's page index and `getRect()`; union rectangles per page. First release can require all selected strokes to be on one page.
5. Convert the source rectangle to normalized page coordinates using that page's width/height. Clip to page bounds and reject zero-area rectangles.
6. Let user navigate to a target page and tap a destination point. Convert view point to content point with `convertViewPointIntoContentPoint`; normalize by target page dimensions.
7. Persist note UUID + source page ID/rectangle + target page ID/point in the extension's own preferences namespace. Never write Samsung note objects, stroke data, or note database.
8. Activation should be explicit (dedicated Link Navigate mode) so ordinary S Pen writing, erasing, lasso, zoom and finger scrolling are not stolen.
9. On activation, resolve target page ID against the current page manager. If missing, report a broken link; never fall back to the saved page number.
10. Jump to the page and scroll a small RectF around the destination point into view.

## Remaining static inspection before wiring
- Confirm exact `ComposerViewPresenter` accessors for ObjectManager, note and zoom scroller in this target.
- Confirm the precise object-type constant / runtime class for a pure pen stroke.
- Inspect `getRect()` coordinate space against page width/height and verify whether page offsets are already applied.
- Confirm selection lifecycle timing: when selected objects are available after native lasso completion.
- Confirm the zoom scroller can be obtained from the composer in this app version.

## Build status
The O18 model test workflow passed. The experimental MPP build workflow for the current branch completed successfully. Neither result proves the new UI or selection integration works on a device.

## Subsequent navigation integration findings (4.4.46.22)

Additional DEX table checks for the implemented navigation UI confirmed:

- `ComposerViewPresenter.getDoc()` returns `SpenWNote`; `getObjectManager()` returns `ObjectManager`; `getPageManager()` and `getComposerControllerManager()` are also present on the exact target.
- `ObjectManager.getNoteZoomScroller()` returns `ISpenNoteZoomScroller`; `ObjectManager.getPageIndexByXY(float,float)` is referenced in `classes11.dex`.
- `SpenWNote.getPage(int)`, `SpenWPage.getOffset()`, `getWidth()`, `getHeight()` and `getId()` are present; these are used to convert normalized anchors to page-local content coordinates.
- `PageInfo.getPageId()` / `getPageIndex()` plus `PageManager.indexOf(String)` are the stable page identity path.
- The APK contains the deeplink string `applink://com.samsung.android.app.notes/SelectNote?noteId=` in `classes3.dex`. The extension now launches this URI with the current clone package. The route still needs a physical-device test.
- `ISpenNoteZoomScroller.scrollToContentRect(RectF)` is present in `classes6.dex` and `classes11.dex` variants; `convertViewPointIntoContentPoint(PointF)` is present in `classes11.dex`. Runtime availability in the main composer process must be verified.

These are static API findings only. The new outline/link UI is compiled in CI and guarded by reflection; none of the above replaces device acceptance.
