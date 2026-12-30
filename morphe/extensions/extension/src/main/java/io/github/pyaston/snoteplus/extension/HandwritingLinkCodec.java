package io.github.pyaston.snoteplus.extension;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;

/**
 * Strict, versioned, line-oriented persistence format for O18.
 * Strings are URL-safe Base64 UTF-8; coordinates are normalized floats.
 * The codec has no Android dependencies so the exact same parser is unit-tested in CI.
 */
final class HandwritingLinkCodec {
    private static final String HEADER = "SNOTEPLUS-HWLINKS/1";
    private static final int MAX_ENCODED_CHARS = 512 * 1024;
    private static final int MAX_LINE_CHARS = 8192;

    private HandwritingLinkCodec() {}

    static String encode(HandwritingLinkIndex index) {
        if (index == null) throw new IllegalArgumentException("Missing index");
        StringBuilder out = new StringBuilder(HEADER).append('\n');
        for (HandwritingLink link : index.all()) {
            out.append(text(link.id)).append(',')
                .append(text(link.label)).append(',')
                .append(text(link.sourcePageId)).append(',')
                .append(Float.toString(link.left)).append(',')
                .append(Float.toString(link.top)).append(',')
                .append(Float.toString(link.right)).append(',')
                .append(Float.toString(link.bottom)).append(',')
                .append(text(link.targetPageId)).append(',')
                .append(Float.toString(link.targetX)).append(',')
                .append(Float.toString(link.targetY)).append('\n');
            if (out.length() > MAX_ENCODED_CHARS)
                throw new IllegalArgumentException("Link data exceeds storage limit");
        }
        return out.toString();
    }

    static HandwritingLinkIndex decode(String encoded) {
        if (encoded == null || encoded.length() > MAX_ENCODED_CHARS)
            throw new IllegalArgumentException("Invalid link data size");
        String[] lines = encoded.split("\\n", -1);
        if (lines.length == 0 || !HEADER.equals(lines[0]))
            throw new IllegalArgumentException("Unsupported link data version");
        ArrayList<HandwritingLink> links = new ArrayList<>();
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i];
            if (line.isEmpty()) continue;
            if (line.length() > MAX_LINE_CHARS || links.size() >= HandwritingLinkIndex.MAX_LINKS)
                throw new IllegalArgumentException("Invalid link record count or size");
            String[] c = line.split(",", -1);
            if (c.length != 10) throw new IllegalArgumentException(
                "Invalid link record at line " + (i + 1) + ": expected 10 fields, found " + c.length);
            links.add(new HandwritingLink(
                untext(c[0]), untext(c[1]), untext(c[2]),
                number(c[3]), number(c[4]), number(c[5]), number(c[6]),
                untext(c[7]), number(c[8]), number(c[9])));
        }
        return new HandwritingLinkIndex(links);
    }

    private static String text(String value) {
        return Base64.getUrlEncoder().withoutPadding()
            .encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String untext(String value) {
        try {
            byte[] bytes = Base64.getUrlDecoder().decode(value);
            return StandardCharsets.UTF_8.newDecoder()
                .decode(java.nio.ByteBuffer.wrap(bytes)).toString();
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid encoded text", e);
        }
    }

    private static float number(String value) {
        try { return Float.parseFloat(value); }
        catch (NumberFormatException e) { throw new IllegalArgumentException("Invalid coordinate", e); }
    }
}
