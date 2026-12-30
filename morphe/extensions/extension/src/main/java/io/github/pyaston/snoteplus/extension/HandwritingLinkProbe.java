package io.github.pyaston.snoteplus.extension;

import android.app.Activity;
import android.content.res.Configuration;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.PopupMenu;
import android.widget.Toast;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.WeakHashMap;

/** R5.2: additive handwriting toolbar entry, without modifying native menu items. */
public final class HandwritingLinkProbe {
    private static final String TAG = "SNotePlus-R5";
    private static final WeakHashMap<Activity, WeakReference<Entry>> ENTRIES = new WeakHashMap<>();
    private HandwritingLinkProbe() {}

    public static void onHwToolbarReady(Object itemManager) {
        if (itemManager == null) return;
        try {
            Activity host = (Activity) field(itemManager, "mActivity");
            if (host == null || host.isFinishing() || host.isDestroyed()) return;
            View decor = host.getWindow().getDecorView();
            decor.post(() -> attach(host, itemManager));
        } catch (Exception e) { Log.w(TAG, "R5.2 toolbar hook failed", e); }
    }

    private static void attach(Activity host, Object manager) {
        if (host.isFinishing() || host.isDestroyed()) return;
        try {
            View inner = (View) field(manager, "mContainer");
            View bar = (View) field(manager, "mFloatingContainer");
            View root = host.findViewById(android.R.id.content);
            if (!(root instanceof FrameLayout) || inner == null || !(bar instanceof ViewGroup)) return;
            WeakReference<Entry> ref = ENTRIES.get(host);
            Entry old = ref == null ? null : ref.get();
            if (old != null && old.inner == inner && old.bar == bar && old.root == root) return;
            if (old != null) old.dispose();
            Entry entry = new Entry(host, (FrameLayout) root, inner, (ViewGroup) bar);
            ENTRIES.put(host, new WeakReference<>(entry));
        } catch (Exception e) { Log.w(TAG, "R5.2 attach failed", e); }
    }

