package io.github.pyaston.snoteplus.extension;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;
import java.util.ArrayList;

final class OutlineBackupCodec {
    private OutlineBackupCodec() {}

    static String encode(OutlineTransfer.Snapshot data) throws Exception {
        JSONArray entries = new JSONArray();
        for (int i = 0; i < data.tree.size(); i++) {
            OutlineTree.Entry e = data.tree.get(i);
            JSONObject item = new JSONObject().put("title", e.title).put("pageId", e.pageId)
                .put("pageNumber", data.pageNumbers.get(i)).put("level", e.level).put("collapsed", e.collapsed);
            if (e.region != null) item.put("anchor", new JSONObject().put("left", e.region.left)
                .put("top", e.region.top).put("right", e.region.right).put("bottom", e.region.bottom));
            entries.put(item);
        }
        return new JSONObject().put("format", OutlineTransfer.FORMAT).put("version", OutlineTransfer.VERSION)
            .put("noteId", data.noteId).put("pageCount", data.pageCount).put("entries", entries).toString(2);
    }

    static OutlineTransfer.Snapshot decode(String text) throws Exception {
        // Bound recursive JSON nesting before Android's recursive parser sees the file.
        int depth = 0;
        boolean quoted = false, escaped = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '"') quoted = false;
            } else if (c == '"') quoted = true;
            else if (c == '\'' || c == '/' || c == '#') throw new IllegalArgumentException("Non-standard JSON syntax");
            else if (c == '{' || c == '[') { if (++depth > 8) throw new IllegalArgumentException("JSON too deep"); }
            else if (c == '}' || c == ']') { if (--depth < 0) throw new IllegalArgumentException("Invalid JSON"); }
        }
        if (quoted || depth != 0) throw new IllegalArgumentException("Invalid JSON");
        JSONTokener tokenizer = new JSONTokener(text);
        Object value = tokenizer.nextValue();
        if (!(value instanceof JSONObject) || tokenizer.nextClean() != 0)
            throw new IllegalArgumentException("Invalid backup document");
        JSONObject root = (JSONObject) value;
        if (!OutlineTransfer.FORMAT.equals(string(root, "format")) || integer(root, "version") != OutlineTransfer.VERSION)
            throw new IllegalArgumentException("Unsupported backup format/version");
        JSONArray array = root.getJSONArray("entries");
        if (array.length() > OutlineTree.MAX_ENTRIES) throw new IllegalArgumentException("Too many entries");
        ArrayList<OutlineTree.Entry> entries = new ArrayList<>();
        ArrayList<Integer> pages = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject e = array.getJSONObject(i);
            Object collapsed = e.get("collapsed");
            if (!(collapsed instanceof Boolean)) throw new IllegalArgumentException("Invalid collapsed flag");
            OutlineTree.Region region = null;
            if (e.has("anchor")) {
                JSONObject anchor = e.getJSONObject("anchor");
                region = new OutlineTree.Region((float) anchor.getDouble("left"), (float) anchor.getDouble("top"),
                    (float) anchor.getDouble("right"), (float) anchor.getDouble("bottom"));
            }
            entries.add(new OutlineTree.Entry(string(e, "title"), string(e, "pageId"), integer(e, "level"),
                (Boolean) collapsed, region));
            pages.add(integer(e, "pageNumber"));
        }
        return new OutlineTransfer.Snapshot(string(root, "noteId"), integer(root, "pageCount"), new OutlineTree(entries), pages);
    }

    private static String string(JSONObject o, String name) throws Exception {
        Object value = o.get(name);
        if (!(value instanceof String)) throw new IllegalArgumentException("Invalid string: " + name);
        return (String) value;
    }

    private static int integer(JSONObject o, String name) throws Exception {
        Object value = o.get(name);
        if (!(value instanceof Number)) throw new IllegalArgumentException("Invalid integer: " + name);
        double number = ((Number) value).doubleValue();
        if (number != (int) number) throw new IllegalArgumentException("Invalid integer: " + name);
        return (int) number;
    }
}
