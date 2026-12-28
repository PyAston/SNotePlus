package io.github.pyaston.snoteplus.extension;

import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Log;
import android.view.View;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/** Read only the native cached cover of the current note. No Samsung database writes. */
public final class CoverExport {
    private static final String TAG = "SNotePlus.C01";
    private static final String CREATOR =
        "com.samsung.android.support.senl.nt.model.document.save.CoverThumbnailCreator";
    private static final long MAX_PIXELS = 16_000_000L;
    private static final AtomicBoolean BUSY = new AtomicBoolean(false);
    private static final Handler UI = new Handler(Looper.getMainLooper());

    private CoverExport() {}

    public static void install(View preview) {
        if (preview == null || Build.VERSION.SDK_INT < 29) return;
        // Defer until the native initialization call has returned on the UI thread.
        UI.post(() -> attach(preview));
    }

    private static void attach(View preview) {
        try {
            Field field = preview.getClass().getDeclaredField("mCoverPreview");
            field.setAccessible(true);
            View image = (View) field.get(preview);
            // Never replace an existing Samsung long-press action.
            if (image == null) {
                Log.w(TAG, "Cover image not initialized");
                return;
            }
            if (image.isLongClickable()) {
                Log.d(TAG, "Cover image already has a long-click action; preserving it");
                return;
            }
            image.setOnLongClickListener(v -> {
                try {
                    Context context = preview.getContext();
                    boolean zh = Locale.getDefault().getLanguage().equals("zh");
                    Method getter = preview.getClass().getDeclaredMethod("getCoverData");
                    getter.setAccessible(true);
                    Object data = getter.invoke(preview);
                    if (data == null || !Boolean.TRUE.equals(
                            data.getClass().getMethod("isEnabled").invoke(data))) {
                        toast(context, zh ? "当前未启用封面" : "No cover enabled");
                        return true;
                    }
                    String id = (String) data.getClass().getMethod("getNoteUuid").invoke(data);
                    if (id == null || id.trim().isEmpty()) {
                        toast(context, zh ? "请先保存笔记" : "Save the note first");
                        return true;
                    }
                    Class<?> creator = Class.forName(CREATOR, false, preview.getClass().getClassLoader());
                    String path = (String) creator.getMethod("getCoverPath", Context.class, String.class)
                        .invoke(null, context, id);
                    if (path == null || !new File(path).isFile()) {
                        toast(context, zh ? "请先保存封面，再重新进入" : "Save the cover and reopen the editor");
                        return true;
                    }
                    File source = new File(path);
                    new AlertDialog.Builder(context)
                        .setTitle(zh ? "导出已保存封面" : "Export saved cover")
                        .setMessage(zh ? "导出最近一次保存的封面图片，不包含尚未保存的修改。"
                            : "Export the last saved cover, not unsaved changes.")
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(zh ? "导出 PNG" : "Export PNG",
                            (dialog, which) -> exportAsync(context.getApplicationContext(), source))
                        .show();
                    return true;
                } catch (Exception | LinkageError e) {
                    Log.w(TAG, "Cover target unavailable", e);
                    toast(preview.getContext(), "SNotePlus: cover unavailable");
                    return true;
                }
            });
            Log.i(TAG, "Cover export hook attached");
        } catch (Exception | LinkageError e) {
            Log.w(TAG, "Cover export hook skipped", e);
        }
    }

    private static void exportAsync(Context context, File source) {
        if (!BUSY.compareAndSet(false, true)) {
            toast(context, "SNotePlus: export in progress");
            return;
        }
        Thread worker = new Thread(() -> {
            boolean zh = Locale.getDefault().getLanguage().equals("zh");
            ContentResolver resolver = context.getContentResolver();
            Uri uri = null;
            Bitmap bitmap = null;
            boolean committed = false;
            try {
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(source.getPath(), bounds);
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0 ||
                        (long) bounds.outWidth * bounds.outHeight > MAX_PIXELS) {
                    throw new IOException("Missing or unsupported cover size");
                }
                bitmap = BitmapFactory.decodeFile(source.getPath());
                if (bitmap == null) throw new IOException("Could not decode saved cover");
                String filename = "SNotePlus-cover-" + UUID.randomUUID() + ".png";
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, filename);
                values.put(MediaStore.MediaColumns.MIME_TYPE, "image/png");
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/SNotePlus");
                values.put(MediaStore.MediaColumns.IS_PENDING, 1);
                uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri == null) throw new IOException("Could not create download");
                try (OutputStream out = resolver.openOutputStream(uri, "w")) {
                    if (out == null || !bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
                        throw new IOException("PNG encoding failed");
                }
                ContentValues ready = new ContentValues();
                ready.put(MediaStore.MediaColumns.IS_PENDING, 0);
                if (resolver.update(uri, ready, null, null) != 1)
                    throw new IOException("Could not publish download");
                committed = true;
                toast(context, zh ? "已保存到 Download/SNotePlus" : "Saved to Download/SNotePlus");
            } catch (Exception | OutOfMemoryError e) {
                Log.w(TAG, "Export failed", e);
                toast(context, zh ? "封面导出失败" : "Cover export failed");
            } finally {
                if (!committed && uri != null) {
                    try { resolver.delete(uri, null, null); }
                    catch (Exception e) { Log.w(TAG, "Could not clear failed download", e); }
                }
                if (bitmap != null) bitmap.recycle();
                BUSY.set(false);
            }
        }, "SNotePlus-CoverExport");
        try { worker.start(); }
        catch (RuntimeException e) {
            BUSY.set(false);
            Log.w(TAG, "Could not start export", e);
            toast(context, "SNotePlus: export failed");
        }
    }

    private static void toast(Context context, String text) {
        Context app = context.getApplicationContext();
        UI.post(() -> Toast.makeText(app, text, Toast.LENGTH_LONG).show());
    }
}
