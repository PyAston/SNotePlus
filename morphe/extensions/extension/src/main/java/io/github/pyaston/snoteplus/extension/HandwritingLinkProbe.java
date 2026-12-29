package io.github.pyaston.snoteplus.extension;

import android.app.Activity;
import android.util.Log;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.WeakHashMap;
import java.util.Map;

/**
 * O18-01 diagnostic only. Reads Samsung Notes' native lasso selection without
 * changing selection, note objects, stroke data, or stylus event dispatch.
 */
public final class HandwritingLinkProbe {
    private static final String TAG = "SNotePlus-R5";
    private static final Map<Object, Integer> PROBE_COUNTS = new WeakHashMap<>();
    private static final int MENU_ID = 0x6f534e05;
    private static final String BUILD = "O18-R4";

    private HandwritingLinkProbe() {}

    /**
     * R5.1 diagnostic hook. Runs after Samsung's native handwriting-toolbar
     * manager initializes or refreshes, then records the actual view hierarchy.
     * This is deliberately read-only: it does not add, remove, or reorder views.
     */
    public static void onHwToolbarReady(Object itemManager) {
        if (itemManager == null) return;
        try {
            int count;
            synchronized (PROBE_COUNTS) {
                count = PROBE_COUNTS.getOrDefault(itemManager, 0);
                if (count >= 2) return;
                PROBE_COUNTS.put(itemManager, count + 1);
            }
            Activity activity = null;
            try { activity = (Activity) field(itemManager, "mActivity"); }
            catch (Throwable ignored) { }
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
            final Activity host = activity;
            final int pass = count + 1;
            host.getWindow().getDecorView().postDelayed(() -> {
                if (host.isFinishing() || host.isDestroyed()) return;
                try {
                    Log.i(TAG, "R5.1 toolbar probe pass=" + pass
                            + ", manager=" + itemManager.getClass().getName()
                            + ", activity=" + host.getClass().getName());
                    inspectManagerFields(itemManager, host);
                    View decor = host.getWindow().getDecorView();
                    int[] visited = new int[] {0};
                    dumpViewTree(decor, 0, visited, host);
                    Log.i(TAG, "R5.1 toolbar probe end; visited=" + visited[0]);
                } catch (Throwable e) {
                    Log.e(TAG, "R5.1 toolbar probe failed", e);
                }
            }, 450);
        } catch (Throwable e) {
            Log.e(TAG, "R5.1 toolbar hook failed", e);
        }
    }

    private static void inspectManagerFields(Object manager, Activity activity) {
        for (Class<?> type = manager.getClass(); type != null; type = type.getSuperclass()) {
            for (Field f : type.getDeclaredFields()) {
                try {
                    f.setAccessible(true);
                    Object value = f.get(manager);
                    if (value == null) continue;
                    if (value instanceof View) {
                        View v = (View) value;
                        Log.i(TAG, "managerView field=" + f.getName()
                                + ", type=" + v.getClass().getName()
                                + ", id=" + viewId(v, activity)
                                + ", size=" + v.getWidth() + "x" + v.getHeight());
                    } else if (value instanceof ViewGroup) {
                        ViewGroup g = (ViewGroup) value;
                        Log.i(TAG, "managerGroup field=" + f.getName()
                                + ", type=" + g.getClass().getName()
                                + ", children=" + g.getChildCount());
                    } else if (value instanceof Activity) {
                        Log.i(TAG, "managerActivity field=" + f.getName());
                    }
                } catch (Throwable ignored) { }
            }
        }
    }

