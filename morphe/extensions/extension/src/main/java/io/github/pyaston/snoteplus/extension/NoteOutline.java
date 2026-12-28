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
import android.widget.FrameLayout;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.content.res.Configuration;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;
import org.json.JSONArray;
import org.json.JSONObject;
import java.lang.reflect.Field;
import java.util.ArrayList;

public final class NoteOutline {
    private static final String TAG = "SNotePlus-O01"; // Stable tag for old and new diagnostics.
    private static final String PREFS = "snoteplus_outline_v1";
    private static final int THUMBNAIL_MENU_ID = -19001;
    private static final String THUMBNAIL_LABEL = "SNotePlus · 笔记大纲";
    private static final WeakHashMap<Activity, WeakReference<Floating>> FLOATING = new WeakHashMap<>();
    private static final WeakHashMap<Object, Object> READY = new WeakHashMap<>();
    private NoteOutline() {}

    // Called only by the editor presenter, not the note list or Android overlay service.
    public static void onComposerReady(Object composer) {
        try {
            Activity a = (Activity) call(composer, "getActivity");
            if (a == null || a.isFinishing() || a.isDestroyed()) return;
            View decor = a.getWindow().getDecorView();
            Object token = new Object();
            READY.put(composer, token);
            // Initialization can finish before the native composer view is attached.
            for (int delay : new int[] {0, 150, 500, 1200}) {
                decor.postDelayed(() -> {
                    if (READY.get(composer) != token) return;
                    try {
                        floating(composer);
                        READY.remove(composer);
                    } catch (Exception e) {
                        if (delay == 1200) {
                            READY.remove(composer);
                            Log.w(TAG, "Floating outline unavailable", e);
                        }
                    }
                }, delay);
            }
        } catch (Exception e) { Log.w(TAG, "Outline editor initialization deferred", e); }
    }

    public static void onComposerReleased(Object composer) {
        try {
            READY.remove(composer);
            for (WeakReference<Floating> ref : new ArrayList<>(FLOATING.values())) {
                Floating f = ref.get();
                if (f != null && f.composer == composer) f.dispose();
            }
        } catch (Exception e) { Log.w(TAG, "Outline cleanup failed", e); }
    }

    private static Floating floating(Object composer) throws Exception {
        Activity a = (Activity) call(composer, "getActivity");
        if (a == null || a.isFinishing() || a.isDestroyed()) throw new IllegalStateException("No editor");
        View root = a.findViewById(android.R.id.content);
        View anchor = (View) call(composer, "getView");
        if (!(root instanceof FrameLayout) || anchor == null || !anchor.isAttachedToWindow())
            throw new IllegalStateException("Editor not attached");
        WeakReference<Floating> ref = FLOATING.get(a);
        Floating old = ref == null ? null : ref.get();
        if (old != null && old.composer == composer && old.root == root && old.anchor == anchor) {
            old.position();
            return old;
        }
        if (old != null) old.dispose();
        Floating f = new Floating(a, (FrameLayout) root, anchor, composer);
        FLOATING.put(a, new WeakReference<>(f));
        return f;
    }

