package io.github.pyaston.snoteplus.extension;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.charset.CodingErrorAction;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PointF;
import android.graphics.RectF;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.Menu;
import android.view.MotionEvent;
import android.view.DragEvent;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.ViewConfiguration;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.text.TextWatcher;
import android.text.Editable;
import android.os.SystemClock;
import android.content.SharedPreferences;
import android.util.Log;
import android.view.View;
import android.view.MenuItem;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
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
import java.util.LinkedHashMap;

public final class NoteOutline {
    private static final String TAG = "SNotePlus-O01"; // Stable tag for old and new diagnostics.
    private static final String PREFS = "snoteplus_outline_v1";
    private static final String NAV_PREFS = "snoteplus_nav_v1";
    private static final String HISTORY_KEY = "history";
    private static final String PENDING_KEY = "pending_target";
    private static final long PENDING_TTL_MS = 5 * 60 * 1000L;
    private static final int THUMBNAIL_MENU_ID = -19001;
    private static final int REQUEST_EXPORT = 0x6e73;
    private static final int REQUEST_IMPORT = 0x6e74;
    private static final WeakHashMap<Activity, TransferRequest> TRANSFERS = new WeakHashMap<>();
    private static final int TOOLBAR_ID = 0x6f534e04;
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
                        Session session = new Session(composer, null);
                        session.read();
                        session.consumePendingTargetIfAny();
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

    /** Called by the lasso menu after it has verified a pure-stroke selection on one page. */
    public static void addHandwritingEntry(Object composer, String title, String pageId,
            float left, float top, float right, float bottom) {
        try {
            Activity a = (Activity) call(composer, "getActivity");
            if (a == null || a.isFinishing() || a.isDestroyed()) return;
            String name = title == null ? "" : title.trim();
            if (name.isEmpty() || name.length() > 120) throw new IllegalArgumentException("Invalid handwriting title");
            OutlineTree.Region region = new OutlineTree.Region(left, top, right, bottom);
            WeakReference<Floating> ref = FLOATING.get(a);
            Floating f = ref == null ? null : ref.get();
            if (f != null && f.session != null && f.composer == composer) {
                f.session.appendHandwriting(name, pageId, region);
            } else {
                Session session = new Session(composer, null);
                session.read();
                session.appendHandwriting(name, pageId, region);
            }
        } catch (Exception e) {
            Log.w(TAG, "Handwriting outline unavailable", e);
            try {
                Activity a = (Activity) call(composer, "getActivity");
                if (a != null) Toast.makeText(a, "无法将手写区加入大纲", Toast.LENGTH_SHORT).show();
            } catch (Exception ignored) { }
        }
    }

    /** Called by the lasso menu; target selection stays inside the extension UI. */
    public static void createLinkFromLasso(Object composer, String pageId,
            float left, float top, float right, float bottom, String label) {
        try {
            Activity a = (Activity) call(composer, "getActivity");
            if (a == null || a.isFinishing() || a.isDestroyed()) return;
            WeakReference<Floating> ref = FLOATING.get(a);
            Floating f = ref == null ? null : ref.get();
            Session session;
            if (f != null && f.session != null && f.composer == composer) {
                session = f.session;
                if (!session.finishEdit()) return;
                session.checkNote();
            } else {
                session = new Session(composer, null);
                session.read();
            }
            NoteNavigator.createLinkFromRegion(session, pageId, left, top, right, bottom, label);
        } catch (Exception e) {
            Log.w(TAG, "Lasso link unavailable", e);
            try {
                Activity a = (Activity) call(composer, "getActivity");
                if (a != null) Toast.makeText(a, "无法从手写选区创建链接", Toast.LENGTH_SHORT).show();
            } catch (Exception ignored) { }
        }
    }

    public static void onNativeMenu(Object fragment, Menu menu) {
        try {
            Activity a = (Activity) call(fragment, "getActivity");
            if (a == null || menu == null || a.isFinishing()) return;
            a.getWindow().getDecorView().post(() -> {
                try {
                    if (a.isFinishing() || a.isDestroyed()) return;
                    Object view = field(fragment, "mComposerView");
                    Object composer = call(view, "getPresenter");
                    if (composer == null || call(composer, "getActivity") != a) return;
                    installMenu(a, composer, menu);
                } catch (Exception e) { Log.w(TAG, "Native outline menu unavailable", e); }
            });
        } catch (Exception e) { Log.w(TAG, "Outline menu deferred", e); }
    }

    public static void onPageChanged(Object composer, int page) {
        try {
            Activity a = (Activity) call(composer, "getActivity");
            WeakReference<Floating> ref = FLOATING.get(a);
            Floating f = ref == null ? null : ref.get();
            if (f == null || f.composer != composer || f.session == null) return;
            f.root.post(() -> {
                if (f.session != null && f.composer == composer) f.session.updateCurrentPage(page);
            });
        } catch (Exception e) { Log.d(TAG, "Page indicator deferred"); }
    }

    private static void installMenu(Activity a, Object composer, Menu menu) {
        MenuItem item = menu.findItem(TOOLBAR_ID);
        if (item == null) {
            item = menu.add(Menu.NONE, TOOLBAR_ID, 65534, "笔记大纲");
            item.setIcon(new Glyph(a, "outline", theme(a, android.R.attr.textColorPrimary, 0xff333333)));
            item.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
            item.setContentDescription("笔记大纲");
            item.setTooltipText("笔记大纲");
        }
        item.setOnMenuItemClickListener(ignored -> {
            try {
                Floating f = floating(composer);
                f.menuItem = ignored;
                if (f.session == null) f.open(new Session(composer, null)); else f.requestClose();
            } catch (Exception e) {
                Log.w(TAG, "Native outline click failed", e);
                Toast.makeText(a, "暂时无法打开大纲", Toast.LENGTH_SHORT).show();
            }
            return true;
        });
        WeakReference<Floating> ref = FLOATING.get(a);
        Floating f = ref == null ? null : ref.get();
        if (f != null && f.composer == composer) {
            f.menuItem = item;
            f.styleToggle();
        }
    }

    private static int theme(Context context, int attribute, int fallback) {
        TypedArray array = context.obtainStyledAttributes(new int[] {attribute});
        try { return array.getColor(0, fallback); }
        catch (Exception ignored) { return fallback; }
        finally { array.recycle(); }
    }

