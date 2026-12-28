package io.github.pyaston.snoteplus.extension;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Android UI for the navigation models. It contains no host reflection: all
 * editor access goes through {@link Host}, which is implemented by NoteOutline.
 * Every write is limited to extension-owned preferences.
 */
final class NoteNavigator {
    private static final String TAG = "SNotePlus-Nav";
    private NoteNavigator() {}

    static final class KnownNote {
        final String id;
        final String label;
        final OutlineTree tree;
        KnownNote(String id, String label, OutlineTree tree) {
            this.id = id;
            this.label = label;
            this.tree = tree;
        }
    }

    interface Host {
        Activity activity();
        View anchorView();
        String noteId();
        String currentPageId();
        OutlineTree outlineTree();
        List<KnownNote> knownNotes();
        int pageNumber(String pageId);
        int pageCount();
        String pageId(int index);
        NavigationLinkIndex links();
        void saveLinks(NavigationLinkIndex index) throws Exception;
        LinkDirectory allLinks();
        NavigationHistory history();
        void saveHistory(NavigationHistory history) throws Exception;
        boolean navigate(String noteId, String pageId, boolean hasPoint, float x, float y,
                String label, boolean recordHistory);
        void replaceOutline(OutlineTree next) throws Exception;
        boolean linkTapMode();
        void setLinkTapMode(boolean active);
    }

    private static final class SourceOption {
        final String label, pageId;
        final OutlineTree.Region region;
        SourceOption(String label, String pageId, OutlineTree.Region region) {
            this.label = label;
            this.pageId = pageId;
            this.region = region;
        }
    }

    private static final class TargetOption {
        final String noteId, pageId, label;
        final boolean hasPoint;
        final float x, y;
        TargetOption(String noteId, String pageId, String label, boolean hasPoint, float x, float y) {
            this.noteId = noteId;
            this.pageId = pageId;
            this.label = label;
            this.hasPoint = hasPoint;
            this.x = x;
            this.y = y;
        }
    }

    private static final class LinkRow {
        final String primary, secondary;
        final NavigationLink link;
        final boolean outgoing;
        LinkRow(String primary, String secondary, NavigationLink link, boolean outgoing) {
            this.primary = primary;
            this.secondary = secondary;
            this.link = link;
            this.outgoing = outgoing;
        }
    }

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static void toast(Host host, String message) {
        Toast.makeText(host.activity(), message, Toast.LENGTH_SHORT).show();
    }

