package io.github.pyaston.snoteplus.extension;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class PdfTocTest {
    private static int checks;
    private static void check(boolean value, String name) {
        if (!value) throw new AssertionError(name);
        checks++;
    }
    private static void invalid(Runnable action, String name) {
        try { action.run(); throw new AssertionError(name); }
        catch (IllegalArgumentException expected) { checks++; }
    }
    private static OutlineTransfer.Pages pages(final String... ids) {
        return new OutlineTransfer.Pages() {
            public int count() { return ids.length; }
            public int index(String id) { return Arrays.asList(ids).indexOf(id); }
            public String id(int index) { return ids[index]; }
        };
    }
    private static PdfToc.Entry e(String title, int page, int level) {
        return new PdfToc.Entry(title, page, level);
    }
    public static void main(String[] args) throws Exception {
        PdfToc toc = PdfToc.normalize(Arrays.asList(
            e("第 1 章", 1, 2), e("1.1 小节", 2, 3), e("第 2 章", 3, 2), e("2.1 小节", 4, 4)));
        check(toc.size() == 4, "size");
        check(toc.entries().get(0).level == 0 && toc.entries().get(1).level == 1
            && toc.entries().get(2).level == 0 && toc.entries().get(3).level == 1,
            "levels normalized relative to minimum and contiguous");
        PdfToc empty = PdfToc.normalize(Arrays.asList(e("only", 2, 8)));
        check(empty.entries().get(0).level == 0, "single entry normalized to root");
        List<PdfToc.Entry> deep = new ArrayList<>();
        for (int i = 0; i < 12; i++) deep.add(e("L" + i, i + 1, i + 10));
        PdfToc clamped = PdfToc.normalize(deep);
        check(clamped.entries().get(OutlineTree.MAX_LEVEL).level == OutlineTree.MAX_LEVEL
            && clamped.entries().get(11).level == OutlineTree.MAX_LEVEL, "level clamped to outline maximum");

        OutlineTransfer.Snapshot snapshot = toc.toSnapshot("pdf-toc:1", 2);
        check(snapshot.pageCount == 4 && snapshot.pageNumbers.equals(Arrays.asList(1, 2, 3, 4)),
            "snapshot page numbers");
        check(snapshot.tree.get(1).level == 1 && snapshot.tree.get(1).region == null, "snapshot hierarchy");
        OutlineTransfer.Mapped mapped = OutlineTransfer.map(snapshot, "destination", pages("d1", "d2", "d3", "d4"));
        check(!mapped.sameNote && mapped.missing == 0, "cross-note ordinal mapping");
        check(mapped.tree.get(0).pageId.equals("d1") && mapped.tree.get(3).pageId.equals("d4"),
            "destination page IDs");
        OutlineTransfer.Mapped shorter = OutlineTransfer.map(snapshot, "destination", pages("d1", "d2"));
        check(shorter.missing == 2 && shorter.tree.get(2).pageId.startsWith("snoteplus-unresolved:"),
            "out-of-range pages become unresolved");
        OutlineTransfer.Snapshot minimum = toc.toSnapshot("pdf-toc:1", 8);
        check(minimum.pageCount == 8, "minimum destination page count respected");

        String encoded = PdfToc.encode(toc);
        PdfToc decoded = PdfToc.decode(encoded);
        check(decoded.size() == toc.size() && decoded.entries().get(3).title.equals("2.1 小节")
            && decoded.entries().get(3).pageNumber == 4 && decoded.entries().get(3).level == 1,
            "codec roundtrip");
        check(PdfToc.looksLikeToc(encoded) && !PdfToc.looksLikeToc("[]"), "format detection");
        OutlineTransfer.Snapshot fromJson = PdfToc.decodeSnapshot(encoded);
        check(fromJson.noteId.startsWith("pdf-toc:") && fromJson.tree.size() == 4, "JSON snapshot");
        check(PdfToc.decode("{\"format\":\"snoteplus-toc\",\"version\":1,\"entries\":["
            + "{\"title\":\"A\",\"pageNumber\":3,\"level\":5},{\"title\":\"B\",\"pageNumber\":4,\"level\":9}]}"
            ).entries().get(1).level == 1, "decoded level normalization");

        invalid(() -> PdfToc.normalize(Arrays.<PdfToc.Entry>asList()), "empty TOC");
        invalid(() -> e(" ", 1, 0), "blank title");
        invalid(() -> e("title", 0, 0), "zero page");
        invalid(() -> e("title", OutlineTransfer.MAX_PAGES + 1, 0), "page overflow");
        invalid(() -> e("title", 1, -1), "negative level");
        invalid(() -> PdfToc.decode("{\"format\":\"other\",\"version\":1,\"entries\":[]}"), "wrong format");
        invalid(() -> PdfToc.decode("{\"format\":\"snoteplus-toc\",\"version\":1,\"entries\":[]}"), "no entries");
        invalid(() -> PdfToc.decode("{\"format\":\"snoteplus-toc\",\"version\":1,"
            + "\"entries\":[{\"title\":\"A\",\"pageNumber\":1.5,\"level\":0}]}"), "fractional page");
        invalid(() -> PdfToc.decode("{\"format\":\"snoteplus-toc\",\"version\":1,"
            + "\"entries\":[{\"title\":\"A\",\"pageNumber\":1,\"level\":0},"
            + "{\"title\":\"A\",\"pageNumber\":1,\"level\":0}]}").toSnapshot("", 1), "empty source id");
        PdfToc tooMany = PdfToc.normalize(Arrays.asList(e("A", 1, 0)));
        invalid(() -> PdfToc.decode("{\"format\":\"snoteplus-toc\",\"version\":1,\"entries\":["
            + String.join(",", java.util.Collections.nCopies(PdfToc.MAX_ENTRIES + 1,
                "{\"title\":\"A\",\"pageNumber\":1,\"level\":0}")) + "]}"), "entry limit");
        check(tooMany.size() == 1, "sanity");
        System.out.println("PdfToc: " + checks + " checks passed");
    }
}
