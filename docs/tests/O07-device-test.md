# O07 outline backup / restore device checks

Target: Samsung Notes 4.4.46.22, clone with existing O01 outline patch enabled. O04 toolbar and panel interaction is retained. Use the panel header More (⋮) menu.

1. Create a root and child hierarchy, collapse one parent, and verify +, jump and drag still work.
2. Export outline backup via system file picker. Save as JSON, open in a text viewer, verify format/version, noteId, pageCount, entries and one-based pageNumber. Test cancellation, alternate storage provider, and invalid folder. No note contents are exported.
3. Export Markdown; confirm all headings including collapsed children, indentation and page labels. Markdown is readable only, not an import format.
4. Reorder note pages, import the JSON into the original note; preview should say same note, and restored titles must jump to original page IDs, not old page numbers.
5. Delete a target page; import again and confirm the missing title remains visible as invalid, does not jump to another page.
6. Open another note with the same or fewer pages; import and confirm cross-note ordinal mapping warning. Out-of-range and previously invalid anchors remain invalid. Cancel must make no changes.
7. Test append and replace, then undo immediately. Check old outline restored and source pages unchanged. A subsequent outline edit invalidates one-step undo to prevent silently discarding changes.
8. Select malformed JSON, unsupported version, file over 1 MiB, invalid level/number, more than 500 entries; import should be rejected without modifying the existing outline.
9. Rotate or change notes while picker is open; if editor or outline changed, import must be safely rejected. Test native image/PDF chooser afterwards to confirm its result callback is unaffected.
10. Verify original app and cover export still work.

Model test commands on a JDK:
```sh
javac -d /tmp/snoteplus-test morphe/extensions/extension/src/main/java/io/github/pyaston/snoteplus/extension/{OutlineTree,OutlineTransfer}.java morphe/tests/{OutlineTreeTest,OutlineTransferTest}.java
java -cp /tmp/snoteplus-test io.github.pyaston.snoteplus.extension.OutlineTreeTest
java -cp /tmp/snoteplus-test io.github.pyaston.snoteplus.extension.OutlineTransferTest
```

Known limits: JSON refers to a single note's outline only; it contains titles, page IDs and note UUID in plaintext. Use a trusted local destination. Cross-note import is ordinal rather than semantic matching. No Samsung Cloud sync or native note format modification. Picker and Android JSON parsing need device testing.
