package io.github.pyaston.snoteplus.extension;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Versioned portable JSON for extension-owned links and jump history. */
final class NavigationCodec {
    static final String LINKS_FORMAT = "snoteplus-links";
    static final String HISTORY_FORMAT = "snoteplus-history";
    static final int VERSION = 1;
    private NavigationCodec() {}

    static String encodeLinks(Iterable<NavigationLink> links) {
        ArrayList<Object> encoded = new ArrayList<>();
        for (NavigationLink link : links) {
            LinkedHashMap<String, Object> item = new LinkedHashMap<>();
            item.put("id", link.id);
            item.put("label", link.label);
            item.put("sourceNoteId", link.sourceNoteId);
            item.put("sourcePageId", link.sourcePageId);
            item.put("sourceLeft", link.sourceLeft);
            item.put("sourceTop", link.sourceTop);
            item.put("sourceRight", link.sourceRight);
            item.put("sourceBottom", link.sourceBottom);
            item.put("targetNoteId", link.targetNoteId);
            item.put("targetPageId", link.targetPageId);
            item.put("targetX", link.targetX);
            item.put("targetY", link.targetY);
            item.put("createdAt", link.createdAt);
            encoded.add(item);
        }
        LinkedHashMap<String, Object> root = new LinkedHashMap<>();
        root.put("format", LINKS_FORMAT);
        root.put("version", VERSION);
        root.put("links", encoded);
        return JsonLite.stringify(root);
    }

    static NavigationLinkIndex decodeLinks(String text) {
        Map<String, Object> root = JsonLite.object(JsonLite.parse(text));
        if (!LINKS_FORMAT.equals(JsonLite.string(root, "format")) || JsonLite.intValue(root, "version") != VERSION)
            throw new IllegalArgumentException("Unsupported link format");
        List<Object> array = JsonLite.array(require(root, "links"));
        if (array.size() > NavigationLinkIndex.MAX_LINKS)
            throw new IllegalArgumentException("Too many links");
        ArrayList<NavigationLink> result = new ArrayList<>();
        for (Object value : array) {
            Map<String, Object> item = JsonLite.object(value);
            result.add(new NavigationLink(
                JsonLite.string(item, "id"), JsonLite.string(item, "label"),
                JsonLite.string(item, "sourceNoteId"), JsonLite.string(item, "sourcePageId"),
                JsonLite.number(item, "sourceLeft"), JsonLite.number(item, "sourceTop"),
                JsonLite.number(item, "sourceRight"), JsonLite.number(item, "sourceBottom"),
                JsonLite.string(item, "targetNoteId"), JsonLite.string(item, "targetPageId"),
                JsonLite.number(item, "targetX"), JsonLite.number(item, "targetY"),
                JsonLite.integer(item, "createdAt")));
        }
        return new NavigationLinkIndex(result);
    }

    static String encodeHistory(NavigationHistory history) {
        ArrayList<Object> entries = new ArrayList<>();
        for (NavigationHistory.Entry entry : history.entries()) {
            LinkedHashMap<String, Object> item = new LinkedHashMap<>();
            item.put("noteId", entry.noteId);
            item.put("pageId", entry.pageId);
            item.put("label", entry.label);
            item.put("hasPoint", entry.hasPoint);
            item.put("x", entry.x);
            item.put("y", entry.y);
            entries.add(item);
        }
        LinkedHashMap<String, Object> root = new LinkedHashMap<>();
        root.put("format", HISTORY_FORMAT);
        root.put("version", VERSION);
        root.put("cursor", history.cursor());
        root.put("entries", entries);
        return JsonLite.stringify(root);
    }

    static NavigationHistory decodeHistory(String text) {
        Map<String, Object> root = JsonLite.object(JsonLite.parse(text));
        if (!HISTORY_FORMAT.equals(JsonLite.string(root, "format")) || JsonLite.intValue(root, "version") != VERSION)
            throw new IllegalArgumentException("Unsupported history format");
        List<Object> array = JsonLite.array(require(root, "entries"));
        if (array.size() > NavigationHistory.MAX_ENTRIES)
            throw new IllegalArgumentException("History too large");
        ArrayList<NavigationHistory.Entry> result = new ArrayList<>();
        for (Object value : array) {
            Map<String, Object> item = JsonLite.object(value);
            Object point = item.get("hasPoint");
            if (!(point instanceof Boolean)) throw new IllegalArgumentException("Invalid history point flag");
            result.add(new NavigationHistory.Entry(
                JsonLite.string(item, "noteId"), JsonLite.string(item, "pageId"),
                JsonLite.string(item, "label"), JsonLite.number(item, "x"), JsonLite.number(item, "y"),
                (Boolean) point));
        }
        int cursor = JsonLite.intValue(root, "cursor");
        return new NavigationHistory(result, cursor);
    }

    private static Object require(Map<String, Object> object, String key) {
        if (!object.containsKey(key)) throw new IllegalArgumentException("Missing field: " + key);
        return object.get(key);
    }
}
