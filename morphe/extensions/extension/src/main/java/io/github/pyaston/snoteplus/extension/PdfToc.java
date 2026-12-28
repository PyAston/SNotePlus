package io.github.pyaston.snoteplus.extension;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Portable table of contents extracted from a PDF. It intentionally contains
 * titles, one-based page numbers and hierarchy levels only; the importer maps
 * those page numbers to stable destination page IDs when the user confirms.
 */
final class PdfToc {
    static final String FORMAT = "snoteplus-toc";
    static final int VERSION = 1;
    static final int MAX_ENTRIES = OutlineTree.MAX_ENTRIES;
    static final int MAX_RAW_LEVEL = 64;
    private final List<Entry> entries;

    PdfToc(List<Entry> entries) {
        if (entries == null || entries.size() > MAX_ENTRIES)
            throw new IllegalArgumentException("Invalid table of contents");
        ArrayList<Entry> copy = new ArrayList<>();
        int previous = -1;
        for (Entry entry : entries) {
            if (entry == null) throw new IllegalArgumentException("Null TOC entry");
            if (entry.level > OutlineTree.MAX_LEVEL || entry.level > previous + 1)
                throw new IllegalArgumentException("Invalid TOC hierarchy");
            previous = entry.level;
            copy.add(entry);
        }
        this.entries = Collections.unmodifiableList(copy);
    }

    static PdfToc normalize(List<Entry> raw) {
        if (raw == null || raw.isEmpty()) throw new IllegalArgumentException("Empty table of contents");
        int minLevel = Integer.MAX_VALUE;
        for (Entry entry : raw) minLevel = Math.min(minLevel, entry.level);
        ArrayList<Entry> normalized = new ArrayList<>();
        int previous = -1;
        for (Entry entry : raw) {
            int level = Math.max(0, entry.level - minLevel);
            level = Math.min(level, OutlineTree.MAX_LEVEL);
            level = Math.min(level, previous + 1);
            normalized.add(new Entry(entry.title, entry.pageNumber, level));
            previous = level;
        }
        return new PdfToc(normalized);
    }

    int size() { return entries.size(); }
    boolean isEmpty() { return entries.isEmpty(); }
    List<Entry> entries() { return entries; }

    OutlineTransfer.Snapshot toSnapshot(String sourceId, int minimumPageCount) {
        if (sourceId == null || sourceId.trim().isEmpty() || sourceId.length() > 256)
            throw new IllegalArgumentException("Invalid TOC source id");
        if (minimumPageCount < 0 || minimumPageCount > OutlineTransfer.MAX_PAGES)
            throw new IllegalArgumentException("Invalid page count");
        int pageCount = minimumPageCount;
        for (Entry entry : entries) pageCount = Math.max(pageCount, entry.pageNumber);
        if (pageCount < 1 || pageCount > OutlineTransfer.MAX_PAGES)
            throw new IllegalArgumentException("Invalid page count");
        ArrayList<OutlineTree.Entry> treeEntries = new ArrayList<>();
        ArrayList<Integer> pages = new ArrayList<>();
        for (Entry entry : entries) {
            treeEntries.add(new OutlineTree.Entry(entry.title, "snoteplus-toc-page-" + entry.pageNumber, entry.level, false));
            pages.add(entry.pageNumber);
        }
        return new OutlineTransfer.Snapshot(sourceId, pageCount, new OutlineTree(treeEntries), pages);
    }

    /** A unique synthetic note id guarantees ordinal matching in OutlineTransfer.map. */
    static OutlineTransfer.Snapshot decodeSnapshot(String text) {
        PdfToc toc = decode(text);
        return toc.toSnapshot("pdf-toc:" + UUID.randomUUID().toString(), 1);
    }

    static String encode(PdfToc toc) {
        ArrayList<Object> entries = new ArrayList<>();
        for (Entry entry : toc.entries) {
            LinkedHashMap<String, Object> item = new LinkedHashMap<>();
            item.put("title", entry.title);
            item.put("pageNumber", entry.pageNumber);
            item.put("level", entry.level);
            entries.add(item);
        }
        LinkedHashMap<String, Object> root = new LinkedHashMap<>();
        root.put("format", FORMAT);
        root.put("version", VERSION);
        root.put("entries", entries);
        return JsonLite.stringify(root);
    }

    static PdfToc decode(String text) {
        Map<String, Object> root = JsonLite.object(JsonLite.parse(text));
        if (!FORMAT.equals(JsonLite.string(root, "format")) || JsonLite.intValue(root, "version") != VERSION)
            throw new IllegalArgumentException("Unsupported TOC format");
        List<Object> array = JsonLite.array(root.get("entries"));
        if (array.isEmpty() || array.size() > MAX_ENTRIES)
            throw new IllegalArgumentException("Invalid number of TOC entries");
        ArrayList<Entry> raw = new ArrayList<>();
        for (Object value : array) {
            Map<String, Object> item = JsonLite.object(value);
            long page = JsonLite.integer(item, "pageNumber");
            long level = JsonLite.integer(item, "level");
            if (page < 1 || page > OutlineTransfer.MAX_PAGES || level < 0 || level > MAX_RAW_LEVEL)
                throw new IllegalArgumentException("Invalid TOC entry");
            raw.add(new Entry(JsonLite.string(item, "title"), (int) page, (int) level));
        }
        return normalize(raw);
    }

    static boolean looksLikeToc(String text) {
        try {
            Map<String, Object> root = JsonLite.object(JsonLite.parse(text));
            return FORMAT.equals(root.get("format"));
        } catch (RuntimeException e) {
            return false;
        }
    }

    static final class Entry {
        final String title;
        final int pageNumber;
        final int level;

        Entry(String title, int pageNumber, int level) {
            String normalized = title == null ? "" : title.trim().replace('\n', ' ').replace('\r', ' ');
            if (normalized.isEmpty() || normalized.length() > 120)
                throw new IllegalArgumentException("Invalid TOC title");
            if (pageNumber < 1 || pageNumber > OutlineTransfer.MAX_PAGES)
                throw new IllegalArgumentException("Invalid TOC page number");
            if (level < 0 || level > MAX_RAW_LEVEL)
                throw new IllegalArgumentException("Invalid TOC level");
            this.title = normalized;
            this.pageNumber = pageNumber;
            this.level = level;
        }
    }
}
