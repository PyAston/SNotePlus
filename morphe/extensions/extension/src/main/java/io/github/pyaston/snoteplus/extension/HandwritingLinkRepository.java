package io.github.pyaston.snoteplus.extension;

import android.content.SharedPreferences;
import android.util.Log;

/**
 * Stores O18 links separately from Samsung Notes' document database and cloud records.
 * Each note UUID has an isolated key in its own SharedPreferences namespace.
 */
final class HandwritingLinkRepository {
    private static final String TAG = "SNotePlus-O18";
    private static final String PREFIX = "note:";
    private final SharedPreferences preferences;

    HandwritingLinkRepository(SharedPreferences preferences) {
        if (preferences == null) throw new IllegalArgumentException("Missing preferences");
        this.preferences = preferences;
    }

    synchronized HandwritingLinkIndex load(String noteId) {
        String key = key(noteId);
        String value = preferences.getString(key, null);
        if (value == null) return HandwritingLinkIndex.empty();
        try {
            return HandwritingLinkCodec.decode(value);
        } catch (RuntimeException e) {
            // Never replace unreadable data with an empty index: that could destroy links.
            Log.e(TAG, "Stored links are invalid; refusing to overwrite", e);
            throw new IllegalStateException("手写链接数据无法读取，已保护原数据", e);
        }
    }

    synchronized void save(String noteId, HandwritingLinkIndex index) {
        if (index == null) throw new IllegalArgumentException("Missing index");
        String encoded = HandwritingLinkCodec.encode(index);
        if (!preferences.edit().putString(key(noteId), encoded).commit())
            throw new IllegalStateException("保存手写链接失败");
    }

    synchronized void deleteNoteLinks(String noteId) {
        if (!preferences.edit().remove(key(noteId)).commit())
            throw new IllegalStateException("删除手写链接失败");
    }

    private static String key(String noteId) {
        if (noteId == null || noteId.trim().isEmpty() || noteId.length() > 256)
            throw new IllegalArgumentException("Invalid note UUID");
        return PREFIX + noteId;
    }
}
