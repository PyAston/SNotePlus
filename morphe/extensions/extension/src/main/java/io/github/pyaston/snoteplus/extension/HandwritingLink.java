package io.github.pyaston.snoteplus.extension;

import java.util.UUID;

/**
 * A link from a rectangular region on one note page to a point on another page.
 * All coordinates are normalized to the page content bounds (0..1), not screen pixels.
 * This keeps anchors independent of zoom, device density and panel position.
 */
final class HandwritingLink {
    static final int MAX_ID_LENGTH = 128;
    static final int MAX_PAGE_ID_LENGTH = 256;
    static final int MAX_LABEL_LENGTH = 120;

    final String id;
    final String label;
    final String sourcePageId;
    final float left;
    final float top;
    final float right;
    final float bottom;
    final String targetPageId;
    final float targetX;
    final float targetY;

    HandwritingLink(String id, String label, String sourcePageId,
            float left, float top, float right, float bottom,
            String targetPageId, float targetX, float targetY) {
        this.id = required(id, "id", MAX_ID_LENGTH);
        this.label = optional(label, MAX_LABEL_LENGTH);
        this.sourcePageId = required(sourcePageId, "sourcePageId", MAX_PAGE_ID_LENGTH);
        this.targetPageId = required(targetPageId, "targetPageId", MAX_PAGE_ID_LENGTH);
        coordinate(left, "left");
        coordinate(top, "top");
        coordinate(right, "right");
        coordinate(bottom, "bottom");
        coordinate(targetX, "targetX");
        coordinate(targetY, "targetY");
        if (right <= left || bottom <= top)
            throw new IllegalArgumentException("Source region must have positive width and height");
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        this.targetX = targetX;
        this.targetY = targetY;
    }

    static HandwritingLink create(String label, String sourcePageId,
            float left, float top, float right, float bottom,
            String targetPageId, float targetX, float targetY) {
        return new HandwritingLink(UUID.randomUUID().toString(), label, sourcePageId,
            left, top, right, bottom, targetPageId, targetX, targetY);
    }

    boolean contains(float x, float y) {
        return x >= left && x <= right && y >= top && y <= bottom;
    }

    float area() {
        return (right - left) * (bottom - top);
    }

    private static String required(String value, String name, int max) {
        if (value == null || value.trim().isEmpty() || value.length() > max)
            throw new IllegalArgumentException("Invalid " + name);
        return value;
    }

    private static String optional(String value, int max) {
        String result = value == null ? "" : value.trim();
        if (result.length() > max) throw new IllegalArgumentException("Invalid label");
        return result;
    }

    private static void coordinate(float value, String name) {
        if (Float.isNaN(value) || Float.isInfinite(value) || value < 0f || value > 1f)
            throw new IllegalArgumentException("Invalid normalized coordinate: " + name);
    }
}
