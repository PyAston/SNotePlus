package io.github.pyaston.snoteplus.extension;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.util.Log;
import android.view.View;
import android.view.MenuItem;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.view.Gravity;
import android.view.ViewGroup;
import android.util.TypedValue;
import android.text.TextUtils;
import android.widget.AdapterView;
import java.util.List;
import java.util.Map;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.lang.reflect.Field;
import java.util.ArrayList;

public final class NoteOutline {
    private static final String TAG = "SNotePlus-O01"; // Stable tag for old and new diagnostics.
    private static final String PREFS = "snoteplus_outline_v1";
    private static final int THUMBNAIL_MENU_ID = -19001;
    private static final String THUMBNAIL_LABEL = "SNotePlus · 笔记大纲";
    private NoteOutline() {}

    @SuppressWarnings("unchecked")
    public static List<?> appendThumbnailMenu(Object popup, List<?> original) {
        try {
            if (original == null || original.isEmpty()) return original;
            Map<Integer, String> map = (Map<Integer, String>) field(popup, "mMenuMap");
            if (map == null) return original;
            ArrayList<Object> result = new ArrayList<>(original);
            if (!result.contains(THUMBNAIL_MENU_ID)) result.add(THUMBNAIL_MENU_ID);
            map.put(THUMBNAIL_MENU_ID, THUMBNAIL_LABEL);
            Log.i(TAG, "Thumbnail outline menu added");
            return result;
        } catch (Exception e) {
            Log.w(TAG, "Thumbnail menu unavailable", e);
            return original;
        }
    }

    public static boolean onThumbnailMenuClick(Object listener, AdapterView<?> parent, View view, int position) {
        if (parent == null || position < 0 || !THUMBNAIL_LABEL.equals(parent.getItemAtPosition(position))) return false;
        try {
            Object popup = field(listener, "this$0");
            Object pageList = field(popup, "mLastPageListView");
            String selected = (String) field(listener, "val$pageId");
            Object presenter = field(pageList, "mPresenter");
            View source = (View) call(pageList, "getView");
            Session session = new Session(presenter, source, selected);
            call(popup, "dismiss");
            if (source != null) source.post(() -> {
                try { session.show(); } catch (Exception e) { session.error(e); }
            });
            else session.show();
        } catch (Exception e) {
            Log.w(TAG, "Thumbnail outline click failed", e);
            Toast.makeText(parent.getContext(), "无法打开大纲，请先保存笔记", Toast.LENGTH_SHORT).show();
        }
        return true;
    }


    public static void addMenuItem(Object layout) {
        try {
            PopupMenu popup = (PopupMenu) field(layout, "mMorePopupMenu");
            if (popup == null) return;
            MenuItem item = popup.getMenu().add("SNotePlus · 笔记大纲");
            item.setOnMenuItemClickListener(ignored -> {
                try {
                    Session session = new Session(layout);
                    session.show();
                } catch (Exception e) {
                    Log.w(TAG, "Unable to open outline", e);
                    View view = null;
                    try { view = (View) call(layout, "getView"); } catch (Exception ignoredError) {}
                    if (view != null) Toast.makeText(view.getContext(), "无法打开大纲，请先保存笔记", Toast.LENGTH_SHORT).show();
                }
                return true;
            });
            Log.i(TAG, "Outline menu added");
        } catch (Exception e) {
            Log.w(TAG, "Outline menu unavailable", e);
        }
    }

    private static Object field(Object object, String name) throws Exception {
        if (object == null) throw new IllegalArgumentException("Missing host object");
        for (Class<?> type = object.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field f = type.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(object);
            } catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(name);
    }

    private static Object call(Object object, String method) throws Exception {
        return object.getClass().getMethod(method).invoke(object);
    }

    private static Object callInt(Object object, String method, int arg) throws Exception {
        return object.getClass().getMethod(method, int.class).invoke(object, arg);
    }