    private static void ripple(View v) {
        TypedValue value = new TypedValue();
        if (v.getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true)
                && value.resourceId != 0) v.setBackgroundResource(value.resourceId);
    }

    // Simple original line glyphs, tinted from the actual editor theme.
    private static final class Glyph extends Drawable {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final String kind;
        final int size;
        Glyph(Context c, String kind, int color) {
            this.kind = kind;
            size = Math.round(24 * c.getResources().getDisplayMetrics().density);
            paint.setColor(color);
            paint.setStrokeWidth(1.65f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStyle(Paint.Style.STROKE);
        }
        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            canvas.save();
            canvas.translate(b.left, b.top);
            canvas.scale(b.width() / 24f, b.height() / 24f);
            switch (kind) {
                case "outline": case "outlineOn":
                    canvas.drawRoundRect(3, 3, 21, 21, 2, 2, paint);
                    canvas.drawLine(7, 8, 17, 8, paint);
                    canvas.drawLine(10, 12, 17, 12, paint);
                    canvas.drawLine(7, 16, 17, 16, paint);
                    if ("outlineOn".equals(kind)) canvas.drawLine(7, 11, 7, 13, paint);
                    break;
                case "close":
                    canvas.drawLine(7, 7, 17, 17, paint); canvas.drawLine(17, 7, 7, 17, paint); break;
                case "plus":
                    canvas.drawLine(12, 5, 12, 19, paint); canvas.drawLine(5, 12, 19, 12, paint); break;
                case "check":
                    canvas.drawLine(5, 12, 10, 17, paint); canvas.drawLine(10, 17, 19, 7, paint); break;
                case "right":
                    canvas.drawLine(9, 6, 15, 12, paint); canvas.drawLine(15, 12, 9, 18, paint); break;
                case "down":
                    canvas.drawLine(6, 9, 12, 15, paint); canvas.drawLine(12, 15, 18, 9, paint); break;
                case "resize":
                    canvas.drawLine(8, 19, 19, 8, paint); canvas.drawLine(14, 19, 19, 14, paint); break;
                case "grip":
                    for (int x : new int[] {9, 15}) for (int y : new int[] {6, 12, 18})
                        canvas.drawCircle(x, y, 0.7f, paint); break;
                case "more":
                    for (int y : new int[] {6, 12, 18}) canvas.drawCircle(12, y, 0.8f, paint); break;
            }
            canvas.restore();
        }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static final class TransferRequest {
        final WeakReference<Object> composer;
        final String noteId, baseline, payload;
        final int code;
        boolean processing;
        TransferRequest(Session session, int code, String payload) {
            composer = new WeakReference<>(session.composer);
            noteId = session.key;
            baseline = session.stored;
            this.code = code;
            this.payload = payload;
        }
    }

    // Hooked at the native fragment result entry. Only the two reserved request codes
    // are consumed; Samsung's other onActivityResult paths remain unchanged.
    public static boolean onOutlineFileResult(Object fragment, int request, int result, Intent data) {
        if (request != REQUEST_EXPORT && request != REQUEST_IMPORT) return false;
        try {
            Activity activity = (Activity) call(fragment, "getActivity");
            if (activity == null) return true;
            TransferRequest pending = TRANSFERS.get(activity);
            if (pending == null || pending.code != request) {
                if (result == Activity.RESULT_OK) Toast.makeText(activity, "大纲文件操作已中断，请重试", Toast.LENGTH_SHORT).show();
                return true;
            }
            if (pending.processing) return true;
            if (result != Activity.RESULT_OK || data == null || data.getData() == null) {
                TRANSFERS.remove(activity);
                return true;
            }
            pending.processing = true;
            Uri uri = data.getData();
            new Thread(() -> {
                try {
                    if (request == REQUEST_EXPORT) {
                        byte[] bytes = pending.payload.getBytes(StandardCharsets.UTF_8);
                        try (OutputStream out = activity.getContentResolver().openOutputStream(uri, "wt")) {
                            if (out == null) throw new IllegalStateException("No output stream");
                            out.write(bytes);
                        }
                        activity.runOnUiThread(() -> {
                            if (TRANSFERS.get(activity) == pending) TRANSFERS.remove(activity);
                            if (!activity.isDestroyed()) Toast.makeText(activity, "大纲已导出", Toast.LENGTH_SHORT).show();
                        });
                    } else {
                        OutlineTransfer.Snapshot source;
                        try (InputStream in = activity.getContentResolver().openInputStream(uri)) {
                            if (in == null) throw new IllegalStateException("No input stream");
                            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                            byte[] buffer = new byte[8192];
                            int size;
                            while ((size = in.read(buffer)) != -1) {
                                if (size > OutlineTransfer.MAX_BYTES - bytes.size())
                                    throw new IllegalArgumentException("Backup exceeds 1 MiB");
                                bytes.write(buffer, 0, size);
                            }
                            String json = StandardCharsets.UTF_8.newDecoder()
                                .onMalformedInput(CodingErrorAction.REPORT)
                                .onUnmappableCharacter(CodingErrorAction.REPORT)
                                .decode(ByteBuffer.wrap(bytes.toByteArray())).toString();
                            if (json.startsWith("\uFEFF")) json = json.substring(1);
                            source = PdfToc.looksLikeToc(json) ? PdfToc.decodeSnapshot(json)
                                : OutlineBackupCodec.decode(json);
                        }
                        final OutlineTransfer.Snapshot snapshot = source;
                        activity.runOnUiThread(() -> {
                            if (TRANSFERS.get(activity) == pending) TRANSFERS.remove(activity);
                            try {
                                if (activity.isFinishing() || activity.isDestroyed()) return;
                                Object composer = pending.composer.get();
                                WeakReference<Floating> ref = FLOATING.get(activity);
                                Floating f = ref == null ? null : ref.get();
                                if (composer == null || f == null || f.disposed || f.composer != composer)
                                    throw new IllegalStateException("Editor changed");
                                Session target = f.session;
                                if (target == null) {
                                    target = new Session(composer, null);
                                    if (!pending.noteId.equals(target.key)) throw new IllegalStateException("Note changed");
                                    f.open(target);
                                }
                                target.checkNote();
                                if (!pending.noteId.equals(target.key) || !pending.baseline.equals(target.stored)
                                    || !target.stored.equals(target.prefs.getString(target.key, "[]")) || target.editing >= 0)
                                    throw new IllegalStateException("Outline changed while selecting file");
                                target.previewImport(snapshot);
                            } catch (Exception e) {
                                Log.w(TAG, "Import interrupted", e);
                                Toast.makeText(activity, "笔记或大纲已变化，请重新导入", Toast.LENGTH_SHORT).show();
                            }
                        });
                    }
                } catch (Exception e) {
                    Log.w(TAG, "Outline file operation failed", e);
                    activity.runOnUiThread(() -> {
                        if (TRANSFERS.get(activity) == pending) TRANSFERS.remove(activity);
                        if (!activity.isDestroyed()) Toast.makeText(activity,
                            request == REQUEST_EXPORT ? "导出失败，请检查保存位置" : "不是有效的大纲备份，或文件超过 1 MiB",
                            Toast.LENGTH_LONG).show();
                    });
                }
            }, "SNotePlus-outline-file").start();
        } catch (Exception e) { Log.w(TAG, "Outline file result failed", e); }
        return true;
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
        final View.OnLayoutChangeListener layoutListener;
        final ViewTreeObserver.OnGlobalLayoutListener globalLayoutListener;
        final View.OnAttachStateChangeListener attachListener;
        final SharedPreferences geometry;
        MenuItem menuItem, styledMenuItem;
        boolean styledOpened;
        Session session;
        boolean disposed;
        int preferredWidth, preferredHeight;
        float relativeX, relativeY;
        int currentOrientation;

        Floating(Activity activity, FrameLayout root, View anchor, Object composer) {
            this.activity = activity;
            this.root = root;
            this.anchor = anchor;
            this.composer = composer;
            geometry = activity.getSharedPreferences("snoteplus_outline_panel_v1", Activity.MODE_PRIVATE);
            loadGeometry();
            layoutListener = (v, l, t, r, b, ol, ot, or, ob) -> position();
            attachListener = new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) {}
                @Override public void onViewDetachedFromWindow(View v) { dispose(); }
            };
            root.addOnLayoutChangeListener(layoutListener);
            globalLayoutListener = this::position;
            root.getViewTreeObserver().addOnGlobalLayoutListener(globalLayoutListener);
            anchor.addOnLayoutChangeListener(layoutListener);
            anchor.addOnAttachStateChangeListener(attachListener);
            // The native menu hook is the primary entry. This also covers a toolbar that was
            // already populated before the composer presenter was initialized.
            try {
                Object toolbar = call(activity, "getToolbarOnComposerScreen");
                Object menu = call(toolbar, "getMenu");
                if (menu instanceof Menu) {
                    installMenu(activity, composer, (Menu) menu);
                    menuItem = ((Menu) menu).findItem(TOOLBAR_ID);
                }
            } catch (Exception e) { Log.d(TAG, "Awaiting native menu callback"); }
            Log.i(TAG, "O04 outline controller installed");
        }

        int dp(int v) { return Math.round(v * activity.getResources().getDisplayMetrics().density); }
        boolean dark() { return (activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES; }
        int primary() { return theme(activity, android.R.attr.textColorPrimary, dark() ? 0xffeeeeee : 0xff242424); }
        int secondary() { return theme(activity, android.R.attr.textColorSecondary, dark() ? 0xffb5b5b5 : 0xff666666); }
        int accent() { return theme(activity, android.R.attr.colorAccent, dark() ? 0xffa8c7ff : 0xff3865a4); }
        int surface() { return theme(activity, android.R.attr.colorBackgroundFloating, dark() ? 0xff252525 : 0xfffcfcfc); }
        int divider() { return dark() ? 0xff424242 : 0xffe3e3e3; }
        GradientDrawable background(int color, int stroke, int radius) {
            GradientDrawable d = new GradientDrawable();
            d.setColor(color);
            d.setCornerRadius(dp(radius));
            if (stroke != 0) d.setStroke(dp(1), stroke);
            return d;
        }
        void styleToggle() {
            if (menuItem == null) return;
            boolean opened = session != null;
            if (styledMenuItem == menuItem && styledOpened == opened) return;
            styledMenuItem = menuItem;
            styledOpened = opened;
            menuItem.setIcon(new Glyph(activity, opened ? "outlineOn" : "outline", opened ? accent() : primary()));
            menuItem.setContentDescription(opened ? "关闭笔记大纲" : "打开笔记大纲");
        }
        String geometryKey() { return currentOrientation == Configuration.ORIENTATION_LANDSCAPE ? "land_" : "port_"; }
        void loadGeometry() {
            currentOrientation = activity.getResources().getConfiguration().orientation;
            String k = geometryKey();
            preferredWidth = geometry.getInt(k + "width", 316);
            preferredHeight = geometry.getInt(k + "height", 420);
            relativeX = geometry.getFloat(k + "x", 1f);
            relativeY = geometry.getFloat(k + "y", 0f);
        }
        void saveGeometry() {
            String k = geometryKey();
            geometry.edit().putInt(k + "width", preferredWidth).putInt(k + "height", preferredHeight)
                .putFloat(k + "x", relativeX).putFloat(k + "y", relativeY).apply();
        }
        Rect area() {
            int[] a = new int[2], r = new int[2];
            anchor.getLocationInWindow(a); root.getLocationInWindow(r);
            int top = Math.max(dp(8), a[1] - r[1] + dp(8));
            // Reserve the normal editor toolbars even if the canvas extends beneath them.
            top = Math.max(top, Math.min(dp(96), Math.max(dp(8), root.getHeight() - dp(160))));
            int bottom = root.getHeight() - dp(8);
            Rect visible = new Rect();
            root.getWindowVisibleDisplayFrame(visible);
            int[] screen = new int[2];
            root.getLocationOnScreen(screen);
            if (visible.bottom > screen[1] + top) bottom = Math.min(bottom, visible.bottom - screen[1] - dp(8));
            return new Rect(dp(8), top, Math.max(dp(8), root.getWidth() - dp(8)), Math.max(top, bottom));
        }
        static int clamp(int v, int min, int max) { return Math.max(min, Math.min(max, v)); }
        static float unit(float v) { return Math.max(0f, Math.min(1f, v)); }
        void position() {
            if (disposed || session == null) return;
            if (!anchor.isAttachedToWindow() || !anchor.isShown()) { close(); return; }
            try { session.checkNote(); } catch (Exception e) { close(); return; }
            if (currentOrientation != activity.getResources().getConfiguration().orientation) loadGeometry();
            Rect a = area();
            if (a.width() < dp(160) || a.height() < dp(120)) return;
            int w = clamp(dp(preferredWidth), Math.min(dp(244), a.width()), a.width());
            int h = clamp(dp(preferredHeight), Math.min(dp(220), a.height()), a.height());
            int x = a.left + Math.round(unit(relativeX) * (a.width() - w));
            int y = a.top + Math.round(unit(relativeY) * (a.height() - h));
            applyBounds(x, y, w, h);
        }
        void applyBounds(int x, int y, int w, int h) {
            if (session == null) return;
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) session.panel.getLayoutParams();
            if (lp.width != w || lp.height != h || lp.leftMargin != x || lp.topMargin != y) {
                lp.width = w; lp.height = h; lp.leftMargin = x; lp.topMargin = y;
                session.panel.setLayoutParams(lp);
            }
        }
        void gesture(View handle, boolean resize) {
            handle.setOnTouchListener(new View.OnTouchListener() {
                float downX, downY;
                int left, top, width, height;
                @Override public boolean onTouch(View v, MotionEvent e) {
                    if (session == null) return false;
                    switch (e.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) session.panel.getLayoutParams();
                            downX = e.getRawX(); downY = e.getRawY();
                            left = lp.leftMargin; top = lp.topMargin; width = lp.width; height = lp.height;
                            v.getParent().requestDisallowInterceptTouchEvent(true);
                            return true;
                        case MotionEvent.ACTION_MOVE:
                            Rect a = area();
                            int dx = Math.round(e.getRawX() - downX), dy = Math.round(e.getRawY() - downY);
                            if (a.width() < dp(160) || a.height() < dp(120)) return true;
                            int w = Math.min(width, a.width()), h = Math.min(height, a.height());
                            int x = clamp(left, a.left, a.right - w), y = clamp(top, a.top, a.bottom - h);
                            if (resize) {
                                w = clamp(width + dx, Math.min(dp(244), a.right - x), a.right - x);
                                h = clamp(height + dy, Math.min(dp(220), a.bottom - y), a.bottom - y);
                                preferredWidth = Math.round(w / activity.getResources().getDisplayMetrics().density);
                                preferredHeight = Math.round(h / activity.getResources().getDisplayMetrics().density);
                            } else {
                                x = clamp(left + dx, a.left, a.right - w);
                                y = clamp(top + dy, a.top, a.bottom - h);
                            }
                            relativeX = a.width() == w ? 0f : unit((x - a.left) / (float) (a.width() - w));
                            relativeY = a.height() == h ? 0f : unit((y - a.top) / (float) (a.height() - h));
                            applyBounds(x, y, w, h);
                            return true;
                        case MotionEvent.ACTION_UP:
                        case MotionEvent.ACTION_CANCEL:
                            v.getParent().requestDisallowInterceptTouchEvent(false);
                            saveGeometry();
                            return true;
                    }
                    return true;
                }
            });
        }
        void open(Session next) throws Exception {
            next.checkNote();
            next.read();
            close();
            next.buildPanel(this);
            session = next;
            root.addView(next.panel, new FrameLayout.LayoutParams(dp(preferredWidth), dp(preferredHeight), Gravity.TOP | Gravity.LEFT));
            styleToggle();
            position();
            Log.i(TAG, "O04 outline opened");
        }
        void requestClose() {
            if (session == null || session.finishEdit()) close();
        }
        void close() {
            Session old = session;
            if (old != null) old.disableLinkTap();
            if (old != null) old.cancelEdit(false);
            session = null;
            if (old != null && old.panel != null) root.removeView(old.panel);
            styleToggle();
        }
        void dispose() {
            if (disposed) return;
            disposed = true;
            close();
            anchor.removeOnAttachStateChangeListener(attachListener);
            anchor.removeOnLayoutChangeListener(layoutListener);
            root.removeOnLayoutChangeListener(layoutListener);
            if (root.getViewTreeObserver().isAlive()) root.getViewTreeObserver().removeOnGlobalLayoutListener(globalLayoutListener);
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

    private static Object callWithRect(Object object, String method, RectF arg) throws Exception {
        return object.getClass().getMethod(method, RectF.class).invoke(object, arg);
    }

    private static final class Session implements NoteNavigator.Host {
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
        ImageButton addButton;
        int currentPage = -1;
        Floating owner;
        int editing = -1;
        String draft = "";
        boolean requestEditFocus;
        Object editToken;
        EditText activeInput;
        View dragHighlight;
        long lastScroll;
        PopupMenu activePopup;
        AlertDialog confirmation;
        View linkTapOverlay;
        boolean linkTapActive;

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
            key = resolveNoteId();
            if (activity == null || activity.isFinishing() || key == null || key.trim().isEmpty())
                throw new IllegalStateException("No saved note UUID");
            prefs = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
        }

        String resolveNoteId() throws Exception {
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

        @Override public Activity activity() { return activity; }

        @Override public View anchorView() {
            try { return owner != null ? owner.anchor : (View) call(composer, "getView"); }
            catch (Exception e) { return null; }
        }

        @Override public String noteId() { return key; }
        @Override public OutlineTree outlineTree() { return tree; }

        @Override public int pageNumber(String id) {
            try {
                int page = index(id);
                return page < 0 ? -1 : page + 1;
            } catch (Exception e) { return -1; }
        }

        @Override public int pageCount() {
            try { return pageCount(manager()); } catch (Exception e) { return -1; }
        }

        @Override public String pageId(int i) {
            try { return pageId(manager(), i); } catch (Exception e) { return null; }
        }

        @Override public String currentPageId() {
            try {
                int page = (Integer) call(composer, "getCurrentPageIndex");
                return pageId(manager(), page);
            } catch (Exception e) { return null; }
        }

        @Override public List<NoteNavigator.KnownNote> knownNotes() {
            LinkedHashMap<String, OutlineTree> trees = new LinkedHashMap<>();
            for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
                String id = entry.getKey();
                if (id == null || id.startsWith("links:") || id.startsWith("transfer.")) continue;
                Object value = entry.getValue();
                if (!(value instanceof String)) continue;
                try { trees.put(id, decodeStored((String) value)); }
                catch (Exception ignored) { Log.d(TAG, "Skip malformed outline store"); }
            }
            if (tree != null) trees.put(key, tree);
            ArrayList<NoteNavigator.KnownNote> result = new ArrayList<>();
            NoteNavigator.KnownNote current = null;
            for (Map.Entry<String, OutlineTree> entry : trees.entrySet()) {
                NoteNavigator.KnownNote note = new NoteNavigator.KnownNote(entry.getKey(),
                    NoteNavigator.labelForNote(entry.getValue(), entry.getKey()), entry.getValue());
                if (entry.getKey().equals(key)) current = note;
                else result.add(note);
            }
            if (current != null) result.add(0, current);
            return result;
        }

        SharedPreferences navigationPrefs() {
            return activity.getSharedPreferences(NAV_PREFS, Activity.MODE_PRIVATE);
        }

        @Override public NavigationLinkIndex links() {
            String raw = prefs.getString("links:" + key, null);
            if (raw == null) return NavigationLinkIndex.empty();
            try { return NavigationCodec.decodeLinks(raw); }
            catch (Exception e) {
                Log.w(TAG, "Ignoring malformed link store");
                return NavigationLinkIndex.empty();
            }
        }

        @Override public void saveLinks(NavigationLinkIndex index) throws Exception {
            checkNote();
            if (!prefs.edit().putString("links:" + key, NavigationCodec.encodeLinks(index.all())).commit())
                throw new IllegalStateException("Saving links failed");
        }

        @Override public LinkDirectory allLinks() {
            LinkedHashMap<String, NavigationLink> all = new LinkedHashMap<>();
            for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
                if (!entry.getKey().startsWith("links:") || !(entry.getValue() instanceof String)) continue;
                try {
                    for (NavigationLink link : NavigationCodec.decodeLinks((String) entry.getValue()).all())
                        all.put(link.id, link);
                } catch (Exception e) { Log.w(TAG, "Ignoring malformed link store"); }
            }
            return new LinkDirectory(all.values());
        }

        @Override public NavigationHistory history() {
            String raw = navigationPrefs().getString(HISTORY_KEY, null);
            if (raw == null) return NavigationHistory.empty();
            try { return NavigationCodec.decodeHistory(raw); }
            catch (Exception e) {
                Log.w(TAG, "Ignoring malformed jump history");
                return NavigationHistory.empty();
            }
        }

        @Override public void saveHistory(NavigationHistory history) throws Exception {
            if (!navigationPrefs().edit().putString(HISTORY_KEY, NavigationCodec.encodeHistory(history)).commit())
                throw new IllegalStateException("Saving history failed");
        }

        void saveHistoryQuietly(NavigationHistory history) {
            try { saveHistory(history); }
            catch (Exception e) { Log.w(TAG, "History save failed", e); }
        }

        String historyLabel(String label) {
            if (label == null) return "";
            String value = label.trim();
            return value.length() > NavigationHistory.MAX_LABEL_LENGTH
                ? value.substring(0, NavigationHistory.MAX_LABEL_LENGTH) : value;
        }

        NavigationHistory withHistoryTarget(String targetNote, String targetPage, boolean hasPoint,
                float x, float y, String label) {
            NavigationHistory next = history();
            try {
                int page = (Integer) call(composer, "getCurrentPageIndex");
                String current = pageId(manager(), page);
                next = next.visit(new NavigationHistory.Entry(key, current, "跳转前", 0f, 0f, false));
            } catch (Exception e) { Log.d(TAG, "Current page unavailable for history"); }
            boolean point = hasPoint && !Float.isNaN(x) && !Float.isNaN(y)
                && x >= 0f && x <= 1f && y >= 0f && y <= 1f;
            if (targetPage != null && !targetPage.isEmpty()) {
                next = next.visit(new NavigationHistory.Entry(targetNote, targetPage, historyLabel(label),
                    point ? x : 0f, point ? y : 0f, point));
            }
            return next;
        }

        @Override public boolean navigate(String targetNote, String targetPage, boolean hasPoint,
                float x, float y, String label, boolean recordHistory) {
            try {
                if (targetNote == null || targetNote.trim().isEmpty()) {
                    toast("无效的笔记目标");
                    return false;
                }
                checkNote();
                NavigationHistory nextHistory = recordHistory
                    ? withHistoryTarget(targetNote, targetPage, hasPoint, x, y, label) : null;
                if (targetNote.equals(key)) {
                    if (targetPage == null || targetPage.isEmpty()) {
                        toast("目标页面已经删除");
                        return false;
                    }
                    int page = index(targetPage);
                    if (page < 0) {
                        toast("目标页面已经删除");
                        return false;
                    }
                    if (!jumpToPage(page, hasPoint, x, y)) return false;
                    if (nextHistory != null) saveHistoryQuietly(nextHistory);
                    return true;
                }
                if (!openOtherNote(targetNote, targetPage, hasPoint, x, y, label)) return false;
                if (nextHistory != null) saveHistoryQuietly(nextHistory);
                return true;
            } catch (Exception e) {
                Log.w(TAG, "Navigation failed", e);
                toast("跳转失败，请重试");
                return false;
            }
        }

        boolean jumpToPage(int page, boolean hasPoint, float x, float y) throws Exception {
            // Same page navigation path as the native thumbnail click, without hiding the list.
            call(call(composer, "getObjectManager"), "clearSelectObject");
            Object scroll = call(call(composer, "getComposerControllerManager"), "getScrollController");
            callInt(scroll, "goToPage", page);
            selectedPageId = null;
            currentPage = page;
            updateAddLabel();
            refresh();
            if (hasPoint && !Float.isNaN(x) && !Float.isNaN(y) && x >= 0f && x <= 1f && y >= 0f && y <= 1f)
                postScroll(page, x, y);
            return true;
        }

        void postScroll(final int page, final float x, final float y) {
            final View anchorView = anchorView();
            if (anchorView == null) return;
            anchorView.postDelayed(() -> {
                try {
                    Object doc = call(composer, "getDoc");
                    Object spenPage = callInt(doc, "getPage", page);
                    Object offset = call(spenPage, "getOffset");
                    int ox = ((Number) field(offset, "x")).intValue();
                    int oy = ((Number) field(offset, "y")).intValue();
                    int width = ((Number) call(spenPage, "getWidth")).intValue();
                    int height = ((Number) call(spenPage, "getHeight")).intValue();
                    if (width <= 0 || height <= 0) throw new IllegalStateException("Invalid page size");
                    float cx = ox + x * width;
                    float cy = oy + y * height;
                    float radius = dp(28);
                    RectF target = new RectF(cx - radius, cy - radius, cx + radius, cy + radius);
                    Object objectManager = call(composer, "getObjectManager");
                    Object zoom = call(objectManager, "getNoteZoomScroller");
                    callWithRect(zoom, "scrollToContentRect", target);
                } catch (Exception e) {
                    Log.w(TAG, "Precise scroll unavailable", e);
                    if (!activity.isFinishing() && !activity.isDestroyed())
                        toast("已跳转到目标页，但精确位置不可用");
                }
            }, 450);
        }

        boolean openOtherNote(String targetNote, String targetPage, boolean hasPoint,
                float x, float y, String label) {
            SharedPreferences nav = navigationPrefs();
            try {
                if (targetPage != null && !targetPage.isEmpty()) {
                    LinkedHashMap<String, Object> pending = new LinkedHashMap<>();
                    pending.put("noteId", targetNote);
                    pending.put("pageId", targetPage);
                    pending.put("hasPoint", hasPoint);
                    pending.put("x", x);
                    pending.put("y", y);
                    pending.put("label", historyLabel(label));
                    pending.put("expiresAt", System.currentTimeMillis() + PENDING_TTL_MS);
                    nav.edit().putString(PENDING_KEY, JsonLite.stringify(pending)).commit();
                } else {
                    nav.edit().remove(PENDING_KEY).commit();
                }
                Uri uri = Uri.parse("applink://com.samsung.android.app.notes/SelectNote?noteId="
                    + Uri.encode(targetNote));
                Intent intent = new Intent(Intent.ACTION_VIEW, uri);
                intent.setPackage(activity.getPackageName());
                activity.startActivity(intent);
                return true;
            } catch (Exception e) {
                Log.w(TAG, "Cross-note launch failed", e);
                if (targetPage != null && !targetPage.isEmpty()) nav.edit().remove(PENDING_KEY).commit();
                toast("无法打开目标笔记");
                return false;
            }
        }

        void consumePendingTargetIfAny() {
            SharedPreferences nav = navigationPrefs();
            String raw = nav.getString(PENDING_KEY, null);
            if (raw == null) return;
            try {
                Map<String, Object> root = JsonLite.object(JsonLite.parse(raw));
                if (!key.equals(JsonLite.string(root, "noteId"))) return;
                long expires = JsonLite.integer(root, "expiresAt");
                nav.edit().remove(PENDING_KEY).commit();
                if (System.currentTimeMillis() > expires) return;
                String pageId = JsonLite.string(root, "pageId");
                Object pointValue = root.get("hasPoint");
                boolean hasPoint = pointValue instanceof Boolean && (Boolean) pointValue;
                float x = JsonLite.number(root, "x");
                float y = JsonLite.number(root, "y");
                String label = JsonLite.string(root, "label");
                if (navigate(key, pageId, hasPoint, x, y, label, false)) {
                    if (!activity.isFinishing() && !activity.isDestroyed())
                        Toast.makeText(activity, "已跳转到链接目标", Toast.LENGTH_SHORT).show();
                }
            } catch (Exception e) {
                Log.w(TAG, "Ignoring invalid pending target", e);
                nav.edit().remove(PENDING_KEY).commit();
            }
        }

        @Override public boolean linkTapMode() { return linkTapActive; }

        @Override public void setLinkTapMode(boolean active) {
            if (active) enableLinkTap(); else disableLinkTap();
        }

        void toggleLinkTap() {
            if (linkTapActive) disableLinkTap(); else enableLinkTap();
        }

        void enableLinkTap() {
            try {
                if (linkTapOverlay != null) return;
                checkNote();
                View content = activity.findViewById(android.R.id.content);
                View editor = anchorView();
                if (!(content instanceof FrameLayout) || editor == null || !editor.isAttachedToWindow()
                        || editor.getWidth() <= 0 || editor.getHeight() <= 0) {
                    toast("请等待编辑器加载完成");
                    return;
                }
                int[] editorLocation = new int[2], contentLocation = new int[2];
                editor.getLocationInWindow(editorLocation);
                content.getLocationInWindow(contentLocation);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(editor.getWidth(), editor.getHeight());
                lp.leftMargin = editorLocation[0] - contentLocation[0];
                lp.topMargin = editorLocation[1] - contentLocation[1];
                final TextView overlay = new TextView(activity);
                overlay.setText("链接跳转模式\n点击手写链接；从大纲面板的 ⋮ 菜单关闭");
                overlay.setTextSize(12);
                overlay.setTextColor(0xdd0b3d66);
                overlay.setGravity(Gravity.TOP | Gravity.END);
                overlay.setPadding(dp(10), dp(48), dp(10), dp(10));
                overlay.setBackgroundColor(0x2600a8ff);
                overlay.setElevation(dp(7));
                overlay.setContentDescription("链接跳转模式已开启，点击手写链接跳转");
                final float[] down = new float[2];
                final int slop = ViewConfiguration.get(activity).getScaledTouchSlop();
                overlay.setOnTouchListener((v, event) -> {
                    switch (event.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            down[0] = event.getX();
                            down[1] = event.getY();
                            return true;
                        case MotionEvent.ACTION_UP:
                            if (Math.abs(event.getX() - down[0]) <= slop
                                    && Math.abs(event.getY() - down[1]) <= slop)
                                handleLinkTapAt(event.getX(), event.getY());
                            return true;
                        default:
                            return true;
                    }
                });
                ((FrameLayout) content).addView(overlay, lp);
                linkTapOverlay = overlay;
                linkTapActive = true;
                toast("链接点击模式已开启：点击手写链接；从 ⋮ 菜单关闭");
            } catch (Exception e) {
                Log.w(TAG, "Link tap mode unavailable", e);
                toast("无法开启链接点击模式");
            }
        }

        void disableLinkTap() {
            linkTapActive = false;
            View overlay = linkTapOverlay;
            linkTapOverlay = null;
            if (overlay != null && overlay.getParent() instanceof ViewGroup)
                ((ViewGroup) overlay.getParent()).removeView(overlay);
        }

        void handleLinkTapAt(float x, float y) {
            try {
                checkNote();
                Object objectManager = call(composer, "getObjectManager");
                Object zoom = call(objectManager, "getNoteZoomScroller");
                PointF viewPoint = new PointF(x, y);
                Object converted = zoom.getClass()
                    .getMethod("convertViewPointIntoContentPoint", PointF.class).invoke(zoom, viewPoint);
                if (!(converted instanceof PointF)) throw new IllegalStateException("No content point");
                PointF contentPoint = (PointF) converted;
                int page;
                try {
                    page = ((Number) objectManager.getClass()
                        .getMethod("getPageIndexByXY", float.class, float.class)
                        .invoke(objectManager, contentPoint.x, contentPoint.y)).intValue();
                } catch (Exception ignored) {
                    page = (Integer) call(composer, "getCurrentPageIndex");
                }
                if (page < 0) {
                    toast("未找到手写链接");
                    return;
                }
                Object doc = call(composer, "getDoc");
                Object spenPage = callInt(doc, "getPage", page);
                Object offset = call(spenPage, "getOffset");
                int ox = ((Number) field(offset, "x")).intValue();
                int oy = ((Number) field(offset, "y")).intValue();
                int width = ((Number) call(spenPage, "getWidth")).intValue();
                int height = ((Number) call(spenPage, "getHeight")).intValue();
                if (width <= 0 || height <= 0) throw new IllegalStateException("Invalid page size");
                float nx = (contentPoint.x - ox) / width;
                float ny = (contentPoint.y - oy) / height;
                if (nx < 0f || nx > 1f || ny < 0f || ny > 1f) {
                    toast("这里没有可点击的链接");
                    return;
                }
                String pageId = pageId(manager(), page);
                NavigationLink link = links().findAt(pageId, nx, ny);
                if (link == null) {
                    toast("这里没有手写链接");
                    return;
                }
                disableLinkTap();
                navigate(link.targetNoteId, link.targetPageId, true, link.targetX, link.targetY,
                    link.sourceLabel(), true);
            } catch (Exception e) {
                Log.w(TAG, "Link tap failed", e);
                toast("链接点击失败，请重试");
            }
        }

        void appendHandwriting(String title, String pageId, OutlineTree.Region region) throws Exception {
            if (!finishEdit()) return;
            checkNote();
            if (index(pageId) < 0) throw new IllegalArgumentException("Handwriting page no longer exists");
            OutlineTree next = tree.add(-1, title, pageId, region);
            save(next);
            refresh();
            int position = next.size() - 1;
            int visibleIndex = visible == null ? -1 : visible.indexOf(position);
            if (list != null && visibleIndex >= 0) list.setSelection(visibleIndex);
            toast("已添加手写大纲标题，长按可重命名");
        }

        @Override public void replaceOutline(OutlineTree next) throws Exception {
            if (!finishEdit()) throw new IllegalStateException("Outline edit in progress");
            checkNote();
            changed(next);
        }

        void checkNote() throws Exception {
            if (activity.isFinishing() || activity.isDestroyed() || !key.equals(resolveNoteId())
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
            tree = decodeStored(stored);
        }

        static OutlineTree decodeStored(String value) throws Exception {
            JSONArray array = new JSONArray(value);
            ArrayList<OutlineTree.Entry> decoded = new ArrayList<>();
            for (int i = 0; i < array.length(); i++) {
                JSONObject e = array.getJSONObject(i);
                // O01 entries lack level and collapsed. Read as expanded roots.
                int level = e.has("level") ? e.getInt("level") : 0;
                boolean collapsed = e.has("collapsed") && e.getBoolean("collapsed");
                OutlineTree.Region region = null;
                if (e.has("anchor")) {
                    JSONObject anchor = e.getJSONObject("anchor");
                    region = new OutlineTree.Region((float) anchor.getDouble("left"),
                        (float) anchor.getDouble("top"), (float) anchor.getDouble("right"),
                        (float) anchor.getDouble("bottom"));
                }
                decoded.add(new OutlineTree.Entry(e.getString("title"), e.getString("pageId"), level,
                    collapsed, region));
            }
            return new OutlineTree(decoded);
        }

        void save(OutlineTree next) throws Exception { persist(next, false, false); }

        String undoKey() { return "transfer.undo:" + key; }
        String undoExpectedKey() { return "transfer.expected:" + key; }

        boolean canUndoImport() {
            return prefs.contains(undoKey()) && stored.equals(prefs.getString(undoExpectedKey(), null))
                && stored.equals(prefs.getString(key, "[]"));
        }

        void persist(OutlineTree next, boolean keepUndo, boolean clearUndo) throws Exception {
            checkNote();
            if (!stored.equals(prefs.getString(key, "[]")))
                throw new IllegalStateException("Outline changed in another editor");
            JSONArray array = new JSONArray();
            for (int i = 0; i < next.size(); i++) {
                OutlineTree.Entry e = next.get(i);
                JSONObject item = new JSONObject().put("title", e.title).put("pageId", e.pageId)
                    .put("level", e.level).put("collapsed", e.collapsed);
                if (e.region != null) item.put("anchor", new JSONObject().put("left", e.region.left)
                    .put("top", e.region.top).put("right", e.region.right).put("bottom", e.region.bottom));
                array.put(item);
            }
            String encoded = array.toString();
            SharedPreferences.Editor editor = prefs.edit().putString(key, encoded);
            if (keepUndo) editor.putString(undoKey(), stored).putString(undoExpectedKey(), encoded);
            else if (clearUndo || !stored.equals(encoded)) editor.remove(undoKey()).remove(undoExpectedKey());
            if (!editor.commit()) throw new IllegalStateException("Saving outline failed");
            tree = next;
            stored = encoded;
        }

        int dp(int value) {
            return Math.round(value * activity.getResources().getDisplayMetrics().density);
        }

        void refresh() {
            if (tree != null) visible = tree.visible();
            if (adapter != null) adapter.notifyDataSetChanged();
            if (heading != null) heading.setText("大纲");
            updateAddLabel();
        }

        void changed(OutlineTree next) throws Exception {
            save(next);
            refresh();
        }

        void show() throws Exception {
            floating(composer).open(this);
        }

        ImageButton icon(String kind, String description, Runnable action) {
            ImageButton button = new ImageButton(activity);
            button.setImageDrawable(new Glyph(activity, kind, owner.primary()));
            button.setScaleType(ImageView.ScaleType.CENTER);
            button.setContentDescription(description);
            button.setTooltipText(description);
            ripple(button);
            if (action != null) button.setOnClickListener(v -> action.run());
            return button;
        }

        void line(LinearLayout container) {
            View line = new View(activity);
            line.setBackgroundColor(owner.divider());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(1));
            lp.setMargins(dp(12), 0, dp(12), 0);
            container.addView(line, lp);
        }

        void buildPanel(Floating floating) {
            owner = floating;
            try { currentPage = (Integer) call(composer, "getCurrentPageIndex"); } catch (Exception ignored) {}
            refresh();
            panel = new LinearLayout(activity);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setClickable(true);
            panel.setElevation(dp(8));
            panel.setBackground(owner.background(owner.surface(), owner.divider(), 18));
            panel.setClipToOutline(true);
            LinearLayout header = new LinearLayout(activity);
            header.setGravity(Gravity.CENTER_VERTICAL);
            heading = new TextView(activity);
            heading.setTextColor(owner.primary());
            heading.setTextSize(17);
            heading.setTypeface(null, Typeface.BOLD);
            heading.setPadding(dp(2), 0, 0, 0);
            heading.setGravity(Gravity.CENTER_VERTICAL);
            heading.setContentDescription("大纲，拖动此处移动面板");
            ImageButton handle = icon("grip", "拖动大纲面板", null);
            header.addView(handle, new LinearLayout.LayoutParams(dp(40), dp(48)));
            owner.gesture(handle, false);
            header.addView(heading, new LinearLayout.LayoutParams(0, dp(50), 1));
            owner.gesture(heading, false);
            addButton = icon("plus", "添加当前页标题", () -> edit(-1, -1));
            header.addView(addButton, new LinearLayout.LayoutParams(dp(48), dp(48)));
            ImageButton transfer = icon("more", "大纲、导航与备份菜单", null);
            transfer.setOnClickListener(v -> transferMenu(transfer));
            header.addView(transfer, new LinearLayout.LayoutParams(dp(48), dp(48)));
            header.addView(icon("close", "关闭大纲", owner::requestClose), new LinearLayout.LayoutParams(dp(48), dp(48)));
            panel.addView(header);
            line(panel);

            list = new ListView(activity);
            list.setDividerHeight(0);
            list.setPadding(dp(4), dp(4), dp(4), dp(4));
            list.setClipToPadding(false);
            list.setItemsCanFocus(true);
            list.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            adapter = new BaseAdapter() {
                @Override public int getCount() { return visible.size(); }
                @Override public Object getItem(int pos) { return tree.get(visible.get(pos)); }
                @Override public long getItemId(int pos) { return visible.get(pos); }
                @Override public View getView(int pos, View recycled, ViewGroup parent) {
                    int i = visible.get(pos);
                    if (editing == i && recycled != null && recycled.getTag() == editToken) return recycled;
                    return makeRow(i);
                }
            };
            list.setAdapter(adapter);
            installDrag();
            TextView empty = new TextView(activity);
            empty.setText("暂无大纲，点击 ＋ 添加标题");
            empty.setTextColor(owner.secondary());
            empty.setTextSize(14);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(12), dp(12), dp(12), dp(12));
            FrameLayout frame = new FrameLayout(activity);
            frame.addView(list, new FrameLayout.LayoutParams(-1, -1));
            frame.addView(empty, new FrameLayout.LayoutParams(-1, -1));
            list.setEmptyView(empty);
            panel.addView(frame, new LinearLayout.LayoutParams(-1, 0, 1));
            line(panel);
            LinearLayout footer = new LinearLayout(activity);
            footer.setGravity(Gravity.CENTER_VERTICAL);
            addControl = new TextView(activity);
            addControl.setTextSize(14);
            addControl.setTextColor(owner.secondary());
            addControl.setGravity(Gravity.CENTER_VERTICAL);
            addControl.setPadding(dp(16), 0, dp(8), 0);
            footer.addView(addControl, new LinearLayout.LayoutParams(0, dp(48), 1));
            ImageButton size = icon("resize", "拖动调整大纲面板大小", null);
            footer.addView(size, new LinearLayout.LayoutParams(dp(48), dp(48)));
            owner.gesture(size, true);
            panel.addView(footer);
            updateAddLabel();
            refresh();
        }

        OutlineTransfer.Pages pages() {
            return new OutlineTransfer.Pages() {
                public int count() throws Exception { return pageCount(manager()); }
                public int index(String id) throws Exception { return Session.this.index(id); }
                public String id(int i) throws Exception { return pageId(manager(), i); }
            };
        }

        void transferMenu(View anchorView) {
            if (!finishEdit()) return;
            PopupMenu menu = new PopupMenu(activity, anchorView);
            activePopup = menu;
            ArrayList<Runnable> actions = new ArrayList<>();
            addAction(menu, actions, "目录与搜索", () -> NoteNavigator.showDirectory(this));
            addAction(menu, actions, "链接与反向链接", () -> NoteNavigator.showLinks(this));
            if (history().canGoBack())
                addAction(menu, actions, "返回上一位置", () -> NoteNavigator.goBack(this));
            addAction(menu, actions, "跳转历史", () -> NoteNavigator.showHistory(this));
            addAction(menu, actions, "知识图谱", () -> NoteNavigator.showGraph(this));
            addAction(menu, actions, "批量编辑大纲", () -> NoteNavigator.showBulk(this));
            addAction(menu, actions, linkTapActive ? "关闭链接点击模式" : "开启链接点击模式", this::toggleLinkTap);
            addAction(menu, actions, "导出大纲备份", () -> startTransfer(false, false));
            addAction(menu, actions, "导出 Markdown", () -> startTransfer(false, true));
            addAction(menu, actions, "导入目录（大纲备份 / PDF 提取）", () -> startTransfer(true, false));
            if (canUndoImport()) addAction(menu, actions, "撤销上次导入", this::undoImport);
            menu.setOnMenuItemClickListener(item -> { actions.get(item.getItemId()).run(); return true; });
            menu.setOnDismissListener(ignored -> { if (activePopup == menu) activePopup = null; });
            menu.show();
        }

        void startTransfer(boolean importing, boolean markdown) {
            try {
                if (!finishEdit()) return;
                checkNote();
                if (!stored.equals(prefs.getString(key, "[]"))) throw new IllegalStateException("Outline changed");
                if (TRANSFERS.containsKey(activity)) { toast("请完成当前文件操作"); return; }
                String payload = null;
                int request = importing ? REQUEST_IMPORT : REQUEST_EXPORT;
                Intent intent = new Intent(importing ? Intent.ACTION_OPEN_DOCUMENT : Intent.ACTION_CREATE_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                if (importing) {
                    // File managers may expose JSON as application/octet-stream or text/plain.
                    intent.setType("*/*");
                } else {
                    OutlineTransfer.Snapshot data = OutlineTransfer.capture(key, tree, pages());
                    payload = markdown ? OutlineTransfer.markdown(data) : OutlineBackupCodec.encode(data);
                    if (payload.getBytes(StandardCharsets.UTF_8).length > OutlineTransfer.MAX_BYTES)
                        throw new IllegalArgumentException("Backup too large");
                    String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
                    intent.setType(markdown ? "text/markdown" : "application/json");
                    intent.putExtra(Intent.EXTRA_TITLE, "SNotePlus-outline-" + stamp + (markdown ? ".md" : ".json"));
                }
                TRANSFERS.put(activity, new TransferRequest(this, request, payload));
                try { activity.startActivityForResult(intent, request); }
                catch (Exception e) { TRANSFERS.remove(activity); throw e; }
            } catch (Exception e) { error(e); }
        }

        boolean sameMapping(OutlineTransfer.Mapped a, OutlineTransfer.Mapped b) {
            if (a.missing != b.missing || a.sameNote != b.sameNote || a.tree.size() != b.tree.size()) return false;
            for (int i = 0; i < a.tree.size(); i++)
                if (!a.tree.get(i).pageId.equals(b.tree.get(i).pageId)) return false;
            return true;
        }

        void previewImport(OutlineTransfer.Snapshot source) throws Exception {
            checkNote();
            OutlineTransfer.Mapped preview = OutlineTransfer.map(source, key, pages());
            String baseline = stored;
            String message = "备份 " + source.tree.size() + " 项，当前大纲 " + tree.size() + " 项。\n";
            message += preview.sameNote ? "同一本笔记：按页面 ID 恢复。" :
                "不同笔记：将按备份页码匹配，内容不同可能导致标题指向错误页面。";
            if (source.noteId.startsWith("pdf-toc:"))
                message += "\nPDF 目录：仅按页码匹配，不读取 PDF 正文。";
            if (preview.missing > 0) message += "\n" + preview.missing + " 项找不到对应页面，将保留标题并标记失效。";
            if (tree.size() > 0) message += "\n替换或追加前将保留一次撤销记录。";
            if (tree.size() + preview.tree.size() > OutlineTree.MAX_ENTRIES) message += "\n追加后超过 500 项，仅可替换。";
            else if (tree.size() > 0) message += "\n追加会保留全部已有标题，也可能产生重复标题。";
            AlertDialog.Builder builder = new AlertDialog.Builder(activity).setTitle("导入大纲")
                .setMessage(message).setNegativeButton("取消", null)
                .setPositiveButton(tree.size() == 0 ? "导入" : "替换", (d, w) ->
                    applyImport(source, preview, baseline, false));
            if (tree.size() > 0 && tree.size() + preview.tree.size() <= OutlineTree.MAX_ENTRIES)
                builder.setNeutralButton("追加", (d, w) -> applyImport(source, preview, baseline, true));
            confirmation = builder.create();
            confirmation.show();
        }

        void applyImport(OutlineTransfer.Snapshot source, OutlineTransfer.Mapped preview, String baseline, boolean append) {
            try {
                checkNote();
                if (!baseline.equals(stored) || !baseline.equals(prefs.getString(key, "[]")))
                    throw new IllegalStateException("Outline changed after preview");
                OutlineTransfer.Mapped mapped = OutlineTransfer.map(source, key, pages());
                if (!sameMapping(preview, mapped)) { toast("页面已变化，请重新导入"); return; }
                OutlineTree next = append ? OutlineTransfer.append(tree, mapped.tree) : mapped.tree;
                persist(next, true, false);
                refresh();
                toast("已导入 " + mapped.tree.size() + " 项大纲");
            } catch (Exception e) { error(e); }
        }

        void undoImport() {
            if (!canUndoImport()) { toast("导入后大纲已变化，无法撤销"); return; }
            confirmation = new AlertDialog.Builder(activity).setTitle("撤销上次导入")
                .setMessage("恢复导入前的大纲，不会修改笔记页面。")
                .setNegativeButton("取消", null).setPositiveButton("恢复", (d, w) -> {
                    try {
                        if (!canUndoImport()) throw new IllegalStateException("Outline changed");
                        OutlineTree previous = decodeStored(prefs.getString(undoKey(), "[]"));
                        persist(previous, false, true);
                        refresh();
                        toast("已恢复导入前的大纲");
                    } catch (Exception e) { error(e); }
                }).create();
            confirmation.show();
        }

        void updateAddLabel() {
            int target = currentPage;
            if (selectedPageId != null) {
                try { target = index(selectedPageId); } catch (Exception ignored) { target = -1; }
            }
            if (addControl != null) addControl.setText((selectedPageId == null ? "当前页 " : "选中页 ") +
                (target < 0 ? "—" : String.valueOf(target + 1)) + "  ·  " + tree.size() + " 项");
            if (addButton != null) {
                String label = selectedPageId == null ? "添加当前页标题" : "添加选中页标题";
                addButton.setContentDescription(label); addButton.setTooltipText(label);
            }
        }

        void updateCurrentPage(int page) {
            if (currentPage == page) return;
            currentPage = page;
            updateAddLabel();
            if (editing < 0 && adapter != null) adapter.notifyDataSetChanged();
        }

        View makeRow(int i) {
            OutlineTree.Entry entry = tree.get(i);
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(50));
            // Keep the title usable at deeper levels even on a narrow resized panel.
            int width = owner.session == this && panel.getWidth() > 0 ? panel.getWidth() : dp(owner.preferredWidth);
            int indent = Math.min(dp(entry.level * 13), Math.max(0, width - dp(236)));
            row.setPadding(dp(4) + indent, dp(2), dp(2), dp(2));
            ripple(row);
            if (tree.hasChildren(i)) {
                ImageButton arrow = icon(entry.collapsed ? "right" : "down",
                    entry.collapsed ? "展开 " + entry.title : "折叠 " + entry.title, () -> {
                    if (!finishEdit()) return;
                    try { changed(tree.toggle(i)); } catch (Exception e) { error(e); }
                });
                row.addView(arrow, new LinearLayout.LayoutParams(dp(36), dp(44)));
            } else {
                View space = new View(activity);
                row.addView(space, new LinearLayout.LayoutParams(dp(36), dp(44)));
            }
            if (editing == i) {
                row.setTag(editToken);
                EditText input = new EditText(activity);
                activeInput = input;
                input.setTextColor(owner.primary());
                input.setTextSize(15);
                input.setSingleLine(true);
                input.setImeOptions(EditorInfo.IME_ACTION_DONE);
                input.setSelectAllOnFocus(true);
                input.setText(draft);
                input.setPadding(dp(4), 0, dp(4), 0);
                final Object token = editToken;
                input.addTextChangedListener(new TextWatcher() {
                    public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                    public void onTextChanged(CharSequence s, int start, int before, int count) {
                        if (editing == i && editToken == token) draft = s.toString();
                    }
                    public void afterTextChanged(Editable e) {}
                });
                input.setOnEditorActionListener((v, action, event) -> {
                    if (action == EditorInfo.IME_ACTION_DONE || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
                        finishEdit(); return true;
                    }
                    return false;
                });
                row.addView(input, new LinearLayout.LayoutParams(0, dp(46), 1));
                row.addView(icon("check", "保存标题", () -> finishEdit()), new LinearLayout.LayoutParams(dp(44), dp(44)));
                row.addView(icon("close", "取消重命名", () -> cancelEdit(true)), new LinearLayout.LayoutParams(dp(40), dp(44)));
                if (requestEditFocus) input.post(() -> {
                    if (editing != i || editToken != token || !input.isAttachedToWindow() || !requestEditFocus || !input.isShown()) return;
                    requestEditFocus = false;
                    activeInput = input;
                    input.requestFocus();
                    input.selectAll();
                    InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
                });
                return row;
            }

            TextView title = new TextView(activity);
            title.setText(entry.title);
            int page = -1;
            try { page = index(entry.pageId); } catch (Exception ignored) {}
            boolean current = page >= 0 && page == currentPage;
            title.setTextColor(current ? owner.accent() : owner.primary());
            title.setTextSize(15);
            if (entry.level == 0) title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setGravity(Gravity.CENTER_VERTICAL);
            title.setOnClickListener(v -> jump(i));
            title.setOnLongClickListener(v -> { edit(i, -1); return true; });
            row.addView(title, new LinearLayout.LayoutParams(0, dp(46), 1));
            TextView number = new TextView(activity);
            number.setTextSize(12);
            number.setTextColor(owner.secondary());
            number.setGravity(Gravity.CENTER);
            number.setText(page < 0 ? "失效" : String.valueOf(page + 1));
            number.setTextColor(current ? owner.accent() : owner.secondary());
            number.setContentDescription(page < 0 ? "页面已删除" : "第 " + (page + 1) + " 页");
            row.addView(number, new LinearLayout.LayoutParams(dp(30), dp(44)));
            ImageButton more = icon("more", "管理 " + entry.title, null);
            more.setOnClickListener(v -> manage(i, more));
            row.addView(more, new LinearLayout.LayoutParams(dp(36), dp(44)));
            ImageButton grip = icon("grip", "拖动调整 " + entry.title + " 的顺序", null);
            grip.setOnTouchListener((v, event) -> {
                if (event.getActionMasked() != MotionEvent.ACTION_DOWN) return true;
                if (editing >= 0) return true;
                return v.startDragAndDrop(ClipData.newPlainText("", ""), new View.DragShadowBuilder(row), new DragItem(this, i), 0);
            });
            grip.setOnLongClickListener(v -> v.startDragAndDrop(ClipData.newPlainText("", ""), new View.DragShadowBuilder(row), new DragItem(this, i), 0));
            row.addView(grip, new LinearLayout.LayoutParams(dp(34), dp(44)));
            row.setOnClickListener(v -> jump(i));
            row.setOnLongClickListener(v -> { manage(i, more); return true; });
            return row;
        }

        private static final class DragItem {
            final Session session; final int index;
            DragItem(Session session, int index) { this.session = session; this.index = index; }
        }

        void clearDrag() {
            if (dragHighlight != null) { ripple(dragHighlight); dragHighlight = null; }
        }

        void installDrag() {
            list.setOnDragListener((v, event) -> {
                if (!(event.getLocalState() instanceof DragItem)) return false;
                DragItem item = (DragItem) event.getLocalState();
                if (item.session != this) return false;
                int action = event.getAction();
                if (action == DragEvent.ACTION_DRAG_STARTED) return editing < 0;
                if (action == DragEvent.ACTION_DRAG_EXITED || action == DragEvent.ACTION_DRAG_ENDED) {
                    clearDrag(); return true;
                }
                if (action == DragEvent.ACTION_DRAG_LOCATION || action == DragEvent.ACTION_DROP) {
                    int pos = list.pointToPosition((int) event.getX(), (int) event.getY());
                    int target = pos < 0 || pos >= visible.size() ? -1 : visible.get(pos);
                    boolean valid = target >= 0 && target != item.index && tree.parent(target) == tree.parent(item.index);
                    clearDrag();
                    if (action == DragEvent.ACTION_DRAG_LOCATION) {
                        if (valid) {
                            View child = list.getChildAt(pos - list.getFirstVisiblePosition());
                            if (child != null) { dragHighlight = child; child.setBackgroundColor(theme(activity, android.R.attr.colorControlHighlight, 0x22000000)); }
                        }
                        long now = SystemClock.uptimeMillis();
                        if (now - lastScroll > 100) {
                            if (event.getY() < dp(40)) { list.smoothScrollBy(-dp(48), 100); lastScroll = now; }
                            else if (event.getY() > list.getHeight() - dp(40)) { list.smoothScrollBy(dp(48), 100); lastScroll = now; }
                        }
                        return true;
                    }
                    if (valid) {
                        try { changed(tree.moveSiblingTo(item.index, target)); }
                        catch (Exception e) { error(e); }
                        return true;
                    }
                    toast("请拖到同一级标题");
                    return false;
                }
                return true;
            });
        }

        void jump(int i) {
            try {
                if (!finishEdit()) return;
                OutlineTree.Entry entry = tree.get(i);
                navigate(key, entry.pageId, entry.region != null,
                    entry.region == null ? 0f : entry.region.centerX(),
                    entry.region == null ? 0f : entry.region.centerY(), entry.title, true);
            } catch (Exception e) { error(e); }
        }

        void manage(int i, View anchorView) {
            if (!finishEdit()) return;
            OutlineTree.Entry entry = tree.get(i);
            PopupMenu menu = new PopupMenu(activity, anchorView);
            activePopup = menu;
            ArrayList<Runnable> actions = new ArrayList<>();
            addAction(menu, actions, "重命名", () -> edit(i, -1));
            if (tree.size() < OutlineTree.MAX_ENTRIES && entry.level < OutlineTree.MAX_LEVEL)
                addAction(menu, actions, "添加子标题", () -> edit(-1, i));
            if (tree.previousSibling(i) >= 0) addAction(menu, actions, "上移", () -> applyMove(i, 0));
            if (tree.nextSibling(i) >= 0) addAction(menu, actions, "下移", () -> applyMove(i, 1));
            if (tree.parent(i) >= 0) addAction(menu, actions, "升一级", () -> applyMove(i, 2));
            if (tree.canIndent(i)) addAction(menu, actions, "降一级", () -> applyMove(i, 3));
            addAction(menu, actions, "删除标题", () -> {
                confirmation = new AlertDialog.Builder(activity)
                    .setTitle("删除标题？").setMessage("仅删除大纲标题，保留笔记页面和子标题。")
                    .setNegativeButton("取消", null).setPositiveButton("删除", (d, w) -> {
                        try { changed(tree.delete(i)); } catch (Exception e) { error(e); }
                    }).create();
                confirmation.show();
            });
            menu.setOnMenuItemClickListener(item -> { actions.get(item.getItemId()).run(); return true; });
            menu.setOnDismissListener(ignored -> { if (activePopup == menu) activePopup = null; });
            menu.show();
        }

        void addAction(PopupMenu menu, ArrayList<Runnable> actions, String label, Runnable action) {
            menu.getMenu().add(Menu.NONE, actions.size(), actions.size(), label);
            actions.add(action);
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
            if (!finishEdit()) return;
            try {
                checkNote();
                if (position < 0) {
                    if (tree.size() >= OutlineTree.MAX_ENTRIES) { toast("已达到 500 条上限"); return; }
                    int page = selectedPageId == null ? (Integer) call(composer, "getCurrentPageIndex") : index(selectedPageId);
                    String id = pageId(manager(), page);
                    int added = parent < 0 ? tree.size() : tree.end(parent);
                    // As with a newly created folder, the default title exists immediately;
                    // cancelling rename keeps it instead of silently losing the new node.
                    save(tree.add(parent, "第 " + (page + 1) + " 页", id));
                    position = added;
                }
                editing = position;
                editToken = new Object();
                draft = tree.get(position).title;
                requestEditFocus = true;
                refresh();
                int visibleIndex = visible.indexOf(position);
                if (visibleIndex >= 0) list.setSelection(visibleIndex);
            } catch (Exception e) { error(e); }
        }

        boolean finishEdit() {
            if (editing < 0) return true;
            String title = draft.trim();
            if (title.isEmpty() || title.length() > 120) {
                if (activeInput != null) activeInput.setError("请输入 1–120 字符");
                else toast("请输入 1–120 字符");
                return false;
            }
            try {
                save(tree.rename(editing, title));
                cancelEdit(true);
                return true;
            } catch (Exception e) { error(e); return false; }
        }

        void cancelEdit(boolean redraw) {
            if (activePopup != null) { activePopup.dismiss(); activePopup = null; }
            if (confirmation != null) { confirmation.dismiss(); confirmation = null; }
            if (editing < 0) return;
            editing = -1;
            editToken = null;
            requestEditFocus = false;
            if (activeInput != null) {
                InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.hideSoftInputFromWindow(activeInput.getWindowToken(), 0);
                activeInput.clearFocus();
                activeInput = null;
            }
            if (redraw) refresh();
        }
    }
}
