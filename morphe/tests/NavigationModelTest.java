package io.github.pyaston.snoteplus.extension;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class NavigationModelTest {
    private static int checks;
    private static void check(boolean value, String name) {
        if (!value) throw new AssertionError(name);
        checks++;
    }
    private static void invalid(Runnable action, String name) {
        try { action.run(); throw new AssertionError(name); }
        catch (IllegalArgumentException expected) { checks++; }
    }
    static NavigationLink link(String id, String label, String sourceNote, String sourcePage,
            String targetNote, String targetPage, float l, float t, float r, float b,
            float x, float y, long created) {
        return new NavigationLink(id, label, sourceNote, sourcePage, l, t, r, b,
            targetNote, targetPage, x, y, created);
    }
    private static void linksAndDirectory() {
        NavigationLink broad = link("broad", "C语言", "N1", "P1", "N1", "P3", .1f, .1f, .8f, .8f, .5f, .2f, 10);
        NavigationLink exact = link("exact", "指针", "N1", "P1", "N2", "P9", .3f, .3f, .5f, .5f, .42f, .18f, 20);
        NavigationLink other = link("other", "外部", "N2", "P2", "N3", "P7", .1f, .1f, .7f, .7f, .5f, .5f, 5);
        check(exact.crossNote() && !broad.crossNote(), "cross-note flag");
        check(exact.contains("P1", .4f, .4f) && !exact.contains("P9", .4f, .4f), "page isolation");
        check(Math.abs(exact.sourceArea() - .04f) < 0.0001f, "normalized source area");
        NavigationLinkIndex index = new NavigationLinkIndex(Arrays.asList(broad, exact, other));
        check(index.findAt("P1", .4f, .4f) == exact, "smallest overlapping region wins");
        check(index.findAt("P1", .2f, .2f) == broad, "outer region hit");
        check(index.findAt("P1", .9f, .9f) == null && index.findAt("P9", .5f, .5f) == null, "outside/null");
        check(index.findAt("P1", Float.NaN, .2f) == null, "NaN safe");
        NavigationLink sameAreaLater = link("later", "later", "N1", "P1", "N1", "P4", .3f, .3f, .5f, .5f, .1f, .1f, 99);
        check(new NavigationLinkIndex(Arrays.asList(exact, sameAreaLater)).findAt("P1", .4f, .4f) == exact,
            "equal area tie uses earliest creation");
        NavigationLink moved = link("exact", "new", "N1", "P2", "N1", "P8", .2f, .2f, .6f, .6f, .7f, .7f, 30);
        NavigationLinkIndex replaced = index.upsert(moved);
        check(replaced.size() == 3 && replaced.get(1) == moved && index.get(1) == exact, "immutable upsert");
        check(replaced.findAt("P1", .4f, .4f) == broad, "hit recalculated after replacement");
        check(index.upsert(link("new", "", "N1", "P1", "N1", "P5", .85f, .1f, .95f, .2f, .1f, .1f, 50)).size() == 4,
            "append");
        check(index.remove("missing") == index && index.remove("exact").size() == 2, "remove");
        check(index.withoutSourcePage("P1").size() == 1, "remove source page");
        invalid(() -> link("", "", "N", "P", "T", "Q", .1f, .1f, .2f, .2f, .5f, .5f, 1), "empty id");
        invalid(() -> link("id", "x", "N", "P", "T", "Q", -.1f, 0f, .5f, .5f, .5f, .5f, 1), "negative coordinate");
        invalid(() -> link("id", "x", "N", "P", "T", "Q", .5f, .5f, .5f, .7f, .5f, .5f, 1), "zero width");
        invalid(() -> link("id", "x", "N", "P", "T", "Q", .1f, .1f, .2f, .2f, Float.NaN, .5f, 1), "NaN target");
        invalid(() -> link("id", "x", "N", "P", "T", "Q", .1f, .1f, .2f, .2f, .5f, .5f, -1), "negative time");
        invalid(() -> new NavigationLinkIndex(Arrays.asList(broad, broad)), "duplicate id");

        LinkDirectory directory = new LinkDirectory(Arrays.asList(broad, exact, other));
        check(directory.size() == 3 && directory.outgoing("N1").size() == 2, "outgoing");
        check(directory.incoming("N1", "P3").equals(Collections.singletonList(broad)), "same-note incoming");
        check(directory.incoming("N2").size() == 1 && directory.incoming("N2").get(0) == exact, "cross-note backlink");
        check(directory.noteIds().size() == 3, "referenced notes");
        Map<String, java.util.Set<String>> pages = new LinkedHashMap<>();
        pages.put("N1", new java.util.LinkedHashSet<>(Arrays.asList("P1", "P3")));
        pages.put("N2", new java.util.LinkedHashSet<>(Arrays.asList("P2")));
        pages.put("N3", new java.util.LinkedHashSet<>(Arrays.asList("P7")));
        List<LinkDirectory.BrokenLink> broken = directory.broken(pages);
        check(broken.size() == 1 && broken.get(0).link == exact && !broken.get(0).sourceMissing
            && broken.get(0).targetMissing, "broken target reported");
        check(directory.indexFor("N1").size() == 2, "per-note index");
        check(directory.incomingBySource("N2").get("N1").get(0) == exact, "backlink grouping");
    }
    private static void history() {
        NavigationHistory h = NavigationHistory.empty();
        check(h.size() == 0 && h.cursor() == -1 && !h.canGoBack() && !h.canGoForward(), "empty history");
        NavigationHistory.Entry a = new NavigationHistory.Entry("N1", "P1", "A", 0f, 0f, false);
        NavigationHistory.Entry b = new NavigationHistory.Entry("N1", "P2", "B", .2f, .3f, true);
        NavigationHistory.Entry c = new NavigationHistory.Entry("N2", "P3", "C", 0f, 0f, false);
        h = h.visit(a).visit(b);
        check(h.size() == 2 && h.current() == b && h.visit(b) == h, "visit/duplicate");
        NavigationHistory.Move back = h.back();
        check(back != null && back.destination == a && back.history.canGoForward() && !back.history.canGoBack(),
            "back");
        NavigationHistory.Move forward = back.history.forward();
        check(forward != null && forward.destination == b && forward.history.current() == b, "forward");
        NavigationHistory branched = back.history.visit(c);
        check(branched.size() == 2 && branched.current() == c && !branched.canGoForward(), "visit truncates forward");
        NavigationHistory full = NavigationHistory.empty();
        for (int i = 0; i < 105; i++)
            full = full.visit(new NavigationHistory.Entry("N", "P" + i, "item " + i, 0f, 0f, false));
        check(full.size() == NavigationHistory.MAX_ENTRIES && full.current().pageId.equals("P104")
            && full.entries().get(0).pageId.equals("P5"), "bounded history");
        invalid(() -> new NavigationHistory.Entry("", "P", "x", 0f, 0f, false), "empty note");
        invalid(() -> new NavigationHistory.Entry("N", "P", "x", 1.1f, 0f, true), "point range");
        invalid(() -> new NavigationHistory.Entry("N", "P", "x", .5f, 0f, false), "unused point must be zero");
        invalid(() -> new NavigationHistory(Arrays.<NavigationHistory.Entry>asList(), 0), "bad empty cursor");
        invalid(() -> new NavigationHistory(Collections.singletonList(a), 1), "bad cursor");
    }
    private static void knowledgeGraph() {
        Map<String, String> notes = new LinkedHashMap<>();
        notes.put("N1", "Alpha");
        notes.put("N2", "Beta");
        List<NavigationLink> links = Arrays.asList(
            link("l1", "first", "N1", "P1", "N2", "Q1", .1f, .1f, .2f, .2f, .5f, .5f, 1),
            link("l2", "second", "N1", "P2", "N2", "Q2", .1f, .1f, .2f, .2f, .5f, .5f, 2),
            link("l3", "internal", "N1", "P1", "N1", "P9", .1f, .1f, .2f, .2f, .5f, .5f, 3),
            link("l4", "external", "N2", "P3", "N3", "R1", .1f, .1f, .2f, .2f, .5f, .5f, 4));
        KnowledgeGraph graph = KnowledgeGraph.from(notes, links);
        check(graph.nodeCount() == 3 && graph.edgeCount() == 2, "node/edge aggregate");
        KnowledgeGraph.Edge first = graph.edges().get(0);
        check(first.source.equals("N1") && first.target.equals("N2") && first.weight == 2, "parallel edges weighted");
        check(graph.edges().get(1).source.equals("N2") && graph.edges().get(1).target.equals("N3"), "edge sorting");
        check(graph.node("N3").label.startsWith("笔记"), "missing label fallback");
        check(graph.degree("N2") == 2 && graph.edgesFor("N1").size() == 1, "degree/edgesFor");
        KnowledgeGraph focused = graph.focus("N1", 2);
        check(focused.nodeCount() == 2 && focused.node("N1") != null && focused.node("N2") != null
            && focused.edgeCount() == 1, "focus keeps highest-degree nodes and focus");
        check(graph.toMermaid().startsWith("graph LR\n") && graph.toDot().contains("N1")
            && graph.toDot().contains("->"), "text exports");
        invalid(() -> KnowledgeGraph.from(null, links), "null input");
        invalid(() -> graph.focus("N1", 0), "zero focus limit");
    }
    private static void codec() {
        NavigationLink a = link("a", "标签", "N1", "P1", "N2", "Q2", .1f, .2f, .3f, .4f, .5f, .6f, 123456789L);
        String encoded = NavigationCodec.encodeLinks(Collections.singletonList(a));
        NavigationLinkIndex decoded = NavigationCodec.decodeLinks(encoded);
        check(decoded.size() == 1 && decoded.get(0).id.equals("a") && decoded.get(0).label.equals("标签")
            && decoded.get(0).targetY == .6f && decoded.get(0).createdAt == 123456789L, "link roundtrip");
        NavigationHistory h = NavigationHistory.empty()
            .visit(new NavigationHistory.Entry("N1", "P1", "A", 0f, 0f, false))
            .visit(new NavigationHistory.Entry("N1", "P2", "B", .25f, .75f, true));
        NavigationHistory h2 = NavigationCodec.decodeHistory(NavigationCodec.encodeHistory(h));
        check(h2.size() == 2 && h2.cursor() == 1 && h2.current().hasPoint && h2.current().x == .25f,
            "history roundtrip");
        invalid(() -> NavigationCodec.decodeLinks("{\"format\":\"bad\",\"version\":1,\"links\":[]}"), "bad link format");
        invalid(() -> NavigationCodec.decodeLinks("{\"format\":\"snoteplus-links\",\"version\":2,\"links\":[]}"), "version");
        invalid(() -> NavigationCodec.decodeLinks("[]"), "non-object");
        invalid(() -> NavigationCodec.decodeHistory("{\"format\":\"snoteplus-history\",\"version\":1,"
            + "\"cursor\":0,\"entries\":[]}"), "empty history cursor");
        invalid(() -> NavigationCodec.decodeHistory("{\"format\":\"snoteplus-history\",\"version\":1,"
            + "\"cursor\":1,\"entries\":[{\"noteId\":\"N\",\"pageId\":\"P\",\"label\":\"A\","
            + "\"hasPoint\":false,\"x\":0,\"y\":0}]}"), "empty cursor bounds");
    }
    public static void main(String[] args) {
        linksAndDirectory();
        history();
        knowledgeGraph();
        codec();
        System.out.println("NavigationModel: " + checks + " checks passed");
    }
}