    private static final class Session {
        final Object presenter, composer;
        final Activity activity;
        final View sourceView;
        final SharedPreferences prefs;
        final String key;
        final String selectedPageId;
        String stored;
        OutlineTree tree;
        List<Integer> visible;
        BaseAdapter adapter;
        ListView list;
        AlertDialog outlineDialog;

        Session(Object layout) throws Exception {
            this(field(layout, "mPresenter"), (View) call(layout, "getView"), null);
        }

        Session(Object presenter, View sourceView, String selectedPageId) throws Exception {
            this.presenter = presenter;
            this.sourceView = sourceView;
            this.selectedPageId = selectedPageId;
            composer = field(presenter, "mCompViewPresenter");
            activity = (Activity) call(composer, "getActivity");
            key = noteId();
            if (activity == null || activity.isFinishing() || key == null || key.trim().isEmpty())
                throw new IllegalStateException("No saved note UUID");
            prefs = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
        }

        String noteId() throws Exception {
            return (String) call(call(call(composer, "getComposerModel"), "getDocState"), "getUuid");
        }

        Object manager() throws Exception { return call(composer, "getPageManager"); }

        int pageCount(Object manager) throws Exception {
            return (Integer) call(manager, "getPageCountExcludedDummy");
        }

        String pageId(Object manager, int i) throws Exception {
            if (i < 0 || i >= pageCount(manager)) throw new IllegalArgumentException("No real page");
            return (String) call(callInt(manager, "getPageInfo", i), "getPageId");
        }

        int index(String id) throws Exception {
            Object m = manager();
            int i = (Integer) m.getClass().getMethod("indexOf", String.class).invoke(m, id);
            return i >= 0 && i < pageCount(m) && id.equals(pageId(m, i)) ? i : -1;
        }

        void checkNote() throws Exception {
            if (activity.isFinishing() || activity.isDestroyed() || !key.equals(noteId()))
                throw new IllegalStateException("Note changed");
        }

        void toast(String message) { Toast.makeText(activity, message, Toast.LENGTH_SHORT).show(); }

        void error(Exception e) {
            Log.w(TAG, "Outline operation failed", e);
            toast("大纲操作失败，请关闭后重试");
        }

        void read() throws Exception {
            stored = prefs.getString(key, "[]");
            JSONArray array = new JSONArray(stored);
            ArrayList<OutlineTree.Entry> decoded = new ArrayList<>();
            for (int i = 0; i < array.length(); i++) {
                JSONObject e = array.getJSONObject(i);
                // O01 entries lack level and collapsed. Read as expanded roots.
                int level = e.has("level") ? e.getInt("level") : 0;
                boolean collapsed = e.has("collapsed") && e.getBoolean("collapsed");
                decoded.add(new OutlineTree.Entry(e.getString("title"), e.getString("pageId"), level, collapsed));
            }
            tree = new OutlineTree(decoded);
        }

        void save(OutlineTree next) throws Exception {
            checkNote();
            if (!stored.equals(prefs.getString(key, "[]")))
                throw new IllegalStateException("Outline changed in another editor");
            JSONArray array = new JSONArray();
            for (int i = 0; i < next.size(); i++) {
                OutlineTree.Entry e = next.get(i);
                array.put(new JSONObject().put("title", e.title).put("pageId", e.pageId)
                    .put("level", e.level).put("collapsed", e.collapsed));
            }
            String encoded = array.toString();
            if (!prefs.edit().putString(key, encoded).commit())
                throw new IllegalStateException("Saving outline failed");
            tree = next;
            stored = encoded;
        }

        int dp(int value) {
            return Math.round(value * activity.getResources().getDisplayMetrics().density);
        }

        void refresh() {
            visible = tree.visible();
            if (adapter != null) adapter.notifyDataSetChanged();
            if (outlineDialog != null)
                outlineDialog.setTitle("笔记大纲 · " + tree.size() + " 项");
        }

        void changed(OutlineTree next) throws Exception {
            save(next);
            refresh();
        }