    /** Directory and search over the current note's live outline anchors. */
    static void showDirectory(final Host host) {
        try {
            final Activity activity = host.activity();
            final OutlineTree tree = host.outlineTree();
            if (tree == null) return;
            final ArrayList<Integer> shown = new ArrayList<>();
            LinearLayout root = new LinearLayout(activity);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(dp(activity, 20), dp(activity, 8), dp(activity, 20), 0);
            final EditText search = new EditText(activity);
            search.setHint("搜索大纲标题");
            search.setSingleLine(true);
            search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            root.addView(search, new LinearLayout.LayoutParams(-1, -2));
            final ListView list = new ListView(activity);
            final TextView empty = new TextView(activity);
            empty.setText("没有匹配的大纲标题");
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(activity, 32), 0, dp(activity, 32));
            final FrameLayout frame = new FrameLayout(activity);
            frame.addView(list, new FrameLayout.LayoutParams(-1, -1));
            frame.addView(empty, new FrameLayout.LayoutParams(-1, -1));
            list.setEmptyView(empty);
            root.addView(frame, new LinearLayout.LayoutParams(-1, dp(activity, 360)));
            final BaseAdapter[] adapter = new BaseAdapter[1];
            final AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("目录与搜索")
                .setView(root)
                .setNegativeButton("关闭", null)
                .create();
            adapter[0] = new BaseAdapter() {
                @Override public int getCount() { return shown.size(); }
                @Override public Object getItem(int position) { return tree.get(shown.get(position)); }
                @Override public long getItemId(int position) { return shown.get(position); }
                @Override public View getView(int position, View recycled, ViewGroup parent) {
                    int index = shown.get(position);
                    OutlineTree.Entry entry = tree.get(index);
                    TextView row = recycled instanceof TextView ? (TextView) recycled : new TextView(activity);
                    row.setTextColor(isDark(activity) ? 0xffededed : 0xff252525);
                    row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(dp(activity, 6 + entry.level * 14), dp(activity, 12),
                        dp(activity, 6), dp(activity, 12));
                    row.setSingleLine(true);
                    row.setEllipsize(TextUtils.TruncateAt.END);
                    int page = host.pageNumber(entry.pageId);
                    String suffix = page > 0 ? "  ·  第 " + page + " 页" : "  ·  页面失效";
                    row.setText(entry.title + suffix + (entry.region == null ? "" : "  ·  手写"));
                    row.setContentDescription(entry.title + (page > 0 ? "，第 " + page + " 页" : "，页面已删除"));
                    return row;
                }
            };
            list.setAdapter(adapter[0]);
            list.setOnItemClickListener((parent, view, position, id) -> {
                int index = shown.get(position);
                OutlineTree.Entry entry = tree.get(index);
                dialog.dismiss();
                float x = entry.region == null ? 0f : entry.region.centerX();
                float y = entry.region == null ? 0f : entry.region.centerY();
                host.navigate(host.noteId(), entry.pageId, entry.region != null, x, y, entry.title, true);
            });
            search.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                public void onTextChanged(CharSequence s, int start, int before, int count) {}
                public void afterTextChanged(Editable s) {
                    shown.clear();
                    String query = s.toString().trim();
                    if (query.isEmpty()) {
                        for (int i = 0; i < tree.size(); i++) shown.add(i);
                    } else {
                        shown.addAll(tree.search(query));
                    }
                    adapter[0].notifyDataSetChanged();
                }
            });
            for (int i = 0; i < tree.size(); i++) shown.add(i);
            dialog.show();
        } catch (Exception e) {
            Log.w(TAG, "Directory unavailable", e);
            toast(host, "暂时无法打开目录");
        }
    }

    /** Batch operations requested for large outlines. */
    static void showBulk(final Host host) {
        final String[] labels = new String[] {"全部展开", "全部折叠", "移除失效大纲"};
        new AlertDialog.Builder(host.activity())
            .setTitle("批量编辑")
            .setItems(labels, (dialog, which) -> {
                try {
                    OutlineTree tree = host.outlineTree();
                    if (tree == null) return;
                    OutlineTree next;
                    String message;
                    if (which == 0) {
                        next = tree.expandAll();
                        message = "已展开全部标题";
                    } else if (which == 1) {
                        next = tree.collapseAll();
                        message = "已折叠全部有子项的标题";
                    } else {
                        int count = host.pageCount();
                        if (count < 0) {
                            toast(host, "页面列表暂不可用，请稍后重试");
                            return;
                        }
                        java.util.LinkedHashSet<String> ids = new java.util.LinkedHashSet<>();
                        for (int i = 0; i < count; i++) ids.add(host.pageId(i));
                        next = tree.retainPages(ids);
                        int removed = tree.size() - next.size();
                        if (removed == 0) {
                            toast(host, "没有失效的大纲标题");
                            return;
                        }
                        message = "已移除 " + removed + " 条失效标题（笔记页面不变）";
                    }
                    if (next == tree) {
                        toast(host, which == 0 ? "所有标题已经展开" : "所有标题已经折叠");
                        return;
                    }
                    host.replaceOutline(next);
                    toast(host, message);
                } catch (Exception e) {
                    Log.w(TAG, "Bulk outline edit failed", e);
                    toast(host, "批量编辑失败");
                }
            })
            .setNegativeButton("取消", null)
            .show();
    }

    /** Outgoing links and backlinks for the current note. */
    static void showLinks(final Host host) {
        try {
            final Activity activity = host.activity();
            final List<KnownNote> notes = host.knownNotes();
            final Map<String, KnownNote> byId = new LinkedHashMap<>();
            for (KnownNote note : notes) byId.put(note.id, note);
            final ArrayList<LinkRow> rows = new ArrayList<>();
            for (NavigationLink link : host.links().all()) {
                rows.add(new LinkRow("→ " + targetLabel(byId, link),
                    "出站 · " + link.sourceLabel() + (link.crossNote() ? " · 跨笔记" : " · 本笔记"), link, true));
            }
            for (NavigationLink link : host.allLinks().incoming(host.noteId())) {
                rows.add(new LinkRow("← " + noteLabel(byId, link.sourceNoteId) + " · " + link.sourceLabel(),
                    "反向链接 · 指向 " + targetLabel(byId, link), link, false));
            }
            LinearLayout root = new LinearLayout(activity);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(dp(activity, 20), dp(activity, 8), dp(activity, 20), 0);
            TextView summary = new TextView(activity);
            summary.setText("出站 " + host.links().size() + " 条  ·  反向链接 "
                + host.allLinks().incoming(host.noteId()).size() + " 条");
            summary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            root.addView(summary, new LinearLayout.LayoutParams(-1, -2));
            ListView list = new ListView(activity);
            list.setAdapter(new BaseAdapter() {
                @Override public int getCount() { return rows.size(); }
                @Override public Object getItem(int position) { return rows.get(position); }
                @Override public long getItemId(int position) { return position; }
                @Override public View getView(int position, View recycled, ViewGroup parent) {
                    LinkRow row = rows.get(position);
                    LinearLayout layout = new LinearLayout(activity);
                    layout.setOrientation(LinearLayout.VERTICAL);
                    layout.setPadding(dp(activity, 4), dp(activity, 10), dp(activity, 4), dp(activity, 10));
                    TextView primary = new TextView(activity);
                    primary.setText(row.primary);
                    primary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                    primary.setTextColor(isDark(activity) ? 0xfff0f0f0 : 0xff242424);
                    primary.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                    primary.setSingleLine(true);
                    primary.setEllipsize(TextUtils.TruncateAt.END);
                    layout.addView(primary, new LinearLayout.LayoutParams(-1, -2));
                    TextView secondary = new TextView(activity);
                    secondary.setText(row.secondary);
                    secondary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                    secondary.setTextColor(isDark(activity) ? 0xffb9b9b9 : 0xff666666);
                    secondary.setMaxLines(2);
                    secondary.setEllipsize(TextUtils.TruncateAt.END);
                    layout.addView(secondary, new LinearLayout.LayoutParams(-1, -2));
                    return layout;
                }
            });
            FrameLayout frame = new FrameLayout(activity);
            frame.addView(list, new FrameLayout.LayoutParams(-1, -1));
            TextView empty = new TextView(activity);
            empty.setText("暂无链接。点击“新建链接”从页面或标题创建。");
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(activity, 12), dp(activity, 32), dp(activity, 12), dp(activity, 32));
            frame.addView(empty, new FrameLayout.LayoutParams(-1, -1));
            list.setEmptyView(empty);
            root.addView(frame, new LinearLayout.LayoutParams(-1, dp(activity, 330)));
            AlertDialog.Builder builder = new AlertDialog.Builder(activity)
                .setTitle("链接与反向链接")
                .setView(root)
                .setNegativeButton("关闭", null)
                .setPositiveButton("新建链接", (dialog, which) -> startNewLink(host));
            if (!host.links().all().isEmpty()) {
                builder.setNeutralButton("删除出站链接", (dialog, which) ->
                    deleteOutgoing(host, host.links().all()));
            }
            final AlertDialog dialog = builder.create();
            list.setOnItemClickListener((parent, view, position, id) -> {
                LinkRow row = rows.get(position);
                dialog.dismiss();
                if (row.outgoing) {
                    host.navigate(row.link.targetNoteId, row.link.targetPageId, true,
                        row.link.targetX, row.link.targetY, row.link.sourceLabel(), true);
                } else {
                    OutlineTree.Region region = regionFor(row.link);
                    host.navigate(row.link.sourceNoteId, row.link.sourcePageId, true,
                        region.centerX(), region.centerY(), row.link.sourceLabel(), true);
                }
            });
            list.setOnItemLongClickListener((parent, view, position, id) -> {
                LinkRow row = rows.get(position);
                if (!row.outgoing) return true;
                dialog.dismiss();
                confirmDelete(host, row.link);
                return true;
            });
            dialog.show();
        } catch (Exception e) {
            Log.w(TAG, "Links unavailable", e);
            toast(host, "暂时无法打开链接");
        }
    }

    private static OutlineTree.Region regionFor(NavigationLink link) {
        return new OutlineTree.Region(link.sourceLeft, link.sourceTop, link.sourceRight, link.sourceBottom);
    }

    private static String noteLabel(Map<String, KnownNote> notes, String id) {
        KnownNote note = notes.get(id);
        if (note != null) return note.label;
        return "笔记 " + (id.length() > 8 ? id.substring(0, 8) : id);
    }

    private static String targetLabel(Map<String, KnownNote> notes, NavigationLink link) {
        String title = findTitle(notes.get(link.targetNoteId), link.targetPageId);
        return noteLabel(notes, link.targetNoteId) + (title.isEmpty() ? "" : " · " + title);
    }

    private static String findTitle(KnownNote note, String pageId) {
        if (note == null || note.tree == null) return "";
        for (int i = 0; i < note.tree.size(); i++)
            if (note.tree.get(i).pageId.equals(pageId)) return note.tree.get(i).title;
        return "";
    }

    private static void deleteOutgoing(final Host host, List<NavigationLink> outgoing) {
        final List<NavigationLink> copy = new ArrayList<>(outgoing);
        String[] labels = new String[copy.size()];
        for (int i = 0; i < copy.size(); i++) labels[i] = copy.get(i).sourceLabel();
        new AlertDialog.Builder(host.activity())
            .setTitle("删除出站链接")
            .setItems(labels, (dialog, which) -> confirmDelete(host, copy.get(which)))
            .setNegativeButton("取消", null).show();
    }

    private static void confirmDelete(final Host host, final NavigationLink link) {
        new AlertDialog.Builder(host.activity())
            .setTitle("删除链接？")
            .setMessage("仅删除 SNotePlus 链接记录：" + link.sourceLabel() + "。不会修改手写、页面或笔记。")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除", (dialog, which) -> {
                try {
                    host.saveLinks(host.links().remove(link.id));
                    toast(host, "链接已删除");
                } catch (Exception e) {
                    Log.w(TAG, "Delete link failed", e);
                    toast(host, "删除链接失败");
                }
            }).show();
    }

    static void startNewLink(final Host host) {
        final OutlineTree tree = host.outlineTree();
        final ArrayList<SourceOption> sources = new ArrayList<>();
        String pageId = host.currentPageId();
        if (pageId != null && !pageId.isEmpty()) {
            sources.add(new SourceOption("当前页（整页）", pageId, null));
        }
        if (tree != null) {
            for (int i = 0; i < tree.size(); i++) {
                OutlineTree.Entry entry = tree.get(i);
                if (host.pageNumber(entry.pageId) <= 0) continue;
                sources.add(new SourceOption("第 " + host.pageNumber(entry.pageId) + " 页 · " + entry.title,
                    entry.pageId, entry.region));
            }
        }
        if (sources.isEmpty()) {
            toast(host, "没有可用的链接起点");
            return;
        }
        String[] labels = new String[sources.size()];
        for (int i = 0; i < sources.size(); i++) labels[i] = sources.get(i).label;
        new AlertDialog.Builder(host.activity())
            .setTitle("选择链接起点")
            .setItems(labels, (dialog, which) -> chooseTarget(host, sources.get(which)))
            .setNegativeButton("取消", null).show();
    }

    private static void chooseTarget(final Host host, final SourceOption source) {
        final ArrayList<TargetOption> targets = new ArrayList<>();
        LinkedHashMap<String, Boolean> seen = new LinkedHashMap<>();
        for (KnownNote note : host.knownNotes()) {
            if (note.tree != null) {
                for (int i = 0; i < note.tree.size(); i++) {
                    OutlineTree.Entry entry = note.tree.get(i);
                    String key = note.id + "\u0000" + entry.pageId + "\u0000" + entry.title;
                    if (seen.containsKey(key)) continue;
                    seen.put(key, true);
                    String prefix = note.id.equals(host.noteId()) ? "当前笔记" : note.label;
                    boolean point = entry.region != null;
                    targets.add(new TargetOption(note.id, entry.pageId, prefix + " · " + entry.title, point,
                        point ? entry.region.centerX() : .5f, point ? entry.region.centerY() : .5f));
                    if (targets.size() >= 300) break;
                }
            }
            if (targets.size() >= 300) break;
        }
        if (targets.size() < 300) {
            for (int i = 0; i < host.pageCount() && targets.size() < 300; i++) {
                String pageId = host.pageId(i);
                targets.add(new TargetOption(host.noteId(), pageId, "当前笔记 · 第 " + (i + 1) + " 页",
                    true, .5f, .5f));
            }
        }
        if (targets.isEmpty()) {
            toast(host, "没有可用目标；请先在目标笔记创建大纲");
            return;
        }
        String[] labels = new String[targets.size()];
        for (int i = 0; i < targets.size(); i++) labels[i] = targets.get(i).label;
        new AlertDialog.Builder(host.activity())
            .setTitle("选择链接目标")
            .setItems(labels, (dialog, which) -> {
                TargetOption target = targets.get(which);
                try {
                    OutlineTree.Region region = source.region;
                    float l = region == null ? 0f : region.left;
                    float t = region == null ? 0f : region.top;
                    float r = region == null ? 1f : region.right;
                    float b = region == null ? 1f : region.bottom;
                    NavigationLink link = NavigationLink.create(source.label, host.noteId(), source.pageId,
                        l, t, r, b, target.noteId, target.pageId, target.x, target.y,
                        System.currentTimeMillis());
                    host.saveLinks(host.links().upsert(link));
                    toast(host, link.crossNote() ? "跨笔记链接已创建" : "链接已创建");
                } catch (Exception e) {
                    Log.w(TAG, "Create link failed", e);
                    toast(host, "创建链接失败");
                }
            })
            .setNegativeButton("取消", null).show();
    }

    static void showHistory(final Host host) {
        final List<NavigationHistory.Entry> entries = host.history().entries();
        if (entries.isEmpty()) {
            toast(host, "还没有跳转历史");
            return;
        }
        final ArrayList<NavigationHistory.Entry> shown = new ArrayList<>();
        for (int i = entries.size() - 1; i >= 0; i--) shown.add(entries.get(i));
        String[] labels = new String[shown.size()];
        for (int i = 0; i < shown.size(); i++) {
            NavigationHistory.Entry entry = shown.get(i);
            String where;
            if (entry.noteId.equals(host.noteId())) {
                int page = host.pageNumber(entry.pageId);
                where = page > 0 ? "第 " + page + " 页" : "页面失效";
            } else {
                where = "其他笔记";
            }
            labels[i] = (entry.label.isEmpty() ? "未命名位置" : entry.label) + "\n" + where;
        }
        new AlertDialog.Builder(host.activity())
            .setTitle("跳转历史（最近在前）")
            .setItems(labels, (dialog, which) -> {
                NavigationHistory.Entry entry = shown.get(which);
                host.navigate(entry.noteId, entry.pageId, entry.hasPoint, entry.x, entry.y,
                    entry.label, true);
            })
            .setNegativeButton("关闭", null).show();
    }

    static void goBack(final Host host) {
        NavigationHistory history = host.history();
        NavigationHistory.Move move = history.back();
        if (move == null) {
            toast(host, "没有可返回的阅读位置");
            return;
        }
        NavigationHistory.Entry entry = move.destination;
        if (!host.navigate(entry.noteId, entry.pageId, entry.hasPoint, entry.x, entry.y, entry.label, false))
            return;
        try {
            host.saveHistory(move.history);
        } catch (Exception e) {
            Log.w(TAG, "History save failed", e);
        }
    }

    /** Entry point used by the lasso menu after it has normalized selected strokes. */
    static void createLinkFromRegion(final Host host, String pageId, float left, float top,
            float right, float bottom, String label) {
        try {
            if (pageId == null || pageId.isEmpty()) throw new IllegalArgumentException("Missing source page");
            String name = label == null ? "" : label.trim();
            if (name.isEmpty()) name = "手写选区";
            if (name.length() > NavigationLink.MAX_LABEL_LENGTH)
                name = name.substring(0, NavigationLink.MAX_LABEL_LENGTH);
            SourceOption source = new SourceOption(name, pageId, new OutlineTree.Region(left, top, right, bottom));
            chooseTarget(host, source);
        } catch (Exception e) {
            Log.w(TAG, "Lasso link unavailable", e);
            toast(host, "无法从手写选区创建链接");
        }
    }

    static void showGraph(final Host host) {
        try {
            final Activity activity = host.activity();
            Map<String, String> labels = new LinkedHashMap<>();
            final Map<String, KnownNote> byId = new LinkedHashMap<>();
            for (KnownNote note : host.knownNotes()) {
                labels.put(note.id, note.label);
                byId.put(note.id, note);
            }
            if (!labels.containsKey(host.noteId())) labels.put(host.noteId(), "当前笔记");
            final KnowledgeGraph full = KnowledgeGraph.from(labels, host.allLinks().all());
            KnowledgeGraph visible = full.focus(host.noteId(), 24);
            boolean dark = isDark(activity);
            final KnowledgeGraphView view = new KnowledgeGraphView(activity, visible, host.noteId(),
                dark ? 0xffe8eaed : 0xff252525, dark ? 0xff7d8da6 : 0xff8c9bb0,
                dark ? 0xff8ab4f8 : 0xff4a7fb5, dark ? 0xffffc857 : 0xffe08a00);
            final AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("知识图谱 · " + visible.nodeCount() + " 个笔记 / " + visible.edgeCount() + " 条关联")
                .setView(view)
                .setPositiveButton("复制 Mermaid", (d, which) -> {
                    ClipboardManager clipboard = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(ClipData.newPlainText("SNotePlus 知识图谱", full.toMermaid()));
                        toast(host, "Mermaid 图谱已复制");
                    }
                })
                .setNegativeButton("关闭", null)
                .create();
            view.setOnNodeClickListener(noteId -> {
                dialog.dismiss();
                KnownNote note = byId.get(noteId);
                String pageId = null;
                if (note != null && note.tree != null && note.tree.size() > 0) pageId = note.tree.get(0).pageId;
                if (noteId.equals(host.noteId()) && (pageId == null || pageId.isEmpty())) pageId = host.currentPageId();
                host.navigate(noteId, pageId == null ? "" : pageId, false, 0f, 0f,
                    note == null ? "知识图谱" : note.label, true);
            });
            dialog.show();
        } catch (Exception e) {
            Log.w(TAG, "Graph unavailable", e);
            toast(host, "暂时无法生成知识图谱");
        }
    }

    static String labelForNote(OutlineTree tree, String noteId) {
        String prefix = noteId != null && noteId.length() > 8 ? noteId.substring(0, 8) : String.valueOf(noteId);
        if (tree == null || tree.size() == 0) return "笔记 " + prefix;
        for (int i = 0; i < tree.size(); i++)
            if (tree.get(i).level == 0) return tree.get(i).title;
        return tree.get(0).title;
    }

    private static boolean isDark(Activity activity) {
        return (activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
            == Configuration.UI_MODE_NIGHT_YES;
    }
}
