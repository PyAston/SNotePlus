# O02 hierarchical outline device test

Target Samsung Notes 4.4.46.22. O02 is cumulative; the existing O01 patch name and menu hooks are retained so no separate patch is needed.

## Local model test
`OutlineTreeTest` passed 26 checks using Java 21 source launch in the development environment (pure model, not Android UI). On a machine with JDK:
```sh
mkdir -p build/outline-test
javac -d build/outline-test morphe/extensions/extension/src/main/java/io/github/pyaston/snoteplus/extension/OutlineTree.java morphe/tests/OutlineTreeTest.java
java -cp build/outline-test io.github.pyaston.snoteplus.extension.OutlineTreeTest
```

## Device acceptance (not yet performed)
1. Preserve existing test notes and O01 entries by updating using the same patched app ID and signing key rather than uninstalling.
2. Open a page thumbnail menu and select SNotePlus · 笔记大纲. Verify prior O01 entries appear as root entries with unchanged titles and anchors.
3. Add A, B, C as roots with different anchor pages. Long-press B, choose 降一级; B should become a child of A. Add a child to B, then collapse A using its triangle and verify descendants hide.
4. Expand A; tap B and verify it jumps to its original page. Open outline again and confirm the same data remains.
5. Long-press B and choose 升一级; B and its descendants move after the former parent's subtree. Long-press a root and move it up/down; its entire subtree follows.
6. Delete a parent heading and verify its children survive and are promoted. No page is deleted.
7. Insert or reorder document pages; verify anchors still refer to intended content. Delete an anchored page; the entry should show 已删除 and not navigate elsewhere.
8. Repeat under a second note; data remains isolated. Force stop and reopen, including collapsed state. Verify native thumbnail actions and C01 still function.

## Constraints
Maximum eight levels and 500 entries per note. Sorting by sibling movement rather than drag-and-drop in this release. Local SharedPreferences continue using the O01 JSON array, adding level and collapsed fields; encrypted note-specific storage, cleanup of removed notes, export and sync are not implemented. Do not store sensitive outline titles. Uninstall/clear data removes local outline data. Older O01 builds may flatten O02 hierarchy if they edit it; avoid downgrading.