        void show() throws Exception {
            checkNote();
            read();
            refresh();
            list = new ListView(activity);
            list.setDividerHeight(0);
            list.setPadding(dp(8), dp(4), dp(8), dp(4));
            list.setClipToPadding(false);
            adapter = new BaseAdapter() {
                @Override public int getCount() { return visible.size(); }
                @Override public Object getItem(int pos) { return tree.get(visible.get(pos)); }
                @Override public long getItemId(int pos) { return visible.get(pos); }
                @Override public View getView(int pos, View recycled, ViewGroup parent) {
                    return makeRow(visible.get(pos));
                }
            };
            list.setAdapter(adapter);
            list.setOnItemClickListener((p, v, pos, id) -> jump(visible.get(pos)));
            list.setOnItemLongClickListener((p, v, pos, id) -> {
                manage(visible.get(pos));
                return true;
            });
            TextView help = new TextView(activity);
            help.setText("点击标题跳转 · 点击三角展开/折叠 · 长按管理");
            help.setTextSize(13);
            help.setPadding(dp(20), dp(4), dp(20), dp(12));
            TextView empty = new TextView(activity);
            empty.setText("尚无大纲，点击下方按钮添加。");
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(20), dp(16), dp(20), dp(16));
            LinearLayout panel = new LinearLayout(activity);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.addView(help);
            android.widget.FrameLayout frame = new android.widget.FrameLayout(activity);
            frame.addView(list, new android.widget.FrameLayout.LayoutParams(-1, -1));
            frame.addView(empty, new android.widget.FrameLayout.LayoutParams(-1, -1));
            list.setEmptyView(empty);
            int available = activity.getResources().getDisplayMetrics().heightPixels;
            panel.addView(frame, new LinearLayout.LayoutParams(-1, Math.min(dp(340), Math.max(dp(120), available / 2))));
            outlineDialog = new AlertDialog.Builder(activity)
                .setTitle("笔记大纲 · " + tree.size() + " 项")
                .setView(panel)
                .setPositiveButton(selectedPageId == null ? "添加当前页" : "添加此页", null)
                .setNegativeButton("关闭", null)
                .create();
            outlineDialog.setOnShowListener(d -> outlineDialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> edit(-1, -1)));
            outlineDialog.show();
        }

        View makeRow(int i) {
            OutlineTree.Entry entry = tree.get(i);
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(52));
            row.setPadding(dp(4 + entry.level * 12), dp(4), dp(8), dp(4));
            TypedValue background = new TypedValue();
            if (activity.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, background, true)
                    && background.resourceId != 0) row.setBackgroundResource(background.resourceId);
            TextView arrow = new TextView(activity);
            boolean hasChildren = tree.hasChildren(i);
            arrow.setGravity(Gravity.CENTER);
            arrow.setTextSize(19);
            arrow.setText(hasChildren ? (entry.collapsed ? "▸" : "▾") : "·");
            if (hasChildren) {
                arrow.setContentDescription(entry.collapsed ? "展开 " + entry.title : "折叠 " + entry.title);
                arrow.setOnClickListener(v -> {
                    try { changed(tree.toggle(i)); } catch (Exception e) { error(e); }
                });
            }
            row.addView(arrow, new LinearLayout.LayoutParams(dp(36), dp(44)));
            TextView title = new TextView(activity);
            title.setText(entry.title);
            title.setTextSize(16);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            TextView number = new TextView(activity);
            number.setTextSize(12);
            number.setPadding(dp(8), 0, 0, 0);
            try {
                int page = index(entry.pageId);
                number.setText(page < 0 ? "已删除" : "P" + (page + 1));
            } catch (Exception e) { number.setText("未知页"); }
            row.addView(number, new LinearLayout.LayoutParams(-2, -2));
            row.setOnClickListener(v -> jump(i));
            row.setOnLongClickListener(v -> { manage(i); return true; });
            return row;
        }

        void jump(int i) {
            try {
                checkNote();
                int page = index(tree.get(i).pageId);
                if (page < 0) { toast("原页面已经删除"); return; }
                presenter.getClass().getMethod("onPageIndexChanged", View.class, int.class)
                    .invoke(presenter, sourceView, page);
                outlineDialog.dismiss();
            } catch (Exception e) { error(e); }
        }

        void manage(int i) {
            OutlineTree.Entry entry = tree.get(i);
            ArrayList<String> labels = new ArrayList<>();
            ArrayList<Runnable> actions = new ArrayList<>();
            labels.add("重命名"); actions.add(() -> edit(i, -1));
            if (tree.size() < OutlineTree.MAX_ENTRIES && entry.level < OutlineTree.MAX_LEVEL) {
                labels.add(selectedPageId == null ? "添加子目录（当前页）" : "添加子目录（选中页）");
                actions.add(() -> edit(-1, i));
            }
            if (tree.previousSibling(i) >= 0) {
                labels.add("同级上移"); actions.add(() -> applyMove(i, 0));
            }
            if (tree.nextSibling(i) >= 0) {
                labels.add("同级下移"); actions.add(() -> applyMove(i, 1));
            }
            if (tree.parent(i) >= 0) {
                labels.add("升一级"); actions.add(() -> applyMove(i, 2));
            }
            if (tree.canIndent(i)) {
                labels.add("降一级"); actions.add(() -> applyMove(i, 3));
            }
            labels.add("删除标题（保留子目录）");
            actions.add(() -> new AlertDialog.Builder(activity)
                .setTitle("删除大纲标题")
                .setMessage("只删除这个标题。子目录将提升一级，不会删除笔记页面。")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (d, w) -> {
                    try { changed(tree.delete(i)); } catch (Exception e) { error(e); }
                }).show());
            new AlertDialog.Builder(activity).setTitle(entry.title)
                .setItems(labels.toArray(new String[0]), (d, w) -> actions.get(w).run())
                .setNegativeButton("取消", null).show();
        }

        void applyMove(int i, int action) {
            try {
                OutlineTree next;
                switch (action) {
                    case 0: next = tree.moveUp(i); break;
                    case 1: next = tree.moveDown(i); break;
                    case 2: next = tree.outdent(i); break;
                    case 3: next = tree.indent(i); break;
                    default: throw new IllegalArgumentException("Unknown move");
                }
                changed(next);
            } catch (Exception e) { error(e); }
        }

        void edit(int position, int parent) {
            try {
                checkNote();
                final String anchor;
                EditText input = new EditText(activity);
                input.setSingleLine(true);
                input.setHint("输入标题");
                if (position >= 0) {
                    OutlineTree.Entry old = tree.get(position);
                    anchor = old.pageId;
                    input.setText(old.title);
                } else {
                    if (tree.size() >= OutlineTree.MAX_ENTRIES) { toast("已达到 500 条上限"); return; }
                    int page = selectedPageId == null ? (Integer) call(composer, "getCurrentPageIndex") : index(selectedPageId);
                    anchor = pageId(manager(), page);
                    if (anchor == null || anchor.isEmpty()) throw new IllegalStateException("No page ID");
                    input.setText("第 " + (page + 1) + " 页");
                }
                input.selectAll();
                AlertDialog edit = new AlertDialog.Builder(activity)
                    .setTitle(position >= 0 ? "重命名" : parent < 0 ? "添加一级标题" : "添加子目录")
                    .setView(input).setNegativeButton("取消", null)
                    .setPositiveButton("保存", null).create();
                edit.setOnShowListener(d -> edit.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                    try {
                        String title = input.getText().toString().trim();
                        if (title.isEmpty() || title.length() > 120) {
                            input.setError("请输入 1–120 字符"); return;
                        }
                        if (position < 0 && index(anchor) < 0) { input.setError("所选页面已删除"); return; }
                        changed(position < 0 ? tree.add(parent, title, anchor) : tree.rename(position, title));
                        edit.dismiss();
                    } catch (Exception e) { error(e); }
                }));
                edit.show();
            } catch (Exception e) { error(e); }
        }
    }
}
