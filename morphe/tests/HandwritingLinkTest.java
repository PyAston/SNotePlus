package io.github.pyaston.snoteplus.extension;

import java.util.ArrayList;
import java.util.Arrays;

public class HandwritingLinkTest {
    private static int checks;
    private static void check(boolean value, String name) {
        if (!value) throw new AssertionError(name);
        checks++;
    }
    private static HandwritingLink link(String id, String source, float l, float t, float r, float b,
            String target, float x, float y) {
        return new HandwritingLink(id, "C语言", source, l, t, r, b, target, x, y);
    }
    private static void invalid(Runnable action, String name) {
        try { action.run(); throw new AssertionError(name); }
        catch (IllegalArgumentException expected) { checks++; }
    }
    public static void main(String[] args) {
        HandwritingLink broad = link("broad", "page-1", .1f, .1f, .8f, .8f, "page-3", .5f, .2f);
        HandwritingLink exact = link("exact", "page-1", .3f, .3f, .5f, .5f, "page-3", .42f, .18f);
        HandwritingLink other = link("other", "page-2", .1f, .1f, .8f, .8f, "page-4", .5f, .5f);
        HandwritingLinkIndex index = new HandwritingLinkIndex(Arrays.asList(broad, exact, other));
        check(index.size() == 3, "initial size");
        check(index.findAt("page-1", .4f, .4f) == exact, "smallest overlapping region wins");
        check(index.findAt("page-1", .2f, .2f) == broad, "outer region hit");
        check(index.findAt("page-2", .2f, .2f) == other, "page isolation");
        check(index.findAt("page-3", .4f, .4f) == null, "target page is not source page");
        check(index.findAt("page-1", .9f, .9f) == null, "outside region");
        check(index.findAt("page-1", .1f, .1f) == broad, "inclusive boundary");
        check(index.findAt(null, .2f, .2f) == null, "null page safe");
        check(index.findAt("page-1", Float.NaN, .2f) == null, "NaN tap safe");
        check(exact.targetPageId.equals("page-3") && exact.targetX == .42f && exact.targetY == .18f,
            "target anchor retained");
        check(exact.area() < broad.area(), "normalized region area");

        HandwritingLink moved = link("exact", "page-1", .2f, .2f, .6f, .6f, "page-5", .7f, .7f);
        HandwritingLinkIndex replaced = index.upsert(moved);
        check(replaced.size() == 3 && replaced.get(1) == moved, "upsert replaces stable id");
        check(index.get(1) == exact, "upsert does not mutate old index");
        check(replaced.findAt("page-1", .4f, .4f) == moved, "hit test recalculated after replacement");
        HandwritingLinkIndex added = index.upsert(link("new", "page-1", .85f, .1f, .95f, .2f, "page-3", .1f, .1f));
        check(added.size() == 4, "append new link");
        check(index.remove("missing") == index, "unknown remove is no-op");
        check(index.remove("exact").size() == 2, "remove by id");
        check(index.withoutSourcePage("page-1").size() == 1, "remove source-page links");
        check(index.withoutSourcePage("page-1").get(0) == other, "other source retained");

        HandwritingLinkIndex empty = HandwritingLinkIndex.empty();
        check(empty.size() == 0 && empty.findAt("page-1", .5f, .5f) == null, "empty index");
        invalid(() -> link("bad", "page", -.1f, 0f, .5f, .5f, "target", .5f, .5f), "negative coordinate");
        invalid(() -> link("bad", "page", 0f, 0f, 1.1f, .5f, "target", .5f, .5f), "coordinate over one");
        invalid(() -> link("bad", "page", 0f, 0f, Float.NaN, .5f, "target", .5f, .5f), "NaN coordinate");
        invalid(() -> link("bad", "page", .5f, .5f, .5f, .8f, "target", .5f, .5f), "zero width");
        invalid(() -> link("bad", "page", .5f, .5f, .8f, .5f, "target", .5f, .5f), "zero height");
        invalid(() -> link("", "page", .1f, .1f, .2f, .2f, "target", .5f, .5f), "empty id");
        invalid(() -> link("id", " ", .1f, .1f, .2f, .2f, "target", .5f, .5f), "empty source page");
        invalid(() -> link("id", "page", .1f, .1f, .2f, .2f, "", .5f, .5f), "empty target page");
        invalid(() -> new HandwritingLinkIndex(Arrays.asList(broad, broad)), "duplicate id");

        ArrayList<HandwritingLink> full = new ArrayList<>();
        for (int i = 0; i < HandwritingLinkIndex.MAX_LINKS; i++)
            full.add(link("id-" + i, "page", .1f, .1f, .2f, .2f, "target", .5f, .5f));
        HandwritingLinkIndex atLimit = new HandwritingLinkIndex(full);
        invalid(() -> atLimit.upsert(link("overflow", "page", .1f, .1f, .2f, .2f, "target", .5f, .5f)),
            "link limit");
        // Persistence codec: round-trip Unicode labels and stable page IDs.
        String encoded = HandwritingLinkCodec.encode(index);
        HandwritingLinkIndex decoded = HandwritingLinkCodec.decode(encoded);
        check(decoded.size() == 3, "codec round-trip count");
        check(decoded.get(1).label.equals("C语言"), "codec preserves Unicode label");
        check(decoded.get(1).sourcePageId.equals("page-1"), "codec preserves source page ID");
        check(decoded.get(1).targetPageId.equals("page-3"), "codec preserves target page ID");
        check(decoded.findAt("page-1", .4f, .4f).id.equals("exact"), "codec preserves hit testing");
        check(HandwritingLinkCodec.decode("SNOTEPLUS-HWLINKS/1\n").size() == 0, "codec empty index");
        invalid(() -> HandwritingLinkCodec.decode(""), "codec rejects empty payload");
        invalid(() -> HandwritingLinkCodec.decode("SNOTEPLUS-HWLINKS/2\n"), "codec rejects unknown version");
        invalid(() -> HandwritingLinkCodec.decode("SNOTEPLUS-HWLINKS/1\nnot-a-record\n"), "codec rejects malformed record");
        invalid(() -> HandwritingLinkCodec.decode("SNOTEPLUS-HWLINKS/1\n!,,,0,0,1,1,,0.5,0.5\n"),
            "codec rejects invalid base64/record");
        System.out.println("HandwritingLink: " + checks + " checks passed");
    }
}