    private static final class Floating {
        final Activity activity;
        final FrameLayout root;
        final View anchor;
        final Object composer;
        final TextView toggle;
        final View.OnLayoutChangeListener layoutListener;
        final View.OnAttachStateChangeListener attachListener;
        Session session;
        boolean disposed;
        Floating(Activity activity, FrameLayout root, View anchor, Object composer) {
            this.activity = activity;
            this.root = root;
            this.anchor = anchor;
            this.composer = composer;
            toggle = new TextView(activity);
            toggle.setText("大纲");
            toggle.setTextSize(14);
            toggle.setTypeface(null, Typeface.BOLD);
            toggle.setGravity(Gravity.CENTER);
            toggle.setContentDescription("打开笔记大纲");
            toggle.setElevation(dp(8));
            styleToggle(false);
            toggle.setOnClickListener(v -> {
                try {
                    if (session != null) close();
                    else open(new Session(composer, null));
                } catch (Exception e) {
                    Log.w(TAG, "Floating outline open failed", e);
                    Toast.makeText(activity, "无法打开大纲，请先保存笔记", Toast.LENGTH_SHORT).show();
                }
            });
            layoutListener = (v, l, t, r, b, ol, ot, or, ob) -> position();
            attachListener = new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) {}
                @Override public void onViewDetachedFromWindow(View v) { dispose(); }
            };
            root.addView(toggle, new FrameLayout.LayoutParams(dp(64), dp(38), Gravity.TOP | Gravity.END));
            root.addOnLayoutChangeListener(layoutListener);
            anchor.addOnLayoutChangeListener(layoutListener);
            anchor.addOnAttachStateChangeListener(attachListener);
            position();
            Log.i(TAG, "O03 floating outline installed");
        }

        int dp(int v) { return Math.round(v * activity.getResources().getDisplayMetrics().density); }
        boolean dark() { return (activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES; }
        GradientDrawable background(int color, int stroke, int radius) {
            GradientDrawable d = new GradientDrawable();
            d.setColor(color);
            d.setCornerRadius(dp(radius));
            d.setStroke(dp(1), stroke);
            return d;
        }
        void styleToggle(boolean opened) {
            toggle.setTextColor(opened ? 0xffffffff : dark() ? 0xffb9d8ff : 0xff164e8a);
            toggle.setBackground(background(opened ? 0xff2865a6 : dark() ? 0xff252b35 : 0xfff4f8ff,
                dark() ? 0xff50627a : 0xffb8cce5, 18));
            toggle.setContentDescription(opened ? "关闭笔记大纲" : "打开笔记大纲");
        }
        void position() {
            if (disposed) return;
            if (!anchor.isAttachedToWindow() || !anchor.isShown()) {
                toggle.setVisibility(View.GONE);
                if (session != null) close();
                return;
            }
            toggle.setVisibility(View.VISIBLE);
            int[] a = new int[2], r = new int[2];
            anchor.getLocationInWindow(a);
            root.getLocationInWindow(r);
            int top = Math.max(dp(100), a[1] - r[1] + dp(8));
            // Keep the control inside the editor even in a short pop-over or split window.
            top = Math.min(top, Math.max(dp(8), root.getHeight() - dp(48)));
            setBounds(toggle, dp(64), dp(38), top);
            if (session != null) {
                try { session.checkNote(); }
                catch (Exception changed) { close(); return; }
                int height = Math.min(dp(460), root.getHeight() - top - dp(56));
                int width = Math.min(dp(340), root.getWidth() - dp(24));
                // A temporary IME resize must not dismiss the rename/add dialog.
                if (height < dp(150) || width < dp(180)) {
                    if (session.childDialog != null && session.childDialog.isShowing()) return;
                    close(); return;
                }
                setBounds(session.panel, width, height, top + dp(46));
            }
        }
        void setBounds(View v, int w, int h, int top) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
            int margin = dp(12);
            if (lp.width != w || lp.height != h || lp.topMargin != top || lp.getMarginEnd() != margin) {
                lp.width = w; lp.height = h; lp.topMargin = top; lp.setMarginEnd(margin);
                v.setLayoutParams(lp);
            }
        }
        void open(Session next) throws Exception {
            next.checkNote();
            next.read();
            close();
            next.buildPanel(this);
            session = next;
            root.addView(next.panel, new FrameLayout.LayoutParams(dp(340), dp(460), Gravity.TOP | Gravity.END));
            styleToggle(true);
            position();
            Log.i(TAG, "O03 floating outline opened");
        }
        void close() {
            Session old = session;
            session = null;
            if (old != null) {
                old.dismissChild();
                if (old.panel != null) root.removeView(old.panel);
            }
            styleToggle(false);
        }
        void dispose() {
            if (disposed) return;
            disposed = true;
            close();
            anchor.removeOnAttachStateChangeListener(attachListener);
            anchor.removeOnLayoutChangeListener(layoutListener);
            root.removeOnLayoutChangeListener(layoutListener);
            root.removeView(toggle);
            WeakReference<Floating> ref = FLOATING.get(activity);
            if (ref != null && ref.get() == this) FLOATING.remove(activity);
        }
    }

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
        final Object composer;
        final Activity activity;
        final SharedPreferences prefs;
        final String key;
        String selectedPageId;
        String stored;
        OutlineTree tree;
        List<Integer> visible;
        BaseAdapter adapter;
        ListView list;
        LinearLayout panel;
        TextView heading, addControl;
        AlertDialog childDialog;
        Floating owner;

        void dismissChild() {
            if (childDialog != null) { childDialog.dismiss(); childDialog = null; }
        }

        void showChild(AlertDialog dialog) {
            dismissChild();
            childDialog = dialog;
            dialog.show();
        }

        Session(Object layout) throws Exception {
            this(field(layout, "mPresenter"), (View) call(layout, "getView"), null);
        }

        Session(Object presenter, View sourceView, String selectedPageId) throws Exception {
            this(field(presenter, "mCompViewPresenter"), selectedPageId);
        }

        Session(Object composer, String selectedPageId) throws Exception {
            this.composer = composer;
            this.selectedPageId = selectedPageId;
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
            if (activity.isFinishing() || activity.isDestroyed() || !key.equals(noteId())
                || (owner != null && owner.session != this))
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
            if (heading != null)
                heading.setText("笔记大纲 · " + tree.size() + " 项");
        }

        void changed(OutlineTree next) throws Exception {
            save(next);
            refresh();
        }

        void show() throws Exception {
            floating(composer).open(this);
        }

        TextView control(String label, Runnable action) {
            TextView v = new TextView(activity);
            v.setText(label);
            v.setTextSize(14);
            v.setGravity(Gravity.CENTER);
            v.setPadding(dp(10), 0, dp(10), 0);
            v.setTextColor(owner.dark() ? 0xffb9d8ff : 0xff164e8a);
            v.setOnClickListener(ignored -> action.run());
            return v;
        }

        void buildPanel(Floating floating) {
            owner = floating;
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
            panel = new LinearLayout(activity);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setClickable(true); // Do not pass touches inside the panel to the canvas.
            panel.setElevation(dp(7));
            panel.setBackground(owner.background(owner.dark() ? 0xff20242b : 0xfffafcff,
                owner.dark() ? 0xff465366 : 0xffc3d1df, 14));
            panel.setPadding(dp(8), dp(4), dp(8), dp(4));
            LinearLayout header = new LinearLayout(activity);
            header.setGravity(Gravity.CENTER_VERTICAL);
            heading = new TextView(activity);
            heading.setTextSize(16);
            heading.setTypeface(null, Typeface.BOLD);
            heading.setPadding(dp(8), 0, 0, 0);
            header.addView(heading, new LinearLayout.LayoutParams(0, dp(42), 1));
            heading.setGravity(Gravity.CENTER_VERTICAL);
            header.addView(control("刷新", () -> {
                try { checkNote(); read(); refresh(); } catch (Exception e) { error(e); }
            }), new LinearLayout.LayoutParams(-2, dp(42)));
            TextView close = control("×", owner::close);
            close.setContentDescription("关闭大纲");
            header.addView(close, new LinearLayout.LayoutParams(dp(42), dp(42)));
            panel.addView(header);
            TextView empty = new TextView(activity);
            empty.setText("尚无大纲，点击下方按钮添加。");
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(12), dp(12), dp(12), dp(12));
            FrameLayout frame = new FrameLayout(activity);
            frame.addView(list, new FrameLayout.LayoutParams(-1, -1));
            frame.addView(empty, new FrameLayout.LayoutParams(-1, -1));
            list.setEmptyView(empty);
            panel.addView(frame, new LinearLayout.LayoutParams(-1, 0, 1));
            addControl = control(selectedPageId == null ? "＋ 添加当前页" : "＋ 添加选中页",
                () -> edit(-1, -1));
            panel.addView(addControl, new LinearLayout.LayoutParams(-1, dp(44)));
            refresh();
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
                // Same page navigation path as the native thumbnail click, without hiding the list.
                call(call(composer, "getObjectManager"), "clearSelectObject");
                Object scroll = call(call(composer, "getComposerControllerManager"), "getScrollController");
                callInt(scroll, "goToPage", page);
                selectedPageId = null;
                if (addControl != null) addControl.setText("＋ 添加当前页");
                refresh();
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
            actions.add(() -> showChild(new AlertDialog.Builder(activity)
                .setTitle("删除大纲标题")
                .setMessage("只删除这个标题。子目录将提升一级，不会删除笔记页面。")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (d, w) -> {
                    try { changed(tree.delete(i)); } catch (Exception e) { error(e); }
                }).create()));
            showChild(new AlertDialog.Builder(activity).setTitle(entry.title)
                .setItems(labels.toArray(new String[0]), (d, w) -> actions.get(w).run())
                .setNegativeButton("取消", null).create());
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
                showChild(edit);
            } catch (Exception e) { error(e); }
        }
    }
}

