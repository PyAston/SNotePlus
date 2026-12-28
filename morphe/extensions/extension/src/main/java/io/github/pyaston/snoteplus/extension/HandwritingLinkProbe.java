package io.github.pyaston.snoteplus.extension;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.RectF;
import android.text.InputType;
import android.util.Log;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/**
 * Native lasso bridge. It only reads Samsung Notes' current pure-stroke selection
 * after the user chooses the SNotePlus overflow action. The extension never changes
 * stroke objects, note pages or stylus dispatch. Selection geometry becomes a
 * normalized page-local region used by handwriting outline headings and links.
 */
public final class HandwritingLinkProbe {
    private static final String TAG = "SNotePlus-O18";
    private static final int MENU_ID = 0x6f534e05;
    private HandwritingLinkProbe() {}

    /** Fallback dispatch hook: Samsung routes toolbar actions through this callback. */
    public static boolean onNativeMenuItem(Object fragment, MenuItem item) {
        if (item == null || item.getItemId() != MENU_ID) return false;
        Log.i(TAG, "native onOptionsItemSelected received SNotePlus lasso item");
        try {
            Activity activity = (Activity) call(fragment, "getActivity");
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return true;
            Object view = field(fragment, "mComposerView");
            Object composer = call(view, "getPresenter");
            openLassoActions(activity, composer);
        } catch (Throwable e) {
            Log.e(TAG, "Native options-item dispatch failed", e);
            try {
                Activity activity = (Activity) call(fragment, "getActivity");
                if (activity != null) Toast.makeText(activity, "选区读取失败，请查看 O18 日志", Toast.LENGTH_LONG).show();
            } catch (Throwable ignored) { }
        }
        return true;
    }

    public static void onNativeMenu(Object fragment, Menu menu) {
        try {
            if (menu == null) return;
            Activity activity = (Activity) call(fragment, "getActivity");
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
            MenuItem item = menu.findItem(MENU_ID);
            if (item == null) {
                item = menu.add(Menu.NONE, MENU_ID, 65533, "SNotePlus · 套索工具");
                item.setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
            }
            item.setTitle("SNotePlus · 套索工具");
            item.setIcon(android.R.drawable.ic_menu_edit);
            item.setVisible(true);
            item.setEnabled(true);
            item.setContentDescription("从三星套索选区创建手写大纲标题或链接");
            item.setOnMenuItemClickListener(ignored -> {
                try {
                    Object view = field(fragment, "mComposerView");
                    Object composer = call(view, "getPresenter");
                    openLassoActions(activity, composer);
                } catch (Throwable e) {
                    Log.e(TAG, "Cannot resolve composer from native menu", e);
                    Toast.makeText(activity, "选区读取失败，请查看 O18 日志", Toast.LENGTH_LONG).show();
                }
                return true;
            });
        } catch (Throwable e) {
            Log.w(TAG, "Lasso menu unavailable", e);
        }
    }

    private static void openLassoActions(final Activity activity, final Object composer) {
        try {
            final Selection selection = readSelection(composer);
            if (selection == null) {
                Toast.makeText(activity, "请先用套索选择手写笔迹", Toast.LENGTH_SHORT).show();
                return;
            }
            final String defaultLabel = "手写区 · 第 " + (selection.pageIndex + 1) + " 页";
            String[] actions = new String[] {"设为大纲标题（手写区）", "从选区创建链接", "仅查看选区诊断"};
            new AlertDialog.Builder(activity)
                .setTitle("套索选区 · 第 " + (selection.pageIndex + 1) + " 页")
                .setItems(actions, (dialog, which) -> {
                    if (which == 0) promptLabel(activity, defaultLabel, "大纲标题",
                        label -> NoteOutline.addHandwritingEntry(composer, label, selection.pageId,
                            selection.left, selection.top, selection.right, selection.bottom));
                    else if (which == 1) promptLabel(activity, defaultLabel, "链接名称",
                        label -> NoteOutline.createLinkFromLasso(composer, selection.pageId,
                            selection.left, selection.top, selection.right, selection.bottom, label));
                    else dumpSelection(activity, composer);
                })
                .setNegativeButton("取消", null)
                .show();
        } catch (IllegalArgumentException e) {
            Log.i(TAG, "Lasso selection rejected: " + e.getMessage());
            Toast.makeText(activity, e.getMessage() == null ? "选区不可用" : e.getMessage(),
                Toast.LENGTH_SHORT).show();
        } catch (Throwable e) {
            Log.e(TAG, "Native lasso selection read failed", e);
            Toast.makeText(activity, "读取失败：" + e.getClass().getSimpleName()
                + "，请确认已用套索选择手写笔迹", Toast.LENGTH_LONG).show();
        }
    }

    private interface LabelAction { void run(String label); }

