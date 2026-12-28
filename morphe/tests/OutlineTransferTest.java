package io.github.pyaston.snoteplus.extension;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class OutlineTransferTest {
    private static int checks;
    static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
        checks++;
    }
    static OutlineTransfer.Pages pages(String... ids) {
        return new OutlineTransfer.Pages() {
            final List<String> values = Arrays.asList(ids);
            public int count() { return values.size(); }
            public int index(String id) { return values.indexOf(id); }
            public String id(int index) { return values.get(index); }
        };
    }
    static OutlineTree.Entry e(String title, String id, int level, boolean collapsed) {
        return new OutlineTree.Entry(title, id, level, collapsed);
    }
    public static void main(String[] args) throws Exception {
        OutlineTree tree = new OutlineTree(Arrays.asList(
            e("第一章", "a", 0, true), e("2 * 子标题", "b", 1, false),
            e("失效条目", "gone", 0, false), e("尾页", "c", 0, false)));
        OutlineTransfer.Snapshot source = OutlineTransfer.capture("note-A", tree, pages("a","b","c"));
        check(source.pageNumbers.equals(Arrays.asList(1,2,-1,3)), "capture live and missing anchors");
        check(source.pageCount == 3, "capture source page count");
        OutlineTransfer.Mapped same = OutlineTransfer.map(source, "note-A", pages("c","a","b"));
        check(same.sameNote && same.missing == 1, "same note missing count");
        check(same.tree.get(0).pageId.equals("a") && same.tree.get(3).pageId.equals("c"), "same note uses IDs after reorder");
        check(same.tree.get(0).collapsed && same.tree.get(1).level == 1, "preserve collapse and hierarchy");
        OutlineTransfer.Mapped deleted = OutlineTransfer.map(source, "note-A", pages("x","b","c"));
        check(deleted.missing == 2 && deleted.tree.get(0).pageId.equals("a"), "no same-note positional fallback");
        OutlineTransfer.Mapped other = OutlineTransfer.map(source, "note-B", pages("x","y","z"));
        check(!other.sameNote && other.missing == 1, "cross-note count");
        check(other.tree.get(0).pageId.equals("x") && other.tree.get(1).pageId.equals("y") && other.tree.get(3).pageId.equals("z"), "cross note positional mapping");
        check(other.tree.get(2).pageId.startsWith("snoteplus-unresolved:"), "missing anchor uses isolated namespace");
        check(OutlineTransfer.map(source, "note-B", pages("gone")).missing == 3, "shorter document leaves missing");
        check(OutlineTransfer.map(source, "note-B", pages()).missing == 4, "empty destination");
        OutlineTree appended = OutlineTransfer.append(tree, other.tree);
        check(appended.size() == 8 && appended.get(4).level == 0 && appended.get(5).level == 1, "append independent root trees");
        check(appended.get(4).collapsed, "append preserves collapse");
        check(tree.size() == 4, "append does not mutate input");
        String md = OutlineTransfer.markdown(source);
        check(md.contains("  - 2 \\* 子标题"), "markdown nesting and escaping");
        check(md.contains("页面失效") && md.contains("第 3 页"), "markdown page labels");
        try { new OutlineTransfer.Snapshot("note-A", 2, tree, Arrays.asList(1,2,-1,3)); throw new AssertionError("bad page accepted"); }
        catch (IllegalArgumentException expected) { checks++; }
        try { new OutlineTransfer.Snapshot("note-A", 3, tree, Arrays.asList(1)); throw new AssertionError("bad count accepted"); }
        catch (IllegalArgumentException expected) { checks++; }
        try { new OutlineTransfer.Snapshot("", 3, tree, source.pageNumbers); throw new AssertionError("empty note id accepted"); }
        catch (IllegalArgumentException expected) { checks++; }
        try { new OutlineTransfer.Snapshot("note-A", 3, new OutlineTree(Arrays.asList(e("x".repeat(121),"a",0,false))), Arrays.asList(1)); throw new AssertionError("long title accepted"); }
        catch (IllegalArgumentException expected) { checks++; }
        ArrayList<OutlineTree.Entry> full = new ArrayList<>();
        for (int i = 0; i < OutlineTree.MAX_ENTRIES; i++) full.add(e("title","a",0,false));
        try { OutlineTransfer.append(new OutlineTree(full), tree); throw new AssertionError("overflow accepted"); }
        catch (IllegalArgumentException expected) { checks++; }
        OutlineTree.Region region = new OutlineTree.Region(.2f, .1f, .7f, .35f);
        OutlineTree handwriting = new OutlineTree(Arrays.asList(
            new OutlineTree.Entry("手写标题", "a", 0, false, region),
            new OutlineTree.Entry("子标题", "b", 1, false)));
        OutlineTransfer.Snapshot handwritingSnapshot = OutlineTransfer.capture("note-H", handwriting, pages("a", "b"));
        OutlineTransfer.Mapped handwritingMapped = OutlineTransfer.map(handwritingSnapshot, "note-H", pages("b", "a"));
        check(handwritingMapped.tree.get(0).region == region, "same-note import preserves handwriting region");
        OutlineTransfer.Mapped handwritingCross = OutlineTransfer.map(handwritingSnapshot, "note-X", pages("x", "y"));
        check(handwritingCross.tree.get(0).region == region, "cross-note import preserves handwriting region");
        check(handwritingSnapshot.pageNumbers.equals(Arrays.asList(1, 2)), "handwriting snapshot pages");
        check(OutlineTransfer.markdown(handwritingSnapshot).contains("第 1 页，手写区"),
            "markdown identifies handwriting headings");
        check(OutlineTransfer.append(new OutlineTree(Arrays.asList(
            new OutlineTree.Entry("A", "a", 0, false))), handwriting).get(1).region == region,
            "append preserves handwriting region");
        System.out.println("OutlineTransfer: " + checks + " checks passed");
    }
}
