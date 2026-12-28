package io.github.pyaston.snoteplus.extension;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class OutlineTreeTest {
    private static int checks;
    private static OutlineTree.Entry e(String title, int level) {
        return new OutlineTree.Entry(title, "page-" + title, level, false);
    }
    private static OutlineTree t(OutlineTree.Entry... input) {
        return new OutlineTree(Arrays.asList(input));
    }
    private static void check(boolean value, String description) {
        if (!value) throw new AssertionError(description);
        checks++;
    }
    private static void shape(OutlineTree tree, String expected) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < tree.size(); i++) {
            OutlineTree.Entry entry = tree.get(i);
            if (i > 0) result.append(" ");
            result.append(entry.title).append(":").append(entry.level);
        }
        check(expected.equals(result.toString()), "Expected " + expected + " but got " + result);
    }
    public static void main(String[] args) {
        OutlineTree flat = t(e("A", 0), e("B", 0), e("C", 0));
        shape(flat, "A:0 B:0 C:0");
        OutlineTree tree = flat.indent(1).add(1, "X", "page-X");
        shape(tree, "A:0 B:1 X:2 C:0");
        shape(flat, "A:0 B:0 C:0");
        check(tree.parent(2) == 1 && tree.parent(1) == 0 && tree.parent(3) == -1, "parents");
        check(tree.end(0) == 3 && tree.hasChildren(0) && !tree.hasChildren(3), "subtree boundaries");
        check(tree.toggle(0).visible().equals(Arrays.asList(0, 3)), "collapse hides descendants");
        check(tree.toggle(0).toggle(0).visible().equals(Arrays.asList(0, 1, 2, 3)), "expand restores descendants");
        shape(tree.moveDown(0), "C:0 A:0 B:1 X:2");
        shape(tree.moveUp(3), "C:0 A:0 B:1 X:2");
        shape(tree.outdent(1), "A:0 B:0 X:1 C:0");
        OutlineTree complex = t(e("A",0),e("B",1),e("C",2),e("D",1),e("E",0));
        shape(complex.outdent(1), "A:0 D:1 B:0 C:1 E:0");
        shape(complex.moveDown(1), "A:0 D:1 B:1 C:2 E:0");
        shape(complex.indent(3), "A:0 B:1 C:2 D:2 E:0");
        shape(complex.delete(1), "A:0 C:1 D:1 E:0");
        shape(complex.delete(0), "B:0 C:1 D:0 E:0");
        shape(complex.rename(2,"Z"), "A:0 B:1 Z:2 D:1 E:0");
        check(complex.rename(2,"Z").get(2).pageId.equals("page-C"), "rename preserves anchor");
        check(complex.moveDown(1).get(3).pageId.equals("page-C"), "move preserves anchor");
        check(!complex.canIndent(0) && !complex.canIndent(1), "cannot indent without sibling");
        check(complex.toggle(0).add(0,"F","page-F").visible().contains(4), "adding child expands parent");
        check(flat.add(-1,"Same","page-A").get(3).pageId.equals(flat.get(0).pageId), "duplicate anchors allowed");
        try { t(e("A",0),e("B",2)); throw new AssertionError("invalid depth accepted"); }
        catch (IllegalArgumentException expected) { checks++; }
        try { t(e("A",1)); throw new AssertionError("invalid root accepted"); }
        catch (IllegalArgumentException expected) { checks++; }
        ArrayList<OutlineTree.Entry> deep = new ArrayList<>();
        for (int i = 0; i <= OutlineTree.MAX_LEVEL; i++) deep.add(e("L"+i,i));
        OutlineTree max = new OutlineTree(deep);
        try { max.add(max.size()-1,"TooDeep","page-X"); throw new AssertionError("depth limit"); }
        catch (IllegalArgumentException expected) { checks++; }
        deep.add(e("Root",0));
        OutlineTree depthMove = new OutlineTree(deep);
        check(!depthMove.canIndent(0), "root has no previous sibling");
        ArrayList<OutlineTree.Entry> full = new ArrayList<>();
        for (int i = 0; i < OutlineTree.MAX_ENTRIES; i++) full.add(e("N"+i,0));
        try { new OutlineTree(full).add(-1,"Extra","page-X"); throw new AssertionError("size limit"); }
        catch (IllegalArgumentException expected) { checks++; }
        OutlineTree drag = t(e("A",0),e("a",1),e("B",0),e("b",1),e("C",0),e("D",0),e("d",1));
        shape(drag.moveSiblingTo(0, 5), "B:0 b:1 C:0 D:0 d:1 A:0 a:1");
        shape(drag.moveSiblingTo(5, 0), "D:0 d:1 A:0 a:1 B:0 b:1 C:0");
        shape(drag.moveSiblingTo(2, 4), "A:0 a:1 C:0 B:0 b:1 D:0 d:1");
        check(drag.moveSiblingTo(2,2) == drag, "same node leaves tree unchanged");
        try { drag.moveSiblingTo(1,3); throw new AssertionError("different parent accepted"); }
        catch (IllegalArgumentException expected) { checks++; }
        shape(complex.moveSiblingTo(1,3), "A:0 D:1 B:1 C:2 E:0");
        check(drag.toggle(0).moveSiblingTo(0,5).get(5).collapsed, "drag retains collapse state");
        check(drag.moveSiblingTo(0,5).get(6).pageId.equals("page-a"), "drag retains page anchor");
        System.out.println("OutlineTree: " + checks + " checks passed");
    }
}
