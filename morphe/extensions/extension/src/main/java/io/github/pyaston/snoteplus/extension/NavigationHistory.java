package io.github.pyaston.snoteplus.extension;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Bounded jump history with a cursor and both back and forward navigation.
 * Visiting a location after going back discards the forward branch.
 */
final class NavigationHistory {
    static final int MAX_ENTRIES = 100;
    static final int MAX_LABEL_LENGTH = 120;
    private final List<Entry> entries;
    private final int cursor;

    NavigationHistory(List<Entry> input, int cursor) {
        if (input == null || input.size() > MAX_ENTRIES)
            throw new IllegalArgumentException("Invalid history");
        ArrayList<Entry> copy = new ArrayList<>();
        for (Entry entry : input) {
            if (entry == null) throw new IllegalArgumentException("Null history entry");
            copy.add(entry);
        }
        if (copy.isEmpty()) {
            if (cursor != -1) throw new IllegalArgumentException("Empty history must have cursor -1");
        } else if (cursor < 0 || cursor >= copy.size()) {
            throw new IllegalArgumentException("History cursor out of range");
        }
        entries = Collections.unmodifiableList(copy);
        this.cursor = cursor;
    }

    static NavigationHistory empty() {
        return new NavigationHistory(Collections.<Entry>emptyList(), -1);
    }

    int size() { return entries.size(); }
    int cursor() { return cursor; }
    List<Entry> entries() { return entries; }
    Entry current() { return cursor < 0 ? null : entries.get(cursor); }
    boolean canGoBack() { return cursor > 0; }
    boolean canGoForward() { return cursor >= 0 && cursor + 1 < entries.size(); }

    NavigationHistory visit(Entry next) {
        if (next == null) throw new IllegalArgumentException("Missing history entry");
        Entry current = current();
        if (current != null && current.sameLocation(next)) return this;
        ArrayList<Entry> copy = new ArrayList<>();
        for (int i = 0; i <= cursor; i++) copy.add(entries.get(i));
        copy.add(next);
        int nextCursor = copy.size() - 1;
        while (copy.size() > MAX_ENTRIES) {
            copy.remove(0);
            nextCursor--;
        }
        return new NavigationHistory(copy, nextCursor);
    }

    Move back() {
        if (!canGoBack()) return null;
        int nextCursor = cursor - 1;
        return new Move(new NavigationHistory(entries, nextCursor), entries.get(nextCursor));
    }

    Move forward() {
        if (!canGoForward()) return null;
        int nextCursor = cursor + 1;
        return new Move(new NavigationHistory(entries, nextCursor), entries.get(nextCursor));
    }

    static final class Move {
        final NavigationHistory history;
        final Entry destination;
        Move(NavigationHistory history, Entry destination) {
            this.history = history;
            this.destination = destination;
        }
    }

    static final class Entry {
        final String noteId;
        final String pageId;
        final String label;
        final float x;
        final float y;
        final boolean hasPoint;

        Entry(String noteId, String pageId, String label, float x, float y, boolean hasPoint) {
            this.noteId = required(noteId, "noteId", 256);
            this.pageId = required(pageId, "pageId", 256);
            String normalized = label == null ? "" : label.trim();
            if (normalized.length() > MAX_LABEL_LENGTH)
                throw new IllegalArgumentException("History label too long");
            this.label = normalized;
            if (hasPoint) {
                coordinate(x, "x");
                coordinate(y, "y");
            } else if (x != 0f || y != 0f) {
                throw new IllegalArgumentException("Unused point must be zero");
            }
            this.x = x;
            this.y = y;
            this.hasPoint = hasPoint;
        }

        boolean sameLocation(Entry other) {
            return other != null && noteId.equals(other.noteId) && pageId.equals(other.pageId)
                && hasPoint == other.hasPoint && (!hasPoint || (x == other.x && y == other.y));
        }

        private static String required(String value, String name, int max) {
            if (value == null || value.trim().isEmpty() || value.length() > max)
                throw new IllegalArgumentException("Invalid " + name);
            return value;
        }

        private static void coordinate(float value, String name) {
            if (Float.isNaN(value) || Float.isInfinite(value) || value < 0f || value > 1f)
                throw new IllegalArgumentException("Invalid normalized coordinate: " + name);
        }
    }
}