    private static void dumpViewTree(View view, int depth, int[] visited, Activity activity) {
        if (view == null || depth > 9 || visited[0] >= 220) return;
        visited[0]++;
        StringBuilder line = new StringBuilder("view ");
        for (int i = 0; i < depth; i++) line.append("  ");
        line.append(view.getClass().getName())
            .append(" id=").append(viewId(view, activity))
            .append(" size=").append(view.getWidth()).append("x").append(view.getHeight())
            .append(" vis=").append(view.getVisibility())
            .append(" desc=").append(String.valueOf(view.getContentDescription()));
        if (view instanceof TextView) {
            CharSequence text = ((TextView) view).getText();
            if (text != null && text.length() > 0) line.append(" text=").append(text);
        }
        Log.i(TAG, line.toString());
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                dumpViewTree(group.getChildAt(i), depth + 1, visited, activity);
                if (visited[0] >= 220) return;
            }
        }
    }

    private static String viewId(View view, Activity activity) {
        int id = view.getId();
        if (id == View.NO_ID) return "NO_ID";
        try { return activity.getResources().getResourceEntryName(id) + "(0x" + Integer.toHexString(id) + ")"; }
        catch (Throwable ignored) { return "0x" + Integer.toHexString(id); }
    }

    /**
     * Fallback dispatch hook: Samsung Notes routes toolbar actions through the
     * fragment's native options-item callback, bypassing MenuItem listeners.
     */
    public static boolean onNativeMenuItem(Object fragment, MenuItem item) {
        if (item == null || item.getItemId() != MENU_ID) return false;
        Log.i(TAG, BUILD + " native onOptionsItemSelected received O18 item");
        try {
            Activity activity = (Activity) call(fragment, "getActivity");
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return true;
            Toast.makeText(activity, "O18 原生点击回调已触发", Toast.LENGTH_SHORT).show();
            Object view = field(fragment, "mComposerView");
            Object composer = call(view, "getPresenter");
            dumpSelection(activity, composer);
        } catch (Throwable e) {
            Log.e(TAG, "Native options-item dispatch failed", e);
            try {
                Activity activity = (Activity) call(fragment, "getActivity");
                if (activity != null) Toast.makeText(activity, "选区读取失败，查看 O18 日志", Toast.LENGTH_LONG).show();
            } catch (Throwable ignored) { }
        }
        return true;
    }

    public static void onNativeMenu(Object fragment, Menu menu) {
        try {
            if (menu == null) {
                Log.w(TAG, "onNativeMenu called with null menu");
                return;
            }
            Log.i(TAG, BUILD + " onNativeMenu reached; menuSize=" + menu.size()
                    + ", fragment=" + (fragment == null ? "null" : fragment.getClass().getName()));
            Activity activity = (Activity) call(fragment, "getActivity");
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
            MenuItem item = menu.findItem(MENU_ID);
            if (item == null) {
                item = menu.add(Menu.NONE, MENU_ID, 65533, "读取套索选区");
                item.setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
                item.setContentDescription("诊断三星原生套索选区");
            }
            item.setTitle("O18-R4 手写大纲");
            item.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
            item.setIcon(android.R.drawable.ic_menu_search);
            item.setVisible(true);
            item.setEnabled(true);
            Log.i(TAG, "diagnostic menu item installed; id=" + MENU_ID
                    + ", title=" + item.getTitle() + ", order=" + item.getOrder());
            item.setOnMenuItemClickListener(ignored -> {
                Log.i(TAG, BUILD + " diagnostic menu item clicked");
                Toast.makeText(activity, "O18 点击事件已触发", Toast.LENGTH_SHORT).show();
                try {
                    Object view = field(fragment, "mComposerView");
                    Object composer = call(view, "getPresenter");
                    dumpSelection(activity, composer);
                } catch (Throwable e) {
                    Log.e(TAG, "Cannot resolve composer from native menu", e);
                    Toast.makeText(activity, "选区读取失败，查看 O18 日志", Toast.LENGTH_LONG).show();
                }
                return true;
            });
        } catch (Throwable e) {
            Log.w(TAG, "Diagnostic menu unavailable", e);
        }
    }

    private static void dumpSelection(Activity activity, Object composer) {
        try {
            Object objectManager = objectManager(composer);
            Object selectedManager = call(objectManager, "getSelectedObjectManager");
            Object selected = call(objectManager, "getSelectedObjectList");
            if (!(selected instanceof List)) {
                selected = call(selectedManager, "getSelectedObjectList");
            }
            if (!(selected instanceof List)) throw new IllegalStateException("Selected object list is not a List");

            List<?> objects = (List<?>) selected;
            boolean pureStroke = false;
            try { pureStroke = Boolean.TRUE.equals(call(selectedManager, "isPureStrokeSelectedOnly")); }
            catch (Throwable e) { Log.w(TAG, "isPureStrokeSelectedOnly unavailable", e); }

            Log.i(TAG, "selection count=" + objects.size() + ", pureStroke=" + pureStroke
                    + ", objectManager=" + objectManager.getClass().getName()
                    + ", selectedManager=" + (selectedManager == null ? "null" : selectedManager.getClass().getName()));

            int readable = 0;
            int reportedPage = -1;
            boolean unknownPage = false;
            boolean mixedPage = false;
            for (int i = 0; i < objects.size(); i++) {
                Object object = objects.get(i);
                if (object == null) {
                    Log.w(TAG, "selection[" + i + "] is null");
                    continue;
                }
                String page = readValue(object, "getPageIndex");
                String rect = readValue(object, "getRect");
                try {
                    int p = Integer.parseInt(page);
                    if (p < 0) unknownPage = true;
                    else if (reportedPage >= 0 && reportedPage != p) mixedPage = true;
                    else reportedPage = p;
                } catch (NumberFormatException e) { unknownPage = true; }
                String type = readValue(object, "getType");
                String id = readValue(object, "getId");
                Log.i(TAG, "selection[" + i + "] class=" + object.getClass().getName()
                        + ", type=" + type + ", pageIndex=" + page + ", rect=" + rect + ", id=" + id);
                if (!"UNAVAILABLE".equals(page) && !"UNAVAILABLE".equals(rect)) readable++;
            }

            String message = objects.isEmpty() ? "没有读取到套索选区"
                    : "选中 " + objects.size() + " 个对象；可读取边界 " + readable + " 个；纯笔迹=" + (pureStroke ? "是" : "否");
            Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
            try {
                Object pages = call(objectManager, "getSelectedObjectPageList");
                Log.i(TAG, BUILD + " selected pages=" + String.valueOf(pages));
            } catch (Exception e) { Log.w(TAG, "Selected page list unavailable", e); }
            if (mixedPage) {
                Toast.makeText(activity, "请仅选择同一页的笔迹", Toast.LENGTH_LONG).show();
            } else if (!objects.isEmpty() && pureStroke && readable == objects.size()) {
                NoteOutline.addFromSelection(composer, objects.size(), unknownPage ? -1 : reportedPage);
            }
        } catch (Throwable e) {
            Log.e(TAG, "Native lasso selection read failed", e);
            Toast.makeText(activity, "读取失败：" + e.getClass().getSimpleName() + "，查看 O18 日志", Toast.LENGTH_LONG).show();
        }
    }

    private static Object objectManager(Object composer) throws Exception {
        try { return call(composer, "getObjectManager"); }
        catch (NoSuchMethodException ignored) { }
        try { return field(composer, "mObjectManager"); }
        catch (NoSuchFieldException ignored) { }
        try { return field(composer, "objectManager"); }
        catch (NoSuchFieldException ignored) { }
        throw new NoSuchFieldException("ComposerViewPresenter object manager accessor not found");
    }

    private static String readValue(Object target, String method) {
        try {
            Object value = call(target, method);
            return String.valueOf(value);
        } catch (Throwable e) {
            return "UNAVAILABLE";
        }
    }

    private static Object field(Object object, String name) throws Exception {
        if (object == null) throw new IllegalArgumentException("Missing object");
        for (Class<?> type = object.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field f = type.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(object);
            } catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(name);
    }

    private static Object call(Object object, String name) throws Exception {
        if (object == null) throw new IllegalArgumentException("Missing receiver for " + name);
        Method method = object.getClass().getMethod(name);
        method.setAccessible(true);
        return method.invoke(object);
    }
}