    private static void promptLabel(Activity activity, String initial, String hint, final LabelAction action) {
        EditText input = new EditText(activity);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setSingleLine(true);
        input.setHint(hint);
        input.setText(initial);
        input.selectAll();
        int padding = Math.round(20 * activity.getResources().getDisplayMetrics().density);
        FrameLayout container = new FrameLayout(activity);
        container.setPadding(padding, padding / 2, padding, padding / 2);
        container.addView(input, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(activity)
            .setTitle("命名（不进行 OCR，请填写你选中的文字）")
            .setView(container)
            .setNegativeButton("取消", null)
            .setPositiveButton("确定", (dialog, which) -> {
                String label = input.getText().toString().trim();
                if (label.isEmpty()) {
                    Toast.makeText(activity, "名称不能为空", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (label.length() > 120) label = label.substring(0, 120);
                action.run(label);
            }).show();
    }

    private static final class Selection {
        final int pageIndex;
        final String pageId;
        final float left, top, right, bottom;
        Selection(int pageIndex, String pageId, float left, float top, float right, float bottom) {
            this.pageIndex = pageIndex;
            this.pageId = pageId;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }
    }

    private static Selection readSelection(Object composer) throws Exception {
        Object objectManager = objectManager(composer);
        Object selectedManager = call(objectManager, "getSelectedObjectManager");
        Object selected = call(objectManager, "getSelectedObjectList");
        if (!(selected instanceof List)) selected = call(selectedManager, "getSelectedObjectList");
        if (!(selected instanceof List)) throw new IllegalStateException("Selected object list is not a List");
        List<?> objects = (List<?>) selected;
        if (objects.isEmpty()) return null;
        boolean pureStroke;
        try { pureStroke = Boolean.TRUE.equals(call(selectedManager, "isPureStrokeSelectedOnly")); }
        catch (Throwable e) { throw new IllegalStateException("The pure-stroke guard is unavailable", e); }
        if (!pureStroke) throw new IllegalArgumentException("请只选择手写笔迹");

        int pageIndex = -1;
        RectF union = null;
        for (Object object : objects) {
            if (object == null) continue;
            int objectPage = ((Number) call(object, "getPageIndex")).intValue();
            RectF rect = null;
            try { rect = (RectF) call(object, "getRect"); } catch (Exception ignored) { }
            if (rect == null) {
                try { rect = (RectF) call(object, "getDrawnRect"); } catch (Exception ignored) { }
            }
            if (rect == null || !Float.isFinite(rect.left) || !Float.isFinite(rect.top)
                    || !Float.isFinite(rect.right) || !Float.isFinite(rect.bottom)) continue;
            if (pageIndex >= 0 && pageIndex != objectPage)
                throw new IllegalArgumentException("一次只能使用同一页的手写笔迹");
            pageIndex = objectPage;
            if (union == null) union = new RectF(rect);
            else union.union(rect);
        }
        if (union == null || pageIndex < 0) return null;
        Object manager = call(composer, "getPageManager");
        int count = ((Number) call(manager, "getPageCountExcludedDummy")).intValue();
        if (pageIndex >= count) throw new IllegalArgumentException("选区所在页面不存在");
        String pageId = (String) call(callInt(manager, "getPageInfo", pageIndex), "getPageId");
        Object doc = call(composer, "getDoc");
        Object page = callInt(doc, "getPage", pageIndex);
        int width = ((Number) call(page, "getWidth")).intValue();
        int height = ((Number) call(page, "getHeight")).intValue();
        if (width <= 0 || height <= 0) throw new IllegalStateException("Invalid page size");
        // getRect is page-space in the inspected target. Some builds may return
        // document-space bounds; detect clearly out-of-page bounds and subtract offset.
        Object offset = call(page, "getOffset");
        int ox = ((Number) field(offset, "x")).intValue();
        int oy = ((Number) field(offset, "y")).intValue();
        if (union.right > width + 1f || union.bottom > height + 1f) {
            union.offset(-ox, -oy);
        }
        if (!union.intersect(0f, 0f, width, height))
            throw new IllegalArgumentException("手写选区不在当前页面范围内");
        if (union.width() <= 0.5f || union.height() <= 0.5f)
            throw new IllegalArgumentException("没有可用的手写选区边界");
        float left = clamp(union.left / width), top = clamp(union.top / height);
        float right = clamp(union.right / width), bottom = clamp(union.bottom / height);
        if (right <= left || bottom <= top) throw new IllegalArgumentException("选区过小");
        Log.i(TAG, "selection ready: page=" + pageIndex + ", rect=" + left + "," + top + "," + right + "," + bottom);
        return new Selection(pageIndex, pageId, left, top, right, bottom);
    }

    private static float clamp(float value) { return Math.max(0f, Math.min(1f, value)); }

    private static void dumpSelection(Activity activity, Object composer) {
        try {
            Object objectManager = objectManager(composer);
            Object selectedManager = call(objectManager, "getSelectedObjectManager");
            Object selected = call(objectManager, "getSelectedObjectList");
            if (!(selected instanceof List)) selected = call(selectedManager, "getSelectedObjectList");
            if (!(selected instanceof List)) throw new IllegalStateException("Selected object list is not a List");
            List<?> objects = (List<?>) selected;
            boolean pureStroke = Boolean.TRUE.equals(call(selectedManager, "isPureStrokeSelectedOnly"));
            Log.i(TAG, "selection count=" + objects.size() + ", pureStroke=" + pureStroke);
            for (int i = 0; i < objects.size(); i++) {
                Object object = objects.get(i);
                if (object == null) continue;
                Log.i(TAG, "selection[" + i + "] class=" + object.getClass().getName()
                    + ", type=" + readValue(object, "getType") + ", pageIndex=" + readValue(object, "getPageIndex")
                    + ", rect=" + readValue(object, "getRect") + ", id=" + readValue(object, "getId"));
            }
            String message = objects.isEmpty() ? "没有读取到套索选区"
                : "选中 " + objects.size() + " 个对象；纯笔迹=" + (pureStroke ? "是" : "否");
            Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
        } catch (Throwable e) {
            Log.e(TAG, "Selection diagnostic failed", e);
            Toast.makeText(activity, "诊断失败，请查看 O18 日志", Toast.LENGTH_SHORT).show();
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
        try { return String.valueOf(call(target, method)); }
        catch (Throwable e) { return "UNAVAILABLE"; }
    }

    private static Object field(Object object, String name) throws Exception {
        if (object == null) throw new IllegalArgumentException("Missing object");
        for (Class<?> type = object.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(object);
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

    private static Object callInt(Object object, String name, int arg) throws Exception {
        return object.getClass().getMethod(name, int.class).invoke(object, arg);
    }
}
