package io.github.pyaston.snoteplus.extension;

import java.util.ArrayList;
import java.util.List;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Portable outline metadata only; never reads or writes note page contents. */
final class OutlineTransfer {
    static final String FORMAT = "snoteplus-outline";
    static final int VERSION = 1;
    static final int MAX_BYTES = 1024 * 1024;
    static final int MAX_PAGES = 1000000;

    interface Pages {
        int count() throws Exception;
        int index(String id) throws Exception; // zero based, -1 if missing
        String id(int index) throws Exception;
    }

    static final class Snapshot {
        final String noteId;
        final int pageCount;
        final OutlineTree tree;
        final List<Integer> pageNumbers;

        Snapshot(String noteId, int pageCount, OutlineTree tree, List<Integer> pageNumbers) {
            if (noteId == null || noteId.trim().isEmpty() || noteId.length() > 256
                    || pageCount < 0 || pageCount > MAX_PAGES || pageNumbers.size() != tree.size())
                throw new IllegalArgumentException("Invalid outline backup metadata");
            for (int i = 0; i < tree.size(); i++) {
                OutlineTree.Entry e = tree.get(i);
                int page = pageNumbers.get(i);
                if (e.title.length() > 120 || e.pageId.length() > 256 || (page != -1 && (page < 1 || page > pageCount)))
                    throw new IllegalArgumentException("Invalid outline backup entry");
            }
            this.noteId = noteId;
            this.pageCount = pageCount;
            this.tree = tree;
            this.pageNumbers = new ArrayList<>(pageNumbers);
        }
    }

    static Snapshot capture(String noteId, OutlineTree tree, Pages pages) throws Exception {
        int count = pages.count();
        ArrayList<Integer> numbers = new ArrayList<>();
        for (int i = 0; i < tree.size(); i++) {
            int index = pages.index(tree.get(i).pageId);
            numbers.add(index >= 0 && index < count ? index + 1 : -1);
        }
        return new Snapshot(noteId, count, tree, numbers);
    }

    static final class Mapped {
        final OutlineTree tree;
        final int missing;
        final boolean sameNote;
        Mapped(OutlineTree tree, int missing, boolean sameNote) {
            this.tree = tree; this.missing = missing; this.sameNote = sameNote;
        }
    }

    static Mapped map(Snapshot source, String destinationNoteId, Pages destination) throws Exception {
        boolean same = source.noteId.equals(destinationNoteId);
        int count = destination.count(), missing = 0;
        ArrayList<OutlineTree.Entry> result = new ArrayList<>();
        for (int i = 0; i < source.tree.size(); i++) {
            OutlineTree.Entry entry = source.tree.get(i);
            String id;
            if (same) {
                id = entry.pageId;
                int index = destination.index(id);
                if (index < 0 || index >= count) missing++;
            } else {
                int number = source.pageNumbers.get(i);
                if (number >= 1 && number <= count) {
                    id = destination.id(number - 1);
                    if (id == null || id.isEmpty() || destination.index(id) != number - 1)
                        throw new IllegalStateException("Destination page changed");
                } else {
                    // A missing cross-note anchor must never silently target an unrelated page.
                    id = "snoteplus-unresolved:" + UUID.nameUUIDFromBytes(
                        (source.noteId + "\n" + entry.pageId).getBytes(StandardCharsets.UTF_8));
                    missing++;
                }
            }
            result.add(new OutlineTree.Entry(entry.title, id, entry.level, entry.collapsed, entry.region));
        }
        return new Mapped(new OutlineTree(result), missing, same);
    }

    static OutlineTree append(OutlineTree existing, OutlineTree incoming) {
        if (existing.size() + incoming.size() > OutlineTree.MAX_ENTRIES)
            throw new IllegalArgumentException("Outline limit exceeded");
        ArrayList<OutlineTree.Entry> result = new ArrayList<>();
        for (int i = 0; i < existing.size(); i++) result.add(existing.get(i));
        for (int i = 0; i < incoming.size(); i++) result.add(incoming.get(i));
        return new OutlineTree(result);
    }

    static String markdown(Snapshot source) {
        StringBuilder result = new StringBuilder("# 笔记大纲\n\n");
        for (int i = 0; i < source.tree.size(); i++) {
            OutlineTree.Entry e = source.tree.get(i);
            for (int n = 0; n < e.level; n++) result.append("  ");
            String title = e.title.replace('\r', ' ').replace('\n', ' ').replace("\\", "\\\\");
            title = title.replaceAll("([\\x60*_{}\\[\\]<>#+!|~])", "\\\\$1");
            result.append("- ").append(title).append(" （");
            int page = source.pageNumbers.get(i);
            result.append(page < 0 ? "页面失效" : "第 " + page + " 页");
            if (e.region != null) result.append("，手写区");
            result.append("）\n");
        }
        return result.toString();
    }
}
