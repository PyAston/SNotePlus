package io.github.pyaston.snoteplus.extension;

import java.util.UUID;

/**
 * A clickable region on a source note page that navigates to a point on a target
 * page. It may stay inside one note or cross note boundaries. Coordinates are
 * normalized page-local values (0..1), never device pixels or page indices.
 *
 * A whole-page region (0,0,1,1) is valid and is used by page/heading links that
 * have no lasso bounds. Handwriting links usually carry a tighter stroke region.
 */
final class NavigationLink {
    static final int MAX_ID_LENGTH = 128;
    static final int MAX_NOTE_ID_LENGTH = 256;
    static final int MAX_PAGE_ID_LENGTH = 256;
    static final int MAX_LABEL_LENGTH = 120;

    final String id;
    final String label;
    final String sourceNoteId;
    final String sourcePageId;
    final float sourceLeft;
    final float sourceTop;
    final float sourceRight;
    final float sourceBottom;
    final String targetNoteId;
    final String targetPageId;
    final float targetX;
    final float targetY;
    final long createdAt;

    NavigationLink(String id, String label,
            String sourceNoteId, String sourcePageId,
            float sourceLeft, float sourceTop, float sourceRight, float sourceBottom,
            String targetNoteId, String targetPageId, float targetX, float targetY,
            long createdAt) {
        this.id = required(id, "id", MAX_ID_LENGTH);
        this.label = optionalLabel(label);
        this.sourceNoteId = required(sourceNoteId, "sourceNoteId", MAX_NOTE_ID_LENGTH);
        this.sourcePageId = required(sourcePageId, "sourcePageId", MAX_PAGE_ID_LENGTH);
        this.targetNoteId = required(targetNoteId, "targetNoteId", MAX_NOTE_ID_LENGTH);
        this.targetPageId = required(targetPageId, "targetPageId", MAX_PAGE_ID_LENGTH);
        coordinate(sourceLeft, "sourceLeft");
        coordinate(sourceTop, "sourceTop");
        coordinate(sourceRight, "sourceRight");
        coordinate(sourceBottom, "sourceBottom");
        coordinate(targetX, "targetX");
        coordinate(targetY, "targetY");
        if (sourceRight <= sourceLeft || sourceBottom <= sourceTop)
            throw new IllegalArgumentException("Source region must have positive size");
        if (createdAt < 0) throw new IllegalArgumentException("Invalid creation time");
        this.sourceLeft = sourceLeft;
        this.sourceTop = sourceTop;
        this.sourceRight = sourceRight;
        this.sourceBottom = sourceBottom;
        this.targetX = targetX;
        this.targetY = targetY;
        this.createdAt = createdAt;
    }

    static NavigationLink create(String label,
            String sourceNoteId, String sourcePageId,
            float sourceLeft, float sourceTop, float sourceRight, float sourceBottom,
            String targetNoteId, String targetPageId, float targetX, float targetY,
            long createdAt) {
        return new NavigationLink(UUID.randomUUID().toString(), label,
            sourceNoteId, sourcePageId, sourceLeft, sourceTop, sourceRight, sourceBottom,
            targetNoteId, targetPageId, targetX, targetY, createdAt);
    }

    boolean contains(String pageId, float x, float y) {
        return sourcePageId.equals(pageId) && x >= sourceLeft && x <= sourceRight
            && y >= sourceTop && y <= sourceBottom;
    }

    float sourceArea() {
        return (sourceRight - sourceLeft) * (sourceBottom - sourceTop);
    }

    boolean crossNote() {
        return !sourceNoteId.equals(targetNoteId);
    }

    String sourceLabel() {
        return label.isEmpty() ? "页面链接" : label;
    }

    private static String required(String value, String name, int max) {
        if (value == null || value.trim().isEmpty() || value.length() > max)
            throw new IllegalArgumentException("Invalid " + name);
        return value;
    }

    private static String optionalLabel(String value) {
        String result = value == null ? "" : value.trim();
        if (result.length() > MAX_LABEL_LENGTH) throw new IllegalArgumentException("Invalid link label");
        return result;
    }

    private static void coordinate(float value, String name) {
        if (Float.isNaN(value) || Float.isInfinite(value) || value < 0f || value > 1f)
            throw new IllegalArgumentException("Invalid normalized coordinate: " + name);
    }
}
