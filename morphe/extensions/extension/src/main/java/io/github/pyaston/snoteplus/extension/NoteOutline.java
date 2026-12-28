package io.github.pyaston.snoteplus.extension;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.util.Log;
import android.view.View;
import android.view.MenuItem;
import android.widget.ArrayAdapter;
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
    private static final String TAG = "SNotePlus-O01";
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
        Field f = object.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(object);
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
        JSONArray entries;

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
            entries = new JSONArray(prefs.getString(key, "[]"));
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
            if (activity.isFinishing() || !key.equals(noteId()))
                throw new IllegalStateException("Note changed");
        }

        void toast(String message) { Toast.makeText(activity, message, Toast.LENGTH_SHORT).show(); }

        void error(Exception e) {
            Log.w(TAG, "Outline operation failed", e);
            toast("大纲操作失败，数据未主动清除");
        }

        void save(JSONArray next) throws Exception {
            checkNote();
            if (!entries.toString().equals(new JSONArray(prefs.getString(key, "[]")).toString()))
                throw new IllegalStateException("Outline changed in another editor");
            if (!prefs.edit().putString(key, next.toString()).commit())
                throw new IllegalStateException("Saving outline failed");
            entries = next;
        }

        void show() throws Exception {
            checkNote();
            // Reload on opening so two editor windows do not show stale data.
            entries = new JSONArray(prefs.getString(key, "[]"));
            ArrayList<String> labels = new ArrayList<>();
            for (int i = 0; i < entries.length(); i++) {
                JSONObject entry = entries.getJSONObject(i);
                int page = index(entry.getString("pageId"));
                labels.add(entry.getString("title") + "  ·  " + (page < 0 ? "页面已删除" : "第 " + (page + 1) + " 页"));
            }
            ListView list = new ListView(activity);
            list.setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_list_item_1, labels));
            AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("笔记大纲")
                .setMessage(entries.length() == 0 ? "尚无条目，添加页面作为大纲。" : "点击跳转，长按重命名或删除。")
                .setView(list)
                .setPositiveButton(selectedPageId == null ? "添加当前页" : "添加此页", (d, w) -> edit(-1))
                .setNegativeButton("关闭", null)
                .create();
            list.setOnItemClickListener((parent, view, pos, id) -> {
                try {
                    checkNote();
                    int page = index(entries.getJSONObject(pos).getString("pageId"));
                    if (page < 0) { toast("原页面已经删除"); return; }
                    dialog.dismiss();
                    presenter.getClass().getMethod("onPageIndexChanged", View.class, int.class)
                        .invoke(presenter, sourceView, page);
                } catch (Exception e) { error(e); }
            });
            list.setOnItemLongClickListener((parent, view, pos, id) -> {
                dialog.dismiss();
                new AlertDialog.Builder(activity).setTitle("管理条目")
                    .setItems(new String[]{"重命名", "删除"}, (d, w) -> {
                        if (w == 0) edit(pos);
                        else new AlertDialog.Builder(activity).setMessage("删除这个大纲条目？不会删除笔记页面。")
                            .setNegativeButton("取消", null)
                            .setPositiveButton("删除", (dd, ww) -> {
                                try {
                                    JSONArray next = new JSONArray(entries.toString());
                                    next.remove(pos);
                                    save(next);
                                    show();
                                } catch (Exception e) { error(e); }
                            }).show();
                    }).setNegativeButton("取消", null).show();
                return true;
            });
            dialog.show();
        }

        void edit(int position) {
            try {
                checkNote();
                final String pageId;
                EditText input = new EditText(activity);
                input.setSingleLine(true);
                input.setHint("输入标题");
                if (position >= 0) {
                    JSONObject old = entries.getJSONObject(position);
                    pageId = old.getString("pageId");
                    input.setText(old.getString("title"));
                } else {
                    if (entries.length() >= 500) { toast("已达到 500 条上限"); return; }
                    int page = selectedPageId == null ? (Integer) call(composer, "getCurrentPageIndex") : index(selectedPageId);
                    pageId = pageId(manager(), page);
                    if (pageId == null || pageId.isEmpty()) throw new IllegalStateException("No page ID");
                    input.setText("第 " + (page + 1) + " 页");
                }
                input.selectAll();
                AlertDialog edit = new AlertDialog.Builder(activity)
                    .setTitle(position < 0 ? "添加大纲条目" : "重命名")
                    .setView(input).setNegativeButton("取消", null)
                    .setPositiveButton("保存", null).create();
                edit.setOnShowListener(d -> edit.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                    try {
                        String title = input.getText().toString().trim();
                        if (title.isEmpty() || title.length() > 120) {
                            input.setError("请输入 1–120 字符"); return;
                        }
                        JSONArray next = new JSONArray(entries.toString());
                        JSONObject entry = new JSONObject().put("title", title).put("pageId", pageId);
                        if (position < 0) next.put(entry); else next.put(position, entry);
                        save(next);
                        edit.dismiss();
                        show();
                    } catch (Exception e) { error(e); }
                }));
                edit.show();
            } catch (Exception e) { error(e); }
        }
    }
}
