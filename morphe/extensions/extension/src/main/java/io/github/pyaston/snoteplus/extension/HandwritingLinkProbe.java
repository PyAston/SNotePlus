package io.github.pyaston.snoteplus.extension;

import android.app.Activity;
import android.util.Log;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Toast;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/**
 * O18-01 diagnostic only. Reads Samsung Notes' native lasso selection without
 * changing selection, note objects, stroke data, or stylus event dispatch.
 */
public final class HandwritingLinkProbe {
    private static final String TAG = "SNotePlus-O18";
    private static final int MENU_ID = 0x6f534e05;
    private static final String BUILD = "O18-R4";

    private HandwritingLinkProbe() {}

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
