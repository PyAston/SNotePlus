package io.github.pyaston.snoteplus.extension;

import java.util.ArrayList;
import java.util.List;

/** Preorder outline. Each entry's depth describes its parent; a subtree is contiguous. */
final class OutlineTree {
    static final int MAX_LEVEL = 7; // 8 visible levels, root = 0.
    static final int MAX_ENTRIES = 500;

    static final class Entry {
        final String title;
        final String pageId;
        final int level;
        final boolean collapsed;

        Entry(String title, String pageId, int level, boolean collapsed) {
            if (title == null || title.trim().isEmpty() || pageId == null || pageId.isEmpty())
                throw new IllegalArgumentException("Empty outline entry");
            this.title = title;
            this.pageId = pageId;
            this.level = level;
            this.collapsed = collapsed;
        }

        Entry level(int value) { return new Entry(title, pageId, value, collapsed); }
        Entry title(String value) { return new Entry(value, pageId, level, collapsed); }
        Entry collapsed(boolean value) { return new Entry(title, pageId, level, value); }
    }

    private final ArrayList<Entry> entries;

    OutlineTree(List<Entry> input) {
        entries = new ArrayList<>(input);
        validate();
    }

    private void validate() {
        if (entries.size() > MAX_ENTRIES) throw new IllegalArgumentException("Too many outline entries");
        int previous = -1;
        for (Entry e : entries) {
            if (e.level < 0 || e.level > MAX_LEVEL || e.level > previous + 1)
                throw new IllegalArgumentException("Invalid outline hierarchy");
            previous = e.level;
        }
    }

    int size() { return entries.size(); }
    Entry get(int i) { return entries.get(i); }
    private ArrayList<Entry> copy() { return new ArrayList<>(entries); }

    int end(int i) {
        int level = get(i).level;
        int end = i + 1;
        while (end < size() && get(end).level > level) end++;
        return end;
    }

    boolean hasChildren(int i) { return end(i) > i + 1; }

    int parent(int i) {
        int level = get(i).level;
        if (level == 0) return -1;
        for (int j = i - 1; j >= 0; j--) if (get(j).level < level) return j;
        throw new IllegalStateException("Missing parent");
    }

    int previousSibling(int i) {
        int level = get(i).level;
        for (int j = i - 1; j >= 0; j--) {
            if (get(j).level < level) return -1;
            if (get(j).level == level) return j;
        }
        return -1;
    }

    int nextSibling(int i) {
        int j = end(i);
        return j < size() && get(j).level == get(i).level ? j : -1;
    }

    List<Integer> visible() {
        ArrayList<Integer> result = new ArrayList<>();
        for (int i = 0; i < size();) {
            result.add(i);
            i = get(i).collapsed ? end(i) : i + 1;
        }
        return result;
    }

    OutlineTree add(int parent, String title, String pageId) {
        if (size() >= MAX_ENTRIES) throw new IllegalArgumentException("Too many outline entries");
        int level = parent < 0 ? 0 : get(parent).level + 1;
        ArrayList<Entry> next = copy();
        if (parent >= 0) next.set(parent, get(parent).collapsed(false));
        next.add(parent < 0 ? size() : end(parent), new Entry(title, pageId, level, false));
        return new OutlineTree(next);
    }

    OutlineTree rename(int i, String title) {
        ArrayList<Entry> next = copy();
        next.set(i, get(i).title(title));
        return new OutlineTree(next);
    }

    OutlineTree toggle(int i) {
        if (!hasChildren(i)) return this;
        ArrayList<Entry> next = copy();
        next.set(i, get(i).collapsed(!get(i).collapsed));
        return new OutlineTree(next);
    }

    boolean canIndent(int i) {
        if (previousSibling(i) < 0) return false;
        for (int j = i; j < end(i); j++) if (get(j).level >= MAX_LEVEL) return false;
        return true;
    }

    OutlineTree indent(int i) {
        if (!canIndent(i)) throw new IllegalArgumentException("Cannot indent");
        int sibling = previousSibling(i);
        ArrayList<Entry> next = copy();
        next.set(sibling, get(sibling).collapsed(false));
        for (int j = i; j < end(i); j++) next.set(j, get(j).level(get(j).level + 1));
        return new OutlineTree(next);
    }

    /** Move node and descendants after the old parent's whole subtree. */
    OutlineTree outdent(int i) {
        int parent = parent(i);
        if (parent < 0) throw new IllegalArgumentException("Already root");
        int stop = end(i), parentEnd = end(parent);
        ArrayList<Entry> moved = new ArrayList<>();
        for (int j = i; j < stop; j++) moved.add(get(j).level(get(j).level - 1));
        ArrayList<Entry> next = copy();
        next.subList(i, stop).clear();
        next.addAll(parentEnd - (stop - i), moved);
        return new OutlineTree(next);
    }

    OutlineTree moveUp(int i) {
        int sibling = previousSibling(i);
        if (sibling < 0) throw new IllegalArgumentException("No previous sibling");
        return swap(sibling, i, end(i));
    }

    OutlineTree moveDown(int i) {
        int sibling = nextSibling(i);
        if (sibling < 0) throw new IllegalArgumentException("No next sibling");
        return swap(i, sibling, end(sibling));
    }

    /** Drag to another sibling's position, keeping each complete subtree intact. */
    OutlineTree moveSiblingTo(int from, int target) {
        if (from == target) return this;
        if (parent(from) != parent(target)) throw new IllegalArgumentException("Different parents");
        Entry moving = get(from), destination = get(target);
        boolean down = from < target;
        OutlineTree next = this;
        int i = from;
        while (true) {
            int sibling = down ? next.nextSibling(i) : next.previousSibling(i);
            if (sibling < 0) throw new IllegalStateException("Unreachable sibling");
            boolean done = next.get(sibling) == destination;
            next = down ? next.moveDown(i) : next.moveUp(i);
            i = next.entries.indexOf(moving);
            if (done) return next;
        }
    }

    /** Swap two adjacent complete subtrees. */
    private OutlineTree swap(int a, int b, int c) {
        ArrayList<Entry> next = copy();
        ArrayList<Entry> right = new ArrayList<>(entries.subList(b, c));
        ArrayList<Entry> left = new ArrayList<>(entries.subList(a, b));
        next.subList(a, c).clear();
        next.addAll(a, right);
        next.addAll(a + right.size(), left);
        return new OutlineTree(next);
    }

    /** Delete only this heading; retain descendants and promote each by one level. */
    OutlineTree delete(int i) {
        ArrayList<Entry> next = copy();
        for (int j = i + 1; j < end(i); j++) next.set(j, get(j).level(get(j).level - 1));
        next.remove(i);
        return new OutlineTree(next);
    }
}
