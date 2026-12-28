# O04 device verification (Samsung Notes 4.4.46.22)

Use the clone with the existing O01 outline patch enabled. Back up notes before replacing the clone.

- [ ] The outline line icon is a direct action in the native editor toolbar, not a floating text button. Open/close repeatedly; reopen the editor and check no duplicate icon. Check handwriting/text modes, read mode and full-screen.
- [ ] Thumbnail menu still opens the same panel; opening from a thumbnail binds the Add action to that page.
- [ ] Light/dark themes, landscape/portrait and split-screen: panel surface, borders, labels and glyphs are legible.
- [ ] Drag header/handle with finger or S Pen; resize from lower-right. Cannot move outside the editor. Close/reopen; check geometry restoration for the same orientation.
- [ ] Tap +. A default page title appears in the list, selected for immediate inline rename. Enter Chinese text and save by checkmark or keyboard Done. Cancel rename leaves the default title. Long-press title to rename an existing entry.
- [ ] Create at least three root titles and two child titles. Drag a root handle over another root; its descendants follow. Drag siblings in both directions. Drag to a different parent must not alter the tree.
- [ ] Expand/collapse, page jump without closing the panel, current page indicator, add child, deletion preserves pages and descendants.
- [ ] Type and draw outside the panel, use native toolbar controls, dismiss keyboard, rotate while editing, exit note and reopen; compare the original note app.
- [ ] Confirm O01/O02 outline data survives, and C01 cover PNG export still works if enabled.

Known limitations: sibling drag does not change hierarchy (use promote/demote in the row menu); destructive deletion still asks for confirmation. Menu placement and IME behavior require physical-device verification.