    private static final class Entry implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
        final Activity host;
        final FrameLayout root;
        final View inner;
        final ViewGroup bar;
        final ImageButton button;
        final int size;
        boolean disposed;
        String state = "";
        long lastPosition;
        PopupMenu popup;
        View navigationOverlay;
        Object navigationComposer;
        Entry(Activity host, FrameLayout root, View inner, ViewGroup bar) {
            this.host = host; this.root = root; this.inner = inner; this.bar = bar;
            size = Math.round(40 * host.getResources().getDisplayMetrics().density);
            button = new ImageButton(host);
            button.setContentDescription("SNotePlus");
            button.setTooltipText("SNotePlus");
            button.setScaleType(android.widget.ImageView.ScaleType.CENTER);
            button.setPadding(0, 0, 0, 0);
            TypedValue value = new TypedValue();
            if (host.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, value, true)
                    && value.resourceId != 0) button.setBackgroundResource(value.resourceId);
            else button.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            button.setImageDrawable(new PlusGlyph(host));
            button.setVisibility(View.INVISIBLE);
            button.setOnClickListener(v -> showMenu());
            root.addView(button, new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.LEFT));
            root.addOnAttachStateChangeListener(this);
            root.getViewTreeObserver().addOnPreDrawListener(this);
            Log.i(TAG, "R5.2 independent toolbar entry attached");
        }

        @Override public boolean onPreDraw() {
            if (disposed) return true;
            if (host.isDestroyed() || host.isFinishing()) { dispose(); return true; }
            long now = android.os.SystemClock.uptimeMillis();
            if (now - lastPosition < 80) return true;
            lastPosition = now;
            try {
                if (navigationOverlay != null && (NoteOutline.activeComposer(host) != navigationComposer || !host.hasWindowFocus() || !bar.isShown())) stopNavigation();
                position();
            }
            catch (Exception e) { hide("geometry error"); Log.w(TAG, "R5.2 geometry failed", e); }
            return true;
        }

        void hide(String reason) {
            if (button.getVisibility() != View.INVISIBLE) button.setVisibility(View.INVISIBLE);
            if (!reason.equals(state)) { state = reason; Log.i(TAG, "R5.2 entry hidden: " + reason); }
        }

        void position() {
            if (NoteOutline.activeComposer(host) == null || !bar.isShown() || !inner.isShown()
                    || !bar.isAttachedToWindow() || !inner.isAttachedToWindow()
                    || bar.getAlpha() <= 0f || inner.getAlpha() <= 0f) {
                hide("editor or toolbar unavailable"); return;
            }
            Rect outer = screenRect(bar), nativeItems = screenRect(inner), rootBounds = screenRect(root);
            if (outer == null || nativeItems == null || rootBounds == null || !outer.intersect(rootBounds)
                    || outer.width() <= outer.height() || outer.height() < size) {
                hide("toolbar not horizontal or no space"); return;
            }
            if (!Rect.intersects(outer, nativeItems)) { hide("toolbar geometry not ready"); return; }
            // Use only unoccupied space outside the managed item container.
            // Account for other native siblings, not only the pen buttons.
            ArrayList<Rect> occupied = new ArrayList<>();
            occupied.add(nativeItems);
            collectOccupied(bar, occupied);
            int gap = Math.round(4 * host.getResources().getDisplayMetrics().density);
            int y = outer.centerY() - size / 2;
            Rect result = null;
            for (int x = nativeItems.right + gap; x + size <= outer.right; x += Math.max(1, gap)) {
                Rect c = new Rect(x, y, x + size, y + size);
                if (outer.contains(c) && free(c, occupied)) { result = c; break; }
            }
            if (result == null) {
                for (int x = nativeItems.left - gap - size; x >= outer.left; x -= Math.max(1, gap)) {
                    Rect c = new Rect(x, y, x + size, y + size);
                    if (outer.contains(c) && free(c, occupied)) { result = c; break; }
                }
            }
            if (result == null) { hide("no safe free space"); return; }
            int[] location = new int[2]; root.getLocationOnScreen(location);
            button.setTranslationX(result.left - location[0] - button.getLeft());
            button.setTranslationY(result.top - location[1] - button.getTop());
            if (button.getVisibility() != View.VISIBLE) button.setVisibility(View.VISIBLE);
            if (!"visible".equals(state)) {
                state = "visible";
                Log.i(TAG, "R5.2 entry visible: " + result + ", native=" + nativeItems + ", bar=" + outer);
            }
        }

        void collectOccupied(View view, List<Rect> result) {
            if (view == inner || !view.isShown() || view.getAlpha() <= 0f) return;
            if (view != bar && (view.isClickable() || view.isLongClickable() || !(view instanceof ViewGroup))) {
                Rect r = screenRect(view);
                if (r != null) result.add(r);
                return;
            }
            if (view instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) view;
                for (int i = 0; i < g.getChildCount(); i++) collectOccupied(g.getChildAt(i), result);
            }
        }

        void showMenu() {
            Object composer = NoteOutline.activeComposer(host);
            if (composer == null) return;
            if (popup != null) popup.dismiss();
            Selection snapshot = capture(composer);
            PopupMenu menu = new PopupMenu(host, button);
            popup = menu;
            menu.getMenu().add(0, 1, 0, NoteOutline.outlineOpen(host) ? "关闭笔记大纲" : "打开笔记大纲");
            menu.getMenu().add(0, 2, 1, "将套索选区添加为大纲" + (snapshot.valid ? "（" + snapshot.count + "）" : "（未选中纯笔迹）"))
                    .setEnabled(snapshot.valid);
            menu.getMenu().add(0, 4, 2, "创建手写超链接").setEnabled(snapshot.geometryValid);
            menu.getMenu().add(0, 6, 3, "打开选中笔迹的链接").setEnabled(snapshot.geometryValid);
            menu.getMenu().add(0, 5, 4, "手写超链接列表");
            menu.getMenu().add(0, 8, 5, "点击手写链接（单次导航）");
            menu.getMenu().add(0, 7, 6, "链接导航坐标检查");
            menu.getMenu().add(0, 3, 6, "选区坐标诊断");
            menu.setOnDismissListener(m -> { if (popup == m) popup = null; });
            menu.setOnMenuItemClickListener(item -> {
                try {
                    if (NoteOutline.activeComposer(host) != composer) throw new IllegalStateException("Editor changed");
                    if (item.getItemId() == 4) createLink(host, composer, snapshot);
                    else if (item.getItemId() == 5) showLinks(host, composer);
                    else if (item.getItemId() == 6) openSelectionLink(host, composer, snapshot);
                    else if (item.getItemId() == 8) startNavigation(composer);
                    else if (item.getItemId() == 7) inspectNavigation(host, composer);
                    else if (item.getItemId() == 3) {
                        new android.app.AlertDialog.Builder(host)
                            .setTitle("R5.6 选区坐标诊断")
                            .setMessage("对象数：" + snapshot.count + "\n所属页索引：" + snapshot.page
                                + "\n页面依据：" + snapshot.pageEvidence
                                + "\n原生页面关联：" + snapshot.association
                                + "\n页面尺寸：" + snapshot.width + " × " + snapshot.height
                                + "\n归一化边界：" + snapshot.normalized
                                + "\n原始边界：" + snapshot.bounds
                                + "\n几何检查：" + (snapshot.geometryValid ? "通过" : "未通过")
                                + "\n归一化诊断，暂不创建链接。")
                            .setPositiveButton("确定", null).show();
                    } else if (item.getItemId() == 1) NoteOutline.toggleFromToolbar(composer);
                    else if (item.getItemId() == 2 && snapshot.valid) {
                        if (!Arrays.equals(snapshot.anchor, NoteOutline.selectionAnchor(composer)))
                            throw new IllegalStateException("Note or page changed");
                        NoteOutline.addFromSelection(composer, snapshot.count, snapshot.page);
                    }
                    return true;
                } catch (Exception e) {
                    Log.w(TAG, "R5.2 menu action failed", e);
                    Toast.makeText(host, "操作失败，请重新选择后重试", Toast.LENGTH_SHORT).show();
                    return true;
                }
            });
            menu.show();
            Log.i(TAG, "R5.2 entry clicked");
        }

        void stopNavigation() {
            if (navigationOverlay != null) root.removeView(navigationOverlay);
            navigationOverlay = null;
            navigationComposer = null;
        }

        void startNavigation(Object composer) throws Exception {
            stopNavigation();
            String note = NoteOutline.selectionAnchor(composer)[0];
            verifyNote(host, composer, note);
            if (repository(host).load(note).size() == 0) {
                Toast.makeText(host, "尚未创建手写链接", Toast.LENGTH_SHORT).show();
                return;
            }
            Object cv = navigationField(composer, "mView");
            Object wrapper = navigationField(cv, "mView");
            if (!(wrapper instanceof View)) throw new IllegalStateException("Canvas unavailable");
            View canvas = (View) wrapper;
            Rect bounds = screenRect(canvas), rootBounds = screenRect(root);
            if (bounds == null || rootBounds == null || !bounds.intersect(rootBounds))
                throw new IllegalStateException("Canvas not visible");
            android.app.AlertDialog confirm = new android.app.AlertDialog.Builder(host)
                .setTitle("单次链接导航")
                .setMessage("确认后点击笔迹区域一次即可尝试跳转。点击空白处、滑动或等待15秒将退出。导航期间画布暂不书写。")
                .setNegativeButton("取消", null)
                .setPositiveButton("开始", (d,w) -> {
                    try {
                        verifyNote(host, composer, note);
                        Rect area = screenRect(canvas), rb = screenRect(root);
                        if (area == null || rb == null || !area.intersect(rb)) return;
                        int[] origin = new int[2]; root.getLocationOnScreen(origin);
                        View overlay = new View(host);
                        overlay.setContentDescription("单次手写链接导航，点击或滑动退出");
                        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(area.width(), area.height(), Gravity.TOP | Gravity.LEFT);
                        lp.leftMargin = area.left-origin[0]; lp.topMargin = area.top-origin[1];
                        navigationOverlay = overlay; navigationComposer = composer;
                        final float[] down = new float[2];
                        final boolean[] valid = {false};
                        overlay.setOnTouchListener((v,event) -> {
                            int action = event.getActionMasked();
                            if (action == android.view.MotionEvent.ACTION_DOWN) {
                                down[0]=event.getRawX(); down[1]=event.getRawY(); valid[0]=true;
                            } else if (action == android.view.MotionEvent.ACTION_POINTER_DOWN || action == android.view.MotionEvent.ACTION_CANCEL) {
                                valid[0]=false; stopNavigation();
                            } else if (action == android.view.MotionEvent.ACTION_MOVE) {
                                if (Math.hypot(event.getRawX()-down[0],event.getRawY()-down[1]) >
                                    android.view.ViewConfiguration.get(host).getScaledTouchSlop()) valid[0]=false;
                            } else if (action == android.view.MotionEvent.ACTION_UP) {
                                stopNavigation();
                                if (valid[0] && Math.hypot(event.getRawX()-down[0],event.getRawY()-down[1]) <= android.view.ViewConfiguration.get(host).getScaledTouchSlop()) {
                                    try {
                                        int[] xy = new int[2]; canvas.getLocationOnScreen(xy);
                                        navigateAt(host, composer, note, event.getRawX()-xy[0], event.getRawY()-xy[1]);
                                    } catch (Exception e) { linkError(host,e); }
                                }
                            }
                            return true;
                        });
                        root.addView(overlay, lp);
                        button.bringToFront();
                        overlay.postDelayed(() -> { if (navigationOverlay == overlay) stopNavigation(); }, 15000);
                        Toast.makeText(host, "请点击链接笔迹", Toast.LENGTH_SHORT).show();
                    } catch (Exception e) { stopNavigation(); linkError(host,e); }
                }).create();
            confirm.show();
        }

        void dispose() {
            if (disposed) return;
            disposed = true;
            stopNavigation();
            if (popup != null) popup.dismiss();
            if (root.getViewTreeObserver().isAlive()) root.getViewTreeObserver().removeOnPreDrawListener(this);
            root.removeOnAttachStateChangeListener(this);
            root.removeView(button);
            WeakReference<Entry> ref = ENTRIES.get(host);
            if (ref != null && ref.get() == this) ENTRIES.remove(host);
        }
        @Override public void onViewAttachedToWindow(View v) {}
        @Override public void onViewDetachedFromWindow(View v) { dispose(); }
    }

    private static void navigateAt(Activity host, Object composer, String note, float x, float y) throws Exception {
        verifyNote(host, composer, note);
        Object cv = navigationField(composer, "mView");
        Object wrapper = navigationField(cv, "mView");
        Object zoom = call(wrapper, "getNoteZoomScroller");
        Object helper = navigationField(navigationField(cv, "mScrollZoomManager"), "mSpenWNoteHelper");
        Object doc = navigationField(composer, "mSpenWNote");
        android.graphics.PointF point = (android.graphics.PointF) zoom.getClass()
            .getMethod("convertViewPointIntoContentPoint", android.graphics.PointF.class)
            .invoke(zoom, new android.graphics.PointF(x,y));
        int i = ((Number) helper.getClass().getMethod("getPageIndexByXY",float.class,float.class)
            .invoke(helper,point.x,point.y)).intValue();
        String[] ids = pageIds(composer);
        if (i < 0 || i >= ids.length) return;
        Object page = doc.getClass().getMethod("getPage",int.class).invoke(doc,i);
        if (!ids[i].equals(call(page,"getId"))) throw new IllegalStateException("Page identity mismatch");
        android.graphics.Point offset = (android.graphics.Point) call(page,"getOffset");
        float width = ((Number)call(page,"getWidth")).floatValue();
        float height = ((Number)call(page,"getHeight")).floatValue();
        if (width <= 0 || height <= 0 || offset == null) return;
        float u=(point.x-offset.x)/width, v=(point.y-offset.y)/height;
        if (!Float.isFinite(u)||!Float.isFinite(v)||u<0||u>1||v<0||v>1) {
            Toast.makeText(host,"点击位置不在页面内",Toast.LENGTH_SHORT).show(); return;
        }
        HandwritingLink link=repository(host).load(note).findAt(ids[i],u,v);
        if (link == null) {
            Toast.makeText(host,"未命中链接：第 "+(i+1)+" 页 ("+String.format(java.util.Locale.ROOT,"%.3f, %.3f",u,v)+")",Toast.LENGTH_LONG).show(); return;
        }
        int target=Arrays.asList(pageIds(composer)).indexOf(link.targetPageId);
        if (target<0) throw new IllegalStateException("Target deleted");
        call(call(composer,"getObjectManager"),"clearSelectObject");
        Object scroll=call(call(composer,"getComposerControllerManager"),"getScrollController");
        scroll.getClass().getMethod("goToPage",int.class).invoke(scroll,target);
        Toast.makeText(host,link.label+" → 第 "+(target+1)+" 页",Toast.LENGTH_SHORT).show();
    }

    private static HandwritingLinkRepository repository(Activity host) {
        return new HandwritingLinkRepository(host.getSharedPreferences(
                "snoteplus_handwriting_links_v1", android.content.Context.MODE_PRIVATE));
    }

    private static String[] pageIds(Object composer) throws Exception {
        Object pm = call(composer, "getPageManager");
        int count = ((Number) call(pm, "getPageCountExcludedDummy")).intValue();
        if (count <= 0) throw new IllegalStateException("No pages");
        String[] ids = new String[count];
        Method getter = pm.getClass().getMethod("getPageInfo", int.class);
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        for (int i = 0; i < count; i++) {
            ids[i] = (String) call(getter.invoke(pm, i), "getPageId");
            if (ids[i] == null || ids[i].isEmpty() || !seen.add(ids[i]))
                throw new IllegalStateException("Invalid page IDs");
        }
        return ids;
    }

    private static void verifyNote(Activity host, Object composer, String note) throws Exception {
        if (NoteOutline.activeComposer(host) != composer
                || !note.equals(NoteOutline.selectionAnchor(composer)[0]))
            throw new IllegalStateException("Note changed");
    }

    private static void createLink(Activity host, Object composer, Selection source) throws Exception {
        if (!source.geometryValid || source.normalized == null) return;
        String note = source.anchor[0];
        verifyNote(host, composer, note);
        String[] ids = pageIds(composer);
        if (!Arrays.asList(ids).contains(source.pageId)) throw new IllegalStateException("Source deleted");
        android.widget.LinearLayout layout = new android.widget.LinearLayout(host);
        layout.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = Math.round(24 * host.getResources().getDisplayMetrics().density);
        layout.setPadding(pad, 0, pad, 0);
        android.widget.EditText name = new android.widget.EditText(host);
        name.setSingleLine(true);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(120)});
        name.setHint("链接名称");
        name.setText("手写链接");
        layout.addView(name);
        android.widget.Spinner target = new android.widget.Spinner(host);
        String[] labels = new String[ids.length];
        for (int i = 0; i < ids.length; i++) labels[i] = "第 " + (i+1) + " 页";
        android.widget.ArrayAdapter<String> adapter = new android.widget.ArrayAdapter<>(host,
                android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        target.setAdapter(adapter);
        target.setSelection(source.page);
        layout.addView(target);
        new android.app.AlertDialog.Builder(host).setTitle("创建手写超链接")
            .setMessage("来源：第 " + (source.page+1) + " 页，" + source.count + " 个笔迹。请选择目标页面。")
            .setView(layout).setNegativeButton("取消", null)
            .setPositiveButton("保存", (d, w) -> {
                try {
                    verifyNote(host, composer, note);
                    String dest = ids[target.getSelectedItemPosition()];
                    List<String> current = Arrays.asList(pageIds(composer));
                    if (!current.contains(source.pageId) || !current.contains(dest))
                        throw new IllegalStateException("Page deleted");
                    RectF b = source.normalized;
                    HandwritingLink link = HandwritingLink.create(name.getText().toString(), source.pageId,
                        b.left, b.top, b.right, b.bottom, dest, 0f, 0f);
                    HandwritingLinkRepository store = repository(host);
                    store.save(note, store.load(note).upsert(link));
                    Toast.makeText(host, "手写链接已保存，可在链接列表中跳转", Toast.LENGTH_SHORT).show();
                } catch (Exception e) { linkError(host, e); }
            }).show();
    }

    // Read-only discovery: do not install a touch listener or invoke unknown getters.
    private static Object navigationField(Object root, String name) {
        if (root == null) return null;
        for (Class<?> c = root.getClass(); c != null; c = c.getSuperclass()) {
            try {
                java.lang.reflect.Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(root);
            } catch (NoSuchFieldException ignored) {
            } catch (Exception e) { return null; }
        }
        return null;
    }

    private static void inspectNavigation(Activity host, Object composer) throws Exception {
        StringBuilder report = new StringBuilder();
        Object composerView = navigationField(composer, "mView");
        Object wrapper = navigationField(composerView, "mView");
        Object zoom = call(wrapper, "getNoteZoomScroller");
        Object manager = navigationField(composerView, "mScrollZoomManager");
        Object helper = navigationField(manager, "mSpenWNoteHelper");
        Object document = navigationField(composer, "mSpenWNote");
        Object layouter = call(wrapper, "getNotePageLayouter");
        Object page = document.getClass().getMethod("getPage", int.class).invoke(document, 0);
        for (Object root : new Object[]{layouter, page}) {
            if (root == null) continue;
            report.append("\n").append(root.getClass().getName()).append('\n');
            java.util.TreeSet<String> methods = new java.util.TreeSet<>();
            for (Method m : root.getClass().getMethods()) {
                String n = m.getName().toLowerCase(java.util.Locale.ROOT);
                if (n.startsWith("access$") || !(n.contains("rect") || n.contains("point")
                        || n.contains("page") || n.contains("position") || n.contains("offset")
                        || n.contains("width") || n.contains("height") || n.contains("bound"))) continue;
                methods.add(m.toString());
            }
            for (String m : methods) report.append(m).append('\n');
        }
        if (wrapper instanceof View) {
            View v = (View) wrapper;
            Method convert = zoom.getClass().getMethod("convertViewPointIntoContentPoint", android.graphics.PointF.class);
            Method pageAt = helper.getClass().getMethod("getPageIndexByXY", float.class, float.class);
            convert.setAccessible(true);
            pageAt.setAccessible(true);
            for (float fraction : new float[]{0.25f, 0.5f, 0.75f}) {
                android.graphics.PointF point = new android.graphics.PointF(v.getWidth()*0.5f, v.getHeight()*fraction);
                android.graphics.PointF contentPoint = (android.graphics.PointF) convert.invoke(zoom, point);
                int index = ((Number) pageAt.invoke(helper, contentPoint.x, contentPoint.y)).intValue();
                report.append("\nView ").append(point).append(" -> ").append(contentPoint)
                    .append(" -> page index ").append(index);
            }
        }
        Log.i(TAG, "R5.8b navigation API candidates: " + report);
        android.widget.TextView content = new android.widget.TextView(host);
        content.setText(report.toString());
        content.setTextIsSelectable(true);
        int pad = Math.round(16 * host.getResources().getDisplayMetrics().density);
        content.setPadding(pad, pad, pad, pad);
        android.widget.ScrollView view = new android.widget.ScrollView(host);
        view.addView(content);
        new android.app.AlertDialog.Builder(host).setTitle("链接导航坐标检查")
            .setView(view).setNeutralButton("复制", (d,w) -> {
                android.content.ClipboardManager clipboard = (android.content.ClipboardManager)
                    host.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                if (clipboard != null) clipboard.setPrimaryClip(
                    android.content.ClipData.newPlainText("SNotePlus navigation", report.toString()));
            }).setPositiveButton("关闭", null).show();
    }

    private static void openSelectionLink(Activity host, Object composer, Selection source) throws Exception {
        if (!source.geometryValid || source.normalized == null) return;
        String note = source.anchor[0];
        verifyNote(host, composer, note);
        RectF b = source.normalized;
        HandwritingLinkIndex index = repository(host).load(note);
        java.util.ArrayList<HandwritingLink> matches = new java.util.ArrayList<>();
        for (HandwritingLink link : index.all()) {
            if (link.sourcePageId.equals(source.pageId)
                    && Math.min(b.right, link.right) > Math.max(b.left, link.left)
                    && Math.min(b.bottom, link.bottom) > Math.max(b.top, link.top))
                matches.add(link);
        }
        if (matches.isEmpty()) {
            Toast.makeText(host, "选区没有关联链接", Toast.LENGTH_SHORT).show();
            return;
        }
        List<String> ids = Arrays.asList(pageIds(composer));
        String[] labels = new String[matches.size()];
        for (int i = 0; i < labels.length; i++) {
            HandwritingLink link = matches.get(i);
            int dst = ids.indexOf(link.targetPageId);
            labels[i] = link.label + " → " + (dst < 0 ? "目标已删除" : "第 " + (dst+1) + " 页");
        }
        new android.app.AlertDialog.Builder(host).setTitle("打开单向链接")
            .setItems(labels, (d, which) -> {
                try {
                    verifyNote(host, composer, note);
                    HandwritingLink link = matches.get(which);
                    int page = Arrays.asList(pageIds(composer)).indexOf(link.targetPageId);
                    if (page < 0) throw new IllegalStateException("Target deleted");
                    call(call(composer, "getObjectManager"), "clearSelectObject");
                    Object scroll = call(call(composer, "getComposerControllerManager"), "getScrollController");
                    scroll.getClass().getMethod("goToPage", int.class).invoke(scroll, page);
                } catch (Exception e) { linkError(host, e); }
            }).setNegativeButton("取消", null).show();
    }

    private static void showLinks(Activity host, Object composer) throws Exception {
        String note = NoteOutline.selectionAnchor(composer)[0];
        verifyNote(host, composer, note);
        HandwritingLinkIndex index = repository(host).load(note);
        List<String> ids = Arrays.asList(pageIds(composer));
        String[] labels = new String[index.size()];
        for (int i = 0; i < labels.length; i++) {
            HandwritingLink l = index.get(i);
            int src = ids.indexOf(l.sourcePageId), dst = ids.indexOf(l.targetPageId);
            labels[i] = l.label + "（单向）\n来源：" + (src < 0 ? "页面已删除" : "第 " + (src+1) + " 页")
                + "  目标：" + (dst < 0 ? "页面已删除" : "第 " + (dst+1) + " 页");
        }
        android.app.AlertDialog.Builder dialog = new android.app.AlertDialog.Builder(host)
            .setTitle("手写超链接列表").setNegativeButton("关闭", null);
        if (labels.length == 0) dialog.setMessage("尚未创建手写链接");
        else dialog.setItems(labels, (d, which) -> {
            HandwritingLink link = index.get(which);
            new android.app.AlertDialog.Builder(host).setTitle(labels[which])
                .setItems(new String[]{"跳转到目标页面", "删除链接"}, (a, action) -> {
                    try {
                        verifyNote(host, composer, note);
                        if (action == 0) {
                            int page = Arrays.asList(pageIds(composer)).indexOf(link.targetPageId);
                            if (page < 0) throw new IllegalStateException("Target deleted");
                            call(call(composer, "getObjectManager"), "clearSelectObject");
                            Object scroll = call(call(composer, "getComposerControllerManager"), "getScrollController");
                            scroll.getClass().getMethod("goToPage", int.class).invoke(scroll, page);
                        } else {
                            new android.app.AlertDialog.Builder(host).setTitle("删除此链接？")
                                .setMessage("不会删除原始手写笔迹。").setNegativeButton("取消", null)
                                .setPositiveButton("删除", (x,y) -> {
                                    try {
                                        verifyNote(host, composer, note);
                                        HandwritingLinkRepository store = repository(host);
                                        store.save(note, store.load(note).remove(link.id));
                                        Toast.makeText(host, "链接已删除", Toast.LENGTH_SHORT).show();
                                    } catch (Exception e) { linkError(host,e); }
                                }).show();
                        }
                    } catch (Exception e) { linkError(host,e); }
                }).show();
        });
        dialog.show();
    }

    private static void linkError(Activity host, Exception e) {
        Log.w(TAG, "R5.7 link operation failed", e);
        Toast.makeText(host, "链接操作失败，请确认笔记及页面仍存在", Toast.LENGTH_LONG).show();
    }

    private static Rect screenRect(View v) {
        Rect rect = new Rect();
        if (!v.isShown() || !v.getLocalVisibleRect(rect)) return null;
        int[] position = new int[2]; v.getLocationOnScreen(position);
        rect.offset(position[0], position[1]);
        return rect.isEmpty() ? null : rect;
    }

    private static boolean free(Rect candidate, List<Rect> occupied) {
        for (Rect r : occupied) if (Rect.intersects(candidate, r)) return false;
        return true;
    }

    private static final class PlusGlyph extends Drawable {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final int size;
        PlusGlyph(Activity activity) {
            size = Math.round(22 * activity.getResources().getDisplayMetrics().density);
            boolean dark = (activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
            int fallback = dark ? 0xffeeeeee : 0xff242424;
            TypedArray a = activity.obtainStyledAttributes(new int[] {android.R.attr.textColorPrimary});
            try { paint.setColor(a.getColor(0, fallback)); }
            catch (Exception ignored) { paint.setColor(fallback); }
            finally { a.recycle(); }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.6f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }
        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
        @Override public void draw(Canvas canvas) {
            Rect b = getBounds(); canvas.save(); canvas.translate(b.left, b.top);
            canvas.scale(b.width()/24f, b.height()/24f);
            canvas.drawRoundRect(3, 4, 15, 20, 2, 2, paint);
            canvas.drawLine(6, 8, 12, 8, paint);
            canvas.drawLine(6, 12, 10, 12, paint);
            canvas.drawLine(6, 16, 12, 16, paint);
            canvas.drawLine(15, 8, 21, 8, paint);
            canvas.drawLine(18, 5, 18, 11, paint);
            canvas.restore();
        }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    static final class Selection {
        int count, page = -1;
        boolean valid;
        String[] anchor;
        RectF bounds;
        boolean geometryValid;
        String pageEvidence = "unresolved";
        String pageId;
        String association = "unavailable";
        RectF normalized;
        float width, height;
    }
    private static Selection capture(Object composer) {
        Selection selection = new Selection();
        try {
            selection.anchor = NoteOutline.selectionAnchor(composer);
            Object manager = call(composer, "getObjectManager");
            Object selectedManager = call(manager, "getSelectedObjectManager");
            Object selected = call(manager, "getSelectedObjectList");
            if (!(selected instanceof List)) selected = call(selectedManager, "getSelectedObjectList");
            if (!(selected instanceof List)) return selection;
            List<?> objects = (List<?>) selected;
            selection.count = objects.size();
            boolean pureStroke = Boolean.TRUE.equals(call(selectedManager, "isPureStrokeSelectedOnly"));
            boolean unknownPage = false, mixedPage = false, readable = true;
            for (Object object : objects) {
                if (object == null) { readable = false; continue; }
                int p = ((Number) call(object, "getPageIndex")).intValue();
                Object raw = call(object, "getRect");
                if (!(raw instanceof RectF)) readable = false;
                else {
                    RectF b = new RectF((RectF) raw);
                    if (!Float.isFinite(b.left) || !Float.isFinite(b.top)
                            || !Float.isFinite(b.right) || !Float.isFinite(b.bottom)
                            || b.right < b.left || b.bottom < b.top) readable = false;
                    else if (selection.bounds == null) selection.bounds = b;
                    else {
                        selection.bounds.left = Math.min(selection.bounds.left, b.left);
                        selection.bounds.top = Math.min(selection.bounds.top, b.top);
                        selection.bounds.right = Math.max(selection.bounds.right, b.right);
                        selection.bounds.bottom = Math.max(selection.bounds.bottom, b.bottom);
                    }
                }
                if (p < 0) unknownPage = true;
                else if (selection.page >= 0 && selection.page != p) mixedPage = true;
                else selection.page = p;
            }
            int strokePage = selection.page;
            selection.page = -1;
            try {
                Object pages = call(manager, "getSelectedObjectPageList");
                if (pages instanceof List) {
                    List<?> list = (List<?>) pages;
                    String id = null;
                    boolean consistent = list.size() == objects.size() && !list.isEmpty();
                    for (Object entry : list) {
                        if (entry == null) { consistent = false; break; }
                        String next = (String) call(entry, "getId");
                        float w = ((Number) call(entry, "getWidth")).floatValue();
                        float h = ((Number) call(entry, "getHeight")).floatValue();
                        if (next == null || next.isEmpty() || !Float.isFinite(w) || !Float.isFinite(h)
                                || w <= 0 || h <= 0) { consistent = false; break; }
                        if (id == null) { id = next; selection.width = w; selection.height = h; }
                        else if (!id.equals(next) || selection.width != w || selection.height != h) {
                            consistent = false; mixedPage = true; break;
                        }
                    }
                    selection.association = "size=" + list.size() + ", consistent=" + consistent;
                    if (consistent && !mixedPage) {
                        Object pm = call(composer, "getPageManager");
                        int count = ((Number) call(pm, "getPageCountExcludedDummy")).intValue();
                        int match = -1;
                        for (int i = 0; i < count; i++) {
                            Object pi = pm.getClass().getMethod("getPageInfo", int.class).invoke(pm, i);
                            if (id.equals(call(pi, "getPageId"))) {
                                if (match >= 0) { match = -1; break; }
                                match = i;
                            }
                        }
                        if (match >= 0 && (strokePage < 0 || strokePage == match)) {
                            selection.page = match;
                            selection.pageId = id;
                            selection.pageEvidence = "SpenWPage UUID + PageInfo";
                        } else selection.pageEvidence = "native UUID not uniquely matched";
                    }
                }
            } catch (Exception e) { Log.w(TAG, "R5.6 native page lookup failed", e); }
            selection.valid = selection.count > 0 && pureStroke && readable && !mixedPage;
            RectF bounds = selection.bounds;
            selection.geometryValid = selection.valid && selection.pageId != null
                    && bounds != null && !bounds.isEmpty() && bounds.left >= 0 && bounds.top >= 0
                    && bounds.right <= selection.width && bounds.bottom <= selection.height;
            if (selection.geometryValid) selection.normalized = new RectF(
                    bounds.left / selection.width, bounds.top / selection.height,
                    bounds.right / selection.width, bounds.bottom / selection.height);
            Log.i(TAG, "R5.6 association " + selection.association + ", evidence=" + selection.pageEvidence
                    + ", normalized=" + selection.normalized);
            Log.i(TAG, "R5.4 geometry page=" + selection.page + ", bounds=" + selection.bounds
                    + ", unknownPage=" + unknownPage + ", mixedPage=" + mixedPage
                    + ", geometryValid=" + selection.geometryValid);
            Log.i(TAG, "R5.2 selection count=" + selection.count + ", pureStroke=" + pureStroke
                    + ", page=" + selection.page + ", valid=" + selection.valid);
        } catch (Exception e) { Log.w(TAG, "R5.2 selection capture failed", e); }
        return selection;
    }
    private static Object field(Object object, String name) throws Exception {
        for (Class<?> type = object.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field f = type.getDeclaredField(name); f.setAccessible(true); return f.get(object);
            } catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(name);
    }
    private static Object call(Object object, String name) throws Exception {
        if (object == null) throw new IllegalArgumentException("Missing receiver for " + name);
        Method method = object.getClass().getMethod(name); method.setAccessible(true); return method.invoke(object);
    }
}
